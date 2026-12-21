"""Reconhecimento, normalização e recusa de endereços das cinco origens."""

import pytest

from mediaflow.exceptions import URLInvalidaError
from mediaflow.services.motor.origens import (
    MENSAGEM_COMPARTILHAMENTO, ORIGENS, Endereco, OrigemDivergente, confirmar_destino, endereco_apos_extracao,
    host_permitido, identificar,
)

V = "aqz-KE-bpKQ"
L = "PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"


@pytest.mark.parametrize("url, origem, tipo, canonica, id_externo", [
    (f"https://www.youtube.com/watch?v={V}", "youtube", "video", f"https://www.youtube.com/watch?v={V}", V),
    (f"https://youtu.be/{V}?si=abc", "youtube", "video", f"https://www.youtube.com/watch?v={V}", V),
    (f"https://m.youtube.com/watch?v={V}&t=10", "youtube", "video", f"https://www.youtube.com/watch?v={V}", V),
    (f"https://music.youtube.com/watch?v={V}", "youtube", "video", f"https://www.youtube.com/watch?v={V}", V),
    (f"https://www.youtube.com/shorts/{V}", "youtube", "video", f"https://www.youtube.com/watch?v={V}", V),
    (f"https://www.youtube.com/playlist?list={L}", "youtube", "playlist", f"https://www.youtube.com/playlist?list={L}", None),
    ("https://www.instagram.com/reel/Chunk8-jurw/", "instagram", "video", "https://www.instagram.com/reel/Chunk8-jurw/", "Chunk8-jurw"),
    ("https://www.instagram.com/reels/Chunk8-jurw/?igsh=x", "instagram", "video", "https://www.instagram.com/reel/Chunk8-jurw/", "Chunk8-jurw"),
    ("https://instagram.com/perfil.x/p/BQ0eAlwhDrw/", "instagram", "video", "https://www.instagram.com/p/BQ0eAlwhDrw/", "BQ0eAlwhDrw"),
    ("https://www.tiktok.com/@pokemonlife22/video/7059698374567611694?lang=pt", "tiktok", "video",
     "https://www.tiktok.com/@pokemonlife22/video/7059698374567611694", "7059698374567611694"),
    ("https://vm.tiktok.com/ZMabc123/", "tiktok", "video", "https://vm.tiktok.com/ZMabc123/", None),
    ("https://www.tiktok.com/t/ZTRC5xgJp/", "tiktok", "video", "https://www.tiktok.com/t/ZTRC5xgJp/", None),
    ("https://tiktok.com/t/ZTRC5xgJp?_r=1", "tiktok", "video", "https://www.tiktok.com/t/ZTRC5xgJp/", None),
    ("https://www.facebook.com/reel/1195289147628387", "facebook", "video", "https://www.facebook.com/reel/1195289147628387", "1195289147628387"),
    ("https://m.facebook.com/watch/?v=1195289147628387", "facebook", "video", "https://www.facebook.com/watch/?v=1195289147628387", "1195289147628387"),
    ("https://www.facebook.com/pagina/videos/titulo/1195289147628387/", "facebook", "video",
     "https://www.facebook.com/watch/?v=1195289147628387", "1195289147628387"),
    ("https://x.com/perfil/status/719944021058060289", "twitter", "video", "https://x.com/i/status/719944021058060289", "719944021058060289"),
    ("https://twitter.com/perfil/status/719944021058060289/video/1", "twitter", "video", "https://x.com/i/status/719944021058060289", "719944021058060289"),
    ("https://mobile.twitter.com/i/web/status/719944021058060289", "twitter", "video", "https://x.com/i/status/719944021058060289", "719944021058060289"),
])
def test_enderecos_reconhecidos(url, origem, tipo, canonica, id_externo):
    endereco = identificar(url)
    assert (endereco.origem.id, endereco.tipo, endereco.url, endereco.id_externo) == (origem, tipo, canonica, id_externo)


def test_video_dentro_de_playlist_guarda_as_duas_formas():
    endereco = identificar(f"https://www.youtube.com/watch?v={V}&list={L}&index=3")
    assert endereco.tipo == "video_em_playlist"
    assert endereco.url == f"https://www.youtube.com/watch?v={V}"
    assert endereco.url_playlist == f"https://www.youtube.com/playlist?list={L}"


@pytest.mark.parametrize("lista", ["RDaqz-KE-bpKQ", "LL", "WL", "UUxxxxxxxxxxxxxxxxxxxxxx", "PL<script>"])
def test_listas_automaticas_ou_invalidas_nao_viram_playlist(lista):
    assert identificar(f"https://www.youtube.com/watch?v={V}&list={lista}").tipo == "video"
    with pytest.raises(URLInvalidaError):
        identificar(f"https://www.youtube.com/playlist?list={lista}")


@pytest.mark.parametrize("url", [
    f"http://www.youtube.com/watch?v={V}",
    f"https://www.youtube.com:8443/watch?v={V}",
    f"https://usuario:senha@www.youtube.com/watch?v={V}",
    f"https://www.youtube.com.evil.example/watch?v={V}",
    f"https://evil-youtube.com/watch?v={V}",
    f"https://youtube.com@127.0.0.1/watch?v={V}",
    f"https://127.0.0.1/watch?v={V}",
    f"https://[::1]/watch?v={V}",
    f"https://192.168.0.10/watch?v={V}",
    f"https://xn--yutube-wqf.com/watch?v={V}",
    f"https://www.youtube.com/watch?v={V}&v=outro12345a",
    "https://www.youtube.com/@canal",
    "https://www.youtube.com/channel/UCxxxxxxxxxxxxxxxxxxxxxx",
    "https://www.instagram.com/perfil/",
    "https://www.instagram.com/stories/perfil/123/",
    "https://www.tiktok.com/@perfil",
    "https://www.tiktok.com/@perfil/photo/7059698374567611694",
    "https://www.facebook.com/perfil",
    "https://www.facebook.com/share/x/1ABCdef/",
    "https://www.facebook.com/share/v/",
    "https://www.facebook.com/share/v/1ABCdef/extra/",
    "https://www.facebook.com/share/v/a%2Fb/",
    "https://fb.watch/",
    "https://fb.watch/abc/def/",
    "http://fb.watch/abcDEF123/",
    "https://fb.watch:8443/abcDEF123/",
    "https://user@fb.watch/abcDEF123/",
    "https://fb.watch.evil.example/abcDEF123/",
    "https://www.fb.watch/abcDEF123/",
    "https://www.instagram.com/share/stories/BAabc12345/",
    "https://www.tiktok.com/t/",
    "https://www.tiktok.com/t/abc/def",
    "https://t.co/abc123",
    "https://x.com/perfil",
    "https://x.com/search?q=video",
    "https://vimeo.com/123456",
    "https://www.reddit.com/r/x/comments/abc/",
    "javascript:alert(1)",
    "file:///etc/passwd",
    "",
])
def test_enderecos_recusados(url):
    with pytest.raises(URLInvalidaError):
        identificar(url)


def test_origem_divergente_nomeia_a_origem_real():
    with pytest.raises(OrigemDivergente) as erro:
        identificar("https://www.tiktok.com/@a/video/7059698374567611694", "instagram")
    assert erro.value.origem.id == "tiktok"
    assert str(erro.value) == "Este link pertence ao TikTok."
    with pytest.raises(OrigemDivergente, match="Este link pertence ao X."):
        identificar("https://x.com/a/status/719944021058060289", "youtube")


def test_origem_esperada_desconhecida_e_recusada():
    with pytest.raises(URLInvalidaError):
        identificar(f"https://www.youtube.com/watch?v={V}", "vimeo")


def test_destino_apos_redirecionamento_precisa_ficar_na_origem():
    tiktok = ORIGENS["tiktok"]
    confirmar_destino(tiktok, "https://www.tiktok.com/@a/video/1")
    with pytest.raises(URLInvalidaError):
        confirmar_destino(tiktok, "https://evil.example/video")


def test_hosts_de_cdn_por_sufixo():
    assert host_permitido("rr3---sn-abc.googlevideo.com", ("googlevideo.com",))
    assert host_permitido("googlevideo.com", ("googlevideo.com",))
    assert not host_permitido("googlevideo.com.evil.example", ("googlevideo.com",))
    assert not host_permitido("evilgooglevideo.com", ("googlevideo.com",))
    assert not host_permitido(None, ("googlevideo.com",))


def test_exatamente_cinco_origens():
    assert list(ORIGENS) == ["youtube", "instagram", "tiktok", "facebook", "twitter"]
    assert [o.nome for o in ORIGENS.values()] == ["YouTube", "Instagram", "TikTok", "Facebook", "X"]
    assert [o.id for o in ORIGENS.values() if o.playlists] == ["youtube"]


# Conteúdos legítimos fora do escopo recebem uma explicação própria; um
# endereço que não é reconhecido continua com a orientação genérica.
MIX = ("Este link corresponde a um Mix automático do YouTube. Esse tipo de coleção ainda não é "
       "suportado pelo MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual.")


@pytest.mark.parametrize("url, inicio", [
    ("https://youtube.com/playlist?list=RDVOuhmflRyto&playnext=1&si=XFdbC9DRxX4vS05q", MIX),
    ("https://m.youtube.com/playlist?list=RDaqz-KE-bpKQ", MIX),
    ("https://www.youtube.com/playlist?list=LL", "Este link corresponde a uma lista pessoal do YouTube"),
    ("https://www.youtube.com/playlist?list=WL", "Este link corresponde a uma lista pessoal do YouTube"),
    ("https://www.youtube.com/playlist?list=UUxxxxxxxxxxxxxxxxxxxxxx", "Este link corresponde a um canal do YouTube."),
    ("https://www.youtube.com/@canal", "Este link corresponde a um canal do YouTube."),
    ("https://www.youtube.com/@canal/videos", "Este link corresponde a um canal do YouTube."),
    ("https://www.youtube.com/channel/UCxxxxxxxxxxxxxxxxxxxxxx", "Este link corresponde a um canal do YouTube."),
    ("https://www.instagram.com/perfil/", "Este link corresponde a um perfil do Instagram."),
    ("https://www.tiktok.com/@perfil", "Este link corresponde a um perfil do TikTok."),
    ("https://x.com/perfil", "Este link corresponde a um perfil do X."),
])
def test_conteudo_nao_suportado_tem_mensagem_propria(url, inicio):
    with pytest.raises(URLInvalidaError) as erro:
        identificar(url)
    assert str(erro.value).startswith(inicio)
    assert "Informe o link" not in str(erro.value)


@pytest.mark.parametrize("url, esperada", [
    ("https://www.youtube.com/playlist?list=PL<script>", "Informe o link de um vídeo, Short ou playlist do YouTube."),
    ("https://www.youtube.com/playlist?list=RD", "Informe o link de um vídeo, Short ou playlist do YouTube."),
    ("https://www.youtube.com/feed/history", "Informe o link de um vídeo, Short ou playlist do YouTube."),
    ("https://www.instagram.com/explore/",
     "Informe o link de um Reel ou de uma publicação (instagram.com/reel/…, /p/… ou /share/…)."),
    ("https://x.com/home", "Informe o link de uma publicação do X (x.com/perfil/status/…)."),
    ("https://www.tiktok.com/@perfil/photo/7059698374567611694",
     "Informe o link de um vídeo do TikTok (tiktok.com/@perfil/video/…, tiktok.com/t/… ou vm.tiktok.com/…)."),
])
def test_endereco_invalido_mantem_orientacao_generica(url, esperada):
    with pytest.raises(URLInvalidaError) as erro:
        identificar(url)
    assert str(erro.value) == esperada


def test_mix_dentro_de_link_de_video_continua_baixando_so_o_video():
    endereco = identificar(f"https://www.youtube.com/watch?v={V}&list=RDVOuhmflRyto&start_radio=1")
    assert (endereco.tipo, endereco.url) == ("video", f"https://www.youtube.com/watch?v={V}")


@pytest.mark.parametrize("url, origem, canonica", [
    ("https://www.instagram.com/share/reel/BAabc12345/", "instagram", "https://www.instagram.com/share/reel/BAabc12345/"),
    ("https://instagram.com/share/p/BAabc12345/?igsh=x", "instagram", "https://instagram.com/share/p/BAabc12345/"),
    ("https://www.instagram.com/share/BAabc12345/", "instagram", "https://www.instagram.com/share/BAabc12345/"),
    ("https://www.facebook.com/share/r/1ABCdef/", "facebook", "https://www.facebook.com/share/r/1ABCdef/"),
    ("https://m.facebook.com/share/v/1ABCdef/?mibextid=x", "facebook", "https://m.facebook.com/share/v/1ABCdef/"),
    ("https://fb.watch/abcDEF123/?mibextid=x", "facebook", "https://fb.watch/abcDEF123/"),
])
def test_compartilhamento_e_reconhecido_sem_inventar_id(url, origem, canonica):
    """O código de compartilhamento nunca vira o id da mídia: o link precisa ser resolvido."""
    endereco = identificar(url, origem)
    assert (endereco.origem.id, endereco.tipo, endereco.url) == (origem, "video", canonica)
    assert endereco.id_externo is None
    assert endereco.compartilhamento


def test_compartilhamento_do_instagram_fora_das_formas_oficiais_e_recusado():
    for url in ("https://www.instagram.com/Share/reel/BAabc12345/", "https://www.instagram.com/share/stories/BAabc12345/"):
        with pytest.raises(URLInvalidaError) as erro:
            identificar(url)
        assert str(erro.value) == MENSAGEM_COMPARTILHAMENTO


def test_fb_watch_pertence_ao_facebook_mas_nao_e_destino_de_extracao():
    with pytest.raises(OrigemDivergente) as erro:
        identificar("https://fb.watch/abcDEF123/", "instagram")
    assert erro.value.origem.id == "facebook"
    with pytest.raises(URLInvalidaError):
        confirmar_destino(ORIGENS["facebook"], "https://fb.watch/abcDEF123/")


def test_links_curtos_e_canonicos_nao_sao_compartilhamento():
    assert not identificar("https://vm.tiktok.com/ZMabc123/").compartilhamento
    assert not identificar("https://www.tiktok.com/t/ZTRC5xgJp/").compartilhamento
    assert not identificar("https://www.facebook.com/reel/1195289147628387").compartilhamento


@pytest.mark.parametrize("url", [
    f"https://youtu.be/{V}?si=abc",
    "https://www.instagram.com/reels/Chunk8-jurw/?igsh=x",
    "https://www.tiktok.com/@a/video/7059698374567611694?lang=pt",
    "https://tiktok.com/t/ZTRC5xgJp?_r=1",
    "https://m.facebook.com/watch/?v=1195289147628387",
    "https://fb.watch/abcDEF123/?mibextid=x",
    "https://twitter.com/perfil/status/719944021058060289/video/1",
])
def test_canonicalizacao_e_idempotente(url):
    """A consulta devolve a URL canônica; a fila e o worker a reidentificam sem mudança."""
    primeira = identificar(url)
    segunda = identificar(primeira.url)
    assert segunda == primeira


def test_id_divergente_e_outra_midia_nas_origens_conferidas():
    youtube, tiktok, facebook = ORIGENS["youtube"], ORIGENS["tiktok"], ORIGENS["facebook"]
    confirmar_destino(youtube, f"https://www.youtube.com/watch?v={V}", V, V)
    with pytest.raises(URLInvalidaError, match="outra mídia"):
        confirmar_destino(youtube, "https://www.youtube.com/watch?v=outro123456", V, "outro123456")
    with pytest.raises(URLInvalidaError, match="outra mídia"):
        confirmar_destino(tiktok, "https://www.tiktok.com/@a/video/2", "1", 2)
    # Sem id esperado (link curto) ou em origem sem conferência comprovada, vale só o host.
    confirmar_destino(tiktok, "https://www.tiktok.com/@a/video/2", None, "2")
    confirmar_destino(facebook, "https://www.facebook.com/watch/?v=2", "1", "2")


def test_link_curto_passa_a_url_canonica_so_com_o_id_confirmado():
    curto = identificar("https://vm.tiktok.com/ZMabc123/")
    final = "https://www.tiktok.com/@perfil/video/7059698374567611694?is_from_webapp=1"
    resolvido = endereco_apos_extracao(curto, {"webpage_url": final, "id": "7059698374567611694"})
    assert resolvido.url == "https://www.tiktok.com/@perfil/video/7059698374567611694"
    assert resolvido.id_externo == "7059698374567611694"
    # id diferente, destino em outra origem ou sem id: fica o link original.
    assert endereco_apos_extracao(curto, {"webpage_url": final, "id": "1"}) is curto
    assert endereco_apos_extracao(curto, {"webpage_url": "https://evil.example/@a/video/1", "id": "1"}) is curto
    assert endereco_apos_extracao(curto, {}) is curto
    canonico = identificar(final)
    assert endereco_apos_extracao(canonico, {"webpage_url": final, "id": "x"}) is canonico
    fb = Endereco(ORIGENS["facebook"], "video", "https://fb.watch/abc/", None, compartilhamento=True)
    assert endereco_apos_extracao(fb, {"webpage_url": "https://www.facebook.com/reel/123456", "id": "123456"}) is fb


@pytest.mark.parametrize("reservado", ["stories", "explore"])
def test_segmento_reservado_do_instagram_nao_e_perfil(reservado):
    with pytest.raises(URLInvalidaError):
        identificar(f"https://www.instagram.com/{reservado}/p/BQ0eAlwhDrw/")


def test_share_do_instagram_nao_e_perfil_nem_id():
    endereco = identificar("https://www.instagram.com/share/p/BQ0eAlwhDrw/")
    assert endereco.compartilhamento and endereco.id_externo is None


def test_perfil_do_instagram_parecido_com_segmento_reservado():
    assert identificar("https://www.instagram.com/share.me/reel/Chunk8-jurw/").id_externo == "Chunk8-jurw"
