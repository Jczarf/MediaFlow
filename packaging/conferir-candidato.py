"""Confere a composição e os hashes de um candidato desktop; não publica."""
import argparse
import hashlib
from pathlib import Path
import re
import runpy
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def conferir(pasta, versao, commit):
    nomes = {
        f"MediaFlow-{versao}-linux-x86_64.AppImage",
        f"MediaFlow-{versao}-windows-x86_64-Setup.exe",
        f"mediaflow-{versao}-1.x86_64.rpm",
        f"mediaflow_{versao}-1_amd64.deb",
        f"MediaFlow-{versao}-codigo-ffmpeg-lame.tar.gz",
        f"MediaFlow-{versao}-windows-codigo-ffmpeg-lame.tar.gz",
    }
    esperados = nomes | {nome + ".sha256" for nome in nomes}
    if {p.name for p in pasta.iterdir()} != esperados:
        raise ValueError("Conjunto de arquivos incompleto ou inesperado.")
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise ValueError("Commit inválido.")
    linhas = []
    for nome in sorted(nomes):
        arquivo = pasta / nome
        recibo = pasta / (nome + ".sha256")
        if not arquivo.is_file() or arquivo.is_symlink() or not recibo.is_file() or recibo.is_symlink():
            raise ValueError(f"Arquivo inválido: {nome}")
        with arquivo.open("rb") as f:
            digest = hashlib.file_digest(f, "sha256").hexdigest()
        if arquivo.stat().st_size == 0 or recibo.read_bytes() != f"{digest}  {nome}\n".encode("ascii"):
            raise ValueError(f"SHA-256 inválido: {nome}")
        linhas.append(f"{digest}  {nome}")
    (pasta / "SHA256SUMS").write_text("\n".join(linhas) + "\n")
    (pasta / "CANDIDATO.txt").write_text(
        f"commit={commit}\nversao={versao}\nstatus=homologacao-pendente\n"
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pasta", type=Path)
    args = parser.parse_args()
    versao = runpy.run_path(str(ROOT / "desktop/src/mediaflow/__init__.py"))["__version__"]
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    conferir(args.pasta, versao, commit)
    print("Seis artefatos conferidos. Candidato não publicado.")


if __name__ == "__main__":
    main()
