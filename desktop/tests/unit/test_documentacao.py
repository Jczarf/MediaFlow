"""Valida a documentação e distingue código em desenvolvimento de releases publicadas."""

import re
import runpy
from pathlib import Path

from mediaflow import __version__

RAIZ = Path(__file__).resolve().parents[3]


def test_links_de_download_acompanham_as_versoes():
    readme = (RAIZ / "README.md").read_text(encoding="utf-8")
    gradle = (RAIZ / "android/app/build.gradle.kts").read_text(encoding="utf-8")
    changelog = (RAIZ / "CHANGELOG.md").read_text(encoding="utf-8")
    android = re.search(r'versionName = "([^"]+)"', gradle)[1]

    def numero(versao):
        return tuple(map(int, versao.split(".")))

    publicadas = {}
    for plataforma, atual in (("computador", __version__), ("android", android)):
        encontradas = set(re.findall(rf"{plataforma}-v([\d.]+\d)", readme))
        assert len(encontradas) == 1
        publicada = encontradas.pop()
        publicadas[plataforma] = publicada
        assert numero(publicada) <= numero(atual)
        if publicada != atual:
            assert re.search(
                rf"^## .*{plataforma} {re.escape(atual)}.*não publicada",
                changelog, re.M | re.I,
            ), f"{plataforma}: versão do código diverge sem registro no CHANGELOG"
    arquivos = re.findall(r"/releases/download/([^/]+)/([^)\s]+)", readme)
    assert len(arquivos) == 5
    assert {Path(nome).suffix for _, nome in arquivos} == {
        ".exe", ".rpm", ".deb", ".AppImage", ".apk"
    }
    for tag, nome in arquivos:
        plataforma = "android" if nome.endswith(".apk") else "computador"
        assert tag == f"{plataforma}-v{publicadas[plataforma]}"
        assert publicadas[plataforma] in nome or (plataforma == "computador" and nome == "MediaFlow-Windows.exe")
    for nome in ("windows", "linux", "android"):
        guia = (RAIZ / f"docs/usuario/instalar-{nome}.md").read_text(encoding="utf-8")
        versao = publicadas["android" if nome == "android" else "computador"]
        versoes_guia = set(re.findall(r"(?i)mediaflow[-_](\d+\.\d+\.\d+)", guia))
        if nome == "windows" and "MediaFlow-Windows.exe" in guia:
            assert versoes_guia <= {versao}
        else:
            assert versoes_guia == {versao}
        assert "../../README.md#baixar" in guia
        assert "/releases/download/" not in guia


def test_links_internos_existem():
    """Executa o verificador canônico sobre todos os Markdown, inclusive subdiretórios."""
    verificar = runpy.run_path(str(RAIZ / "packaging/conferir-documentacao.py"))
    verificar["conferir"]()
