"""Adaptador do yt-dlp no Android, sem rede: catálogo, inspeção, playlists e mensagens."""

import importlib.util
import json
from pathlib import Path
from types import SimpleNamespace
from xml.etree import ElementTree

import pytest
from yt_dlp import YoutubeDL
from yt_dlp.extractor.youtube import YoutubeIE
from yt_dlp.networking.common import RequestDirector
from yt_dlp.networking.exceptions import TransportError
from yt_dlp.utils import DownloadError, determine_protocol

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


def test_catalogo_por_qualidade_sem_drm():
    aac = formato("aac", audio="mp4a", tamanho=40)
    separado = formato("avc", 1920, 1080, tamanho=100)
    junto = formato("hd", 1280, 720, audio="mp4a", tamanho=80)
    vertical = formato("retrato", 360, 640, audio="mp4a")
    info = {"duration": 60, "formats": [
        aac, formato("4k", 3840, 2160), separado, junto, vertical, formato("protegido", 640, 480, has_drm=True),
    ]}

    catalogo = motor._catalogo(info, "youtube")

    assert list(catalogo) == ["2160", "1080", "720", "360", "mp3", "m4a"]
    assert catalogo["1080"][1] == [separado, aac]
    assert catalogo["1080"][0]["tamanho"] == 140
    assert catalogo["360"][0]["pixels_altura"] == 640
    assert catalogo["mp3"][0]["tamanho"] == 2_400_000


def test_fluxo_fora_da_cdn_da_origem_nao_entra():
    local = formato("x", 1280, 720, audio="mp4a", url="https://127.0.0.1/v.mp4")
    assert motor._catalogo({"formats": [local]}, "youtube") == {}


def test_vp9_720_supera_h264_menor_e_progressivo_desconhecido_vai_para_inspecao():
    vp9 = formato("dash", 1280, 720, url=FB, vcodec="vp09.00.31")
    aac = formato("a", audio="mp4a.40.5", url=FB)
    sd = {"format_id": "sd", "ext": "mp4", "protocol": "https", "url": FB, "tbr": 300}
    info = {"formats": [aac, vp9, sd]}

    assert list(motor._catalogo(info, "facebook")) == ["720", "mp3", "m4a"]
    assert [f["id"] for f in motor._para_sondar(info, "facebook")] == ["sd"]

    # Caso real do Facebook: a inspeção mostra H.264 400×224 com AAC.
    sondagem = {"sd": {"vcodec": "h264", "acodec": "aac", "width": 400, "height": 224}}
    catalogo = motor._catalogo(info, "facebook", sondagem)
    assert list(catalogo) == ["720", "224", "mp3", "m4a"]
    assert catalogo["720"][0]["codec"] == "vp9" and "codec" not in catalogo["224"][0]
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
    assert resposta == {"trilhas": 2, "opcao": "720", "sem_audio": False,
                        "audio_do_video": False, "codecs_confirmados": True}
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
    # Um endereço novo costuma passar: a fila tenta de novo.
    assert resposta["motivo"] == "recusa"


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


def test_consulta_cancelada_interrompe_antes_da_proxima_requisicao(monkeypatch):
    extrator = usar(monkeypatch)
    cancelado = False

    def extrair(*_args, **_opcoes):
        nonlocal cancelado
        cancelado = True
        extrator.urlopen("https://www.youtube.com/")

    monkeypatch.setattr(extrator, "extract_info", extrair)
    observador = SimpleNamespace(cancelado=lambda: cancelado)
    resposta = motor.consultar("https://www.youtube.com/watch?v=abcdefghijk", "youtube", "q", "c", observador)
    assert json.loads(resposta) == {"erro": "Consulta cancelada."}
    assert not motor._CACHE


def test_consulta_recente_de_uso_unico(monkeypatch, tmp_path):
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    info = {"id": "abcdefghijk", "title": "t", "formats": [formato("aac", audio="mp4a", tamanho=40)]}
    extrator = usar(monkeypatch, info)
    motor.consultar(url, "youtube", "q", "c")
    assert motor._consulta_recente(url, "youtube", "ate-720") is None
    assert motor._consulta_recente(url, "facebook", "mp3") is None
    extrator.erro = AssertionError("segunda extração")
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    destino = tmp_path / "a"
    resposta = motor.baixar(url, "youtube", "q", "c", "mp3", sem_sondagem(), json.dumps([str(destino)]), observador)
    assert json.loads(resposta)["trilhas"] == 1
    assert destino.stat().st_size == 40
    assert motor._consulta_recente(url, "youtube", "mp3") is None


def test_renova_sem_reutilizar_parcial(monkeypatch, tmp_path):
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    info = {"id": "abcdefghijk", "title": "t", "formats": [formato("aac", audio="mp4a", tamanho=40)]}
    extrator = usar(monkeypatch, info)
    motor.consultar(url, "youtube", "q", "c")
    tentativas = []

    def baixar(caminho, dados):
        tentativas.append(caminho)
        if len(tentativas) == 1:
            Path(caminho + ".part").write_bytes(b"incompleto")
            raise DownloadError("HTTP Error 403: Forbidden")
        return Extrator.dl(extrator, caminho, dados)

    monkeypatch.setattr(extrator, "dl", baixar)
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    destino = tmp_path / "a"
    resposta = motor.baixar(url, "youtube", "q", "c", "mp3", sem_sondagem(), json.dumps([str(destino)]), observador)
    assert json.loads(resposta)["trilhas"] == 1
    assert len(tentativas) == 2
    assert list(tmp_path.iterdir()) == [destino]


def test_cache_rejeita_identidade_divergente_e_expiracao(monkeypatch):
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    usar(monkeypatch)
    motor._guardar(url, "youtube", {"id": "abcdefghijx"})
    assert motor._consulta_recente(url, "youtube", "mp3") is None
    motor._guardar(url, "youtube", {"id": "abcdefghijk"})
    depois = motor.time.monotonic() + 61
    monkeypatch.setattr(motor.time, "monotonic", lambda: depois)
    assert motor._consulta_recente(url, "youtube", "mp3") is None


def test_reconsulta_nao_estende_validade_nem_consume_download(monkeypatch):
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    info = {"id": "abcdefghijk", "title": "original", "formats": [formato("aac", audio="mp4a")]}
    extrator = usar(monkeypatch, info)
    agora = 100
    monkeypatch.setattr(motor.time, "monotonic", lambda: agora)
    primeira = motor.consultar(url, "youtube", "q", "c")
    extrator.info = dict(info, title="atualizado")
    agora = 129
    assert motor.consultar(url, "youtube", "q", "c") == primeira
    cancelado = SimpleNamespace(cancelado=lambda: True)
    assert "erro" in json.loads(motor.consultar(url, "youtube", "q", "c", cancelado))
    agora = 130
    assert json.loads(motor.consultar(url, "youtube", "q", "c"))["titulo"] == "atualizado"
    assert motor._consulta_recente(url, "youtube", "mp3") is extrator.info
    assert motor._consulta_recente(url, "youtube") is None
    assert json.loads(motor.catalogar(url, "youtube", "{}"))["opcoes"]


def test_qualidade_alta_respeita_codec_dimensoes_e_limite():
    aac = formato("a", audio="mp4a.40.2")
    vp9 = formato("v", 2160, 3840, vcodec="vp09.00.51", ext="webm", fps=30)
    rapido = dict(vp9, fps=60, format_id="rapido")
    av1 = formato("8k", 7680, 4320, vcodec="av01.0.16M.08")
    info = {"formats": [aac, vp9, rapido, av1, formato("grande", 3840, 2161), formato("hd", 1920, 1080)]}
    catalogo = motor._catalogo(info, "youtube")
    assert list(catalogo) == ["2160", "1080", "mp3", "m4a"]
    assert motor._plano(catalogo, "4320") is None
    assert catalogo["2160"][0]["codec"] == "vp9"
    assert catalogo["2160"][1] == [rapido, aac]
    filtrado = motor._catalogo(info, "youtube", compativel=lambda codec, w, h: codec == "vp9" and w == 2160 and h == 3840)
    assert motor._plano(filtrado, "ate-2160") == catalogo["2160"]
    assert motor._plano(filtrado, "4320") is None
    assert "2160" not in motor._catalogo({"formats": [vp9]}, "youtube")


def test_qualidade_alta_envia_fps_antes_de_ordenar():
    aac = formato("a", audio="mp4a.40.2")
    lento = formato("v", 2160, 3840, vcodec="vp09.00.51", ext="webm", fps=30)
    rapido = dict(lento, fps=60, format_id="rapido")
    sem_fps = dict(lento, fps=None, format_id="sem")
    consultas = []

    def compativel(codec, w, h, fps):
        consultas.append(fps)
        return fps <= 30

    catalogo = motor._catalogo({"formats": [aac, rapido, lento, sem_fps]}, "youtube", compativel=compativel)
    assert catalogo["2160"][1] == [lento, aac]
    assert sorted(consultas) == [0.0, 30.0, 60.0]


def vp9_e_h264(origem="youtube", **extras):
    """VP9 em 1080p e 480p com H.264 combinado em 720p, como no Reel real do Instagram."""
    url = MIDIA_POR_ORIGEM[origem]
    return [formato("a", audio="mp4a.40.5", url=url),
            formato("v480", 480, 854, url=url, vcodec="vp09.00.30.08"),
            formato("v1080", 1080, 1920, url=url, vcodec="vp09.00.40.08", **extras),
            formato("h720", 720, 1280, audio="aac", url=url)]


@pytest.mark.parametrize("origem", ["youtube", "instagram", "tiktok", "facebook", "twitter"])
def test_vp9_ate_1080_so_entra_acima_do_h264(origem):
    formatos = vp9_e_h264(origem)
    catalogo = motor._catalogo({"formats": formatos}, origem, None, lambda *_: True)
    if origem == "tiktok":  # a faixa separada é a música do post: não acompanha o VP9
        assert list(catalogo) == ["720", "mp3", "m4a"]
        return
    assert list(catalogo) == ["1080", "720", "mp3", "m4a"]
    resumo, partes = catalogo["1080"]
    assert (resumo["codec"], resumo["largura"], resumo["pixels_altura"]) == ("vp9", 1080, 1920)
    assert resumo["codecs_confirmados"] and not resumo["sem_audio"]
    assert [f["format_id"] for f in partes] == ["v1080", "a"]
    assert "codec" not in catalogo["720"][0] and catalogo["720"][1] == [formatos[3]]

    # H.264 compatível na mesma qualidade continua preferido, mesmo com menos quadros por segundo.
    h1080 = formato("h1080", 1080, 1920, url=MIDIA_POR_ORIGEM[origem], fps=30)
    formatos[2]["fps"] = 60
    catalogo = motor._catalogo({"formats": [*formatos, h1080]}, origem, None, lambda *_: True)
    assert list(catalogo) == ["1080", "720", "mp3", "m4a"]
    assert catalogo["1080"][1][0] == h1080 and "codec" not in catalogo["1080"][0]


def test_vp9_ate_1080_exige_decodificador_para_dimensoes_e_fps():
    info = {"formats": vp9_e_h264(ext="webm", fps=60)}
    consultas = []

    def compativel(codec, largura, altura, fps):
        consultas.append((codec, largura, altura, fps))
        return codec == "h264" or fps <= 30

    assert list(motor._catalogo(info, "youtube", None, compativel)) == ["720", "mp3", "m4a"]
    assert ("vp9", 1080, 1920, 60.0) in consultas
    assert list(motor._catalogo(info, "youtube", None, lambda codec, *_: codec == "h264")) == ["720", "mp3", "m4a"]
    info["formats"].append(dict(info["formats"][2], format_id="v30", fps=30))
    assert motor._catalogo(info, "youtube", None, compativel)["1080"][1][0]["format_id"] == "v30"


def test_vp9_ate_1080_sem_h264_viavel():
    so_vp9 = vp9_e_h264()[:3]
    assert list(motor._catalogo({"formats": so_vp9}, "youtube")) == ["1080", "480", "mp3", "m4a"]
    # O aparelho não decodifica o H.264 em 1080p: o VP9 da mesma qualidade entra.
    info = {"formats": [*so_vp9, formato("h1080", 1080, 1920)]}
    catalogo = motor._catalogo(info, "youtube", None, lambda codec, *_: codec == "vp9")
    assert catalogo["1080"][0]["codec"] == "vp9"
    # Uma versão H.264 compatível basta, ainda que outra, com mais quadros, não seja.
    info["formats"] += [dict(info["formats"][3], format_id="h60", fps=60)]
    catalogo = motor._catalogo(info, "youtube", None, lambda codec, w, h, fps: fps < 60)
    assert "codec" not in catalogo["1080"][0]


def test_vp9_ate_1080_nao_libera_outros_codecs_nem_audio():
    aac, _, vp9, h264 = vp9_e_h264()
    for codec in ("av01.0.08M.08", "hvc1.1.6.L120.90", "h265"):
        catalogo = motor._catalogo({"formats": [aac, dict(vp9, vcodec=codec), h264]}, "youtube")
        assert list(catalogo) == ["720", "mp3", "m4a"], codec
    # Áudio presente e incompatível, ou desconhecido, não vira vídeo mudo.
    opus = formato("o", audio="opus", ext="webm")
    assert list(motor._catalogo({"formats": [opus, vp9]}, "youtube")) == ["mp3"]
    assert "1080" not in motor._catalogo({"formats": [dict(vp9, acodec=None)]}, "youtube")
    # Publicação muda: o VP9 em MP4 sai sem áudio, só acima do H.264 disponível.
    mudo = dict(h264, acodec="none")
    catalogo = motor._catalogo({"formats": [vp9, mudo]}, "youtube")
    assert list(catalogo) == ["1080", "720"]
    assert all(resumo["sem_audio"] and len(partes) == 1 for resumo, partes in catalogo.values())


def test_vp9_ate_1080_no_download_e_na_politica(monkeypatch, tmp_path):
    formatos = [dict(f, filesize=10) for f in vp9_e_h264()]
    h1080 = formato("h1080", 1080, 1920, tamanho=10)
    v720 = dict(formatos[2], format_id="v720", width=720, height=1280)
    h360 = formato("h360", 360, 640, audio="aac", tamanho=10)
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    sondador = SimpleNamespace(compativel=lambda *_: True)
    caminhos = json.dumps([str(tmp_path / "v"), str(tmp_path / "a")])

    def baixar(lista, opcao):
        usar(monkeypatch, {"formats": lista})
        return json.loads(motor.baixar("https://www.youtube.com/watch?v=x", "youtube", "q", "c",
                                       opcao, sondador, caminhos, observador))

    for opcao in ("1080", "ate-1080", "ate-2160"):
        resposta = baixar(formatos, opcao)
        assert (resposta["opcao"], resposta["codec"], resposta["trilhas"]) == ("1080", "vp9", 2)
        assert (resposta["largura"], resposta["pixels_altura"]) == (1080, 1920)
    resposta = baixar(formatos, "ate-720")
    assert resposta["opcao"] == "720" and "codec" not in resposta
    # O H.264 de 1080p não cabe em "ate-720": o VP9 de 720p supera o H.264 de 360p.
    resposta = baixar([formatos[0], h1080, v720, h360], "ate-720")
    assert (resposta["opcao"], resposta["codec"]) == ("720", "vp9")


def facebook_progressivo(**sondado):
    """`sd` e `hd` como o extrator os entrega, só com URL e qualidade, e o que o app lê no cabeçalho."""
    with YoutubeDL({"quiet": True}) as ydl:
        info = ydl.process_ie_result({
            "id": "1", "title": "Vídeo", "extractor": "facebook", "extractor_key": "Facebook",
            "webpage_url": "https://www.facebook.com/reel/1",
            "formats": [{"format_id": "sd", "quality": 0, "url": FB}, {"format_id": "hd", "quality": 1, "url": FB}],
        }, download=False)
    hd = {"vcodec": "vp9", "acodec": "aac", "width": 1080, "height": 1920, **sondado}
    return info, {"sd": {"vcodec": "h264", "acodec": "aac", "width": 360, "height": 640}, "hd": hd}


def test_vp9_combinado_do_facebook_entra_depois_da_inspecao(monkeypatch, tmp_path):
    info, lidos = facebook_progressivo()
    assert {f["id"] for f in motor._para_sondar(info, "facebook")} == {"sd", "hd"}
    catalogo = motor._catalogo(info, "facebook", lidos, lambda *_: True)
    assert list(catalogo) == ["1080", "360", "mp3"]
    resumo, partes = catalogo["1080"]
    assert (resumo["codec"], resumo["largura"], resumo["pixels_altura"]) == ("vp9", 1080, 1920)
    assert resumo["codecs_confirmados"] and not resumo["sem_audio"]
    assert [f["format_id"] for f in partes] == ["hd"]

    usar(monkeypatch, info)
    sondador = SimpleNamespace(compativel=lambda *_: True, sondar=lambda _: json.dumps(lidos))
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    caminhos = json.dumps([str(tmp_path / "v"), str(tmp_path / "a")])
    resposta = json.loads(motor.baixar("https://www.facebook.com/reel/1", "facebook", "q", "c",
                                       "1080", sondador, caminhos, observador))
    assert (resposta["opcao"], resposta["codec"], resposta["trilhas"]) == ("1080", "vp9", 1)
    assert resposta["sem_audio"] is False and not (tmp_path / "a").exists()


def test_vp9_combinado_recusa_audio_incompativel_desconhecido_ou_webm():
    for audio in ("opus", "mp3", "mp4a.6B", None):
        info, lidos = facebook_progressivo(acodec=audio)
        # Um AAC separado não substitui o áudio do próprio arquivo.
        info["formats"].append(formato("a", audio="mp4a.40.2", url=FB))
        assert "1080" not in motor._catalogo(info, "facebook", lidos, lambda *_: True), audio
    # Sem trilha de áudio no arquivo, mas com áudio em outra versão: não é vendido como mudo.
    info, lidos = facebook_progressivo(acodec="none")
    assert "1080" not in motor._catalogo(info, "facebook", lidos, lambda *_: True)
    for extras in ({"audio": "opus", "ext": "webm"}, {"audio": "mp4a.40.2", "ext": "webm"},
                   {"audio": "aac", "vcodec": "av01.0.08M.08"}, {"audio": "aac", "vcodec": "hvc1.1.6.L120.90"}):
        video = formato("v", 1080, 1920, **{"vcodec": "vp09.00.40.08", **extras})
        assert "1080" not in motor._catalogo({"formats": [video]}, "youtube"), extras
    # AV1 combinado continua fora também acima de 1080p.
    av1 = formato("v", 2160, 3840, audio="aac", vcodec="av01.0.12M.08")
    assert "2160" not in motor._catalogo({"formats": [av1]}, "youtube")


@pytest.mark.parametrize("origem", motor.ORIGENS)
def test_vp9_combinado_so_supera_h264_compativel(origem):
    url = MIDIA_POR_ORIGEM[origem]
    junto = formato("junto", 1080, 1920, audio="mp4a.40.2", url=url, vcodec="vp09.00.40.08", fps=60)
    h720 = formato("h720", 720, 1280, audio="aac", url=url)
    h1080 = formato("h1080", 1080, 1920, audio="aac", url=url, fps=30)

    catalogo = motor._catalogo({"formats": [junto, h720]}, origem, None, lambda *_: True)
    assert catalogo["1080"][1] == [junto] and catalogo["1080"][0]["codec"] == "vp9"
    assert catalogo["720"][1] == [h720] and "codec" not in catalogo["720"][0]
    # Mesma qualidade: fica o H.264, salvo se o aparelho não o decodificar.
    catalogo = motor._catalogo({"formats": [junto, h1080]}, origem, None, lambda *_: True)
    assert catalogo["1080"][1] == [h1080]
    catalogo = motor._catalogo({"formats": [junto, h1080]}, origem, None, lambda codec, *_: codec == "vp9")
    assert catalogo["1080"][1] == [junto]
    # O decodificador é conferido com as dimensões e a taxa reais.
    assert "1080" not in motor._catalogo({"formats": [junto, h720]}, origem, None, lambda c, w, h, fps: fps <= 30)
    assert "1080" not in motor._catalogo({"formats": [junto, h720]}, origem, None, lambda c, w, h, fps: h <= 1280)


def test_vp9_combinado_nao_substitui_os_planos_existentes():
    aac = formato("a", audio="mp4a.40.2")
    for largura, altura in ((1080, 1920), (2160, 3840)):
        separado = formato("separado", largura, altura, vcodec="vp09.00.40.08", fps=30)
        junto = dict(separado, format_id="junto", acodec="mp4a.40.2", fps=60)
        for lista in ([aac, separado, junto], [junto, separado, aac]):
            assert motor._catalogo({"formats": lista}, "youtube")[str(largura)][1] == [separado, aac]
    av1 = formato("av1", 2160, 3840, vcodec="av01.0.12M.08")
    assert motor._catalogo({"formats": [aac, junto, av1]}, "youtube")["2160"][1] == [av1, aac]


def test_aac_aceita_somente_object_types_aac():
    for codec in ("aac", "mp4a", "mp4a.40.2", "mp4a.40.5", "mp4a.40.29", "MP4A.40.2", "mp4a.67"):
        assert motor._aac({"acodec": codec}), codec
    for codec in ("mp4a.6B", "mp4a.6b", "mp4a.69", "mp4a.40.34", "mp4a.40", "mp4a.40.", "mp4a.a5", "opus", None):
        assert not motor._aac({"acodec": codec}), codec


def test_m4a_exige_aac_isolado_e_preserva_melhor_taxa():
    forte = formato("forte", audio="mp4a.40.2", abr=192, tamanho=333)
    fraco = formato("fraco", audio="aac", abr=96)
    outros = [formato("opus", audio="opus", ext="webm"), formato("junto", 1280, 720, audio="aac")]
    assert "m4a" not in motor._catalogo({"formats": outros}, "youtube")
    catalogo = motor._catalogo({"formats": [forte, fraco, *outros]}, "youtube")
    resumo, partes = catalogo["m4a"]
    assert partes == [forte]
    assert resumo["audio"] and resumo["formato"] == "m4a" and resumo["tamanho"] == 333


def test_download_uhd_filtra_antes_de_baixar_e_informa_codec(monkeypatch, tmp_path):
    info = {"formats": [formato("a", audio="mp4a", tamanho=40),
                        formato("v", 3840, 2160, vcodec="vp9", ext="webm", tamanho=50),
                        formato("8k", 7680, 4320, vcodec="av01.0.16M.08")]}
    usar(monkeypatch, info)
    observador = SimpleNamespace(cancelado=lambda: False, informar=lambda *_: None)
    caminhos = json.dumps([str(tmp_path / "v"), str(tmp_path / "a")])
    sondador = SimpleNamespace(compativel=lambda codec, w, h: codec == "vp9")
    resposta = json.loads(motor.baixar("https://www.youtube.com/watch?v=x", "youtube", "q", "c",
                                       "ate-2160", sondador, caminhos, observador))
    assert resposta["opcao"] == "2160" and resposta["codec"] == "vp9"
    assert (resposta["largura"], resposta["pixels_altura"]) == (3840, 2160)
    assert resposta["trilhas"] == 2


def test_consulta_escolhe_codec_compativel_na_mesma_resolucao(monkeypatch):
    usar(monkeypatch)
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    info = {"formats": [formato("aac", audio="aac"), formato("v", 3840, 2160, vcodec="vp9", ext="webm"),
                        formato("a", 3840, 2160, vcodec="av01.0.12M.08")]}
    motor._guardar(url, "youtube", info)
    sondador = SimpleNamespace(compativel=lambda codec, w, h: codec == "av1")
    opcoes = json.loads(motor.catalogar(url, "youtube", "{}", sondador))["opcoes"]
    assert opcoes[0]["id"] == "2160" and opcoes[0]["codec"] == "av1"


# Um host de mídia de cada origem: as regras do catálogo valem para todas.
MIDIA_POR_ORIGEM = {
    "youtube": YT,
    "instagram": "https://scontent.cdninstagram.com/v.mp4",
    "tiktok": "https://v16.tiktokcdn.com/v.mp4",
    "facebook": FB,
    "twitter": "https://video.twimg.com/v.mp4",
}


@pytest.mark.parametrize("origem", motor.ORIGENS)
def test_catalogo_uhd_fps_e_m4a_em_cada_origem(origem):
    """Formatos simulados: prova a regra, não que a origem publique essas versões."""
    url = MIDIA_POR_ORIGEM[origem]
    aac = formato("a", audio="mp4a.40.2", url=url)
    lento = formato("v30", 3840, 2160, url=url, vcodec="av01.0.12M.08", fps=30)
    rapido = dict(lento, format_id="v60", fps=60)
    sem_taxa = formato("h", 2560, 1440, url=url, audio="aac")
    info = {"formats": [aac, lento, rapido, sem_taxa]}

    catalogo = motor._catalogo(info, origem, None, lambda codec, w, h, fps: fps <= 30)

    if origem == "tiktok":  # a faixa separada é a música do post, e não o áudio do vídeo
        assert list(catalogo) == ["1440", "mp3", "m4a"]
        assert catalogo["m4a"][1] == [sem_taxa]
        return
    assert list(catalogo) == ["2160", "1440", "mp3", "m4a"]
    assert catalogo["2160"][1] == [lento, aac]
    assert catalogo["1440"][1] == [sem_taxa]
    assert catalogo["m4a"][1] == [aac]
    assert list(motor._catalogo(info, origem, None, lambda *_: False)) == ["mp3", "m4a"]


@pytest.mark.parametrize("origem", motor.ORIGENS)
def test_so_o_youtube_reaproveita_a_consulta(origem):
    url = "https://www.youtube.com/watch?v=abcdefghijk"
    motor._CACHE.clear()
    motor._guardar(url, origem, {"id": "abcdefghijk", "formats": []})
    assert (motor._consulta_recente(url, origem) is not None) is (origem == "youtube")
    motor._CACHE.clear()


@pytest.mark.parametrize("extrator, origem", [("Facebook", "facebook"), ("Instagram", "instagram")])
def test_vp9_uhd_em_mp4_do_manifesto_dash(extrator, origem):
    """O DASH destas origens declara VP9 em video/mp4, e não em WebM."""
    url = MIDIA_POR_ORIGEM[origem]
    manifesto = ElementTree.fromstring(f"""
        <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT10S"><Period>
        <AdaptationSet mimeType="video/mp4"><Representation id="v" codecs="vp09.00.50.08" width="2160" height="3840"
            frameRate="30" bandwidth="9000000"><BaseURL>{url}</BaseURL></Representation></AdaptationSet>
        <AdaptationSet mimeType="audio/mp4"><Representation id="a" codecs="mp4a.40.5" bandwidth="64000">
            <BaseURL>{url}</BaseURL></Representation></AdaptationSet></Period></MPD>""")
    with YoutubeDL({"quiet": True}) as ydl:
        formatos = ydl.get_info_extractor(extrator)._parse_mpd_formats(manifesto, mpd_id="dash")
    for f in formatos:
        f["protocol"] = determine_protocol(f)  # o yt-dlp completa este campo ao final da extração
    assert [f["ext"] for f in formatos] == ["mp4", "m4a"]

    catalogo = motor._catalogo({"formats": formatos}, origem, None, lambda codec, *_: codec == "vp9")

    assert list(catalogo) == ["2160", "mp3", "m4a"]
    assert catalogo["2160"][0]["codec"] == "vp9"
    assert [f["format_id"] for f in catalogo["2160"][1]] == ["dash-v", "dash-a"]


def extrair_de_verdade(extrator, origem, metodo, *dados):
    """Formatos do extrator instalado, ordenados e completados pelo yt-dlp, sem rede."""
    with YoutubeDL({"quiet": True, "logger": motor.Registro()}) as ydl:
        formatos = getattr(ydl.get_info_extractor(extrator), metodo)(*dados)
        if isinstance(formatos, dict):
            formatos = formatos["formats"]
        for f in formatos:
            f.pop("__needs_testing", None)  # o yt-dlp testaria a URL pela rede
        return ydl.process_ie_result({
            "id": "1", "title": "Ensaio", "duration": 4, "formats": formatos,
            "extractor": origem, "extractor_key": extrator, "webpage_url": "https://exemplo.test/1",
        }, download=False)


def tiktok(**video):
    cdn = "https://v16-webapp.tiktokcdn.com"
    return extrair_de_verdade("TikTok", "tiktok", "_extract_web_formats", {
        "video": {"width": 576, "height": 1024, **video},
        "music": {"playUrl": f"{cdn}/musica/?mime_type=audio_mp4", "original": False, "duration": 60},
    })


def versao_tiktok(codec, nome):
    return {"PlayAddr": {"UrlKey": f"v09_{codec}_540p_900000", "DataSize": 1000,
                         "UrlList": [f"https://v16-webapp.tiktokcdn.com/{nome}/"]}}


def test_tiktok_usa_o_audio_do_video_e_nao_a_musica_associada():
    info = tiktok(bitrateInfo=[versao_tiktok("h264", "video"), versao_tiktok("bytevc1", "hevc")])
    assert "audio" in [f["format_id"] for f in info["formats"]]  # music.playUrl

    catalogo = motor._catalogo(info, "tiktok")

    assert list(catalogo) == ["576", "mp3", "m4a"]
    for opcao in ("mp3", "m4a"):
        assert [f["url"] for f in catalogo[opcao][1]] == ["https://v16-webapp.tiktokcdn.com/video/"]
    assert catalogo["m4a"][0]["audio_do_video"] is True


def test_tiktok_so_com_hevc_ainda_oferece_o_audio_do_video():
    catalogo = motor._catalogo(tiktok(bitrateInfo=[versao_tiktok("bytevc1", "hevc")]), "tiktok")
    assert list(catalogo) == ["mp3", "m4a"]
    assert catalogo["m4a"][1][0]["url"].endswith("/hevc/")


@pytest.mark.parametrize("versoes", [[], [versao_tiktok("bytevc1", "media-video-hvc1")], [versao_tiktok("bytevc2", "vvc")]])
def test_tiktok_sem_faixa_do_video_nao_oferece_a_musica(versoes):
    assert motor._catalogo(tiktok(bitrateInfo=versoes), "tiktok") == {}


def instagram(codec="avc1.64001F", dash=None, **extras):
    cdn = "https://scontent.cdninstagram.com"
    return extrair_de_verdade("Instagram", "instagram", "_extract_product_media", {
        "pk": "1", "video_codec": codec, "video_dash_manifest": dash,
        "video_versions": [{"type": 101, "url": f"{cdn}/v.mp4", "width": 720, "height": 1280}], **extras,
    })


def test_instagram_sonda_mp4_que_declara_so_o_video():
    info = instagram(has_audio=True)
    (candidato,) = motor._para_sondar(info, "instagram")
    id_ = candidato["id"]

    com_audio = {id_: {"vcodec": "h264", "acodec": "aac", "width": 720, "height": 1280}}
    catalogo = motor._catalogo(info, "instagram", com_audio)
    assert list(catalogo) == ["720", "mp3"]
    assert catalogo["720"][0]["codecs_confirmados"] and not catalogo["720"][0]["sem_audio"]

    # A leitura mostra que não há áudio: o vídeo é anunciado assim, e sem MP3.
    catalogo = motor._catalogo(instagram(), "instagram", {id_: {"vcodec": "h264", "acodec": "none"}})
    assert list(catalogo) == ["720"] and catalogo["720"][0]["sem_audio"]

    # Áudio em outro codec não vira MP4; inspeção sem resposta fica para a conferência final.
    assert list(motor._catalogo(info, "instagram", {id_: {"acodec": "opus"}})) == ["mp3"]
    assert motor._catalogo(info, "instagram")["720"][0]["codecs_confirmados"] is False


def test_instagram_mudo_sem_codec_de_video_e_sondado():
    """Reel real sem áudio: o extrator declara só `acodec="none"`, e o DASH traz apenas VP9."""
    info = instagram(codec=None, has_audio=False)
    (mp4,) = info["formats"]
    assert (mp4.get("vcodec"), mp4["acodec"]) == (None, "none")
    cdn = "https://scontent.cdninstagram.com"
    info["formats"].append(formato("dash", 720, 1280, vcodec="vp09.00.31.08", url=f"{cdn}/d.mp4"))
    assert [f["id"] for f in motor._para_sondar(info, "instagram")] == [mp4["format_id"]]

    lido = {mp4["format_id"]: {"vcodec": "h264", "acodec": "none", "width": 720, "height": 1280}}
    catalogo = motor._catalogo(info, "instagram", lido)
    assert list(catalogo) == ["720"]
    assert catalogo["720"][0]["sem_audio"] and catalogo["720"][0]["codecs_confirmados"]
    assert catalogo["720"][1][0]["format_id"] == mp4["format_id"]

    # Sem leitura não há prova de H.264, e resta o VP9. Com áudio em outro formato, a publicação não é muda.
    resumo, partes = motor._catalogo(info, "instagram")["720"]
    assert (resumo["codec"], resumo["sem_audio"], partes[0]["format_id"]) == ("vp9", True, "dash")
    info["formats"].append(formato("a", vcodec="none", acodec="mp4a.40.5", ext="m4a", url=f"{cdn}/a.m4a"))
    assert motor._para_sondar(info, "instagram") == []


def test_instagram_nao_sonda_o_que_ja_esta_resolvido():
    url = MIDIA_POR_ORIGEM["instagram"]
    dash = f"""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT4S"><Period>
        <AdaptationSet mimeType="video/mp4"><Representation id="v" codecs="avc1.64001F" width="720" height="1280"
            bandwidth="900000"><BaseURL>{url}</BaseURL></Representation></AdaptationSet>
        <AdaptationSet mimeType="audio/mp4"><Representation id="a" codecs="mp4a.40.5" bandwidth="64000">
            <BaseURL>{url}</BaseURL></Representation></AdaptationSet></Period></MPD>"""
    assert motor._para_sondar(instagram(dash=dash, has_audio=True), "instagram") == []
    assert motor._para_sondar(instagram(codec="vp09.00.31.08"), "instagram") == []
    assert motor._para_sondar(instagram(has_audio=False), "instagram") == []
    muitos = [{"type": 101, "id": str(i), "url": f"{url}?{i}", "width": 720, "height": 1280} for i in range(9)]
    assert len(motor._para_sondar(instagram(video_versions=muitos), "instagram")) == 4
    fora = [{"type": 101, "url": "https://127.0.0.1/v.mp4", "width": 720, "height": 1280}]
    assert motor._para_sondar(instagram(video_versions=fora), "instagram") == []


def test_x_usa_mp4_direto_e_nao_mistura_com_hls(monkeypatch):
    """O HLS fica fora: só HTTPS direto passa, mesmo na CDN do X."""
    cdn = "https://video.twimg.com/ext_tw_video/1/pu/vid"
    with YoutubeDL({"quiet": True}) as ydl:
        ie = ydl.get_info_extractor("Twitter")
        direto = ie._extract_variant_formats({"url": f"{cdn}/avc1/1280x720/v.mp4", "bitrate": 2176000}, "1")[0][0]
        hls, _ = ie._parse_m3u8_formats_and_subtitles(
            '#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="A",URI="a.m3u8"\n'
            '#EXT-X-STREAM-INF:BANDWIDTH=9000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2",AUDIO="a"\nv.m3u8\n',
            f"{cdn}/lista.m3u8", "mp4", "m3u8_native", m3u8_id="hls")
        info = ydl.process_ie_result({"id": "1", "title": "Ensaio", "formats": [direto, *hls], "extractor": "twitter",
                                      "extractor_key": "Twitter", "webpage_url": "https://x.com/a/status/1"}, download=False)
    assert len(info["formats"]) == 3
    assert [f["id"] for f in motor._para_sondar(info, "twitter")] == ["http-2176"]
    catalogo = motor._catalogo(info, "twitter", {"http-2176": {"vcodec": "h264", "acodec": "aac"}})
    assert list(catalogo) == ["720", "mp3"]
    assert all(f["protocol"] == "https" for _, partes in catalogo.values() for f in partes)


def test_x_gif_lido_sem_audio_vira_mp4_mudo():
    """Os GIFs do X são MP4 só com vídeo, e o extrator não declara codec nem dimensões."""
    with YoutubeDL({"quiet": True}) as ydl:
        formatos, _ = ydl.get_info_extractor("Twitter")._extract_variant_formats(
            {"url": "https://video.twimg.com/tweet_video/a.mp4", "bitrate": 0}, "1")
        info = ydl.process_ie_result({"id": "1", "title": "GIF", "formats": formatos, "extractor": "twitter",
                                      "extractor_key": "Twitter", "webpage_url": "https://x.com/a/status/1"}, download=False)
    (candidato,) = motor._para_sondar(info, "twitter")
    lido = {candidato["id"]: {"vcodec": "h264", "acodec": "none", "width": 480, "height": 270}}
    catalogo = motor._catalogo(info, "twitter", lido)
    assert list(catalogo) == ["270"] and catalogo["270"][0]["sem_audio"]
    # Sem codec de vídeo legível, mas com a ausência de áudio comprovada: nem vídeo nem MP3.
    assert motor._catalogo(info, "twitter", {candidato["id"]: {"acodec": "none"}}) == {}


def test_catalogo_informa_compatibilidade_sem_inferir_pela_resolucao():
    def niveis(formatos, sondagens=None, origem="instagram"):
        catalogo = motor._catalogo({"formats": formatos}, origem, sondagens, lambda *_: True)
        return {k: v[0].get("compatibilidade") for k, v in catalogo.items()}

    assert niveis(vp9_e_h264("instagram")) == {"1080": "restrita", "720": "ampla", "mp3": None, "m4a": None}
    url = MIDIA_POR_ORIGEM["instagram"]
    aac = formato("a", audio="mp4a.40.2", url=url)
    altas = [aac, formato("h1440", 1440, 2560, url=url),
             formato("a2160", 2160, 3840, url=url, vcodec="av01.0.12M.08")]
    assert niveis(altas) == {"2160": "restrita", "1440": "ampla", "mp3": None, "m4a": None}

    # Sem codec declarado, só a inspeção do arquivo muda a categoria.
    direto = [formato("d", 720, 1280, url=url, vcodec=None, acodec=None)]
    assert niveis(direto)["720"] == "desconhecida"
    assert niveis(direto, {"d": {"vcodec": "h264", "acodec": "aac"}})["720"] == "ampla"
    assert niveis(direto, {"d": {"vcodec": "vp9", "acodec": "aac"}})["720"] == "restrita"


# --- Títulos e autores -------------------------------------------------------

@pytest.mark.parametrize("origem,info,titulo", [
    # O TikTok devolve a legenda cortada em 72 letras, com hashtags.
    ("tiktok", {"title": "Scramble up ur name & I’ll try to guess it😍❤️ #foryoupage #petsoftikt...",
                "description": "Scramble up ur name & I’ll try to guess it😍❤️ #foryoupage #petsoftiktok #aesthetic"},
     "Scramble up ur name & I’ll try to guess it😍❤️"),
    ("tiktok", {"title": "#fyp #viral", "description": "#fyp #viral", "uploader": "fulana"}, "Vídeo de fulana"),
    ("tiktok", {"title": "Receita #1 de bolo", "description": "Receita #1 de bolo"}, "Receita #1 de bolo"),
    ("instagram", {"title": "Video by nasa", "description": "A Lua vista de perto 🌕\nMais no perfil @nasa", "uploader": "NASA"},
     "A Lua vista de perto 🌕"),
    ("instagram", {"title": "Video by nasa", "uploader": "NASA"}, "Vídeo de NASA"),
    ("facebook", {"title": "12K views · 340 reactions | Como plantar tomate em casa | Horta Fácil"}, "Como plantar tomate em casa"),
    ("twitter", {"title": "Perfil - Olha isso https://t.co/abc", "description": "Olha isso https://t.co/abc"}, "Olha isso"),
    # No YouTube o título é do autor: fica como está.
    ("youtube", {"title": "Música Nova #shorts"}, "Música Nova #shorts"),
])
def test_titulo_que_uma_pessoa_daria(origem, info, titulo):
    assert motor._titulo(info, origem) == titulo


def test_legenda_longa_corta_entre_palavras():
    titulo = motor._titulo({"title": "x", "description": "palavra " * 40}, "tiktok")
    assert len(titulo) <= 111 and titulo.endswith("palavra…")


def test_canal_automatico_de_musica_vira_o_nome_do_artista():
    assert motor._autor({"channel": "Linkin Park - Topic"}) == "Linkin Park"
    assert motor._autor({"uploader": "Canal"}) == "Canal"
    assert motor._autor({}) == ""


def test_componente_do_motor_na_versao_que_o_yt_dlp_aceita():
    """Com outra versão, o yt-dlp ignora o yt-dlp-ejs e parte dos formatos do YouTube some, sem falhar."""
    from yt_dlp.extractor.youtube.jsc._builtin import vendor
    from yt_dlp.version import __version__
    gradle = (Path(__file__).parents[1] / "app/build.gradle.kts").read_text(encoding="utf-8")
    if f'install("yt-dlp=={__version__}")' not in gradle:
        pytest.skip("O ambiente de testes usa outro yt-dlp.")
    assert f'install("yt-dlp-ejs=={vendor.VERSION}")' in gradle
