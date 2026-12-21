import json
from pathlib import Path
from unittest.mock import patch

import pytest

from mediaflow.exceptions import ErroDownload, FormatoIndisponivel, URLInvalidaError
from mediaflow.services.motor.download import executar_download, resolver_plano, seletor_plano, verificar_arquivo
from mediaflow.services.motor.formatos import PlanoFormato
AUDIO = {
    "format_id": "140", "ext": "m4a", "vcodec": "none",
    "acodec": "mp4a.40.2", "protocol": "https", "filesize": 3449447,
    "url": "https://rr1---sn.googlevideo.com/a",
}
VIDEO = {
    "format_id": "137", "ext": "mp4", "vcodec": "avc1.640028",
    "acodec": "none", "protocol": "https", "width": 1920,
    "height": 1080, "fps": 25, "filesize": 80911999,
    "url": "https://rr1---sn.googlevideo.com/v",
}


URL = "https://youtu.be/jNQXAC9IVRw"


def simular_ytdlp(opcoes, formatos, **info):
    """Ordem do yt-dlp: o filtro vê a mídia completa, depois o seletor só os formatos."""
    midia = {"id": "jNQXAC9IVRw", "webpage_url": "https://www.youtube.com/watch?v=jNQXAC9IVRw",
             "duration": 10, "formats": formatos, **info}
    assert opcoes["match_filter"](midia, incomplete=True) is None
    return opcoes["format"]({"formats": formatos, "has_merged_format": False, "incomplete_formats": False})


def test_resolver_plano_mp4_e_mp3():
    mp4 = resolver_plano([AUDIO, VIDEO], "mp4-1080")
    mp3 = resolver_plano([AUDIO, VIDEO], "mp3-320")
    assert seletor_plano(mp4) == 'bestvideo[format_id="137"]+bestaudio[format_id="140"]'
    assert seletor_plano(mp3) == 'best*[format_id="140"]'


def test_resolver_plano_direto():
    plano = resolver_plano([{**VIDEO, "acodec": "aac"}], "mp4-1080")
    assert seletor_plano(plano) == 'best*[format_id="137"]'


def test_resolver_formato_indisponivel():
    with pytest.raises(FormatoIndisponivel):
        resolver_plano([AUDIO], "mp4-1080")


def test_seletor_rejeita_identificador_invalido():
    plano = resolver_plano([AUDIO], "mp3-320")
    with pytest.raises(ErroDownload):
        seletor_plano(PlanoFormato(plano.opcao, ("140+137",), plano.operacao))


def test_download_rejeita_url_invalida(tmp_path):
    with pytest.raises(URLInvalidaError):
        executar_download("https://example.com", "mp3-320", tmp_path)


@pytest.mark.parametrize("formato", ["best", "mp3-128", "mp4-0", "mp4-720+140"])
def test_download_rejeita_formato_invalido(formato, tmp_path):
    with pytest.raises(FormatoIndisponivel):
        executar_download(URL, formato, tmp_path)


@patch("mediaflow.services.motor.download.shutil.which", return_value=None)
def test_download_sem_dependencias(mock_which, tmp_path):
    with pytest.raises(ErroDownload, match="FFmpeg"):
        executar_download(URL, "mp3-320", tmp_path)


@pytest.mark.parametrize("formato, extensao", [("mp4-1080", "mp4"), ("mp3-320", "mp3")])
@patch("mediaflow.services.motor.download.verificar_arquivo")
@patch("mediaflow.services.motor.download.shutil.which", return_value="/usr/bin/ffmpeg")
@patch("mediaflow.services.motor.download.YoutubeDL")
def test_download_publica_arquivo_validado(mock_ytdlp, mock_which, mock_verificar, formato, extensao, tmp_path):
    motor = mock_ytdlp.return_value.__enter__.return_value

    def extrair(url, download):
        opcoes = mock_ytdlp.call_args.args[0]
        simular_ytdlp(opcoes, [AUDIO, VIDEO])
        (Path(opcoes["paths"]["home"]) / f"media.{extensao}").write_bytes(b"teste")

    motor.extract_info.side_effect = extrair
    resultado = executar_download(URL, formato, tmp_path)
    assert resultado.arquivo.read_bytes() == b"teste"
    assert resultado.formato_id == formato
    assert resultado.tamanho_bytes == 5
    assert list(tmp_path.iterdir()) == [resultado.arquivo.parent]
    mock_verificar.assert_called_once()
    motor.extract_info.assert_called_once_with(
        "https://www.youtube.com/watch?v=jNQXAC9IVRw", download=True,
    )
    opcoes = mock_ytdlp.call_args.args[0]
    if extensao == "mp3":
        assert opcoes["postprocessors"][0]["preferredquality"] == "320"
    else:
        assert opcoes["merge_output_format"] == "mp4"


@patch("mediaflow.services.motor.download.shutil.which", return_value="/usr/bin/ffmpeg")
@patch("mediaflow.services.motor.download.YoutubeDL")
def test_download_limpa_saida_incompleta(mock_ytdlp, mock_which, tmp_path):
    motor = mock_ytdlp.return_value.__enter__.return_value

    def extrair(url, download):
        opcoes = mock_ytdlp.call_args.args[0]
        simular_ytdlp(opcoes, [AUDIO])
        (Path(opcoes["paths"]["home"]) / "media.webm.part").write_bytes(b"parcial")

    motor.extract_info.side_effect = extrair
    with pytest.raises(ErroDownload, match="ausente"):
        executar_download(URL, "mp3-320", tmp_path)
    assert list(tmp_path.iterdir()) == []


def test_verificar_arquivo_vazio(tmp_path):
    arquivo = tmp_path / "media.mp3"
    arquivo.touch()
    plano = resolver_plano([AUDIO], "mp3-320")
    with pytest.raises(ErroDownload, match="vazio"):
        verificar_arquivo(arquivo, plano)

def test_seletores_reais_ytdlp():
    from yt_dlp import YoutubeDL

    formatos = [AUDIO, VIDEO]
    contexto = {
        "formats": formatos, "has_merged_format": False, "incomplete_formats": False,
    }
    with YoutubeDL({"quiet": True}) as motor:
        for opcao, ids in [("mp4-1080", "137+140"), ("mp3-320", "140")]:
            plano = resolver_plano(formatos, opcao)
            selecionados = list(motor.build_format_selector(seletor_plano(plano))(contexto))
            assert len(selecionados) == 1
            assert selecionados[0]["format_id"] == ids


@patch("mediaflow.services.motor.download.shutil.which", return_value="/usr/bin/ffmpeg")
@patch("mediaflow.services.motor.download.YoutubeDL")
def test_fluxo_fora_da_cdn_nao_e_baixado(mock_ytdlp, mock_which, tmp_path):
    motor = mock_ytdlp.return_value.__enter__.return_value
    locais = [{**AUDIO, "url": "https://127.0.0.1/a"}, {**VIDEO, "url": "https://192.168.0.1/v"}]

    def extrair(url, download):
        simular_ytdlp(mock_ytdlp.call_args.args[0], locais)

    motor.extract_info.side_effect = extrair
    with pytest.raises(FormatoIndisponivel):
        executar_download(URL, "mp4-1080", tmp_path)


@patch("mediaflow.services.motor.download.shutil.which", return_value="/usr/bin/ffmpeg")
@patch("mediaflow.services.motor.download.YoutubeDL")
def test_extratores_restritos_a_origem(mock_ytdlp, mock_which, tmp_path):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.side_effect = RuntimeError("parar")
    with pytest.raises(RuntimeError):
        executar_download("https://x.com/a/status/719944021058060289", "mp4-720", tmp_path)
    opcoes = mock_ytdlp.call_args.args[0]
    assert opcoes["allowed_extractors"] == ["twitter", "twitter:card"]
    motor.extract_info.assert_called_once_with("https://x.com/i/status/719944021058060289", download=True)


def test_politica_ate_escolhe_maior_qualidade_permitida():
    menor = {**VIDEO, "format_id": "136", "width": 1280, "height": 720}
    assert resolver_plano([AUDIO, VIDEO, menor], "mp4-ate-1080").opcao.id == "mp4-1080"
    assert resolver_plano([AUDIO, VIDEO, menor], "mp4-ate-720").opcao.id == "mp4-720"
    with pytest.raises(FormatoIndisponivel, match="até 480p"):
        resolver_plano([AUDIO, VIDEO, menor], "mp4-ate-480")


def test_codec_diferente_de_h264_tem_falha_propria(tmp_path):
    from mediaflow.services.motor.falhas import CodigoFalha
    arquivo = tmp_path / "media.mp4"
    arquivo.write_bytes(b"x")
    plano = resolver_plano([{"format_id": "hd", "ext": "mp4", "protocol": "https", "width": 1920, "height": 1080}], "mp4-1080")
    resposta = json.dumps({"streams": [{"codec_type": "video", "codec_name": "vp9", "width": 1920, "height": 1080},
                                       {"codec_type": "audio", "codec_name": "aac"}],
                           "format": {"format_name": "mov,mp4"}})
    with patch("mediaflow.services.motor.download.subprocess.run") as run:
        run.return_value.stdout = resposta
        with pytest.raises(ErroDownload) as erro:
            verificar_arquivo(arquivo, plano)
    assert erro.value.codigo == CodigoFalha.CODEC


@patch("mediaflow.services.motor.download.shutil.which", return_value="/usr/bin/ffmpeg")
@patch("mediaflow.services.motor.download.YoutubeDL")
def test_seletor_sem_midia_confirmada_falha_fechado(mock_ytdlp, mock_which, tmp_path):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.side_effect = lambda url, download: mock_ytdlp.call_args.args[0]["format"]({"formats": [AUDIO]})
    with pytest.raises(ErroDownload, match="confirmar a mídia"):
        executar_download(URL, "mp3-320", tmp_path)
    assert list(tmp_path.iterdir()) == []


@pytest.mark.parametrize("url", [
    "https://www.facebook.com/share/r/1ABCdef/", "https://fb.watch/abcDEF123/", "https://www.instagram.com/share/reel/BAabc12345/",
])
@patch("mediaflow.services.motor.download.YoutubeDL")
def test_download_recusa_link_de_compartilhamento(mock_ytdlp, url, tmp_path):
    """A fila guarda o endereço resolvido na consulta; o worker nunca resolve nem fabrica id."""
    with pytest.raises(URLInvalidaError, match="consultados antes de baixar"):
        executar_download(url, "mp4-720", tmp_path)
    mock_ytdlp.assert_not_called()
