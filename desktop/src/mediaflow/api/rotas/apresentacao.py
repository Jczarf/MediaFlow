"""Termos, preferências e licenças da instalação local."""

import os
from dataclasses import asdict

from fastapi import APIRouter, HTTPException, Request, Response
from fastapi.responses import FileResponse
from pydantic import BaseModel, ConfigDict

from mediaflow import __version__
from mediaflow.api.dependencias import protecao_docs
from mediaflow.services.infraestrutura import janela
from mediaflow.services.infraestrutura.apresentacao import DOCUMENTOS, DocumentoDesatualizado, links_oficiais

router = APIRouter()


class Aceite(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    versao: str
    sha256: str
    confirmado: bool


class PreferenciaJanela(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    janela: bool


class PreferenciaSobre(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    ocultar: bool


@router.get("/api/termos")
def termos(request: Request):
    apresentacao = request.app.state.apresentacao
    return {**asdict(apresentacao.documento), "aceito": apresentacao.aceito}


@router.post("/api/termos", status_code=204, dependencies=[protecao_docs])
def aceitar(dados: Aceite, request: Request):
    if not dados.confirmado:
        raise HTTPException(422, "Marque a declaração de leitura para aceitar.")
    try:
        request.app.state.apresentacao.aceitar(dados.versao, dados.sha256)
    except DocumentoDesatualizado as erro:
        raise HTTPException(409, str(erro)) from erro
    except (OSError, ValueError) as erro:
        raise HTTPException(503, "Não foi possível salvar o aceite neste dispositivo. Tente novamente.") from erro
    return Response(status_code=204)


@router.get("/api/janela")
def abertura(request: Request):
    """Como a interface abre e se o navegador padrão tem janela própria."""
    return {"janela": janela.janela_preferida(request.app.state.dados),
            "disponivel": janela.comando_do_navegador() is not None}


@router.post("/api/janela", status_code=204, dependencies=[protecao_docs])
def escolher_abertura(dados: PreferenciaJanela, request: Request):
    try:
        janela.salvar_preferencia(request.app.state.dados, dados.janela)
    except (OSError, ValueError) as erro:
        raise HTTPException(503, "Não foi possível salvar a preferência neste dispositivo.") from erro
    return Response(status_code=204)


@router.get("/api/sobre")
def sobre(request: Request):
    return {"versao": __version__, "ocultar": request.app.state.apresentacao.ocultar_sobre, **links_oficiais()}


@router.post("/api/sobre", status_code=204, dependencies=[protecao_docs])
def preferencia(dados: PreferenciaSobre, request: Request):
    try:
        request.app.state.apresentacao.salvar_sobre(dados.ocultar)
    except (OSError, ValueError) as erro:
        raise HTTPException(503, "Não foi possível salvar a preferência neste dispositivo.") from erro
    return Response(status_code=204)


@router.get("/api/licencas/mediaflow")
def licenca():
    return FileResponse(DOCUMENTOS / "MediaFlow-MIT.txt", media_type="text/plain")


@router.get("/api/licencas/terceiros")
def terceiros():
    plataforma = "windows" if os.name == "nt" else "linux"
    return FileResponse(DOCUMENTOS / f"terceiros-{plataforma}.txt", media_type="text/plain")
