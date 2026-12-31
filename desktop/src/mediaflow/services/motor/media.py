"""Consulta de metadados: mídia individual das cinco origens e playlists do YouTube."""

import re
from datetime import date
from urllib.parse import urlsplit

from yt_dlp import YoutubeDL
from yt_dlp.networking import Request
from yt_dlp.utils import DownloadCancelled, DownloadError

from mediaflow.exceptions import ConsultaCancelada, ErroExtracao, URLInvalidaError
from mediaflow.services.motor.cancelamento import Cancelamento
from mediaflow.services.motor.falhas import FALHA_EXTRACAO, MENSAGENS, CodigoFalha, classificar, mensagem, nome_com_artigo
from mediaflow.services.motor.formatos import listar_planos_formatos
from mediaflow.services.motor.compartilhamento import resolver_compartilhamento
from mediaflow.services.motor.origens import (
    Endereco, Origem, confirmar_destino, endereco_apos_extracao, host_permitido, identificar,
)
from mediaflow.services.motor.rede import somente_internet
from mediaflow.services.motor.sondagem import completar_formatos

# Itens lidos de uma playlist numa consulta. O YouTube entrega 100 itens por
# página na extração plana; mil itens são dez requisições, dentro do limite de
# tempo da consulta. Playlists maiores aparecem como carregadas parcialmente.
LIMITE_PLAYLIST = 1000

_INDISPONIVEIS = {"[private video]", "[deleted video]", "[unavailable video]"}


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


# A fita do trecho e a imagem do ponto escolhido saem do mesmo quadro: nem miúdo, nem uma folha pesada.
LARGURA_DOS_QUADROS = (120, 480)


def quadros_da_origem(origem: Origem, formatos: object) -> dict | None:
    """As folhas de quadros que o YouTube usa na barra de tempo, já presentes na resposta da consulta."""
    escolhido = None
    for f in formatos if isinstance(formatos, list) else []:
        if not isinstance(f, dict) or f.get("format_note") != "storyboard":
            continue
        medidas = [_dimensao(f.get(campo)) for campo in ("width", "height", "columns", "rows")]
        fps = f.get("fps")
        if None in medidas or type(fps) not in (int, float) or fps <= 0:
            continue
        if not LARGURA_DOS_QUADROS[0] <= medidas[0] <= LARGURA_DOS_QUADROS[1] or (escolhido and medidas[0] <= escolhido["largura"]):
            continue
        folhas = [miniatura_da_origem(origem, parte.get("url")) for parte in f.get("fragments") or [] if isinstance(parte, dict)]
        if not folhas or None in folhas or len(folhas) > 1000:
            continue
        escolhido = {"folhas": folhas, "intervalo": 1 / fps,
                     **dict(zip(("largura", "altura", "colunas", "linhas"), medidas, strict=True))}
    return escolhido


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


class _Interrompida(DownloadCancelled):
    """Levantada dentro do yt-dlp, que a repassa sem tratar nem registrar como erro."""
    msg = "Consulta cancelada."


def _cancelavel(ydl: YoutubeDL, cancelamento: Cancelamento) -> None:
    """Cada requisição do extrator (inclusive novas tentativas) confere o cancelamento e
    recebe como tempo-limite o menor entre o seu e o prazo restante da consulta."""
    abrir = ydl.urlopen

    def urlopen(pedido):
        try:
            if isinstance(pedido, str):
                pedido = Request(pedido)
            if isinstance(pedido, Request):
                padrao = pedido.extensions.get("timeout") or ydl.params.get("socket_timeout") or 20
                pedido.extensions["timeout"] = cancelamento.limite(padrao)
            else:
                cancelamento.conferir()
        except ConsultaCancelada:
            raise _Interrompida from None
        return abrir(pedido)

    ydl.urlopen = urlopen


def _extrair(endereco: Endereco, url: str, cancelamento: Cancelamento, **extras) -> dict:
    nome = nome_com_artigo(endereco.origem.nome)
    try:
        with somente_internet(), YoutubeDL(opcoes_extrator(endereco.origem, **extras)) as ydl:
            _cancelavel(ydl, cancelamento)
            dados = ydl.extract_info(url, download=False)
    except _Interrompida:
        raise ConsultaCancelada("Consulta cancelada.") from None
    except DownloadError as erro:
        # Um extrator que engoliu a interrupção e falhou depois: ainda é cancelamento.
        cancelamento.conferir()
        codigo = classificar(erro)
        raise ErroExtracao(mensagem(codigo, FALHA_EXTRACAO, nome), codigo=codigo) from erro
    cancelamento.conferir()
    if not isinstance(dados, dict):
        raise ErroExtracao("O extrator retornou dados inválidos.")
    confirmar_destino(endereco.origem, dados.get("webpage_url"), endereco.id_externo, dados.get("id"))
    return dados


def extrair_metadados(url: str, origem: str | None = None, modo: str | None = None, *,
                      cancelamento: Cancelamento | None = None) -> dict:
    """Consulta um endereço já validado pela origem escolhida.

    Um link de vídeo com playlist pede uma escolha explícita (`modo` "video"
    ou "playlist"); sem ela, a resposta descreve as duas opções e nada é
    extraído. Com `cancelamento` acionado, para no próximo ponto conferido e
    levanta ConsultaCancelada (`cancelamento.py`).
    """
    cancelamento = cancelamento or Cancelamento()
    cancelamento.conferir()
    endereco = identificar(url, origem)
    if endereco.tipo == "video_em_playlist":
        if modo is None:
            return {
                "tipo": "escolha", "origem": endereco.origem.id,
                "url_video": endereco.url, "url_playlist": endereco.url_playlist,
            }
        if modo == "playlist":
            return extrair_playlist(identificar(endereco.url_playlist, endereco.origem.id), cancelamento)
    if endereco.tipo == "playlist":
        return extrair_playlist(endereco, cancelamento)
    return extrair_midia(resolver_compartilhamento(endereco, cancelamento=cancelamento), cancelamento)


def extrair_midia(endereco: Endereco, cancelamento: Cancelamento | None = None) -> dict:
    cancelamento = cancelamento or Cancelamento()
    origem = endereco.origem
    dados = _extrair(endereco, endereco.url, cancelamento, noplaylist=True)
    if dados.get("_type") == "playlist" or dados.get("entries") is not None:
        raise ErroExtracao("Esta publicação tem vários itens. O MediaFlow baixa publicações com um único vídeo.",
                           codigo=CodigoFalha.SEM_VIDEO)

    titulo = _texto(dados.get("title"))
    if not dados.get("id") or titulo is None:
        raise ErroExtracao("Os metadados retornados estão incompletos.")

    if dados.get("is_live") or dados.get("live_status") in ("is_live", "is_upcoming"):
        raise ErroExtracao(MENSAGENS[CodigoFalha.AO_VIVO], codigo=CodigoFalha.AO_VIVO)

    quadros = quadros_da_origem(origem, dados.get("formats"))
    # Sem planos compatíveis a consulta ainda devolve os metadados; a interface
    # explica que não há formato que o MediaFlow consiga produzir.
    dados = {**dados, "formats": completar_formatos(dados.get("formats"), origem.hosts_midia, origem.audio_separado,
                                                    cancelamento)}
    cancelamento.conferir()
    planos = listar_planos_formatos(dados, origem.hosts_midia, origem.audio_separado)

    return {
        "tipo": "midia",
        "origem": origem.id,
        "id": str(dados["id"])[:128],
        "titulo": titulo,
        "duracao": dados.get("duration") if type(dados.get("duration")) in (int, float) and dados["duration"] >= 0 else None,
        "autor": _texto(dados.get("channel")) or _texto(dados.get("uploader")),
        "miniatura": miniatura_da_origem(origem, dados.get("thumbnail")),
        # O endereço canônico, não o devolvido pelo extrator, é o que a fila guarda.
        "url": endereco_apos_extracao(endereco, dados).url,
        "plataforma": origem.nome,
        "data_publicacao": normalizar_data_publicacao(dados.get("upload_date")),
        "visualizacoes": normalizar_visualizacoes(dados.get("view_count")),
        "inscritos": normalizar_visualizacoes(dados.get("channel_follower_count")),
        "largura": _dimensao(dados.get("width")),
        "altura": _dimensao(dados.get("height")),
        "quadros": quadros,
        "formatos": [plano.opcao.model_dump() for plano in planos],
    }


def extrair_playlist(endereco: Endereco, cancelamento: Cancelamento | None = None) -> dict:
    """Lista os itens sem resolver formatos: cada vídeo é consultado só ao baixar."""
    origem = endereco.origem
    if not origem.playlists:
        raise URLInvalidaError(f"Playlists de {origem.nome} não são suportadas.")
    dados = _extrair(
        endereco, endereco.url_playlist, cancelamento or Cancelamento(),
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
