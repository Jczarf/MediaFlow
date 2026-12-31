"""Composição da aplicação: diretório de dados, ciclo de vida, middleware e rotas."""

import asyncio
import logging
import os
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles

from mediaflow import __version__
from mediaflow.api.middleware import proteger_local
from mediaflow.api.rotas import apresentacao, atualizacao, backup, biblioteca, downloads, midia, pagina, playlists, sistema
from mediaflow.services.execucao.runtime import RuntimeDownloads
from mediaflow.services.execucao.supervisor import SupervisorDownloads
from mediaflow.services.infraestrutura import registro as logs
from mediaflow.services.infraestrutura import sessao
from mediaflow.services.infraestrutura.apresentacao import ApresentacaoLocal
from mediaflow.services.infraestrutura.atualizacao import Atualizacoes
from mediaflow.services.infraestrutura.capas import Capas
from mediaflow.services.infraestrutura.legendas import Legendas
from mediaflow.services.infraestrutura.ondas import Ondas
from mediaflow.services.infraestrutura.privado import preparar_diretorio
from mediaflow.services.infraestrutura.prontidao import versao_ytdlp

STATIC_DIR = Path(__file__).resolve().parent / "static"
logger = logging.getLogger("mediaflow.api")


def diretorio_dados(dados: Path | None = None) -> Path:
    caminho = dados or os.environ.get("MEDIAFLOW_DATA_DIR")
    if caminho is None:
        if os.name == "nt":
            local = os.environ.get("LOCALAPPDATA") or Path.home() / "AppData" / "Local"
            caminho = Path(local) / "MediaFlow"
        else:
            caminho = Path.home() / ".local" / "share" / "mediaflow"
    return Path(caminho).resolve()


def criar_app(dados: Path | None = None, *, fabrica=SupervisorDownloads, token: str | None = None):
    """`token` fixo serve a testes; em uso normal vem de <dados>/sessao.token."""
    diretorio = diretorio_dados(dados)

    @asynccontextmanager
    async def lifespan(aplicacao):
        preparar_diretorio(diretorio)
        aplicacao.state.token = token or sessao.carregar_ou_criar(diretorio)
        apresentacao_local = ApresentacaoLocal(diretorio)
        aplicacao.state.apresentacao = apresentacao_local
        aplicacao.state.atualizacoes = Atualizacoes(diretorio)
        aplicacao.state.capas = Capas(diretorio)
        aplicacao.state.ondas = Ondas(diretorio)
        aplicacao.state.legendas = Legendas(diretorio)
        handler = logs.configurar(diretorio)
        aplicacao.state.registro = logs.caminho_registro(diretorio)
        aplicacao.state.dados = diretorio
        try:
            try:
                runtime = await asyncio.to_thread(
                    RuntimeDownloads, diretorio, fabrica, autorizado=lambda: apresentacao_local.aceito,
                )
            except Exception:
                logger.exception("Falha ao iniciar o motor local.")
                raise
            logs.registrar_inicio(versao_ytdlp())
            aplicacao.state.runtime = runtime
            try:
                yield
            finally:
                await asyncio.to_thread(runtime.encerrar)
                logger.info("MediaFlow encerrado.")
        finally:
            logs.remover(handler)

    # Sem /docs e /redoc: as páginas do FastAPI carregam scripts de uma CDN, que
    # rodariam com a sessão do usuário. A especificação continua em /openapi.json.
    aplicacao = FastAPI(title="MediaFlow", version=__version__, lifespan=lifespan,
                        docs_url=None, redoc_url=None)
    aplicacao.middleware("http")(proteger_local)
    aplicacao.mount("/static", StaticFiles(directory=STATIC_DIR), name="static")
    for modulo in (pagina, sistema, apresentacao, atualizacao, midia, downloads, biblioteca, backup, playlists):
        aplicacao.include_router(modulo.router)
    return aplicacao


app = criar_app()
