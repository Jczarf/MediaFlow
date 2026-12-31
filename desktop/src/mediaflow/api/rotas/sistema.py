"""Vida, identificação, estado do motor e configurações locais."""

import os
import shutil
import subprocess

from fastapi import APIRouter, HTTPException, Request, Response
from fastapi.responses import PlainTextResponse

from mediaflow import __version__
from mediaflow.api.dependencias import obter_runtime, protecao_docs
from mediaflow.repositories.biblioteca import RepositorioBiblioteca
from mediaflow.schemas.downloads import ConfigurarDestino, EspacoEmDisco, EstadoConfiguracoes, Versoes
from mediaflow.services.execucao.supervisor import ErroSupervisor
from mediaflow.services.infraestrutura.prontidao import versao_ytdlp
from mediaflow.services.infraestrutura.transferencia import TransferenciaRecusada, limpar_temporarios

router = APIRouter()


@router.get("/api/health")
def health():
    return {"status": "ok"}


@router.get("/api/info")
def info():
    return {"nome": "MediaFlow", "versao": __version__, "ambiente": "desenvolvimento"}


@router.post("/api/encerrar", status_code=202, dependencies=[protecao_docs],
             responses={503: {"description": "Processo sem encerramento pela API"}})
def encerrar(request: Request):
    """
    Encerramento ordenado pedido por outra execução do comando `mediaflow`
    (uma versão nova substituindo esta). Exige o token do usuário, como as
    demais rotas: só quem tem acesso ao diretório de dados pode pedir.
    """
    parar = getattr(request.app.state, "encerrar", None)
    if parar is None:
        raise HTTPException(503, "Este processo não aceita encerramento pela API.")
    parar()
    return Response(status_code=202)


@router.get("/api/diagnostico", response_class=PlainTextResponse)
def diagnostico(request: Request):
    """Relatório de problema para enviar ao suporte, sem dados pessoais."""
    from mediaflow.services.infraestrutura.relatorio import gerar
    return PlainTextResponse(gerar(request.app.state.dados, token=getattr(request.app.state, "token", None)))


@router.get("/api/motor")
def motor(request: Request):
    runtime = obter_runtime(request)
    return {"ativo": runtime.ativo(), "pronto": runtime.pronto(), "problemas": runtime.problemas(),
            "avisos": runtime.avisos(), "reiniciando": runtime.reiniciando(), "reinicios": runtime.reinicios,
            "versoes": {"mediaflow": __version__, "yt_dlp": versao_ytdlp()}}


def _espaco_em_disco(runtime) -> EspacoEmDisco | None:
    try:
        disco = shutil.disk_usage(runtime.supervisor.destino)
    except OSError:
        return None
    ocupado = RepositorioBiblioteca(runtime.repositorio).composicao()["bytes"]
    return EspacoEmDisco(biblioteca=ocupado, livre=disco.free, total=disco.total)


def _estado_configuracoes(request):
    runtime = obter_runtime(request)
    return EstadoConfiguracoes(
        destino=str(runtime.supervisor.destino), problemas=runtime.problemas(),
        avisos=runtime.avisos(), registro=str(request.app.state.registro),
        versoes=Versoes(mediaflow=__version__, yt_dlp=versao_ytdlp()), espaco=_espaco_em_disco(runtime),
    )


@router.get("/api/configuracoes", response_model=EstadoConfiguracoes)
def configuracoes(request: Request):
    return _estado_configuracoes(request)


@router.post("/api/configuracoes", response_model=EstadoConfiguracoes, dependencies=[protecao_docs])
def configurar_destino(dados: ConfigurarDestino, request: Request):
    runtime = obter_runtime(request)
    if not runtime.ativo():
        raise HTTPException(503, "Supervisor indisponível.")
    try:
        with runtime.transferencias.exclusivo():
            # Restos de uma transferência interrompida não podem travar a troca de pasta.
            limpar_temporarios(runtime.supervisor.trabalho)
            runtime.supervisor.alterar_destino(dados.destino)
    except (ErroSupervisor, TransferenciaRecusada) as erro:
        raise HTTPException(409, str(erro)) from erro
    except (ValueError, OSError) as erro:
        raise HTTPException(400, "Destino inválido, inacessível ou sem suporte a hard links.") from erro
    return _estado_configuracoes(request)


@router.post("/api/destino/abrir", status_code=204, dependencies=[protecao_docs],
             responses={501: {"description": "Gerenciador de arquivos indisponível"}})
def abrir_destino(request: Request):
    """Abre o destino configurado no gerenciador de arquivos do usuário.

    Nunca recebe caminho do cliente: só o diretório já validado pelo supervisor.
    """
    destino = obter_runtime(request).supervisor.destino
    if os.name == "nt":
        try:
            if not destino.is_dir():
                raise FileNotFoundError
            os.startfile(destino)
        except OSError as erro:
            raise HTTPException(501, "Não foi possível abrir a pasta neste sistema.") from erro
        return Response(status_code=204)
    abridor = shutil.which("xdg-open")
    if abridor is None or not destino.is_dir():
        raise HTTPException(501, "Não foi possível abrir a pasta neste sistema.")
    subprocess.Popen([abridor, str(destino)], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                     stderr=subprocess.DEVNULL, start_new_session=True, close_fds=True)
    return Response(status_code=204)
