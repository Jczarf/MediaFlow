from pathlib import Path
import runpy

import pytest

selecionar = runpy.run_path(
    str(Path(__file__).resolve().parents[3] / "packaging/selecionar-anterior.py")
)["selecionar"]


def release(versao, revisao="1", **kwargs):
    nomes = [
        f"mediaflow-{versao}-{revisao}.x86_64.rpm",
        f"mediaflow_{versao}-{revisao}_amd64.deb",
    ]
    return {
        "tag_name": f"computador-v{versao}",
        "assets": [{"name": n, "state": "uploaded"} for n in
                   nomes + [n + ".sha256" for n in nomes]],
        **kwargs,
    }


def test_seleciona_estavel_anterior():
    android = release("0.99.0")
    android["tag_name"] = "android-v0.99.0"
    releases = [
        release("0.8.2"), release("0.10.0", "2"),
        release("0.11.0", draft=True), release("0.12.0", prerelease=True),
        release("1.0.0"), android,
    ]
    assert selecionar(releases, "1.0.0") == ("0.10.0", "2")
    assert selecionar(releases, "1.0.0", "0.8.2", "1") == ("0.8.2", "1")


def test_recusa_release_incompleta():
    incompleta = release("0.9.0")
    incompleta["assets"].pop()
    with pytest.raises(ValueError):
        selecionar([release("0.8.2"), incompleta], "1.0.0")


def test_recusa_versao_ou_revisao_invalidas():
    releases = [release("0.8.2")]
    for anterior, revisao in [("1.0.0", "1"), ("0.8.2", "2"), ("../x", "1")]:
        with pytest.raises(ValueError):
            selecionar(releases, "1.0.0", anterior, revisao)
