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
from mediaflow.services.motor.origens import ORIGENS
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

    def copiar(url, cabecalhos, destino, cancelamento=None):
        pedidos.append((url, cabecalhos))
        destino.write_text(url.rsplit("/", 1)[1][:-4])
        return True

    monkeypatch.setattr(sondagem, "_copiar_cabecalho_mp4", copiar)
    return pedidos


def test_progressivos_sem_codec_saem_com_o_codec_lido(busca_simulada):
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
    assert [(p.opcao.id, p.ids_origem, p.opcao.codecs_confirmados) for p in mp4] == [
        ("mp4-720-vp9", ("hd",), True), ("mp4-224", ("sd",), True),
    ]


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


# Publicações do Instagram que declaram só parte dos codecs

CDN_INSTAGRAM = "https://scontent.cdninstagram.com"
H264_720 = {"codec_type": "video", "codec_name": "h264", "width": 720, "height": 1280}
AAC = {"codec_type": "audio", "codec_name": "aac"}


def dash(audio="mp4a.40.5", video="avc1.64001F"):
    faixas = [("video", "v", video, 'width="720" height="1280"'), ("audio", "a", audio, "")]
    conjuntos = "".join(
        f'<AdaptationSet mimeType="{tipo}/mp4"><Representation id="{fid}" codecs="{codec}" bandwidth="64000" {extras}>'
        f"<BaseURL>{CDN_INSTAGRAM}/{fid}.mp4</BaseURL></Representation></AdaptationSet>"
        for tipo, fid, codec, extras in faixas if codec)
    return ('<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT4S">'
            f"<Period>{conjuntos}</Period></MPD>")


@pytest.fixture
def instagram(catalogo_do_extrator):
    def montar(codec="avc1.64001F", **extras):
        return catalogo_do_extrator("Instagram", "_extract_product_media", {
            "pk": "1", "video_codec": codec,
            "video_versions": [{"id": "101", "url": f"{CDN_INSTAGRAM}/p.mp4", "width": 720, "height": 1280}], **extras,
        })
    return montar


def catalogar(formatos, *fluxos):
    hosts = ORIGENS["instagram"].hosts_midia
    with patch("mediaflow.services.motor.sondagem.subprocess.run", return_value=resposta(*fluxos)):
        planos = listar_planos_formatos({"formats": completar_formatos(formatos, hosts)}, hosts)
    return [(p.opcao.id, p.opcao.tipo, p.opcao.codecs_confirmados, p.ids_origem) for p in planos]


def test_instagram_com_audio_omitido_e_inspecionado(instagram, busca_simulada):
    formatos = instagram(has_audio=True)
    assert (formatos[0]["vcodec"], formatos[0].get("acodec")) == ("avc1.64001F", None)
    assert catalogar(formatos, H264_720, AAC) == [
        ("mp4-720", "video_audio", True, ("101",)), ("mp3-320", "audio", True, ("101",)),
        ("m4a-original", "audio", True, ("101",)),
    ]
    assert len(busca_simulada) == 1


def test_instagram_com_audio_omitido_segue_o_que_a_inspecao_leu(instagram, busca_simulada):
    assert catalogar(instagram(), H264_720) == [("mp4-720", "video", True, ("101",))]
    opus = {"codec_type": "audio", "codec_name": "opus"}
    assert catalogar(instagram(), H264_720, opus) == [("mp3-320", "audio", True, ("101",))]
    vp9 = {**H264_720, "codec_name": "vp9"}
    assert catalogar(instagram(), vp9) == [("mp4-720-vp9", "video", True, ("101",))]
    # Sem leitura, a opção fica marcada e o arquivo é conferido depois do download.
    assert catalogar(instagram()) == [
        ("mp4-720", "video_audio", False, ("101",)), ("mp3-320", "audio", False, ("101",)),
    ]


def test_reel_mudo_sem_codec_de_video_e_inspecionado(instagram, busca_simulada):
    formatos = instagram(codec=None, has_audio=False, video_dash_manifest=dash(audio=None, video="vp09.00.31.08"))
    assert [(f.get("vcodec"), f["acodec"]) for f in formatos if f["format_id"] == "101"] == [(None, "none")]
    assert catalogar(formatos, H264_720) == [("mp4-720", "video", True, ("101",))]
    assert len(busca_simulada) == 1
    # Sem prova de H.264, resta o VP9 declarado no DASH, identificado como tal.
    vp9 = [f["format_id"] for f in formatos if f["format_id"] != "101"]
    assert catalogar(formatos) == [("mp4-720-vp9", "video", True, tuple(vp9))]
    assert [p[0] for p in catalogar(formatos, {**H264_720, "codec_name": "vp9"})] == ["mp4-720-vp9"]


def test_video_sem_audio_nao_e_inspecionado_se_a_publicacao_tem_audio(instagram, busca_simulada):
    formatos = instagram(codec=None, has_audio=False, video_dash_manifest=dash(video="vp09.00.31.08"))
    assert [p[0] for p in catalogar(formatos, H264_720)] == ["mp4-720-vp9", "mp3-320", "m4a-original"]
    assert busca_simulada == []


def test_inspecao_dispensada_quando_a_qualidade_ja_esta_confirmada(instagram, busca_simulada):
    planos = catalogar(instagram(has_audio=True, video_dash_manifest=dash()), H264_720, AAC)
    assert [p[0] for p in planos] == ["mp4-720", "mp3-320", "m4a-original"]
    assert all(confirmados for _, _, confirmados, _ in planos)
    assert catalogar(instagram(has_audio=False), H264_720) == [("mp4-720", "video", True, ("101",))]
    assert busca_simulada == []


def test_limite_de_inspecoes_vale_para_audio_omitido(instagram, busca_simulada):
    versoes = [{"id": str(n), "url": f"{CDN_INSTAGRAM}/{n}.mp4", "width": 720, "height": 1280} for n in range(9)]
    catalogar(instagram(video_versions=versoes), H264_720, AAC)
    assert len(busca_simulada) == MAXIMO_INSPECOES


# Busca por faixas com servidor local e MP4 sintético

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
