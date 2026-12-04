"""Testes de integração do supervisor e da proteção local no Windows."""

from contextlib import contextmanager
from inspect import getsource
from pathlib import Path
import socket
import subprocess
import sys
import time
from urllib.request import build_opener, HTTPCookieProcessor

import pytest

from mediaflow.domain.tarefas import EstadoTarefa, TarefaDownload
from mediaflow.repositories.tarefas import RepositorioTarefas
from mediaflow.services.execucao.supervisor import ErroSupervisor, SupervisorDownloads
from mediaflow.services.infraestrutura.privado import preparar_diretorio
from mediaflow.services.infraestrutura.sessao import carregar_ou_criar, ler_token

pytestmark = pytest.mark.skipif(sys.platform != "win32", reason="Exige Job Objects e NTFS no Windows")

URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"

SCRIPT_WORKER = r"""
import subprocess
import sys
import time
from pathlib import Path
from mediaflow.services.execucao import worker

def baixar(url, formato, destino, **_):
    filho = subprocess.Popen(
        [sys.executable, "-c", "import time; time.sleep(60)"],
        creationflags=subprocess.CREATE_NO_WINDOW,
    )
    Path(destino, "filho.pid").write_text(str(filho.pid), encoding="ascii")
    time.sleep(60)

worker.executar_download = baixar
raise SystemExit(worker.main())
"""


class SupervisorTeste(SupervisorDownloads):
    def _comando(self, registro, pasta, escrita):
        original = super()._comando(registro, pasta, escrita)
        return [sys.executable, "-c", SCRIPT_WORKER, *original[3:]]


def esperar(condicao, *, segundos=15):
    fim = time.monotonic() + segundos
    while time.monotonic() < fim:
        if condicao():
            return
        time.sleep(.04)
    pytest.fail("Condição não alcançada no Windows.")


@contextmanager
def _filho(pasta):
    import win32api
    import win32con
    esperar(lambda: pasta.exists() and pasta.read_text().isdecimal())
    handle = win32api.OpenProcess(win32con.SYNCHRONIZE, False, int(pasta.read_text()))
    try:
        yield handle
    finally:
        handle.Close()


def test_bloqueio_exclusivo_windows(tmp_path):
    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    with SupervisorDownloads(repo, tmp_path / "downloads"):
        with pytest.raises(ErroSupervisor, match="Já existe um supervisor"):
            SupervisorDownloads(repo, tmp_path / "downloads")
    with SupervisorDownloads(repo, tmp_path / "downloads"):
        pass


def test_cancelar_encerra_tambem_descendente_windows(tmp_path):
    import win32event
    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    destino = tmp_path / "downloads"
    with SupervisorTeste(repo, destino) as supervisor:
        tarefa = supervisor.criar_tarefa(TarefaDownload.criar(URL, "mp4-144")).tarefa
        supervisor.ciclo()
        pasta = destino / ".mediaflow-work" / tarefa.id.hex
        with _filho(pasta / "filho.pid") as filho:
            supervisor.cancelar(tarefa.id)
            supervisor.executar_ate_ocioso(timeout=12)
            assert win32event.WaitForSingleObject(filho, 0) == win32event.WAIT_OBJECT_0
        assert repo.obter(tarefa.id).tarefa.estado == EstadoTarefa.CANCELADO
        assert not pasta.exists()


def test_queda_do_supervisor_encerra_job_e_recupera_fila_windows(tmp_path):
    import win32event
    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    destino = tmp_path / "downloads"
    tarefa = repo.criar(TarefaDownload.criar(URL, "mp4-144")).tarefa
    pasta = destino / ".mediaflow-work" / tarefa.id.hex
    implementacao = """
import sys
import time
from pathlib import Path
from mediaflow.repositories.tarefas import RepositorioTarefas
from mediaflow.services.execucao.supervisor import SupervisorDownloads
SCRIPT_WORKER = sys.argv[3]
""" + getsource(SupervisorTeste) + """
with SupervisorTeste(RepositorioTarefas(Path(sys.argv[1])), Path(sys.argv[2])) as supervisor:
    supervisor.ciclo()
    time.sleep(60)
"""
    processo = subprocess.Popen(
        [sys.executable, "-c", implementacao, str(repo.caminho), str(destino), SCRIPT_WORKER],
        stdout=subprocess.DEVNULL, stderr=subprocess.PIPE,
        creationflags=subprocess.CREATE_NO_WINDOW,
    )
    try:
        with _filho(pasta / "filho.pid") as filho:
            processo.kill()
            processo.wait(timeout=10)
            assert win32event.WaitForSingleObject(filho, 10000) == win32event.WAIT_OBJECT_0
        with SupervisorDownloads(repo, destino):
            assert repo.obter(tarefa.id).tarefa.estado == EstadoTarefa.INTERROMPIDO
            assert not pasta.exists()
    finally:
        if processo.poll() is None:
            processo.kill()
            processo.wait(timeout=10)
        processo.stderr.close()


def test_sessao_tem_acl_privada_windows(tmp_path):
    import win32security
    from mediaflow.services.infraestrutura.privado_windows import sid_usuario

    dados = tmp_path / "dados"
    preparar_diretorio(dados)
    token = carregar_ou_criar(dados)
    assert ler_token(dados) == token
    esperado = {win32security.ConvertSidToStringSid(sid_usuario()), "S-1-5-18"}
    for caminho in (dados, dados / "sessao.token"):
        descritor = win32security.GetNamedSecurityInfo(
            str(caminho), win32security.SE_FILE_OBJECT, win32security.DACL_SECURITY_INFORMATION
        )
        acl = descritor.GetSecurityDescriptorDacl()
        assert {win32security.ConvertSidToStringSid(acl.GetAce(i)[2]) for i in range(acl.GetAceCount())} == esperado


def test_diretorio_e_arquivo_publicado_dao_acesso_ao_usuario_windows(tmp_path):
    # Aberto uma vez "como administrador", o mode=0o700 do Python excluía a própria pessoa na vez seguinte.
    import win32security
    from mediaflow.services.infraestrutura.privado import criar_diretorio, publicar_permissoes
    from mediaflow.services.infraestrutura.privado_windows import sid_usuario

    def acl(caminho):
        descritor = win32security.GetNamedSecurityInfo(
            str(caminho), win32security.SE_FILE_OBJECT, win32security.DACL_SECURITY_INFORMATION)
        return descritor, descritor.GetSecurityDescriptorDacl()

    trabalho = tmp_path / "trabalho"
    criar_diretorio(trabalho)
    _, lista = acl(trabalho)
    assert sid_usuario() in [lista.GetAce(i)[2] for i in range(lista.GetAceCount())]
    arquivo = trabalho / "media.mp4"
    arquivo.write_bytes(b"x")
    final = tmp_path / "media.mp4"
    arquivo.rename(final)
    publicar_permissoes(final)
    descritor, lista = acl(final)
    assert not descritor.GetSecurityDescriptorControl()[0] & win32security.SE_DACL_PROTECTED
    assert lista.GetAceCount() and all(
        lista.GetAce(i)[0][1] & win32security.INHERITED_ACE for i in range(lista.GetAceCount()))


def test_cli_inicia_servidor_local_windows(tmp_path, monkeypatch):
    from mediaflow.__main__ import mediaflow_em, porta_livre

    monkeypatch.setenv("LOCALAPPDATA", str(tmp_path))
    monkeypatch.delenv("MEDIAFLOW_DATA_DIR", raising=False)
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        porta = s.getsockname()[1]
    dados = tmp_path / "MediaFlow"
    log = tmp_path / "servidor.log"
    with log.open("wb") as saida:
        processo = subprocess.Popen(
            [sys.executable, "-m", "mediaflow", "--porta", str(porta), "--sem-navegador"],
            stdout=saida, stderr=subprocess.STDOUT,
            creationflags=subprocess.CREATE_NO_WINDOW,
        )
        try:
            esperar(lambda: processo.poll() is not None or mediaflow_em(porta, timeout=0.5), segundos=30)
            assert processo.poll() is None, "O servidor encerrou durante a inicialização."
            assert not porta_livre(porta)
            base = f"http://127.0.0.1:{porta}"
            navegador = build_opener(HTTPCookieProcessor())
            with navegador.open(f"{base}/?token={ler_token(dados)}", timeout=5) as resposta:
                assert resposta.status == 200 and "token=" not in resposta.url
            with navegador.open(f"{base}/api/motor", timeout=5) as resposta:
                assert resposta.status == 200
        finally:
            if processo.poll() is None:
                processo.terminate()
                processo.wait(timeout=10)
