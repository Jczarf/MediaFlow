"""Acesso ao runtime e às tarefas a partir da requisição."""

from fastapi import Depends, HTTPException, Request, Security
from fastapi.security import APIKeyHeader

from mediaflow.repositories.tarefas import TarefaNaoEncontrada

# Documenta na especificação OpenAPI o cabeçalho exigido pelo middleware em POSTs.
protecao_docs = Security(APIKeyHeader(name='X-MediaFlow', description='Use o valor 1 para operações locais.', auto_error=False))


def obter_runtime(request):
    return request.app.state.runtime


def obter_tarefa(runtime, tarefa_id):
    try:
        return runtime.repositorio.obter(tarefa_id)
    except TarefaNaoEncontrada as erro:
        raise HTTPException(404, "Tarefa não encontrada.") from erro


def _exigir_termos(request: Request):
    if not request.app.state.apresentacao.aceito:
        raise HTTPException(403, "Aceite os termos de uso vigentes para consultar ou baixar mídias.")


termos_vigentes = Depends(_exigir_termos)
