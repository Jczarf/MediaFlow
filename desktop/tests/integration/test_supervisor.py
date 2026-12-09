"""Processos reais e banco real; motor substituído somente nos cenários de falha."""

import json
import os
import signal
import subprocess
import sys
import time
from pathlib import Path

import pytest

from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
from mediaflow.repositories.tarefas import ConflitoTarefa, RepositorioTarefas
from mediaflow.services.execucao.supervisor import ErroSupervisor, SupervisorDownloads, _grupo_vivo

pytestmark = pytest.mark.skipif(sys.platform != "linux", reason="Supervisor Linux")


FAKE = """
import os, signal, subprocess, sys, time
from pathlib import Path
from datetime import UTC, datetime
from mediaflow.domain.eventos import EventoExecucao, ProgressoTransferencia
from mediaflow.domain.tarefas import EstadoTarefa as E
from mediaflow.services.motor.download import ResultadoDownload
from mediaflow.services.execucao import worker
modo = sys.argv.pop(1)
def motor(url, formato, destino, *, tarefa_id, publicar_evento):
    def evento(n, estado, progresso=None):
        publicar_evento(EventoExecucao(tarefa_id, n, datetime.now(UTC), estado, progresso))
    evento(1, E.PREPARANDO)
    evento(2, E.BAIXANDO, ProgressoTransferencia(3, 10, False, 0, 1))
    if modo == "falha":
        raise RuntimeError("falha simulada")
    if modo == "privado":
        from yt_dlp.utils import DownloadError
        raise DownloadError("ERROR: [youtube] jNQXAC9IVRw: Private video. Sign in if you've been granted access")
    if modo == "codigo-forjado":
        # Worker comprometido tenta passar texto livre no lugar do código.
        worker.classificar = lambda erro: type("C", (), {"value": "https://segredo.example/token"})()
        raise RuntimeError("falha")
    if modo == "abrupto":
        os._exit(17)
    if modo == "lento":
        # Filho ignora SIGTERM: exige escalonamento para SIGKILL.
        filho = subprocess.Popen([sys.executable, "-c",
            "import os,signal,sys,time; from pathlib import Path; signal.signal(signal.SIGTERM,signal.SIG_IGN); Path(sys.argv[1]).write_text(str(os.getpid())); time.sleep(90)",
            str(destino / "filho.pid")])
        time.sleep(90)
    evento(3, E.BAIXANDO, ProgressoTransferencia(10, 10, False, 1, 1))
    evento(4, E.PROCESSANDO)
    arquivo = destino / tarefa_id.hex / ("media." + formato.split("-")[0])
    arquivo.parent.mkdir()
    arquivo.write_bytes(b"0123456789")
    return ResultadoDownload(arquivo, formato, 10 if modo != "resultado-invalido" else 11)
worker.executar_download = motor
raise SystemExit(worker.main())
"""


class SupervisorTeste(SupervisorDownloads):
    modo = "ok"

    def _comando(self, registro, pasta, escrita):
        base = super()._comando(registro, pasta, escrita)
        return [sys.executable, "-c", FAKE, self.modo, *base[3:]]


@pytest.fixture
def repo(tmp_path):
    return RepositorioTarefas(tmp_path / "tarefas.sqlite3")


@pytest.fixture
def destino(tmp_path):
    return tmp_path / "downloads"


def nova(repo, formato="mp4-240"):
    return repo.criar(TarefaDownload.criar("https://youtu.be/jNQXAC9IVRw", formato))


def ate(s, condicao, timeout=10):
    prazo = time.monotonic() + timeout
    while not condicao():
        s.ciclo()
        if time.monotonic() > prazo:
            raise TimeoutError("Condição de teste não alcançada.")
        time.sleep(0.02)


def test_fila_sequencial(repo, destino):
    nova(repo)
    nova(repo, "mp3-320")
    with SupervisorTeste(repo, destino) as s:
        s.executar_ate_ocioso(timeout=10)
    registros = repo.listar()
    assert [r.tarefa.estado for r in registros] == [E.CONCLUIDO, E.CONCLUIDO]
    assert registros[0].tarefa.finalizado_em <= registros[1].tarefa.iniciado_em
    assert all(r.versao == 4 for r in registros)
    assert all(r.tarefa.arquivo.read_bytes() == b"0123456789" for r in registros)
    assert not list((destino / ".mediaflow-work").iterdir())


@pytest.mark.parametrize("modo", ["falha", "abrupto", "resultado-invalido"])
def test_falha_terminal_e_limpeza(repo, destino, modo):
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = modo
        s.executar_ate_ocioso(timeout=10)
    t = repo.obter(r.tarefa.id).tarefa
    assert t.estado == E.FALHOU
    assert t.erro
    assert t.arquivo is None
    assert not (destino / t.id.hex).exists()
    assert not list((destino / ".mediaflow-work").iterdir())


@pytest.mark.parametrize("modo, erro", [
    ("falha", "Falha na execução do motor de download."),
    ("privado", "Este vídeo é privado."),
    ("codigo-forjado", "Protocolo de execução inválido."),
])
def test_falha_classificada_pelo_codigo(repo, destino, modo, erro):
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = modo
        s.executar_ate_ocioso(timeout=10)
    t = repo.obter(r.tarefa.id).tarefa
    assert (t.estado, t.erro) == (E.FALHOU, erro)


def test_repetir_falha_reexecuta(repo, destino):
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "falha"
        s.executar_ate_ocioso(timeout=10)
        s.modo = "ok"
        novo = s.repetir(r.tarefa.id)
        with pytest.raises(ConflitoTarefa):
            s.repetir(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(r.tarefa.id).arquivado
    assert repo.obter(novo.tarefa.id).tarefa.estado == E.CONCLUIDO
    with pytest.raises(ErroSupervisor, match="encerrado"):
        s.repetir(novo.tarefa.id)


def test_terceira_falha_do_link_sai_da_fila(repo, destino):
    r = nova(repo)
    outro = nova(repo, "mp3-320")
    with SupervisorTeste(repo, destino) as s:
        s.modo = "privado"
        s.executar_ate_ocioso(timeout=10)
        for tentativa in (2, 3):
            assert not repo.obter(r.tarefa.id).arquivado
            r = s.repetir(r.tarefa.id)
            s.executar_ate_ocioso(timeout=10)
        # Fora da fila e sem nova tentativa; o histórico fica, e o outro formato não é afetado.
        assert repo.obter(r.tarefa.id).arquivado
        assert repo.obter(r.tarefa.id).tarefa.estado == E.FALHOU
        assert not repo.obter(outro.tarefa.id).arquivado
        with pytest.raises(ConflitoTarefa):
            s.repetir(r.tarefa.id)
        # Colar o mesmo link de novo, se continuar falhando, também não o deixa na fila.
        de_novo = nova(repo)
        s.executar_ate_ocioso(timeout=10)
        assert repo.obter(de_novo.tarefa.id).arquivado


def test_falha_fora_do_link_nao_o_remove(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha
    monkeypatch.setattr(modulo, "mensagem", lambda *a: MENSAGENS[CodigoFalha.REDE].replace("{origem}", "o YouTube"))
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "privado"
        s.executar_ate_ocioso(timeout=10)
        for _ in range(4):
            r = s.repetir(r.tarefa.id)
            s.executar_ate_ocioso(timeout=10)
    assert repo.obter(r.tarefa.id).tarefa.erro.startswith("Falha de conexão")
    assert not repo.obter(r.tarefa.id).arquivado


def test_watchdog_encerra_worker_sem_atividade(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        # "lento": silencia após o progresso e tem um filho que ignora SIGTERM.
        s.modo = "lento"
        pidfile = destino / ".mediaflow-work" / r.tarefa.id.hex / "filho.pid"
        ate(s, lambda: pidfile.exists() and pidfile.read_text())
        filho = int(pidfile.read_text())
        # Encurta o limite depois de o worker subir. Assim o teste mede o
        # silêncio da transferência, independentemente do tempo de importação.
        monkeypatch.setattr(modulo, "TEMPO_INATIVIDADE_S", 0.5)
        ate(s, lambda: repo.obter(r.tarefa.id).tarefa.estado == E.FALHOU, timeout=15)
    t = repo.obter(r.tarefa.id).tarefa
    assert t.erro == "O download ficou sem progresso por tempo demais e foi interrompido. Tente novamente."
    with pytest.raises(ProcessLookupError):
        os.kill(filho, 0)
    assert not list((destino / ".mediaflow-work").iterdir())


def test_atividade_continua_nao_aciona_watchdog(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    monkeypatch.setattr(modulo, "TEMPO_INATIVIDADE_S", 5.0)
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(r.tarefa.id).tarefa.estado == E.CONCLUIDO


def test_cancelar_pendente(repo, destino):
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        assert s.cancelar(r.tarefa.id).tarefa.estado == E.CANCELADO
        assert s.cancelar(r.tarefa.id).tarefa.estado == E.CANCELADO
        s.executar_ate_ocioso(timeout=5)
    assert repo.obter(r.tarefa.id).tarefa.iniciado_em is None


def test_cancelamento_encerra_grupo_e_avanca_fila(repo, destino):
    a, b = nova(repo), nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "lento"
        pidfile = destino / ".mediaflow-work" / a.tarefa.id.hex / "filho.pid"
        ate(s, lambda: pidfile.exists() and s.ultimo_evento(a.tarefa.id) is not None and s.ultimo_evento(a.tarefa.id).estado == E.BAIXANDO)
        pgid = s._ativa.processo.pid
        assert _grupo_vivo(pgid)
        assert s.ultimo_evento(a.tarefa.id).estado == E.BAIXANDO
        assert s.cancelar(a.tarefa.id).tarefa.estado == E.CANCELANDO
        s.modo = "ok"
        s.executar_ate_ocioso(timeout=10)
        assert not _grupo_vivo(pgid)
    assert repo.obter(a.tarefa.id).tarefa.estado == E.CANCELADO
    assert repo.obter(b.tarefa.id).tarefa.estado == E.CONCLUIDO
    assert not list((destino / ".mediaflow-work").iterdir())


def test_supervisor_exclusivo(repo, destino):
    with SupervisorTeste(repo, destino):
        with pytest.raises(ErroSupervisor, match="Já existe"):
            SupervisorTeste(repo, destino)
    with SupervisorTeste(repo, destino):
        pass


def test_recuperacao_sem_worker(repo, destino):
    a, b = nova(repo), nova(repo)
    repo.assumir_proxima()
    with SupervisorTeste(repo, destino):
        assert repo.obter(a.tarefa.id).tarefa.estado == E.INTERROMPIDO
        assert repo.obter(b.tarefa.id).tarefa.estado == E.PENDENTE


def test_publicacao_nao_sobrescreve(repo, destino):
    a = nova(repo)
    pasta = destino / a.tarefa.id.hex
    pasta.mkdir(parents=True)
    arquivo = pasta / "media.mp4"
    arquivo.write_bytes(b"arquivo anterior")
    with SupervisorTeste(repo, destino) as s:
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(a.tarefa.id).tarefa.estado == E.FALHOU
    assert arquivo.read_bytes() == b"arquivo anterior"


def test_encerramento_preserva_pendentes(repo, destino):
    a, b = nova(repo), nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "lento"
        ate(s, lambda: s.ultimo_evento(a.tarefa.id) is not None)
    # Fechar o MediaFlow (ou desligar o computador) não é cancelar: dá para repetir.
    assert repo.obter(a.tarefa.id).tarefa.estado == E.INTERROMPIDO
    assert repo.obter(b.tarefa.id).tarefa.estado == E.PENDENTE
    assert not list((destino / ".mediaflow-work").iterdir())


def test_recuperacao_arquivo_publicado_sem_commit(repo, destino):
    r = nova(repo)
    a = repo.assumir_proxima()
    for estado in (E.BAIXANDO, E.PROCESSANDO):
        a = repo.transicionar(a.tarefa.id, a.versao, estado)
    pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
    origem = pasta / r.tarefa.id.hex / "media.mp4"
    origem.parent.mkdir(parents=True)
    origem.write_bytes(b"resultado")
    final = destino / r.tarefa.id.hex / "media.mp4"
    final.parent.mkdir()
    os.link(origem, final)
    (pasta / "execucao.json").write_text(json.dumps({
        "banco": str(repo.caminho), "boot": "00000000-0000-0000-0000-000000000000", "pgid": 999999,
    }))
    with SupervisorTeste(repo, destino):
        pass
    assert repo.obter(r.tarefa.id).tarefa.estado == E.INTERROMPIDO
    assert not final.exists()
    assert not pasta.exists()


def test_recuperacao_preserva_concluido(repo, destino):
    r = nova(repo)
    a = repo.assumir_proxima()
    for estado in (E.BAIXANDO, E.PROCESSANDO):
        a = repo.transicionar(a.tarefa.id, a.versao, estado)
    pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
    origem = pasta / r.tarefa.id.hex / "media.mp4"
    origem.parent.mkdir(parents=True)
    origem.write_bytes(b"resultado")
    final = destino / r.tarefa.id.hex / "media.mp4"
    final.parent.mkdir()
    os.link(origem, final)
    repo.transicionar(a.tarefa.id, a.versao, E.CONCLUIDO, arquivo=final, tamanho_bytes=9)
    (pasta / "execucao.json").write_text(json.dumps({
        "banco": str(repo.caminho), "boot": "00000000-0000-0000-0000-000000000000", "pgid": 999999,
    }))
    with SupervisorTeste(repo, destino):
        pass
    assert repo.obter(r.tarefa.id).tarefa.estado == E.CONCLUIDO
    assert final.read_bytes() == b"resultado"
    assert not pasta.exists()


def test_recuperacao_recusa_grupo_vivo(repo, destino):
    r = nova(repo)
    repo.assumir_proxima()
    p = subprocess.Popen([sys.executable, "-c", "import time;time.sleep(30)"], start_new_session=True)
    try:
        pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
        pasta.mkdir(parents=True)
        (pasta / "execucao.json").write_text(json.dumps({
            "banco": str(repo.caminho),
            "boot": Path("/proc/sys/kernel/random/boot_id").read_text().strip(),
            "pgid": p.pid,
        }))
        with pytest.raises(ErroSupervisor, match="processos vivos"):
            SupervisorTeste(repo, destino)
        assert repo.obter(r.tarefa.id).tarefa.estado == E.PREPARANDO
    finally:
        os.killpg(p.pid, signal.SIGKILL)
        p.wait(timeout=5)
    with SupervisorTeste(repo, destino):
        pass
    assert repo.obter(r.tarefa.id).tarefa.estado == E.INTERROMPIDO



def test_queda_real_do_supervisor(repo, destino):
    r = nova(repo)
    # Subprocesso usa o worker de teste com um neto resistente a SIGTERM.
    script = """
import importlib.util, os, sys, time
from pathlib import Path
spec = importlib.util.spec_from_file_location("teste_supervisor", "test_supervisor.py")
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)
s = mod.SupervisorTeste(mod.RepositorioTarefas(Path(sys.argv[1])), Path(sys.argv[2]))
s.modo = "lento"
s.ciclo()
pasta = s._ativa.pasta
while not (pasta / "filho.pid").exists():
    s.ciclo()
    time.sleep(.02)
os._exit(17)
"""
    p = subprocess.run([sys.executable, "-c", script, str(repo.caminho), str(destino)], timeout=15, cwd=Path(__file__).parent)
    assert p.returncode == 17
    pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
    pgid = json.loads((pasta / "execucao.json").read_text())["pgid"]
    prazo = time.monotonic() + 10
    while _grupo_vivo(pgid):
        assert time.monotonic() < prazo, "Worker ou descendente sobreviveu à queda."
        time.sleep(.02)
    with SupervisorTeste(repo, destino):
        pass
    assert repo.obter(r.tarefa.id).tarefa.estado == E.INTERROMPIDO
    assert not pasta.exists()



def test_falha_ao_iniciar_worker(repo, destino):
    r = nova(repo)
    class SupervisorFalho(SupervisorTeste):
        def _comando(self, registro, pasta, escrita):
            return [str(pasta / "executavel-inexistente")]
    with SupervisorFalho(repo, destino) as s:
        s.executar_ate_ocioso(timeout=5)
    assert repo.obter(r.tarefa.id).tarefa.estado == E.FALHOU
    assert not list((destino / ".mediaflow-work").iterdir())


def test_cancelamento_apos_saida_antes_da_publicacao(repo, destino):
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.ciclo()
        a = s._ativa
        # A saída do worker não é ainda a confirmação persistida do resultado.
        a.processo.wait(timeout=5)
        assert repo.obter(r.tarefa.id).tarefa.estado == E.PREPARANDO
        assert s.cancelar(r.tarefa.id).tarefa.estado == E.CANCELANDO
        s.executar_ate_ocioso(timeout=5)
    assert repo.obter(r.tarefa.id).tarefa.estado == E.CANCELADO
    assert not (destino / r.tarefa.id.hex).exists()


def test_recuperacao_recusa_marcador_invalido(repo, destino):
    r = nova(repo)
    repo.assumir_proxima()
    pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
    pasta.mkdir(parents=True)
    (pasta / "execucao.json").write_text(json.dumps({
        "banco": str(repo.caminho), "pgid": 12345,
    }))
    with pytest.raises(ErroSupervisor, match="Marcador de execução inválido"):
        SupervisorTeste(repo, destino)
    assert repo.obter(r.tarefa.id).tarefa.estado == E.PREPARANDO
    assert pasta.exists()


def test_recuperacao_preserva_arquivo_preexistente(repo, destino):
    r = nova(repo)
    repo.assumir_proxima()
    pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
    origem = pasta / r.tarefa.id.hex / "media.mp4"
    origem.parent.mkdir(parents=True)
    origem.write_bytes(b"parcial")
    final = destino / r.tarefa.id.hex / "media.mp4"
    final.parent.mkdir()
    final.write_bytes(b"original")
    (pasta / "execucao.json").write_text(json.dumps({
        "banco": str(repo.caminho), "boot": "00000000-0000-0000-0000-000000000000", "pgid": 999999,
    }))
    with SupervisorTeste(repo, destino):
        pass
    assert repo.obter(r.tarefa.id).tarefa.estado == E.INTERROMPIDO
    assert final.read_bytes() == b"original"
    assert not pasta.exists()


def _interrompida_com_marcador(repo, destino, conteudo):
    r = nova(repo)
    repo.assumir_proxima()
    pasta = destino / ".mediaflow-work" / r.tarefa.id.hex
    (pasta / r.tarefa.id.hex).mkdir(parents=True)
    (pasta / r.tarefa.id.hex / "media.mp4").write_bytes(b"parcial")
    if conteudo is not None:
        (pasta / "execucao.json").write_bytes(conteudo)
    return r, pasta


@pytest.mark.parametrize("conteudo", [None, b"", b"\0" * 80, b'{"banco": "/x', b"\xff\xfe"])
def test_queda_de_energia_nao_impede_de_abrir(repo, destino, conteudo):
    # O marcador pode não chegar inteiro ao disco quando a energia cai.
    r, pasta = _interrompida_com_marcador(repo, destino, conteudo)
    with SupervisorTeste(repo, destino):
        pass
    assert repo.obter(r.tarefa.id).tarefa.estado == E.INTERROMPIDO
    assert not pasta.exists()


@pytest.mark.skipif(sys.platform == "win32", reason="No Windows o Job encerra os descendentes.")
def test_marcador_ilegivel_com_processo_vivo_nao_assume(repo, destino):
    r, pasta = _interrompida_com_marcador(repo, destino, b"")
    orfao = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(60)", str(pasta)])
    try:
        with pytest.raises(ErroSupervisor, match="processos vivos"):
            SupervisorTeste(repo, destino)
        assert pasta.exists()
    finally:
        orfao.kill()
        orfao.wait()


def test_area_sem_tarefa_conhecida_nao_impede_de_abrir(repo, destino):
    # A lista foi refeita: as áreas antigas não têm mais tarefa.
    trabalho = destino / ".mediaflow-work"
    desconhecida, minha = trabalho / ("a" * 32), trabalho / ("b" * 32)
    for pasta in (desconhecida, minha):
        pasta.mkdir(parents=True)
        (pasta / "media.part").write_bytes(b"x")
    (minha / "execucao.json").write_text(json.dumps({
        "banco": str(repo.caminho), "boot": "00000000-0000-0000-0000-000000000000", "pgid": 999999,
    }))
    with SupervisorTeste(repo, destino) as s:
        s.ciclo()
    assert desconhecida.exists()  # sem marcador, pode ser de outro MediaFlow: fica onde está
    assert not minha.exists()


def test_conversao_longa_e_silenciosa_nao_e_travamento(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "lento"
        ate(s, lambda: s.ultimo_evento(r.tarefa.id) is not None)
        monkeypatch.setattr(modulo, "TEMPO_INATIVIDADE_S", 0.4)
        saida = destino / ".mediaflow-work" / r.tarefa.id.hex / "audio.mp3"
        fim = time.monotonic() + 2.5
        while time.monotonic() < fim:
            # O FFmpeg não fala com o supervisor, mas o arquivo cresce.
            with saida.open("ab") as f:
                f.write(b"x")
            s.ciclo()
            time.sleep(0.02)
        assert repo.obter(r.tarefa.id).tarefa.estado == E.BAIXANDO
        ate(s, lambda: repo.obter(r.tarefa.id).tarefa.estado == E.FALHOU)


def test_computador_que_dormiu_nao_perde_o_download(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "lento"
        ate(s, lambda: s.ultimo_evento(r.tarefa.id) is not None)
        salto, real = [0.0], time.monotonic
        monkeypatch.setattr(modulo.time, "monotonic", lambda: real() + salto[0])
        s.ciclo()
        # Windows: o relógio monotônico conta o tempo com o computador dormindo.
        salto[0] = 8 * 3600
        s.ciclo()
        assert repo.obter(r.tarefa.id).tarefa.estado == E.BAIXANDO
        monkeypatch.undo()
