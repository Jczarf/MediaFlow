"""Legendas publicadas pelo autor, baixadas junto com o vídeo em WebVTT.

São um extra: nenhuma falha aqui desfaz o download. As automáticas ficam de fora.
"""

import re
from http.client import HTTPException
from pathlib import Path
from urllib.parse import urlsplit

from yt_dlp.utils import YoutubeDLError

from mediaflow.services.motor.origens import Origem, host_permitido

TAMANHO_MAXIMO = 1024 * 1024
IDIOMA = r"[A-Za-z]{2,3}(?:-[A-Za-z0-9]{2,8})*"
# Uma faixa com nome próprio vem com o código dela depois do idioma: "pt-EP72IGCJZ2Y".
_FAIXA_NOMEADA = re.compile(rf"({IDIOMA})-[A-Za-z0-9_-]{{11}}")
_HOSTS = {"youtube": ("www.youtube.com",)}


def legenda_valida(dados: bytes) -> bool:
    return len(dados) <= TAMANHO_MAXIMO and dados.removeprefix(b"\xef\xbb\xbf").startswith(b"WEBVTT")


def _base(idioma: object) -> str:
    return str(idioma or "").split("-")[0].lower()


def _publicadas(info: dict) -> dict[str, list]:
    """As faixas de cada idioma. Entre duas do mesmo idioma, vale a que não tem nome próprio."""
    publicadas = info.get("subtitles")
    comuns, nomeadas = {}, {}
    for codigo, faixas in publicadas.items() if isinstance(publicadas, dict) else ():
        if not isinstance(codigo, str) or not isinstance(faixas, list):
            continue
        if nomeada := _FAIXA_NOMEADA.fullmatch(codigo):
            nomeadas.setdefault(nomeada[1], faixas)
        elif re.fullmatch(IDIOMA, codigo):
            comuns[codigo] = faixas
    return nomeadas | comuns


def escolher_idiomas(info: dict) -> dict[str, list]:
    """Até três, nesta ordem: português, o idioma do vídeo e inglês."""
    publicadas = _publicadas(info)
    # "pt-BR" vem antes de "pt" e de "pt-PT".
    ordenados = sorted(publicadas, key=lambda i: (i.lower() != "pt-br", len(i), i))
    bases = dict.fromkeys(("pt", _base(info.get("language")), "en"))
    escolhidos = (next((i for i in ordenados if _base(i) == base), None) for base in bases)
    return {idioma: publicadas[idioma] for idioma in escolhidos if idioma}


def _endereco(faixas: list, hosts: tuple[str, ...]) -> str | None:
    for faixa in faixas:
        if isinstance(faixa, dict) and faixa.get("ext") == "vtt" and isinstance(faixa.get("url"), str):
            partes = urlsplit(faixa["url"])
            if partes.scheme == "https" and host_permitido(partes.hostname, hosts):
                return faixa["url"]
    return None


def baixar_legendas(motor, info: object, origem: Origem, pasta: Path) -> None:
    """Grava `legenda.<idioma>.vtt` em `pasta`, com o yt-dlp que acabou de baixar o vídeo."""
    hosts = _HOSTS.get(origem.id)
    if hosts is None or not isinstance(info, dict):
        return
    for idioma, faixas in escolher_idiomas(info).items():
        destino = pasta / f"legenda.{idioma}.vtt"
        try:
            endereco = _endereco(faixas, hosts)
            if endereco is None:
                continue
            with motor.urlopen(endereco) as resposta:
                dados = resposta.read(TAMANHO_MAXIMO + 1)
            if legenda_valida(dados):
                destino.write_bytes(dados)
        except (YoutubeDLError, HTTPException, OSError, ValueError):
            destino.unlink(missing_ok=True)
