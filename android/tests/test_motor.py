"""Adaptador do yt-dlp no Android, sem rede: catálogo, inspeção, playlists e mensagens."""

import importlib.util
import json
from pathlib import Path
from types import SimpleNamespace

from yt_dlp.extractor.youtube import YoutubeIE
from yt_dlp.networking.common import RequestDirector
from yt_dlp.networking.exceptions import TransportError
from yt_dlp.utils import DownloadError

CAMINHO = Path(__file__).resolve().parents[1] / "app/src/main/python/motor_android.py"
ESPECIFICACAO = importlib.util.spec_from_file_location("motor_android", CAMINHO)
motor = importlib.util.module_from_spec(ESPECIFICACAO)
ESPECIFICACAO.loader.exec_module(motor)

YT = "https://rr1---sn.googlevideo.com/v"
FB = "https://video.fna.fbcdn.net/v.mp4"


def formato(id_, largura=0, altura=0, audio="none", tamanho=0, url=YT, **extras):
    return {
        "format_id": id_,
        "vcodec": "avc1" if largura else "none",
        "acodec": audio,
        "width": largura,
        "height": altura,
        "ext": "mp4" if largura else "m4a",
        "filesize": tamanho,
        "url": url,
        "protocol": "https",
        **extras,
    }


class Extrator:
    """Substitui o YoutubeDL: devolve `info` e registra as opções recebidas."""
    opcoes = None

    def __init__(self, info, erro=None):
        self.info, self.erro = info, erro

    def __call__(self, opcoes):
        Extrator.opcoes = opcoes
        self.progresso = (opcoes.get("progress_hooks") or [None])[0]
        return self

    def __enter__(self):
        return self

    def __exit__(self, *_):
        pass

    def extract_info(self, *_args, **_opcoes):
        if self.erro:
            raise self.erro
        return self.info

    def urlopen(self, _pedido):
        raise AssertionError("O extrator simulado não usa rede")

    def dl(self, caminho, dados):
        quantidade = dados.get("filesize") or 10
        if self.progresso:
            self.progresso({"status": "downloading", "downloaded_bytes": quantidade, "total_bytes": quantidade})
        Path(caminho).write_bytes(b"\0" * quantidade)
        return True, True


def usar(monkeypatch, info=None, erro=None):
    extrator = Extrator(info, erro)
    monkeypatch.setattr(motor, "YoutubeDL", extrator)
    motor._CACHE.clear()
    return extrator


def test_catalogo_por_qualidade_ate_1080_sem_drm():
    aac = formato("aac", audio="mp4a", tamanho=40)
    separado = formato("avc", 1920, 1080, tamanho=100)
    junto = formato("hd", 1280, 720, audio="mp4a", tamanho=80)
    vertical = formato("retrato", 360, 640, audio="mp4a")
    info = {"duration": 60, "formats": [
        aac, formato("4k", 3840, 2160), separado, junto, vertical, formato("protegido", 640, 480, has_drm=True),
    ]}

    catalogo = motor._catalogo(info, "youtube")

    assert list(catalogo) == ["1080", "720", "360", "mp3"]
    assert catalogo["1080"][1] == [separado, aac]
    assert catalogo["1080"][0]["tamanho"] == 140
    assert catalogo["360"][0]["pixels_altura"] == 640
    assert catalogo["mp3"][0]["tamanho"] == 2_400_000


def test_fluxo_fora_da_cdn_da_origem_nao_entra():
    local = formato("x", 1280, 720, audio="mp4a", url="https://127.0.0.1/v.mp4")
    assert motor._catalogo({"formats": [local]}, "youtube") == {}


def test_vp9_nao_vira_mp4_e_progressivo_desconhecido_vai_para_inspecao():
    vp9 = formato("dash", 1280, 720, url=FB, vcodec="vp09.00.31")
    aac = formato("a", audio="mp4a.40.5", url=FB)
    sd = {"format_id": "sd", "ext": "mp4", "protocol": "https", "url": FB, "tbr": 300}
    info = {"formats": [aac, vp9, sd]}

    assert list(motor._catalogo(info, "facebook")) == ["mp3"]
    assert [f["id"] for f in motor._para_sondar(info, "facebook")] == ["sd"]

    # Caso real do Facebook: a inspeção mostra H.264 400×224 com AAC.
    sondagem = {"sd": {"vcodec": "h264", "acodec": "aac", "width": 400, "height": 224}}
    catalogo = motor._catalogo(info, "facebook", sondagem)
    assert list(catalogo) == ["224", "mp3"]
    assert catalogo["224"][0]["codecs_confirmados"] is True


def test_reel_sem_audio_gera_mp4_mudo():
    info = {"formats": [formato("v", 720, 1280, url="https://scontent.cdninstagram.com/v.mp4")]}
    resumo, partes = motor._catalogo(info, "instagram")["720"]
    assert resumo["sem_audio"] is True and len(partes) == 1


def test_politica_ate_n_escolhe_a_maior_permitida():
    catalogo = {"1080": "a", "720": "b", "360": "c", "mp3": "d"}
    assert motor._plano(catalogo, "ate-720") == "b"
    assert motor._plano(catalogo, "ate-240") is None
    assert motor._plano(catalogo, "mp3") == "d"


def test_consulta_restringe_extratores_e_confere_destino(monkeypatch):
    usar(monkeypatch, {"title": "Vídeo", "webpage_url": "https://www.tiktok.com/@a/video/1",
                       "thumbnail": "https://p16.tiktokcdn.com/x.jpg", "formats": []})
    resposta = json.loads(motor.consultar("https://vm.tiktok.com/ZMabc/", "tiktok", "qjs", "cache"))
    assert Extrator.opcoes["allowed_extractors"] == ["tiktok", r"vm\.tiktok"]
    assert resposta["miniatura"] == "https://p16.tiktokcdn.com/x.jpg"

    usar(monkeypatch, {"title": "Vídeo", "webpage_url": "https://evil.example/v", "formats": []})
    resposta = json.loads(motor.consultar("https://vm.tiktok.com/ZMabc/", "tiktok", "qjs", "cache"))
    assert "fora da origem" in resposta["erro"]


def test_tiktok_destino_confirmado_sem_parametros(monkeypatch):
    curto = "https://vm.tiktok.com/ZMabc/"
    destino = "https://www.tiktok.com/@perfil/video/123456789"
    info = {"title": "t", "id": "123456789", "webpage_url": destino + "?token=teste", "formats": []}
    usar(monkeypatch, info)
    resposta = json.loads(motor.consultar(curto, "tiktok", "q", "c"))
    assert resposta["origem_resolvida"] == destino
    for alteracao in ({"id": "987654321"}, {"id": None}, {"webpage_url": curto},
                      {"webpage_url": destino.replace("https://", "https://u:p@")},
                      {"webpage_url": destino.replace(".com/", ".com:8443/")},
                      {"webpage_url": destino.replace("www.tiktok.com", "evil.example")}):
        assert motor._destino_tiktok({**info, **alteracao}) == ""


def test_tiktok_download_recusa_identidade_divergente_antes_de_transferir(monkeypatch, tmp_path):
    destino = "https://www.tiktok.com/@perfil/video/123456789"
    info = {"title": "t", "id": "123456789", "webpage_url": destino,
            "formats": [formato("h264", 576, 1024, audio="mp4a", tamanho=10, url="https://v16.tiktokcdn.com/v")]}
    usar(monkeypatch, info)
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    caminho = tmp_path / "v"
    args = (destino, "tiktok", "q", "c", "576", sem_sondagem(), json.dumps([str(caminho)]), observador)
    assert "não corresponde" in json.loads(motor.baixar(*args, "987654321"))["erro"]
    assert not caminho.exists()
    assert json.loads(motor.baixar(*args, "123456789"))["trilhas"] == 1
    assert caminho.stat().st_size == 10


def test_miniatura_de_outro_dominio_e_descartada(monkeypatch):
    usar(monkeypatch, {"title": "t", "webpage_url": "https://x.com/i/status/1", "thumbnail": "https://example.com/x.jpg"})
    assert json.loads(motor.consultar("https://x.com/i/status/1", "twitter", "q", "c"))["miniatura"] is None


def test_publicacao_com_varios_itens_e_recusada(monkeypatch):
    usar(monkeypatch, {"_type": "playlist", "title": "Carrossel", "entries": [{}, {}],
                       "webpage_url": "https://www.instagram.com/p/x/"})
    assert "vários itens" in json.loads(motor.consultar("https://www.instagram.com/p/x/", "instagram", "q", "c"))["erro"]


def test_catalogar_usa_a_consulta_guardada(monkeypatch):
    info = {"title": "t", "webpage_url": "https://www.facebook.com/watch/?v=1",
            "formats": [{"format_id": "sd", "ext": "mp4", "protocol": "https", "url": FB}]}
    usar(monkeypatch, info)
    url = "https://www.facebook.com/watch/?v=1"
    consulta = json.loads(motor.consultar(url, "facebook", "q", "c"))
    assert consulta["sondar"][0]["id"] == "sd"
    sondagens = json.dumps({"sd": {"vcodec": "h264", "acodec": "aac", "width": 400, "height": 224}})
    opcoes = json.loads(motor.catalogar(url, "facebook", sondagens))["opcoes"]
    assert [o["id"] for o in opcoes] == ["224", "mp3"]
    assert "novamente" in json.loads(motor.catalogar("https://outra", "facebook", "{}"))["erro"]


def test_download_pela_politica_informa_a_opcao_produzida(monkeypatch, tmp_path):
    aac = formato("aac", audio="mp4a", tamanho=40)
    video = formato("avc", 1280, 720, tamanho=100, http_headers={"Referer": "origem"})
    usar(monkeypatch, {"title": "t", "webpage_url": "https://www.youtube.com/watch?v=x", "formats": [aac, video]})
    medidas = []
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *d: medidas.append(d))
    caminhos = json.dumps([str(tmp_path / "v"), str(tmp_path / "a")])

    resposta = json.loads(motor.baixar("https://www.youtube.com/watch?v=x", "youtube", "q", "c",
                                       "ate-1080", sem_sondagem(), caminhos, observador))

    tempos = resposta.pop("tempos_ms")
    assert set(tempos) == {"extracao", "transferencia"}
    assert all(isinstance(ms, int) and ms >= 0 for ms in tempos.values())
    assert resposta == {"trilhas": 2, "opcao": "720", "sem_audio": False, "codecs_confirmados": True}
    assert (tmp_path / "v").stat().st_size == 100

    resposta = json.loads(motor.baixar("https://www.youtube.com/watch?v=x", "youtube", "q", "c",
                                       "ate-480", sem_sondagem(), caminhos, observador))
    assert resposta["erro"] == "Nenhuma qualidade compatível até 480p."


def test_cancelamento_durante_a_trilha_nao_e_tratado_como_falha_de_disco(monkeypatch, tmp_path):
    usar(monkeypatch, {"title": "t", "webpage_url": "https://www.youtube.com/watch?v=x",
                       "formats": [formato("hd", 1280, 720, audio="mp4a", tamanho=10)]})
    cancelado = {"valor": False}

    def dl(self, caminho, dados):
        cancelado["valor"] = True
        self.progresso({"status": "downloading", "downloaded_bytes": 1, "total_bytes": 100})
        raise AssertionError("o gancho deveria ter interrompido a trilha")

    monkeypatch.setattr(Extrator, "dl", dl)
    observador = SimpleNamespace(cancelado=lambda: cancelado["valor"], informar=lambda *_: None)
    resposta = json.loads(motor.baixar("https://www.youtube.com/watch?v=x", "youtube", "q", "c", "720", sem_sondagem(),
                                       json.dumps([str(tmp_path / "v")]), observador))
    assert resposta == {"erro": "Transferência cancelada."}
    assert not issubclass(motor.Cancelado, OSError)


def test_cancelamento_na_extracao_impede_nova_tentativa(monkeypatch, tmp_path):
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    pedidos = []
    cancelado = False

    def extrair(self, endereco):
        self._download_webpage_with_retries(endereco, "abcdefghijk", retry_fatal=True)

    def enviar(_diretor, pedido):
        nonlocal cancelado
        pedidos.append(pedido.url)
        cancelado = True
        raise TransportError("timed out")

    monkeypatch.setattr(YoutubeIE, "_real_extract", extrair)
    monkeypatch.setattr(RequestDirector, "send", enviar)
    observador = SimpleNamespace(cancelado=lambda: cancelado, informar=lambda *_: None)
    saida = tmp_path / "trilha"
    resposta = json.loads(motor.baixar(url, "youtube", "q", None, "720", sem_sondagem(),
                                       json.dumps([str(saida)]), observador))

    assert pedidos == [url]
    assert resposta == {"erro": "Transferência cancelada."}
    assert not saida.exists()


def test_playlist_lista_itens_disponiveis_e_indisponiveis(monkeypatch):
    usar(monkeypatch, {
        "title": "Curso", "channel": "Canal", "playlist_count": 3,
        "webpage_url": "https://www.youtube.com/playlist?list=PLx",
        "entries": [
            {"id": "aaaaaaaaaaa", "title": "Aula 1", "duration": 60,
             "thumbnails": [{"url": "https://i.ytimg.com/vi/a/hq.jpg"}, {"url": "https://evil.example/x.jpg"}]},
            {"id": "bbbbbbbbbbb", "title": "[Private video]"},
            {"id": "aaaaaaaaaaa", "title": "Aula 1"},
        ],
    })
    resposta = json.loads(motor.consultar_playlist("https://www.youtube.com/playlist?list=PLx", "q", "c"))
    assert [(i["posicao"], i["disponivel"]) for i in resposta["itens"]] == [(1, True), (2, False), (3, True)]
    assert resposta["itens"][0]["miniatura"] == "https://i.ytimg.com/vi/a/hq.jpg"
    assert resposta["parcial"] is False and resposta["total"] == 3
    assert Extrator.opcoes["extract_flat"] == "in_playlist" and Extrator.opcoes["playlist_items"] == "1:1000"


def test_mensagens_citam_a_origem_e_diferenciam_causas():
    assert motor._mensagem(DownloadError("ERROR: [facebook] 1: No video found. Check if this post is accessible "
                                         "in your browser without being logged-in"), "o Facebook").startswith(
        "O Facebook só libera este conteúdo com login")
    assert "bloqueou" in motor._mensagem(DownloadError("Your IP address is blocked from accessing this post"), "o TikTok")
    sem_espaco = OSError(28, "No space left on device")
    assert "Espaço insuficiente" in motor._mensagem(sem_espaco)
    # Mensagem real do yt-dlp 2026.11.23 com o aparelho em modo avião.
    assert "conectar com o YouTube" in motor._mensagem(DownloadError(
        "ERROR: [youtube] aqz-KE-bpKQ: Unable to download API page: [Errno 7] No address associated with hostname "
        "(caused by TransportError('[Errno 7] No address associated with hostname'))"
    ))
    assert "desatualizado" in motor._mensagem(DownloadError("ERROR: Some unexpected extractor failure"), "o X")


def test_sanitizacao_omite_credenciais_e_cabecalhos():
    texto = motor._sanitizar(
        "GET https://u:p@rr1.googlevideo.com/v?sig=1 | Cookie: SID=a | usou Bearer abc.def | token=9&x=1"
    )
    assert texto == "GET https://rr1.googlevideo.com/… | Cookie: [omitido]| usou Bearer [omitido] | token=[omitido]&x=1"


def test_download_extrai_de_novo_na_mesma_instancia(monkeypatch, tmp_path):
    # Cookies de extração (TikTok) só valem na instância que extraiu.
    info = {"title": "t", "webpage_url": "https://www.tiktok.com/@a/video/1",
            "formats": [formato("h264", 576, 1024, audio="mp4a", tamanho=10, url="https://v16.tiktokcdn.com/v")]}
    extrator = usar(monkeypatch, info)
    chamadas = []
    original = Extrator.extract_info
    monkeypatch.setattr(Extrator, "extract_info", lambda self, *a, **k: chamadas.append(self) or original(self, *a, **k))
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    resposta = json.loads(motor.baixar("https://www.tiktok.com/@a/video/1", "tiktok", "q", "c", "576", sem_sondagem(),
                                       json.dumps([str(tmp_path / "v")]), observador))
    assert resposta["trilhas"] == 1 and chamadas == [extrator]


def test_erro_de_rede_fora_de_downloaderror_vira_mensagem(monkeypatch, tmp_path):
    from yt_dlp.networking.exceptions import HTTPError

    class Resposta:
        status, reason, headers = 403, "Forbidden", {}
        url = "https://v16.tiktokcdn.com/v"

    usar(monkeypatch, {"title": "t", "webpage_url": "https://www.tiktok.com/@a/video/1",
                       "formats": [formato("h264", 576, 1024, audio="mp4a", url="https://v16.tiktokcdn.com/v")]})
    monkeypatch.setattr(Extrator, "dl", lambda self, c, d: (_ for _ in ()).throw(HTTPError(Resposta())))
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    resposta = json.loads(motor.baixar("https://www.tiktok.com/@a/video/1", "tiktok", "q", "c", "576", sem_sondagem(),
                                       json.dumps([str(tmp_path / "v")]), observador))
    assert resposta["erro"] == "O TikTok recusou a transferência. Tente novamente mais tarde."


def test_yt_dlp_nao_conecta_a_rede_local():
    import threading
    from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

    class Vazio(BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200)
            self.send_header("Content-Length", "0")
            self.end_headers()

        def log_message(self, *args):
            pass

    httpd = ThreadingHTTPServer(("127.0.0.1", 0), Vazio)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    try:
        url = f"http://127.0.0.1:{httpd.server_address[1]}/"
        with motor._motor("qjs", None, "youtube") as ydl:
            try:
                ydl.urlopen(url)
                raise AssertionError("conectou à rede local")
            except Exception as erro:  # noqa: BLE001
                assert "fora da internet pública" in str(erro)
                assert motor._mensagem(erro, "o YouTube") == "O link levou a um endereço da rede local, que não é aceito."
        # Fora de uma extração, o processo conecta normalmente.
        import urllib.request
        assert urllib.request.urlopen(url, timeout=5).status == 200
    finally:
        httpd.shutdown()
        httpd.server_close()


def test_ip_publico():
    for ip in ("127.0.0.1", "10.1.2.3", "192.168.0.1", "169.254.169.254", "100.64.0.1", "::1", "fe80::1",
               "fd00::1", "::ffff:10.0.0.1", "2002:0a00:0001::1", "64:ff9b::7f00:1", "224.0.0.1"):
        assert not motor._ip_publico(ip), ip
    for ip in ("8.8.8.8", "157.240.12.35", "2a03:2880:f12f:83:face:b00c::25de", "64:ff9b::808:808"):
        assert motor._ip_publico(ip), ip


def test_playlist_no_limite_so_e_parcial_se_faltarem_itens(monkeypatch):
    def playlist(quantidade, total):
        return {"_type": "playlist", "title": "Grande", "playlist_count": total,
                "webpage_url": "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
                "entries": [{"id": f"v{n:010d}", "title": f"V{n}"} for n in range(1, quantidade + 1)]}

    url = "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"
    for quantidade, total, parcial in ((1000, 1000, False), (1000, 2500, True), (1000, None, True), (10, 10, False)):
        usar(monkeypatch, playlist(quantidade, total))
        resposta = json.loads(motor.consultar_playlist(url, "qjs", None))
        assert (len(resposta["itens"]), resposta["parcial"]) == (quantidade, parcial), (quantidade, total)


def sem_sondagem():
    def inesperada(_):
        raise AssertionError("não deveria sondar codecs já declarados")
    return SimpleNamespace(sondar=inesperada)


def test_sondagem_e_download_usam_a_mesma_extracao(monkeypatch, tmp_path):
    url = "https://www.facebook.com/watch/?v=1"
    info = {"title": "t", "webpage_url": url, "formats": [
        {"format_id": "sd", "ext": "mp4", "protocol": "https", "url": FB, "filesize": 20},
    ]}
    extrator = usar(monkeypatch, info)
    chamadas = []
    original = Extrator.extract_info
    monkeypatch.setattr(Extrator, "extract_info", lambda self, *a, **k: chamadas.append(self) or original(self, *a, **k))

    def sondar(fluxos):
        assert chamadas == [extrator]
        assert json.loads(fluxos)[0]["url"] == FB
        return json.dumps({"sd": {"vcodec": "h264", "acodec": "aac", "width": 400, "height": 224}})

    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    resposta = json.loads(motor.baixar(url, "facebook", "q", "c", "224", SimpleNamespace(sondar=sondar),
                                       json.dumps([str(tmp_path / "v")]), observador))
    assert resposta["trilhas"] == 1
    assert resposta["codecs_confirmados"]
    assert chamadas == [extrator]
    assert (tmp_path / "v").stat().st_size == 20


def test_cancelamento_na_sondagem_impede_transferencia(monkeypatch, tmp_path):
    url = "https://www.facebook.com/watch/?v=1"
    usar(monkeypatch, {"title": "t", "webpage_url": url, "formats": [
        {"format_id": "sd", "ext": "mp4", "protocol": "https", "url": FB},
    ]})
    cancelado = False

    def sondar(_):
        nonlocal cancelado
        cancelado = True
        return "{}"

    observador = SimpleNamespace(cancelado=lambda: cancelado, informar=lambda *_: None)
    resposta = json.loads(motor.baixar(url, "facebook", "q", "c", "mp3", SimpleNamespace(sondar=sondar),
                                       json.dumps([str(tmp_path / "v")]), observador))
    assert resposta == {"erro": "Transferência cancelada."}
    assert not (tmp_path / "v").exists()
