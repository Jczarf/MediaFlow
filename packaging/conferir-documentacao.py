"""Confere referências locais dos Markdown e a coerência dos links de download."""

import posixpath
import re
import subprocess
import unicodedata
from pathlib import Path
from urllib.parse import unquote

RAIZ = Path(__file__).resolve().parents[1]
REFERENCIA = re.compile(r'\]\(([^)\s]+)\)|(?:src|srcset|href)="([^"]+)"')
CABECALHO = re.compile(r'^#{1,6}\s+(.+?)\s*#*\s*$')
CERCA = re.compile(r'^\s*(\x60{3,}|~{3,})')
RELEASE = re.compile(
    r'https://github\.com/Jczarf/MediaFlow/releases/'
    r'(tag|download)/(computador|android)-v(\d+\.\d+\.\d+)(?:/([^)\s]+))?'
)


def ancoras(texto: str) -> set[str]:
    """Âncoras dos títulos ATX usados nos guias, incluindo títulos repetidos."""
    contagem: dict[str, int] = {}
    resultado: set[str] = set()
    cerca = None
    for linha in texto.splitlines():
        marcador = CERCA.match(linha)
        if marcador:
            caractere = marcador[1][0]
            if cerca is None:
                cerca = caractere
            elif cerca == caractere:
                cerca = None
            continue
        if cerca is not None:
            continue
        titulo = CABECALHO.match(linha)
        if titulo:
            base = ''.join(
                c for c in titulo[1].lower()
                if c in '-_ ' or unicodedata.category(c)[0] in 'LN'
            ).replace(' ', '-')
            numero = contagem.get(base, 0)
            contagem[base] = numero + 1
            resultado.add(f'{base}-{numero}' if numero else base)
    return resultado


def conferir() -> None:
    arquivos = set(subprocess.check_output(
        ['git', 'ls-files', '-z'], cwd=RAIZ
    ).decode().split('\0')) - {''}
    documentos = {p: (RAIZ / p).read_text(encoding='utf-8')
                  for p in arquivos if p.endswith('.md')}
    titulos = {p: ancoras(texto) for p, texto in documentos.items()}
    erros: list[str] = []
    total = 0
    for p, texto in sorted(documentos.items()):
        for m in REFERENCIA.finditer(texto):
            url = m[1] or m[2]
            if re.match(r'^[a-zA-Z][a-zA-Z0-9+.-]*:', url):
                continue
            caminho, _, fragmento = url.partition('#')
            destino = posixpath.normpath(
                posixpath.join(posixpath.dirname(p), unquote(caminho))
            ) if caminho else p
            total += 1
            existe = destino in arquivos or any(
                a.startswith(destino + '/') for a in arquivos
            )
            if not existe:
                erros.append(f'{p}: referência inexistente: {url}')
            elif fragmento and destino in titulos and unquote(fragmento) not in titulos[destino]:
                erros.append(f'{p}: âncora inexistente: {url}')

    # A versão anunciada deve corresponder aos artefatos do README. A existência
    # de uma release publicada é conferida na publicação, não por acesso à rede na CI.
    readme = documentos['README.md']
    versoes: dict[str, set[str]] = {'computador': set(), 'android': set()}
    tags: dict[str, set[str]] = {'computador': set(), 'android': set()}
    for tipo, plataforma, versao, artefato in RELEASE.findall(readme):
        if tipo == 'tag':
            tags[plataforma].add(versao)
        else:
            versoes[plataforma].add(versao)
            if versao not in artefato and not (plataforma == "computador" and artefato == "MediaFlow-Windows.exe"):
                erros.append(f'README.md: artefato com versão divergente: {artefato}')
    for plataforma in versoes:
        if len(versoes[plataforma]) != 1 or tags[plataforma] != versoes[plataforma]:
            erros.append(f'README.md: tags e downloads inconsistentes para {plataforma}')
        for versao in versoes[plataforma]:
            if not re.search(rf'\[{plataforma} {re.escape(versao)}\]\(', readme, re.I):
                erros.append(f'README.md: nome da versão inconsistente para {plataforma}')
    for p, texto in documentos.items():
        if p.startswith('docs/usuario/') and any(
            tipo == 'download' for tipo, *_ in RELEASE.findall(texto)
        ):
            erros.append(f'{p}: use a tabela de downloads do README em vez de fixar a release')

    if erros:
        raise SystemExit('\n'.join(erros))
    print(f'{len(documentos)} documentos; {total} referências locais conferidas; downloads coerentes.')


if __name__ == '__main__':
    conferir()
