"""Capas das mídias, guardadas junto do histórico.

O endereço da miniatura expira em algumas origens e exige internet. A capa é
buscada uma vez, só nos domínios de imagem da própria origem, e fica em
<dados>/capas. Sem ela, um quadro do vídeo serve de capa. Nada aqui atrapalha
o uso: sem imagem, a interface mostra o ícone do tipo.
"""

import logging
import os
import re
import ssl
import subprocess
from http.client import HTTPException
from pathlib import Path
from tempfile import NamedTemporaryFile
from threading import BoundedSemaphore, Lock
from urllib.request import HTTPRedirectHandler, HTTPSHandler, Request, build_opener
from uuid import UUID

import certifi

from mediaflow.exceptions import URLInvalidaError
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado
from mediaflow.services.infraestrutura.privado import MODO_DIRETORIO
from mediaflow.services.motor.media import miniatura_da_origem
from mediaflow.services.motor.origens import Origem, identificar
from mediaflow.services.motor.rede import somente_internet

logger = logging.getLogger("mediaflow.capas")

TEMPO_LIMITE_S = 8
LIMITE_QUADRO_S = 20
TAMANHO_MAXIMO = 8 * 1024 * 1024
LARGURA_QUADRO = 960
BUSCAS_SIMULTANEAS = 4
_YOUTUBE = re.compile(r"https://i\.ytimg\.com/vi(?:_webp)?/([\w-]{11})/")
TIPOS = {"jpg": "image/jpeg", "png": "image/png", "webp": "image/webp"}


def tipo_da_imagem(dados: bytes) -> str | None:
    """Extensão pelo conteúdo, e não pelo que o servidor diz: só o que o navegador trata como imagem comum."""
    if dados.startswith(b"\xff\xd8\xff"):
        return "jpg"
    if dados.startswith(b"\x89PNG\r\n\x1a\n"):
        return "png"
    if dados[:4] == b"RIFF" and dados[8:12] == b"WEBP":
        return "webp"
    return None


class _RedirecionamentoRestrito(HTTPRedirectHandler):
    def __init__(self, origem: Origem) -> None:
        self._origem = origem

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if miniatura_da_origem(self._origem, newurl) is None:
            return None
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _baixar(origem: Origem, endereco: str) -> bytes | None:
    abridor = build_opener(
        HTTPSHandler(context=ssl.create_default_context(cafile=certifi.where())), _RedirecionamentoRestrito(origem),
    )
    try:
        with somente_internet(), abridor.open(Request(endereco, headers={"User-Agent": "Mozilla/5.0"}),
                                              timeout=TEMPO_LIMITE_S) as resposta:
            dados = resposta.read(TAMANHO_MAXIMO + 1)
    except (OSError, HTTPException, ValueError):
        return None
    return dados if len(dados) <= TAMANHO_MAXIMO and tipo_da_imagem(dados) else None


def buscar(origem: Origem, miniatura: object) -> bytes | None:
    """A imagem da publicação, ou a versão menor que o YouTube tem para todo vídeo."""
    endereco = miniatura_da_origem(origem, miniatura)
    if endereco is None:
        return None
    dados = _baixar(origem, endereco)
    video = _YOUTUBE.match(endereco)
    if dados is None and video:
        dados = _baixar(origem, f"https://i.ytimg.com/vi/{video[1]}/hqdefault.jpg")
    return dados


def _quadro(arquivo: Path, duracao: float | None) -> bytes | None:
    """Um quadro perto do começo do vídeo, depois da abertura preta comum."""
    instante = min(max((duracao or 0) * .1, 0), 20)
    try:
        saida = subprocess.run(
            ["ffmpeg", "-hide_banner", "-nostdin", "-loglevel", "error", "-ss", f"{instante:.2f}", "-i", str(arquivo),
             "-frames:v", "1", "-vf", f"scale='min({LARGURA_QUADRO},iw)':-2", "-f", "image2pipe", "-c:v", "mjpeg", "-"],
            capture_output=True, timeout=LIMITE_QUADRO_S, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
    except (OSError, subprocess.SubprocessError):
        return None
    return saida.stdout if saida.returncode == 0 and tipo_da_imagem(saida.stdout) == "jpg" else None


class Capas:
    def __init__(self, dados: Path) -> None:
        self._pasta = Path(dados) / "capas"
        self._vagas = BoundedSemaphore(BUSCAS_SIMULTANEAS)
        self._trava = Lock()
        self._em_busca: dict[UUID, Lock] = {}
        # Uma falha não se repete a cada visita: só na próxima vez que o programa abrir.
        self._sem_capa: set[UUID] = set()

    def guardada(self, tarefa: UUID) -> Path | None:
        for extensao in TIPOS:
            caminho = self._pasta / f"{tarefa.hex}.{extensao}"
            if caminho.is_file():
                return caminho
        return None

    def obter(self, registro) -> Path | None:
        """A capa guardada; na primeira vez, busca e guarda. Pedidos iguais ao mesmo tempo esperam um só."""
        tarefa = registro.tarefa.id
        if (pronta := self.guardada(tarefa)) or tarefa in self._sem_capa:
            return pronta
        with self._trava:
            trava = self._em_busca.setdefault(tarefa, Lock())
        with trava:
            if pronta := self.guardada(tarefa):
                return pronta
            if tarefa in self._sem_capa:
                return None
            with self._vagas:
                dados = self._procurar(registro)
            caminho = self._guardar(tarefa, dados) if dados else None
            if caminho is None:
                self._sem_capa.add(tarefa)
        with self._trava:
            self._em_busca.pop(tarefa, None)
        return caminho

    def _procurar(self, registro) -> bytes | None:
        try:
            origem = identificar(registro.tarefa.url).origem
        except URLInvalidaError:
            origem = None
        if origem and (dados := buscar(origem, registro.miniatura)):
            return dados
        if not registro.tarefa.formato_id.startswith("mp4-"):
            return None
        arquivo = arquivo_publicado(registro)
        return _quadro(arquivo, registro.duracao) if arquivo else None

    def _guardar(self, tarefa: UUID, dados: bytes) -> Path | None:
        destino = self._pasta / f"{tarefa.hex}.{tipo_da_imagem(dados)}"
        try:
            self._pasta.mkdir(mode=MODO_DIRETORIO, exist_ok=True)
            with NamedTemporaryFile(dir=self._pasta, prefix=".", delete=False) as temporario:
                temporario.write(dados)
            os.replace(temporario.name, destino)
        except OSError:
            logger.warning("Não foi possível guardar uma capa.")
            return None
        return destino

    def apagar(self, tarefas) -> None:
        for tarefa in tarefas:
            self._sem_capa.discard(tarefa)
            for extensao in TIPOS:
                try:
                    (self._pasta / f"{tarefa.hex}.{extensao}").unlink(missing_ok=True)
                except OSError:
                    logger.warning("Não foi possível apagar uma capa.")
