"""Bloqueio de conexões a endereços que não são da internet pública.

A lista de origens restringe o endereço de entrada, os extratores e os hosts
iniciais dos fluxos, mas não o destino real de cada conexão: um
redirecionamento ou uma resposta DNS pode levar a 127.0.0.1, à rede local
ou a um endereço link-local. Aqui o bloqueio é feito pelo IP já resolvido,
no momento do `connect`, por um audit hook do Python (PEP 578). Enquanto
`somente_internet()` estiver ativo, ele vale para todo socket TCP/UDP aberto
pelo processo, em qualquer thread, inclusive pelo yt-dlp, pelo urllib3 e pelo
http.client. Os fluxos aceitos são só HTTPS progressivo (`fluxo_elegivel`),
baixados pelo próprio yt-dlp em Python; o FFmpeg só mescla arquivos locais.

Processos externos não passam pelo hook, e por isso nenhum deles acessa a
rede: a inspeção de codecs busca os bytes em Python e o FFprobe lê um
arquivo local (`sondagem.py`); o Node.js só executa os scripts de desafio
que o yt-dlp entrega. Um proxy configurado no sistema (variáveis
HTTPS_PROXY etc.) é permitido. A resolução DNS em si (getaddrinfo, em C)
não passa pelo hook, só a conexão.
"""

import ipaddress
import socket
import sys
import threading
import urllib.request
from contextlib import contextmanager
from urllib.parse import urlsplit

_ativos = 0
_instalado = False
_trava = threading.Lock()
# Endereços liberados explicitamente (proxy do sistema; testes com origem local).
permitidos: set[str] = set()


_NAT64 = ipaddress.ip_network("64:ff9b::/96")


class ConexaoBloqueada(OSError):
    """Conexão a um endereço fora da internet pública."""


def ip_publico(endereco: str) -> bool:
    try:
        ip = ipaddress.ip_address(endereco.split("%", 1)[0])
    except ValueError:
        return False
    if ip.version == 6:
        # Formas que embutem um IPv4: valem as regras do IPv4 embutido.
        embutido = ip.ipv4_mapped or ip.sixtofour or (ip.teredo[1] if ip.teredo else None)
        if embutido is None and ip in _NAT64:
            embutido = ipaddress.IPv4Address(int(ip) & 0xFFFFFFFF)
        if embutido is not None:
            ip = embutido
    return ip.is_global and not ip.is_multicast


def _permitido(endereco: str) -> bool:
    return ip_publico(endereco) or endereco in permitidos


def _auditar(evento, argumentos):
    if evento != "socket.connect" or _ativos <= 0:
        return
    sock, destino = argumentos
    if getattr(sock, "family", None) not in (socket.AF_INET, socket.AF_INET6):
        return
    if isinstance(destino, tuple) and destino and not _permitido(str(destino[0])):
        if _de_socketpair():
            return
        raise ConexaoBloqueada(f"Conexão a endereço fora da internet pública bloqueada: {destino[0]}")


def _de_socketpair() -> bool:
    """No Windows, `socket.socketpair()` é emulado com uma conexão a 127.0.0.1
    (o asyncio usa isso internamente); não é acesso à rede."""
    quadro = sys._getframe(2)
    for _ in range(4):
        if quadro is None:
            return False
        if quadro.f_code.co_name in ("socketpair", "_fallback_socketpair") and quadro.f_globals.get("__name__") == "socket":
            return True
        quadro = quadro.f_back
    return False


def _proxies() -> set[str]:
    """IPs dos proxies configurados no ambiente, que podem estar na rede local."""
    enderecos = set()
    for url in urllib.request.getproxies().values():
        try:
            host = urlsplit(url if "://" in url else f"http://{url}").hostname
            if host:
                enderecos |= {info[4][0] for info in socket.getaddrinfo(host, None)}
        except (OSError, ValueError):
            continue
    return enderecos


def instalar() -> None:
    global _instalado
    with _trava:
        if not _instalado:
            permitidos.update(_proxies())
            sys.addaudithook(_auditar)
            _instalado = True


@contextmanager
def somente_internet():
    """Durante o bloco, o processo só conecta a IPs públicos."""
    global _ativos
    instalar()
    with _trava:
        _ativos += 1
    try:
        yield
    finally:
        with _trava:
            _ativos -= 1
