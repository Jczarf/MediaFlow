"""Legendas dos vídeos baixados, em <dados>/legendas: um arquivo por idioma, que sai junto com a mídia."""

import logging
import os
import re
from pathlib import Path
from tempfile import NamedTemporaryFile
from uuid import UUID

from mediaflow.services.infraestrutura.privado import MODO_DIRETORIO, caminho_redirecionado
from mediaflow.services.motor.legendas import IDIOMA, TAMANHO_MAXIMO, legenda_valida

logger = logging.getLogger("mediaflow.legendas")


class Legendas:
    def __init__(self, dados: Path) -> None:
        self._pasta = Path(dados) / "legendas"

    def guardar(self, tarefa: UUID, origem: Path) -> None:
        """Traz da área de trabalho o que o download deixou. Sem legenda, o vídeo continua valendo."""
        for arquivo in sorted(origem.glob("legenda.*.vtt")):
            idioma = arquivo.name.removeprefix("legenda.").removesuffix(".vtt")
            try:
                if not re.fullmatch(IDIOMA, idioma) or caminho_redirecionado(arquivo) or not arquivo.is_file():
                    continue
                with arquivo.open("rb") as entrada:
                    dados = entrada.read(TAMANHO_MAXIMO + 1)
                if legenda_valida(dados):
                    self._gravar(self._pasta / f"{tarefa.hex}.{idioma}.vtt", dados)
            except OSError:
                logger.warning("Tarefa %s: não foi possível guardar uma legenda.", tarefa)

    def _gravar(self, destino: Path, dados: bytes) -> None:
        self._pasta.mkdir(mode=MODO_DIRETORIO, exist_ok=True)
        with NamedTemporaryFile(dir=self._pasta, prefix=".", delete=False) as temporario:
            caminho = Path(temporario.name)
            try:
                temporario.write(dados)
                temporario.flush()
            except OSError:
                temporario.close()
                caminho.unlink(missing_ok=True)
                raise
        os.replace(caminho, destino)

    def idiomas(self, tarefa: UUID) -> list[str]:
        """Português primeiro."""
        nomes = (a.name.removeprefix(f"{tarefa.hex}.").removesuffix(".vtt") for a in self._pasta.glob(f"{tarefa.hex}.*.vtt"))
        return sorted((n for n in nomes if re.fullmatch(IDIOMA, n)), key=lambda n: (not n.lower().startswith("pt"), n))

    def arquivo(self, tarefa: UUID, idioma: str) -> Path | None:
        return self._pasta / f"{tarefa.hex}.{idioma}.vtt" if idioma in self.idiomas(tarefa) else None

    def apagar(self, tarefas) -> None:
        for tarefa in tarefas:
            for idioma in self.idiomas(tarefa):
                try:
                    (self._pasta / f"{tarefa.hex}.{idioma}.vtt").unlink(missing_ok=True)
                except OSError:
                    logger.warning("Não foi possível apagar uma legenda.")
