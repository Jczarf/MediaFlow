from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
import os
import shutil
import subprocess

import pytest
from fastapi.testclient import TestClient

from mediaflow.app import criar_app

# Sessão fixa nos testes; em uso real vem de <dados>/sessao.token.
TOKEN = "token-de-teste-0123456789abcdefghijklmnopqrstu"
AUTORIZACAO = {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture(autouse=True)
def _origem_local(origem_local):
    """Integração usa origem HTTP local; a recusa de hosts fora da CDN é testada em unit/."""


@pytest.fixture
def uma_por_vez(monkeypatch):
    """Um download de cada origem: para os testes que precisam de outro esperando na fila."""
    monkeypatch.setattr("mediaflow.services.execucao.esperas.LIMITE_POR_ORIGEM", 1)


def aceitar_termos(cliente):
    termos = cliente.get("/api/termos").json()
    resposta = cliente.post("/api/termos", json={
        "versao": termos["versao"], "sha256": termos["sha256"], "confirmado": True,
    })
    assert resposta.status_code == 204, resposta.text


@pytest.fixture
def client(tmp_path):
    with TestClient(criar_app(tmp_path, token=TOKEN), base_url="http://127.0.0.1:8000",
                    client=("127.0.0.1", 50000), headers={"X-MediaFlow": "1", **AUTORIZACAO}) as cliente:
        aceitar_termos(cliente)
        yield cliente


def gerar(*args):
    subprocess.run(
        ["ffmpeg", "-hide_banner", "-loglevel", "error", *args],
        check=True, timeout=20, capture_output=True,
    )


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


@pytest.fixture(scope="module")
def origem(tmp_path_factory):
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        pytest.skip("FFmpeg e FFprobe não disponíveis")
    pasta = tmp_path_factory.mktemp("media-sintetica")
    amostras = os.environ.get("MEDIAFLOW_AMOSTRAS")
    if amostras:
        # O FFmpeg do AppImage copia H.264. A matriz fornece amostras já codificadas.
        for nome in ("video.mp4", "audio.m4a", "combinado.mp4", "audio.webm"):
            shutil.copyfile(Path(amostras) / nome, pasta / nome)
    else:
        encoders = subprocess.check_output(["ffmpeg", "-hide_banner", "-encoders"], text=True)
        h264 = next((nome for nome in ("libx264", "libopenh264") if nome in encoders), None)
        if h264 is None or not all(e in encoders for e in ("libmp3lame", "aac", "opus")):
            pytest.skip("Encoders necessários para a mídia sintética ausentes")
        gerar("-f", "lavfi", "-i", "testsrc2=size=320x240:rate=15:duration=1",
              "-an", "-c:v", h264, "-pix_fmt", "yuv420p", str(pasta / "video.mp4"))
        gerar("-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100:duration=1",
              "-c:a", "aac", "-b:a", "128k", str(pasta / "audio.m4a"))
        gerar("-i", str(pasta / "video.mp4"), "-i", str(pasta / "audio.m4a"),
              "-c", "copy", str(pasta / "combinado.mp4"))
        gerar("-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=1",
              "-c:a", "opus", "-strict", "experimental", str(pasta / "audio.webm"))

    servidor = ThreadingHTTPServer(("127.0.0.1", 0), partial(Handler, directory=str(pasta)))
    thread = Thread(target=servidor.serve_forever, daemon=True)
    thread.start()
    base = f"http://127.0.0.1:{servidor.server_port}"

    # O catálogo HTTPS do YouTube é simulado; o transporte real é HTTP em loopback.
    audio = {
        "format_id": "140", "url": base + "/audio.m4a", "protocol": "https",
        "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2",
        "filesize": (pasta / "audio.m4a").stat().st_size, "abr": 128,
    }
    video = {
        "format_id": "133", "url": base + "/video.mp4", "protocol": "https",
        "ext": "mp4", "vcodec": "avc1.4D400C", "acodec": "none",
        "width": 320, "height": 240, "fps": 15,
        "filesize": (pasta / "video.mp4").stat().st_size,
    }
    combinado = {
        **video, "format_id": "18", "url": base + "/combinado.mp4",
        "acodec": "mp4a.40.2", "filesize": (pasta / "combinado.mp4").stat().st_size,
    }
    opus = {
        **audio, "format_id": "251", "url": base + "/audio.webm",
        "ext": "webm", "acodec": "opus", "filesize": (pasta / "audio.webm").stat().st_size,
    }
    try:
        yield {"separado": [audio, video], "combinado": [combinado], "opus": [opus]}
    finally:
        servidor.shutdown()
        servidor.server_close()
        thread.join()
