"""VP9, AV1 e M4A de ponta a ponta: yt-dlp e FFmpeg reais, mídia sintética em loopback."""

import json
import re
import shutil
import subprocess
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from unittest.mock import patch

import pytest
from yt_dlp import YoutubeDL

from mediaflow.domain.tarefas import Trecho
from mediaflow.exceptions import ErroDownload, FormatoIndisponivel
from mediaflow.services.motor.download import executar_download
from mediaflow.services.motor.falhas import CodigoFalha
from mediaflow.services.motor.media import extrair_metadados

URL = "https://youtu.be/jNQXAC9IVRw"
DURACAO = 4


def gerar(*args):
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", *args], check=True, timeout=120, capture_output=True)


def ler(arquivo):
    """[(codec, largura, altura)] das trilhas e a duração."""
    dados = json.loads(subprocess.check_output(
        ["ffprobe", "-v", "error", "-show_streams", "-show_format", "-of", "json", str(arquivo)], text=True, timeout=20))
    return [(s["codec_name"], s.get("width"), s.get("height")) for s in dados["streams"]], float(dados["format"]["duration"])


def pacotes(arquivo, trilha):
    """Resumo de cada pacote codificado da trilha: igual antes e depois de uma cópia."""
    saida = subprocess.check_output(
        ["ffprobe", "-v", "error", "-select_streams", trilha, "-show_entries", "packet=data_hash",
         "-show_data_hash", "sha256", "-of", "csv=p=0", str(arquivo)], text=True, timeout=20)
    return re.findall(r"SHA256:\w+", saida)


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


# nome, codec, encoder, extensão, largura, altura. Poucos quadros: só o contêiner e as dimensões interessam.
VIDEOS = [
    ("h264_1080", "avc1.640028", None, "mp4", 1920, 1080),
    ("vp9_1440", "vp9", "libvpx-vp9", "webm", 2560, 1440),
    ("vp9_2160", "vp9", "libvpx-vp9", "webm", 3840, 2160),
    ("av1_2160", "av01.0.12M.08", "av1", "mp4", 3840, 2160),
    ("vp9_vertical", "vp09.00.40.08", "libvpx-vp9", "mp4", 1080, 1920),
]


@pytest.fixture(scope="module")
def midias(tmp_path_factory):
    if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
        pytest.skip("FFmpeg e FFprobe não disponíveis")
    encoders = subprocess.check_output(["ffmpeg", "-hide_banner", "-encoders"], text=True)
    h264 = next((nome for nome in ("libx264", "libopenh264") if nome in encoders), None)
    av1 = next((nome for nome in ("libsvtav1", "libaom-av1") if nome in encoders), None)
    if h264 is None or av1 is None or not all(e in encoders for e in ("libvpx-vp9", "libmp3lame", "aac")):
        pytest.skip("Encoders necessários para a mídia sintética ausentes")
    pasta = tmp_path_factory.mktemp("qualidades")
    rapido = {"libvpx-vp9": ["-deadline", "realtime", "-cpu-used", "8"], "libsvtav1": ["-preset", "12"],
              "libaom-av1": ["-cpu-used", "8", "-usage", "realtime"], h264: []}
    formatos = {}
    for nome, codec, encoder, ext, largura, altura in VIDEOS:
        encoder = {None: h264, "av1": av1}.get(encoder, encoder)
        # Um quadro-chave por segundo, para o recorte.
        gerar("-f", "lavfi", "-i", f"color=c=teal:size={largura}x{altura}:rate=4:duration={DURACAO}", "-an",
              "-c:v", encoder, *rapido[encoder], "-g", "4", "-b:v", "300k", "-pix_fmt", "yuv420p", str(pasta / f"{nome}.{ext}"))
        formatos[nome] = {"url": f"{nome}.{ext}", "ext": ext, "vcodec": codec, "acodec": "none", "width": largura, "height": altura}
    gerar("-f", "lavfi", "-i", f"sine=frequency=440:sample_rate=44100:duration={DURACAO}", "-c:a", "aac", str(pasta / "aac.m4a"))
    gerar("-f", "lavfi", "-i", f"sine=frequency=440:sample_rate=44100:duration={DURACAO}", "-c:a", "libmp3lame", str(pasta / "mp3.mp3"))
    shutil.copyfile(pasta / "mp3.mp3", pasta / "falso.m4a")
    formatos["aac"] = {"url": "aac.m4a", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2"}
    # Declarado como AAC, mas o arquivo é MP3.
    formatos["falso_aac"] = {**formatos["aac"], "url": "falso.m4a"}
    gerar("-i", str(pasta / "vp9_vertical.mp4"), "-i", str(pasta / "aac.m4a"), "-c", "copy", str(pasta / "vp9_combinado.mp4"))
    formatos["vp9_combinado"] = {**formatos["vp9_vertical"], "url": "vp9_combinado.mp4", "acodec": "aac"}
    httpd = ThreadingHTTPServer(("127.0.0.1", 0), partial(Handler, directory=str(pasta)))
    thread = Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    try:
        yield pasta, {nome: {"format_id": nome, "protocol": "https", **f, "url": f"http://127.0.0.1:{httpd.server_port}/{f['url']}",
                             "filesize": (pasta / f["url"]).stat().st_size} for nome, f in formatos.items()}
    finally:
        httpd.shutdown()
        httpd.server_close()
        thread.join()


@pytest.fixture
def publicar(midias):
    pasta, formatos = midias

    def montar(*nomes, **alteracoes):
        class MotorLocal(YoutubeDL):
            def extract_info(self, url, download=True, **kwargs):
                return self.process_ie_result({
                    "_type": "video", "id": "jNQXAC9IVRw", "title": "Teste sintetico", "duration": DURACAO,
                    "extractor": "youtube", "extractor_key": "Youtube", "webpage_url": url, "original_url": url,
                    "formats": [{**formatos[n], **alteracoes.get(n, {})} for n in nomes],
                }, download=download)

        def consultar():
            with patch("mediaflow.services.motor.media.YoutubeDL", MotorLocal):
                return [f["id"] for f in extrair_metadados(URL)["formatos"]]

        def baixar(formato, destino, trecho=None):
            with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal):
                return executar_download(URL, formato, destino, trecho=trecho)
        return consultar, baixar
    return montar


def test_catalogo_e_download_ate_2160(publicar, midias, tmp_path):
    pasta, _ = midias
    consultar, baixar = publicar("aac", "h264_1080", "vp9_1440", "av1_2160", "vp9_2160")
    assert consultar() == ["mp4-2160-vp9", "mp4-1440-vp9", "mp4-1080", "mp3-320", "m4a-original"]
    resultado = baixar("mp4-2160-vp9", tmp_path)
    assert ler(resultado.arquivo)[0] == [("vp9", 3840, 2160), ("aac", None, None)]
    assert resultado.arquivo.name == "media.mp4" and resultado.formato_efetivo == "mp4-2160-vp9"
    # O vídeo é o da origem, não uma nova codificação.
    assert pacotes(resultado.arquivo, "v:0") == pacotes(pasta / "vp9_2160.webm", "v:0") != []


@pytest.mark.parametrize("pedido, efetivo, video", [
    ("mp4-max-2160", "mp4-2160-av1", ("av1", 3840, 2160)),
    ("mp4-max-1440", "mp4-1080", ("h264", 1920, 1080)),
    ("mp4-ate-2160", "mp4-1080", ("h264", 1920, 1080)),
])
def test_politicas_de_playlist(publicar, tmp_path, pedido, efetivo, video):
    _, baixar = publicar("aac", "h264_1080", "av1_2160")
    resultado = baixar(pedido, tmp_path)
    assert (resultado.formato_id, resultado.formato_efetivo) == (pedido, efetivo)
    assert ler(resultado.arquivo)[0] == [video, ("aac", None, None)]


@pytest.mark.parametrize("nomes, id_esperado, trilhas", [
    (["aac", "vp9_vertical"], "mp4-1080-vp9", [("vp9", 1080, 1920), ("aac", None, None)]),
    (["vp9_combinado"], "mp4-1080-vp9", [("vp9", 1080, 1920), ("aac", None, None)]),
    (["vp9_vertical"], "mp4-1080-vp9", [("vp9", 1080, 1920)]),
])
def test_vp9_vertical_separado_combinado_e_mudo(publicar, tmp_path, nomes, id_esperado, trilhas):
    consultar, baixar = publicar(*nomes)
    assert consultar()[0] == id_esperado
    assert ler(baixar(id_esperado, tmp_path).arquivo)[0] == trilhas


def test_trecho_de_vp9_e_de_m4a_por_copia(publicar, tmp_path):
    _, baixar = publicar("aac", "vp9_1440")
    trilhas, duracao = ler(baixar("mp4-1440-vp9", tmp_path / "v", Trecho(1, 3)).arquivo)
    assert trilhas == [("vp9", 2560, 1440), ("aac", None, None)] and 2.0 <= duracao <= 3.5
    trilhas, duracao = ler(baixar("m4a-original", tmp_path / "a", Trecho(1, 3)).arquivo)
    assert trilhas == [("aac", None, None)] and duracao == pytest.approx(2.0, abs=0.1)
    assert sorted(p.name for p in tmp_path.rglob("*") if p.is_file()) == ["media.m4a", "media.mp4"]


@pytest.mark.parametrize("fonte", ["aac", "vp9_combinado"])
def test_m4a_tem_os_mesmos_pacotes_da_origem(publicar, midias, tmp_path, fonte):
    pasta, _ = midias
    consultar, baixar = publicar(fonte)
    assert consultar()[-1] == "m4a-original"
    resultado = baixar("m4a-original", tmp_path)
    assert ler(resultado.arquivo)[0] == [("aac", None, None)]
    assert pacotes(resultado.arquivo, "a:0") == pacotes(pasta / "aac.m4a", "a:0") != []
    assert ler(resultado.arquivo)[1] == pytest.approx(DURACAO, abs=0.005)
    assert [p.name for p in tmp_path.rglob("*") if p.is_file()] == ["media.m4a"]


@pytest.mark.parametrize("nomes, formato, alteracoes", [
    # O fluxo não é o que a origem declarou: nada é convertido nem publicado.
    (["falso_aac"], "m4a-original", {}),
    (["aac", "vp9_1440"], "mp4-1440", {"vp9_1440": {"vcodec": "avc1.640032", "ext": "mp4"}}),
    (["aac", "av1_2160"], "mp4-2160-vp9", {"av1_2160": {"vcodec": "vp9"}}),
])
def test_codec_diferente_do_declarado_nao_e_publicado(publicar, tmp_path, nomes, formato, alteracoes):
    _, baixar = publicar(*nomes, **alteracoes)
    with pytest.raises(ErroDownload) as erro:
        baixar(formato, tmp_path)
    assert erro.value.codigo == CodigoFalha.CODEC
    assert list(tmp_path.iterdir()) == []


def test_pedido_h264_antigo_nao_recebe_vp9(publicar, tmp_path):
    _, baixar = publicar("aac", "vp9_1440")
    for pedido in ("mp4-ate-2160", "mp4-1440"):
        with pytest.raises(FormatoIndisponivel):
            baixar(pedido, tmp_path)
    assert list(tmp_path.iterdir()) == []
