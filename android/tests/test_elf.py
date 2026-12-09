"""Verificação do alinhamento de binários no APK e em arquivos ZIP internos."""

import importlib.util
import io
import struct
import zipfile
from pathlib import Path

import pytest

CAMINHO = Path(__file__).resolve().parents[2] / "packaging/android/conferir-elf.py"
especificacao = importlib.util.spec_from_file_location("conferir_elf", CAMINHO)
verificador = importlib.util.module_from_spec(especificacao)
especificacao.loader.exec_module(verificador)


def elf(maquina=62, alinhamento=16384, offset=0, virtual=0, tipo=1):
    dados = bytearray(120)
    dados[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<H", dados, 18, maquina)
    struct.pack_into("<Q", dados, 32, 64)
    struct.pack_into("<HH", dados, 54, 56, 1)
    struct.pack_into("<II6Q", dados, 64, tipo, 0, offset, virtual, 0, 0, 0, alinhamento)
    return dados


def zip_de(itens):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as pacote:
        for nome, dados in itens.items():
            pacote.writestr(nome, dados)
    return buffer.getvalue()


def test_elf_em_apk_e_arquivo_interno():
    pacote = zip_de({"lib/x86_64/a.so": elf(), "assets/stdlib.imy": zip_de({"mod.so": elf(183)})})
    assert verificador.conferir_zip(io.BytesIO(pacote)) == {"x86_64": 1, "arm64-v8a": 1}


@pytest.mark.parametrize("dados", [elf(alinhamento=4096), elf(offset=4096), elf(tipo=2), elf(maquina=40)])
def test_recusa_elf_incompativel(dados):
    pacote = zip_de({"assets/stdlib.imy": zip_de({"mod.so": dados})})
    with pytest.raises(ValueError):
        verificador.conferir_zip(io.BytesIO(pacote))
