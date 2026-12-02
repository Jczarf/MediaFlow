"""Token de sessão local: separa o usuário dono dos demais usuários da máquina.

O loopback é acessível a qualquer usuário local. O token fica em
<dados>/sessao.token com permissões privadas (600 no diretório 700 no Linux,
ACL para o usuário e SYSTEM no Windows).
O comando `mediaflow` abre /?token=…; o servidor troca o token por um cookie
HttpOnly e SameSite=Strict. O token persiste entre reinícios, para que abas
abertas continuem válidas após reiniciar o servidor.
"""

import re
import secrets
from pathlib import Path

from mediaflow.services.infraestrutura.privado import abrir_privado, proteger_arquivo

NOME_ARQUIVO = "sessao.token"
COOKIE = "mediaflow_sessao"
_FORMATO = re.compile(r"[A-Za-z0-9_-]{43}")


def caminho_token(dados: Path) -> Path:
    return Path(dados) / NOME_ARQUIVO


def ler_token(dados: Path) -> str | None:
    try:
        valor = caminho_token(dados).read_text(encoding="ascii").strip()
    except (OSError, UnicodeDecodeError):
        return None
    return valor if _FORMATO.fullmatch(valor) else None


def carregar_ou_criar(dados: Path) -> str:
    existente = ler_token(dados)
    if existente is not None:
        proteger_arquivo(caminho_token(dados))
        return existente
    token = secrets.token_urlsafe(32)
    with abrir_privado(caminho_token(dados), "w", encoding="ascii") as arquivo:
        arquivo.write(token)
    return token
