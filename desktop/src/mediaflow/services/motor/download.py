"""Execução individual de um plano de saída, sem dependência da fila."""

import json
import re
import shutil
import subprocess
from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import UUID, uuid4

from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadError

from mediaflow.domain.eventos import EventoExecucao
from mediaflow.exceptions import ErroDownload, FormatoIndisponivel
from mediaflow.services.infraestrutura.privado import ceder_ao_usuario
from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha, classificar
from mediaflow.services.motor.formatos import PlanoFormato, listar_planos_formatos
from mediaflow.services.motor.media import opcoes_extrator
from mediaflow.services.motor.origens import confirmar_destino, identificar
from mediaflow.domain.tarefas import Trecho
from mediaflow.services.motor.recorte import LIMITE_SONDAGEM_S, recortar
from mediaflow.services.motor.rede import somente_internet
from mediaflow.services.motor.sondagem import completar_formatos
from mediaflow.services.motor.telemetria import TelemetriaDownload


@dataclass(frozen=True)
class ResultadoDownload:
    arquivo: Path
    formato_id: str
    tamanho_bytes: int
    # Plano efetivamente produzido: igual ao pedido, ou a qualidade escolhida
    # por uma política "mp4-ate-N".
    formato_efetivo: str = ""


# Formatos aceitos numa tarefa: qualidade exata, política de playlist ou MP3.
PADRAO_FORMATO = r"(?:mp4-[1-9][0-9]{0,4}|mp4-ate-[1-9][0-9]{0,4}|mp3-320)"


# Folga para metadados, fragmentos e o próprio sistema de arquivos.
MARGEM_DISCO_BYTES = 64 * 1024 * 1024


def espaco_necessario(estimado: int | None) -> int:
    """Fluxos de origem e arquivo final coexistem até a publicação: 2× a estimativa.

    MP4 combinado mantém vídeo + áudio e o resultado; MP3 mantém o áudio de
    origem e o convertido. Sem estimativa, exige-se apenas a margem.
    """
    return MARGEM_DISCO_BYTES + (2 * estimado if estimado else 0)


def verificar_espaco(destino: Path, estimado: int | None) -> None:
    if shutil.disk_usage(destino).free < espaco_necessario(estimado):
        raise ErroDownload(MENSAGENS[CodigoFalha.DISCO], codigo=CodigoFalha.DISCO)


def resolver_plano(formatos: list[dict], formato_id: str, duracao=None, hosts_midia=None) -> PlanoFormato:
    # A duração alimenta a estimativa do MP3; sem ela, o plano perde o tamanho
    # e a verificação de espaço exigiria apenas a margem.
    planos = listar_planos_formatos({"formats": formatos, "duration": duracao}, hosts_midia)
    if formato_id.startswith("mp4-ate-"):
        # Política de playlist: a maior qualidade disponível até o limite, nunca acima.
        limite = int(formato_id.removeprefix("mp4-ate-"))
        candidatos = [p for p in planos if p.opcao.formato == "mp4" and (p.opcao.qualidade or 0) <= limite]
        if candidatos:
            return candidatos[0]
        raise FormatoIndisponivel(f"Nenhuma qualidade compatível até {limite}p.")
    for plano in planos:
        if plano.opcao.id == formato_id:
            return plano
    raise FormatoIndisponivel("Formato não está mais disponível.")


def seletor_plano(plano: PlanoFormato) -> str:
    ids = plano.ids_origem
    if any(not re.fullmatch(r"[A-Za-z0-9_-]+", i) for i in ids):
        raise ErroDownload("Identificador de fluxo inválido.")
    if plano.operacao == "combinar" and len(ids) == 2:
        return f'bestvideo[format_id="{ids[0]}"]+bestaudio[format_id="{ids[1]}"]'
    if plano.operacao in ("direto", "converter_mp3") and len(ids) == 1:
        return f'best*[format_id="{ids[0]}"]'
    raise ErroDownload("Plano de execução inválido.")


def verificar_arquivo(arquivo: Path, plano: PlanoFormato) -> None:
    if arquivo.is_symlink() or not arquivo.is_file() or arquivo.stat().st_size == 0:
        raise ErroDownload("Arquivo de saída ausente ou vazio.")

    try:
        resposta = subprocess.run(
            [
                "ffprobe", "-v", "error", "-show_streams", "-show_format",
                "-of", "json", str(arquivo),
            ],
            capture_output=True, text=True, check=True, timeout=LIMITE_SONDAGEM_S,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        dados = json.loads(resposta.stdout)
    except (OSError, subprocess.SubprocessError, ValueError) as erro:
        raise ErroDownload("Não foi possível validar o arquivo produzido.") from erro

    streams = dados.get("streams", [])
    videos = [s for s in streams if s.get("codec_type") == "video"]
    audios = [s for s in streams if s.get("codec_type") == "audio"]
    formatos = dados.get("format", {}).get("format_name", "").split(",")

    if plano.opcao.formato == "mp4":
        com_audio = plano.opcao.tipo == "video_audio"
        codecs = {s.get("codec_name") for s in videos} | {s.get("codec_name") for s in audios}
        if videos and (videos[0].get("codec_name") != "h264" or (com_audio and audios and audios[0].get("codec_name") != "aac")):
            # Origem que não declara codecs pode entregar VP9 ou outro formato.
            raise ErroDownload(f"Codecs recebidos: {', '.join(sorted(map(str, codecs)))}.", codigo=CodigoFalha.CODEC)
        valido = (
            "mp4" in formatos
            and len(videos) == 1 and len(audios) == (1 if com_audio else 0)
            and videos[0].get("height") == plano.opcao.altura
            and videos[0].get("width") == plano.opcao.largura
        )
    else:
        valido = (
            "mp3" in formatos and not videos and len(audios) == 1
            and audios[0].get("codec_name") == "mp3"
            and str(audios[0].get("bit_rate")) == "320000"
        )
    if not valido:
        raise ErroDownload("Arquivo produzido não corresponde ao formato selecionado.")


def executar_download(
    url: str,
    formato_id: str,
    destino: Path,
    *,
    tarefa_id: UUID | None = None,
    publicar_evento: Callable[[EventoExecucao], None] | None = None,
    trecho: Trecho | None = None,
) -> ResultadoDownload:
    endereco = identificar(url)
    if endereco.tipo == "playlist":
        raise FormatoIndisponivel("Uma tarefa baixa um único vídeo.")
    url, origem = endereco.url, endereco.origem
    if not isinstance(formato_id, str) or not re.fullmatch(PADRAO_FORMATO, formato_id):
        raise FormatoIndisponivel("Formato solicitado inválido.")
    if trecho is not None and (not isinstance(trecho, Trecho) or formato_id.startswith("mp4-ate-")):
        raise FormatoIndisponivel("Trecho só vale para um vídeo ou áudio consultado individualmente.")

    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        raise ErroDownload(MENSAGENS[CodigoFalha.DEPENDENCIAS], codigo=CodigoFalha.DEPENDENCIAS)

    if tarefa_id is not None and not isinstance(tarefa_id, UUID):
        raise ValueError("Identificador de tarefa inválido.")
    if publicar_evento is not None and (
        tarefa_id is None or not callable(publicar_evento)
    ):
        raise ValueError("Telemetria exige tarefa identificada e callback válido.")

    destino = Path(destino).resolve()
    plano = None
    telemetria = (
        TelemetriaDownload(tarefa_id, publicar_evento)
        if publicar_evento is not None else None
    )

    if telemetria is not None:
        telemetria.preparar()

    def selecionar(contexto):
        nonlocal plano
        confirmar_destino(origem, contexto.get("webpage_url"))
        # Mesma inspeção da consulta: o plano escolhido lá é reencontrado aqui.
        formatos = completar_formatos(contexto["formats"], origem.hosts_midia)
        plano = resolver_plano(formatos, formato_id, contexto.get("duration"), origem.hosts_midia)
        # Antes de transferir qualquer byte: falhar cedo é melhor que ENOSPC no meio.
        verificar_espaco(destino, plano.opcao.tamanho_estimado_bytes)
        selecionados = motor.build_format_selector(seletor_plano(plano))(contexto)
        if telemetria is not None:
            selecionados = list(selecionados)
            if selecionados:
                telemetria.definir_fluxos(contexto["formats"], plano.ids_origem)
        return selecionados

    ao_vivo = False

    def filtrar(info, *, incomplete=False):
        nonlocal ao_vivo
        if info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming"):
            ao_vivo = True
            return MENSAGENS[CodigoFalha.AO_VIVO]
        return None

    try:
        destino.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(prefix=".mediaflow-", dir=destino) as temporario:
            pasta = Path(temporario)
            ceder_ao_usuario(pasta)
            opcoes = opcoes_extrator(
                origem,
                noplaylist=True,
                # Publicação com vários itens: no máximo o primeiro, nunca o lote.
                playlist_items="1",
                format=selecionar,
            )
            opcoes |= {
                "match_filter": filtrar,
                "paths": {"home": str(pasta)},
                "outtmpl": {"default": "media.%(ext)s"},
                "merge_output_format": "mp4",
                "overwrites": False,
                "ignoreerrors": False,
            }
            if telemetria is not None:
                opcoes["progress_hooks"] = [telemetria.progresso_hook]
                opcoes["postprocessor_hooks"] = [telemetria.posprocessamento_hook]

            if formato_id == "mp3-320":
                opcoes["postprocessors"] = [{
                    "key": "FFmpegExtractAudio",
                    "preferredcodec": "mp3",
                    "preferredquality": "320",
                }]

            with somente_internet(), YoutubeDL(opcoes) as motor:
                motor.extract_info(url, download=True)

            # O filtro faz o yt-dlp pular a mídia sem exceção; nomear a causa.
            if ao_vivo:
                raise ErroDownload(MENSAGENS[CodigoFalha.AO_VIVO], codigo=CodigoFalha.AO_VIVO)
            if plano is None:
                raise FormatoIndisponivel("Não foi possível selecionar um formato.")

            if telemetria is not None:
                telemetria.processar()

            arquivo = pasta / f"media.{plano.opcao.formato}"
            verificar_arquivo(arquivo, plano)
            if trecho is not None:
                # O inteiro, já conferido, vira o trecho conferido; nada além dele é publicado.
                recortar(arquivo, plano.opcao.formato, trecho, lambda saida: verificar_arquivo(saida, plano))
            tamanho = arquivo.stat().st_size

            # Diretório exclusivo, sem colisões de título e sem sobrescrever arquivos.
            final = destino / (tarefa_id or uuid4()).hex
            final.mkdir(exist_ok=False)
            try:
                arquivo.rename(final / arquivo.name)
            except OSError:
                final.rmdir()
                raise

            return ResultadoDownload(final / arquivo.name, formato_id, tamanho, plano.opcao.id)

    except (DownloadError, OSError) as erro:
        raise ErroDownload("Não foi possível concluir o download.", codigo=classificar(erro)) from erro
