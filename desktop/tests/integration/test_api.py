from unittest.mock import patch

import pytest
from yt_dlp.utils import DownloadError

from mediaflow import __version__


URL = "https://youtu.be/jNQXAC9IVRw"
URL_CANONICA = "https://www.youtube.com/watch?v=jNQXAC9IVRw"


def test_health(client):
    resposta = client.get("/api/health")

    assert resposta.status_code == 200
    assert resposta.json() == {"status": "ok"}


def test_info(client):
    resposta = client.get("/api/info")

    assert resposta.status_code == 200
    assert resposta.json() == {
        "nome": "MediaFlow",
        "versao": __version__,
        "ambiente": "desenvolvimento",
    }


def test_home(client):
    resposta = client.get("/")

    assert resposta.status_code == 200
    assert "text/html" in resposta.headers["content-type"]
    assert "MediaFlow" in resposta.text


def test_openapi(client):
    resposta = client.get("/openapi.json")

    assert resposta.status_code == 200

    dados = resposta.json()

    respostas = dados["paths"]["/api/media/info"]["post"]["responses"]

    assert {"200", "400", "422", "502"} <= set(respostas)


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consultar_media_sucesso(mock_ytdlp, client):
    motor = mock_ytdlp.return_value.__enter__.return_value

    motor.extract_info.return_value = {
        "id": "jNQXAC9IVRw",
        "title": "Video de teste",
        "duration": 19,
        "uploader": "Autor",
        "thumbnail": "https://example.com/thumb.jpg",
        "webpage_url": URL_CANONICA,
        "extractor_key": "Youtube",
        "upload_date": "20250115",
        "view_count": 1487320,
    }

    resposta = client.post(
        "/api/media/info",
        json={"url": URL},
    )

    assert resposta.status_code == 200

    # Miniatura fora dos domínios de imagem do YouTube não chega à interface.
    assert resposta.json() == {
        "tipo": "midia",
        "origem": "youtube",
        "id": "jNQXAC9IVRw",
        "titulo": "Video de teste",
        "duracao": 19,
        "autor": "Autor",
        "miniatura": None,
        "url": URL_CANONICA,
        "plataforma": "YouTube",
        "data_publicacao": "2025-01-15",
        "visualizacoes": 1487320,
        "inscritos": None,
        "largura": None,
        "altura": None,
        "quadros": None,
        "formatos": [],
    }

    motor.extract_info.assert_called_once_with(
        URL_CANONICA,
        download=False,
    )


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consultar_media_url_invalida(mock_ytdlp, client):
    resposta = client.post(
        "/api/media/info",
        json={"url": "https://127.0.0.1"},
    )

    assert resposta.status_code == 400

    assert resposta.json() == {
        "detail": "Endereço de um site não suportado pelo MediaFlow.",
    }

    mock_ytdlp.assert_not_called()


@pytest.mark.parametrize("dados", [
    {},
    {"url": ""},
    {"url": 123},
    {"url": URL, "extra": True},
])
@patch("mediaflow.api.rotas.midia.extrair_metadados")
def test_consultar_media_requisicao_invalida(
    mock_servico,
    client,
    dados,
):
    resposta = client.post(
        "/api/media/info",
        json=dados,
    )

    assert resposta.status_code == 422

    assert isinstance(
        resposta.json()["detail"],
        list,
    )

    mock_servico.assert_not_called()


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consultar_media_erro_extrator(mock_ytdlp, client):
    motor = mock_ytdlp.return_value.__enter__.return_value

    motor.extract_info.side_effect = DownloadError(
        "Falha simulada"
    )

    resposta = client.post(
        "/api/media/info",
        json={"url": URL},
    )

    assert resposta.status_code == 502

    assert resposta.json() == {
        "detail": "Não foi possível extrair os metadados da mídia.",
    }


@pytest.mark.parametrize("campos, data_esperada, visualizacoes_esperadas", [
    ({}, None, None),
    ({"upload_date": "20250230", "view_count": True}, None, None),
    ({"upload_date": "20240229", "view_count": 0}, "2024-02-29", 0),
])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consultar_media_publicacao_e_visualizacoes(
    mock_ytdlp, client, campos, data_esperada, visualizacoes_esperadas,
):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {
        "id": "jNQXAC9IVRw",
        "title": "Video de teste",
        **campos,
    }

    resposta = client.post("/api/media/info", json={"url": URL})

    assert resposta.status_code == 200
    dados = resposta.json()
    assert dados["data_publicacao"] == data_esperada
    assert dados["visualizacoes"] == visualizacoes_esperadas


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consultar_media_formatos_mp4_mp3(mock_ytdlp, client):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {
        "id": "jNQXAC9IVRw",
        "title": "Video de teste",
        "duration": 213,
        "formats": [
            {"format_id": "140", "ext": "m4a", "vcodec": "none", "url": "https://rr1---sn.googlevideo.com/a",
             "acodec": "mp4a.40.2", "protocol": "https", "filesize": 3449447},
            {"format_id": "137", "ext": "mp4", "vcodec": "avc1.640028", "url": "https://rr1---sn.googlevideo.com/v",
             "acodec": "none", "protocol": "https", "width": 1920,
             "height": 1080, "fps": 25, "filesize": 80911999},
        ],
    }
    resposta = client.post("/api/media/info", json={"url": URL})
    assert resposta.status_code == 200
    assert resposta.json()["formatos"] == [
        {"id": "mp4-1080", "formato": "mp4", "tipo": "video_audio",
         "largura": 1920, "altura": 1080, "fps": 25.0,
         "bitrate_audio_kbps": None, "tamanho_estimado_bytes": 84361446,
         "qualidade": 1080, "codecs_confirmados": True,
         "codec_video": "h264", "compatibilidade": "ampla"},
        {"id": "mp3-320", "formato": "mp3", "tipo": "audio",
         "largura": None, "altura": None, "fps": None,
         "bitrate_audio_kbps": 320, "tamanho_estimado_bytes": 8520000,
         "qualidade": None, "codecs_confirmados": True,
         "codec_video": None, "compatibilidade": "ampla"},
        {"id": "m4a-original", "formato": "m4a", "tipo": "audio",
         "largura": None, "altura": None, "fps": None,
         "bitrate_audio_kbps": None, "tamanho_estimado_bytes": 3449447,
         "qualidade": None, "codecs_confirmados": True,
         "codec_video": None, "compatibilidade": "ampla"},
    ]
    motor.extract_info.assert_called_once_with(URL_CANONICA, download=False)



@pytest.mark.parametrize("campos", [{"is_live": True}, {"live_status": "is_live"}, {"live_status": "is_upcoming"}])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consulta_rejeita_transmissao_ao_vivo(mock_ytdlp, client, campos):
    mock_ytdlp.return_value.__enter__.return_value.extract_info.return_value = {
        "id": "jNQXAC9IVRw", "title": "Ao vivo", **campos,
    }
    resposta = client.post("/api/media/info", json={"url": URL})
    assert resposta.status_code == 502
    assert "ao vivo" in resposta.json()["detail"]


@pytest.mark.parametrize("bruto, esperado", [
    ("ERROR: [youtube] jNQXAC9IVRw: Private video. Sign in if you've been granted access to this video",
     "Este vídeo é privado."),
    ("ERROR: [youtube] jNQXAC9IVRw: Sign in to confirm you’re not a bot. Use --cookies",
     "O YouTube limitou temporariamente esta conexão. Aguarde alguns minutos e tente novamente."),
    ("ERROR: [youtube] jNQXAC9IVRw: Unable to download webpage: <urlopen error [Errno -3] Temporary failure in name resolution>",
     "Falha de conexão com o YouTube. Verifique a internet e tente novamente."),
])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consultar_media_erro_classificado(mock_ytdlp, client, bruto, esperado):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.side_effect = DownloadError(bruto)
    resposta = client.post("/api/media/info", json={"url": URL})
    assert resposta.status_code == 502
    assert resposta.json() == {"detail": esperado}
    # O texto bruto do extrator, com identificador e URL, não chega ao cliente.
    assert "jNQXAC9IVRw" not in resposta.text



def test_consulta_de_metadados_com_tempo_limite(client, monkeypatch):
    import time
    import mediaflow.api.rotas.midia as app_modulo
    monkeypatch.setattr(app_modulo, "TEMPO_CONSULTA_S", 0.1)
    with patch("mediaflow.api.rotas.midia.extrair_metadados", side_effect=lambda *_, **__: time.sleep(1)):
        inicio = time.monotonic()
        resposta = client.post("/api/media/info", json={"url": URL})
    assert time.monotonic() - inicio < 0.9
    assert resposta.status_code == 504
    assert resposta.json() == {"detail": "A origem demorou demais para responder. Tente novamente."}


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_link_de_outra_origem_e_informado_sem_consultar(mock_ytdlp, client):
    resposta = client.post("/api/media/info", json={
        "url": "https://www.tiktok.com/@perfil/video/7059698374567611694", "origem": "instagram",
    })
    assert resposta.status_code == 409
    assert resposta.json() == {"detail": {"mensagem": "Este link pertence ao TikTok.", "origem": "tiktok"}}
    mock_ytdlp.assert_not_called()


def test_origem_fora_da_lista_e_recusada(client):
    resposta = client.post("/api/media/info", json={"url": URL, "origem": "vimeo"})
    assert resposta.status_code == 422


def test_lista_de_origens_vem_do_registro(client):
    origens = client.get("/api/origens").json()
    assert [o["id"] for o in origens] == ["youtube", "instagram", "tiktok", "facebook", "twitter"]
    assert origens[4]["nome"] == "X" and origens[0]["playlists"] is True


def test_mix_do_youtube_e_explicado_sem_consultar(client):
    with patch("mediaflow.services.motor.media.YoutubeDL") as ytdlp:
        resposta = client.post("/api/media/info", json={
            "url": "https://youtube.com/playlist?list=RDVOuhmflRyto&playnext=1&si=XFdbC9DRxX4vS05q",
            "origem": "youtube"})
    ytdlp.assert_not_called()
    assert resposta.status_code == 400
    assert resposta.json()["detail"] == (
        "Este link corresponde a um Mix automático do YouTube. Esse tipo de coleção ainda não é "
        "suportado pelo MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual.")


@pytest.mark.parametrize("resposta, status, trecho", [
    ((302, "https://www.facebook.com/login/?next=x"), 502, "login"),
    ((302, "https://evil.example/reel/1195289147628387"), 400, "fora do Facebook ou inseguro"),
    ((200, None), 502, "copie o endereço direto"),
])
@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consulta_de_compartilhamento_explica_a_falha(mock_ytdlp, client, resposta, status, trecho):
    with patch("mediaflow.services.motor.compartilhamento.consultar_salto", return_value=resposta):
        from mediaflow.services.motor import compartilhamento, media
        with patch.object(media, "resolver_compartilhamento",
                          lambda e, **kw: compartilhamento.resolver_compartilhamento(e, compartilhamento.consultar_salto, **kw)):
            r = client.post("/api/media/info", json={"url": "https://www.facebook.com/share/r/1ABCdef/", "origem": "facebook"})
    assert r.status_code == status
    assert trecho in str(r.json()["detail"])
    mock_ytdlp.assert_not_called()


@patch("mediaflow.services.motor.media.YoutubeDL")
def test_consulta_de_compartilhamento_devolve_url_canonica(mock_ytdlp, client):
    motor = mock_ytdlp.return_value.__enter__.return_value
    motor.extract_info.return_value = {"id": "1195289147628387", "title": "Reel",
                                       "webpage_url": "https://www.facebook.com/reel/1195289147628387"}
    from mediaflow.services.motor import compartilhamento, media
    salto = (302, "https://www.facebook.com/reel/1195289147628387/?fs=e")
    with patch.object(media, "resolver_compartilhamento",
                      lambda e, **kw: compartilhamento.resolver_compartilhamento(e, lambda url, restante: salto, **kw)):
        r = client.post("/api/media/info", json={"url": "https://fb.watch/abcDEF123/", "origem": "facebook"})
    assert r.status_code == 200
    assert r.json()["url"] == "https://www.facebook.com/reel/1195289147628387"
    motor.extract_info.assert_called_once_with("https://www.facebook.com/reel/1195289147628387", download=False)
