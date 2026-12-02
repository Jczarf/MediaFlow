"""Versão nova: estado conhecido, verificação e decisão da pessoa."""

from typing import Literal

from fastapi import APIRouter, HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field

from mediaflow.api.dependencias import protecao_docs, termos_vigentes
from mediaflow.services.infraestrutura.atualizacao import FalhaVerificacao

router = APIRouter()


class Verificar(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    manual: bool = False


class Decisao(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    acao: Literal["adiar", "ignorar", "baixar", "ativar", "desativar"]
    versao: str | None = Field(default=None, max_length=20)


@router.get("/api/atualizacao")
def estado(request: Request):
    return request.app.state.atualizacoes.estado()


# Sem aceite dos termos, nenhuma conexão é feita.
@router.post("/api/atualizacao/verificar", dependencies=[protecao_docs, termos_vigentes],
             responses={503: {"description": "GitHub inacessível"}})
def verificar(dados: Verificar, request: Request):
    try:
        return request.app.state.atualizacoes.verificar(manual=dados.manual)
    except FalhaVerificacao as erro:
        raise HTTPException(503, str(erro)) from erro


@router.post("/api/atualizacao", dependencies=[protecao_docs],
             responses={503: {"description": "Preferência não gravada"}})
def decidir(dados: Decisao, request: Request):
    try:
        return request.app.state.atualizacoes.decidir(dados.acao, dados.versao)
    except OSError as erro:
        raise HTTPException(503, "Não foi possível salvar a preferência neste dispositivo.") from erro
