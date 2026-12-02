"""Comando `mediaflow` em processos reais, sem navegador."""

import json
import os
import signal
import socket
import subprocess
import sys
import time
from urllib.request import urlopen

import pytest

from mediaflow import __version__
from mediaflow.__main__ import analisar, main, porta_livre as porta_disponivel

if sys.platform == "linux":
    import fcntl

pytestmark = pytest.mark.skipif(sys.platform != "linux", reason="Supervisor Linux")


def porta_livre():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def iniciar(porta, dados, *extra):
    return subprocess.Popen(
        [sys.executable, "-m", "mediaflow", "--porta", str(porta), "--dados", str(dados), "--sem-navegador", *extra],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True,
        env={**os.environ, "PYTHONUNBUFFERED": "1"},
    )


def aguardar_saude(porta, processo, timeout=20):
    prazo = time.monotonic() + timeout
    while time.monotonic() < prazo:
        if processo.poll() is not None:
            pytest.fail(f"Processo terminou: {processo.communicate()}")
        try:
            with urlopen(f"http://127.0.0.1:{porta}/api/health", timeout=1) as r:
                return json.load(r)
        except OSError:
            time.sleep(0.1)
    pytest.fail("Servidor não respondeu.")


def test_ciclo_de_vida_e_segunda_instancia(tmp_path):
    porta = porta_livre()
    processo = iniciar(porta, tmp_path)
    try:
        assert aguardar_saude(porta, processo) == {"status": "ok"}
        with urlopen(f"http://127.0.0.1:{porta}/api/info", timeout=2) as r:
            assert json.load(r)["versao"] == __version__
        with urlopen(f"http://127.0.0.1:{porta}/static/js/app.js", timeout=2) as r:
            assert r.headers["Cache-Control"] == "no-cache"
        # Segunda execução reconhece a instância ativa e não disputa o banco.
        segunda = subprocess.run(
            [sys.executable, "-m", "mediaflow", "--porta", str(porta), "--dados", str(tmp_path), "--sem-navegador"],
            capture_output=True, text=True, timeout=20,
        )
        assert segunda.returncode == 0
        assert f"já está em execução em http://127.0.0.1:{porta}" in segunda.stdout
        # O endereço indicado já é autorizado pelo token do diretório de dados.
        token = (tmp_path / "sessao.token").read_text()
        assert f"Abra: http://127.0.0.1:{porta}/?token={token}" in segunda.stdout
        processo.send_signal(signal.SIGINT)
        saida, _ = processo.communicate(timeout=30)
        # Convenção de Ctrl+C: encerramento ordenado e sinal re-emitido (130 no shell).
        assert processo.returncode == -signal.SIGINT
        assert f"MediaFlow {__version__} em http://127.0.0.1:{porta}" in saida
        assert f"Abra: http://127.0.0.1:{porta}/?token={token}" in saida
    finally:
        if processo.poll() is None:
            processo.kill()
            processo.wait()
    # Encerramento limpo libera o bloqueio: um novo supervisor pode assumir.
    with open(tmp_path / "tarefas.sqlite3.lock", "rb+") as f:
        fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)


def test_porta_ocupada_por_outro_programa(capsys):
    with socket.socket() as ocupante:
        ocupante.bind(("127.0.0.1", 0))
        ocupante.listen()
        porta = ocupante.getsockname()[1]
        assert main(["--porta", str(porta), "--sem-navegador"]) == 2
    assert f"A porta {porta} já está em uso por outro programa" in capsys.readouterr().err


def test_porta_pode_ser_reutilizada_com_conexao_em_encerramento():
    with socket.socket() as servidor, socket.socket() as cliente:
        servidor.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        servidor.bind(("127.0.0.1", 0))
        porta = servidor.getsockname()[1]
        servidor.listen(1)
        cliente.connect(servidor.getsockname())
        conexao, _ = servidor.accept()
        with conexao:
            conexao.shutdown(socket.SHUT_WR)
            assert cliente.recv(1) == b""
            cliente.shutdown(socket.SHUT_WR)
            assert conexao.recv(1) == b""
    assert porta_disponivel(porta)


def test_diagnostico_sem_iniciar_servidor(monkeypatch, capsys):
    monkeypatch.setattr("mediaflow.services.infraestrutura.prontidao.diagnosticar",
                        lambda: ["ffmpeg não encontrado no PATH."])
    assert main(["--diagnostico"]) == 1
    assert "ffmpeg não encontrado no PATH." in capsys.readouterr().err


def test_falha_de_inicializacao_explicada(tmp_path):
    # Outro supervisor (simulado pelo bloqueio) já usa este diretório de dados.
    tmp_path.mkdir(exist_ok=True)
    with open(tmp_path / "tarefas.sqlite3.lock", "wb") as trava:
        fcntl.flock(trava, fcntl.LOCK_EX | fcntl.LOCK_NB)
        processo = iniciar(porta_livre(), tmp_path)
        saida, erro = processo.communicate(timeout=30)
    assert processo.returncode == 1
    assert "Já existe um supervisor ou worker ativo." in erro
    assert "Não foi possível iniciar o MediaFlow." in erro


@pytest.mark.parametrize("argv, ambiente", [
    (["--porta", "0"], {}), (["--porta", "70000"], {}), (["--porta", "abc"], {}),
    ([], {"MEDIAFLOW_PORT": "porta"}),
])
def test_porta_invalida_e_erro_de_uso(argv, ambiente, monkeypatch, capsys):
    for chave, valor in ambiente.items():
        monkeypatch.setenv(chave, valor)
    with pytest.raises(SystemExit) as saida:
        analisar(argv)
    assert saida.value.code == 2
    assert "--porta" in capsys.readouterr().err


def test_porta_do_ambiente_e_versao(monkeypatch, capsys):
    monkeypatch.setenv("MEDIAFLOW_PORT", "8123")
    assert analisar([]).porta == 8123
    with pytest.raises(SystemExit) as saida:
        analisar(["--versao"])
    assert saida.value.code == 0
    assert capsys.readouterr().out.strip() == f"MediaFlow {__version__}"
