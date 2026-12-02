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
    guia = (RAIZ / "docs/uso.md").read_text(encoding="utf-8")
    assert set(re.findall(r"(?i)mediaflow[-_](\d+\.\d+\.\d+)", guia)) == {__version__}
