"""Gera os mesmos documentos locais para a API desktop e os assets Android."""

import argparse
import hashlib
import json
import re
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[1]


def gerar(raiz: Path, conferir: bool) -> None:
    pasta = raiz / "desktop/src/mediaflow/documentos"
    termos = (raiz / "docs/transparencia/termos-e-privacidade.md").read_text(encoding="utf-8")
    # O cabeçalho e os divisores em HTML só aparecem no GitHub. Não fazem parte do texto aceito.
    termos = re.sub(r"^<p.*</p>\n\n", "", termos, flags=re.M)
    titulo, versao, texto = termos.split("\n\n", 2)
    if titulo != "# Termos de uso e privacidade" or not re.fullmatch(r"Versão \d+\.\d+", versao):
        raise SystemExit("Cabeçalho inválido em docs/transparencia/termos-e-privacidade.md.")
    texto = texto.strip()
    for bloco in texto.split("\n\n"):
        if not bloco or "\n" in bloco or (bloco.startswith("#") and not bloco.startswith(("## ", "### "))):
            raise SystemExit("Use parágrafos e títulos de seção separados por uma linha em branco.")
    documento = {
        "versao": versao.removeprefix("Versão "),
        "sha256": hashlib.sha256(texto.encode()).hexdigest(),
        "texto": texto,
    }
    arquivos = {
        pasta / "termos.json": (json.dumps(documento, ensure_ascii=False, indent=2) + "\n").encode(),
        pasta / "MediaFlow-MIT.txt": (raiz / "LICENSE").read_bytes(),
        pasta / "Roboto-OFL-1.1.txt": (raiz / "android/app/src/main/assets/licencas/Roboto-OFL-1.1.txt").read_bytes(),
    }
    for plataforma in ("linux", "windows"):
        avisos = raiz / "packaging" / plataforma / "terceiros.md"
        arquivos[pasta / f"terceiros-{plataforma}.txt"] = avisos.read_bytes()
    for caminho, conteudo in arquivos.items():
        if conferir:
            if not caminho.is_file() or caminho.read_bytes() != conteudo:
                raise SystemExit(f"Documento desatualizado: {caminho.relative_to(raiz)}")
        else:
            caminho.write_bytes(conteudo)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--conferir", action="store_true")
    gerar(RAIZ, parser.parse_args().conferir)
