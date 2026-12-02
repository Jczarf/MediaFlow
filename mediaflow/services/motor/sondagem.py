"""Inspeção de fluxos progressivos que não declaram codecs nem dimensões.

Facebook, Instagram e X entregam MP4 progressivos sem `vcodec`, `acodec` e,
às vezes, sem largura e altura. Na prática, uns são H.264 com AAC e outros são
VP9 (verificado em 29/11/2026). A inspeção devolve codecs e dimensões reais,
que o catálogo usa como se a origem os tivesse declarado. A consulta e o
download fazem a mesma inspeção, para que o plano escolhido na consulta seja
reencontrado no download.

Os bytes são buscados pelo Python, sob o bloqueio de rede de `rede.py`: só o
começo do arquivo e a caixa `moov` (onde o MP4 descreve as trilhas), por
requisições com Range. Eles vão para um arquivo esparso do mesmo tamanho do
original, e o FFprobe lê esse arquivo local, sem acesso à rede. Assim o
FFprobe não precisa de TLS (o do pacote Linux não tem) e nenhuma conexão
escapa do bloqueio.
"""

import json
import struct
import subprocess
import tempfile
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.error import URLError
from urllib.parse import urlsplit

from mediaflow.services.motor.formatos import codec_desconhecido, fluxo_elegivel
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


def _trecho(url: str, cabecalhos: dict, inicio: int, tamanho: int, prazo: float) -> tuple[bytes, int | None]:
    """Bytes [inicio, inicio + tamanho) e o tamanho total informado pelo servidor."""
    restante = prazo - time.monotonic()
    if restante <= 0:
        raise TimeoutError
    pedido = urllib.request.Request(url, headers={**cabecalhos, "Range": f"bytes={inicio}-{inicio + tamanho - 1}",
                                                   "Accept-Encoding": "identity"})
    with _abridor.open(pedido, timeout=min(restante, TEMPO_INSPECAO_S)) as resposta:
        if resposta.status == 206:
            total = resposta.headers.get("Content-Range", "").rpartition("/")[2]
            return resposta.read(tamanho), int(total) if total.isdigit() else None
        if resposta.status == 200 and inicio == 0:
            # Sem suporte a Range: só o começo é lido; a conexão é fechada em seguida.
            return resposta.read(tamanho), None
    raise URLError("faixa não atendida")


def _copiar_cabecalho_mp4(url: str, cabecalhos: dict, destino: Path) -> bool:
    """Grava em `destino` o começo do arquivo e a caixa `moov`, nas posições originais."""
    prazo = time.monotonic() + TEMPO_INSPECAO_S
    inicio, total = _trecho(url, cabecalhos, 0, INICIO_BYTES, prazo)
    with destino.open("wb") as saida:
        saida.write(inicio)
        posicao = 0
        for _ in range(MAXIMO_CAIXAS):
            if posicao + 8 <= len(inicio):
                cabeca = inicio[posicao:posicao + 16]
            elif total is not None and posicao + 8 <= total:
                cabeca, _ = _trecho(url, cabecalhos, posicao, 16, prazo)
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
                    caixa, _ = _trecho(url, cabecalhos, posicao, tamanho, prazo)
                    saida.seek(posicao)
                    saida.write(caixa)
                if total:
                    saida.truncate(total)
                return True
            posicao += tamanho
    return False


def inspecionar(formato: dict) -> dict | None:
    """Codecs e dimensões reais do fluxo, ou None se não foi possível ler."""
    url = formato.get("url")
    if not isinstance(url, str) or urlsplit(url).scheme != "https":
        return None
    with tempfile.TemporaryDirectory(prefix="mediaflow-inspecao-") as pasta:
        local = Path(pasta) / "cabecalho.mp4"
        try:
            with somente_internet():
                if not _copiar_cabecalho_mp4(url, _cabecalhos(formato), local):
                    return None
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


def completar_formatos(formatos: list, hosts_midia: tuple[str, ...]) -> list:
    """Devolve a lista com os progressivos sem codec declarado já inspecionados.

    Só fluxos elegíveis (HTTPS, sem DRM, da CDN da origem) são inspecionados.
    Os maiores primeiro, até MAXIMO_INSPECOES. Um fluxo cuja inspeção falha
    continua como estava (sem codec declarado).
    """
    if not isinstance(formatos, list):
        return formatos
    candidatos = [
        f for f in formatos
        if isinstance(f, dict) and fluxo_elegivel(f, hosts_midia) and codec_desconhecido(f) and f.get("ext") == "mp4"
    ]
    candidatos.sort(key=lambda f: (f.get("tbr") or 0, f.get("height") or 0), reverse=True)
    candidatos = candidatos[:MAXIMO_INSPECOES]
    if not candidatos:
        return formatos
    with ThreadPoolExecutor(max_workers=len(candidatos)) as executor:
        resultados = dict(zip((id(f) for f in candidatos), executor.map(inspecionar, candidatos)))
    completos = []
    for formato in formatos:
        real = resultados.get(id(formato)) if isinstance(formato, dict) else None
        if real:
            formato = {**formato, **{k: v for k, v in real.items() if v is not None}}
        completos.append(formato)
    return completos
