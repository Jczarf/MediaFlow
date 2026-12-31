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
from mediaflow.domain.formatos import formato_valido, politica
from mediaflow.exceptions import ErroDownload, FormatoIndisponivel, URLInvalidaError
from mediaflow.services.infraestrutura.privado import ceder_ao_usuario
from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha, classificar
from mediaflow.services.motor.formatos import QUALIDADE_MAXIMA, PlanoFormato, listar_planos_formatos
from mediaflow.services.motor.legendas import baixar_legendas
from mediaflow.services.motor.media import opcoes_extrator
from mediaflow.services.motor.origens import MENSAGEM_CONSULTAR_COMPARTILHAMENTO, confirmar_destino, identificar
from mediaflow.domain.tarefas import Trecho
from mediaflow.services.motor.recorte import LIMITE_SONDAGEM_S, extrair_aac, recortar
from mediaflow.services.motor.rede import somente_internet
from mediaflow.services.motor.sondagem import completar_formatos
from mediaflow.services.motor.telemetria import TelemetriaDownload


@dataclass(frozen=True)
class ResultadoDownload:
    arquivo: Path
    formato_id: str
    tamanho_bytes: int
    # Plano efetivamente produzido: igual ao pedido, ou a qualidade escolhida
    # por uma política de playlist.
    formato_efetivo: str = ""


# Folga para metadados, fragmentos e o próprio sistema de arquivos.
MARGEM_DISCO_BYTES = 64 * 1024 * 1024


def espaco_necessario(estimado: int | None, origem: int | None = None) -> int:
    """Fluxos de origem e arquivo final coexistem até a publicação: 2× a estimativa.

    MP4 combinado mantém vídeo + áudio e o resultado. No áudio, `origem` é o
    tamanho do fluxo baixado, que pode ser um vídeo inteiro e maior que a saída.
    Sem estimativa alguma, exige-se apenas a margem.
    """
    estimado = estimado or 0
    return MARGEM_DISCO_BYTES + estimado + max(estimado, origem or 0)


def verificar_espaco(destino: Path, plano: PlanoFormato, reservado: int = 0) -> None:
    """`reservado`: o que as outras transferências em andamento ainda vão ocupar."""
    necessario = espaco_necessario(plano.opcao.tamanho_estimado_bytes, plano.tamanho_origem) + reservado
    if shutil.disk_usage(destino).free < necessario:
        raise ErroDownload(MENSAGENS[CodigoFalha.DISCO], codigo=CodigoFalha.DISCO)


def resolver_plano(
    formatos: list[dict], formato_id: str, duracao=None, hosts_midia=None, audio_separado=True,
) -> PlanoFormato:
    # A duração alimenta a estimativa do MP3; sem ela, o plano perde o tamanho
    # e a verificação de espaço exigiria apenas a margem.
    dados = {"formats": formatos, "duration": duracao}
    if (pedido := politica(formato_id)) is not None:
        # Política de playlist: a maior qualidade disponível até o limite, nunca acima.
        tipo, limite = pedido
        planos = listar_planos_formatos(
            dados, hosts_midia, audio_separado, alternativos=tipo == "max", limite=min(limite, QUALIDADE_MAXIMA),
        )
        plano = next((p for p in planos if p.opcao.formato == "mp4"), None)
        if plano is None:
            raise FormatoIndisponivel(f"Nenhuma qualidade compatível até {limite}p.")
        return plano
    # "mp4-N" é sempre H.264; os outros codecs só entram se o pedido os nomeia.
    alternativos = formato_id.endswith(("-vp9", "-av1"))
    for plano in listar_planos_formatos(dados, hosts_midia, audio_separado, alternativos=alternativos):
        if plano.opcao.id == formato_id:
            return plano
    raise FormatoIndisponivel("Formato não está mais disponível.")


def seletor_plano(plano: PlanoFormato) -> str:
    ids = plano.ids_origem
    if any(not re.fullmatch(r"[A-Za-z0-9_-]+", i) for i in ids):
        raise ErroDownload("Identificador de fluxo inválido.")
    if plano.operacao == "combinar" and len(ids) == 2:
        return f'bestvideo[format_id="{ids[0]}"]+bestaudio[format_id="{ids[1]}"]'
    if plano.operacao in ("direto", "converter_mp3", "copiar_aac") and len(ids) == 1:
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

    def exigir_codec(recebidos, esperado):
        # A origem pode entregar um codec diferente do declarado, ou não declarar nenhum.
        if recebidos and recebidos[0].get("codec_name") != esperado:
            codecs = sorted({str(s.get("codec_name")) for s in videos + audios})
            raise ErroDownload(f"Codecs recebidos: {', '.join(codecs)}.", codigo=CodigoFalha.CODEC)

    if plano.opcao.formato == "mp4":
        com_audio = plano.opcao.tipo == "video_audio"
        exigir_codec(videos, plano.opcao.codec_video or "h264")
        if com_audio:
            exigir_codec(audios, "aac")
        valido = (
            "mp4" in formatos
            and len(videos) == 1 and len(audios) == (1 if com_audio else 0)
            and videos[0].get("height") == plano.opcao.altura
            and videos[0].get("width") == plano.opcao.largura
        )
    elif plano.opcao.formato == "m4a":
        exigir_codec(audios, "aac")
        valido = "m4a" in formatos and not videos and len(audios) == 1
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
    reservado: int = 0,
) -> ResultadoDownload:
    endereco = identificar(url)
    if endereco.tipo == "playlist":
        raise FormatoIndisponivel("Uma tarefa baixa um único vídeo.")
    if endereco.compartilhamento:
        raise URLInvalidaError(MENSAGEM_CONSULTAR_COMPARTILHAMENTO)
    url, origem = endereco.url, endereco.origem
    if not formato_valido(formato_id):
        raise FormatoIndisponivel("Formato solicitado inválido.")
    if trecho is not None and (not isinstance(trecho, Trecho) or politica(formato_id) is not None):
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

    # O seletor de formato recebe do yt-dlp só a lista de formatos, sem
    # webpage_url nem duration. A mídia completa passa antes pelo filtro
    # (`filtrar`), que confere o destino e guarda o que a seleção precisa.
    midia = None

    def selecionar(contexto):
        nonlocal plano
        if midia is None:
            raise ErroDownload("Não foi possível confirmar a mídia antes do download.")
        # Mesma inspeção da consulta: o plano escolhido lá é reencontrado aqui.
        formatos = completar_formatos(contexto["formats"], origem.hosts_midia, origem.audio_separado)
        plano = resolver_plano(
            formatos, formato_id, midia.get("duration"), origem.hosts_midia, origem.audio_separado,
        )
        # Antes de transferir qualquer byte: falhar cedo é melhor que ENOSPC no meio.
        verificar_espaco(destino, plano, reservado)
        # O seletor separa vídeo e áudio pelos codecs: precisa dos que a inspeção leu.
        selecionados = motor.build_format_selector(seletor_plano(plano))({**contexto, "formats": formatos})
        if telemetria is not None:
            selecionados = list(selecionados)
            if selecionados:
                telemetria.definir_fluxos(contexto["formats"], plano.ids_origem)
        return selecionados

    ao_vivo = False
    destino_invalido = None

    def filtrar(info, *, incomplete=False):
        nonlocal ao_vivo, midia, destino_invalido
        if info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming"):
            ao_vivo = True
            return MENSAGENS[CodigoFalha.AO_VIVO]
        # Só a mídia já extraída traz os formatos; itens de lista ainda não.
        if info.get("_type", "video") == "video" and "formats" in info:
            try:
                confirmar_destino(origem, info.get("webpage_url"), endereco.id_externo, info.get("id"))
            except URLInvalidaError as erro:
                destino_invalido = erro
                return str(erro)
            midia = {"duration": info.get("duration")}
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
                info = motor.extract_info(url, download=True)
                # Num trecho, os tempos da legenda não valeriam mais.
                if plano is not None and plano.opcao.formato == "mp4" and trecho is None:
                    baixar_legendas(motor, info, origem, pasta)

            # O filtro faz o yt-dlp pular a mídia sem exceção; nomear a causa.
            if ao_vivo:
                raise ErroDownload(MENSAGENS[CodigoFalha.AO_VIVO], codigo=CodigoFalha.AO_VIVO)
            if destino_invalido is not None:
                raise destino_invalido
            if plano is None:
                raise FormatoIndisponivel("Não foi possível selecionar um formato.")

            if telemetria is not None:
                telemetria.processar()

            arquivo = pasta / f"media.{plano.opcao.formato}"
            fonte = next(pasta.glob("media.*"), None)
            if plano.operacao == "copiar_aac" and fonte is not None:
                extrair_aac(fonte, arquivo)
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
            for legenda in pasta.glob("legenda.*.vtt"):
                try:
                    legenda.rename(final / legenda.name)
                except OSError:
                    pass  # O vídeo já está pronto; ele segue sem esta legenda.

            return ResultadoDownload(final / arquivo.name, formato_id, tamanho, plano.opcao.id)

    except (DownloadError, OSError) as erro:
        raise ErroDownload("Não foi possível concluir o download.", codigo=classificar(erro)) from erro
