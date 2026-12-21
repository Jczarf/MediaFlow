import math
import re
from urllib.parse import urlsplit

from dataclasses import dataclass
from typing import Literal

from mediaflow.domain.formatos import M4A_ORIGINAL
from mediaflow.schemas.formatos import OpcaoFormato
from mediaflow.services.motor.origens import host_permitido


BITRATE_MP3 = 320
# Menor lado, em pixels: teto do catálogo e limite da escolha mais compatível.
QUALIDADE_MAXIMA = 2160
QUALIDADE_COMPATIVEL = 1080


@dataclass(frozen=True)
class PlanoFormato:
    opcao: OpcaoFormato
    ids_origem: tuple[str, ...]
    operacao: Literal[
        "direto",
        "combinar",
        "converter_mp3",
        "copiar_aac",
    ]
    # Bytes a transferir quando a saída é só uma parte deles (áudio de um vídeo).
    tamanho_origem: int | None = None


def inteiro_positivo(valor: object) -> int | None:
    if type(valor) is int and valor > 0:
        return valor

    return None


def numero_positivo(valor: object) -> float | None:
    if type(valor) not in (int, float):
        return None

    try:
        numero = float(valor)
    except OverflowError:
        return None

    if not math.isfinite(numero) or numero <= 0:
        return None

    return numero


def tamanho_fluxo(formato: dict) -> int | None:
    return (
        inteiro_positivo(formato.get("filesize"))
        or inteiro_positivo(formato.get("filesize_approx"))
    )


# Perfis AAC de mp4a.40.N (ISO/IEC 14496-3), inclusive o xHE-AAC (42), e AAC
# MPEG-2 (mp4a.66 a 68). mp4a.40.32 a 34, mp4a.69 e mp4a.6B são MPEG Layer I a III.
_AAC = re.compile(r"aac|mp4a(?:\.40\.0?(?:[1-6]|17|19|20|23|29|39|42)|\.6[678])?", re.IGNORECASE)


def codec_aac(formato: dict) -> bool:
    codec = formato.get("acodec")

    # "mp4a" sem perfil conta como AAC; o FFprobe ainda confere a saída.
    return isinstance(codec, str) and _AAC.fullmatch(codec) is not None


def codec_h264(formato: dict) -> bool:
    codec = formato.get("vcodec")

    return isinstance(codec, str) and (
        codec == "h264" or codec.startswith("avc1.")
    )


def codec_alternativo(formato: dict) -> str | None:
    """"vp9" ou "av1", pelas siglas do extrator e do FFprobe."""
    codec = formato.get("vcodec")
    sigla = codec.partition(".")[0] if isinstance(codec, str) else None

    return {"vp9": "vp9", "vp09": "vp9", "av1": "av1", "av01": "av1"}.get(sigla)


def codec_audio_suportado(formato: dict) -> bool:
    return codec_aac(formato) or formato.get("acodec") == "opus"


def fluxo_elegivel(formato: object, hosts_midia: tuple[str, ...] | None = None) -> bool:
    """Fluxo HTTPS progressivo, sem DRM e, se informado, servido pela CDN da origem.

    HLS e DASH por manifesto ficam de fora: o FFmpeg do Android não tem os
    demuxers deles, e os dois aplicativos usam o mesmo critério.
    """
    if not isinstance(formato, dict):
        return False

    identificador = formato.get("format_id")

    if not (
        isinstance(identificador, str)
        and re.fullmatch(r"[A-Za-z0-9_-]+", identificador) is not None
        and formato.get("protocol") == "https"
        and not formato.get("has_drm")
    ):
        return False
    if hosts_midia is None:
        return True
    try:
        host = urlsplit(formato.get("url") or "").hostname
    except ValueError:
        return False
    return host_permitido(host, hosts_midia)


def codec_desconhecido(formato: dict) -> bool:
    """Progressivo sem codecs declarados (comum no X, no Facebook e no Instagram)."""
    return formato.get("vcodec") in (None, "") and formato.get("acodec") in (None, "")


def audio_omitido(formato: dict) -> bool:
    """H.264 sem informação de áudio (MP4 direto do Instagram)."""
    return codec_h264(formato) and formato.get("acodec") in (None, "")


def sem_audio_na_origem(formatos: list[dict]) -> bool:
    """A origem declara todos os fluxos sem áudio: o vídeo é mudo de fato."""
    return bool(formatos) and all(f.get("acodec") == "none" for f in formatos)


def _qualidade(video: dict, limite: int) -> int | None:
    """Menor lado do vídeo, ou None sem dimensões ou acima do limite."""
    altura = inteiro_positivo(video.get("height"))
    largura = inteiro_positivo(video.get("width"))
    if altura is None or largura is None or min(largura, altura) > limite:
        return None
    return min(largura, altura)


def _plano_video(
    video: dict, audio: dict | None = None, *, codec: str | None = "h264", mudo: bool = False, confirmado: bool = True,
) -> PlanoFormato:
    """Plano MP4 com o fluxo `video` e, se informada, a faixa `audio` separada."""
    fluxos = [video] if audio is None else [video, audio]
    tamanhos = [tamanho_fluxo(f) for f in fluxos]
    qualidade = min(video["width"], video["height"])
    alternativo = codec in ("vp9", "av1")
    return PlanoFormato(
        opcao=OpcaoFormato(
            id=f"mp4-{qualidade}-{codec}" if alternativo else f"mp4-{qualidade}",
            formato="mp4",
            tipo="video" if mudo else "video_audio",
            largura=video["width"],
            altura=video["height"],
            fps=numero_positivo(video.get("fps")),
            bitrate_audio_kbps=None,
            tamanho_estimado_bytes=None if None in tamanhos else sum(tamanhos),
            qualidade=qualidade,
            codecs_confirmados=confirmado,
            codec_video=codec,
            compatibilidade="restrita" if alternativo else "ampla" if confirmado else "desconhecida",
        ),
        ids_origem=tuple(f["format_id"] for f in fluxos),
        operacao="direto" if audio is None else "combinar",
    )


def _aac_separado(formatos: list[dict]) -> dict | None:
    return next(
        (
            f for f in formatos
            if f.get("vcodec") == "none"
            and codec_aac(f)
            and f.get("ext") in ("m4a", "mp4")
        ),
        None,
    )


def criar_planos_h264(
    formatos: list[dict], mudo: bool = False, limite: int = QUALIDADE_MAXIMA,
) -> dict[int, PlanoFormato]:
    """Um plano por qualidade (menor lado do vídeo), na ordem de preferência:

    1. H.264 e AAC declarados no mesmo fluxo;
    2. H.264 declarado sem áudio, combinado com um AAC declarado;
    3. MP4 progressivo sem codecs declarados, ou H.264 sem informação de áudio,
       conferido depois do download;
    4. H.264 declarado sem áudio, só quando a origem não tem áudio algum
       (`mudo`, calculado sobre todos os fluxos, inclusive os inelegíveis).
    """
    candidatos: dict[int, tuple[int, PlanoFormato]] = {}
    audio = _aac_separado(formatos)

    for video in formatos:
        qualidade = _qualidade(video, limite)
        if video.get("ext") != "mp4" or qualidade is None:
            continue

        if codec_h264(video) and codec_aac(video):
            prioridade, plano = 1, _plano_video(video)
        elif codec_h264(video) and video.get("acodec") == "none" and audio is not None:
            prioridade, plano = 2, _plano_video(video, audio)
        elif codec_desconhecido(video) or audio_omitido(video):
            codec = "h264" if codec_h264(video) else None
            prioridade, plano = 3, _plano_video(video, codec=codec, confirmado=False)
        elif codec_h264(video) and mudo:
            prioridade, plano = 4, _plano_video(video, mudo=True)
        else:
            continue

        if qualidade not in candidatos or prioridade < candidatos[qualidade][0]:
            candidatos[qualidade] = (prioridade, plano)

    return {qualidade: plano for qualidade, (_, plano) in candidatos.items()}


def criar_planos_alternativos(
    formatos: list[dict], h264: dict[int, PlanoFormato], mudo: bool = False, limite: int = QUALIDADE_MAXIMA,
) -> dict[int, PlanoFormato]:
    """VP9 e AV1 nas qualidades que o H.264 confirmado não cobre.

    Até 1080p, só o VP9 que supera o melhor H.264. Acima disso, o AV1 entra
    apenas sem VP9 na mesma qualidade. Os fluxos são copiados para o MP4 com
    AAC, sem recodificar; com outro áudio no próprio arquivo, ficam de fora.
    """
    confirmados = {q for q, plano in h264.items() if plano.opcao.codecs_confirmados}
    melhor_h264 = max((q for q in confirmados if q <= QUALIDADE_COMPATIVEL), default=0)
    audio = _aac_separado(formatos)
    candidatos: dict[int, tuple[tuple, PlanoFormato]] = {}

    for video in formatos:
        qualidade = _qualidade(video, limite)
        codec = codec_alternativo(video)
        if codec is None or qualidade is None or qualidade in confirmados:
            continue
        if qualidade <= QUALIDADE_COMPATIVEL and (codec == "av1" or qualidade <= melhor_h264):
            continue

        ext = video.get("ext")
        proprio = codec_aac(video)
        if proprio and ext == "mp4":
            plano = _plano_video(video, codec=codec)
        elif video.get("acodec") == "none" and audio is not None and ext in ("mp4", "webm"):
            plano = _plano_video(video, audio, codec=codec)
        elif video.get("acodec") == "none" and mudo and ext == "mp4":
            plano = _plano_video(video, codec=codec, mudo=True)
        else:
            continue

        # HDR depende mais da tela e do player; fica para quando não há SDR.
        hdr = video.get("dynamic_range") not in (None, "SDR")
        ordem = (codec == "av1", hdr, proprio)
        if qualidade not in candidatos or ordem < candidatos[qualidade][0]:
            candidatos[qualidade] = (ordem, plano)

    return {qualidade: plano for qualidade, (_, plano) in candidatos.items()}


def _fonte_de_audio(formatos: list[dict], serve) -> dict | None:
    """Fluxo de que sai o áudio: uma faixa separada ou, sem ela, um vídeo com áudio."""
    separado = next((f for f in formatos if f.get("vcodec") == "none" and serve(f)), None)
    if separado is not None:
        return separado
    # Só o TikTok declara "bytevc2", que o FFmpeg não lê, e "h265", que às
    # vezes vem sem áudio e por isso fica por último.
    return min(
        (f for f in formatos if serve(f) and f.get("vcodec") not in (None, "none", "bytevc2")),
        key=lambda f: f.get("vcodec") == "h265",
        default=None,
    )


def criar_plano_mp3(
    formatos: list[dict],
    duracao: object,
) -> PlanoFormato | None:

    audio = _fonte_de_audio(formatos, codec_audio_suportado)
    confirmados = True
    if audio is None:
        # Progressivo sem áudio declarado: o menor basta, só o áudio interessa.
        # Se não houver trilha de áudio, o FFmpeg falha e a tarefa informa o motivo.
        desconhecidos = [f for f in formatos if codec_desconhecido(f) or audio_omitido(f)]
        audio = min(desconhecidos, key=lambda f: numero_positivo(f.get("tbr")) or math.inf, default=None)
        confirmados = False

    if audio is None:
        return None

    segundos = numero_positivo(duracao)
    if type(duracao) in (int, float) and duracao == 0:
        segundos = 0.0

    estimativa = segundos * BITRATE_MP3 * 1000 / 8 if segundos is not None else None
    tamanho = (
        math.ceil(estimativa)
        if estimativa is not None and math.isfinite(estimativa)
        else None
    )

    opcao = OpcaoFormato(
        id=f"mp3-{BITRATE_MP3}",
        formato="mp3",
        tipo="audio",
        largura=None,
        altura=None,
        fps=None,
        bitrate_audio_kbps=BITRATE_MP3,
        tamanho_estimado_bytes=tamanho,
        codecs_confirmados=confirmados,
    )

    return PlanoFormato(
        opcao=opcao,
        ids_origem=(audio["format_id"],),
        operacao="converter_mp3",
        tamanho_origem=tamanho_fluxo(audio),
    )


def criar_plano_m4a(formatos: list[dict]) -> PlanoFormato | None:
    """Cópia da faixa AAC declarada pela origem; sem AAC declarado, não há M4A."""
    audio = _fonte_de_audio(formatos, lambda f: codec_aac(f) and f.get("ext") in ("m4a", "mp4"))
    if audio is None:
        return None

    tamanho = tamanho_fluxo(audio)
    return PlanoFormato(
        opcao=OpcaoFormato(
            id=M4A_ORIGINAL,
            formato="m4a",
            tipo="audio",
            largura=None,
            altura=None,
            fps=None,
            bitrate_audio_kbps=None,
            # Num vídeo com áudio, o tamanho conhecido é o do arquivo inteiro.
            tamanho_estimado_bytes=tamanho if audio.get("vcodec") == "none" else None,
        ),
        ids_origem=(audio["format_id"],),
        operacao="copiar_aac",
        tamanho_origem=tamanho,
    )


def listar_planos_formatos(
    dados: dict,
    hosts_midia: tuple[str, ...] | None = None,
    audio_separado: bool = True,
    *,
    alternativos: bool = True,
    limite: int = QUALIDADE_MAXIMA,
) -> list[PlanoFormato]:
    """Planos de saída da mídia, dos vídeos maiores para os menores e depois o áudio.

    Sem `audio_separado`, as faixas só de áudio não são da mídia. Sem
    `alternativos`, só os vídeos em H.264.
    """
    formatos_brutos = dados.get("formats")

    if not isinstance(formatos_brutos, list):
        return []

    formatos_brutos = [
        f for f in formatos_brutos
        if isinstance(f, dict) and (audio_separado or f.get("vcodec") != "none")
    ]

    formatos = [
        formato
        for formato in reversed(formatos_brutos)
        if fluxo_elegivel(formato, hosts_midia)
    ]

    mudo = sem_audio_na_origem(formatos_brutos)
    videos = criar_planos_h264(formatos, mudo, limite)
    if alternativos:
        videos |= criar_planos_alternativos(formatos, videos, mudo, limite)
    audios = (criar_plano_mp3(formatos, dados.get("duration")), criar_plano_m4a(formatos))

    return [videos[q] for q in sorted(videos, reverse=True)] + [plano for plano in audios if plano is not None]
