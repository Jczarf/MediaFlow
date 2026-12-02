"""Inspeção de progressivos sem codec declarado (Facebook, Instagram, X)."""

import json
import re
import shutil
import subprocess
import threading
import urllib.error
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest.mock import patch

import pytest

from mediaflow.services.motor import rede, sondagem
from mediaflow.services.motor.formatos import listar_planos_formatos
from mediaflow.services.motor.sondagem import MAXIMO_INSPECOES, completar_formatos, inspecionar

CDN = ("fbcdn.net",)


def progressivo(fid, tbr=100, **extras):
    return {"format_id": fid, "ext": "mp4", "protocol": "https", "tbr": tbr,
            "url": f"https://video.fna.fbcdn.net/{fid}.mp4", **extras}


def resposta(*fluxos):
    return subprocess.CompletedProcess([], 0, stdout=json.dumps({"streams": list(fluxos)}), stderr="")


@pytest.fixture
def busca_simulada(monkeypatch):
    """Sem rede: a "cópia do cabeçalho" grava o nome do fluxo no arquivo local."""
    pedidos = []

    def copiar(url, cabecalhos, destino):
        pedidos.append((url, cabecalhos))
        destino.write_text(url.rsplit("/", 1)[1][:-4])
        return True

    monkeypatch.setattr(sondagem, "_copiar_cabecalho_mp4", copiar)
    return pedidos


def test_progressivo_h264_vira_mp4_e_vp9_nao(busca_simulada):
    # Caso real do Facebook (29/11/2026): sd é H.264 400×224, hd é VP9 1280×720.
    sd, hd = progressivo("sd", 300), progressivo("hd", 1500)
    reais = {
        "sd": resposta({"codec_type": "video", "codec_name": "h264", "width": 400, "height": 224},
                       {"codec_type": "audio", "codec_name": "aac"}),
        "hd": resposta({"codec_type": "video", "codec_name": "vp9", "width": 1280, "height": 720},
                       {"codec_type": "audio", "codec_name": "aac"}),
    }
    with patch("mediaflow.services.motor.sondagem.subprocess.run",
               side_effect=lambda cmd, **_: reais[Path(cmd[-1]).read_text()]):
        formatos = completar_formatos([sd, hd], CDN)
    planos = listar_planos_formatos({"formats": formatos}, CDN)
    mp4 = [p for p in planos if p.opcao.formato == "mp4"]
    assert [(p.opcao.id, p.ids_origem, p.opcao.codecs_confirmados) for p in mp4] == [("mp4-224", ("sd",), True)]


def test_inspecao_falha_deixa_o_fluxo_como_estava(busca_simulada):
    original = progressivo("1")
    with patch("mediaflow.services.motor.sondagem.subprocess.run", side_effect=subprocess.TimeoutExpired("ffprobe", 12)):
        assert completar_formatos([original], CDN) == [original]


def test_so_fluxos_da_cdn_e_https_sao_inspecionados(busca_simulada):
    fora = {**progressivo("x"), "url": "https://127.0.0.1/x.mp4"}
    declarado = progressivo("d", vcodec="avc1.4d", acodec="mp4a.40.2", width=640, height=360)
    with patch("mediaflow.services.motor.sondagem.subprocess.run") as run:
        completar_formatos([fora, declarado], CDN)
    run.assert_not_called()
    assert busca_simulada == []
    assert inspecionar({"url": "http://video.fna.fbcdn.net/a.mp4"}) is None


def test_limite_de_inspecoes_e_ffprobe_sem_rede(busca_simulada):
    formatos = [progressivo(str(n), tbr=n) for n in range(10)]
    with patch("mediaflow.services.motor.sondagem.subprocess.run", return_value=resposta()) as run:
        completar_formatos(formatos, CDN)
    assert run.call_count == MAXIMO_INSPECOES == len(busca_simulada)
    comando = run.call_args.args[0]
    # O FFprobe só lê o arquivo local; a rede fica com o Python, sob o bloqueio.
    assert comando[comando.index("-protocol_whitelist") + 1] == "file"
    assert not any(a.startswith("http") for a in comando)


def test_cabecalhos_com_quebra_de_linha_sao_descartados(busca_simulada):
    formato = {**progressivo("1"), "http_headers": {"User-Agent": "MF", "Referer": "a\r\nX-Injetado: 1", "Cookie": "s=1"}}
    with patch("mediaflow.services.motor.sondagem.subprocess.run", return_value=resposta()):
        inspecionar(formato)
    assert busca_simulada[0][1] == {"User-Agent": "MF"}


# --- Busca real por faixas, com servidor local e MP4 sintético --------------

class _Faixas(BaseHTTPRequestHandler):
    arquivo: Path = None
    pedidos: list = None
    redirecionar: str | None = None

    def do_GET(self):
        if self.redirecionar:
            self.send_response(302)
            self.send_header("Location", self.redirecionar)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        dados = self.arquivo.read_bytes()
        faixa = re.fullmatch(r"bytes=(\d+)-(\d+)", self.headers.get("Range", ""))
        inicio, fim = int(faixa[1]), min(int(faixa[2]), len(dados) - 1)
        self.pedidos.append((inicio, fim))
        self.send_response(206)
        self.send_header("Content-Range", f"bytes {inicio}-{fim}/{len(dados)}")
        self.send_header("Content-Length", str(fim - inicio + 1))
        self.end_headers()
        self.wfile.write(dados[inicio:fim + 1])

    def log_message(self, *args):
        pass


@contextmanager
def servidor(arquivo=None, redirecionar=None):
    pedidos = []
    classe = type("H", (_Faixas,), {"arquivo": arquivo, "pedidos": pedidos, "redirecionar": redirecionar})
    httpd = ThreadingHTTPServer(("127.0.0.1", 0), classe)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    try:
        yield f"http://127.0.0.1:{httpd.server_address[1]}/v.mp4", pedidos
    finally:
        httpd.shutdown()
        httpd.server_close()


@pytest.fixture(scope="module")
def mp4s(tmp_path_factory):
    if not shutil.which("ffmpeg"):
        pytest.skip("FFmpeg indisponível")
    pasta = tmp_path_factory.mktemp("mp4")
    gerados = {}
    for nome, opcoes in (("inicio", ["-movflags", "+faststart"]), ("fim", [])):
        destino = pasta / f"{nome}.mp4"
        # Longo o bastante para a mdat passar do trecho inicial de 256 KiB.
        subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "testsrc=size=320x240:rate=15:duration=20",
                        "-f", "lavfi", "-i", "anoisesrc=d=20", "-c:v", "libx264", "-x264-params", "keyint=1", "-b:v", "800k",
                        "-c:a", "aac", "-b:a", "128k", *opcoes, str(destino)], check=True, timeout=60)
        gerados[nome] = destino
    return gerados


@pytest.mark.parametrize("posicao", ["inicio", "fim"])
def test_cabecalho_e_buscado_por_faixas_e_lido_localmente(mp4s, tmp_path, monkeypatch, posicao):
    monkeypatch.setattr(rede, "permitidos", rede.permitidos | {"127.0.0.1"})
    arquivo = mp4s[posicao]
    assert arquivo.stat().st_size > sondagem.INICIO_BYTES
    local = tmp_path / "cabecalho.mp4"
    with servidor(arquivo) as (url, pedidos), rede.somente_internet():
        assert sondagem._copiar_cabecalho_mp4(url, {}, local)
    # Arquivo esparso do mesmo tamanho; poucos bytes de fato transferidos.
    assert local.stat().st_size == arquivo.stat().st_size
    transferido = sum(fim - inicio + 1 for inicio, fim in pedidos)
    assert transferido < arquivo.stat().st_size / 2, pedidos
    if posicao == "inicio":
        assert len(pedidos) == 1
    assert sondagem.sondar_local(local) == {"vcodec": "h264", "acodec": "aac", "width": 320, "height": 240}


def test_busca_do_cabecalho_respeita_o_bloqueio_de_rede(mp4s, tmp_path):
    # Sem liberação explícita, 127.0.0.1 é recusado antes de qualquer byte.
    with servidor(mp4s["inicio"]) as (url, pedidos), rede.somente_internet():
        with pytest.raises(urllib.error.URLError) as erro:
            sondagem._copiar_cabecalho_mp4(url, {}, tmp_path / "x.mp4")
    assert isinstance(erro.value.reason, rede.ConexaoBloqueada)
    assert pedidos == []


def test_redirecionamento_para_http_e_recusado(tmp_path, monkeypatch):
    monkeypatch.setattr(rede, "permitidos", rede.permitidos | {"127.0.0.1"})
    with servidor(redirecionar="http://exemplo.invalid/v.mp4") as (url, _):
        with pytest.raises(urllib.error.URLError, match="HTTPS"):
            sondagem._copiar_cabecalho_mp4(url, {}, tmp_path / "x.mp4")
