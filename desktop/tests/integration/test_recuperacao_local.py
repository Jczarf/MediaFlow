"""O que uma pessoa sem terminal precisa: erro explicado, relatório e troca de versão sem intervenção."""

import os
import socket
import sys
import time
from pathlib import Path
from uuid import uuid4
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from mediaflow import __version__
from mediaflow.__main__ import main
from mediaflow.app import criar_app
from mediaflow.services.infraestrutura import instancias
from mediaflow.services.infraestrutura.relatorio import anonimizar, gerar


@pytest.fixture
def app(tmp_path):
    return criar_app(tmp_path, token=TOKEN)


@pytest.fixture
def cliente(app):
    with TestClient(app, base_url="http://127.0.0.1:8000", client=("127.0.0.1", 50000),
                    headers={"X-MediaFlow": "1", **AUTORIZACAO}, raise_server_exceptions=False) as c:
        aceitar_termos(c)
        yield c


def test_erro_interno_explica_o_que_fazer(app, cliente):
    def quebrar():
        raise RuntimeError("falha simulada")
    app.add_api_route("/quebrada", quebrar)
    app.add_api_route("/api/quebrada", quebrar)
    pagina = cliente.get("/quebrada")
    assert pagina.status_code == 500
    assert "text/html" in pagina.headers["content-type"]
    assert "Algo deu errado no MediaFlow" in pagina.text and "mediaflow --relatorio" in pagina.text
    assert "Internal Server Error" not in pagina.text
    api = cliente.get("/api/quebrada")
    assert api.status_code == 500 and "relatório de problema" in api.json()["detail"]


def test_encerrar_exige_sessao_e_chama_o_servidor(app, cliente):
    assert cliente.post("/api/encerrar", json={}).status_code == 503
    chamadas = []
    app.state.encerrar = lambda: chamadas.append(1)
    assert cliente.post("/api/encerrar", json={}, headers={"Authorization": "Bearer outro"}).status_code == 401
    assert cliente.post("/api/encerrar", json={}).status_code == 202
    assert chamadas == [1]


def test_relatorio_sem_dados_pessoais(cliente, tmp_path):
    registro = tmp_path / "logs" / "mediaflow.log"
    registro.parent.mkdir(exist_ok=True)
    casa = str(Path.home())
    registro.write_text(f"linha com {casa}/Videos e https://www.youtube.com/watch?v=segredo e {TOKEN}\n", encoding="utf-8")
    texto = cliente.get("/api/diagnostico").text
    assert f"MediaFlow: {__version__}" in texto
    assert casa not in texto and TOKEN not in texto and "segredo" not in texto
    assert "~/Videos" in texto and "https://www.youtube.com/watch?…" in texto
    assert cliente.get("/api/diagnostico", headers={"Authorization": "Bearer outro"}).status_code == 401


def test_relatorio_pelo_terminal(tmp_path, capsys):
    assert main(["--relatorio", "--dados", str(tmp_path)]) == 0
    assert f"MediaFlow: {__version__}" in capsys.readouterr().out
    assert anonimizar(f"{Path.home()}/x", tmp_path) == "~/x"
    assert "Relatório de problema" in gerar(tmp_path)


@pytest.mark.skipif(not sys.platform.startswith("linux"), reason="Procura o processo pela tabela de sockets do Linux.")
def test_processo_dono_da_porta():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        s.listen()
        porta = s.getsockname()[1]
        assert instancias.pid_na_porta(porta) == os.getpid()
    # Processo de outro usuário (init) nunca é tomado por MediaFlow.
    assert not instancias.e_mediaflow_do_usuario(1)


def test_so_o_comando_do_mediaflow_e_reconhecido():
    reconhece = instancias.comando_do_mediaflow
    assert reconhece(["/tmp/.mount_x/usr/python/bin/python3", "-m", "mediaflow", ""])
    assert reconhece(["/venv/bin/python", "/venv/bin/mediaflow", "--porta", "8001", ""])
    # Outro programa executado a partir de uma pasta MediaFlow não é o MediaFlow.
    assert not reconhece(["/home/x/MediaFlow/.venv/bin/python", "-m", "http.server", "8000", ""])
    assert not reconhece(["node", "/home/x/mediaflow/servidor.js", ""])


class Lancador:
    """Simula portas e instâncias para exercitar as decisões do lançador sem subir servidores."""

    def __init__(self, monkeypatch, portas, *, saudavel=True, baixando=False, encerra=True):
        self.portas = dict(portas)  # porta -> None (outro programa) ou versão do MediaFlow
        self.encerradas, self.abertas, self.servidor = [], [], None
        modulo = "mediaflow.__main__"
        monkeypatch.setattr(f"{modulo}.porta_livre", lambda p: p not in self.portas)
        monkeypatch.setattr(f"{modulo}.mediaflow_em", lambda p, timeout=2.0: self.portas.get(p))
        monkeypatch.setattr(f"{modulo}.saudavel", lambda p: saudavel)
        monkeypatch.setattr(f"{modulo}.baixando", lambda p, t: baixando)

        def encerrar(porta, token):
            self.encerradas.append(porta)
            if encerra:
                del self.portas[porta]
            return encerra
        monkeypatch.setattr(f"{modulo}.encerrar", encerrar)
        monkeypatch.setattr("webbrowser.open", self.abertas.append)

    def executar(self, servidor, app, endereco):
        self.servidor = endereco
        servidor.started = True


def test_versao_anterior_e_substituida(monkeypatch, tmp_path, capsys):
    simulado = Lancador(monkeypatch, {8000: "0.5.0"})
    assert main(["--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 0
    assert simulado.encerradas == [8000] and simulado.servidor == "http://127.0.0.1:8000"
    assert "Encerrando a versão 0.5.0" in capsys.readouterr().out


def test_mesma_versao_saudavel_so_abre(monkeypatch, tmp_path, capsys):
    simulado = Lancador(monkeypatch, {8000: __version__})
    assert main(["--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 0
    assert simulado.encerradas == [] and simulado.servidor is None
    assert "já está em execução em http://127.0.0.1:8000" in capsys.readouterr().out


def test_quem_ja_esta_aberto_recebe_uma_janela(monkeypatch, tmp_path):
    simulado = Lancador(monkeypatch, {8000: __version__})
    monkeypatch.setattr("mediaflow.__main__.janela.abrir", lambda endereco, dados: simulado.abertas.append((endereco, dados)))
    assert main(["--dados", str(tmp_path)], executar_servidor=simulado.executar) == 0
    assert simulado.abertas == [("http://127.0.0.1:8000", tmp_path)]


def test_mesma_versao_quebrada_e_reiniciada(monkeypatch, tmp_path):
    simulado = Lancador(monkeypatch, {8000: __version__}, saudavel=False)
    assert main(["--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 0
    assert simulado.encerradas == [8000] and simulado.servidor == "http://127.0.0.1:8000"


def test_download_em_andamento_nao_e_interrompido(monkeypatch, tmp_path, capsys):
    simulado = Lancador(monkeypatch, {8000: "0.5.0"}, baixando=True)
    assert main(["--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 0
    assert simulado.encerradas == [] and simulado.servidor is None
    assert "está aberto e baixando" in capsys.readouterr().err


def test_porta_de_outro_programa_e_contornada(monkeypatch, tmp_path, capsys):
    simulado = Lancador(monkeypatch, {8000: None, 8001: None})
    assert main(["--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 0
    assert simulado.servidor == "http://127.0.0.1:8002"
    assert "usando a 8002" in capsys.readouterr().out


def test_instancia_em_porta_alternativa_e_encontrada(monkeypatch, tmp_path):
    # A primeira execução ficou na 8001 (8000 ocupada); a 8000 liberou depois: nada de segundo servidor.
    simulado = Lancador(monkeypatch, {8001: __version__})
    assert main(["--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 0
    assert simulado.servidor is None


def test_porta_escolhida_nao_e_trocada(monkeypatch, tmp_path, capsys):
    simulado = Lancador(monkeypatch, {8123: None})
    assert main(["--porta", "8123", "--dados", str(tmp_path), "--sem-navegador"], executar_servidor=simulado.executar) == 2
    assert simulado.servidor is None
    assert "A porta 8123 já está em uso por outro programa" in capsys.readouterr().err


def test_sem_terminal_o_aviso_vira_pagina(monkeypatch, tmp_path):
    simulado = Lancador(monkeypatch, {8000: "0.5.0"}, encerra=False)
    monkeypatch.setattr(sys.stderr, "isatty", lambda: False, raising=False)
    assert main(["--dados", str(tmp_path)], executar_servidor=simulado.executar) == 2
    pagina = tmp_path / "logs" / "aviso.html"
    assert "não pôde ser encerrado automaticamente" in pagina.read_text(encoding="utf-8")
    assert simulado.abertas == [pagina.resolve().as_uri()]


def test_aviso_nao_faz_a_pasta_de_dados_ser_recusada(tmp_path):
    # Na 0.6.1 o aviso ficava na raiz e, no Windows, a pasta deixava de ser "dedicada": o app não abria mais.
    from mediaflow.__main__ import avisar
    from mediaflow.services.infraestrutura.privado import _do_mediaflow
    import mediaflow.__main__ as principal
    principal.webbrowser.open, original = (lambda _: None), principal.webbrowser.open
    try:
        avisar("teste", tmp_path, abrir_pagina=True)
    finally:
        principal.webbrowser.open = original
    assert all(_do_mediaflow(item.name) for item in tmp_path.iterdir())
    assert _do_mediaflow("aviso.html")


def test_falha_de_abertura_vira_mensagem_e_registro(tmp_path, monkeypatch):
    from mediaflow import abertura_windows
    monkeypatch.setenv("MEDIAFLOW_DATA_DIR", str(tmp_path))
    mostradas = []
    monkeypatch.setattr(abertura_windows, "mostrar", lambda mensagem, registro: mostradas.append((mensagem, registro)))
    # Fora do Windows o pywin32 não existe: o mesmo que uma instalação com DLL ausente.
    monkeypatch.setitem(sys.modules, "win32api", None)
    sys.modules.pop("mediaflow.desktop_windows", None)
    assert abertura_windows.iniciar() == abertura_windows.FALHA_JA_EXPLICADA
    (mensagem, registro), = mostradas
    assert "Não foi possível abrir o MediaFlow" in mensagem
    assert "win32api" in registro.read_text(encoding="utf-8")
    assert "Falhas de abertura:" in gerar(tmp_path)


def test_mensagem_de_abertura_mostra_a_causa():
    from mediaflow.abertura_windows import resumir
    saida = ("Traceback (most recent call last):\n  File x\nValueError: Destino inválido.\n"
             "Não foi possível iniciar o MediaFlow. Veja a mensagem acima.\n")
    assert resumir(saida) == "Destino inválido."
    servidor = ("\x1b[31mERROR\x1b[0m:    Traceback (most recent call last):\n  File x\nValueError: Pasta de outra conta.\n"
                "\x1b[31mERROR\x1b[0m:    Application startup failed. Exiting.\n"
                "Não foi possível iniciar o MediaFlow. Veja a mensagem acima.\n")
    assert resumir(servidor) == "Pasta de outra conta."
    assert resumir("ModuleNotFoundError: No module named 'x'\n") == "ModuleNotFoundError: No module named 'x'"
    assert resumir("") == "Não foi possível iniciar o MediaFlow."


def test_pasta_de_dados_reconhece_tudo_que_o_mediaflow_grava(tmp_path):
    # No Windows, um arquivo não reconhecido fazia a pasta ser recusada e o app não abria (atualizacao.json, 0.8.0).
    from mediaflow.services.infraestrutura.apresentacao import ApresentacaoLocal
    from mediaflow.services.infraestrutura.atualizacao import Atualizacoes
    from mediaflow.services.infraestrutura.capas import Capas
    from mediaflow.services.infraestrutura.ondas import Ondas
    from mediaflow.services.infraestrutura.privado import _do_mediaflow
    ApresentacaoLocal(tmp_path)
    Atualizacoes(tmp_path, buscar=lambda _: b"[]").verificar()
    Capas(tmp_path)._guardar(uuid4(), b"\xff\xd8\xff")
    Ondas(tmp_path)._guardar(uuid4(), [0, 100])
    assert {i.name for i in tmp_path.iterdir()} >= {"atualizacao.json", "capas", "ondas"}
    assert [i.name for i in tmp_path.iterdir() if not _do_mediaflow(i.name)] == []


def _windows_simulado(monkeypatch):
    from mediaflow.services.infraestrutura import privado
    monkeypatch.setattr(privado, "os", SimpleNamespace(name="nt", chmod=os.chmod))
    monkeypatch.setattr(privado, "pertence_ao_usuario", lambda _: True)
    monkeypatch.setattr(privado, "restringir_diretorio", lambda _: None)
    return privado


def test_arquivo_a_mais_na_pasta_do_mediaflow_nao_impede_de_abrir_no_windows(tmp_path, monkeypatch):
    privado = _windows_simulado(monkeypatch)
    (tmp_path / "tarefas.sqlite3").touch()
    (tmp_path / "copia de seguranca.zip").touch()
    privado.preparar_diretorio(tmp_path)


def test_pasta_alheia_continua_recusada_no_windows(tmp_path, monkeypatch):
    privado = _windows_simulado(monkeypatch)
    (tmp_path / "planilha.xlsx").touch()
    with pytest.raises(ValueError, match="dedicado"):
        privado.preparar_diretorio(tmp_path)


@pytest.mark.parametrize("conteudo", [b"\0" * 4096, b"nao e um banco" * 100])
def test_lista_danificada_e_guardada_e_o_mediaflow_abre(tmp_path, conteudo):
    from mediaflow.repositories.tarefas import abrir_repositorio, listas_isoladas
    from mediaflow.services.infraestrutura.prontidao import aviso_lista
    banco = tmp_path / "tarefas.sqlite3"
    banco.write_bytes(conteudo)
    repo = abrir_repositorio(banco)
    assert repo.listar() == []
    (guardada,) = listas_isoladas(banco)
    assert guardada.read_bytes() == conteudo
    assert "Nenhum vídeo ou áudio foi apagado" in aviso_lista([guardada], tmp_path)[0]["mensagem"]


def test_lista_cortada_no_meio_e_guardada(tmp_path):
    from mediaflow.domain.tarefas import TarefaDownload
    from mediaflow.repositories.tarefas import RepositorioTarefas, abrir_repositorio, listas_isoladas
    banco = tmp_path / "tarefas.sqlite3"
    repo = RepositorioTarefas(banco)
    for _ in range(200):
        repo.criar(TarefaDownload.criar("https://youtu.be/jNQXAC9IVRw", "mp4-240"))
    inteiro = banco.read_bytes()
    banco.write_bytes(inteiro[:len(inteiro) // 2])
    assert abrir_repositorio(banco).listar() == []
    assert len(listas_isoladas(banco)) == 1


def test_lista_boa_nao_e_tocada(tmp_path):
    from mediaflow.domain.tarefas import TarefaDownload
    from mediaflow.repositories.tarefas import abrir_repositorio, listas_isoladas
    banco = tmp_path / "tarefas.sqlite3"
    abrir_repositorio(banco).criar(TarefaDownload.criar("https://youtu.be/jNQXAC9IVRw", "mp4-240"))
    assert len(abrir_repositorio(banco).listar()) == 1
    assert listas_isoladas(banco) == []


@pytest.mark.parametrize("config", ['{"destino": "AUSENTE"}', "", "{{{", '{"destino": 3}'])
def test_pasta_de_downloads_desconectada_nao_impede_de_abrir(tmp_path, config):
    from mediaflow.services.execucao.runtime import RuntimeDownloads
    externo = tmp_path / "pendrive"
    (tmp_path / "dados").mkdir()
    (tmp_path / "dados" / "configuracao.json").write_text(config.replace("AUSENTE", str(externo)))
    runtime = RuntimeDownloads(tmp_path / "dados", autorizado=lambda: True)
    try:
        assert any("Configurações" in p for p in runtime.problemas())
        assert not runtime.pronto()
        assert not externo.exists()  # nunca criar a pasta no lugar do disco ausente
        if "AUSENTE" in config:
            externo.mkdir()
            prazo = time.monotonic() + 10
            while runtime.supervisor.destino != externo.resolve() and time.monotonic() < prazo:
                time.sleep(0.05)
            assert runtime.supervisor.destino == externo.resolve()
            assert not any("Configurações" in p for p in runtime.problemas())
    finally:
        runtime.encerrar()


@pytest.mark.skipif(os.name == "nt" or os.geteuid() == 0, reason="Simula a falta de acesso com o modo do diretório")
def test_area_de_trabalho_sem_acesso_usa_outra_no_windows(tmp_path):
    # Aberto uma vez "como administrador", a área ficava inacessível e o MediaFlow não abria mais.
    from mediaflow.services.execucao.supervisor import SupervisorDownloads
    supervisor = SupervisorDownloads.__new__(SupervisorDownloads)
    (tmp_path / ".mediaflow-work").mkdir(mode=0)
    try:
        supervisor._windows = True
        assert supervisor._area_de_trabalho(tmp_path) == tmp_path / ".mediaflow-work-2"
        supervisor._windows = False
        with pytest.raises(PermissionError):
            supervisor._area_de_trabalho(tmp_path)
    finally:
        (tmp_path / ".mediaflow-work").chmod(0o700)
