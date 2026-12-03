"""Encerrar o programa pela interface, com o servidor real e um Chromium headless (MEDIAFLOW_BROWSER)."""

from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from navegador import servidor_e_navegador

from mediaflow.app import criar_app


def test_encerrar_pela_interface(tmp_path):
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
        p.js("document.getElementById('encerrar-mediaflow').click()")
        p.esperar("return document.getElementById('encerrado').open")
        assert pedidos == [True]
        # Só a mensagem final: nada de "sem resposta" atrás dela.
        assert p.js("return [...document.body.children].filter(e => e.id !== 'encerrado' && e.offsetParent).length") == 0
        assert p.js("return window.violacoesCsp") == []
