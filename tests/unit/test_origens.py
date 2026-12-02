"""Reconhecimento, normalização e recusa de endereços das cinco origens."""

import pytest

from mediaflow.exceptions import URLInvalidaError
from mediaflow.services.motor.origens import (
    ORIGENS, OrigemDivergente, confirmar_destino, host_permitido, identificar,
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
    "https://www.facebook.com/share/v/1ABCdef/",
    "https://fb.watch/abcDEF123/",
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
    ("https://www.instagram.com/explore/", "Informe o link de um Reel ou de uma publicação (instagram.com/reel/… ou /p/…)."),
    ("https://x.com/home", "Informe o link de uma publicação do X (x.com/perfil/status/…)."),
    ("https://www.tiktok.com/@perfil/photo/7059698374567611694",
     "Informe o link de um vídeo do TikTok (tiktok.com/@perfil/video/… ou vm.tiktok.com/…)."),
])
def test_endereco_invalido_mantem_orientacao_generica(url, esperada):
    with pytest.raises(URLInvalidaError) as erro:
        identificar(url)
    assert str(erro.value) == esperada


def test_mix_dentro_de_link_de_video_continua_baixando_so_o_video():
    endereco = identificar(f"https://www.youtube.com/watch?v={V}&list=RDVOuhmflRyto&start_radio=1")
    assert (endereco.tipo, endereco.url) == ("video", f"https://www.youtube.com/watch?v={V}")
