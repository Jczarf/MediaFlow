"""A ficha das lojas do Linux acompanha o pacote e a versão."""

import xml.etree.ElementTree as ET
from pathlib import Path

from mediaflow import __version__

RAIZ = Path(__file__).resolve().parents[2]
LINUX = RAIZ / "packaging/linux"
FICHA = "io.github.jczarf.MediaFlow.metainfo.xml"


def _ficha():
    return ET.parse(LINUX / "mediaflow.metainfo.xml").getroot()


def test_ficha_aponta_para_o_atalho_e_o_icone_instalados():
    ficha = _ficha()
    assert ficha.findtext("id") == FICHA.removesuffix(".metainfo.xml")
    atalho = ficha.findtext("launchable")
    assert (LINUX / atalho).is_file()
    icone = ficha.findtext("icon")
    assert f"Icon={icone}\n" in (LINUX / atalho).read_text(encoding="utf-8")


def test_versao_mais_recente_da_ficha_e_a_do_pacote():
    versoes = [r.get("version") for r in _ficha().iter("release")]
    assert versoes and versoes[0] == __version__


def test_rpm_e_deb_instalam_a_ficha():
    assert f"/usr/share/metainfo/{FICHA}\n" in (LINUX / "mediaflow.spec").read_text(encoding="utf-8")
    receita = (LINUX / "construir-nativos.sh").read_text(encoding="utf-8")
    assert f'"$raiz/usr/share/metainfo/{FICHA}"' in receita
