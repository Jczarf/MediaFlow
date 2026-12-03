"""Trecho escolhido pelo usuário, recortado do arquivo já baixado e validado.

O download é sempre da mídia inteira, conferida como qualquer outra. O
recorte acontece na pasta temporária da tarefa e substitui o arquivo inteiro,
que deixa de existir ali mesmo: o usuário não tem nada para limpar. Se o
computador desligar no meio, a recuperação do supervisor apaga a pasta de
trabalho e a tarefa fica interrompida, como qualquer outra.

- MP3: recorte exato (quadros de 26 ms), sem recodificar.
- MP4: sem recodificar (o FFmpeg do MediaFlow não tem codificador H.264), o
  vídeo começa no quadro-chave anterior ao início; nunca falta o que foi pedido.
"""

import json
import os
import re
import subprocess
from dataclasses import dataclass
from math import ceil
from pathlib import Path

from mediaflow.exceptions import ErroDownload
from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha

# Tetos de segurança, com folga para discos e processadores lentos. Um FFmpeg
# parado de verdade é encerrado antes pelo supervisor (arquivos sem mudança).
LIMITE_SONDAGEM_S = 300
LIMITE_RECORTE_S = 6 * 3600

# Até 99:59:59, o máximo que os campos aceitam.
LIMITE_S = 360_000
# Diferença tolerada entre a duração anunciada (segundos inteiros) e a do arquivo.
TOLERANCIA_S = 1.0
# MP4: o recorte pode começar até este tanto antes (quadro-chave anterior).
FOLGA_VIDEO_S = 30.0
FOLGA_AUDIO_S = 0.5


@dataclass(frozen=True)
class Trecho:
    inicio: int
    fim: int

    def __post_init__(self):
        if (type(self.inicio) is not int or type(self.fim) is not int
                or not 0 <= self.inicio < self.fim <= LIMITE_S):
            raise ValueError("Trecho inválido.")

    @property
    def duracao(self) -> int:
        return self.fim - self.inicio

    @property
    def argumento(self) -> str:
        """Forma usada na linha de comando do worker: "150-540"."""
        return f"{self.inicio}-{self.fim}"

    @classmethod
    def do_argumento(cls, valor: str) -> "Trecho | None":
        if valor == "-":
            return None
        partes = re.fullmatch(r"([0-9]{1,6})-([0-9]{1,6})", valor)
        if partes is None:
            raise ValueError("Trecho inválido.")
        return cls(int(partes[1]), int(partes[2]))

    def sufixo(self) -> str:
        """"(2m30s–9m00s)": sem ":", proibido em nomes de arquivo no Windows."""
        return f"({_tempo_no_nome(self.inicio)}–{_tempo_no_nome(self.fim)})"

    def cobre_tudo(self, duracao: float) -> bool:
        return self.inicio == 0 and self.fim >= ceil(duracao)


def _tempo_no_nome(segundos: int) -> str:
    h, resto = divmod(segundos, 3600)
    m, s = divmod(resto, 60)
    return f"{h}h{m:02d}m{s:02d}s" if h else f"{segundos // 60}m{s:02d}s"


def relogio(segundos: float) -> str:
    total = int(round(segundos))
    h, resto = divmod(total, 3600)
    m, s = divmod(resto, 60)
    return f"{h}:{m:02d}:{s:02d}" if h else f"{m}:{s:02d}"


def trecho_do_registro(registro) -> Trecho | None:
    inicio, fim = getattr(registro, "trecho_inicio", None), getattr(registro, "trecho_fim", None)
    return Trecho(inicio, fim) if inicio is not None and fim is not None else None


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
    else:
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE)
    try:
        resposta = subprocess.run(
            ["ffmpeg", "-hide_banner", "-nostdin", "-loglevel", "error", "-n", *tempos, *mapas, str(saida)],
            capture_output=True, text=True, timeout=LIMITE_RECORTE_S,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
    except (OSError, subprocess.SubprocessError) as erro:
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE) from erro
    if resposta.returncode != 0 or not saida.is_file() or saida.stat().st_size == 0:
        sem_espaco = "no space left" in (resposta.stderr or "").lower()
        codigo = CodigoFalha.DISCO if sem_espaco else CodigoFalha.RECORTE
        raise ErroDownload(MENSAGENS[codigo], codigo=codigo)
    try:
        verificar(saida)
    except ErroDownload as erro:
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE) from erro
    if not confere(plano, duracao_real(saida), video=formato == "mp4"):
        raise ErroDownload(MENSAGENS[CodigoFalha.RECORTE], codigo=CodigoFalha.RECORTE)
    # O inteiro deixa de existir aqui: no lugar dele fica só o trecho conferido.
    os.replace(saida, arquivo)
