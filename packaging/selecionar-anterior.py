"""Seleciona uma release desktop estável anterior, com pacotes de migração."""
import json
import os
from pathlib import Path
import re
import runpy
import sys

ROOT = Path(__file__).resolve().parents[1]
VERSAO = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+")


def selecionar(releases, atual, anterior="", revisao=""):
    def numero(versao):
        if not VERSAO.fullmatch(versao):
            raise ValueError("Versão inválida.")
        return tuple(map(int, versao.split(".")))

    limite = numero(atual)
    candidatas = {}
    for release in releases:
        tag = release.get("tag_name", "")
        versao = tag.removeprefix("computador-v")
        if (tag.startswith("computador-v") and VERSAO.fullmatch(versao)
                and not release.get("draft") and not release.get("prerelease")
                and numero(versao) < limite):
            candidatas[versao] = release
    if anterior:
        numero(anterior)
    elif candidatas:
        anterior = max(candidatas, key=numero)
    if anterior not in candidatas:
        raise ValueError("Release desktop anterior não encontrada.")
    nomes = {a["name"] for a in candidatas[anterior]["assets"]
             if a.get("state") == "uploaded"}
    prefixo = f"mediaflow-{anterior}-"
    revisoes = set()
    for nome in nomes:
        if nome.startswith(prefixo) and nome.endswith(".x86_64.rpm"):
            r = nome[len(prefixo):-len(".x86_64.rpm")]
            if re.fullmatch(r"[0-9]+", r):
                deb = f"mediaflow_{anterior}-{r}_amd64.deb"
                if {nome, nome + ".sha256", deb, deb + ".sha256"} <= nomes:
                    revisoes.add(r)
    if not revisao and revisoes:
        revisao = max(revisoes, key=int)
    if revisao not in revisoes:
        raise ValueError("Par RPM/DEB anterior e hashes não encontrados.")
    return anterior, revisao


def main():
    paginas = json.loads(Path(sys.argv[1]).read_text())
    atual = runpy.run_path(str(ROOT / "desktop/src/mediaflow/__init__.py"))["__version__"]
    anterior, revisao = selecionar(
        [r for pagina in paginas for r in pagina], atual,
        os.environ.get("ANTERIOR", ""), os.environ.get("REVISAO", ""),
    )
    print(f"versao={anterior}\nrevisao={revisao}")


if __name__ == "__main__":
    main()
