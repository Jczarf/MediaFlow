"""Adaptador do yt-dlp para a fila nativa do MediaFlow."""

import errno
import ipaddress
import json
import os
import re
import socket
import sys
import tempfile
import threading
import time
from collections import OrderedDict, deque, namedtuple
from contextlib import contextmanager
from urllib.parse import urlsplit

from yt_dlp import YoutubeDL
from yt_dlp.version import __version__

_URL = re.compile(r"(https?://)(?:[^/\s?#@\"'<>]*@)?([^/\s?#\"'<>]+)[^\s\"'<>]*", re.IGNORECASE)
_CABECALHO = re.compile(
    r"\b(authorization|proxy-authorization|cookie|set-cookie|x-[\w-]*(?:token|key|auth)[\w-]*)\s*[:=]\s*[^\n|]+",
    re.IGNORECASE,
)
_PORTADOR = re.compile(r"\bbearer\s+[\w.~+/-]+=*", re.IGNORECASE)
_SEGREDO = re.compile(
    r"\b(access_token|token|api_key|key|sig|signature|password|passwd|senha|secret|sessionid|session|csrftoken)=[^&\s\"'|]+",
    re.IGNORECASE,
)


class Cancelado(Exception):
    """Levantada nos pontos de cancelamento. Não deriva de OSError para não ser
    confundida com falha de rede ou de disco dentro do yt-dlp."""


def _url_reduzida(m):
    base = m.group(1) + m.group(2)
    return base + "/…" if len(m.group(0)) > len(base) else base


def _sanitizar(texto):
    """Mesmas regras de Diagnostico.kt: URL só com esquema e host, segredos omitidos."""
    texto = _URL.sub(_url_reduzida, str(texto))
    texto = _CABECALHO.sub(lambda m: m.group(1) + ": [omitido]", texto)
    texto = _PORTADOR.sub("Bearer [omitido]", texto)
    return _SEGREDO.sub(lambda m: m.group(1) + "=[omitido]", texto)


class Registro:
    """Guarda os últimos avisos e erros do yt-dlp para o diagnóstico local.

    As mensagens de depuração são descartadas; as demais perdem caminhos e
    query strings das URLs antes de sair do Python.
    """

    def __init__(self):
        self.linhas = deque(maxlen=12)

    def debug(self, mensagem):
        pass

    def warning(self, mensagem):
        self.linhas.append(_sanitizar(mensagem)[:500])

    def error(self, mensagem):
        self.linhas.append(_sanitizar(mensagem)[:500])


def versao():
    return __version__


# Extratores permitidos e domínios de mídia e imagem por origem. A validação
# dos endereços fica em Origens.kt; aqui ficam as regras que dependem do yt-dlp.
ORIGENS = {
    "youtube": {
        "nome": "YouTube", "extratores": ["youtube", "youtube:tab", "youtubeytbe"],
        "hosts": {"youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be"},
        "midia": ("googlevideo.com",), "imagens": ("ytimg.com", "img.youtube.com"), "legendas": ("www.youtube.com",),
    },
    "instagram": {
        "nome": "Instagram", "extratores": ["instagram"],
        "hosts": {"instagram.com", "www.instagram.com"},
        "midia": ("cdninstagram.com", "fbcdn.net"), "imagens": ("cdninstagram.com", "fbcdn.net"),
    },
    "tiktok": {
        "nome": "TikTok", "extratores": ["tiktok", r"vm\.tiktok"],
        "hosts": {"tiktok.com", "www.tiktok.com", "m.tiktok.com", "vm.tiktok.com", "vt.tiktok.com"},
        "midia": ("tiktok.com", "tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com", "tiktokv.com"),
        "imagens": ("tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com"),
    },
    "facebook": {
        "nome": "Facebook", "extratores": ["facebook", "facebook:reel"],
        "hosts": {"facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com"},
        "midia": ("fbcdn.net",), "imagens": ("fbcdn.net",),
    },
    "twitter": {
        "nome": "X", "extratores": ["twitter", "twitter:card"],
        "hosts": {"x.com", "www.x.com", "mobile.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com"},
        "midia": ("twimg.com",), "imagens": ("twimg.com",),
    },
}

# Qualidade máxima no Android: o menor lado do vídeo, como no catálogo do computador.
QUALIDADE_MAXIMA = 2160
LIMITE_PLAYLIST = 1000
INCOMPLETA = "A origem não entregou a mídia completa."
# A consulta alimenta o catálogo. Apenas vídeos individuais com ID estável
# podem aproveitar a mesma extração uma vez no início do download.
_trava_cache = threading.Lock()
_Consulta = namedtuple("_Consulta", "origem inicio info usada", defaults=(False,))
_CACHE = OrderedDict()
_CACHE_MAXIMO = 4


def _origem(origem):
    if origem not in ORIGENS:
        raise ValueError("origem desconhecida")
    return ORIGENS[origem]


# Bloqueio de conexões fora da internet pública, como `rede.py` no computador.
# A lista de origens não controla o IP de cada conexão: um redirecionamento ou
# uma resposta DNS podia levar o yt-dlp à rede local. Um audit hook (PEP 578)
# recusa o `connect` a esses IPs enquanto há uma extração ou download ativo.
_NAT64 = ipaddress.ip_network("64:ff9b::/96")
_ativos = 0
_trava = threading.Lock()
_instalado = False
_permitidos = set()  # só testes liberam endereços aqui


def _ip_publico(endereco):
    try:
        ip = ipaddress.ip_address(str(endereco).split("%", 1)[0])
    except ValueError:
        return False
    if ip.version == 6:
        embutido = ip.ipv4_mapped or ip.sixtofour or (ip.teredo[1] if ip.teredo else None)
        if embutido is None and ip in _NAT64:
            embutido = ipaddress.IPv4Address(int(ip) & 0xFFFFFFFF)
        if embutido is not None:
            ip = embutido
    return ip.is_global and not ip.is_multicast


def _auditar(evento, argumentos):
    if evento != "socket.connect" or _ativos <= 0:
        return
    sock, destino = argumentos
    if getattr(sock, "family", None) not in (socket.AF_INET, socket.AF_INET6):
        return
    if isinstance(destino, tuple) and destino:
        ip = str(destino[0])
        if not _ip_publico(ip) and ip not in _permitidos:
            raise ConexaoBloqueada(f"Conexão a endereço fora da internet pública bloqueada: {ip}")


class ConexaoBloqueada(OSError):
    pass


@contextmanager
def _somente_internet():
    global _ativos, _instalado
    with _trava:
        if not _instalado:
            sys.addaudithook(_auditar)
            _instalado = True
        _ativos += 1
    try:
        yield
    finally:
        with _trava:
            _ativos -= 1


@contextmanager
def _motor(qjs, cache, origem, registro=None, **opcoes):
    with _somente_internet(), _ydl(qjs, cache, origem, registro, **opcoes) as motor:
        yield motor


def _ydl(qjs, cache, origem, registro=None, **opcoes):
    return YoutubeDL({
        "quiet": True,
        "logger": registro or Registro(),
        "noplaylist": True,
        "socket_timeout": 12,
        "retries": 2,
        "extractor_retries": 1,
        "fragment_retries": 2,
        "skip_unavailable_fragments": False,
        # Só os extratores da origem; o genérico nunca é carregado.
        "allowed_extractors": list(_origem(origem)["extratores"]),
        "js_runtimes": {"quickjs": {"path": qjs}},
        "cachedir": cache,
        **opcoes,
    })


def _host(url):
    try:
        return (urlsplit(url).hostname or "").lower().rstrip(".")
    except ValueError:
        return ""


def _host_permitido(url, sufixos):
    host = _host(url)
    return bool(host) and any(host == s or host.endswith("." + s) for s in sufixos)


def _imagem(origem, url):
    if not isinstance(url, str) or not url.startswith("https://") or len(url) > 2048:
        return None
    return url if _host_permitido(url, ORIGENS[origem]["imagens"]) else None


def _tamanho(formato):
    return formato.get("filesize") or formato.get("filesize_approx") or 0


def _elegivel(f, origem):
    """HTTPS progressivo, sem DRM e servido pela CDN da origem."""
    return (
        isinstance(f, dict) and f.get("protocol") == "https" and not f.get("has_drm") and f.get("url")
        and isinstance(f.get("format_id"), str) and re.fullmatch(r"[A-Za-z0-9_-]+", f["format_id"])
        and _host_permitido(f["url"], ORIGENS[origem]["midia"])
    )


def _desconhecido(f):
    return f.get("vcodec") in (None, "") and f.get("acodec") in (None, "")


def _h264(f):
    codec = f.get("vcodec") or ""
    return codec == "h264" or codec.startswith("avc1")


def _audio_omitido(f):
    """H.264 sem informação de áudio, como no MP4 direto do Instagram."""
    return _h264(f) and f.get("acodec") in (None, "")


def _mudo_sem_codec(formatos):
    """Publicação só de vídeo e sem H.264 declarado, como no Reel mudo do Instagram."""
    return bool(formatos) and all(f.get("acodec") == "none" and not _h264(f) for f in formatos)


# Object types AAC em mp4a.40.N (ISO 14496-3) e AAC MPEG-2 (mp4a.66 a 68).
# mp4a.69 e mp4a.6B são MP3 e não contam como AAC.
_AAC_MPEG4 = frozenset({"1", "2", "3", "4", "5", "6", "17", "19", "20", "23", "29", "39"})
_AAC_MPEG2 = frozenset({"66", "67", "68"})


def _aac(f):
    codec = (f.get("acodec") or "").lower()
    if codec in ("aac", "mp4a"):  # "mp4a" sem perfil: extratores o usam para AAC.
        return True
    partes = codec.split(".")
    if partes[0] != "mp4a" or len(partes) < 2:
        return False
    if partes[1] == "40":
        return len(partes) == 3 and partes[2] in _AAC_MPEG4
    return len(partes) == 2 and partes[1] in _AAC_MPEG2


def _para_sondar(info, origem):
    """Progressivos MP4 sem codec declarado: o app lê o cabeçalho deles com o MediaExtractor.

    Se falta só o codec de áudio, a leitura é dispensada quando outro formato
    já garante H.264 com AAC na mesma qualidade. Se a publicação é muda, falta
    ler o codec de vídeo.
    """
    brutos = [f for f in info.get("formats") or () if isinstance(f, dict)]
    mudo = _mudo_sem_codec(brutos)
    candidatos = [
        f for f in brutos
        if _elegivel(f, origem) and f.get("ext") == "mp4"
        and (_desconhecido(f) or _audio_omitido(f) or (mudo and f.get("vcodec") in (None, "")))
    ]
    if any(_audio_omitido(f) for f in candidatos):
        prontas = {k for k, (resumo, partes) in _catalogo(info, origem).items()
                   if k.isdigit() and resumo["codecs_confirmados"] and _h264(partes[0])}
        candidatos = [f for f in candidatos if _desconhecido(f)
                      or str(min(f.get("width") or 0, f.get("height") or 0)) not in prontas]
    candidatos.sort(key=lambda f: (f.get("tbr") or 0, f.get("height") or 0), reverse=True)
    return [
        {"id": f["format_id"], "url": f["url"],
         "cabecalhos": {k: v for k, v in (f.get("http_headers") or {}).items()
                        if k.lower() in ("user-agent", "referer", "origin") and isinstance(v, str)}}
        for f in candidatos[:4]
    ]


def _aplicar_sondagens(formatos, sondagens):
    """Codecs e dimensões lidos pelo app substituem os campos ausentes."""
    resultado = []
    for f in formatos:
        real = sondagens.get(f.get("format_id")) if isinstance(f, dict) else None
        if real:
            f = {**f, **{k: v for k, v in real.items() if v is not None}}
        resultado.append(f)
    return resultado


def _codec_alternativo(f, qualidade):
    """VP9 em qualquer qualidade; AV1 só acima de 1080p. Com o áudio no mesmo
    arquivo, só VP9 com AAC em MP4, como no `hd` do Facebook."""
    codec = (f.get("vcodec") or "").split(".")[0]
    vp9 = codec in ("vp9", "vp09")
    if f.get("acodec") != "none":
        return "vp9" if vp9 and _aac(f) and f.get("ext") == "mp4" else None
    if vp9 and f.get("ext") in ("webm", "mp4"):
        return "vp9"
    if qualidade > 1080 and codec in ("av1", "av01") and f.get("ext") == "mp4":
        return "av1"
    return None


def _melhor_aac(audios):
    # Preserve a preferência de idioma do extrator antes de comparar taxas.
    return max((f for f in reversed(audios) if _aac(f)),
               key=lambda f: (f.get("language_preference") or 0, f.get("abr") or f.get("tbr") or 0),
               default=None)


def _decodificavel(compativel, codec, largura, altura, fps):
    """Envia a taxa de quadros (0 se desconhecida); callbacks antigos recebem só as dimensões."""
    try:
        fps = float(fps or 0)
    except (TypeError, ValueError):
        fps = 0.0
    try:
        return bool(compativel(codec, largura, altura, fps))
    except TypeError:
        return bool(compativel(codec, largura, altura))


def _catalogo(info, origem, sondagens=None, compativel=None, limite=QUALIDADE_MAXIMA):
    """O menor lado define a qualidade, até `limite`. Acima de 1080p, VP9 e AV1
    podem acompanhar AAC separado, e o VP9 pode já trazer o seu. Até 1080p, o VP9
    só entra se superar o melhor H.264 compatível. A compatibilidade é conferida
    pelo Android."""
    brutos = [f for f in info.get("formats") or () if isinstance(f, dict)]
    brutos = _aplicar_sondagens(brutos, sondagens or {})
    mudo = bool(brutos) and all(f.get("acodec") == "none" for f in brutos)
    formatos = [f for f in brutos if _elegivel(f, origem)]
    audios = [f for f in formatos if f.get("vcodec") == "none" and f.get("acodec") not in (None, "", "none")]
    if origem == "tiktok":
        # A faixa separada é a música associada ao post (music.playUrl), que pode
        # não ter a fala. O áudio do próprio vídeo está no arquivo combinado.
        audios = []
    aac = _melhor_aac(audios)
    candidatos, superiores, h264 = {}, {}, []
    for f in formatos:
        largura, altura = f.get("width") or 0, f.get("height") or 0
        qualidade = min(largura, altura)
        if not 0 < qualidade <= limite:
            continue
        codec = _codec_alternativo(f, qualidade)
        if codec and _aac(f):
            # O áudio é o do próprio arquivo; um plano com faixas separadas continua preferido.
            prioridade, partes, confirmados, tipo = 5, [f], True, "video_audio"
        elif codec and aac:
            prioridade = 3 if codec == "vp9" else 4
            partes, confirmados, tipo = [f, aac], True, "video_audio"
        elif codec and mudo and qualidade <= 1080 and f.get("ext") == "mp4":
            prioridade, partes, confirmados, tipo = 7, [f], True, "video"
        elif f.get("ext") != "mp4":
            continue
        elif _h264(f) and _aac(f):
            prioridade, partes, confirmados, tipo = 1, [f], True, "video_audio"
        elif _h264(f) and f.get("acodec") == "none" and aac:
            prioridade, partes, confirmados, tipo = 2, [f, aac], True, "video_audio"
        elif _desconhecido(f) or _audio_omitido(f):
            prioridade, partes, confirmados, tipo = 6, [f], False, "video_audio"
        elif _h264(f) and mudo:
            prioridade, partes, confirmados, tipo = 7, [f], True, "video"
        else:
            continue
        if (codec or qualidade > 1080) and compativel is not None and not _decodificavel(
                compativel, codec or "h264", largura, altura, f.get("fps")):
            continue
        if qualidade <= 1080 and confirmados and not codec:
            h264.append((qualidade, largura, altura, f.get("fps")))
        ordem = (prioridade, -(f.get("fps") or 0), -(f.get("vbr") or f.get("tbr") or 0))
        grupo = superiores if codec and qualidade <= 1080 else candidatos
        if qualidade in grupo and grupo[qualidade][0] <= ordem:
            continue
        grupo[qualidade] = (ordem, partes, confirmados, tipo, largura, altura, codec)
    if superiores:
        # H.264 sem áudio confirmado ou que o aparelho não decodifica não impede o VP9.
        melhor_h264 = max((q for q, *video in h264
                           if compativel is None or _decodificavel(compativel, "h264", *video)), default=0)
        candidatos.update({q: v for q, v in superiores.items() if q > melhor_h264})

    planos = {}
    for qualidade, (_, partes, confirmados, tipo, largura, altura, codec) in sorted(candidatos.items(), reverse=True):
        tamanhos = [_tamanho(f) for f in partes]
        planos[str(qualidade)] = ({
            "id": str(qualidade), "formato": "mp4", "altura": qualidade,
            "largura": largura, "pixels_altura": altura,
            **({"codec": codec} if codec else {}),
            # Em outros apps: H.264 é o formato mais aceito; VP9 e AV1, menos.
            "compatibilidade": "restrita" if codec else "ampla" if _h264(partes[0]) else "desconhecida",
            "tamanho": sum(tamanhos) if all(tamanhos) else 0,
            "sem_audio": tipo == "video", "codecs_confirmados": confirmados,
        }, partes)

    audio = audios[-1] if audios else None
    confirmados = True
    do_video = None
    if origem == "tiktok":
        combinados = [f for f in formatos if _aac(f) and f.get("ext") == "mp4"]
        combinados = [f for f in combinados if _h264(f)] or [f for f in combinados if f.get("vcodec") == "h265"]
        audio = do_video = combinados[-1] if combinados else None
    elif audio is None:
        com_audio = [f for f in formatos if _aac(f) or f.get("acodec") in ("opus", "vorbis", "mp3")]
        audio = com_audio[-1] if com_audio else None
    if audio is None:
        desconhecidos = [f for f in formatos if _desconhecido(f) or _audio_omitido(f)]
        audio = min(desconhecidos, key=lambda f: f.get("tbr") or float("inf")) if desconhecidos else None
        confirmados = False
    if audio:
        planos["mp3"] = ({
            "id": "mp3", "formato": "mp3", "audio": True, "codecs_confirmados": confirmados,
            "tamanho": int((info.get("duration") or 0) * 40_000),
        }, [audio])
    original = _melhor_aac([f for f in audios if f.get("ext") == "m4a"])
    if original:
        planos["m4a"] = ({
            "id": "m4a", "formato": "m4a", "audio": True, "codecs_confirmados": True,
            "tamanho": _tamanho(original),
        }, [original])
    elif do_video:
        # O app copia a faixa AAC para o M4A; o tamanho final não é conhecido antes.
        planos["m4a"] = ({
            "id": "m4a", "formato": "m4a", "audio": True, "codecs_confirmados": True,
            "tamanho": 0, "audio_do_video": True,
        }, [do_video])
    return planos


def _plano(catalogo, opcao):
    """Plano pela opção exata ("720", "mp3") ou pela política "ate-720"."""
    if opcao.startswith("ate-"):
        limite = int(opcao[4:])
        videos = [(int(k), v) for k, v in catalogo.items() if k.isdigit() and int(k) <= limite]
        return max(videos)[1] if videos else None
    return catalogo.get(opcao)


def _sem_espaco(erro):
    while erro is not None:
        if getattr(erro, "errno", None) == errno.ENOSPC or "no space left" in str(erro).lower():
            return True
        erro = erro.__cause__ or erro.__context__
    return False


def _mensagem(erro, nome="o YouTube"):
    """Texto para a interface; `nome` é a origem com artigo ("o TikTok")."""
    if _sem_espaco(erro):
        return "Espaço insuficiente no aparelho. Libere espaço e tente novamente."
    detalhe = str(erro).lower()
    nome_maiusculo = nome[:1].upper() + nome[1:]
    if "not a bot" in detalhe or "http error 429" in detalhe or "too many requests" in detalhe:
        return f"{nome_maiusculo} limitou temporariamente esta conexão. Aguarde alguns minutos e tente novamente."
    if "ip address is blocked" in detalhe or "blocked from accessing" in detalhe:
        return f"{nome_maiusculo} bloqueou o acesso a este conteúdo a partir da sua rede."
    if re.search(r"login required|log in to|logged-in|logged in|use --cookies|requires authentication|sign in to view", detalhe):
        return f"{nome_maiusculo} só libera este conteúdo com login. O MediaFlow não usa contas nem cookies."
    if re.search(r"no video formats found|there's no video|no video could be found|no video found", detalhe):
        return "Esta publicação não tem um vídeo que o MediaFlow possa baixar."
    if "sign in" in detalhe:
        return f"{nome_maiusculo} exigiu verificação para este endereço. Tente outro conteúdo público."
    if re.search(r"private video|not available|unavailable|members.only|age.restrict", detalhe):
        return "O conteúdo está indisponível ou tem acesso restrito."
    if "fora da internet pública" in detalhe:
        return "O link levou a um endereço da rede local, que não é aceito."
    if re.search(r"transporterror|getaddrinfo|name resolution|no address associated|timed out|"
                 r"connection (refused|reset|aborted)|network is unreachable|unable to download (webpage|api page)", detalhe):
        return f"Não foi possível conectar com {nome}. Confira a conexão e tente novamente."
    if re.search(r"http error 403|forbidden", detalhe):
        return f"{nome_maiusculo} recusou a transferência. Tente novamente mais tarde."
    return f"Falha ao processar o conteúdo de {nome}. Tente novamente; se persistir, o extrator pode estar desatualizado."


def _temporario(mensagem):
    """O que o tempo resolve: `limite` da origem, queda de `rede` ou `recusa` de um endereço. A fila espera e tenta de novo."""
    if "limitou temporariamente" in mensagem:
        return "limite"
    if mensagem.startswith("Não foi possível conectar") or mensagem == INCOMPLETA:
        return "rede"
    if mensagem.endswith("recusou a transferência. Tente novamente mais tarde."):
        return "recusa"
    return None


def _falha(mensagem, registro, erro=None):
    linhas = list(registro.linhas)
    if erro is not None:
        linhas.append(_sanitizar(f"{type(erro).__name__}: {erro}")[:500])
    dados = {"erro": mensagem, "detalhe": linhas}
    motivo = _temporario(mensagem)
    if motivo:
        dados["motivo"] = motivo
    return json.dumps(dados)


def _nome(origem):
    return f"o {ORIGENS[origem]['nome']}"


def _extrair(motor, url, origem):
    """Extrai e confere que o conteúdo continua na origem depois de redirecionamentos."""
    info = motor.extract_info(url, download=False)
    if not info:
        return None
    if _host(info.get("webpage_url") or url) not in ORIGENS[origem]["hosts"]:
        raise ForaDaOrigem
    return info


class ForaDaOrigem(Exception):
    pass


def _guardar(url, origem, info):
    with _trava_cache:
        _CACHE[url] = _Consulta(origem, time.monotonic(), info)
        _CACHE.move_to_end(url)
        while len(_CACHE) > _CACHE_MAXIMO:
            _CACHE.popitem(last=False)


def _consulta_recente(url, origem, opcao=None):
    if origem != "youtube" or (opcao and opcao.startswith("ate-")):
        return None
    with _trava_cache:
        entrada = _CACHE.get(url)
        prazo = 30 if opcao is None else 60
        if not entrada or entrada.usada or entrada.origem != origem or time.monotonic() - entrada.inicio >= prazo:
            return None
        info = entrada.info
        video = str(info.get("id") or "")
        if not re.fullmatch(r"[a-zA-Z0-9_-]{11}", video) or url != f"https://www.youtube.com/watch?v={video}":
            return None
        if _para_sondar(info, origem):
            return None
        if opcao is not None:
            # catalogar pode estar em andamento para o mesmo vídeo.
            _CACHE[url] = entrada._replace(usada=True)
        return info


def _extrair_com_mensagens(url, origem, qjs, cache, registro, observador=None, **opcoes):
    """(info, None) ou (None, json de erro)."""
    try:
        with _motor(qjs, cache, origem, registro, **opcoes) as motor:
            if observador is not None:
                abrir = motor.urlopen

                def abrir_requisicao(pedido):
                    if observador.cancelado():
                        raise Cancelado
                    return abrir(pedido)

                motor.urlopen = abrir_requisicao
                if observador.cancelado():
                    raise Cancelado
            info = _extrair(motor, url, origem)
            if observador is not None and observador.cancelado():
                raise Cancelado
            return info, None
    except Cancelado:
        return None, json.dumps({"erro": "Consulta cancelada."})
    except ForaDaOrigem:
        return None, _falha("O link levou a um endereço fora da origem escolhida.", registro)
    except Exception as erro:  # noqa: BLE001 — a mensagem é classificada; o detalhe vai ao diagnóstico
        return None, _falha(_mensagem(erro, _nome(origem)), registro, erro)


def _destino_tiktok(info):
    """URL de vídeo estável, só quando o endereço e o ID extraído concordam."""
    try:
        url = urlsplit(info.get("webpage_url") or "")
        if (url.scheme != "https" or url.hostname not in ("tiktok.com", "www.tiktok.com", "m.tiktok.com")
                or url.username is not None or url.password is not None or url.port not in (None, 443)):
            return ""
        caminho = re.fullmatch(r"/(@[A-Za-z0-9_.-]{1,64})/video/([0-9]{5,25})/?", url.path)
        if not caminho or caminho[2] != str(info.get("id")):
            return ""
        return f"https://www.tiktok.com/{caminho[1]}/video/{caminho[2]}"
    except (TypeError, ValueError):
        return ""


def consultar(url, origem, qjs, cache, observador=None):
    """Metadados de uma mídia. Se houver progressivos sem codec declarado, a
    resposta traz `sondar`: o app inspeciona esses fluxos e chama `catalogar`."""
    if observador is not None and observador.cancelado():
        return json.dumps({"erro": "Consulta cancelada."})
    recente = _consulta_recente(url, origem)
    if recente is not None:
        return _metadados(recente, origem)
    registro = Registro()
    info, erro = _extrair_com_mensagens(url, origem, qjs, cache, registro, observador)
    if erro:
        return erro
    if not info or info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming"):
        return json.dumps({"erro": "Transmissões ao vivo e estreias não são suportadas."})
    if info.get("_type") == "playlist" or info.get("entries") is not None:
        return json.dumps({"erro": "Esta publicação tem vários itens. O MediaFlow baixa publicações com um único vídeo."})
    if not info.get("title"):
        return json.dumps({"erro": "Os metadados retornados estão incompletos."})
    _guardar(url, origem, info)
    return _metadados(info, origem)


# "12 mil visualizações · 340 reações | Legenda | Página", como o Facebook monta o título.
_CONTAGEM = re.compile(
    r"^[\d.,]+\s*(?:[KMB]|mil|mi|bi)?\s*(?:views?|reactions?|shares?|comments?|visualiza\w+|rea\w+|compartilha\w+|coment\w+)\b", re.I)
_MARCACOES = re.compile(r"(?:[\s.…,;:|·•-]*[#@][^\s#@]+)+[\s.…]*$")
_TITULO_LEGENDA = 110


def _autor(info):
    """Canal ou perfil, sem o complemento dos canais automáticos de música do YouTube."""
    autor = info.get("channel") or info.get("uploader") or info.get("uploader_id") or ""
    return re.sub(r"\s+-\s+(?:Topic|Tema)$", "", autor.strip())[:120] if isinstance(autor, str) else ""


def _legenda(texto):
    """A primeira linha de uma legenda, sem links, menções e hashtags no fim, cortada entre palavras."""
    for linha in texto.splitlines():
        linha = re.sub(r"https?://\S+", "", linha)
        linha = re.sub(r"\s+", " ", _MARCACOES.sub("", " " + linha)).strip()
        if not re.search(r"\w", linha):
            continue
        if len(linha) <= _TITULO_LEGENDA:
            return linha
        corte = linha[:_TITULO_LEGENDA].rsplit(" ", 1)[0] if " " in linha[:_TITULO_LEGENDA] else linha[:_TITULO_LEGENDA]
        return corte.rstrip(" ,;:.-–—") + "…"
    return ""


def _titulo(info, origem):
    """O nome que uma pessoa daria. Fora do YouTube não existe título: os
    extratores devolvem a legenda cortada, com hashtags, ou "Video by fulano"."""
    titulo = info["title"].strip()
    if origem == "youtube":
        return titulo[:240]
    descricao = info.get("description")
    limpo = _legenda(descricao) if isinstance(descricao, str) else ""
    if not limpo:
        partes = [p for p in re.split(r"\s+\|\s+", titulo) if not _CONTAGEM.match(p.strip())]
        limpo = _legenda(partes[0]) if partes else ""
    if limpo and not re.fullmatch(r"(?:TikTok|Instagram|Facebook|Twitter|X)?\s*(?:video|reel|post)\b.{0,60}", limpo, re.I):
        return limpo
    autor = _autor(info)
    return f"Vídeo de {autor}" if autor else (limpo or titulo[:240] or f"Vídeo do {_origem(origem)['nome']}")


def _metadados(info, origem):
    return json.dumps({
        "titulo": _titulo(info, origem),
        "origem_resolvida": _destino_tiktok(info) if origem == "tiktok" else "",
        "autor": _autor(info),
        "publicacao": info.get("upload_date"),
        "visualizacoes": info.get("view_count"),
        "duracao": round(info.get("duration") or 0),
        "largura": info.get("width") or 0,
        "altura": info.get("height") or 0,
        "miniatura": _imagem(origem, info.get("thumbnail")),
        "sondar": _para_sondar(info, origem),
    })


def catalogar(url, origem, sondagens, sondador=None):
    """Opções da última consulta de `url`, com as inspeções feitas pelo app."""
    with _trava_cache:
        entrada = _CACHE.get(url)
    if entrada is None or entrada.origem != origem:
        return json.dumps({"erro": "Consulte o endereço novamente."})
    compativel = getattr(sondador, "compativel", None)
    catalogo = _catalogo(entrada.info, origem, json.loads(sondagens or "{}"), compativel)
    return json.dumps({"opcoes": [resumo for resumo, _ in catalogo.values()]})


def consultar_playlist(url, qjs, cache, observador=None):
    """Itens da playlist em extração plana, sem formatos (consultados ao baixar)."""
    registro = Registro()
    info, erro = _extrair_com_mensagens(url, "youtube", qjs, cache, registro, observador, noplaylist=False,
                                        extract_flat="in_playlist", playlist_items=f"1:{LIMITE_PLAYLIST}")
    if erro:
        return erro
    entradas = (info or {}).get("entries") or []
    itens = []
    for posicao, entrada in enumerate(entradas, start=1):
        video = entrada.get("id") if isinstance(entrada, dict) else None
        if not isinstance(video, str) or not re.fullmatch(r"[A-Za-z0-9_-]{11}", video):
            continue
        titulo = (entrada.get("title") or "").strip()
        disponivel = (
            bool(titulo) and titulo.lower() not in ("[private video]", "[deleted video]", "[unavailable video]")
            and entrada.get("availability") not in ("private", "needs_auth", "subscriber_only", "premium_only")
            and entrada.get("live_status") not in ("is_live", "is_upcoming")
        )
        miniaturas = [_imagem("youtube", m.get("url")) for m in entrada.get("thumbnails") or () if isinstance(m, dict)]
        itens.append({
            "posicao": posicao, "id": video, "titulo": titulo[:240] or "Vídeo indisponível", "autor": _autor(entrada),
            "duracao": round(entrada.get("duration") or 0), "disponivel": disponivel,
            "miniatura": next((m for m in reversed(miniaturas) if m), None) if disponivel else None,
        })
    total = (info or {}).get("playlist_count")
    total = total if isinstance(total, int) and total >= 0 else -1
    return json.dumps({
        "titulo": ((info or {}).get("title") or "Playlist do YouTube")[:240],
        "autor": (info or {}).get("channel") or (info or {}).get("uploader"),
        "total": total,
        # Como no computador: com total informado, parcial se faltaram itens; sem
        # total, se o limite foi atingido.
        "parcial": len(itens) < total if total >= 0 else len(entradas) >= LIMITE_PLAYLIST,
        "itens": itens,
    })


def baixar(url, origem, qjs, cache, opcao, sondador, caminhos, observador, id_esperado=""):
    recente = None if id_esperado or observador.cancelado() else _consulta_recente(url, origem, opcao)
    if recente:
        # Isole os .part e as trilhas. Uma URL vencida não pode misturar bytes
        # da primeira tentativa com os de uma extração nova.
        saidas = json.loads(caminhos)
        with tempfile.TemporaryDirectory(dir=os.path.dirname(saidas[0])) as pasta:
            temporarios = [os.path.join(pasta, str(i)) for i in range(len(saidas))]
            resultado = _baixar(url, origem, qjs, cache, opcao, sondador, json.dumps(temporarios),
                                observador, id_esperado, recente)
            dados = json.loads(resultado)
            if "trilhas" in dados:
                for i in range(dados["trilhas"]):
                    os.replace(temporarios[i], saidas[i])
                return resultado
            if observador.cancelado() or not dados.get("renovar"):
                dados.pop("renovar", None)
                return json.dumps(dados)
    return _baixar(url, origem, qjs, cache, opcao, sondador, caminhos, observador, id_esperado)


LEGENDA_MAXIMA = 1024 * 1024


IDIOMA = r"[A-Za-z]{2,3}(?:-[A-Za-z0-9]{2,8})*"
# Uma faixa com nome próprio vem com o código dela depois do idioma: "pt-EP72IGCJZ2Y".
FAIXA_NOMEADA = re.compile(rf"({IDIOMA})-[A-Za-z0-9_-]{{11}}")


def _publicadas(info):
    """As faixas de cada idioma. Entre duas do mesmo idioma, vale a que não tem nome próprio."""
    comuns, nomeadas = {}, {}
    for codigo, faixas in (info.get("subtitles") or {}).items():
        if not isinstance(codigo, str) or not isinstance(faixas, list):
            continue
        if nomeada := FAIXA_NOMEADA.fullmatch(codigo):
            nomeadas.setdefault(nomeada[1], faixas)
        elif re.fullmatch(IDIOMA, codigo):
            comuns[codigo] = faixas
    return nomeadas | comuns


def _idiomas_de_legenda(info):
    """Até três idiomas publicados pelo autor: português, o do vídeo e inglês. As automáticas ficam de fora."""
    publicadas = _publicadas(info)
    original = info.get("language") or ""

    def grupo(idioma):
        base = idioma.split("-")[0].lower()
        for ordem, bases in enumerate((("pt",), (str(original).split("-")[0].lower(),), ("en",))):
            if base in bases:
                return ordem
        return None

    escolhidas = {}
    # Dentro do grupo, "pt-BR" vem antes de "pt" e de "pt-PT".
    for idioma in sorted(publicadas, key=lambda i: (i.lower() != "pt-br", len(i), i)):
        ordem = grupo(idioma)
        if ordem is not None:
            escolhidas.setdefault(ordem, idioma)
    return [escolhidas[o] for o in sorted(escolhidas)]


def _idioma_da_letra(info):
    """De uma música interessa a letra como ela é cantada: o idioma do vídeo; sem saber qual é, o primeiro que houver."""
    legendas = _idiomas_de_legenda(info)
    base = str(info.get("language") or "").split("-")[0].lower()
    original = next((i for i in legendas if base and i.split("-")[0].lower() == base), None)
    if original or legendas:
        return [original or legendas[0]]
    return sorted(_publicadas(info))[:1]


def _legendas(motor, info, origem, registro, idiomas=None):
    """Textos em WebVTT. São um extra: nenhuma falha aqui desfaz o download."""
    if origem != "youtube":
        return []
    resultado = []
    publicadas = _publicadas(info)
    for idioma in _idiomas_de_legenda(info) if idiomas is None else idiomas:
        faixa = next((f for f in publicadas[idioma] if isinstance(f, dict) and f.get("ext") == "vtt"
                      and str(f.get("url") or "").startswith("https://") and _host_permitido(f["url"], ORIGENS[origem]["legendas"])), None)
        if faixa is None:
            continue
        try:
            with motor.urlopen(faixa["url"]) as resposta:
                bruto = resposta.read(LEGENDA_MAXIMA + 1)
            texto = bruto.decode("utf-8", "replace").lstrip("\ufeff")
            if len(bruto) <= LEGENDA_MAXIMA and texto.startswith("WEBVTT"):
                resultado.append({"idioma": idioma, "texto": texto})
        except Cancelado:
            raise
        except Exception as erro:  # noqa: BLE001 — sem legenda, o vídeo continua valendo
            registro.linhas.append(_sanitizar(f"legenda {idioma}: {type(erro).__name__}: {erro}")[:300])
    return resultado


def _baixar(url, origem, qjs, cache, opcao, sondador, caminhos, observador, id_esperado, recente=None):
    def checar_cancelamento():
        if observador.cancelado():
            raise Cancelado

    def progresso(dados):
        nonlocal ultimo
        checar_cancelamento()
        agora = time.monotonic()
        if dados["status"] != "downloading" or agora - ultimo < 0.2:
            return
        ultimo = agora
        recebido = dados.get("downloaded_bytes") or 0
        esperado = dados.get("total_bytes") or dados.get("total_bytes_estimate") or 0
        seguintes = partes[indice + 1:]
        total = esperado + sum(tamanhos) + sum(_tamanho(f) for f in seguintes)
        if not esperado or any(not _tamanho(f) for f in seguintes):
            total = 0
        estimado = not dados.get("total_bytes") or any(not f.get("filesize") for f in seguintes)
        observador.informar(recebido + sum(tamanhos), total, bool(total and estimado))

    ultimo = 0
    tamanhos = []
    indice = 0
    partes = []
    registro = Registro()
    try:
        with _motor(qjs, cache, origem, registro, progress_hooks=[progresso]) as motor:
            urlopen = motor.urlopen

            def abrir_requisicao(req):
                # Extração e retries podem fazer novas requisições sem emitir progresso.
                checar_cancelamento()
                return urlopen(req)

            motor.urlopen = abrir_requisicao
            checar_cancelamento()
            inicio_extracao = time.monotonic_ns()
            info = recente or _extrair(motor, url, origem)
            checar_cancelamento()
            extracao_ms = (time.monotonic_ns() - inicio_extracao) // 1_000_000
            if not info or info.get("_type") == "playlist" or info.get("entries") is not None:
                return json.dumps({"erro": "O conteúdo não está mais disponível."})
            if id_esperado and (origem != "tiktok" or not _destino_tiktok(info)
                                or str(info.get("id")) != id_esperado):
                return json.dumps({"erro": "O endereço não corresponde mais ao vídeo consultado. Consulte novamente."})
            candidatos = _para_sondar(info, origem)
            sondagens = json.loads(sondador.sondar(json.dumps(candidatos))) if candidatos else {}
            checar_cancelamento()
            compativel = getattr(sondador, "compativel", None)
            # Em "ate-N", o VP9 é comparado só com o H.264 que cabe no limite.
            teto = min(int(opcao[4:]), QUALIDADE_MAXIMA) if opcao.startswith("ate-") else QUALIDADE_MAXIMA
            selecao = _plano(_catalogo(info, origem, sondagens, compativel, teto), opcao)
            if not selecao:
                if recente:
                    return json.dumps({"renovar": True})
                limite = opcao[4:] if opcao.startswith("ate-") else None
                return json.dumps({"erro": f"Nenhuma qualidade compatível até {limite}p." if limite
                                   else "A qualidade selecionada não está mais disponível."})
            resumo, partes = selecao
            saidas = json.loads(caminhos)
            inicio_transferencia = time.monotonic_ns()
            for indice, formato in enumerate(partes):
                checar_cancelamento()
                caminho = saidas[indice]
                # Cada trilha usa os cabeçalhos e tokens resolvidos pelo extrator.
                ok, _ = motor.dl(caminho, {**info, **formato})
                if not ok or not os.path.isfile(caminho) or not os.path.getsize(caminho):
                    if recente and not ok:
                        return json.dumps({"renovar": True})
                    return _falha(INCOMPLETA, registro)
                tamanhos.append(os.path.getsize(caminho))
            checar_cancelamento()
            # Opção produzida: a pedida ou a qualidade escolhida pela política "ate-N".
            video = {}
            if resumo.get("altura", 0) > 1080 or "codec" in resumo:
                video = {k: resumo[k] for k in ("codec", "largura", "pixels_altura") if k in resumo}
            legendas = _legendas(motor, info, origem, registro, _idioma_da_letra(info) if resumo["id"] in ("mp3", "m4a") else None)
            return json.dumps({"trilhas": len(partes), "opcao": resumo["id"], **video, **({"legendas": legendas} if legendas else {}),
                               "tempos_ms": {"extracao": extracao_ms,
                                             "transferencia": (time.monotonic_ns() - inicio_transferencia) // 1_000_000},
                               "sem_audio": bool(resumo.get("sem_audio")),
                               "audio_do_video": bool(resumo.get("audio_do_video")),
                               "codecs_confirmados": bool(resumo.get("codecs_confirmados", True))})
    except Cancelado:
        return json.dumps({"erro": "Transferência cancelada."})
    except ForaDaOrigem:
        return _falha("O link levou a um endereço fora da origem escolhida.", registro)
    except Exception as erro:  # noqa: BLE001 — erros de rede do yt-dlp não derivam de DownloadError
        if recente and re.search(r"\b(?:401|403|410)\b", str(erro)):
            return json.dumps({"renovar": True})
        return _falha(_mensagem(erro, _nome(origem)), registro, erro)
