"""Consulta de metadados de mídia."""

import asyncio
import logging
from dataclasses import asdict

from fastapi import APIRouter, HTTPException, Query, Request, Response

from mediaflow.api.dependencias import protecao_docs, termos_vigentes
from mediaflow.exceptions import ConsultaCancelada, ErroExtracao, URLInvalidaError
from mediaflow.schemas.media import ConsultaMedia, EscolhaMedia, MetadadosMedia, PlaylistMedia, PreviaMedia
from mediaflow.services.infraestrutura.capas import TIPOS, buscar, tipo_da_imagem
from mediaflow.services.motor.cancelamento import Cancelamento
from mediaflow.services.motor.origens import ORIGENS, OrigemDivergente
from mediaflow.services.motor.media import extrair_metadados
from mediaflow.services.motor.previa import buscar_previa

logger = logging.getLogger("mediaflow.api")
router = APIRouter()

# Limite total da consulta: o socket_timeout do yt-dlp vale por conexão, e
# novas tentativas podem somar minutos. Ao fim do prazo, ou se o navegador
# desistir (cancelar fecha a conexão), a consulta é cancelada: a thread para no
# próximo ponto conferido pelo motor (`cancelamento.py`), sem ser interrompida
# à força e sem afetar outras consultas.
TEMPO_CONSULTA_S = 45.0
# Playlists longas pedem várias páginas ao YouTube.
TEMPO_PLAYLIST_S = 120.0


async def _desconectado(request: Request) -> None:
    """Termina quando o navegador fecha a conexão. O corpo já foi lido; resta só o aviso de desconexão.
    (`Request.is_disconnected()` não serve aqui: sob o middleware HTTP, a consulta sem espera perde o aviso.)"""
    while (await request.receive())["type"] != "http.disconnect":
        pass


def _descartar(tarefa: asyncio.Future) -> None:
    """Resultado de uma consulta já respondida: lido só para não virar aviso do asyncio."""
    if not tarefa.cancelled():
        tarefa.exception()


@router.post("/api/media/info", response_model=MetadadosMedia | PlaylistMedia | EscolhaMedia,
             dependencies=[protecao_docs, termos_vigentes],
             responses={400: {"description": "URL inválida ou não suportada"},
                        409: {"description": "O endereço pertence a outra origem suportada"},
                        502: {"description": "Falha na extração de metadados"},
                        504: {"description": "Consulta excedeu o tempo-limite"}})
async def consultar_media(consulta: ConsultaMedia, request: Request):
    limite = TEMPO_PLAYLIST_S if consulta.modo == "playlist" or "list=" in consulta.url else TEMPO_CONSULTA_S
    cancelamento = Cancelamento(limite)
    tarefa = asyncio.ensure_future(asyncio.to_thread(
        extrair_metadados, consulta.url, consulta.origem, consulta.modo, cancelamento=cancelamento))
    vigia = asyncio.ensure_future(_desconectado(request))
    try:
        await asyncio.wait({tarefa, vigia}, timeout=limite, return_when=asyncio.FIRST_COMPLETED)
    finally:
        vigia.cancel()
    if not tarefa.done():
        cancelamento.cancelar()
        tarefa.add_done_callback(_descartar)
        if vigia.done() and not vigia.cancelled():
            # Ninguém espera a resposta; nada a registrar.
            raise HTTPException(408, "Consulta cancelada.")
        logger.warning("Consulta de metadados excedeu %.0f s.", limite)
        raise HTTPException(504, "A origem demorou demais para responder. Tente novamente.")
    try:
        return tarefa.result()
    except ConsultaCancelada as erro:
        # O motor percebeu o fim do prazo antes da rota.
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


@router.get("/api/media/previa", response_model=PreviaMedia, dependencies=[termos_vigentes],
            responses={404: {"description": "Origem sem prévia ou publicação indisponível"}})
def previa_da_consulta(url: str = Query(max_length=2048)):
    """Título e autor em cerca de um segundo, enquanto a consulta completa não responde."""
    encontrada = buscar_previa(url)
    if encontrada is None:
        raise HTTPException(404, "Sem prévia para este endereço.")
    return PreviaMedia(**asdict(encontrada))


@router.get("/api/media/capa", response_class=Response,
            responses={404: {"description": "Imagem indisponível ou fora dos domínios da origem"}})
def capa_da_consulta(origem: str = Query(max_length=20), endereco: str = Query(max_length=2048)) -> Response:
    """Imagem da publicação consultada, só dos domínios de imagem da origem."""
    dados = buscar(ORIGENS[origem], endereco) if origem in ORIGENS else None
    if dados is None:
        raise HTTPException(404, "Imagem indisponível.")
    return Response(dados, media_type=TIPOS[tipo_da_imagem(dados)])
