"""Confere os segmentos PT_LOAD dos ELF de um APK, inclusive os do Chaquopy."""

import argparse
import io
import struct
import zipfile
from collections import Counter
from pathlib import Path

PAGINA = 16384
ARQUITETURAS = {62: "x86_64", 183: "arm64-v8a"}


def conferir_elf(dados, nome):
    if dados[:6] != b"\x7fELF\x02\x01":
        raise ValueError(f"ELF incompatível: {nome}")
    maquina = struct.unpack_from("<H", dados, 18)[0]
    if maquina not in ARQUITETURAS:
        raise ValueError(f"Arquitetura não suportada: {nome}")
    inicio = struct.unpack_from("<Q", dados, 32)[0]
    tamanho, total = struct.unpack_from("<HH", dados, 54)
    segmentos = 0
    for i in range(total):
        tipo, _, offset, virtual, _, _, _, alinhamento = struct.unpack_from(
            "<II6Q", dados, inicio + i * tamanho
        )
        if tipo == 1:
            segmentos += 1
            if alinhamento < PAGINA or (offset - virtual) % PAGINA:
                raise ValueError(f"PT_LOAD sem alinhamento de 16 KB: {nome}")
    if not segmentos:
        raise ValueError(f"ELF sem PT_LOAD: {nome}")
    return ARQUITETURAS[maquina]


def conferir_zip(arquivo, prefixo=""):
    contagem = Counter()
    with zipfile.ZipFile(arquivo) as pacote:
        for entrada in pacote.infolist():
            if entrada.is_dir():
                continue
            nome = prefixo + entrada.filename
            with pacote.open(entrada) as fonte:
                cabecalho = fonte.read(4)
                if cabecalho == b"\x7fELF":
                    contagem[conferir_elf(cabecalho + fonte.read(), nome)] += 1
                elif cabecalho == b"PK\x03\x04":
                    contagem.update(conferir_zip(io.BytesIO(cabecalho + fonte.read()), nome + "!"))
    return contagem


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    try:
        contagem = conferir_zip(args.apk)
        if set(contagem) != set(ARQUITETURAS.values()):
            raise ValueError("O APK deve incluir ELF das duas arquiteturas suportadas")
    except (OSError, ValueError, struct.error, zipfile.BadZipFile) as erro:
        parser.exit(1, f"{erro}\n")
    for abi, quantidade in sorted(contagem.items()):
        print(f"{abi}: {quantidade} ELF alinhados a 16 KB")


if __name__ == "__main__":
    main()
