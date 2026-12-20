"""Transferência real pelo adaptador Android, com extração simulada e HTTPS local."""

import hashlib
import json
import shutil
import ssl
import subprocess
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from types import SimpleNamespace

import pytest
from yt_dlp import YoutubeDL

from test_motor import motor, formato, sem_sondagem


ORIGENS = [
    ("youtube", "https://www.youtube.com/watch?v=abcdefghijk", ["youtube", "youtube:tab", "youtubeytbe"]),
    ("instagram", "https://www.instagram.com/reel/MediaFlowTest/", ["instagram"]),
    ("tiktok", "https://www.tiktok.com/@teste/video/1234567890123456789", ["tiktok", r"vm\.tiktok"]),
    ("facebook", "https://www.facebook.com/watch/?v=123456789012345", ["facebook", "facebook:reel"]),
    ("twitter", "https://x.com/teste/status/1234567890123456789", ["twitter", "twitter:card"]),
]


@pytest.fixture(scope="module")
def origem_https(tmp_path_factory):
    if not shutil.which("openssl"):
        pytest.skip("Requer OpenSSL para o servidor HTTPS de teste")
    pasta = tmp_path_factory.mktemp("https-android")
    chave, certificado = pasta / "key.pem", pasta / "cert.pem"
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
                    "-subj", "/CN=127.0.0.1", "-keyout", str(chave), "-out", str(certificado)],
                   check=True, capture_output=True, timeout=15)
    dados = (Path(__file__).resolve().parents[1] / "app/src/androidTest/assets/sintetico.mp4").read_bytes()
    pedidos = []

    class Servidor(BaseHTTPRequestHandler):
        def do_GET(self):
            pedidos.append(self.path)
            self.send_response(200)
            self.send_header("Content-Type", "video/mp4")
            self.send_header("Content-Length", str(len(dados)))
            self.end_headers()
            self.wfile.write(dados if self.path == "/midia.mp4" else dados[:100])

        def log_message(self, *_):
            pass

    servidor = ThreadingHTTPServer(("127.0.0.1", 0), Servidor)
    contexto = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    contexto.load_cert_chain(certificado, chave)
    servidor.socket = contexto.wrap_socket(servidor.socket, server_side=True)
    thread = threading.Thread(target=servidor.serve_forever, daemon=True)
    thread.start()
    try:
        yield f"https://127.0.0.1:{servidor.server_port}", dados, pedidos
    finally:
        servidor.shutdown()
        servidor.server_close()
        thread.join(timeout=5)


def instalar_extracao(monkeypatch, origem, url, extratores, fluxo, destino=None):
    class ExtratorLocal(YoutubeDL):
        def __init__(self, opcoes):
            assert opcoes["allowed_extractors"] == extratores
            # Certificado e loopback exclusivos deste ensaio; nenhuma política de produção é alterada.
            super().__init__({**opcoes, "nocheckcertificate": True, "proxy": "", "retries": 0})

        def extract_info(self, endereco, download=True, **_):
            assert endereco == url and not download
            return {"title": "Sintético", "id": "abcdefghijk", "webpage_url": destino or url,
                    "duration": 3, "formats": [dict(fluxo)]}

    monkeypatch.setattr(motor, "YoutubeDL", ExtratorLocal)
    monkeypatch.setattr(motor, "_permitidos", {"127.0.0.1"})
    monkeypatch.setitem(motor.ORIGENS, origem, {**motor.ORIGENS[origem], "midia": ("127.0.0.1",)})
    monkeypatch.setattr(motor, "_CACHE", motor.OrderedDict())


@pytest.mark.parametrize("origem,url,extratores", ORIGENS)
@pytest.mark.parametrize("opcao", ["180", "mp3"])
def test_transferencia_real_por_origem(origem_https, monkeypatch, tmp_path, origem, url, extratores, opcao):
    base, dados, pedidos = origem_https
    fluxo = formato("avc", 320, 180, audio="mp4a.40.2", tamanho=len(dados), url=base + "/midia.mp4")
    instalar_extracao(monkeypatch, origem, url, extratores, fluxo)
    consulta = json.loads(motor.consultar(url, origem, "qjs", None))
    assert consulta["titulo"] == "Sintético" and consulta["sondar"] == []
    catalogo = json.loads(motor.catalogar(url, origem, "{}"))
    assert [o["id"] for o in catalogo["opcoes"]] == ["180", "mp3"] + (["m4a"] if origem == "tiktok" else [])
    progresso = []
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *d: progresso.append(d))
    saida = tmp_path / "trilha.mp4"
    antes = len(pedidos)
    resposta = json.loads(motor.baixar(url, origem, "qjs", None, opcao, sem_sondagem(),
                                       json.dumps([str(saida)]), observador))
    assert resposta.get("opcao") == opcao and resposta["trilhas"] == 1, resposta
    assert hashlib.sha256(saida.read_bytes()).digest() == hashlib.sha256(dados).digest()
    assert pedidos[antes:] == ["/midia.mp4"] and progresso


@pytest.mark.parametrize("origem,url,extratores", ORIGENS)
def test_transferencia_recusa_redirecionamento_de_origem(origem_https, monkeypatch, tmp_path, origem, url, extratores):
    base, dados, pedidos = origem_https
    fluxo = formato("avc", 320, 180, audio="aac", tamanho=len(dados), url=base + "/midia.mp4")
    instalar_extracao(monkeypatch, origem, url, extratores, fluxo, destino="https://example.invalid/video")
    antes = len(pedidos)
    saida = tmp_path / "trilha.mp4"
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    resposta = json.loads(motor.baixar(url, origem, "qjs", None, "180", sem_sondagem(),
                                       json.dumps([str(saida)]), observador))
    assert "fora da origem" in resposta["erro"] and not saida.exists() and len(pedidos) == antes


def test_transferencia_truncada_nao_e_sucesso(origem_https, monkeypatch, tmp_path):
    base, dados, _ = origem_https
    origem, url, extratores = ORIGENS[0]
    fluxo = formato("avc", 320, 180, audio="aac", tamanho=len(dados), url=base + "/truncada.mp4")
    instalar_extracao(monkeypatch, origem, url, extratores, fluxo)
    saida = tmp_path / "trilha.mp4"
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    resposta = json.loads(motor.baixar(url, origem, "qjs", None, "180", sem_sondagem(),
                                       json.dumps([str(saida)]), observador))
    assert "erro" in resposta and not saida.exists(), resposta


@pytest.mark.parametrize("origem,url,extratores", ORIGENS)
def test_transferencia_recusa_cdn_de_outra_origem(monkeypatch, tmp_path, origem, url, extratores):
    cdn = "https://video.twimg.com/teste.mp4" if origem != "twitter" else "https://rr1.googlevideo.com/teste.mp4"
    fluxo = formato("avc", 320, 180, audio="aac", tamanho=100, url=cdn)
    politica = motor.ORIGENS[origem]
    instalar_extracao(monkeypatch, origem, url, extratores, fluxo)
    monkeypatch.setitem(motor.ORIGENS, origem, politica)
    monkeypatch.setattr(motor, "_permitidos", set())
    saida = tmp_path / "trilha.mp4"
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    resposta = json.loads(motor.baixar(url, origem, "qjs", None, "180", sem_sondagem(),
                                       json.dumps([str(saida)]), observador))
    assert resposta.get("erro") == "A qualidade selecionada não está mais disponível."
    assert not saida.exists()
