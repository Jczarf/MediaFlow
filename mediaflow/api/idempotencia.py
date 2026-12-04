"""Identidade opcional de uma tentativa de criação, independente do conteúdo da mídia."""

import hashlib
import json
from uuid import UUID

from fastapi import HTTPException, Request

from mediaflow.repositories.tarefas import ConflitoTarefa, Operacao, OperacaoRemovida


def operacao_do_pedido(request: Request, tipo: str, dados) -> Operacao | None:
    chave = request.headers.get("Idempotency-Key")
    if chave is None:
        return None
    try:
        valor = UUID(chave)
        if valor.version != 4 or str(valor) != chave.lower():
            raise ValueError
    except ValueError as erro:
        raise HTTPException(400, "Chave de operação inválida.") from erro
    corpo = json.dumps(dados.model_dump(mode="json"), sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return Operacao(valor, tipo, hashlib.sha256(corpo.encode()).hexdigest())


def recibo_anterior(repositorio, operacao):
    if operacao is None:
        return None
    try:
        return repositorio.recibo(operacao)
    except ConflitoTarefa as erro:
        raise HTTPException(409, str(erro)) from erro


def download_anterior(repositorio, recibo):
    try:
        return repositorio.download_do_recibo(recibo)
    except OperacaoRemovida as erro:
        raise HTTPException(410, str(erro)) from erro
