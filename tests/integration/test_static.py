import struct
from html.parser import HTMLParser
from xml.etree import ElementTree

import pytest


ARQUIVOS_CSS = [
    "base",
    "layout",
    "componentes",
    "media",
    "downloads",
    "dialogos",
    "origens",
]

ARQUIVOS_JS = [
    "atualizacao", "app",
    "api",
    "apresentacao",
    "info",
    "media",
    "formatos",
    "formatacao",
    "downloads",
    "biblioteca", "biblioteca-item", "fila-apresentacao", "miniatura",
    "menu",
    "paineis",
    "notificacoes",
    "configuracoes",
    "player",
    "origens",
    "playlist",
    "trecho",
    "avisos", "mensagens", "navegador",
]


class RecursosHTML(HTMLParser):
    def __init__(self):
        super().__init__()

        self.icones = []
        self.css = []
        self.js = []

    def handle_starttag(self, tag, attrs):
        atributos = dict(attrs)

        if tag == "link" and atributos.get("rel") == "icon":
            self.icones.append(atributos.get("href"))

        if tag == "link" and atributos.get("rel") == "stylesheet":
            self.css.append(atributos.get("href"))

        if tag == "script" and atributos.get("src"):
            self.js.append((
                atributos.get("type"),
                atributos["src"],
            ))


@pytest.mark.parametrize("arquivo", ARQUIVOS_CSS)
def test_arquivo_css(client, arquivo):
    resposta = client.get(f"/static/css/{arquivo}.css")

    assert resposta.status_code == 200
    assert "text/css" in resposta.headers["content-type"]
    assert resposta.content.strip()


@pytest.mark.parametrize("arquivo", ARQUIVOS_JS)
def test_arquivo_javascript(client, arquivo):
    resposta = client.get(f"/static/js/{arquivo}.js")

    assert resposta.status_code == 200
    assert "javascript" in resposta.headers["content-type"]
    assert resposta.content.strip()


def test_referencias_html(client):
    resposta = client.get("/")

    assert resposta.status_code == 200

    recursos = RecursosHTML()
    recursos.feed(resposta.text)

    assert recursos.css == [
        f"/static/css/{arquivo}.css"
        for arquivo in ARQUIVOS_CSS
    ]

    assert recursos.js == [
        ("module", "/static/js/app.js"),
        # Sem módulos: avisa em navegadores que não rodam o restante.
        (None, "/static/js/navegador.js"),
    ]


@pytest.mark.parametrize("caminho", [
    "/static/app.js",
    "/static/style.css",
    "/static/js/produto.js",
])
def test_arquivos_obsoletos(client, caminho):
    resposta = client.get(caminho)

    assert resposta.status_code == 404


def test_favicons_declarados_e_servidos(client):
    recursos = RecursosHTML()
    recursos.feed(client.get("/").text)
    # A versão no endereço faz o navegador trocar o ícone da aba depois de uma atualização.
    from mediaflow import __version__
    assert recursos.icones == [f"/static/favicon.ico?v={__version__}", f"/static/favicon.svg?v={__version__}"]

    svg = client.get(recursos.icones[1])
    assert svg.status_code == 200
    assert svg.headers["content-type"].startswith("image/svg+xml")
    raiz = ElementTree.fromstring(svg.content)
    assert raiz.tag == "{http://www.w3.org/2000/svg}svg"
    assert raiz.attrib["viewBox"] == "0 0 32 32"

    ico = client.get(recursos.icones[0])
    assert ico.status_code == 200
    assert ico.headers["content-type"].startswith("image/")
    reservado, tipo, total = struct.unpack_from("<HHH", ico.content)
    assert (reservado, tipo, total) == (0, 1, 3)
    tamanhos = set()
    for i in range(total):
        largura, altura, _, _, _, _, tamanho, offset = struct.unpack_from(
            "<BBBBHHII", ico.content, 6 + i * 16,
        )
        tamanhos.add((largura, altura))
        assert tamanho > 0
        assert offset + tamanho <= len(ico.content)
    assert tamanhos == {(16, 16), (32, 32), (48, 48)}


def test_modulos_importados_existem(client):
    """Todo import relativo entre módulos JS aponta para um arquivo servido."""
    import re
    for arquivo in ARQUIVOS_JS:
        codigo = client.get(f"/static/js/{arquivo}.js").text
        for alvo in re.findall(r'from "\./([\w-]+)\.js"', codigo):
            assert alvo in ARQUIVOS_JS, f"{arquivo}.js importa {alvo}.js, ausente da lista"
            assert client.get(f"/static/js/{alvo}.js").status_code == 200


def test_icones_usados_existem_no_sprite(client):
    """Ícones referenciados no HTML e no JS (<use href="#i-…">, icone("…")) existem no sprite."""
    import re
    html = client.get("/").text
    definidos = set(re.findall(r'<symbol id="i-([\w-]+)"', html))
    usados = set(re.findall(r'href="#i-([\w-]+)"', html))
    for arquivo in ARQUIVOS_JS:
        codigo = client.get(f"/static/js/{arquivo}.js").text
        usados |= set(re.findall(r'icone\(\s*"([\w-]+)"', codigo))
        usados |= set(re.findall(r'icone:\s*"([\w-]+)"', codigo))
    assert usados - definidos == set(), usados - definidos
