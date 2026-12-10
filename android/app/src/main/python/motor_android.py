"""Adaptador do yt-dlp para a fila nativa do MediaFlow."""

import errno
import ipaddress
import json
import os
import re
import socket
import sys
import threading
import time
from collections import OrderedDict, deque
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
        "midia": ("googlevideo.com",), "imagens": ("ytimg.com", "img.youtube.com"),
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
QUALIDADE_MAXIMA = 1080
LIMITE_PLAYLIST = 1000
# Consultas recentes: o download e a montagem do catálogo reaproveitam a extração
# (as URLs assinadas dos fluxos valem por algumas horas).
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


def _aac(f):
    codec = f.get("acodec") or ""
    return codec == "aac" or codec.startswith("mp4a")


def _para_sondar(info, origem):
    """Progressivos MP4 sem codec declarado: o app lê o cabeçalho deles com o MediaExtractor."""
    candidatos = [
        f for f in info.get("formats") or () if _elegivel(f, origem) and _desconhecido(f) and f.get("ext") == "mp4"
    ]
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


def _catalogo(info, origem, sondagens=None):
    """Planos por qualidade (menor lado), MP4 só com H.264 e AAC, e MP3.

    Ordem por qualidade: H.264+AAC num fluxo; H.264 combinado com AAC separado;
    progressivo sem codec declarado (conferido depois); H.264 sem áudio só se a
    origem não tiver áudio algum. VP9 e AV1 não viram MP4.
    """
    brutos = [f for f in info.get("formats") or () if isinstance(f, dict)]
    mudo = bool(brutos) and all(f.get("acodec") == "none" for f in brutos)
    formatos = [f for f in _aplicar_sondagens(brutos, sondagens or {}) if _elegivel(f, origem)]
    audios = [f for f in formatos if f.get("vcodec") == "none" and f.get("acodec") not in (None, "", "none")]
    aac = next((f for f in reversed(audios) if _aac(f)), None)
    candidatos = {}
    for f in formatos:
        largura, altura = f.get("width") or 0, f.get("height") or 0
        qualidade = min(largura, altura)
        if f.get("ext") != "mp4" or not 0 < qualidade <= QUALIDADE_MAXIMA:
            continue
        if _h264(f) and _aac(f):
            prioridade, partes, confirmados, tipo = 1, [f], True, "video_audio"
        elif _h264(f) and f.get("acodec") == "none" and aac:
            prioridade, partes, confirmados, tipo = 2, [f, aac], True, "video_audio"
        elif _desconhecido(f):
            prioridade, partes, confirmados, tipo = 3, [f], False, "video_audio"
        elif _h264(f) and mudo:
            prioridade, partes, confirmados, tipo = 4, [f], True, "video"
        else:
            continue
        if qualidade in candidatos and candidatos[qualidade][0] <= prioridade:
            continue
        candidatos[qualidade] = (prioridade, partes, confirmados, tipo, largura, altura)

    planos = {}
    for qualidade, (_, partes, confirmados, tipo, largura, altura) in sorted(candidatos.items(), reverse=True):
        tamanhos = [_tamanho(f) for f in partes]
        planos[str(qualidade)] = ({
            "id": str(qualidade), "formato": "mp4", "altura": qualidade,
            "largura": largura, "pixels_altura": altura,
            "tamanho": sum(tamanhos) if all(tamanhos) else 0,
            "sem_audio": tipo == "video", "codecs_confirmados": confirmados,
        }, partes)

    audio = audios[-1] if audios else None
    confirmados = True
    if audio is None:
        com_audio = [f for f in formatos if _aac(f) or f.get("acodec") in ("opus", "vorbis", "mp3")]
        audio = com_audio[-1] if com_audio else None
    if audio is None:
        desconhecidos = [f for f in formatos if _desconhecido(f)]
        audio = min(desconhecidos, key=lambda f: f.get("tbr") or float("inf")) if desconhecidos else None
        confirmados = False
    if audio:
        planos["mp3"] = ({
            "id": "mp3", "formato": "mp3", "audio": True, "codecs_confirmados": confirmados,
            "tamanho": int((info.get("duration") or 0) * 40_000),
        }, [audio])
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


def _falha(mensagem, registro, erro=None):
    linhas = list(registro.linhas)
    if erro is not None:
        linhas.append(_sanitizar(f"{type(erro).__name__}: {erro}")[:500])
    return json.dumps({"erro": mensagem, "detalhe": linhas})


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


def _guardar(url, info):
    _CACHE[url] = info
    _CACHE.move_to_end(url)
    while len(_CACHE) > _CACHE_MAXIMO:
        _CACHE.popitem(last=False)


def _extrair_com_mensagens(url, origem, qjs, cache, registro, **opcoes):
    """(info, None) ou (None, json de erro)."""
    try:
        with _motor(qjs, cache, origem, registro, **opcoes) as motor:
            return _extrair(motor, url, origem), None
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


def consultar(url, origem, qjs, cache):
    """Metadados de uma mídia. Se houver progressivos sem codec declarado, a
    resposta traz `sondar`: o app inspeciona esses fluxos e chama `catalogar`."""
    registro = Registro()
    info, erro = _extrair_com_mensagens(url, origem, qjs, cache, registro)
    if erro:
        return erro
    if not info or info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming"):
        return json.dumps({"erro": "Transmissões ao vivo e estreias não são suportadas."})
    if info.get("_type") == "playlist" or info.get("entries") is not None:
        return json.dumps({"erro": "Esta publicação tem vários itens. O MediaFlow baixa publicações com um único vídeo."})
    if not info.get("title"):
        return json.dumps({"erro": "Os metadados retornados estão incompletos."})
    _guardar(url, info)
    return json.dumps({
        "titulo": info["title"][:240],
        "origem_resolvida": _destino_tiktok(info) if origem == "tiktok" else "",
        "autor": info.get("channel") or info.get("uploader"),
        "publicacao": info.get("upload_date"),
        "visualizacoes": info.get("view_count"),
        "duracao": round(info.get("duration") or 0),
        "largura": info.get("width") or 0,
        "altura": info.get("height") or 0,
        "miniatura": _imagem(origem, info.get("thumbnail")),
        "sondar": _para_sondar(info, origem),
    })


def catalogar(url, origem, sondagens):
    """Opções da última consulta de `url`, com as inspeções feitas pelo app."""
    info = _CACHE.get(url)
    if info is None:
        return json.dumps({"erro": "Consulte o endereço novamente."})
    catalogo = _catalogo(info, origem, json.loads(sondagens or "{}"))
    return json.dumps({"opcoes": [resumo for resumo, _ in catalogo.values()]})


def consultar_playlist(url, qjs, cache):
    """Itens da playlist em extração plana, sem formatos (consultados ao baixar)."""
    registro = Registro()
    info, erro = _extrair_com_mensagens(url, "youtube", qjs, cache, registro, noplaylist=False,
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
            "posicao": posicao, "id": video, "titulo": titulo[:240] or "Vídeo indisponível",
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
    """Extrai, inspeciona os fluxos necessários e baixa na mesma sessão.

    A sondagem usa apenas os candidatos da extração atual. Cookies e URLs
    temporárias permanecem na instância do yt-dlp que vai baixar.
    """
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
            info = _extrair(motor, url, origem)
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
            selecao = _plano(_catalogo(info, origem, sondagens), opcao)
            if not selecao:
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
                    return _falha("A origem não entregou a mídia completa.", registro)
                tamanhos.append(os.path.getsize(caminho))
            checar_cancelamento()
            # Opção produzida: a pedida ou a qualidade escolhida pela política "ate-N".
            return json.dumps({"trilhas": len(partes), "opcao": resumo["id"],
                               "tempos_ms": {"extracao": extracao_ms,
                                             "transferencia": (time.monotonic_ns() - inicio_transferencia) // 1_000_000},
                               "sem_audio": bool(resumo.get("sem_audio")),
                               "codecs_confirmados": bool(resumo.get("codecs_confirmados", True))})
    except Cancelado:
        return json.dumps({"erro": "Transferência cancelada."})
    except ForaDaOrigem:
        return _falha("O link levou a um endereço fora da origem escolhida.", registro)
    except Exception as erro:  # noqa: BLE001 — erros de rede do yt-dlp não derivam de DownloadError
        return _falha(_mensagem(erro, _nome(origem)), registro, erro)
