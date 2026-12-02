import pytest
from fastapi.testclient import TestClient

from mediaflow.app import criar_app

# Sessão fixa nos testes; em uso real vem de <dados>/sessao.token.
TOKEN = "token-de-teste-0123456789abcdefghijklmnopqrstu"
AUTORIZACAO = {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture(autouse=True)
def _origem_local(origem_local):
    """Integração usa origem HTTP local; a recusa de hosts fora da CDN é testada em unit/."""


def aceitar_termos(cliente):
    termos = cliente.get("/api/termos").json()
    resposta = cliente.post("/api/termos", json={
        "versao": termos["versao"], "sha256": termos["sha256"], "confirmado": True,
    })
    assert resposta.status_code == 204, resposta.text


@pytest.fixture
def client(tmp_path):
    with TestClient(criar_app(tmp_path, token=TOKEN), base_url="http://127.0.0.1:8000",
                    client=("127.0.0.1", 50000), headers={"X-MediaFlow": "1", **AUTORIZACAO}) as cliente:
        aceitar_termos(cliente)
        yield cliente
