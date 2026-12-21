"""Trecho escolhido pelo usuário, recortado do arquivo já baixado e validado.

O download é sempre da mídia inteira, conferida como qualquer outra. O
recorte acontece na pasta temporária da tarefa e substitui o arquivo inteiro,
que deixa de existir ali mesmo: o usuário não tem nada para limpar. Se o
computador desligar no meio, a recuperação do supervisor apaga a pasta de
trabalho e a tarefa fica interrompida, como qualquer outra.

- MP3: recorte exato (quadros de 26 ms), sem recodificar.
- M4A: cópia dos pacotes AAC (cerca de 23 ms cada), sem recodificar.
- MP4: sem recodificar (o FFmpeg do MediaFlow não tem codificador H.264), o
  vídeo começa no quadro-chave anterior ao início; nunca falta o que foi pedido.
"""

import json
import os
import subprocess
from dataclasses import dataclass
from pathlib import Path

from mediaflow.domain.tarefas import Trecho
from mediaflow.exceptions import ErroDownload
from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha

# Limites de segurança para dispositivos lentos. O supervisor encerra antes
# processos sem progresso nos arquivos.
LIMITE_SONDAGEM_S = 300
LIMITE_RECORTE_S = 6 * 3600

# Diferença tolerada entre a duração anunciada (segundos inteiros) e a do arquivo.
TOLERANCIA_S = 1.0
# MP4: o recorte pode começar até este tanto antes (quadro-chave anterior).
FOLGA_VIDEO_S = 30.0
FOLGA_AUDIO_S = 0.5

# Sem "make_zero": ele apagaria a marca do preenchimento inicial do AAC, que viraria silêncio.
_COPIA_M4A = ["-c", "copy", "-movflags", "+faststart", "-f", "ipod"]


@dataclass(frozen=True)
class PlanoRecorte:
    inicio: float
    duracao: float


def planejar(trecho: Trecho, real: float) -> PlanoRecorte:
    """Confere o trecho com a duração real; sem ajuste silencioso além da tolerância."""
    if not real or real <= 0 or trecho.inicio >= real or trecho.fim > real + TOLERANCIA_S:
        raise ErroDownload(MENSAGENS[CodigoFalha.TRECHO], codigo=CodigoFalha.TRECHO)
    return PlanoRecorte(float(trecho.inicio), min(float(trecho.fim), real) - trecho.inicio)


def confere(plano: PlanoRecorte, obtido: float, video: bool) -> bool:
    folga = FOLGA_VIDEO_S if video else FOLGA_AUDIO_S
    return plano.duracao - FOLGA_AUDIO_S <= obtido <= plano.duracao + folga


def duracao_real(arquivo: Path) -> float:
    try:
        resposta = subprocess.run(
            ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", str(arquivo)],
            capture_output=True, text=True, check=True, timeout=LIMITE_SONDAGEM_S,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        return float(json.loads(resposta.stdout)["format"]["duration"])
    except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError) as erro:
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE) from erro


def _copiar(entrada: list[str], mapas: list[str], saida: Path, falha: CodigoFalha) -> None:
    """FFmpeg com cópia de fluxos; nunca recodifica. `falha` vale para tudo, menos falta de espaço."""
    try:
        resposta = subprocess.run(
            ["ffmpeg", "-hide_banner", "-nostdin", "-loglevel", "error", "-n", *entrada, *mapas, str(saida)],
            capture_output=True, text=True, timeout=LIMITE_RECORTE_S,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
    except (OSError, subprocess.SubprocessError) as erro:
        raise ErroDownload(MENSAGENS[falha], codigo=falha) from erro
    if resposta.returncode != 0 or not saida.is_file() or saida.stat().st_size == 0:
        sem_espaco = "no space left" in (resposta.stderr or "").lower()
        codigo = CodigoFalha.DISCO if sem_espaco else falha
        raise ErroDownload(MENSAGENS[codigo], codigo=codigo)


def extrair_aac(fonte: Path, destino: Path) -> None:
    """Troca `fonte` por um M4A só com a faixa de áudio dela, copiada sem recodificar."""
    saida = destino.with_name("faixa.m4a")
    _copiar(["-i", str(fonte)], ["-map", "0:a:0", *_COPIA_M4A], saida, CodigoFalha.CODEC)
    fonte.unlink()
    os.replace(saida, destino)


def recortar(arquivo: Path, formato: str, trecho: Trecho, verificar) -> None:
    """Substitui [arquivo] pelo trecho, conferido por [verificar] e pela duração."""
    plano = planejar(trecho, duracao_real(arquivo))
    saida = arquivo.with_name(f"trecho.{formato}")
    tempos = ["-ss", f"{plano.inicio:.3f}", "-i", str(arquivo), "-t", f"{plano.duracao:.3f}"]
    if formato == "mp4":
        mapas = ["-map", "0:v:0", "-map", "0:a:0?", "-c", "copy", "-avoid_negative_ts", "make_zero",
                 "-movflags", "+faststart", "-f", "mp4"]
    elif formato == "mp3":
        mapas = ["-map", "0:a:0", "-c", "copy", "-f", "mp3"]
    elif formato == "m4a":
        mapas = ["-map", "0:a:0", *_COPIA_M4A]
    else:
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE)
    _copiar(tempos, mapas, saida, CodigoFalha.RECORTE)
    try:
        verificar(saida)
    except ErroDownload as erro:
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE) from erro
    if not confere(plano, duracao_real(saida), video=formato == "mp4"):
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE)
    # O inteiro deixa de existir aqui: no lugar dele fica só o trecho conferido.
    os.replace(saida, arquivo)
