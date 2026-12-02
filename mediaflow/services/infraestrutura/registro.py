"""Registro em arquivo rotativo no diretório de dados.

Privacidade: registra identificadores de tarefa, formatos, estados e códigos
de falha; nunca URLs, títulos ou caminhos de arquivos baixados. Exceções são
gravadas sem a mensagem. O arquivo pode ser compartilhado para diagnóstico
sem expor o que foi baixado.
"""

import logging
import platform
import traceback
from logging.handlers import RotatingFileHandler
from pathlib import Path

from mediaflow import __version__
from mediaflow.services.infraestrutura.privado import abrir_privado, proteger_arquivo, restringir_diretorio

LOGGER_RAIZ = "mediaflow"
TAMANHO_MAXIMO = 1024 * 1024
ARQUIVOS_ANTERIORES = 5
FORMATO = "%(asctime)s %(levelname)s %(name)s: %(message)s"


class FormatoSemDados(logging.Formatter):
    """Exceções registradas pelo tipo e pela pilha de chamadas, sem a mensagem.

    Mensagens de exceção podem conter URLs ou trechos do extrator; a pilha
    (arquivos, linhas e código-fonte) basta para diagnóstico.
    """

    def formatException(self, ei):
        tipo, _, tb = ei
        cadeia = "".join(traceback.format_tb(tb)).rstrip()
        return f"Traceback (most recent call last):\n{cadeia}\n{tipo.__module__}.{tipo.__qualname__}"


class ArquivoPrivado(RotatingFileHandler):
    """Registro criado com 600, inclusive os arquivos gerados na rotação."""

    def _open(self):
        return abrir_privado(Path(self.baseFilename), self.mode, self.encoding, self.errors)


def caminho_registro(dados: Path) -> Path:
    return Path(dados) / "logs" / "mediaflow.log"


def configurar(dados: Path) -> logging.Handler:
    """Anexa o arquivo ao logger `mediaflow`; devolve o handler para remoção."""
    caminho = caminho_registro(dados)
    caminho.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    restringir_diretorio(caminho.parent)
    for anterior in caminho.parent.glob("*.log*"):
        proteger_arquivo(anterior)
    handler = ArquivoPrivado(
        caminho, maxBytes=TAMANHO_MAXIMO, backupCount=ARQUIVOS_ANTERIORES, encoding="utf-8",
    )
    handler.setFormatter(FormatoSemDados(FORMATO))
    handler.setLevel(logging.INFO)
    raiz = logging.getLogger(LOGGER_RAIZ)
    raiz.addHandler(handler)
    if raiz.level == logging.NOTSET or raiz.level > logging.INFO:
        raiz.setLevel(logging.INFO)
    return handler


def remover(handler: logging.Handler) -> None:
    logging.getLogger(LOGGER_RAIZ).removeHandler(handler)
    handler.close()


def registrar_inicio(versao_ytdlp: str) -> None:
    logging.getLogger(LOGGER_RAIZ).info(
        "MediaFlow %s iniciado; yt-dlp %s; Python %s; %s",
        __version__, versao_ytdlp, platform.python_version(), platform.platform(terse=True),
    )
