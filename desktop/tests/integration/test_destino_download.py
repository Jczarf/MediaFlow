"""Conferência do destino e estimativa de espaço no download, com o fluxo real do yt-dlp.

O seletor de formato do yt-dlp recebe só a lista de formatos; o destino da
extração e a duração chegam completos ao `match_filter`, antes da seleção e de
qualquer byte transferido. Nenhum teste aqui acessa a rede: a extração é
simulada e a transferência é interrompida na verificação de espaço.
"""

import math
from unittest.mock import patch

import pytest
from yt_dlp import YoutubeDL

from mediaflow.exceptions import ErroDownload, URLInvalidaError
from mediaflow.services.motor import download
from mediaflow.services.motor.download import espaco_necessario, executar_download
from mediaflow.services.motor.origens import MENSAGEM_DESTINO, MENSAGEM_OUTRA_MIDIA

YT = "jNQXAC9IVRw"
AUDIO = {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2", "protocol": "https",
         "filesize": 3_000_000, "url": "https://rr1---sn.googlevideo.com/a"}
VIDEO = {"format_id": "137", "ext": "mp4", "vcodec": "avc1.640028", "acodec": "none", "protocol": "https",
         "width": 1920, "height": 1080, "filesize": 80_000_000, "url": "https://rr1---sn.googlevideo.com/v"}
TIKTOK = {"format_id": "h264_540p", "ext": "mp4", "vcodec": "h264", "acodec": "aac", "protocol": "https",
          "width": 576, "height": 1024, "tbr": 1200, "url": "https://v16-webapp.tiktokcdn.com/v.mp4"}


class Parar(Exception):
    pass


def motor_local(info):
    class MotorLocal(YoutubeDL):
        def extract_info(self, url, download=True, **kwargs):
            return self.process_ie_result({
                "_type": "video", "title": "Teste sintetico", "extractor": "youtube", "extractor_key": "Youtube",
                "original_url": url, **info, "formats": [dict(f) for f in info["formats"]],
            }, download=download)
    return MotorLocal


def baixar(url, formato, info, tmp_path):
    """Executa até a verificação de espaço e devolve o plano que chegou a ela."""
    planos = []

    def verificar(destino, plano, reservado):
        planos.append(plano)
        raise Parar

    with patch.object(download, "YoutubeDL", motor_local(info)), \
            patch.object(download, "verificar_espaco", verificar), \
            patch.object(download.shutil, "which", return_value="/usr/bin/ffmpeg"):
        with pytest.raises(Parar):
            executar_download(url, formato, tmp_path)
    assert not any(p.is_file() for p in tmp_path.rglob("*"))
    return planos[0]


def test_contrato_do_ytdlp_seletor_nao_recebe_destino_nem_duracao():
    """Prova do achado: o contexto do seletor não traz webpage_url nem duration."""
    ordem = []

    def filtro(info, *, incomplete=False):
        ordem.append(("filtro", info.get("webpage_url"), info.get("duration")))

    def seletor(contexto):
        ordem.append(("seletor", sorted(contexto)))
        return []

    info = {"_type": "video", "id": YT, "title": "t", "extractor": "youtube", "extractor_key": "Youtube",
            "webpage_url": f"https://www.youtube.com/watch?v={YT}", "duration": 42, "formats": [dict(AUDIO)]}
    with YoutubeDL({"quiet": True, "format": seletor, "match_filter": filtro, "ignore_no_formats_error": True}) as motor:
        motor.process_ie_result(info, download=False)
    assert ordem[0] == ("filtro", f"https://www.youtube.com/watch?v={YT}", 42)
    assert ordem[1] == ("seletor", ["formats", "has_merged_format", "incomplete_formats"])


@pytest.mark.parametrize("destino", [
    "https://evil.example/watch?v=jNQXAC9IVRw",
    "https://www.youtube.com.evil.example/watch?v=jNQXAC9IVRw",
    "https://www.instagram.com/reel/Chunk8-jurw/",
])
def test_destino_fora_da_origem_e_recusado_antes_de_transferir(destino, tmp_path):
    verificacoes = []
    info = {"id": YT, "webpage_url": destino, "duration": 10, "formats": [AUDIO, VIDEO]}
    with patch.object(download, "YoutubeDL", motor_local(info)), \
            patch.object(download, "verificar_espaco", lambda *a: verificacoes.append(a)), \
            patch.object(download.shutil, "which", return_value="/usr/bin/ffmpeg"):
        with pytest.raises(URLInvalidaError) as erro:
            executar_download(f"https://youtu.be/{YT}", "mp4-1080", tmp_path)
    assert str(erro.value) == MENSAGEM_DESTINO
    assert verificacoes == []
    assert list(tmp_path.iterdir()) == []


def test_outra_midia_na_mesma_origem_e_recusada(tmp_path):
    info = {"id": "outro123456", "webpage_url": "https://www.youtube.com/watch?v=outro123456",
            "duration": 10, "formats": [AUDIO, VIDEO]}
    with patch.object(download, "YoutubeDL", motor_local(info)), \
            patch.object(download.shutil, "which", return_value="/usr/bin/ffmpeg"):
        with pytest.raises(URLInvalidaError) as erro:
            executar_download(f"https://youtu.be/{YT}", "mp3-320", tmp_path)
    assert str(erro.value) == MENSAGEM_OUTRA_MIDIA
    assert list(tmp_path.iterdir()) == []


def test_mp3_recebe_a_duracao_e_estima_o_espaco(tmp_path):
    info = {"id": YT, "webpage_url": f"https://www.youtube.com/watch?v={YT}", "duration": 200,
            "formats": [AUDIO, VIDEO]}
    plano = baixar(f"https://youtu.be/{YT}", "mp3-320", info, tmp_path)
    assert plano.opcao.tamanho_estimado_bytes == math.ceil(200 * 320_000 / 8)
    assert plano.tamanho_origem == AUDIO["filesize"]


def test_m4a_do_tiktok_conta_o_video_inteiro_baixado(tmp_path):
    """Sem filesize, o yt-dlp estima o fluxo por tbr x duração antes da seleção."""
    info = {"id": "7059698374567611694", "extractor": "TikTok", "extractor_key": "TikTok",
            "webpage_url": "https://www.tiktok.com/@perfil/video/7059698374567611694", "duration": 60,
            "formats": [TIKTOK]}
    plano = baixar("https://www.tiktok.com/@perfil/video/7059698374567611694", "m4a-original", info, tmp_path)
    assert plano.operacao == "copiar_aac"
    assert plano.tamanho_origem and plano.tamanho_origem >= 1200 * 1000 / 8 * 60
    assert espaco_necessario(plano.opcao.tamanho_estimado_bytes, plano.tamanho_origem) >= plano.tamanho_origem


def test_link_curto_antigo_da_fila_aceita_o_id_do_destino(tmp_path):
    """Tarefas antigas com vm.tiktok.com não têm id para conferir; vale o host."""
    info = {"id": "7059698374567611694", "webpage_url": "https://www.tiktok.com/@perfil/video/7059698374567611694",
            "duration": 60, "formats": [TIKTOK]}
    plano = baixar("https://vm.tiktok.com/ZMabc123/", "m4a-original", info, tmp_path)
    assert plano.opcao.id == "m4a-original"


def test_falta_de_espaco_continua_antes_do_primeiro_byte(tmp_path):
    info = {"id": YT, "webpage_url": f"https://www.youtube.com/watch?v={YT}", "duration": 200,
            "formats": [AUDIO, VIDEO]}
    uso = type("Uso", (), {"free": 1024})()
    with patch.object(download, "YoutubeDL", motor_local(info)), \
            patch.object(download.shutil, "disk_usage", return_value=uso), \
            patch.object(download.shutil, "which", return_value="/usr/bin/ffmpeg"):
        with pytest.raises(ErroDownload) as erro:
            executar_download(f"https://youtu.be/{YT}", "mp3-320", tmp_path)
    assert erro.value.codigo == "disco"
    assert list(tmp_path.iterdir()) == []
