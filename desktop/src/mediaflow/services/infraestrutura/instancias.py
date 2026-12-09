"""Outro MediaFlow já aberto: reaproveitar, substituir ou desviar de porta.

Quem abre o MediaFlow pelo menu não vê o terminal. Por isso o lançador
resolve sozinho os casos comuns: uma versão anterior que ficou aberta, ou
uma instância que não responde direito, é encerrada com segurança e a
versão instalada assume a porta. Só se encerra um processo que se
identifica como MediaFlow, do mesmo usuário (o token do diretório de dados
autoriza o pedido) e, no recurso ao sinal, cuja linha de comando é do
MediaFlow.
"""

import json
import os
import signal
import socket
import sys
import time
from pathlib import Path
from urllib.error import URLError
from urllib.request import Request, urlopen

HOST = "127.0.0.1"


def porta_livre(porta: int) -> bool:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        # No Windows, SO_REUSEADDR permite tomar uma porta já ocupada.
        if sys.platform == "win32":
            s.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        else:
            s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            s.bind((HOST, porta))
        except OSError:
            return False
    return True


def _pedir(porta: int, caminho: str, *, token: str | None = None, metodo: str = "GET", timeout: float = 2.0):
    cabecalhos = {"Host": f"{HOST}:{porta}"}
    corpo = None
    if token:
        cabecalhos["Authorization"] = f"Bearer {token}"
    if metodo == "POST":
        cabecalhos.update({"X-MediaFlow": "1", "Content-Type": "application/json"})
        corpo = b"{}"
    pedido = Request(f"http://{HOST}:{porta}{caminho}", data=corpo, headers=cabecalhos, method=metodo)
    with urlopen(pedido, timeout=timeout) as resposta:
        return resposta.status, resposta.read()


def versao_em(porta: int, timeout: float = 2.0) -> str | None:
    """Versão do MediaFlow respondendo na porta, ou None se for outro serviço."""
    try:
        _, corpo = _pedir(porta, "/api/info", timeout=timeout)
        dados = json.loads(corpo)
    except (URLError, OSError, ValueError):
        return None
    if isinstance(dados, dict) and dados.get("nome") == "MediaFlow":
        return str(dados.get("versao"))
    return None


def saudavel(porta: int) -> bool:
    """Responde à verificação de vida e entrega os arquivos da interface (o que falta numa instância quebrada)."""
    try:
        _, corpo = _pedir(porta, "/api/health")
        if json.loads(corpo) != {"status": "ok"}:
            return False
        estado, _ = _pedir(porta, "/static/favicon.svg")
        return estado == 200
    except (URLError, OSError, ValueError):
        return False


def baixando(porta: int, token: str | None) -> bool:
    """Há um download em execução na instância (não se interrompe um download sem necessidade)."""
    if not token:
        return False
    try:
        _, corpo = _pedir(porta, "/api/fila?limite=1", token=token)
        return json.loads(corpo).get("ativa") is not None
    except (URLError, OSError, ValueError, AttributeError):
        return False


def _inode_escutando(porta: int) -> str | None:
    alvo = f"0100007F:{porta:04X}"
    try:
        linhas = Path("/proc/net/tcp").read_text().splitlines()[1:]
    except OSError:
        return None
    for linha in linhas:
        campos = linha.split()
        # Endereço local, estado 0A (LISTEN) e inode do socket.
        if len(campos) > 9 and campos[1] == alvo and campos[3] == "0A":
            return campos[9]
    return None


def pid_na_porta(porta: int) -> int | None:
    """Processo do próprio usuário que escuta na porta (Linux; os de outros usuários nem são legíveis)."""
    inode = _inode_escutando(porta)
    if inode is None:
        return None
    marca = f"socket:[{inode}]"
    for processo in Path("/proc").iterdir():
        if not processo.name.isdigit():
            continue
        try:
            for fd in (processo / "fd").iterdir():
                if os.readlink(fd) == marca:
                    return int(processo.name)
        except OSError:
            continue
    return None


def comando_do_mediaflow(argumentos: list[str]) -> bool:
    """`python -m mediaflow` ou o comando `mediaflow`; uma pasta com esse nome no caminho não basta."""
    if any(Path(a).name == "mediaflow" for a in argumentos[:2]):
        return True
    return any(a == "-m" and b.split(".")[0] == "mediaflow" for a, b in zip(argumentos, argumentos[1:]))


def e_mediaflow_do_usuario(pid: int) -> bool:
    try:
        if Path(f"/proc/{pid}").stat().st_uid != os.getuid():
            return False
        linha = Path(f"/proc/{pid}/cmdline").read_bytes().decode(errors="replace").split("\0")
    except OSError:
        return False
    return comando_do_mediaflow(linha)


def _fechar_pela_bandeja() -> bool:
    """Windows: fecha pela janela da bandeja, como o instalador (versões sem /api/encerrar)."""
    import win32con
    import win32gui
    try:
        janela = win32gui.FindWindow("MediaFlow.Tray", "MediaFlow")
        if not janela:
            return False
        win32gui.PostMessage(janela, win32con.WM_CLOSE, 0, 0)
        return True
    except win32gui.error:
        return False


def encerrar(porta: int, token: str | None, *, prazo: float = 20.0) -> bool:
    """
    Encerra o MediaFlow na porta e espera a porta ficar livre. Primeiro pede
    pela API (a instância fecha a fila e o supervisor em ordem); versões que
    não têm o pedido recebem SIGTERM (Linux) ou o fechamento da bandeja (Windows),
    que o servidor trata do mesmo jeito.
    """
    pedido_aceito = False
    if token:
        try:
            estado, _ = _pedir(porta, "/api/encerrar", token=token, metodo="POST")
            pedido_aceito = estado == 202
        except (URLError, OSError):
            pedido_aceito = False
    if not pedido_aceito and sys.platform.startswith("linux"):
        pid = pid_na_porta(porta)
        if pid is None or not e_mediaflow_do_usuario(pid):
            return False
        try:
            os.kill(pid, signal.SIGTERM)
        except OSError:
            return False
    elif not pedido_aceito and not (sys.platform == "win32" and _fechar_pela_bandeja()):
        return False
    fim = time.monotonic() + prazo
    while time.monotonic() < fim:
        if porta_livre(porta):
            return True
        time.sleep(0.2)
    return False
