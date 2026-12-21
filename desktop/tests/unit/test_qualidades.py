"""Catálogo de VP9, AV1 e M4A e o que cada identificador de formato promete."""

import json
from pathlib import Path
from unittest.mock import patch

import pytest

from mediaflow.domain.formatos import cabe_na_politica, formato_valido, ja_atendido
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.exceptions import ErroDownload, FormatoIndisponivel
from mediaflow.services.motor.download import espaco_necessario, resolver_plano, verificar_arquivo
from mediaflow.services.motor.falhas import CodigoFalha
from mediaflow.services.motor.formatos import listar_planos_formatos
from mediaflow.services.motor.origens import ORIGENS
from mediaflow.services.motor.sondagem import completar_formatos

AAC = {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2", "protocol": "https", "filesize": 100}
OPUS = {**AAC, "format_id": "251", "ext": "webm", "acodec": "opus"}


def video(formato, codec, largura, altura, **campos):
    return {"format_id": formato, "ext": "webm" if codec.startswith("vp") else "mp4", "vcodec": codec,
            "acodec": "none", "protocol": "https", "width": largura, "height": altura, "filesize": 1000, **campos}


# Ordem do yt-dlp: do pior para o melhor.
YOUTUBE = [
    OPUS, AAC,
    video("136", "avc1.64001f", 1280, 720), video("247", "vp9", 1280, 720),
    video("137", "avc1.640028", 1920, 1080), video("248", "vp9", 1920, 1080), video("399", "av01.0.08M.08", 1920, 1080),
    video("271", "vp9", 2560, 1440), video("400", "av01.0.12M.08", 2560, 1440),
    video("313", "vp9", 3840, 2160), video("401", "av01.0.13M.08", 3840, 2160),
    video("272", "vp9", 7680, 4320), video("571", "av01.0.16M.08", 7680, 4320),
]


def planos(*formatos):
    return listar_planos_formatos({"formats": list(formatos), "duration": 10})


def videos(*formatos):
    return {p.opcao.id: p.ids_origem for p in planos(*formatos) if p.opcao.formato == "mp4"}


def test_youtube_ate_4k_sem_8k_e_h264_ate_1080():
    assert videos(*YOUTUBE) == {
        "mp4-2160-vp9": ("313", "140"), "mp4-1440-vp9": ("271", "140"),
        "mp4-1080": ("137", "140"), "mp4-720": ("136", "140"),
    }


def test_opcao_informa_codec_e_compatibilidade():
    opcoes = {p.opcao.id: p.opcao for p in planos(*YOUTUBE)}
    quatro_k = opcoes["mp4-2160-vp9"]
    assert (quatro_k.codec_video, quatro_k.compatibilidade, quatro_k.largura, quatro_k.altura) == ("vp9", "restrita", 3840, 2160)
    assert quatro_k.tamanho_estimado_bytes == 1100
    assert (opcoes["mp4-1080"].codec_video, opcoes["mp4-1080"].compatibilidade) == ("h264", "ampla")
    assert opcoes["mp3-320"].codec_video is None and opcoes["mp3-320"].compatibilidade == "ampla"


def test_av1_so_acima_de_1080_e_sem_vp9_equivalente():
    av1 = [f for f in YOUTUBE if f["format_id"] in ("399", "400", "401", "571")]
    assert videos(AAC, *av1) == {"mp4-2160-av1": ("401", "140"), "mp4-1440-av1": ("400", "140")}
    assert videos(AAC, *av1, video("271", "vp09.00.50.08", 2560, 1440)) == {
        "mp4-2160-av1": ("401", "140"), "mp4-1440-vp9": ("271", "140"),
    }


def test_vp9_ate_1080_so_se_superar_o_h264():
    baixo = video("h", "avc1.4d401e", 360, 640)
    reel = [video("v720", "vp09.00.31.08", 720, 1280), video("v1080", "vp09.00.40.08", 1080, 1920)]
    assert videos(AAC, baixo, video("v360", "vp9", 360, 640), *reel) == {
        "mp4-1080-vp9": ("v1080", "140"), "mp4-720-vp9": ("v720", "140"), "mp4-360": ("h", "140"),
    }
    assert videos(AAC, video("h1080", "avc1.640028", 1080, 1920), *reel) == {"mp4-1080": ("h1080", "140")}


def test_h264_acima_de_1080_prevalece_na_mesma_qualidade():
    assert videos(AAC, *YOUTUBE[7:11], video("264", "avc1.640032", 2560, 1440)) == {
        "mp4-2160-vp9": ("313", "140"), "mp4-1440": ("264", "140"),
    }


def test_h264_nao_passa_de_2160():
    assert videos(AAC, video("8k", "avc1.64003e", 7680, 4320), video("4k", "avc1.640033", 2160, 3840)) == {
        "mp4-2160": ("4k", "140"),
    }


def test_vp9_confirmado_prevalece_sobre_codec_nao_informado():
    sem_codec = {"format_id": "hd", "ext": "mp4", "protocol": "https", "width": 1280, "height": 720}
    assert videos(AAC, sem_codec, video("v", "vp9", 1280, 720)) == {"mp4-720-vp9": ("v", "140")}


def test_vp9_com_aac_no_mesmo_mp4_do_facebook():
    hd = video("hd", "vp9", 1080, 1920, ext="mp4", acodec="aac")
    sd = video("sd", "h264", 360, 640, acodec="aac")
    assert videos(sd, hd) == {"mp4-1080-vp9": ("hd",), "mp4-360": ("sd",)}
    for outro in ({"acodec": "opus"}, {"acodec": None}, {"ext": "webm"}):
        assert videos(sd, {**hd, **outro}) == {"mp4-360": ("sd",)}


def test_vp9_mudo_so_quando_a_origem_nao_tem_audio():
    mudo = video("v", "vp9", 720, 1280, ext="mp4")
    unico, = planos(mudo)
    assert (unico.opcao.id, unico.opcao.tipo, unico.operacao) == ("mp4-720-vp9", "video", "direto")
    assert videos(mudo, OPUS) == {}


def test_sdr_prevalece_sobre_hdr_na_mesma_qualidade():
    hdr = video("337", "vp09.02.51.10.01.09.16.09.00", 3840, 2160, dynamic_range="HDR10")
    assert videos(AAC, video("313", "vp9", 3840, 2160, dynamic_range="SDR"), hdr) == {"mp4-2160-vp9": ("313", "140")}
    assert videos(AAC, hdr) == {"mp4-2160-vp9": ("337", "140")}


# --- Identificadores: exatos, políticas de playlist e tarefas da 1.1.0 ---

def escolhido(formato_id, formatos=YOUTUBE):
    return resolver_plano(formatos, formato_id).opcao.id


@pytest.mark.parametrize("pedido, obtido", [
    ("mp4-ate-2160", "mp4-1080"), ("mp4-ate-1080", "mp4-1080"), ("mp4-ate-720", "mp4-720"),
    ("mp4-max-2160", "mp4-2160-vp9"), ("mp4-max-1440", "mp4-1440-vp9"), ("mp4-max-1080", "mp4-1080"),
    ("mp4-1440-vp9", "mp4-1440-vp9"), ("mp4-1080", "mp4-1080"), ("m4a-original", "m4a-original"),
])
def test_resolucao_do_pedido(pedido, obtido):
    assert escolhido(pedido) == obtido


def test_pedido_h264_nunca_vira_vp9():
    so_vp9 = [AAC, video("248", "vp9", 1920, 1080)]
    for pedido in ("mp4-1080", "mp4-ate-1080"):
        with pytest.raises(FormatoIndisponivel):
            escolhido(pedido, so_vp9)
    assert escolhido("mp4-max-1080", so_vp9) == "mp4-1080-vp9"


def test_pedido_antigo_sem_codec_informado_continua_resolvido():
    sem_codec = {"format_id": "hd", "ext": "mp4", "protocol": "https", "width": 1280, "height": 720}
    plano = resolver_plano([AAC, sem_codec, video("v", "vp9", 1280, 720)], "mp4-720")
    assert plano.ids_origem == ("hd",) and not plano.opcao.codecs_confirmados


def test_maior_qualidade_compara_so_com_o_h264_dentro_do_limite():
    formatos = [AAC, video("135", "avc1.4d401e", 854, 480), video("137", "avc1.640028", 1920, 1080),
                video("247", "vp9", 1280, 720)]
    assert escolhido("mp4-max-720", formatos) == "mp4-720-vp9"
    assert escolhido("mp4-ate-720", formatos) == "mp4-480"


@pytest.mark.parametrize("formato", [
    "mp4-1080", "mp4-2160-vp9", "mp4-1440-av1", "mp4-ate-1080", "mp4-max-2160", "mp3-320", "m4a-original",
])
def test_formatos_validos(formato):
    assert formato_valido(formato)
    assert TarefaDownload.criar("https://exemplo.invalid/1", formato).formato_id == formato


@pytest.mark.parametrize("formato", [
    "mp4-0", "mp4-1080-hevc", "mp4-ate-1080-vp9", "mp4-max-0", "mp4-max-", "m4a-128", "m4a", "mp3-128",
    "mp4-1080\n", "", None, 1,
])
def test_formatos_invalidos(formato):
    assert not formato_valido(formato)
    with pytest.raises(ValueError):
        TarefaDownload.criar("https://exemplo.invalid/1", formato)


@pytest.mark.parametrize("pedido, efetivo, aceito", [
    ("mp4-1080", "mp4-1080", True), ("mp4-ate-1080", "mp4-720", True), ("mp4-ate-1080", "mp4-720-vp9", False),
    ("mp4-max-2160", "mp4-2160-vp9", True), ("mp4-max-2160", "mp4-1440-av1", True), ("mp4-max-2160", "mp4-1080", True),
    ("mp4-max-1080", "mp4-1440-vp9", False), ("mp4-ate-720", "mp4-1080", False), ("mp4-1080", "mp4-1080-vp9", False),
    ("mp4-max-1080", "mp3-320", False), ("m4a-original", "mp3-320", False), ("mp4-max-1080", None, False),
])
def test_resultado_do_worker_cabe_no_pedido(pedido, efetivo, aceito):
    assert cabe_na_politica(pedido, efetivo) is aceito


@pytest.mark.parametrize("pedido, existente, atendido", [
    ("mp3-320", ("mp3-320", "mp3-320"), True), ("m4a-original", ("m4a-original", "m4a-original"), True),
    ("m4a-original", ("mp3-320", "mp3-320"), False), ("mp3-320", ("m4a-original", "m4a-original"), False),
    ("mp4-ate-1080", ("mp4-720", "mp4-720"), True), ("mp4-ate-1080", ("mp4-max-1080", "mp4-1080-vp9"), False),
    ("mp4-ate-720", ("mp4-1080", "mp4-1080"), False),
    # Sem saber se existe algo melhor, a maior qualidade não é dada como atendida.
    ("mp4-max-2160", ("mp4-ate-1080", "mp4-1080"), False), ("mp4-max-2160", ("mp4-max-1080", "mp4-1080"), False),
    ("mp4-max-2160", ("mp4-2160-vp9", "mp4-2160-vp9"), True), ("mp4-max-1440", ("mp4-max-2160", "mp4-1080"), True),
    ("mp4-max-1080", ("mp4-max-2160", "mp4-1440-vp9"), False),
])
def test_arquivo_existente_atende_a_playlist(pedido, existente, atendido):
    assert ja_atendido(pedido, [existente]) is atendido


# --- M4A ---

def m4a(*formatos, audio_separado=True):
    plano = next((p for p in listar_planos_formatos({"formats": list(formatos)}, None, audio_separado)
                  if p.opcao.formato == "m4a"), None)
    return plano and (plano.ids_origem, plano.operacao, plano.opcao.tamanho_estimado_bytes)


def test_m4a_usa_a_faixa_aac_original():
    assert m4a(OPUS, AAC) == (("140",), "copiar_aac", 100)
    opcao = planos(AAC)[-1].opcao
    assert (opcao.id, opcao.tipo, opcao.bitrate_audio_kbps, opcao.codecs_confirmados) == ("m4a-original", "audio", None, True)


@pytest.mark.parametrize("formatos", [
    [OPUS], [{**AAC, "acodec": "mp3"}], [{**AAC, "acodec": "mp4a.40.34"}], [{**AAC, "acodec": None}], [{**AAC, "has_drm": True}],
    [{"format_id": "x", "ext": "mp4", "protocol": "https", "width": 1280, "height": 720}],
    [video("v", "avc1.64001f", 1280, 720, acodec=None)],
])
def test_m4a_nao_e_oferecido_sem_aac_confirmado(formatos):
    assert m4a(*formatos) is None
    assert [p for p in planos(*formatos) if p.opcao.formato == "m4a"] == []


def test_m4a_do_tiktok_vem_do_video_e_nao_da_musica():
    musica = {**AAC, "format_id": "audio"}
    proprio = video("v", "h264", 576, 1024, acodec="aac")
    # O tamanho do vídeo não é o do áudio: a opção não o anuncia.
    assert m4a(musica, proprio, audio_separado=False) == (("v",), "copiar_aac", None)
    assert m4a(musica, video("v", "h264", 576, 1024), audio_separado=False) is None
    assert m4a(musica, audio_separado=False) is None


def test_espaco_conta_o_video_baixado_para_extrair_o_audio():
    proprio = video("v", "h264", 576, 1024, acodec="aac", filesize=10**9)
    plano = resolver_plano([proprio], "m4a-original")
    assert plano.tamanho_origem == 10**9
    assert espaco_necessario(None, plano.tamanho_origem) - espaco_necessario(None) == 10**9
    assert espaco_necessario(100, 10**9) - espaco_necessario(None) == 10**9 + 100
    assert espaco_necessario(100, 50) == espaco_necessario(100)


def test_musica_do_tiktok_nao_dispensa_a_inspecao_do_video():
    cdn = "https://v16-webapp.tiktokcdn.com/"
    tiktok = ORIGENS["tiktok"]
    omitido = {**video("omitido", "h264", 576, 1024, url=cdn + "o"), "acodec": None}
    formatos = [{**AAC, "format_id": "audio", "url": cdn + "m"}, video("mudo", "h264", 576, 1024, url=cdn + "s"), omitido]
    with patch("mediaflow.services.motor.sondagem.inspecionar", return_value={"vcodec": "h264", "acodec": "aac"}) as inspecionar:
        completos = completar_formatos(formatos, tiktok.hosts_midia, tiktok.audio_separado)
    assert [c.args[0]["format_id"] for c in inspecionar.call_args_list] == ["omitido"]
    mp4, *_ = listar_planos_formatos({"formats": completos}, tiktok.hosts_midia, tiktok.audio_separado)
    assert (mp4.ids_origem, mp4.opcao.codecs_confirmados) == (("omitido",), True)


# --- Conferência da saída contra o plano ---

def conferir(tmp_path, plano, *fluxos, formato="mov,mp4,m4a,3gp,3g2,mj2"):
    arquivo = Path(tmp_path) / f"media.{plano.opcao.formato}"
    arquivo.write_bytes(b"x")
    with patch("mediaflow.services.motor.download.subprocess.run") as run:
        run.return_value.stdout = json.dumps({"streams": list(fluxos), "format": {"format_name": formato}})
        verificar_arquivo(arquivo, plano)


def trilha_video(codec, largura=3840, altura=2160):
    return {"codec_type": "video", "codec_name": codec, "width": largura, "height": altura}


TRILHA_AAC = {"codec_type": "audio", "codec_name": "aac"}


@pytest.mark.parametrize("pedido, fluxos, codigo", [
    ("mp4-2160-vp9", [trilha_video("vp9"), TRILHA_AAC], "ok"),
    ("mp4-2160-vp9", [trilha_video("av1"), TRILHA_AAC], CodigoFalha.CODEC),
    ("mp4-2160-vp9", [trilha_video("h264"), TRILHA_AAC], CodigoFalha.CODEC),
    ("mp4-2160-vp9", [trilha_video("vp9"), {**TRILHA_AAC, "codec_name": "opus"}], CodigoFalha.CODEC),
    ("mp4-2160-vp9", [trilha_video("vp9", 2560, 1440), TRILHA_AAC], None),
    ("mp4-2160-vp9", [trilha_video("vp9")], None),
    ("mp4-1080", [trilha_video("vp9", 1920, 1080), TRILHA_AAC], CodigoFalha.CODEC),
    ("m4a-original", [TRILHA_AAC], "ok"),
    ("m4a-original", [{**TRILHA_AAC, "codec_name": "mp3"}], CodigoFalha.CODEC),
    ("m4a-original", [TRILHA_AAC, trilha_video("h264")], None),
    ("m4a-original", [TRILHA_AAC, TRILHA_AAC], None),
])
def test_saida_e_comparada_com_o_plano(tmp_path, pedido, fluxos, codigo):
    plano = resolver_plano(YOUTUBE, pedido)
    if codigo == "ok":
        return conferir(tmp_path, plano, *fluxos)
    with pytest.raises(ErroDownload) as erro:
        conferir(tmp_path, plano, *fluxos)
    assert erro.value.codigo == codigo
