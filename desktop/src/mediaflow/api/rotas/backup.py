"""Backup e restauração da biblioteca: exportação, prévia e restauração por mescla."""

import logging
import sqlite3
from datetime import date
from typing import Annotated

from fastapi import APIRouter, HTTPException, Query, Request, Response
from starlette.concurrency import run_in_threadpool

from mediaflow.api.dependencias import obter_runtime, protecao_docs
from mediaflow.schemas.biblioteca import ConflitoBackup, PreviaBackup, ResultadoBackup
from mediaflow.services.execucao.supervisor import ErroSupervisor
from mediaflow.services.infraestrutura import backup
from mediaflow.services.infraestrutura.transferencia import TransferenciaRecusada

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/biblioteca/backup")
LIMITE_CONFLITOS = 200
Assinatura = Annotated[str, Query(pattern=r"^[0-9a-f]{64}$")]


def _destino(runtime):
    destino = runtime.destino_atual()
    if destino is None:
        raise HTTPException(409, "A pasta de downloads está indisponível. Confira Configurações.")
    return destino


@router.get("", response_class=Response, responses={200: {"content": {"application/json": {}}}})
def exportar(request: Request) -> Response:
    """Documento do backup (registros, playlists e organização; sem mídias, fila, credenciais ou miniaturas)."""
    runtime = obter_runtime(request)
    try:
        conteudo, total, ignorados = backup.exportar(runtime.repositorio, runtime.destino_atual())
    except backup.BackupInvalido as erro:
        raise HTTPException(422, str(erro)) from erro
    nome = f"MediaFlow-biblioteca-{date.today().isoformat()}.json"
    return Response(conteudo, media_type="application/json", headers={
        "Content-Disposition": f'attachment; filename="{nome}"',
        "X-MediaFlow-Registros": str(total), "X-MediaFlow-Ignorados": str(ignorados),
    })


async def _corpo(request: Request) -> backup.Backup:
    """Lê o arquivo enviado com limite de tamanho, sem confiar no Content-Length, e o valida."""
    declarado = request.headers.get("content-length", "")
    if declarado.isdecimal() and int(declarado) > backup.LIMITE_BYTES:
        raise HTTPException(413, "O backup excede o tamanho aceito.")
    partes, total = [], 0
    async for parte in request.stream():
        total += len(parte)
        if total > backup.LIMITE_BYTES:
            raise HTTPException(413, "O backup excede o tamanho aceito.")
        partes.append(parte)
    try:
        return await run_in_threadpool(backup.ler, b"".join(partes))
    except backup.BackupInvalido as erro:
        raise HTTPException(422, str(erro)) from erro


def _titulos(plano):
    return [ConflitoBackup(id=i.registro.tarefa.id, titulo=i.registro.exibido, motivo=backup.MOTIVOS[m])
            for i, m in plano.conflitos[:LIMITE_CONFLITOS]]


@router.post("/previa", response_model=PreviaBackup, dependencies=[protecao_docs])
async def previa(request: Request) -> PreviaBackup:
    """O que a restauração acrescentaria; nada é alterado."""
    runtime = obter_runtime(request)
    lido = await _corpo(request)
    destino = _destino(runtime)
    plano = await run_in_threadpool(backup.previa, runtime.repositorio, lido, destino)
    return PreviaBackup(
        destino=str(destino), exportado_em=lido.exportado_em, inclui_midias=False, registros=len(lido.registros),
        novos=len(plano.novos), existentes=len(plano.existentes), divergentes=len(plano.divergentes),
        conflitos=len(plano.conflitos), playlists_novas=len(plano.playlists_novas), grupos_novos=len(plano.grupos_novos),
        disponiveis=plano.disponiveis, indisponiveis=len(plano.novos) - plano.disponiveis, fila_ativa=plano.fila_ativa,
        itens_conflito=_titulos(plano), assinatura=plano.assinatura,
    )


@router.post("/restaurar", response_model=ResultadoBackup, dependencies=[protecao_docs])
async def restaurar(request: Request, assinatura: Assinatura) -> ResultadoBackup:
    """
    Acrescenta o que falta, com a fila parada e a transferência ociosa. Se algo
    mudou desde a prévia, nada é gravado (409). A lista anterior é guardada antes.
    """
    runtime = obter_runtime(request)
    lido = await _corpo(request)
    destino = _destino(runtime)

    def executar():
        with runtime.transferencias.exclusivo():
            return runtime.supervisor.com_fila_parada(
                lambda: backup.restaurar(runtime.repositorio, lido, destino, assinatura))

    try:
        plano, guardada = await run_in_threadpool(executar)
    except (ErroSupervisor, TransferenciaRecusada, backup.RestauracaoRecusada) as erro:
        raise HTTPException(409, str(erro)) from erro
    except backup.ConferenciaFalhou as erro:
        logger.error("Restauração da biblioteca gravada sem conferência.")
        raise HTTPException(500, str(erro)) from erro
    except sqlite3.Error as erro:
        # A transação foi desfeita inteira.
        logger.warning("Restauração da biblioteca desfeita (%s).", type(erro).__name__)
        raise HTTPException(500, "Não foi possível gravar a restauração; nada foi alterado.") from erro
    return ResultadoBackup(
        inseridos=len(plano.novos), existentes=len(plano.existentes), conflitos=len(plano.conflitos),
        playlists_novas=len(plano.playlists_novas), grupos_novos=len(plano.grupos_novos),
        disponiveis=plano.disponiveis, indisponiveis=len(plano.novos) - plano.disponiveis,
        copia_anterior=guardada.name if guardada else None,
    )
