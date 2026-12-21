"""Consulta e download por origem com FFmpeg real, sobre publicações sintéticas em loopback."""

import shutil
import subprocess
from array import array
from dataclasses import replace
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from unittest.mock import patch
from urllib.parse import urlsplit

import pytest
from yt_dlp import YoutubeDL

from mediaflow.exceptions import FormatoIndisponivel
from mediaflow.services.motor import sondagem
from mediaflow.services.motor.download import executar_download
from mediaflow.services.motor.media import extrair_metadados
from mediaflow.services.motor.origens import ORIGENS, identificar

FALA_HZ, MUSICA_HZ = 440, 1500
TIKTOK = "https://www.tiktok.com/@teste/video/1234567890123456789"
INSTAGRAM = "https://www.instagram.com/reel/MediaFlowTest/"


def gerar(*args):
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", *args], check=True, timeout=60, capture_output=True)


def frequencia(arquivo):
    """Frequência do tom, em Hz, pelas passagens por zero do meio segundo central."""
    pcm = array("h", subprocess.check_output(
        ["ffmpeg", "-v", "error", "-ss", "0.5", "-t", "0.5", "-i", str(arquivo),
         "-ac", "1", "-ar", "16000", "-f", "s16le", "-"], timeout=20))
    return sum((a < 0) != (b < 0) for a, b in zip(pcm, pcm[1:])) / 2 / (len(pcm) / 16000)


def codecs(arquivo):
    return subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "stream=codec_name",
                                    "-of", "csv=p=0", str(arquivo)], text=True, timeout=20).split()


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


@pytest.fixture(scope="module")
def servidor(tmp_path_factory):
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        pytest.skip("FFmpeg e FFprobe não disponíveis")
    encoders = subprocess.check_output(["ffmpeg", "-hide_banner", "-encoders"], text=True)
    h264 = next((nome for nome in ("libx264", "libopenh264") if nome in encoders), None)
    if h264 is None or not all(e in encoders for e in ("libmp3lame", "aac")):
        pytest.skip("Encoders necessários para a mídia sintética ausentes")
    pasta = tmp_path_factory.mktemp("publicacoes")
    gerar("-f", "lavfi", "-i", "testsrc2=size=240x320:rate=15:duration=2", "-an", "-c:v", h264,
          "-pix_fmt", "yuv420p", str(pasta / "mudo.mp4"))
    for nome, tom in (("fala", FALA_HZ), ("musica", MUSICA_HZ)):
        gerar("-f", "lavfi", "-i", f"sine=frequency={tom}:sample_rate=44100:duration=2", "-c:a", "aac", str(pasta / f"{nome}.m4a"))
    gerar("-i", str(pasta / "mudo.mp4"), "-i", str(pasta / "fala.m4a"), "-c", "copy", str(pasta / "video.mp4"))
    httpd = ThreadingHTTPServer(("127.0.0.1", 0), partial(Handler, directory=str(pasta)))
    thread = Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    try:
        yield f"http://127.0.0.1:{httpd.server_port}"
    finally:
        httpd.shutdown()
        httpd.server_close()
        thread.join()


@pytest.fixture
def publicar(servidor, monkeypatch):
    """Publica os formatos dados e devolve as funções de consulta e de download."""
    # A mídia sintética é HTTP; a exigência de HTTPS da inspeção é testada em unit/.
    monkeypatch.setattr(sondagem, "urlsplit", lambda url: urlsplit(url)._replace(scheme="https"))
    for nome in ("tiktok", "instagram"):
        origem = ORIGENS[nome]
        monkeypatch.setitem(ORIGENS, nome, replace(origem, hosts_midia=origem.hosts_midia + ("127.0.0.1",)))

    def montar(url, *formatos):
        class MotorLocal(YoutubeDL):
            def extract_info(self, url, download=True, **kwargs):
                return self.process_ie_result({
                    "_type": "video", "id": identificar(url).id_externo, "title": "Teste sintetico", "duration": 2,
                    "extractor": "teste", "extractor_key": "Teste", "webpage_url": url, "original_url": url,
                    "formats": [{"protocol": "https", **f, "url": f"{servidor}/{f['url']}"} for f in formatos],
                }, download=download)

        def consultar():
            with patch("mediaflow.services.motor.media.YoutubeDL", MotorLocal):
                return [(f["id"], f["tipo"], f["codecs_confirmados"]) for f in extrair_metadados(url)["formatos"]]

        def baixar(formato, destino):
            with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal):
                return executar_download(url, formato, destino).arquivo

        return consultar, baixar
    return montar


def fluxo(url, **campos):
    return {"format_id": url.partition(".")[0], "url": url, "ext": "mp4", "width": 240, "height": 320, **campos}


M4A = ("m4a-original", "audio", True)
MUSICA = {"format_id": "audio", "url": "musica.m4a", "ext": "m4a", "vcodec": "none", "acodec": "aac"}


def test_audio_do_tiktok_e_o_do_video(publicar, tmp_path):
    consultar, baixar = publicar(TIKTOK, MUSICA, fluxo("video.mp4", vcodec="h264", acodec="aac"))
    assert consultar() == [("mp4-240", "video_audio", True), ("mp3-320", "audio", True), M4A]
    for formato in ("mp3-320", "mp4-240", "m4a-original"):
        assert frequencia(baixar(formato, tmp_path)) == pytest.approx(FALA_HZ, abs=20)


def test_tiktok_mudo_nao_recebe_a_musica(publicar, tmp_path):
    consultar, baixar = publicar(TIKTOK, MUSICA, fluxo("mudo.mp4", vcodec="h264", acodec="none"))
    assert consultar() == [("mp4-240", "video", True)]
    assert codecs(baixar("mp4-240", tmp_path)) == ["h264"]
    with pytest.raises(FormatoIndisponivel):
        baixar("mp3-320", tmp_path)


def test_tiktok_so_com_musica_nao_oferece_formato(publicar, tmp_path):
    consultar, baixar = publicar(TIKTOK, MUSICA)
    assert consultar() == []
    with pytest.raises(FormatoIndisponivel):
        baixar("mp3-320", tmp_path)
    assert list(tmp_path.iterdir()) == []


def test_instagram_com_audio_omitido(publicar, tmp_path):
    consultar, baixar = publicar(INSTAGRAM, fluxo("video.mp4", vcodec="avc1.64001F"))
    assert consultar() == [("mp4-240", "video_audio", True), ("mp3-320", "audio", True), M4A]
    assert codecs(baixar("mp4-240", tmp_path)) == ["h264", "aac"]
    assert frequencia(baixar("mp3-320", tmp_path)) == pytest.approx(FALA_HZ, abs=20)


@pytest.mark.parametrize("declarado", [{"vcodec": "avc1.64001F"}, {"acodec": "none"}, {}])
def test_reel_mudo_do_instagram(publicar, tmp_path, declarado):
    consultar, baixar = publicar(INSTAGRAM, fluxo("mudo.mp4", **declarado))
    assert consultar() == [("mp4-240", "video", True)]
    assert codecs(baixar("mp4-240", tmp_path)) == ["h264"]


def test_video_lido_como_mudo_e_combinado_com_o_audio_da_publicacao(publicar, tmp_path):
    audio = {"format_id": "a", "url": "fala.m4a", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2"}
    consultar, baixar = publicar(INSTAGRAM, audio, fluxo("mudo.mp4", vcodec="avc1.64001F"))
    assert consultar() == [("mp4-240", "video_audio", True), ("mp3-320", "audio", True), M4A]
    arquivo = baixar("mp4-240", tmp_path)
    assert codecs(arquivo) == ["h264", "aac"]
    assert frequencia(arquivo) == pytest.approx(FALA_HZ, abs=20)
