"""Trecho com downloader e FFmpeg reais, sobre mídia sintética de 20 s, sem depender do YouTube."""

import json
import shutil
import subprocess
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from unittest.mock import patch

import pytest
from yt_dlp import YoutubeDL

from mediaflow.exceptions import ErroDownload
from mediaflow.services.motor.download import executar_download
from mediaflow.services.motor.falhas import CodigoFalha
from mediaflow.services.motor.recorte import Trecho


def gerar(*args):
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", *args], check=True, timeout=60, capture_output=True)


def duracao(arquivo):
    saida = subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", str(arquivo)], text=True)
    return float(json.loads(saida)["format"]["duration"])


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


@pytest.fixture(scope="module")
def origem(tmp_path_factory):
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        pytest.skip("FFmpeg e FFprobe não disponíveis")
    encoders = subprocess.check_output(["ffmpeg", "-hide_banner", "-encoders"], text=True)
    h264 = next((nome for nome in ("libx264", "libopenh264") if nome in encoders), None)
    if h264 is None or not all(e in encoders for e in ("libmp3lame", "aac")):
        pytest.skip("Encoders necessários para a mídia sintética ausentes")
    pasta = tmp_path_factory.mktemp("trecho-sintetico")
    # 20 s, quadro-chave a cada 2 s (48 quadros a 24 fps): a precisão do recorte é mensurável.
    gerar("-f", "lavfi", "-i", "testsrc2=size=320x240:rate=24:duration=20", "-an", "-c:v", h264,
          "-g", "48", "-keyint_min", "48", "-pix_fmt", "yuv420p", str(pasta / "video.mp4"))
    gerar("-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100:duration=20",
          "-c:a", "aac", "-b:a", "96k", str(pasta / "audio.m4a"))
    gerar("-i", str(pasta / "video.mp4"), "-i", str(pasta / "audio.m4a"), "-c", "copy", str(pasta / "combinado.mp4"))
    servidor = ThreadingHTTPServer(("127.0.0.1", 0), partial(Handler, directory=str(pasta)))
    thread = Thread(target=servidor.serve_forever, daemon=True)
    thread.start()
    base = f"http://127.0.0.1:{servidor.server_port}"
    combinado = {
        "format_id": "18", "url": base + "/combinado.mp4", "protocol": "https", "ext": "mp4",
        "vcodec": "avc1.4D400C", "acodec": "mp4a.40.2", "width": 320, "height": 240, "fps": 24,
        "filesize": (pasta / "combinado.mp4").stat().st_size,
    }
    try:
        yield [combinado]
    finally:
        servidor.shutdown()
        servidor.server_close()
        thread.join()


def baixar(origem, formato, destino, trecho, anunciada=20):
    class MotorLocal(YoutubeDL):
        def extract_info(self, url, download=True, **kwargs):
            return self.process_ie_result({
                "_type": "video", "id": "jNQXAC9IVRw", "title": "Teste sintetico", "duration": anunciada,
                "extractor": "youtube", "extractor_key": "Youtube", "webpage_url": url, "original_url": url,
                "formats": [dict(f) for f in origem],
            }, download=download)

    with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal):
        return executar_download("https://youtu.be/jNQXAC9IVRw", formato, destino, trecho=trecho)


def test_mp3_recorta_no_segundo_exato_e_so_o_trecho_fica(origem, tmp_path):
    resultado = baixar(origem, "mp3-320", tmp_path, Trecho(5, 12))
    assert duracao(resultado.arquivo) == pytest.approx(7.0, abs=0.1)
    assert resultado.tamanho_bytes == resultado.arquivo.stat().st_size
    # Só o trecho existe: o inteiro e a pasta temporária sumiram.
    assert sorted(p.name for p in tmp_path.rglob("*") if p.is_file()) == ["media.mp3"]


def test_mp4_recorta_do_quadro_chave_anterior_sem_faltar_nada(origem, tmp_path):
    resultado = baixar(origem, "mp4-240", tmp_path, Trecho(5, 13))
    # Início em 5 s: o quadro-chave anterior é o de 4 s; os 8 s pedidos vêm inteiros.
    assert 8.0 <= duracao(resultado.arquivo) <= 10.5
    assert sorted(p.name for p in tmp_path.rglob("*") if p.is_file()) == ["media.mp4"]


def test_trecho_alem_da_midia_real_falha_e_nao_deixa_nada(origem, tmp_path):
    # A origem anunciou 40 s, mas o arquivo tem 20 s.
    with pytest.raises(ErroDownload) as erro:
        baixar(origem, "mp3-320", tmp_path, Trecho(25, 30), anunciada=40)
    assert erro.value.codigo == CodigoFalha.TRECHO
    assert not any(p.is_file() for p in tmp_path.rglob("*"))
