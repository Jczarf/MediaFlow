import pytest

from mediaflow.services.motor.formatos import codec_aac, listar_planos_formatos
from mediaflow.services.motor.origens import ORIGENS


AUDIO = {
    "format_id": "140", "ext": "m4a", "vcodec": "none",
    "acodec": "mp4a.40.2", "protocol": "https", "filesize": 3449447,
}
VIDEO = {
    "format_id": "137", "ext": "mp4", "vcodec": "avc1.640028",
    "acodec": "none", "protocol": "https", "width": 1920,
    "height": 1080, "fps": 25, "filesize": 80911999,
}


def planos(*formatos, duracao=None):
    return listar_planos_formatos({"formats": list(formatos), "duration": duracao})


def test_combinar_video_e_audio():
    mp4, mp3, m4a = planos(AUDIO, VIDEO, duracao=213)
    assert mp4.opcao.id == "mp4-1080"
    assert mp4.ids_origem == ("137", "140")
    assert mp4.operacao == "combinar"
    assert mp4.opcao.tamanho_estimado_bytes == 84361446
    assert mp3.opcao.id == "mp3-320"
    assert mp3.ids_origem == ("140",)
    assert mp3.operacao == "converter_mp3"
    assert mp3.opcao.tamanho_estimado_bytes == 8520000
    assert (m4a.opcao.id, m4a.ids_origem, m4a.operacao) == ("m4a-original", ("140",), "copiar_aac")


def test_mp4_direto():
    mp4, mp3, _ = planos({**VIDEO, "acodec": "mp4a.40.2"})
    assert mp4.operacao == "direto"
    assert mp4.ids_origem == ("137",)
    assert mp3.operacao == "converter_mp3"
    assert mp3.ids_origem == ("137",)


def test_origem_sem_audio_algum_gera_mp4_mudo():
    # Reel do Instagram sem trilha de áudio: todos os fluxos declaram acodec "none".
    mp4, = planos(VIDEO)
    assert (mp4.opcao.id, mp4.opcao.tipo, mp4.operacao) == ("mp4-1080", "video", "direto")


def test_video_sem_audio_nao_vira_mudo_se_a_origem_tem_audio_inelegivel():
    assert planos({**AUDIO, "has_drm": True}, VIDEO) == []
    assert planos({**AUDIO, "acodec": "opus", "ext": "webm"}, VIDEO)[0].opcao.formato == "mp3"


def test_progressivo_sem_codec_declarado_fica_marcado():
    # Formato real do X: http-2176, MP4 progressivo sem vcodec/acodec.
    x = {"format_id": "http-2176", "ext": "mp4", "protocol": "https", "width": 1280, "height": 720, "tbr": 2176}
    pequeno = {**x, "format_id": "http-320", "width": 320, "height": 180, "tbr": 320}
    mp4_720, mp4_180, mp3 = planos(x, pequeno)
    assert (mp4_720.opcao.id, mp4_720.opcao.codecs_confirmados) == ("mp4-720", False)
    assert mp4_180.opcao.id == "mp4-180"
    assert mp3.ids_origem == ("http-320",) and mp3.opcao.codecs_confirmados is False


def test_codec_declarado_tem_preferencia_sobre_desconhecido():
    desconhecido = {"format_id": "hd", "ext": "mp4", "protocol": "https", "width": 1920, "height": 1080}
    mp4, *_ = planos(desconhecido, AUDIO, VIDEO)
    assert mp4.ids_origem == ("137", "140") and mp4.opcao.codecs_confirmados


def test_vp9_declarado_sem_h264_sai_identificado():
    # Facebook: DASH VP9 com áudio AAC separado.
    vp9 = {**VIDEO, "vcodec": "vp09.00.30.08", "format_id": "1417v"}
    mp4, *_ = planos(vp9, AUDIO)
    assert (mp4.opcao.id, mp4.opcao.compatibilidade, mp4.ids_origem) == ("mp4-1080-vp9", "restrita", ("1417v", "140"))


def test_qualidade_usa_o_menor_lado_em_video_vertical():
    vertical = {**VIDEO, "acodec": "aac", "width": 576, "height": 1024}
    mp4, *_ = planos(vertical)
    assert (mp4.opcao.id, mp4.opcao.qualidade, mp4.opcao.largura, mp4.opcao.altura) == ("mp4-576", 576, 576, 1024)


def test_fluxo_fora_da_cdn_da_origem_e_ignorado():
    local = {**VIDEO, "acodec": "aac", "url": "https://127.0.0.1/video.mp4"}
    cdn = {**VIDEO, "acodec": "aac", "format_id": "22", "height": 720, "width": 1280,
           "url": "https://rr1---sn.googlevideo.com/videoplayback"}
    dados = {"formats": [local, cdn]}
    assert [p.ids_origem for p in listar_planos_formatos(dados, ("googlevideo.com",))] == [("22",)] * 3


def test_mp3_com_opus():
    resultado = planos({**AUDIO, "format_id": "251", "ext": "webm", "acodec": "opus"}, VIDEO)
    assert len(resultado) == 1
    assert resultado[0].opcao.formato == "mp3"
    assert resultado[0].ids_origem == ("251",)


def test_tamanho_desconhecido():
    mp4, mp3, _ = planos(AUDIO, {**VIDEO, "filesize": None})
    assert mp4.opcao.tamanho_estimado_bytes is None
    assert mp3.opcao.tamanho_estimado_bytes is None


def test_resolucao_sem_duplicacao():
    mp4, mp3, _ = planos(AUDIO, VIDEO, {**VIDEO, "format_id": "138"})
    assert mp4.ids_origem == ("138", "140")
    assert mp3.opcao.formato == "mp3"


@pytest.mark.parametrize("formato", [
    {**VIDEO, "vcodec": "av01.0.08M.08"},
    {**VIDEO, "protocol": "m3u8_native"},
    {**VIDEO, "has_drm": True},
    {**VIDEO, "format_id": ""},
    {**VIDEO, "height": None},
])
def test_rejeitar_video_incompativel(formato):
    resultado = planos(AUDIO, formato)
    assert [p.opcao.formato for p in resultado] == ["mp3", "m4a"]


@pytest.mark.parametrize("dados", [
    {}, {"formats": None}, {"formats": []}, {"formats": [None, "invalido"]},
])
def test_formatos_indisponiveis(dados):
    assert listar_planos_formatos(dados) == []


def test_ordenacao_resolucoes_e_preferencia_audio_separado():
    menor = {**VIDEO, "format_id": "136", "height": 720, "width": 1280}
    combinado = {**VIDEO, "format_id": "18", "height": 360, "width": 640, "acodec": "aac"}
    resultado = planos(AUDIO, menor, VIDEO, combinado)
    assert [p.opcao.id for p in resultado] == ["mp4-1080", "mp4-720", "mp4-360", "mp3-320", "m4a-original"]
    assert resultado[-1].ids_origem == ("140",)


def test_tamanho_aproximado_quando_exato_ausente():
    mp4, *_ = planos(AUDIO, {**VIDEO, "filesize": None, "filesize_approx": 1000})
    assert mp4.opcao.tamanho_estimado_bytes == 3449447 + 1000


@pytest.mark.parametrize("duracao, esperado", [
    (0, 0), (True, None), (-1, None), (float("inf"), None), (0.5, 20000),
    (1e308, None),
])
def test_estimativa_mp3(duracao, esperado):
    mp3, _ = planos(AUDIO, duracao=duracao)
    assert mp3.opcao.tamanho_estimado_bytes == esperado


@pytest.mark.parametrize("alteracao", [
    {"has_drm": True}, {"format_id": "140+137"}, {"protocol": "http"},
])
def test_rejeitar_audio_incompativel(alteracao):
    assert planos({**AUDIO, **alteracao}, VIDEO) == []


@pytest.mark.parametrize("codec", [
    "aac", "mp4a", "mp4a.40.2", "mp4a.40.02", "mp4a.40.5", "mp4a.40.29", "mp4a.40.42", "mp4a.67", "MP4A.40.2",
])
def test_codecs_aac_reconhecidos(codec):
    assert codec_aac({"acodec": codec})


@pytest.mark.parametrize("codec", [
    "mp4a.40.34", "mp4a.40.33", "mp4a.40.32", "mp4a.69", "mp4a.6B", "mp4a.40", "mp4a.40.", "mp4a.40.x",
    "mp4a.40.2.1", "mp4a.40.²", "mp4ax", "aacx", "mp3", "opus", "none", "", None, 2,
])
def test_codecs_que_nao_sao_aac(codec):
    assert not codec_aac({"acodec": codec})


def test_mp4_com_audio_layer_iii_nao_e_oferecido():
    assert planos({**VIDEO, "acodec": "mp4a.40.34"}) == []
    mp4, *_ = planos({**VIDEO, "acodec": "mp4a"})
    assert (mp4.opcao.id, mp4.operacao) == ("mp4-1080", "direto")


CDN_TIKTOK = "https://v16-webapp.tiktokcdn.com"


def versao_tiktok(codec, nome):
    return {"PlayAddr": {"UrlKey": f"v09_{codec}_540p_900000", "DataSize": 1000, "UrlList": [f"{CDN_TIKTOK}/{nome}/"]}}


@pytest.fixture
def planos_tiktok(catalogo_do_extrator):
    def montar(*versoes, **alteracoes):
        formatos = catalogo_do_extrator("TikTok", "_extract_web_formats", {
            "video": {"width": 576, "height": 1024, "bitrateInfo": list(versoes)},
            "music": {"playUrl": f"{CDN_TIKTOK}/musica/?mime_type=audio_mp4"},
        })
        assert "audio" in [f["format_id"] for f in formatos]
        formatos = [{**f, **alteracoes} if f["vcodec"] != "none" else f for f in formatos]
        tiktok = ORIGENS["tiktok"]
        urls = {f["format_id"]: f["url"] for f in formatos}
        return [(p.opcao.id, p.opcao.tipo, [urls[i].removeprefix(CDN_TIKTOK) for i in p.ids_origem])
                for p in listar_planos_formatos({"formats": formatos}, tiktok.hosts_midia, tiktok.audio_separado)]
    return montar


def test_tiktok_extrai_o_audio_do_video_e_nao_a_musica(planos_tiktok):
    assert planos_tiktok(versao_tiktok("bytevc1", "hevc"), versao_tiktok("h264", "video")) == [
        ("mp4-576", "video_audio", ["/video/"]), ("mp3-320", "audio", ["/video/"]), ("m4a-original", "audio", ["/video/"]),
    ]


def test_tiktok_so_com_hevc_ainda_oferece_o_audio_do_video(planos_tiktok):
    assert planos_tiktok(versao_tiktok("bytevc1", "hevc")) == [
        ("mp3-320", "audio", ["/hevc/"]), ("m4a-original", "audio", ["/hevc/"]),
    ]


@pytest.mark.parametrize("versoes", [
    [], [versao_tiktok("bytevc1", "media-video-hvc1")], [versao_tiktok("bytevc2", "vvc")],
])
def test_tiktok_sem_audio_proprio_nao_oferece_a_musica(planos_tiktok, versoes):
    assert planos_tiktok(*versoes) == []


def test_tiktok_mudo_nao_recebe_a_musica(planos_tiktok):
    assert planos_tiktok(versao_tiktok("h264", "video"), acodec="none") == [("mp4-576", "video", ["/video/"])]


def test_audio_separado_das_demais_origens_continua_preferido():
    assert [o.id for o in ORIGENS.values() if not o.audio_separado] == ["tiktok"]
    combinado = {**VIDEO, "format_id": "18", "height": 360, "width": 640, "acodec": "aac"}
    assert planos(combinado, AUDIO)[-1].ids_origem == ("140",)
