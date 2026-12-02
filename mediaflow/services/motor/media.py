"""Consulta de metadados: mídia individual das cinco origens e playlists do YouTube."""

import re
from datetime import date
from urllib.parse import urlsplit

from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadError

from mediaflow.exceptions import ErroExtracao, URLInvalidaError
from mediaflow.services.motor.falhas import FALHA_EXTRACAO, MENSAGENS, CodigoFalha, classificar, mensagem, nome_com_artigo
from mediaflow.services.motor.formatos import listar_planos_formatos
from mediaflow.services.motor.origens import Endereco, Origem, confirmar_destino, host_permitido, identificar
from mediaflow.services.motor.rede import somente_internet
from mediaflow.services.motor.sondagem import completar_formatos

# Itens lidos de uma playlist numa consulta. O YouTube entrega 100 itens por
# página na extração plana; mil itens são dez requisições, dentro do limite de
# tempo da consulta. Playlists maiores aparecem como carregadas parcialmente.
LIMITE_PLAYLIST = 1000

_INDISPONIVEIS = {"[private video]", "[deleted video]", "[unavailable video]"}


def normalizar_url_youtube(url: str) -> str:
    """Endereço canônico de um vídeo do YouTube (mantido para os chamadores antigos)."""
    endereco = identificar(url, "youtube")
    if endereco.tipo == "playlist":
        raise URLInvalidaError("Informe uma URL de vídeo individual.")
    return endereco.url


def normalizar_data_publicacao(valor: object) -> date | None:
    if not isinstance(valor, str):
        return None

    if not re.fullmatch(r"[0-9]{8}", valor):
        return None

    try:
        return date.fromisoformat(valor)
    except ValueError:
        return None


def normalizar_visualizacoes(valor: object) -> int | None:
    if type(valor) is not int or valor < 0:
        return None

    return valor


def _texto(valor: object, limite: int = 512) -> str | None:
    if not isinstance(valor, str) or not valor.strip():
        return None
    return valor.strip()[:limite]


def _dimensao(valor: object) -> int | None:
    return valor if type(valor) is int and 0 < valor < 100_000 else None


def miniatura_da_origem(origem: Origem, valor: object) -> str | None:
    """Só miniaturas HTTPS servidas pelos domínios de imagem da própria origem."""
    if not isinstance(valor, str) or len(valor) > 2048 or not valor.startswith("https://"):
        return None
    try:
        partes = urlsplit(valor)
        if partes.username or partes.password or partes.port not in (None, 443):
            return None
    except ValueError:
        return None
    return valor if host_permitido(partes.hostname, origem.hosts_miniatura) else None


def opcoes_extrator(origem: Origem, **extras) -> dict:
    """Opções comuns do yt-dlp: só os extratores da origem, nunca o genérico."""
    return {
        "quiet": True,
        "no_warnings": True,
        "socket_timeout": 15,
        "allowed_extractors": list(origem.extratores),
        "js_runtimes": {"node": {}},
        **extras,
    }


def _extrair(endereco: Endereco, url: str, **extras) -> dict:
    nome = nome_com_artigo(endereco.origem.nome)
    try:
        with somente_internet(), YoutubeDL(opcoes_extrator(endereco.origem, **extras)) as ydl:
            dados = ydl.extract_info(url, download=False)
    except DownloadError as erro:
        codigo = classificar(erro)
        raise ErroExtracao(mensagem(codigo, FALHA_EXTRACAO, nome), codigo=codigo) from erro
    if not isinstance(dados, dict):
        raise ErroExtracao("O extrator retornou dados inválidos.")
    confirmar_destino(endereco.origem, dados.get("webpage_url"))
    return dados


def extrair_metadados(url: str, origem: str | None = None, modo: str | None = None) -> dict:
    """Consulta um endereço já validado pela origem escolhida.

    Um link de vídeo com playlist pede uma escolha explícita (`modo` "video"
    ou "playlist"); sem ela, a resposta descreve as duas opções e nada é
    extraído.
    """
    endereco = identificar(url, origem)
    if endereco.tipo == "video_em_playlist":
        if modo is None:
            return {
                "tipo": "escolha", "origem": endereco.origem.id,
                "url_video": endereco.url, "url_playlist": endereco.url_playlist,
            }
        if modo == "playlist":
            return extrair_playlist(identificar(endereco.url_playlist, endereco.origem.id))
    if endereco.tipo == "playlist":
        return extrair_playlist(endereco)
    return extrair_midia(endereco)


def extrair_midia(endereco: Endereco) -> dict:
    origem = endereco.origem
    dados = _extrair(endereco, endereco.url, noplaylist=True)
    if dados.get("_type") == "playlist" or dados.get("entries") is not None:
        raise ErroExtracao("Esta publicação tem vários itens. O MediaFlow baixa publicações com um único vídeo.",
                           codigo=CodigoFalha.SEM_VIDEO)

    titulo = _texto(dados.get("title"))
    if not dados.get("id") or titulo is None:
        raise ErroExtracao("Os metadados retornados estão incompletos.")

    if dados.get("is_live") or dados.get("live_status") in ("is_live", "is_upcoming"):
        raise ErroExtracao(MENSAGENS[CodigoFalha.AO_VIVO], codigo=CodigoFalha.AO_VIVO)

    # Sem planos compatíveis a consulta ainda devolve os metadados; a interface
    # explica que não há formato que o MediaFlow consiga produzir.
    dados = {**dados, "formats": completar_formatos(dados.get("formats"), origem.hosts_midia)}
    planos = listar_planos_formatos(dados, origem.hosts_midia)

    return {
        "tipo": "midia",
        "origem": origem.id,
        "id": str(dados["id"])[:128],
        "titulo": titulo,
        "duracao": dados.get("duration") if type(dados.get("duration")) in (int, float) and dados["duration"] >= 0 else None,
        "autor": _texto(dados.get("channel")) or _texto(dados.get("uploader")),
        "miniatura": miniatura_da_origem(origem, dados.get("thumbnail")),
        # O endereço canônico, não o devolvido pelo extrator, é o que a fila guarda.
        "url": endereco.url,
        "plataforma": origem.nome,
        "data_publicacao": normalizar_data_publicacao(dados.get("upload_date")),
        "visualizacoes": normalizar_visualizacoes(dados.get("view_count")),
        "inscritos": normalizar_visualizacoes(dados.get("channel_follower_count")),
        "largura": _dimensao(dados.get("width")),
        "altura": _dimensao(dados.get("height")),
        "formatos": [plano.opcao.model_dump() for plano in planos],
    }


def extrair_playlist(endereco: Endereco) -> dict:
    """Lista os itens sem resolver formatos: cada vídeo é consultado só ao baixar."""
    origem = endereco.origem
    if not origem.playlists:
        raise URLInvalidaError(f"Playlists de {origem.nome} não são suportadas.")
    dados = _extrair(
        endereco, endereco.url_playlist,
        extract_flat="in_playlist", playlist_items=f"1:{LIMITE_PLAYLIST}", lazy_playlist=False,
    )
    entradas = dados.get("entries") or []
    itens = []
    for posicao, entrada in enumerate(entradas, start=1):
        if not isinstance(entrada, dict):
            continue
        video = entrada.get("id")
        if not isinstance(video, str) or not re.fullmatch(r"[A-Za-z0-9_-]{11}", video):
            continue
        titulo = _texto(entrada.get("title"))
        disponivel = (
            titulo is not None and titulo.lower() not in _INDISPONIVEIS
            and entrada.get("availability") not in ("private", "needs_auth", "subscriber_only", "premium_only")
            and entrada.get("live_status") not in ("is_live", "is_upcoming")
        )
        miniaturas = entrada.get("thumbnails") or []
        miniatura = next((miniatura_da_origem(origem, m.get("url")) for m in reversed(miniaturas)
                          if isinstance(m, dict) and miniatura_da_origem(origem, m.get("url"))), None)
        itens.append({
            "posicao": posicao,
            "id": video,
            "url": f"https://www.youtube.com/watch?v={video}",
            "titulo": titulo or "Vídeo indisponível",
            "duracao": entrada.get("duration") if type(entrada.get("duration")) in (int, float) else None,
            "autor": _texto(entrada.get("channel")) or _texto(entrada.get("uploader")),
            "miniatura": miniatura if disponivel else None,
            "disponivel": disponivel,
        })
    total = dados.get("playlist_count")
    total = total if type(total) is int and total >= 0 else None
    return {
        "tipo": "playlist",
        "origem": origem.id,
        "id": endereco.id_playlist,
        "url": endereco.url_playlist,
        "titulo": _texto(dados.get("title")) or "Playlist do YouTube",
        "autor": _texto(dados.get("channel")) or _texto(dados.get("uploader")),
        "miniatura": next((miniatura_da_origem(origem, m.get("url")) for m in reversed(dados.get("thumbnails") or [])
                           if isinstance(m, dict) and miniatura_da_origem(origem, m.get("url"))), None),
        "total": total,
        # Leitura parcial: vieram menos itens válidos que o total informado, ou,
        # sem total, o limite foi atingido (pode haver mais). Uma playlist de
        # exatamente LIMITE_PLAYLIST vídeos, com total informado, é completa.
        "parcial": len(itens) < total if total is not None else len(entradas) >= LIMITE_PLAYLIST,
        "itens": itens,
    }
