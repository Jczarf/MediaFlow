"""Autorização por token local: outros usuários da máquina não acessam dados."""

import os
import stat

import pytest
from fastapi.testclient import TestClient

from mediaflow.app import criar_app
from mediaflow.services.infraestrutura.sessao import COOKIE, carregar_ou_criar, caminho_token, ler_token

BASE = "http://127.0.0.1:8000"


@pytest.fixture
def anonimo(tmp_path):
    with TestClient(criar_app(tmp_path / "dados"), base_url=BASE, client=("127.0.0.1", 50000),
                    follow_redirects=False) as cliente:
        yield cliente


@pytest.mark.parametrize("metodo, caminho", [
    ("GET", "/api/fila"), ("GET", "/api/biblioteca"), ("GET", "/api/configuracoes"),
    ("GET", "/api/motor"), ("GET", "/api/downloads"), ("GET", "/docs"), ("GET", "/openapi.json"),
    ("POST", "/api/downloads"), ("POST", "/api/media/info"),
])
def test_sem_sessao_nada_e_exposto(anonimo, metodo, caminho):
    resposta = anonimo.request(metodo, caminho, json={}, headers={"X-MediaFlow": "1"})
    assert resposta.status_code == 401
    assert resposta.json() == {"detail": "Sessão não autorizada. Abra o MediaFlow pelo comando mediaflow."}
    assert resposta.headers["Cache-Control"] == "no-store"


def test_rotas_publicas_nao_tem_dados(anonimo):
    assert anonimo.get("/api/health").json() == {"status": "ok"}
    assert anonimo.get("/api/info").json()["nome"] == "MediaFlow"
    assert anonimo.get("/static/css/base.css").status_code == 200
    pagina = anonimo.get("/")
    assert pagina.status_code == 401 and "Sessão não autorizada" in pagina.text
    assert "mediaflow" in pagina.text


def test_token_na_url_vira_cookie_restrito(anonimo, tmp_path):
    token = ler_token(tmp_path / "dados")
    assert anonimo.get("/", params={"token": "errado"}).status_code == 401
    entrada = anonimo.get("/", params={"token": token})
    assert entrada.status_code == 303 and entrada.headers["location"] == "/"
    cookie = entrada.headers["set-cookie"].lower()
    assert f"{COOKIE}={token}".lower() in cookie
    assert "httponly" in cookie and "samesite=strict" in cookie and "path=/" in cookie
    # Com o cookie, a página e a API respondem; o token não fica na URL.
    anonimo.cookies.set(COOKIE, token)
    assert anonimo.get("/").status_code == 200
    assert anonimo.get("/api/fila").status_code == 200


def test_cookie_ou_bearer_invalidos_sao_recusados(anonimo, tmp_path):
    token = ler_token(tmp_path / "dados")
    assert anonimo.get("/api/fila", headers={"Authorization": f"Bearer {token}"}).status_code == 200
    assert anonimo.get("/api/fila", headers={"Authorization": f"Bearer {token[:-1]}x"}).status_code == 401
    assert anonimo.get("/api/fila", headers={"Cookie": f"{COOKIE}={token[:-1]}"}).status_code == 401
    # Bearer presente e inválido não é compensado por cookie válido.
    assert anonimo.get("/api/fila", headers={"Authorization": "Bearer x", "Cookie": f"{COOKIE}={token}"}).status_code == 401


def test_token_privado_e_persistente(tmp_path):
    dados = tmp_path / "dados"
    dados.mkdir(mode=0o700)
    primeiro = carregar_ou_criar(dados)
    if os.name == "nt":
        import win32security
        from mediaflow.services.infraestrutura.privado_windows import sid_usuario
        descritor = win32security.GetNamedSecurityInfo(
            str(caminho_token(dados)), win32security.SE_FILE_OBJECT,
            win32security.DACL_SECURITY_INFORMATION,
        )
        acl = descritor.GetSecurityDescriptorDacl()
        esperado = {win32security.ConvertSidToStringSid(sid_usuario()), "S-1-5-18"}
        assert {win32security.ConvertSidToStringSid(acl.GetAce(i)[2])
                for i in range(acl.GetAceCount())} == esperado
    else:
        assert stat.S_IMODE(caminho_token(dados).stat().st_mode) == 0o600
    assert len(primeiro) == 43 and carregar_ou_criar(dados) == primeiro
    # Conteúdo adulterado é substituído por um token novo e válido.
    caminho_token(dados).write_text("curto")
    novo = carregar_ou_criar(dados)
    assert novo != primeiro and ler_token(dados) == novo


def test_politica_de_conteudo_e_paginas_sem_cdn(client, anonimo):
    from mediaflow.api.middleware import POLITICA_CONTEUDO

    pagina = client.get("/")
    assert pagina.status_code == 200
    politica = pagina.headers["Content-Security-Policy"]
    assert politica == POLITICA_CONTEUDO
    for diretiva in ("default-src 'none'", "script-src 'self'", "connect-src 'self'", "frame-ancestors 'none'"):
        assert diretiva in politica
    assert "unsafe-inline" not in politica and "unsafe-eval" not in politica
    # A página de sessão tem um estilo embutido, liberado só pelo hash dele.
    sessao = anonimo.get("/")
    assert sessao.status_code == 401 and sessao.headers["Content-Security-Policy"] == POLITICA_CONTEUDO
    # /docs e /redoc carregariam scripts de cdn.jsdelivr.net com a sessão do usuário.
    assert client.get("/docs").status_code == 404
    assert client.get("/redoc").status_code == 404
    assert client.get("/openapi.json").status_code == 200
    assert "cdn." not in pagina.text
