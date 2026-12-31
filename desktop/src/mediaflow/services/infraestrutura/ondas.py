"""Desenho do som das músicas baixadas: o volume de cada pedaço, medido uma vez pelo FFmpeg.

Fica em <dados>/ondas. Sem ele, a interface mostra a barra de tempo comum.
"""

import json
import logging
import os
import re
import subprocess
from pathlib import Path
from tempfile import NamedTemporaryFile
from threading import BoundedSemaphore, Lock
from uuid import UUID

from mediaflow.domain.tarefas import trecho_do_registro
from mediaflow.exceptions import ErroDownload
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado
from mediaflow.services.infraestrutura.privado import MODO_DIRETORIO
from mediaflow.services.motor.recorte import duracao_real

logger = logging.getLogger("mediaflow.ondas")

PEDACOS = 84
TAXA = 8000
LIMITE_S = 120
MEDICOES_SIMULTANEAS = 2
_RMS = re.compile(rb"RMS_level=(-?[0-9.]+|-?inf)")


def _medir(arquivo: Path, duracao: float) -> list[int] | None:
    amostras = max(1, round(duracao * TAXA / PEDACOS))
    filtro = (f"aresample={TAXA},aformat=channel_layouts=mono,asetnsamples=n={amostras}:p=0,"
              "astats=metadata=1:reset=1,ametadata=mode=print:key=lavfi.astats.Overall.RMS_level:file=-")
    try:
        saida = subprocess.run(
            ["ffmpeg", "-hide_banner", "-nostdin", "-loglevel", "error", "-i", str(arquivo), "-vn", "-af", filtro,
             "-f", "null", "-"],
            capture_output=True, timeout=LIMITE_S, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
    except (OSError, subprocess.SubprocessError):
        return None
    if saida.returncode != 0:
        return None
    volumes = [0.0 if valor.endswith(b"inf") else 10 ** (float(valor) / 20) for valor in _RMS.findall(saida.stdout)]
    maior = max(volumes, default=0)
    if maior <= 0:
        return None
    return [round(v / maior * 100) for v in volumes[:PEDACOS]]


def _duracao_do_arquivo(arquivo: Path) -> float | None:
    try:
        return duracao_real(arquivo)
    except ErroDownload:
        return None


class Ondas:
    def __init__(self, dados: Path) -> None:
        self._pasta = Path(dados) / "ondas"
        self._vagas = BoundedSemaphore(MEDICOES_SIMULTANEAS)
        self._trava = Lock()
        self._em_medicao: dict[UUID, Lock] = {}
        # Uma falha não se repete a cada visita: só na próxima vez que o programa abrir.
        self._sem_onda: set[UUID] = set()

    def _guardada(self, tarefa: UUID) -> list[int] | None:
        try:
            return json.loads((self._pasta / f"{tarefa.hex}.json").read_text(encoding="ascii"))
        except (OSError, ValueError):
            return None

    def obter(self, registro) -> list[int] | None:
        """Picos de 0 a 100, na ordem do tempo. Pedidos iguais ao mesmo tempo esperam um só."""
        tarefa = registro.tarefa.id
        if (pronta := self._guardada(tarefa)) or tarefa in self._sem_onda:
            return pronta
        with self._trava:
            trava = self._em_medicao.setdefault(tarefa, Lock())
        with trava:
            if (pronta := self._guardada(tarefa)) or tarefa in self._sem_onda:
                return pronta
            arquivo = arquivo_publicado(registro)
            trecho = trecho_do_registro(registro)
            duracao = trecho.fim - trecho.inicio if trecho else registro.duracao
            picos = None
            if arquivo:
                with self._vagas:
                    # Registros antigos podem não ter a duração: o arquivo responde.
                    duracao = duracao or _duracao_do_arquivo(arquivo)
                    picos = _medir(arquivo, duracao) if duracao else None
            if picos is None:
                self._sem_onda.add(tarefa)
            else:
                self._guardar(tarefa, picos)
        with self._trava:
            self._em_medicao.pop(tarefa, None)
        return picos

    def _guardar(self, tarefa: UUID, picos: list[int]) -> None:
        try:
            self._pasta.mkdir(mode=MODO_DIRETORIO, exist_ok=True)
            with NamedTemporaryFile("w", dir=self._pasta, prefix=".", delete=False, encoding="ascii") as temporario:
                json.dump(picos, temporario)
            os.replace(temporario.name, self._pasta / f"{tarefa.hex}.json")
        except OSError:
            logger.warning("Não foi possível guardar o desenho do som.")

    def apagar(self, tarefas) -> None:
        for tarefa in tarefas:
            self._sem_onda.discard(tarefa)
            try:
                (self._pasta / f"{tarefa.hex}.json").unlink(missing_ok=True)
            except OSError:
                logger.warning("Não foi possível apagar o desenho do som.")
