"""Encerrar o programa pela interface, com o servidor real e um Chromium headless (MEDIAFLOW_BROWSER)."""

from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from navegador import chromium, esperar, servidor_e_navegador
from urllib.request import urlopen

from mediaflow.app import criar_app


def test_encerrar_pela_interface(tmp_path):
    chromium()
    dados = tmp_path / "dados"
    with TestClient(criar_app(dados, token=TOKEN), base_url="http://127.0.0.1:8000", client=("127.0.0.1", 50000),
                    headers={"X-MediaFlow": "1", **AUTORIZACAO}) as c:
        aceitar_termos(c)
        c.post("/api/sobre", json={"ocultar": True})
    app = criar_app(dados, token=TOKEN)
    pedidos = []
    app.state.encerrar = lambda: pedidos.append(True)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        p.cdp("Page.navigate", {"url": f"{base}/?token={TOKEN}"})
        p.esperar("return document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'")
        assert p.js("return document.getElementById('navegador-antigo').hidden")
        p.js("document.getElementById('abrir-configuracoes').click()")
        p.esperar("return document.getElementById('configuracoes').matches(':popover-open')")
        # Simula o navegador que não permite fechar uma guia aberta pelo sistema.
        p.js("window.tentativasFechar = 0; window.close = () => { window.tentativasFechar++; }")
        p.js("document.getElementById('encerrar-mediaflow').click()")
        p.esperar("return document.getElementById('encerrado').open")
        assert pedidos == [True]
        p.esperar("return window.tentativasFechar === 1")
        assert p.js("""const d=document.getElementById('encerrado'), r=d.getBoundingClientRect();
            return d.parentElement === document.body && r.width > 0 && r.height > 0 &&
                r.top >= 0 && r.bottom <= innerHeight &&
                document.elementFromPoint(r.x+r.width/2,r.y+r.height/2)?.closest('#encerrado') === d""")
        assert p.js("return document.getElementById('encerrado').innerText.includes('Ctrl+W')")
        p.js("document.getElementById('fechar-aba-mediaflow').click()")
        assert p.js("return window.tentativasFechar") == 2

        # Só a mensagem final: nada de "sem resposta" atrás dela.
        assert p.js("return [...document.body.children].filter(e => e.id !== 'encerrado' && e.offsetParent).length") == 0
        assert p.js("return window.violacoesCsp") == []

def test_encerrar_fecha_aba_aberta_por_script_e_para_servidor(tmp_path):
    chromium()
    dados = tmp_path / "dados"
    with TestClient(criar_app(dados, token=TOKEN), base_url="http://127.0.0.1:8000", client=("127.0.0.1", 50000),
                    headers={"X-MediaFlow": "1", **AUTORIZACAO}) as c:
        aceitar_termos(c)
        c.post("/api/sobre", json={"ocultar": True})
    app = criar_app(dados, token=TOKEN)
    with servidor_e_navegador(app, tmp_path, encerramento_real=True) as (p, base):
        p.cdp("Page.navigate", {"url": f"{base}/?token={TOKEN}"})
        p.esperar("return document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'")
        p.cdp("Runtime.evaluate", {"expression": "window.abaTeste = window.open(location.href, 'mediaflow-teste')", "userGesture": True})
        p.esperar("return window.abaTeste && window.abaTeste.document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'")
        p.js("window.abaTeste.document.getElementById('abrir-configuracoes').click()")
        p.esperar("return window.abaTeste.document.getElementById('configuracoes').matches(':popover-open')")
        p.js("window.abaTeste.document.getElementById('encerrar-mediaflow').click()")
        p.esperar("return window.abaTeste.closed")
        assert p.js("return !window.closed")
        def parou():
            try:
                with urlopen(base + "/", timeout=.5):
                    return False
            except OSError as erro:
                return getattr(erro, "code", None) is None
        esperar(parou, timeout=20, descricao="Servidor permaneceu ativo após encerrar.")
