"""Confere os avisos do APK e a correspondência do pacote de fontes do motor."""

import argparse
import hashlib
import tarfile
import zipfile
from pathlib import Path, PurePosixPath

RAIZ = Path(__file__).resolve().parents[2]
LICENCAS_NATIVAS = ("FFmpeg-LGPL-2.1", "LAME-LGPL", "QuickJS-NG-MIT")
BINARIOS = tuple(f"{abi}/libmf_{motor}.so" for abi in ("arm64-v8a", "x86_64") for motor in ("ffmpeg", "qjs"))
RECEITAS = ("packaging/android/compilar-midias.sh", "packaging/linux/fontes-midias.txt", "packaging/android/fontes-midias.txt")
DOCUMENTOS = ("MediaFlow-MIT.txt", "termos.json", "links-oficiais.json")


def soma(dados):
    return hashlib.sha256(dados).hexdigest()


def comparar(nome, atual, esperado):
    if not esperado or atual != esperado:
        raise ValueError(f"Conteúdo divergente ou vazio: {nome}")


def conferir(apk, fontes, raiz=RAIZ):
    with zipfile.ZipFile(apk) as pacote, tarfile.open(fontes, "r:gz") as arquivo:
        membros = [m for m in arquivo.getmembers() if m.isfile()]
        pastas = {PurePosixPath(m.name).parts[0] for m in membros}
        if len(pastas) != 1:
            raise ValueError("Pacote de fontes sem diretório único")
        pasta = pastas.pop()
        indice = {m.name: m for m in membros}
        if len(indice) != len(membros) or len(set(pacote.namelist())) != len(pacote.namelist()):
            raise ValueError("Entrada duplicada no pacote")

        def fonte(nome):
            with arquivo.extractfile(indice[f"{pasta}/{nome}"]) as entrada:
                return entrada.read()

        for caminho in RECEITAS:
            comparar(caminho, fonte(caminho), (raiz / caminho).read_bytes())
        for caminho in RECEITAS[1:]:
            for linha in (raiz / caminho).read_text().splitlines():
                if linha.strip():
                    esperado, nome, _ = linha.split(maxsplit=2)
                    comparar(nome, soma(fonte(f"fontes/{nome}")), esperado)
        for nome in LICENCAS_NATIVAS:
            comparar(nome, pacote.read(f"assets/{nome}"), fonte(f"licencas/{nome}"))
        avisos = raiz / "android/app/src/main/assets/licencas"
        for caminho in avisos.iterdir():
            if caminho.is_file():
                comparar(caminho.name, pacote.read(f"assets/licencas/{caminho.name}"), caminho.read_bytes())
        for nome in DOCUMENTOS:
            comparar(nome, pacote.read(f"assets/documentos/{nome}"), (raiz / "desktop/src/mediaflow/documentos" / nome).read_bytes())
        hashes = {}
        for linha in fonte("BINARIOS.sha256").decode().splitlines():
            if linha.strip():
                digest, nome = linha.split(maxsplit=1)
                if nome in hashes:
                    raise ValueError(f"Hash duplicado: {nome}")
                hashes[nome] = digest
        if set(hashes) != set(BINARIOS):
            raise ValueError("Lista de binários incompleta ou inesperada")
        for nome in BINARIOS:
            comparar(nome, soma(pacote.read(f"lib/{nome}")), hashes[nome])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("fontes", type=Path)
    args = parser.parse_args()
    try:
        conferir(args.apk, args.fontes)
    except (OSError, ValueError, KeyError, tarfile.TarError, zipfile.BadZipFile) as erro:
        parser.exit(1, f"{erro}\n")
    print("Avisos, fontes, receitas e quatro binários do motor conferidos.")


if __name__ == "__main__":
    main()
