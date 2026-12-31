"""Fila, biblioteca e operações sobre tarefas de download."""

import shutil
from datetime import UTC, datetime, timedelta
from uuid import UUID

from fastapi import APIRouter, HTTPException, Query, Request, Response
from fastapi.responses import FileResponse
from pydantic import AwareDatetime

from mediaflow.api.representacao import miniatura_permitida, publicar, publicar_grupo
from mediaflow.api.idempotencia import download_anterior, operacao_do_pedido, recibo_anterior
from mediaflow.api.dependencias import obter_runtime, obter_tarefa, protecao_docs, termos_vigentes
from mediaflow.domain.tarefas import EstadoTarefa, TarefaDownload, Trecho, trecho_do_registro
from mediaflow.exceptions import URLInvalidaError
from mediaflow.repositories.tarefas import LIMITE_PAGINA, LIMITE_SECAO, ConflitoTarefa, OperacaoRemovida, TarefaNaoEncontrada
from mediaflow.schemas.biblioteca import ChaveGrupo, EscopoBiblioteca, ExcluirDaBiblioteca
from mediaflow.schemas.downloads import (
    AtividadeRecente, CriarDownload, DownloadPublico, FilaDownloads, LoteTarefas, OndaAudio, PaginaDownloads,
    OrigemParada, RemoverProblemas, SecoesDaFila,
)
from mediaflow.services.execucao.supervisor import ErroSupervisor
from mediaflow.services.infraestrutura.capas import TIPOS
from mediaflow.services.infraestrutura.arquivos import apagar_publicado, arquivo_publicado, nome_saida
from mediaflow.services.motor.download import MARGEM_DISCO_BYTES
from mediaflow.services.motor.falhas import MENSAGENS, PERIODO_FALHAS, CodigoFalha, falha_do_link
from mediaflow.services.motor.origens import MENSAGEM_CONSULTAR_COMPARTILHAMENTO, ORIGENS, PREFIXOS_CANONICOS, identificar

router = APIRouter()

# Mais que os 5 s da interface, que é quem conta o tempo na tela (static/js/downloads.js).
CONCLUIDAS_NA_FILA = timedelta(seconds=10)
# Mais que o intervalo de consulta: uma falha rápida não passa sem aviso.
FALHAS_RECENTES = timedelta(seconds=15)


def _exigir_espaco(runtime):
    # Verificação barata na entrada; o motor confere a estimativa real do formato.
    try:
        livre = shutil.disk_usage(runtime.supervisor.destino).free
    except OSError:
        return
    if livre < MARGEM_DISCO_BYTES:
        raise HTTPException(507, MENSAGENS[CodigoFalha.DISCO])


@router.post("/api/downloads", response_model=DownloadPublico, status_code=202, dependencies=[protecao_docs, termos_vigentes],
             responses={507: {"description": "Espaço insuficiente no destino"}})
def criar_download(dados: CriarDownload, request: Request):
    runtime = obter_runtime(request)
    operacao = operacao_do_pedido(request, "download", dados)
    recibo = recibo_anterior(runtime.repositorio, operacao)
    if recibo is not None:
        return publicar(runtime, download_anterior(runtime.repositorio, recibo))
    if not runtime.pronto():
        raise HTTPException(503, "Motor local indisponível.")
    _exigir_espaco(runtime)
    try:
        endereco = identificar(dados.url)
        if endereco.tipo == "playlist":
            raise URLInvalidaError("Use a seleção da playlist para adicionar vários vídeos.")
        if endereco.compartilhamento:
            raise URLInvalidaError(MENSAGEM_CONSULTAR_COMPARTILHAMENTO)
        tarefa = TarefaDownload.criar(endereco.url, dados.formato_id)
        trecho = Trecho(dados.trecho_inicio, dados.trecho_fim) if dados.trecho_inicio is not None else None
        # Do início ao fim é a mídia inteira: baixa sem recortar.
        if trecho is not None and trecho.cobre_tudo(dados.duracao):
            trecho = None
        registro = runtime.supervisor.criar_tarefa(
            tarefa, titulo=dados.titulo.strip() or None if dados.titulo else None,
            miniatura=miniatura_permitida(dados.miniatura, endereco.url),
            duracao=trecho.duracao if trecho else dados.duracao, trecho=trecho, operacao=operacao,
        )
    except ConflitoTarefa as erro:
        raise HTTPException(409, str(erro)) from erro
    except OperacaoRemovida as erro:
        raise HTTPException(410, str(erro)) from erro
    except ErroSupervisor as erro:
        raise HTTPException(503, str(erro)) from erro
    except (URLInvalidaError, ValueError) as erro:
        raise HTTPException(400, str(erro)) from erro
    return publicar(runtime, registro)


@router.get("/api/downloads", response_model=list[DownloadPublico])
def listar_downloads(request: Request):
    runtime = obter_runtime(request)
    return [publicar(runtime, r) for r in runtime.repositorio.listar()]


@router.get("/api/fila", response_model=FilaDownloads)
def fila(request: Request, pagina: int = Query(0, ge=0, le=10**9), limite: int = Query(25, ge=1, le=LIMITE_PAGINA)):
    """
    O que falta terminar ou pede uma decisão, em ordem de chegada. As concluídas saem sozinhas: ficam só o
    tempo de a interface mostrar o resultado, e seguem na biblioteca.
    """
    runtime = obter_runtime(request)
    repositorio = runtime.repositorio
    agora = datetime.now(UTC)
    resultado = repositorio.paginar(limite=limite, pagina=pagina, arquivado=False,
                                    concluidas_desde=agora - CONCLUIDAS_NA_FILA)
    falhas = repositorio.falhas_por_link(resultado.registros, desde=agora - PERIODO_FALHAS, conta=falha_do_link)
    grupos = repositorio.resumir_grupos({r.grupo_id for r in resultado.registros if r.grupo_id is not None})
    return FilaDownloads(
        itens=[publicar(runtime, r, falhas.get(r.tarefa.id, 0)) for r in resultado.registros],
        grupos=[publicar_grupo(g, contagem) for g, contagem in grupos.values()],
        total=resultado.total, pagina=resultado.pagina, paginas=resultado.paginas,
        ha_concluidos=repositorio.existe(arquivado=False, estado=EstadoTarefa.CONCLUIDO),
        ativa=publicar(runtime, ativa) if (ativa := repositorio.ativa()) is not None else None,
    )


@router.get("/api/fila/secoes", response_model=SecoesDaFila)
def secoes_da_fila(request: Request, fila: int = Query(20, ge=1, le=LIMITE_SECAO),
                   problemas: int = Query(20, ge=1, le=LIMITE_SECAO), playlist: int = Query(50, ge=1, le=LIMITE_SECAO),
                   abertas: list[UUID] = Query([], max_length=50), problemas_apos: AwareDatetime | None = None):
    """A fila como a interface a mostra, consultada a cada segundo: cada seção com o seu limite."""
    runtime = obter_runtime(request)
    repositorio = runtime.repositorio
    agora = datetime.now(UTC)
    s = repositorio.secoes_da_fila(
        concluidas_desde=agora - CONCLUIDAS_NA_FILA, limite_fila=fila, limite_problemas=problemas,
        grupos_abertos=abertas, limite_grupo=playlist,
        problemas_apos=problemas_apos.astimezone(UTC) if problemas_apos else None,
        falhas_desde=agora - FALHAS_RECENTES,
    )
    falhas = repositorio.falhas_por_link(
        [*s.problemas, *s.falhas_recentes, *(r for itens in s.itens_grupos.values() for r in itens)], desde=agora - PERIODO_FALHAS, conta=falha_do_link)
    resumos = repositorio.resumir_grupos(set(s.grupos))

    def lista(registros):
        return [publicar(runtime, r, falhas.get(r.tarefa.id, 0)) for r in registros]

    return SecoesDaFila(
        andamento=lista(s.andamento), fila=lista(s.fila), problemas=lista(s.problemas),
        falhas_recentes=lista(s.falhas_recentes),
        grupos=[publicar_grupo(*resumos[g]) for g in s.grupos if g in resumos],
        itens_grupos={g: lista(itens) for g, itens in s.itens_grupos.items()}, totais=s.totais,
        paradas=[
            OrigemParada(origem=e.origem, motivo=e.motivo.value, proxima_tentativa=quando)
            for e, quando in runtime.supervisor.paradas() if repositorio.ha_pendentes(PREFIXOS_CANONICOS.get(e.origem, ()))
        ],
    )


@router.post("/api/fila/tentar-agora", status_code=204, dependencies=[protecao_docs])
def tentar_agora(request: Request):
    """Sem esperar a hora marcada depois de uma queda. O limite imposto por uma origem continua valendo."""
    obter_runtime(request).supervisor.tentar_agora()
    return Response(status_code=204)


@router.post("/api/fila/problemas/remover", dependencies=[protecao_docs])
def remover_problemas(dados: RemoverProblemas, request: Request):
    """Limpa a seção "Não concluídos": só tira da fila, e só o encerrado até o instante pedido."""
    return {"removidos": obter_runtime(request).repositorio.remover_problemas(dados.ate.astimezone(UTC))}


@router.post("/api/fila/problemas/repetir", status_code=202, dependencies=[protecao_docs, termos_vigentes],
             responses={507: {"description": "Espaço insuficiente no destino"},
                        503: {"description": "Motor local indisponível"}})
def repetir_problemas(request: Request):
    """Nova tentativa do que falhou ou foi interrompido fora de playlists; as canceladas ficam."""
    runtime = obter_runtime(request)
    if not runtime.pronto():
        raise HTTPException(503, "Motor local indisponível.")
    _exigir_espaco(runtime)
    try:
        return {"repetidas": len(runtime.supervisor.repetir_problemas())}
    except ErroSupervisor as erro:
        raise HTTPException(503, str(erro)) from erro


@router.get("/api/biblioteca", response_model=PaginaDownloads)
def biblioteca(request: Request, busca: str = Query("", max_length=200),
               pagina: int = Query(0, ge=0, le=10**9), limite: int = Query(20, ge=1, le=LIMITE_PAGINA),
               origem: str = Query("", max_length=20),
               tipo: str = Query("", pattern="^(?:video|audio)?$"),
               ordem: str = Query("recentes", pattern="^(?:recentes|nome|tamanho|colecao)$"),
               grupo: EscopoBiblioteca | None = None, fora_grupo: ChaveGrupo | None = None):
    """Concluídos, inclusive arquivados; opcionalmente de uma origem ou de um tipo, na ordem pedida."""
    runtime = obter_runtime(request)
    if origem and origem not in ORIGENS:
        raise HTTPException(400, "Origem desconhecida.")
    resultado = runtime.repositorio.paginar(
        limite=limite, pagina=pagina, estado=EstadoTarefa.CONCLUIDO, busca=busca, ordem=ordem,
        prefixos=PREFIXOS_CANONICOS[origem] if origem else None, tipo=tipo or None, grupo_biblioteca=grupo, fora_grupo_biblioteca=fora_grupo,
    )
    return PaginaDownloads(
        itens=[publicar(runtime, r) for r in resultado.registros],
        total=resultado.total, pagina=resultado.pagina, paginas=resultado.paginas,
    )


@router.get("/api/biblioteca/do-link", response_model=list[DownloadPublico],
            responses={400: {"description": "Endereço inválido ou não suportado"}})
def ja_baixados_do_link(request: Request, url: str = Query(min_length=1, max_length=2048)):
    """O que já se tem deste endereço: os arquivos ainda no disco e o que está na fila. Responde sem consultar a origem."""
    runtime = obter_runtime(request)
    try:
        endereco = identificar(url)
    except URLInvalidaError as erro:
        raise HTTPException(400, str(erro)) from erro
    if endereco.tipo == "playlist" or endereco.compartilhamento:
        return []
    publicos = [publicar(runtime, r) for r in runtime.repositorio.do_link(endereco.url)]
    return [p for p in publicos if p.estado != EstadoTarefa.CONCLUIDO or p.arquivo_url is not None]


@router.post("/api/biblioteca/excluir", dependencies=[protecao_docs])
def excluir_da_biblioteca(dados: ExcluirDaBiblioteca, request: Request):
    """
    Exclusão pedida pelo usuário: o registro sai primeiro e o arquivo
    publicado é apagado em seguida. `falhas` conta os arquivos que ficaram
    (ausentes, alterados fora do MediaFlow ou em uso).
    """
    removidos = obter_runtime(request).repositorio.excluir_concluidas(dados.ids, grupo_biblioteca=dados.grupo)
    falhas = sum(1 for registro in removidos if not apagar_publicado(registro))
    apagados = [registro.tarefa.id for registro in removidos]
    request.app.state.capas.apagar(apagados)
    request.app.state.ondas.apagar(apagados)
    request.app.state.legendas.apagar(apagados)
    return {"excluidos": len(removidos), "falhas": falhas}


@router.post("/api/downloads/remover", dependencies=[protecao_docs])
def remover_da_fila(dados: LoteTarefas, request: Request):
    """Tira da fila tarefas com falha, canceladas ou interrompidas; as demais ficam."""
    return {"removidos": obter_runtime(request).repositorio.remover_da_fila(dados.ids)}


@router.post("/api/downloads/arquivar-concluidos", dependencies=[protecao_docs])
def arquivar_concluidos(request: Request):
    ids = obter_runtime(request).repositorio.arquivar_concluidas_ids()
    return {"arquivados": len(ids), "ids": [str(i) for i in ids]}


@router.post("/api/downloads/desarquivar", dependencies=[protecao_docs])
def desarquivar_downloads(dados: LoteTarefas, request: Request):
    """Desfaz "Limpar concluídos" ou "Arquivar": os itens voltam para a fila."""
    return {"desarquivados": obter_runtime(request).repositorio.desarquivar_concluidas(dados.ids)}


@router.post("/api/downloads/{tarefa_id}/arquivar", status_code=204, dependencies=[protecao_docs],
             responses={404: {"description": "Tarefa não encontrada"},
                        409: {"description": "Tarefa ainda não concluída"}})
def arquivar_download(tarefa_id: UUID, request: Request):
    try:
        obter_runtime(request).repositorio.arquivar_concluida(tarefa_id)
    except TarefaNaoEncontrada as erro:
        raise HTTPException(404, "Tarefa não encontrada.") from erro
    except ConflitoTarefa as erro:
        raise HTTPException(409, str(erro)) from erro
    return Response(status_code=204)


@router.get("/api/downloads/{tarefa_id}", response_model=DownloadPublico)
def consultar_download(tarefa_id: UUID, request: Request):
    runtime = obter_runtime(request)
    return publicar(runtime, obter_tarefa(runtime, tarefa_id))


@router.post("/api/downloads/{tarefa_id}/cancelar", response_model=DownloadPublico, dependencies=[protecao_docs])
def cancelar_download(tarefa_id: UUID, request: Request):
    runtime = obter_runtime(request)
    if not runtime.ativo():
        raise HTTPException(503, "Supervisor indisponível.")
    try:
        registro = runtime.supervisor.cancelar(tarefa_id)
    except TarefaNaoEncontrada as erro:
        raise HTTPException(404, "Tarefa não encontrada.") from erro
    except ConflitoTarefa as erro:
        raise HTTPException(409, "Estado da tarefa alterado. Consulte novamente.") from erro
    return publicar(runtime, registro)


@router.post("/api/downloads/{tarefa_id}/repetir", response_model=DownloadPublico, status_code=202,
             dependencies=[protecao_docs, termos_vigentes],
             responses={404: {"description": "Tarefa não encontrada"},
                        409: {"description": "Tarefa ativa, concluída ou já repetida"},
                        507: {"description": "Espaço insuficiente no destino"},
                        503: {"description": "Motor local indisponível"}})
def repetir_download(tarefa_id: UUID, request: Request):
    runtime = obter_runtime(request)
    if not runtime.pronto():
        raise HTTPException(503, "Motor local indisponível.")
    _exigir_espaco(runtime)
    try:
        registro = runtime.supervisor.repetir(tarefa_id)
    except TarefaNaoEncontrada as erro:
        raise HTTPException(404, "Tarefa não encontrada.") from erro
    except ConflitoTarefa as erro:
        raise HTTPException(409, "Esta tarefa não pode ser repetida. Consulte a fila novamente.") from erro
    except ErroSupervisor as erro:
        raise HTTPException(503, str(erro)) from erro
    return publicar(runtime, registro)


TIPOS_MIDIA = {"mp4": "video/mp4", "mp3": "audio/mpeg", "m4a": "audio/mp4"}


@router.get("/api/atividade", response_model=AtividadeRecente)
def atividade(request: Request, limite: int = Query(10, ge=1, le=LIMITE_PAGINA)):
    """Concluídos e falhas recentes, com avisos do motor: alimenta o sino da interface."""
    runtime = obter_runtime(request)
    return AtividadeRecente(
        itens=[publicar(runtime, r) for r in runtime.repositorio.finalizadas_recentes(limite)],
        avisos=runtime.avisos(),
    )


@router.get("/api/downloads/{tarefa_id}/arquivo")
def arquivo_download(tarefa_id: UUID, request: Request, reproduzir: bool = False):
    """Salva como anexo; com `reproduzir`, entrega inline para o player (suporta Range)."""
    runtime = obter_runtime(request)
    registro = obter_tarefa(runtime, tarefa_id)
    t = registro.tarefa
    if t.estado != EstadoTarefa.CONCLUIDO:
        raise HTTPException(409, "Arquivo ainda indisponível.")
    arquivo = arquivo_publicado(registro)
    if arquivo is None:
        raise HTTPException(404, "Arquivo não encontrado ou alterado.")
    if reproduzir:
        return FileResponse(arquivo, filename=nome_saida(registro.exibido, t.formato_id, trecho_do_registro(registro)),
                            media_type=TIPOS_MIDIA[t.formato_id.split("-")[0]],
                            content_disposition_type="inline")
    return FileResponse(arquivo, filename=nome_saida(registro.exibido, t.formato_id, trecho_do_registro(registro)),
                        media_type="application/octet-stream")


@router.get("/api/downloads/{tarefa_id}/capa", response_class=FileResponse,
            responses={404: {"description": "Mídia sem capa"}})
def capa_download(tarefa_id: UUID, request: Request):
    """Capa guardada de uma mídia concluída; na primeira vez, é buscada na origem."""
    registro = obter_tarefa(obter_runtime(request), tarefa_id)
    capa = request.app.state.capas.obter(registro) if registro.tarefa.estado == EstadoTarefa.CONCLUIDO else None
    if capa is None:
        raise HTTPException(404, "Mídia sem capa.")
    return FileResponse(capa, media_type=TIPOS[capa.suffix[1:]])


@router.get("/api/downloads/{tarefa_id}/onda", response_model=OndaAudio,
            responses={404: {"description": "Mídia sem desenho do som"}})
def onda_download(tarefa_id: UUID, request: Request):
    """Volume de cada pedaço de um áudio concluído; na primeira vez, é medido no arquivo."""
    registro = obter_tarefa(obter_runtime(request), tarefa_id)
    audio = registro.tarefa.formato_id.startswith(("mp3-", "m4a-"))
    concluido = registro.tarefa.estado == EstadoTarefa.CONCLUIDO
    picos = request.app.state.ondas.obter(registro) if audio and concluido else None
    if picos is None:
        raise HTTPException(404, "Mídia sem desenho do som.")
    return OndaAudio(picos=picos)


@router.get("/api/downloads/{tarefa_id}/legendas", response_model=list[str])
def legendas_download(tarefa_id: UUID, request: Request):
    """Idiomas das legendas guardadas com o vídeo, português primeiro."""
    obter_tarefa(obter_runtime(request), tarefa_id)
    return request.app.state.legendas.idiomas(tarefa_id)


@router.get("/api/downloads/{tarefa_id}/legendas/{idioma}", response_class=FileResponse,
            responses={404: {"description": "Vídeo sem legenda neste idioma"}})
def legenda_download(tarefa_id: UUID, idioma: str, request: Request):
    obter_tarefa(obter_runtime(request), tarefa_id)
    legenda = request.app.state.legendas.arquivo(tarefa_id, idioma)
    if legenda is None:
        raise HTTPException(404, "Vídeo sem legenda neste idioma.")
    return FileResponse(legenda, media_type="text/vtt; charset=utf-8")
