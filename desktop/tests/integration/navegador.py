"""Chromium headless via DevTools para os testes de interface, sem Selenium."""

import json
import os
import signal
import socket
import subprocess
import sys
import time
from contextlib import ExitStack, contextmanager
from http.client import HTTPException
from pathlib import Path
from threading import Thread
from urllib.request import urlopen

import pytest
import uvicorn
from websockets.sync.client import connect

# Vale só para abrir o Chromium, que pode demorar mais na primeira vez, com o disco frio.
PRAZO_ABERTURA = 60

# Registra violações da Content-Security-Policy em cada documento carregado.
VIGIAR_CSP = """
window.violacoesCsp = [];
document.addEventListener('securitypolicyviolation', e =>
    window.violacoesCsp.push(e.violatedDirective + ' ' + (e.blockedURI || 'inline')));
"""


def chromium():
    caminho = os.environ.get("MEDIAFLOW_BROWSER")
    if sys.platform != "linux" or not caminho:
        pytest.skip("Defina MEDIAFLOW_BROWSER com um Chromium headless disponível no Linux.")
    if not Path(caminho).is_file() or not os.access(caminho, os.X_OK):
        pytest.fail(f"MEDIAFLOW_BROWSER não é um executável: {caminho}")
    return caminho


def esperar(condicao, timeout=15, descricao="Condição não alcançada no navegador."):
    fim = time.monotonic() + timeout
    while time.monotonic() < fim:
        resultado = condicao()
        if resultado:
            return resultado
        time.sleep(.1)
    pytest.fail(descricao)


def porta_devtools(perfil):
    """Porta que o Chromium publicou no perfil, ou None enquanto não houver uma completa."""
    try:
        porta, caminho = (perfil / "DevToolsActivePort").read_text().split("\n")[:2]
    except (OSError, ValueError):
        return None
    return int(porta) if porta.isdecimal() and caminho.startswith("/devtools/browser/") else None


def aguardar_pagina(processo, perfil, prazo=PRAZO_ABERTURA):
    """Espera o WebSocket da página inicial; falha logo se o Chromium encerrar antes."""
    inicio = time.monotonic()
    etapa = "porta do DevTools não publicada"
    while True:
        codigo = processo.poll()
        decorrido = time.monotonic() - inicio
        if codigo is not None:
            pytest.fail(f"O Chromium encerrou com código {codigo} após {decorrido:.1f} s: {etapa}.")
        if decorrido >= prazo:
            pytest.fail(f"O Chromium continua ativo, mas não abriu em {prazo} s: {etapa}.")
        porta = porta_devtools(perfil)
        if porta:
            try:
                with urlopen(f"http://127.0.0.1:{porta}/json/list", timeout=min(1, prazo - decorrido)) as r:
                    for alvo in json.load(r):
                        if alvo["type"] == "page":
                            return alvo["webSocketDebuggerUrl"]
                etapa = f"DevTools na porta {porta} sem página"
            except (OSError, HTTPException, ValueError) as erro:
                etapa = f"DevTools na porta {porta} sem resposta válida ({erro!r})"
        time.sleep(.1)


class Pagina:
    def __init__(self, conexao):
        self._conexao = conexao
        self._sequencia = 0

    def cdp(self, metodo, parametros=None):
        self._sequencia += 1
        self._conexao.send(json.dumps({"id": self._sequencia, "method": metodo, "params": parametros or {}}))
        prazo = time.monotonic() + 10
        while time.monotonic() < prazo:
            resposta = json.loads(self._conexao.recv(timeout=max(.01, prazo - time.monotonic())))
            if resposta.get("id") == self._sequencia:
                if "error" in resposta:
                    raise RuntimeError(resposta["error"])
                return resposta.get("result", {})
        raise TimeoutError(metodo)

    def js(self, script, *args):
        resultado = self.cdp("Runtime.evaluate", {
            "expression": "(function(){" + script + "}).apply(null," + json.dumps(list(args)) + ")",
            "returnByValue": True, "awaitPromise": True,
        })
        if "exceptionDetails" in resultado:
            raise RuntimeError(resultado["exceptionDetails"])
        return resultado.get("result", {}).get("value")

    def esperar(self, script, *args, timeout=15):
        return esperar(lambda: self.js(script, *args), timeout, f"Não alcançado: {script}")


@contextmanager
def servidor_e_navegador(app, tmp_path, largura=1536, altura=1024, *, encerramento_real=False):
    """Sobe o app numa porta livre e um Chromium apontado para ela."""
    caminho = chromium()
    sock = socket.socket()
    sock.bind(("127.0.0.1", 0))
    base = f"http://127.0.0.1:{sock.getsockname()[1]}"
    servidor = uvicorn.Server(uvicorn.Config(app, log_level="warning", proxy_headers=False))
    if encerramento_real:
        app.state.encerrar = lambda: setattr(servidor, "should_exit", True)
    thread = Thread(target=servidor.run, kwargs={"sockets": [sock]}, daemon=True)
    perfil = tmp_path / "perfil"
    # O Chromium não apaga o arquivo de uma execução anterior no mesmo perfil.
    (perfil / "DevToolsActivePort").unlink(missing_ok=True)
    registro = tmp_path / "chromium.log"
    saida = registro.open("wb")
    processo = subprocess.Popen([
        caminho, "--headless=new", "--disable-dev-shm-usage", "--no-first-run",
        f"--user-data-dir={perfil}",
        # Porta 0: o próprio Chromium reserva a porta e a publica no perfil.
        "--remote-debugging-port=0", "--remote-debugging-address=127.0.0.1",
        # Um servidor não tem mouse, e sem ele a interface não mostra o que depende do ponteiro.
        "--blink-settings=primaryHoverType=2,availableHoverTypes=2,primaryPointerType=4,availablePointerTypes=4",
        f"--window-size={largura},{altura}", "about:blank",
    ], stdout=subprocess.DEVNULL, stderr=saida, start_new_session=True)

    thread.start()
    recursos = ExitStack()
    try:
        esperar(lambda: servidor.started)
        conexao = recursos.enter_context(connect(aguardar_pagina(processo, perfil), open_timeout=10, max_size=10_000_000))
        pagina = Pagina(conexao)
        pagina.cdp("Page.enable")
        # Sem isto, o que a página salva iria para a pasta Downloads de quem roda os testes.
        pagina.cdp("Page.setDownloadBehavior", {"behavior": "allow", "downloadPath": str(tmp_path / "baixados")})
        pagina.cdp("Runtime.enable")
        pagina.cdp("Page.addScriptToEvaluateOnNewDocument", {"source": VIGIAR_CSP})
        pagina.cdp("Emulation.setDeviceMetricsOverride",
                   {"width": largura, "height": altura, "deviceScaleFactor": 1, "mobile": False})
        yield pagina, base
    except BaseException:
        if registro.exists():
            print("Saída do Chromium (fim):", registro.read_text(errors="replace")[-4000:], sep="\n")
        raise
    finally:
        recursos.close()
        try:
            os.killpg(processo.pid, signal.SIGTERM)
            processo.wait(timeout=5)
        except ProcessLookupError:
            pass
        except subprocess.TimeoutExpired:
            os.killpg(processo.pid, signal.SIGKILL)
            processo.wait(timeout=5)
        saida.close()
        servidor.should_exit = True
        thread.join(timeout=20)
        sock.close()
