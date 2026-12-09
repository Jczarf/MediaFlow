"""Relatório de problema: o que uma pessoa sem conhecimento técnico envia ao suporte.

Reúne versão, sistema, dependências do motor e o fim do registro, sem dados
pessoais: a pasta pessoal vira "~", o token de sessão e endereços com
parâmetros são omitidos. O MediaFlow não tem telemetria; o relatório só sai
da máquina se a pessoa o enviar.
"""

import os
import platform
import re
import sys
from datetime import datetime
from pathlib import Path

from mediaflow import __version__
from mediaflow.services.infraestrutura.registro import caminho_registro
from mediaflow.services.infraestrutura.sessao import ler_token

LINHAS_REGISTRO = 200
_URL_COM_PARAMETROS = re.compile(r"(https?://[^\s?\"']+)\?[^\s\"']*")


def anonimizar(texto: str, dados: Path, token: str | None = None) -> str:
    for segredo in {token, ler_token(dados)} - {None, ""}:
        texto = texto.replace(segredo, "<token omitido>")
    casa = str(Path.home())
    if casa and casa != "/":
        texto = texto.replace(casa, "~")
    usuario = os.environ.get("USER") or os.environ.get("USERNAME")
    if usuario and len(usuario) > 2:
        texto = re.sub(rf"(?<![\w-]){re.escape(usuario)}(?![\w-])", "<usuário>", texto)
    # Endereços com consulta podem identificar a mídia ou a conta: fica só o caminho.
    return _URL_COM_PARAMETROS.sub(r"\1?…", texto)


def _fim_do_registro(dados: Path, linhas: int) -> list[str]:
    registro = caminho_registro(dados)
    coletadas: list[str] = []
    # O registro gira: completa com o arquivo anterior se o atual for curto.
    for caminho in (registro, registro.with_name(registro.name + ".1")):
        try:
            conteudo = caminho.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        coletadas = conteudo[-(linhas - len(coletadas)):] + coletadas if len(coletadas) < linhas else coletadas
        if len(coletadas) >= linhas:
            break
    return coletadas[-linhas:]


def gerar(dados: Path, *, linhas: int = LINHAS_REGISTRO, token: str | None = None) -> str:
    from mediaflow.services.infraestrutura.prontidao import diagnosticar
    try:
        from yt_dlp.version import __version__ as versao_ytdlp
    except ImportError:
        versao_ytdlp = "indisponível"
    try:
        problemas = diagnosticar()
    except Exception as erro:  # o relatório sai mesmo com o diagnóstico quebrado
        problemas = [f"Diagnóstico falhou: {type(erro).__name__}"]
    pacote = "pacote nativo" if os.environ.get("MEDIAFLOW_PACOTE_NATIVO") else "código-fonte"
    partes = [
        "Relatório de problema do MediaFlow",
        f"Gerado em: {datetime.now().astimezone().isoformat(timespec='seconds')}",
        "",
        f"MediaFlow: {__version__} ({pacote})",
        f"yt-dlp: {versao_ytdlp}",
        f"Sistema: {platform.platform()} ({platform.machine()})",
        f"Python: {sys.version.split()[0]}",
        f"Pasta de dados: {dados}",
        "",
        "Dependências do motor:",
        *([f"  - {p}" for p in problemas] or ["  FFmpeg, FFprobe e Node.js disponíveis."]),
        "",
        f"Fim do registro (até {linhas} linhas):",
        *(_fim_do_registro(dados, linhas) or ["  (registro vazio ou inexistente)"]),
    ]
    try:
        # Windows: falhas antes de o servidor existir.
        abertura = (Path(dados) / "logs" / "abertura.log").read_text(encoding="utf-8", errors="replace").splitlines()
        partes += ["", "Falhas de abertura:", *abertura[-60:]]
    except OSError:
        pass
    return anonimizar("\n".join(partes) + "\n", dados, token)
