"""Prévia de uma publicação: título e autor antes da consulta completa.

Usa o oEmbed público do YouTube e do TikTok, que responde em cerca de um
segundo. É só para a tela não esperar em branco: sem resposta, nada muda, e o
que vale é sempre o resultado da consulta.
"""

import json
import ssl
from dataclasses import dataclass
from http.client import HTTPException
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, HTTPSHandler, Request, build_opener

import certifi

from mediaflow.exceptions import URLInvalidaError
from mediaflow.services.motor.media import miniatura_da_origem
from mediaflow.services.motor.origens import identificar
from mediaflow.services.motor.rede import somente_internet

TEMPO_LIMITE_S = 5
TAMANHO_MAXIMO = 64 * 1024
MAXIMO_TEXTO = 512
_OEMBED = {"youtube": "https://www.youtube.com/oembed", "tiktok": "https://www.tiktok.com/oembed"}


@dataclass(frozen=True, slots=True)
class Previa:
    origem: str
    titulo: str
    autor: str | None
    miniatura: str | None


class _SemRedirecionamento(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _consultar(endereco: str) -> dict | None:
    abridor = build_opener(HTTPSHandler(context=ssl.create_default_context(cafile=certifi.where())), _SemRedirecionamento)
    try:
        with somente_internet(), abridor.open(Request(endereco, headers={"User-Agent": "Mozilla/5.0"}),
                                              timeout=TEMPO_LIMITE_S) as resposta:
            corpo = resposta.read(TAMANHO_MAXIMO + 1)
        dados = json.loads(corpo) if len(corpo) <= TAMANHO_MAXIMO else None
    except (OSError, HTTPException, ValueError):
        return None
    return dados if isinstance(dados, dict) else None


def _texto(valor: object) -> str | None:
    return valor.strip()[:MAXIMO_TEXTO] or None if isinstance(valor, str) else None


def buscar_previa(url: str) -> Previa | None:
    try:
        endereco = identificar(url)
    except URLInvalidaError:
        return None
    servico = _OEMBED.get(endereco.origem.id)
    if servico is None or endereco.tipo != "video":
        return None
    dados = _consultar(f"{servico}?{urlencode({'format': 'json', 'url': endereco.url})}")
    titulo = _texto(dados.get("title")) if dados else None
    if titulo is None:
        return None
    return Previa(endereco.origem.id, titulo, _texto(dados.get("author_name")),
                  miniatura_da_origem(endereco.origem, dados.get("thumbnail_url")))
