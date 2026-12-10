"""Atualização no navegador real, sem consultar ou baixar uma release externa."""

import json
from datetime import UTC, datetime
from unittest.mock import patch

from conftest import TOKEN
from navegador import chromium, servidor_e_navegador
from mediaflow.app import criar_app
from mediaflow.services.infraestrutura.atualizacao import Atualizacoes


def test_consulta_silenciosa_abre_versao_nova_sem_confirmar_download(tmp_path):
    chromium()
    agora = datetime(2027, 1, 10, 12, tzinfo=UTC)
    url_media = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    release = {
        "tag_name": "computador-v1.0.0",
        "draft": False,
        "prerelease": False,
        "published_at": "2027-01-09T10:00:00Z",
        "body": "## Destaques\n- Release sintética de teste.",
        "assets": [{"name": "mediaflow-1.0.0-1.x86_64.rpm", "state": "uploaded", "size": 1000}],
    }
    chamadas = []

    def buscar(url):
        chamadas.append(url)
        return json.dumps([release]).encode()

    def atualizador(pasta):
        return Atualizacoes(pasta, buscar=buscar, agora=lambda: agora, atual="0.8.2", formato="rpm")

    app = criar_app(tmp_path / "dados", token=TOKEN)
    with patch("mediaflow.app.Atualizacoes", side_effect=atualizador):
        with servidor_e_navegador(app, tmp_path, largura=390, altura=844) as (p, base):
            def tecla(nome: str, codigo: int, modificadores: int = 0) -> None:
                dados = {"key": nome, "code": nome, "windowsVirtualKeyCode": codigo, "modifiers": modificadores}
                p.cdp("Input.dispatchKeyEvent", {"type": "rawKeyDown", **dados})
                p.cdp("Input.dispatchKeyEvent", {"type": "keyUp", **dados})

            def verificar_volta_do_foco(origem: str, destino: str, modificadores: int = 0) -> None:
                p.js("document.getElementById(arguments[0]).focus()", origem)
                assert p.js("return document.activeElement.id") == origem
                # Ao cruzar o limite do modal nativo, o foco pode passar pela interface do Chromium.
                for _ in range(3):
                    tecla("Tab", 9, modificadores)
                    if p.js("return document.activeElement.id") == destino:
                        return
                    assert p.js(
                        "return document.activeElement === document.body || "
                        "document.activeElement === document.getElementById('atualizacao')"
                    )
                assert p.js("return document.activeElement.id") == destino

            p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
            p.cdp("Page.bringToFront")
            p.esperar("return document.querySelector('#termos')?.open")
            assert chamadas == []
            p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
            p.esperar("return document.querySelector('#sobre')?.open")
            p.js("document.querySelector('#url-media').value = arguments[0]", url_media)
            p.js("document.querySelector('#continuar-sobre').click()")
            p.esperar("return document.querySelector('#atualizacao').open")
            assert len(chamadas) == 1
            assert p.js("return document.activeElement.id") == "titulo-atualizacao"
            tecla("Tab", 9)
            assert p.js("return document.activeElement.closest('#atualizacao') !== null")
            assert p.js("return document.querySelector('#atualizacao').matches(':modal')")
            verificar_volta_do_foco("fechar-atualizacao", "pagina-atualizacao", modificadores=8)
            verificar_volta_do_foco("pagina-atualizacao", "fechar-atualizacao")
            assert p.js("return document.querySelector('#titulo-atualizacao').textContent") == "MediaFlow 1.0.0"
            assert p.js("return document.querySelector('#baixar-atualizacao').href").endswith("/mediaflow-1.0.0-1.x86_64.rpm")
            # Bloqueia deliberadamente a navegação: acionar o link não transfere o RPM.
            p.js("const link = document.querySelector('#baixar-atualizacao'); link.addEventListener('click', e => e.preventDefault(), {once: true}); link.click()")
            p.esperar("return document.querySelector('#selo-atualizacao').textContent === 'Instalação não confirmada'")
            assert p.js("return document.querySelector('#texto-atualizacao').textContent.includes('Confirme no navegador')")
            p.js("document.querySelector('#tentar-atualizacao').click()")
            p.esperar("return document.querySelector('#titulo-atualizacao').textContent === 'MediaFlow 1.0.0'")
            assert len(chamadas) >= 2
            tecla("Escape", 27)
            p.esperar("return !document.querySelector('#atualizacao').open")
            assert p.js("return document.querySelector('#url-media').value") == url_media
            p.js("document.querySelector('#ver-novidades-atualizacao').click()")
            p.esperar("return document.querySelector('#atualizacao').open")
            p.js("document.querySelector('#fechar-atualizacao').click()")
            p.esperar("return !document.querySelector('#atualizacao').open")
            assert p.js("return document.querySelector('#url-media').value") == url_media
            assert p.js("return document.documentElement.scrollWidth <= innerWidth + 1")
            assert p.js("return window.violacoesCsp") == []
