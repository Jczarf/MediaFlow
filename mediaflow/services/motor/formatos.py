import math
import re
from urllib.parse import urlsplit

from dataclasses import dataclass
from typing import Literal

from mediaflow.schemas.formatos import OpcaoFormato
from mediaflow.services.motor.origens import host_permitido


BITRATE_MP3 = 320


@dataclass(frozen=True)
class PlanoFormato:
    opcao: OpcaoFormato
    ids_origem: tuple[str, ...]
    operacao: Literal[
        "direto",
        "combinar",
        "converter_mp3",
    ]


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


def codec_aac(formato: dict) -> bool:
    codec = formato.get("acodec")

    return isinstance(codec, str) and (
        codec == "aac" or codec.startswith("mp4a.40.")
    )


def codec_h264(formato: dict) -> bool:
    codec = formato.get("vcodec")

    return isinstance(codec, str) and (
        codec == "h264" or codec.startswith("avc1.")
    )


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


def sem_audio_na_origem(formatos: list[dict]) -> bool:
    """A origem declara todos os fluxos sem áudio: o vídeo é mudo de fato."""
    return bool(formatos) and all(f.get("acodec") == "none" for f in formatos)


def criar_planos_mp4(formatos: list[dict], mudo: bool = False) -> list[PlanoFormato]:
    """Um plano por qualidade (menor lado do vídeo), na ordem de preferência:

    1. H.264 e AAC declarados no mesmo fluxo;
    2. H.264 declarado sem áudio, combinado com um AAC declarado;
    3. MP4 progressivo sem codecs declarados, conferido depois do download;
    4. H.264 declarado sem áudio, só quando a origem não tem áudio algum
       (`mudo`, calculado sobre todos os fluxos, inclusive os inelegíveis).

    VP9, AV1 e codecs de áudio diferentes de AAC não viram MP4: as receitas de
    FFmpeg do MediaFlow não têm codificador H.264 para converter o vídeo.
    """
    candidatos: dict[int, tuple[int, PlanoFormato]] = {}

    audio = next(
        (
            f for f in formatos
            if f.get("vcodec") == "none"
            and codec_aac(f)
            and f.get("ext") in ("m4a", "mp4")
        ),
        None,
    )

    for video in formatos:
        if video.get("ext") != "mp4":
            continue

        altura = inteiro_positivo(video.get("height"))
        largura = inteiro_positivo(video.get("width"))

        if altura is None or largura is None:
            continue

        tamanho = tamanho_fluxo(video)
        tipo = "video_audio"
        confirmados = True

        if codec_h264(video) and codec_aac(video):
            prioridade, ids, operacao = 1, (video["format_id"],), "direto"

        elif codec_h264(video) and video.get("acodec") == "none" and audio is not None:
            prioridade, ids, operacao = 2, (video["format_id"], audio["format_id"]), "combinar"
            tamanho_audio = tamanho_fluxo(audio)
            tamanho = (
                tamanho + tamanho_audio
                if tamanho is not None and tamanho_audio is not None
                else None
            )

        elif codec_desconhecido(video):
            prioridade, ids, operacao = 3, (video["format_id"],), "direto"
            confirmados = False

        elif codec_h264(video) and mudo:
            prioridade, ids, operacao = 4, (video["format_id"],), "direto"
            tipo = "video"

        else:
            continue

        qualidade = min(largura, altura)
        if qualidade in candidatos and candidatos[qualidade][0] <= prioridade:
            continue

        opcao = OpcaoFormato(
            id=f"mp4-{qualidade}",
            formato="mp4",
            tipo=tipo,
            largura=largura,
            altura=altura,
            fps=numero_positivo(video.get("fps")),
            bitrate_audio_kbps=None,
            tamanho_estimado_bytes=tamanho,
            qualidade=qualidade,
            codecs_confirmados=confirmados,
        )

        candidatos[qualidade] = (prioridade, PlanoFormato(opcao=opcao, ids_origem=ids, operacao=operacao))

    return [
        candidatos[qualidade][1]
        for qualidade in sorted(candidatos, reverse=True)
    ]


def criar_plano_mp3(
    formatos: list[dict],
    duracao: object,
) -> PlanoFormato | None:

    audio = next(
        (
            f for f in formatos
            if f.get("vcodec") == "none"
            and codec_audio_suportado(f)
        ),
        None,
    )

    if audio is None:
        audio = next(
            (
                f for f in formatos
                if codec_audio_suportado(f)
                and f.get("vcodec") not in (None, "none")
            ),
            None,
        )

    confirmados = True
    if audio is None:
        # Progressivo sem codecs declarados: o menor basta, só o áudio interessa.
        # Se não houver trilha de áudio, o FFmpeg falha e a tarefa informa o motivo.
        desconhecidos = [f for f in formatos if codec_desconhecido(f)]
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
    )


def listar_planos_formatos(dados: dict, hosts_midia: tuple[str, ...] | None = None) -> list[PlanoFormato]:
    formatos_brutos = dados.get("formats")

    if not isinstance(formatos_brutos, list):
        return []

    formatos = [
        formato
        for formato in reversed(formatos_brutos)
        if fluxo_elegivel(formato, hosts_midia)
    ]

    planos = criar_planos_mp4(
        formatos, sem_audio_na_origem([f for f in formatos_brutos if isinstance(f, dict)]),
    )

    plano_mp3 = criar_plano_mp3(
        formatos,
        dados.get("duration"),
    )

    if plano_mp3 is not None:
        planos.append(plano_mp3)

    return planos
