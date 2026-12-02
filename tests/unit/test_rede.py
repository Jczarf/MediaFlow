"""Bloqueio de conexões a endereços fora da internet pública (rede.py)."""

import socket
import threading
import urllib.error
import urllib.request
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

from mediaflow.services.motor import rede


@pytest.mark.parametrize("endereco", [
    "127.0.0.1", "127.8.9.10", "10.0.0.1", "172.16.5.4", "192.168.0.10", "169.254.169.254",
    "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255", "198.18.0.1",
    "::1", "::", "fe80::1", "fe80::1%eth0", "fc00::1", "fd12:3456::1", "ff02::1",
    "::ffff:127.0.0.1", "::ffff:192.168.1.1", "2002:c0a8:0101::1", "2002:7f00:1::1",
    "64:ff9b::a00:1", "64:ff9b::7f00:1", "2001:0:4136:e378:8000:63bf:3fff:fdd2",
    "nome-qualquer", "",
])
def test_enderecos_fora_da_internet_publica(endereco):
    assert not rede.ip_publico(endereco)


@pytest.mark.parametrize("endereco", [
    "142.250.79.46", "157.240.12.35", "8.8.8.8", "2a03:2880:f12f:83:face:b00c::25de",
    "::ffff:8.8.8.8", "64:ff9b::808:808",
])
def test_enderecos_publicos(endereco):
    assert rede.ip_publico(endereco)


class _Redireciona(BaseHTTPRequestHandler):
    destino = None

    def do_GET(self):
        if self.destino:
            self.send_response(302)
            self.send_header("Location", self.destino)
        else:
            self.send_response(200)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, *args):
        pass


@contextmanager
def servidor(host="127.0.0.1", destino=None):
    classe = type("Handler", (_Redireciona,), {"destino": destino})
    httpd = ThreadingHTTPServer((host, 0), classe)
    thread = threading.Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    try:
        yield f"http://{host}:{httpd.server_address[1]}/"
    finally:
        httpd.shutdown()
        httpd.server_close()


def test_conexao_a_loopback_e_bloqueada_so_dentro_do_bloco():
    with servidor() as url:
        with rede.somente_internet(), pytest.raises(urllib.error.URLError) as erro:
            urllib.request.urlopen(url, timeout=5)
        assert isinstance(erro.value.reason, rede.ConexaoBloqueada)
        # Fora do bloco, o processo volta ao normal.
        assert urllib.request.urlopen(url, timeout=5).status == 200


def test_bloqueio_vale_para_outras_threads():
    resultado = []
    with servidor() as url, rede.somente_internet():
        def tentar():
            try:
                urllib.request.urlopen(url, timeout=5)
                resultado.append("conectou")
            except urllib.error.URLError as erro:
                resultado.append(type(erro.reason).__name__)
        t = threading.Thread(target=tentar)
        t.start()
        t.join()
    assert resultado == ["ConexaoBloqueada"]


def test_redirecionamento_para_outro_endereco_local_e_bloqueado(monkeypatch):
    # Origem liberada (como nos testes de integração) que redireciona para
    # 127.0.0.2: a primeira conexão passa, a do redirecionamento não.
    monkeypatch.setattr(rede, "permitidos", {"127.0.0.1"})
    with servidor("127.0.0.2") as interno, servidor(destino=interno) as entrada:
        with rede.somente_internet(), pytest.raises(urllib.error.URLError) as erro:
            urllib.request.urlopen(entrada, timeout=5)
    assert isinstance(erro.value.reason, rede.ConexaoBloqueada)
    assert "127.0.0.2" in str(erro.value.reason)


def test_host_da_lista_que_resolve_para_loopback_e_bloqueado(monkeypatch):
    # DNS rebinding: o nome é de uma CDN aceita, mas a resposta aponta para a
    # máquina local. O bloqueio olha o IP da conexão, não o nome.
    with servidor() as url:
        porta = int(url.rsplit(":", 1)[1].strip("/"))
        original = socket.getaddrinfo

        def falso(host, *args, **kwargs):
            if host == "video.fna.fbcdn.net":
                return original("127.0.0.1", *args, **kwargs)
            return original(host, *args, **kwargs)

        monkeypatch.setattr(socket, "getaddrinfo", falso)
        with rede.somente_internet(), pytest.raises(urllib.error.URLError) as erro:
            urllib.request.urlopen(f"http://video.fna.fbcdn.net:{porta}/", timeout=5)
    assert isinstance(erro.value.reason, rede.ConexaoBloqueada)


def test_yt_dlp_nao_alcanca_a_rede_local():
    # Cobre o cliente HTTP do próprio yt-dlp (requests/urllib3), usado na
    # extração e no download dos fluxos.
    from yt_dlp import YoutubeDL
    from yt_dlp.networking.exceptions import TransportError

    with servidor() as url:
        opcoes = {"quiet": True, "no_warnings": True, "socket_timeout": 5}
        with rede.somente_internet(), YoutubeDL(opcoes) as ydl, pytest.raises(TransportError) as erro:
            ydl.urlopen(url)
    assert "fora da internet pública" in str(erro.value)


def test_socketpair_emulado_continua_funcionando():
    # Mesmo caminho do socket.socketpair do Windows, que conecta a 127.0.0.1.
    import socket as modulo
    with rede.somente_internet():
        a, b = modulo._fallback_socketpair() if hasattr(modulo, "_fallback_socketpair") else modulo.socketpair()
        a.sendall(b"x")
        assert b.recv(1) == b"x"
        a.close()
        b.close()
