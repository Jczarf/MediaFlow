import hashlib
import runpy
from pathlib import Path

import pytest

CONFERIR = runpy.run_path(
    str(Path(__file__).resolve().parents[3] / "packaging/conferir-candidato.py")
)["conferir"]
COMMIT = "a" * 40
VERSAO = "1.2.3"


@pytest.fixture
def candidato(tmp_path):
    nomes = [
        "MediaFlow-1.2.3-linux-x86_64.AppImage",
        "MediaFlow-1.2.3-windows-x86_64-Setup.exe",
        "mediaflow-1.2.3-1.x86_64.rpm",
        "mediaflow_1.2.3-1_amd64.deb",
        "MediaFlow-1.2.3-codigo-ffmpeg-lame.tar.gz",
        "MediaFlow-1.2.3-windows-codigo-ffmpeg-lame.tar.gz",
    ]
    for nome in nomes:
        dados = nome.encode()
        (tmp_path / nome).write_bytes(dados)
        (tmp_path / (nome + ".sha256")).write_text(
            f"{hashlib.sha256(dados).hexdigest()}  {nome}\n"
        )
    return tmp_path


def test_conjunto_valido(candidato):
    CONFERIR(candidato, VERSAO, COMMIT)
    assert len((candidato / "SHA256SUMS").read_text().splitlines()) == 6
    assert (candidato / "CANDIDATO.txt").read_text() == (
        f"commit={COMMIT}\nversao={VERSAO}\nstatus=homologacao-pendente\n"
    )


@pytest.mark.parametrize("falha", ["ausente", "adulterado", "extra", "recibo", "recibo_multilinha", "vazio", "commit"])
def test_conjunto_invalido(candidato, falha):
    arquivo = candidato / "mediaflow_1.2.3-1_amd64.deb"
    commit = COMMIT
    if falha == "ausente":
        arquivo.unlink()
    elif falha == "adulterado":
        arquivo.write_bytes(b"alterado")
    elif falha == "extra":
        (candidato / "outro.apk").touch()
    elif falha == "recibo":
        (candidato / (arquivo.name + ".sha256")).write_text("invalido")
    elif falha == "recibo_multilinha":
        (candidato / (arquivo.name + ".sha256")).write_text(
            f"{hashlib.sha256(arquivo.read_bytes()).hexdigest()}\n{arquivo.name}\n"
        )
    elif falha == "vazio":
        arquivo.write_bytes(b"")
        (candidato / (arquivo.name + ".sha256")).write_text(
            f"{hashlib.sha256(b'').hexdigest()}  {arquivo.name}\n"
        )
    else:
        commit = "invalido"
    with pytest.raises(ValueError):
        CONFERIR(candidato, VERSAO, commit)
    assert not (candidato / "SHA256SUMS").exists()
    assert not (candidato / "CANDIDATO.txt").exists()
