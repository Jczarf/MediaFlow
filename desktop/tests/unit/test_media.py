from datetime import date
from unittest.mock import patch

import pytest
from yt_dlp.utils import DownloadError

from mediaflow.exceptions import ErroExtracao, URLInvalidaError
from mediaflow.services.motor.media import (
    extrair_metadados,
    normalizar_data_publicacao,
    normalizar_visualizacoes,
    quadros_da_origem,
)
from mediaflow.services.motor.origens import ORIGENS, identificar

URL_CANONICA = "https://www.youtube.com/watch?v=jNQXAC9IVRw"


@pytest.mark.parametrize("url", [
    URL_CANONICA,
    "https://youtu.be/jNQXAC9IVRw",
    "https://youtube.com/watch?v=jNQXAC9IVRw",
    "  https://youtu.be/jNQXAC9IVRw  ",
    "https://youtu.be/jNQXAC9IVRw?t=10",
    URL_CANONICA + "&list=PL123",
    "https://WWW.YOUTUBE.COM/watch?v=jNQXAC9IVRw",
])
def test_normalizar_url_valida(url):
    endereco = identificar(url, "youtube")

    assert endereco.tipo == "video"
    assert endereco.url == URL_CANONICA


@pytest.mark.parametrize("url", [
    "http://www.youtube.com/watch?v=jNQXAC9IVRw",
    "https://example.com/watch?v=jNQXAC9IVRw",
    "https://youtube.com.example.com/watch?v=jNQXAC9IVRw",
    "https://127.0.0.1/watch?v=jNQXAC9IVRw",
    "https://youtube.com@example.com/watch?v=jNQXAC9IVRw",
    "https://www.youtube.com/playlist?list=PL123",
    "https://www.youtube.com/watch",
    "https://www.youtube.com/watch?v=",
    URL_CANONICA + "&v=BaW_jenozKc",
    "https://youtu.be/abc",
    "https://[",
])
def test_rejeitar_url_invalida(url):
    with pytest.raises(URLInvalidaError):
        identificar(url, "youtube")


def test_playlist_nao_e_video():
    url = "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"
    assert identificar(url, "youtube").tipo == "playlist"

@patch("mediaflow.services.motor.media.YoutubeDL")
def test_extrair_metadados(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value

    motor.extract_info.return_value = {
        "id": "jNQXAC9IVRw",
        "title": "Video de teste",
        "duration": 19,
        "uploader": "Autor de teste",
        "thumbnail": "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg",
        "webpage_url": URL_CANONICA,
        "extractor_key": "Youtube",
        "upload_date": "20250115",
        "view_count": 1487320,
        "width": 320,
        "height": 240,
    }

    resultado = extrair_metadados(
        "https://youtu.be/jNQXAC9IVRw"
    )

    assert resultado == {
        "tipo": "midia",
        "origem": "youtube",
        "id": "jNQXAC9IVRw",
        "titulo": "Video de teste",
        "duracao": 19,
        "autor": "Autor de teste",
        "miniatura": "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg",
        "url": URL_CANONICA,
        "plataforma": "YouTube",
        "data_publicacao": date(2025, 1, 15),
        "visualizacoes": 1487320,
        "inscritos": None,
        "largura": 320,
        "altura": 240,
        "quadros": None,
        "formatos": [],
    }

    motor.extract_info.assert_called_once_with(
        URL_CANONICA,
        download=False,
    )

    mock_ytdlp.assert_called_once_with({
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "socket_timeout": 15,
        "allowed_extractors": ["youtube", "youtube:tab", "youtubeytbe"],
        "js_runtimes": {"node": {}},
    })


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_extrair_metadados_opcionais_ausentes(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value

    motor.extract_info.return_value = {
        "id": "jNQXAC9IVRw",
        "title": "Video de teste",
    }

    resultado = extrair_metadados(URL_CANONICA)

    # O endereço e o nome da origem vêm da validação, não do extrator.
    assert resultado == {
        "tipo": "midia",
        "origem": "youtube",
        "id": "jNQXAC9IVRw",
        "titulo": "Video de teste",
        "duracao": None,
        "autor": None,
        "miniatura": None,
        "url": URL_CANONICA,
        "plataforma": "YouTube",
        "data_publicacao": None,
        "visualizacoes": None,
        "inscritos": None,
        "largura": None,
        "altura": None,
        "quadros": None,
        "formatos": [],
    }


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_extrair_metadados_erro_extrator(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value

    erro_original = DownloadError("Falha simulada")

    motor.extract_info.side_effect = erro_original

    with pytest.raises(ErroExtracao) as erro:
        extrair_metadados(URL_CANONICA)

    assert erro.value.__cause__ is erro_original


@pytest.mark.parametrize("dados", [
    None,
    [],
    {},
    {"id": "jNQXAC9IVRw"},
    {"title": "Video de teste"},
])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_extrair_metadados_retorno_invalido(
    mock_ytdlp,
    dados,
):
    motor = mock_ytdlp.return_value.__enter__.return_value

    motor.extract_info.return_value = dados

    with pytest.raises(ErroExtracao):
        extrair_metadados(URL_CANONICA)


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_extrair_metadados_url_invalida(mock_ytdlp):
    with pytest.raises(URLInvalidaError):
        extrair_metadados("https://127.0.0.1")

    mock_ytdlp.assert_not_called()

@pytest.mark.parametrize("valor, esperado", [
    ("20250115", date(2025, 1, 15)),
    ("20240229", date(2024, 2, 29)),
    ("20250230", None),
    ("20230229", None),
    ("2025-01-15", None),
    (20250115, None),
    ("", None),
    (None, None),
])
def test_normalizar_data_publicacao(valor, esperado):
    assert normalizar_data_publicacao(valor) == esperado


@pytest.mark.parametrize("valor, esperado", [
    (1487320, 1487320),
    (0, 0),
    (-1, None),
    (True, None),
    (19.5, None),
    ("1487320", None),
    (None, None),
])
def test_normalizar_visualizacoes(valor, esperado):
    assert normalizar_visualizacoes(valor) == esperado


@pytest.mark.parametrize("bruto, esperado", [(1_200_000, 1_200_000), (0, 0), (-1, None), ("1200", None), (True, None), (None, None)])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_extrair_inscritos_do_canal(mock_ytdlp, bruto, esperado):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "jNQXAC9IVRw", "title": "Video", "channel_follower_count": bruto}
    assert extrair_metadados("https://youtu.be/jNQXAC9IVRw")["inscritos"] == esperado


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_miniatura_fora_da_cdn_da_origem_e_descartada(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "jNQXAC9IVRw", "title": "t", "thumbnail": "https://example.com/thumb.jpg"}
    assert extrair_metadados(URL_CANONICA)["miniatura"] is None
    motor.extract_info.return_value = {"id": "jNQXAC9IVRw", "title": "t", "thumbnail": "https://user@i.ytimg.com/x.jpg"}
    assert extrair_metadados(URL_CANONICA)["miniatura"] is None


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_publicacao_com_varios_itens_e_recusada(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"_type": "playlist", "id": "x", "title": "Carrossel", "entries": [{}, {}]}
    with pytest.raises(ErroExtracao, match="vários itens"):
        extrair_metadados("https://www.instagram.com/p/BQ0eAlwhDrw/", "instagram")


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_destino_fora_da_origem_e_recusado(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "x", "title": "t", "webpage_url": "https://evil.example/v"}
    with pytest.raises(URLInvalidaError, match="fora da origem"):
        extrair_metadados("https://vm.tiktok.com/ZMabc123/", "tiktok")


def test_link_com_video_e_playlist_pede_escolha():
    resposta = extrair_metadados(URL_CANONICA + "&list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf", "youtube")
    assert resposta == {
        "tipo": "escolha", "origem": "youtube", "url_video": URL_CANONICA,
        "url_playlist": "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
    }


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_playlist_lista_itens_sem_resolver_formatos(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {
        "_type": "playlist", "id": "PLx", "title": "Curso", "channel": "Canal", "playlist_count": 4,
        "webpage_url": "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
        "entries": [
            {"id": "aaaaaaaaaaa", "title": "Aula 1", "duration": 60,
             "thumbnails": [{"url": "https://i.ytimg.com/vi/aaaaaaaaaaa/hq.jpg"}, {"url": "https://evil.example/x.jpg"}]},
            {"id": "bbbbbbbbbbb", "title": "[Private video]"},
            {"id": "aaaaaaaaaaa", "title": "Aula 1"},
            {"id": "invalido", "title": "Sem id válido"},
        ],
    }
    resposta = extrair_metadados("https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf", "youtube")
    assert resposta["tipo"] == "playlist" and resposta["total"] == 4
    assert [(i["posicao"], i["id"], i["disponivel"]) for i in resposta["itens"]] == [
        (1, "aaaaaaaaaaa", True), (2, "bbbbbbbbbbb", False), (3, "aaaaaaaaaaa", True),
    ]
    assert resposta["itens"][0]["miniatura"] == "https://i.ytimg.com/vi/aaaaaaaaaaa/hq.jpg"
    # Quatro informados, três carregados (um sem identificador válido): leitura parcial.
    assert resposta["parcial"] is True
    opcoes = mock_ytdlp.call_args.args[0]
    assert opcoes["extract_flat"] == "in_playlist" and opcoes["playlist_items"] == "1:1000"


def _playlist_sintetica(quantidade, total):
    return {
        "_type": "playlist", "id": "PLx", "title": "Grande", "playlist_count": total,
        "webpage_url": "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
        "entries": [{"id": f"v{n:010d}", "title": f"Vídeo {n}"} for n in range(1, quantidade + 1)],
    }


@pytest.mark.parametrize("carregados, total, parcial", [
    (1000, 2500, True),    # limite de 1.000 por consulta atingido
    (1000, 1000, False),   # exatamente no limite, completa
    (1000, None, True),    # sem total informado: pode haver mais
    (999, None, False),
    (300, 300, False),
])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_limite_de_mil_itens_e_leitura_parcial(mock_ytdlp, carregados, total, parcial):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = _playlist_sintetica(carregados, total)
    resposta = extrair_metadados("https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf", "youtube")
    assert len(resposta["itens"]) == carregados and resposta["parcial"] is parcial
    assert [i["posicao"] for i in resposta["itens"]] == list(range(1, carregados + 1))


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consulta_recusa_outra_midia_na_mesma_origem(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "outro123456", "title": "t",
                                       "webpage_url": "https://www.youtube.com/watch?v=outro123456"}
    with pytest.raises(URLInvalidaError, match="outra mídia"):
        extrair_metadados(URL_CANONICA)


@pytest.mark.parametrize("curto", ["https://vm.tiktok.com/ZMabc123/", "https://www.tiktok.com/t/ZTRC5xgJp/"])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_link_curto_do_tiktok_devolve_url_canonica_para_a_fila(mock_ytdlp, curto):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {
        "id": "7059698374567611694", "title": "t",
        "webpage_url": "https://www.tiktok.com/@perfil/video/7059698374567611694?_r=1",
    }
    resposta = extrair_metadados(curto, "tiktok")
    assert resposta["url"] == "https://www.tiktok.com/@perfil/video/7059698374567611694"
    motor.extract_info.assert_called_once_with(curto, download=False)
    assert mock_ytdlp.call_args.args[0]["allowed_extractors"] == ["tiktok", r"vm\.tiktok"]


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_link_curto_sem_id_confirmado_mantem_o_link(mock_ytdlp):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "7059698374567611694", "title": "t",
                                       "webpage_url": "https://www.tiktok.com/@perfil/video/1"}
    assert extrair_metadados("https://vm.tiktok.com/ZMabc123/", "tiktok")["url"] == "https://vm.tiktok.com/ZMabc123/"


@patch("mediaflow.services.motor.media.resolver_compartilhamento")
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_compartilhamento_e_resolvido_antes_do_extrator(mock_ytdlp, mock_resolver):
    reel = identificar("https://www.instagram.com/reel/Chunk8-jurw/")
    mock_resolver.return_value = reel
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "Chunk8-jurw", "title": "t", "webpage_url": reel.url}
    resposta = extrair_metadados("https://www.instagram.com/share/reel/BAabc12345/", "instagram")
    assert mock_resolver.call_args.args[0].compartilhamento
    motor.extract_info.assert_called_once_with(reel.url, download=False)
    assert resposta["url"] == reel.url


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_compartilhamento_sem_resolucao_nao_chega_ao_extrator(mock_ytdlp):
    from mediaflow.services.motor import compartilhamento
    with patch.object(compartilhamento, "consultar_salto", return_value=(200, None)), \
            patch("mediaflow.services.motor.media.resolver_compartilhamento",
                  lambda e, **kw: compartilhamento.resolver_compartilhamento(e, compartilhamento.consultar_salto, **kw)):
        with pytest.raises(ErroExtracao, match="copie o endereço direto"):
            extrair_metadados("https://www.facebook.com/share/v/1ABCdef/", "facebook")
    mock_ytdlp.assert_not_called()


def _storyboard(largura, folhas=2, host="i.ytimg.com", **extras):
    return {
        "format_id": f"sb{largura}", "format_note": "storyboard", "width": largura, "height": 90, "columns": 5, "rows": 5,
        "fps": 0.2, "fragments": [{"url": f"https://{host}/sb/x/{i}.jpg", "duration": 125} for i in range(folhas)], **extras,
    }


def test_quadros_usam_a_maior_folha_que_cabe_na_fita():
    quadros = quadros_da_origem(ORIGENS["youtube"], [_storyboard(48), _storyboard(214), _storyboard(160), _storyboard(1280)])
    assert quadros == {
        "folhas": ["https://i.ytimg.com/sb/x/0.jpg", "https://i.ytimg.com/sb/x/1.jpg"], "intervalo": 5.0,
        "largura": 214, "altura": 90, "colunas": 5, "linhas": 5,
    }


@pytest.mark.parametrize("formatos", [
    None, [], ["texto"], [{"format_note": "1080p", "width": 214}],
    [_storyboard(214, fps=0)], [_storyboard(214, fps=None)], [_storyboard(214, rows=None)], [_storyboard(214, folhas=0)],
    [_storyboard(214, host="exemplo.com")],
])
def test_sem_quadros_validos_a_consulta_segue_sem_eles(formatos):
    assert quadros_da_origem(ORIGENS["youtube"], formatos) is None
