"""Abertura do Chromium nos testes de interface, com processo e relógio simulados."""

import json
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from types import SimpleNamespace

import pytest

import navegador

ALVO = "ws://127.0.0.1/devtools/page/1"
PAGINA = [{"type": "page", "webSocketDebuggerUrl": ALVO}]


class Relogio:
    """Avança só nas esperas e dispara eventos em instantes definidos."""

    def __init__(self, eventos):
        self.agora = 0
        self.eventos = sorted(eventos.items())

    def monotonic(self):
        return self.agora

    def sleep(self, segundos):
        self.agora += segundos
        while self.eventos and self.eventos[0][0] <= self.agora:
            self.eventos.pop(0)[1]()


@pytest.fixture
def devtools():
    """Servidor /json/list com o corpo de resposta ajustável."""
    estado = SimpleNamespace(corpo=json.dumps(PAGINA))

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            corpo = estado.corpo.encode()
            self.send_response(200 if self.path == "/json/list" else 404)
            self.send_header("Content-Length", str(len(corpo)))
            self.end_headers()
            self.wfile.write(corpo)

        def log_message(self, *args):
            pass

    servidor = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    Thread(target=servidor.serve_forever, kwargs={"poll_interval": .01}, daemon=True).start()
    estado.porta = servidor.server_port
    yield estado
    servidor.shutdown()
    servidor.server_close()


def abrir(monkeypatch, perfil, eventos=None, codigo=lambda: None):
    relogio = Relogio(eventos or {})
    monkeypatch.setattr(navegador, "time", relogio)
    return relogio, lambda: navegador.aguardar_pagina(SimpleNamespace(poll=codigo), perfil)


def publicar(perfil, porta):
    (perfil / "DevToolsActivePort").write_text(f"{porta}\n/devtools/browser/abc")


@pytest.mark.parametrize("conteudo", [None, "", "4321", "4321\n", "\n/devtools/browser/abc", "x\n/devtools/browser/abc"])
def test_porta_incompleta_nao_e_usada(tmp_path, conteudo):
    if conteudo is not None:
        (tmp_path / "DevToolsActivePort").write_text(conteudo)
    assert navegador.porta_devtools(tmp_path) is None


def test_abertura_lenta_e_aceita_dentro_do_prazo(tmp_path, monkeypatch, devtools):
    devtools.corpo = "["  # resposta truncada, depois sem página e por fim pronta
    relogio, aguardar = abrir(monkeypatch, tmp_path, {
        20: lambda: publicar(tmp_path, devtools.porta),
        25: lambda: setattr(devtools, "corpo", "[]"),
        30: lambda: setattr(devtools, "corpo", json.dumps(PAGINA)),
    })
    assert aguardar() == ALVO
    assert 30 <= relogio.agora < 31


def test_processo_encerrado_falha_sem_esgotar_o_prazo(tmp_path, monkeypatch):
    saida = []
    relogio, aguardar = abrir(monkeypatch, tmp_path, {2: lambda: saida.append(21)}, lambda: saida[0] if saida else None)
    with pytest.raises(pytest.fail.Exception, match="encerrou com código 21 .*porta do DevTools não publicada"):
        aguardar()
    assert relogio.agora < 3


@pytest.mark.parametrize("corpo, etapa", [
    (None, "porta do DevTools não publicada"), ("[]", "sem página"), ("[", "sem resposta válida"),
])
def test_prazo_esgotado_informa_a_etapa(tmp_path, monkeypatch, devtools, corpo, etapa):
    if corpo is not None:
        devtools.corpo = corpo
        publicar(tmp_path, devtools.porta)
    relogio, aguardar = abrir(monkeypatch, tmp_path)
    with pytest.raises(pytest.fail.Exception, match=f"continua ativo.*{etapa}"):
        aguardar()
    assert navegador.PRAZO_ABERTURA <= relogio.agora < navegador.PRAZO_ABERTURA + 1


@pytest.mark.skipif(sys.platform != "linux", reason="O navegador de teste só é aberto no Linux")
def test_navegador_escolhe_a_porta_e_ignora_publicacao_antiga(tmp_path, monkeypatch, capsys, devtools):
    # Executável que registra os argumentos e encerra, como um Chromium que falha ao abrir.
    executavel = tmp_path / "chromium"
    executavel.write_text('#!/bin/sh\nprintf "%s\\n" "$@" >&2\nexit 21\n')
    executavel.chmod(0o700)
    monkeypatch.setenv("MEDIAFLOW_BROWSER", str(executavel))
    (tmp_path / "perfil").mkdir()
    publicar(tmp_path / "perfil", devtools.porta)

    async def app(scope, receive, send):
        assert scope["type"] == "lifespan"
        for etapa in ("startup", "shutdown"):
            await receive()
            await send({"type": f"lifespan.{etapa}.complete"})

    with pytest.raises(pytest.fail.Exception, match="encerrou com código 21 .*não publicada"):
        with navegador.servidor_e_navegador(app, tmp_path):
            pytest.fail("O navegador não deveria abrir")
    assert not (tmp_path / "perfil" / "DevToolsActivePort").exists()
    assert "--remote-debugging-port=0\n" in capsys.readouterr().out
