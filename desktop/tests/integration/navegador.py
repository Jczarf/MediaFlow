"""Chromium headless via DevTools para os testes de interface, sem Selenium."""

import json
import os
import signal
import socket
import subprocess
import sys
import time
from contextlib import ExitStack, contextmanager
from pathlib import Path
from threading import Thread
from urllib.request import urlopen

import pytest
import uvicorn
from websockets.sync.client import connect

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
    with socket.socket() as reserva:
        reserva.bind(("127.0.0.1", 0))
        porta_devtools = reserva.getsockname()[1]
    registro = tmp_path / "chromium.log"
    saida = registro.open("wb")
    processo = subprocess.Popen([
        caminho, "--headless=new", "--disable-dev-shm-usage", "--no-first-run",
        f"--user-data-dir={tmp_path / 'perfil'}",
        f"--remote-debugging-port={porta_devtools}", "--remote-debugging-address=127.0.0.1",
        f"--window-size={largura},{altura}", "about:blank",
    ], stdout=subprocess.DEVNULL, stderr=saida, start_new_session=True)

    def alvo():
        try:
            with urlopen(f"http://127.0.0.1:{porta_devtools}/json/list", timeout=1) as r:
                return next((x["webSocketDebuggerUrl"] for x in json.load(r) if x["type"] == "page"), None)
        except OSError:
            return None

    thread.start()
    recursos = ExitStack()
    try:
        esperar(lambda: servidor.started)
        conexao = recursos.enter_context(connect(esperar(alvo), open_timeout=10, max_size=10_000_000))
        pagina = Pagina(conexao)
        pagina.cdp("Page.enable")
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
