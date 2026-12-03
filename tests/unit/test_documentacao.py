"""A página inicial e o guia apontam para as versões do código."""

import re
from pathlib import Path

from mediaflow import __version__

RAIZ = Path(__file__).resolve().parents[2]


def test_links_de_download_acompanham_as_versoes():
    readme = (RAIZ / "README.md").read_text(encoding="utf-8")
    gradle = (RAIZ / "android/app/build.gradle.kts").read_text(encoding="utf-8")
    android = re.search(r'versionName = "([^"]+)"', gradle)[1]
    assert set(re.findall(r"computador-v([\d.]+\d)", readme)) == {__version__}
    assert set(re.findall(r"android-v([\d.]+\d)", readme)) == {android}
    arquivos = re.findall(r"/releases/download/[^/]+/([^)\s]+)", readme)
    assert len(arquivos) == 5
    for nome in arquivos:
        assert (android if nome.endswith(".apk") else __version__) in nome
    for nome, versao in (("windows", __version__), ("linux", __version__), ("android", android)):
        guia = (RAIZ / f"docs/instalar-{nome}.md").read_text(encoding="utf-8")
        assert set(re.findall(r"(?i)mediaflow[-_](\d+\.\d+\.\d+)", guia)) == {versao}
        assert set(re.findall(r"/releases/download/\w+-v([\d.]+\d)", guia)) == {versao}


def _ancora(titulo):
    """Âncora que o GitHub dá a um título."""
    texto = re.sub(r"<[^>]+>|[`*]", "", titulo).strip().lower()
    return re.sub(r"[^\w\- ]", "", texto).replace(" ", "-")


def test_links_internos_existem():
    """Arquivo e título de cada link dos guias, para a pessoa nunca cair numa página que não existe."""
    paginas = [RAIZ / "README.md", *sorted((RAIZ / "docs").glob("*.md"))]
    ancoras = {p: {_ancora(t) for t in re.findall(r"^#+ (.+)$", p.read_text(encoding="utf-8"), re.M)} for p in paginas}
    for pagina in paginas:
        texto = re.sub(r"```.*?```", "", pagina.read_text(encoding="utf-8"), flags=re.S)
        destinos = re.findall(r"\]\(([^)\s]+)\)", texto) + re.findall(r'(?:src|srcset|href)="([^"]+)"', texto)
        for destino in destinos:
            if re.match(r"[a-z]+:", destino):
                continue
            caminho, _, ancora = destino.partition("#")
            alvo = (pagina.parent / caminho).resolve() if caminho else pagina
            assert alvo.exists(), f"{pagina.name}: {destino}"
            if ancora and alvo in ancoras:
                assert ancora in ancoras[alvo], f"{pagina.name}: {destino}"
