"""Playlists do YouTube: criação em lote, acompanhamento, cancelamento e repetição."""

from datetime import UTC, datetime
from uuid import UUID, uuid4

from fastapi import APIRouter, HTTPException, Request

from mediaflow.api.representacao import miniatura_permitida, publicar, publicar_grupo
from mediaflow.api.idempotencia import operacao_do_pedido, recibo_anterior
from mediaflow.api.dependencias import obter_runtime, protecao_docs, termos_vigentes
from mediaflow.api.rotas.downloads import _exigir_espaco
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.exceptions import URLInvalidaError
from mediaflow.repositories.tarefas import ConflitoTarefa, ItemGrupo, RegistroGrupo, TarefaNaoEncontrada
from mediaflow.schemas.downloads import CriarPlaylist, VerificarExistentes
from mediaflow.services.execucao.supervisor import ErroSupervisor
from mediaflow.services.motor.origens import identificar

router = APIRouter()


def _url_video(video_id: str) -> str:
    return f"https://www.youtube.com/watch?v={video_id}"


def _atende(formato_pedido: str, formatos_existentes: list[str]) -> bool:
    """Um download existente equivale ao pedido se tem o mesmo tipo e cabe na política."""
    for existente in formatos_existentes:
        if formato_pedido == "mp3-320" and existente == "mp3-320":
            return True
        if formato_pedido.startswith("mp4-ate-") and existente.startswith("mp4-") and not existente.startswith("mp4-ate-"):
            if int(existente.removeprefix("mp4-")) <= int(formato_pedido.removeprefix("mp4-ate-")):
                return True
    return False


@router.post("/api/playlists/existentes", dependencies=[protecao_docs])
def verificar_existentes(dados: VerificarExistentes, request: Request):
    """Vídeos da seleção que já estão na biblioteca num formato equivalente."""
    repositorio = obter_runtime(request).repositorio
    existentes = repositorio.concluidas_com_url([_url_video(i) for i in dados.ids])
    return {"ids": sorted({i for i in dados.ids if _atende(dados.formato_id, existentes.get(_url_video(i), []))})}


def _publicar_recibo(runtime, recibo):
    resumo = runtime.repositorio.resumir_grupos({recibo.id}).get(recibo.id) if recibo.id is not None else None
    return {"grupo": publicar_grupo(*resumo) if resumo else None,
            "criadas": recibo.criadas, "ignoradas": recibo.ignoradas}


@router.post("/api/playlists", status_code=202, dependencies=[protecao_docs, termos_vigentes],
             responses={507: {"description": "Espaço insuficiente no destino"}})
def criar_playlist(dados: CriarPlaylist, request: Request):
    runtime = obter_runtime(request)
    operacao = operacao_do_pedido(request, "playlist", dados)
    recibo = recibo_anterior(runtime.repositorio, operacao)
    if recibo is not None:
        return _publicar_recibo(runtime, recibo)
    if not runtime.pronto():
        raise HTTPException(503, "Motor local indisponível.")
    _exigir_espaco(runtime)
    try:
        endereco = identificar(dados.url, "youtube")
    except URLInvalidaError as erro:
        raise HTTPException(400, str(erro)) from erro
    if endereco.tipo == "video":
        raise HTTPException(400, "O endereço não é de uma playlist.")

    itens = dados.itens
    ignorados = 0
    if dados.ignorar_existentes:
        existentes = runtime.repositorio.concluidas_com_url([_url_video(i.id) for i in itens])
        mantidos = [i for i in itens if not _atende(dados.formato_id, existentes.get(_url_video(i.id), []))]
        ignorados = len(itens) - len(mantidos)
        itens = mantidos
    if not itens and operacao is None:
        return {"grupo": None, "criadas": 0, "ignoradas": ignorados}

    agora = datetime.now(UTC)
    grupo = RegistroGrupo(
        id=uuid4(), origem="youtube", id_externo=endereco.id_playlist, url=endereco.url_playlist,
        titulo=dados.titulo.strip(), autor=dados.autor.strip() if dados.autor else None,
        miniatura=miniatura_permitida(dados.miniatura, endereco.url_playlist),
        total_origem=dados.total, formato_id=dados.formato_id, criado_em=agora,
    )
    try:
        selecionados = [
            ItemGrupo(
                TarefaDownload.criar(_url_video(i.id), dados.formato_id, instante=agora),
                posicao=i.posicao, titulo=i.titulo.strip() if i.titulo else None,
                miniatura=miniatura_permitida(i.miniatura, _url_video(i.id)), duracao=i.duracao,
            )
            for i in sorted(itens, key=lambda i: i.posicao)
        ]
        if operacao is not None:
            recibo = runtime.supervisor.criar_grupo_com_recibo(grupo, selecionados, ignorados, operacao)
            return _publicar_recibo(runtime, recibo)
        _, registros = runtime.supervisor.criar_grupo(grupo, selecionados)
    except ConflitoTarefa as erro:
        raise HTTPException(409, str(erro)) from erro
    except ErroSupervisor as erro:
        raise HTTPException(503, str(erro)) from erro
    except ValueError as erro:
        raise HTTPException(400, str(erro)) from erro
    return {
        "grupo": publicar_grupo(grupo, {"pendente": len(registros)}),
        "criadas": len(registros), "ignoradas": ignorados,
    }


def _grupo(runtime, grupo_id: UUID):
    try:
        grupo = runtime.repositorio.obter_grupo(grupo_id)
    except TarefaNaoEncontrada as erro:
        raise HTTPException(404, str(erro)) from erro
    return grupo


@router.get("/api/grupos/{grupo_id}")
def detalhar_grupo(grupo_id: UUID, request: Request):
    runtime = obter_runtime(request)
    grupo = _grupo(runtime, grupo_id)
    tarefas = runtime.repositorio.tarefas_do_grupo(grupo_id)
    contagem: dict[str, int] = {}
    for r in tarefas:
        contagem[r.tarefa.estado.value] = contagem.get(r.tarefa.estado.value, 0) + 1
    return {
        "grupo": publicar_grupo(grupo, contagem),
        "itens": [publicar(runtime, r) for r in tarefas],
    }


@router.post("/api/grupos/{grupo_id}/cancelar", dependencies=[protecao_docs])
def cancelar_grupo(grupo_id: UUID, request: Request):
    runtime = obter_runtime(request)
    _grupo(runtime, grupo_id)
    try:
        return {"canceladas": runtime.supervisor.cancelar_grupo(grupo_id)}
    except ErroSupervisor as erro:
        raise HTTPException(503, str(erro)) from erro


@router.post("/api/grupos/{grupo_id}/repetir", status_code=202, dependencies=[protecao_docs, termos_vigentes])
def repetir_falhas(grupo_id: UUID, request: Request):
    runtime = obter_runtime(request)
    _grupo(runtime, grupo_id)
    try:
        novas = runtime.supervisor.repetir_falhas_grupo(grupo_id)
    except ErroSupervisor as erro:
        raise HTTPException(503, str(erro)) from erro
    return {"repetidas": len(novas)}


@router.post("/api/grupos/{grupo_id}/remover", dependencies=[protecao_docs])
def remover_grupo_da_fila(grupo_id: UUID, request: Request):
    runtime = obter_runtime(request)
    _grupo(runtime, grupo_id)
    try:
        return {"removidos": runtime.repositorio.remover_grupo_da_fila(grupo_id)}
    except ConflitoTarefa as erro:
        raise HTTPException(409, str(erro)) from erro
