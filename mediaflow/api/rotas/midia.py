"""Consulta de metadados de mídia."""

import asyncio
import logging

from fastapi import APIRouter, HTTPException

from mediaflow.api.dependencias import protecao_docs, termos_vigentes
from mediaflow.exceptions import ErroExtracao, URLInvalidaError
from mediaflow.schemas.media import ConsultaMedia, EscolhaMedia, MetadadosMedia, PlaylistMedia
from mediaflow.services.motor.origens import ORIGENS, OrigemDivergente
from mediaflow.services.motor.media import extrair_metadados

logger = logging.getLogger("mediaflow.api")
router = APIRouter()

# Limite total da consulta: o socket_timeout do yt-dlp vale por conexão, e
# novas tentativas podem somar minutos. A thread abandonada termina sozinha
# quando o socket expira; a interface não fica presa esperando.
TEMPO_CONSULTA_S = 45.0
# Playlists longas pedem várias páginas ao YouTube.
TEMPO_PLAYLIST_S = 120.0


@router.post("/api/media/info", response_model=MetadadosMedia | PlaylistMedia | EscolhaMedia,
             dependencies=[protecao_docs, termos_vigentes],
             responses={400: {"description": "URL inválida ou não suportada"},
                        409: {"description": "O endereço pertence a outra origem suportada"},
                        502: {"description": "Falha na extração de metadados"},
                        504: {"description": "Consulta excedeu o tempo-limite"}})
async def consultar_media(consulta: ConsultaMedia):
    limite = TEMPO_PLAYLIST_S if consulta.modo == "playlist" or "list=" in consulta.url else TEMPO_CONSULTA_S
    try:
        return await asyncio.wait_for(
            asyncio.to_thread(extrair_metadados, consulta.url, consulta.origem, consulta.modo), limite,
        )
    except TimeoutError as erro:
        logger.warning("Consulta de metadados excedeu %.0f s.", limite)
        raise HTTPException(504, "A origem demorou demais para responder. Tente novamente.") from erro
    except OrigemDivergente as erro:
        # Detalhe estruturado: a interface oferece "Consultar no <origem>".
        raise HTTPException(409, {"mensagem": str(erro), "origem": erro.origem.id}) from erro
    except URLInvalidaError as erro:
        raise HTTPException(400, str(erro)) from erro
    except ErroExtracao as erro:
        raise HTTPException(502, str(erro)) from erro


@router.get("/api/origens")
def listar_origens():
    """Origens aceitas, na ordem do seletor. A interface não mantém outra lista."""
    return [
        {"id": o.id, "nome": o.nome, "instrucao": o.instrucao, "exemplo": o.exemplo, "playlists": o.playlists}
        for o in ORIGENS.values()
    ]
