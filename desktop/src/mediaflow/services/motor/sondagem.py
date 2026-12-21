"""Inspeção de fluxos progressivos que não declaram todos os codecs ou dimensões.

Facebook, Instagram e X entregam MP4 progressivos sem `vcodec`, `acodec` e,
às vezes, sem largura e altura. Na prática, uns são H.264 com AAC e outros são
VP9 (verificado em 29/11/2026). O Instagram também declara só o H.264 ou, no
Reel mudo, só a falta de áudio. A inspeção devolve codecs e dimensões reais,
que o catálogo usa como se a origem os tivesse declarado. A consulta e o
download fazem a mesma inspeção, para que o plano escolhido na consulta seja
reencontrado no download.

Os bytes são buscados pelo Python, sob o bloqueio de rede de `rede.py`: só o
começo do arquivo e a caixa `moov` (onde o MP4 descreve as trilhas), por
requisições com Range. Eles vão para um arquivo esparso do mesmo tamanho do
original, e o FFprobe lê esse arquivo local, sem acesso à rede. Assim o
FFprobe não precisa de TLS (o do pacote Linux não tem) e nenhuma conexão
escapa do bloqueio. Na consulta, o cancelamento é conferido antes de cada
leitura; o download inspeciona sem cancelamento.
"""

import json
import struct
import subprocess
import tempfile
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from functools import partial
from pathlib import Path
from urllib.error import URLError
from urllib.parse import urlsplit

from mediaflow.services.motor.formatos import (
    audio_omitido, codec_desconhecido, codec_h264, fluxo_elegivel, listar_planos_formatos, sem_audio_na_origem,
)
from mediaflow.services.motor.cancelamento import Cancelamento
from mediaflow.services.motor.rede import somente_internet

# Limites: inspeções por consulta, tempo de cada uma e bytes lidos. O começo
# do arquivo costuma conter a `moov` inteira (MP4 preparado para streaming);
# quando ela fica no fim, é buscada pelo deslocamento.
MAXIMO_INSPECOES = 4
TEMPO_INSPECAO_S = 12
INICIO_BYTES = 256 * 1024
MAXIMO_MOOV = 16 * 1024 * 1024
MAXIMO_CAIXAS = 16

# Cabeçalhos que o extrator manda junto com o fluxo (alguns servidores exigem).
_CABECALHOS_PERMITIDOS = {"user-agent", "referer", "origin", "accept", "accept-language"}


class _SoHttps(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, novo):
        if urlsplit(novo).scheme != "https":
            raise URLError("redirecionamento para fora do HTTPS")
        return super().redirect_request(req, fp, code, msg, headers, novo)


_abridor = urllib.request.build_opener(_SoHttps)


def _cabecalhos(formato: dict) -> dict:
    return {
        nome: valor for nome, valor in (formato.get("http_headers") or {}).items()
        if nome.lower() in _CABECALHOS_PERMITIDOS and isinstance(valor, str) and "\n" not in valor and "\r" not in valor
    }


def _trecho(url: str, cabecalhos: dict, inicio: int, tamanho: int, prazo: float,
            cancelamento: Cancelamento) -> tuple[bytes, int | None]:
    """Bytes [inicio, inicio + tamanho) e o tamanho total informado pelo servidor."""
    restante = prazo - time.monotonic()
    if restante <= 0:
        raise TimeoutError
    pedido = urllib.request.Request(url, headers={**cabecalhos, "Range": f"bytes={inicio}-{inicio + tamanho - 1}",
                                                   "Accept-Encoding": "identity"})
    with _abridor.open(pedido, timeout=cancelamento.limite(min(restante, TEMPO_INSPECAO_S))) as resposta:
        if resposta.status == 206:
            total = resposta.headers.get("Content-Range", "").rpartition("/")[2]
            return resposta.read(tamanho), int(total) if total.isdigit() else None
        if resposta.status == 200 and inicio == 0:
            # Sem suporte a Range: só o começo é lido; a conexão é fechada em seguida.
            return resposta.read(tamanho), None
    raise URLError("faixa não atendida")


def _copiar_cabecalho_mp4(url: str, cabecalhos: dict, destino: Path, cancelamento: Cancelamento | None = None) -> bool:
    """Grava em `destino` o começo do arquivo e a caixa `moov`, nas posições originais."""
    cancelamento = cancelamento or Cancelamento()
    prazo = time.monotonic() + TEMPO_INSPECAO_S
    inicio, total = _trecho(url, cabecalhos, 0, INICIO_BYTES, prazo, cancelamento)
    with destino.open("wb") as saida:
        saida.write(inicio)
        posicao = 0
        for _ in range(MAXIMO_CAIXAS):
            if posicao + 8 <= len(inicio):
                cabeca = inicio[posicao:posicao + 16]
            elif total is not None and posicao + 8 <= total:
                cabeca, _ = _trecho(url, cabecalhos, posicao, 16, prazo, cancelamento)
            else:
                return False
            tamanho, tipo = struct.unpack(">I4s", cabeca[:8])
            if tamanho == 1 and len(cabeca) >= 16:
                tamanho = struct.unpack(">Q", cabeca[8:16])[0]
            elif tamanho == 0:
                tamanho = (total or len(inicio)) - posicao
            if tamanho < 8:
                return False
            if tipo == b"moov":
                if posicao + tamanho > len(inicio):
                    if tamanho > MAXIMO_MOOV or total is None:
                        return False
                    caixa, _ = _trecho(url, cabecalhos, posicao, tamanho, prazo, cancelamento)
                    saida.seek(posicao)
                    saida.write(caixa)
                if total:
                    saida.truncate(total)
                return True
            posicao += tamanho
    return False


def inspecionar(formato: dict, cancelamento: Cancelamento | None = None) -> dict | None:
    """Codecs e dimensões reais do fluxo, ou None se não foi possível ler. Cancelada, levanta ConsultaCancelada."""
    cancelamento = cancelamento or Cancelamento()
    url = formato.get("url")
    if not isinstance(url, str) or urlsplit(url).scheme != "https":
        return None
    with tempfile.TemporaryDirectory(prefix="mediaflow-inspecao-") as pasta:
        local = Path(pasta) / "cabecalho.mp4"
        try:
            with somente_internet():
                if not _copiar_cabecalho_mp4(url, _cabecalhos(formato), local, cancelamento=cancelamento):
                    return None
            cancelamento.conferir()
            return sondar_local(local)
        except (OSError, ValueError, struct.error):
            return None


def sondar_local(arquivo: Path) -> dict | None:
    """Codecs e dimensões lidos pelo FFprobe num arquivo local (sem rede)."""
    try:
        resposta = subprocess.run(
            ["ffprobe", "-v", "error", "-protocol_whitelist", "file",
             "-show_entries", "stream=codec_type,codec_name,width,height", "-of", "json", str(arquivo)],
            capture_output=True, text=True, timeout=TEMPO_INSPECAO_S,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        fluxos = json.loads(resposta.stdout or "{}").get("streams", [])
    except (OSError, subprocess.SubprocessError, ValueError):
        return None
    videos = [f for f in fluxos if f.get("codec_type") == "video"]
    audios = [f for f in fluxos if f.get("codec_type") == "audio"]
    if not videos and not audios:
        return None
    video = videos[0] if videos else {}
    return {
        "vcodec": video.get("codec_name") or "none" if videos else "none",
        "acodec": audios[0].get("codec_name") or "none" if audios else "none",
        "width": video.get("width") if type(video.get("width")) is int else None,
        "height": video.get("height") if type(video.get("height")) is int else None,
    }


def _para_inspecionar(formatos: list[dict], hosts_midia: tuple[str, ...], audio_separado: bool) -> list[dict]:
    """MP4 elegíveis a que falta um codec necessário para montar o catálogo.

    O H.264 sem informação de áudio é dispensado se a mesma qualidade já está
    confirmada. O vídeo sem áudio e sem codec só é lido numa publicação muda.
    """
    mp4s = [f for f in formatos if f.get("ext") == "mp4" and fluxo_elegivel(f, hosts_midia)]
    mudo = sem_audio_na_origem(formatos) and not any(map(codec_h264, formatos))
    confirmadas = set()
    if any(map(audio_omitido, mp4s)):
        planos = listar_planos_formatos({"formats": formatos}, hosts_midia, audio_separado, alternativos=False)
        confirmadas = {p.opcao.qualidade for p in planos if p.opcao.formato == "mp4" and p.opcao.codecs_confirmados}
    return [
        f for f in mp4s
        if codec_desconhecido(f)
        or (audio_omitido(f) and min(f.get("width") or 0, f.get("height") or 0) not in confirmadas)
        or (mudo and f.get("vcodec") in (None, ""))
    ]


def completar_formatos(formatos: list, hosts_midia: tuple[str, ...], audio_separado: bool = True,
                       cancelamento: Cancelamento | None = None) -> list:
    """Devolve a lista com os progressivos de codec incompleto já inspecionados.

    Só fluxos elegíveis (HTTPS, sem DRM, da CDN da origem) são inspecionados.
    Os maiores primeiro, até MAXIMO_INSPECOES. Um fluxo cuja inspeção falha
    continua como estava.
    """
    if not isinstance(formatos, list):
        return formatos
    candidatos = _para_inspecionar([f for f in formatos if isinstance(f, dict)], hosts_midia, audio_separado)
    candidatos.sort(key=lambda f: (f.get("tbr") or 0, f.get("height") or 0), reverse=True)
    candidatos = candidatos[:MAXIMO_INSPECOES]
    if not candidatos:
        return formatos
    with ThreadPoolExecutor(max_workers=len(candidatos)) as executor:
        resultados = dict(zip((id(f) for f in candidatos), executor.map(partial(inspecionar, cancelamento=cancelamento), candidatos)))
    completos = []
    for formato in formatos:
        real = resultados.get(id(formato)) if isinstance(formato, dict) else None
        if real:
            formato = {**formato, **{k: v for k, v in real.items() if v is not None}}
        completos.append(formato)
    return completos
