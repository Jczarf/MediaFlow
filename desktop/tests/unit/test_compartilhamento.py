"""Resolução dos links de compartilhamento com transporte simulado, sem rede."""

import socket

import pytest

from mediaflow.exceptions import ErroExtracao, URLInvalidaError
from mediaflow.services.motor import compartilhamento, rede
from mediaflow.services.motor.compartilhamento import consultar_salto, resolver_compartilhamento
from mediaflow.services.motor.falhas import CodigoFalha
from mediaflow.services.motor.origens import ORIGENS, Endereco, identificar

FB_R = "https://www.facebook.com/share/r/1ABCdef/"
IG_REEL = "https://www.instagram.com/share/reel/BAabc12345/"


class Transporte:
    """Respostas fixas por URL; registra cada consulta e o bloqueio de rede ativo."""

    def __init__(self, respostas):
        self.respostas = respostas
        self.consultas = []
        self.bloqueio = []

    def __call__(self, url, restante):
        self.consultas.append((url, restante))
        self.bloqueio.append(rede._ativos > 0)
        resposta = self.respostas[url]
        if isinstance(resposta, BaseException):
            raise resposta
        return resposta


@pytest.mark.parametrize("url, respostas, canonica, id_externo", [
    (FB_R, {FB_R: (302, "https://www.facebook.com/reel/1195289147628387/?fs=e&mibextid=x")},
     "https://www.facebook.com/reel/1195289147628387", "1195289147628387"),
    ("https://fb.watch/abcDEF123/", {"https://fb.watch/abcDEF123/": (301, "https://www.facebook.com/watch/?v=1195289147628387")},
     "https://www.facebook.com/watch/?v=1195289147628387", "1195289147628387"),
    ("https://m.facebook.com/share/v/1ABCdef/", {
        "https://m.facebook.com/share/v/1ABCdef/": (302, "https://www.facebook.com/share/v/1ABCdef/"),
        "https://www.facebook.com/share/v/1ABCdef/": (307, "/pagina/videos/1195289147628387/"),
    }, "https://www.facebook.com/watch/?v=1195289147628387", "1195289147628387"),
    (IG_REEL, {IG_REEL: (302, "/reel/Chunk8-jurw/?igsh=abc")},
     "https://www.instagram.com/reel/Chunk8-jurw/", "Chunk8-jurw"),
    ("https://www.instagram.com/share/p/BAabc12345/", {
        "https://www.instagram.com/share/p/BAabc12345/": (308, "https://instagram.com/perfil/p/BQ0eAlwhDrw/")},
     "https://www.instagram.com/p/BQ0eAlwhDrw/", "BQ0eAlwhDrw"),
    ("https://www.instagram.com/share/BAabc12345/", {
        "https://www.instagram.com/share/BAabc12345/": (303, "https://www.instagram.com/reels/Chunk8-jurw/")},
     "https://www.instagram.com/reel/Chunk8-jurw/", "Chunk8-jurw"),
])
def test_resolve_ate_o_endereco_canonico(url, respostas, canonica, id_externo):
    transporte = Transporte(respostas)
    endereco = resolver_compartilhamento(identificar(url), transporte)
    assert (endereco.url, endereco.id_externo, endereco.compartilhamento) == (canonica, id_externo, False)
    assert [c[0] for c in transporte.consultas] == list(respostas)
    assert all(transporte.bloqueio), "cada salto roda sob somente_internet()"
    assert all(0 < restante <= compartilhamento.PRAZO_S for _, restante in transporte.consultas)


def test_endereco_comum_nao_faz_consulta():
    transporte = Transporte({})
    endereco = identificar("https://www.facebook.com/reel/1195289147628387")
    assert resolver_compartilhamento(endereco, transporte) is endereco
    curto = identificar("https://vm.tiktok.com/ZMabc123/")
    assert resolver_compartilhamento(curto, transporte) is curto
    assert transporte.consultas == []


@pytest.mark.parametrize("destino", [
    "https://www.facebook.com.evil.example/reel/1195289147628387",
    "https://evil.example/reel/1195289147628387",
    "//evil.example/reel/1195289147628387",
    "http://www.facebook.com/reel/1195289147628387",
    "https://www.facebook.com@evil.example/reel/1195289147628387",
    "https://user:senha@www.facebook.com/reel/1195289147628387",
    "https://www.facebook.com:8443/reel/1195289147628387",
    "https://127.0.0.1/reel/1195289147628387",
    "https://[::1]/reel/1195289147628387",
    "https://www.instagram.com/reel/Chunk8-jurw/",
    "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
    "https://www.xn--facebok-y0a.com/reel/1195289147628387",
    "javascript:alert(1)",
    "file:///etc/passwd",
    "https://www.facebook.com/perfil",
])
def test_destino_inesperado_e_recusado_sem_nova_conexao(destino):
    transporte = Transporte({FB_R: (302, destino)})
    with pytest.raises(URLInvalidaError):
        resolver_compartilhamento(identificar(FB_R), transporte)
    assert [c[0] for c in transporte.consultas] == [FB_R]


@pytest.mark.parametrize("url, destino", [
    (FB_R, "/login/?next=https%3A%2F%2Fwww.facebook.com%2Freel%2F1"),
    (FB_R, "https://m.facebook.com/login.php?next=x"),
    (FB_R, "https://www.facebook.com/checkpoint/123/"),
    (IG_REEL, "https://www.instagram.com/accounts/login/?next=%2Freel%2Fx%2F"),
])
def test_login_e_informado_sem_seguir(url, destino):
    transporte = Transporte({url: (302, destino)})
    with pytest.raises(ErroExtracao, match="login") as erro:
        resolver_compartilhamento(identificar(url), transporte)
    assert erro.value.codigo == CodigoFalha.LOGIN
    assert len(transporte.consultas) == 1


def test_login_em_outro_dominio_e_destino_inseguro():
    transporte = Transporte({FB_R: (302, "https://evil.example/login/")})
    with pytest.raises(URLInvalidaError):
        resolver_compartilhamento(identificar(FB_R), transporte)


@pytest.mark.parametrize("resposta, codigo", [
    ((401, None), CodigoFalha.LOGIN),
    ((403, None), CodigoFalha.BLOQUEIO),
    ((200, None), CodigoFalha.EXTRATOR),
    ((200, "https://www.facebook.com/reel/1195289147628387"), CodigoFalha.EXTRATOR),
    ((302, None), CodigoFalha.EXTRATOR),
    ((302, ""), CodigoFalha.EXTRATOR),
    ((404, None), CodigoFalha.EXTRATOR),
    ((500, None), CodigoFalha.EXTRATOR),
])
def test_resposta_sem_redirecionamento_valido(resposta, codigo):
    with pytest.raises(ErroExtracao) as erro:
        resolver_compartilhamento(identificar(FB_R), Transporte({FB_R: resposta}))
    assert erro.value.codigo == codigo
    if codigo == CodigoFalha.EXTRATOR:
        assert "copie o endereço direto" in str(erro.value)


def test_laco_de_redirecionamento_e_interrompido():
    outro = "https://www.facebook.com/share/v/2XYZ/"
    transporte = Transporte({FB_R: (302, outro), outro: (302, FB_R)})
    with pytest.raises(ErroExtracao, match="copie o endereço direto"):
        resolver_compartilhamento(identificar(FB_R), transporte)
    assert [c[0] for c in transporte.consultas] == [FB_R, outro]


def test_limite_de_saltos():
    links = [f"https://www.facebook.com/share/r/salto{i}/" for i in range(7)]
    transporte = Transporte({a: (302, b) for a, b in zip(links, links[1:])})
    with pytest.raises(ErroExtracao, match="copie o endereço direto"):
        resolver_compartilhamento(identificar(links[0]), transporte)
    assert len(transporte.consultas) == compartilhamento.LIMITE_SALTOS


def test_prazo_total_vale_para_todos_os_saltos():
    instantes = iter([0.0, 10.0, 16.0])
    outro = "https://www.facebook.com/share/v/2XYZ/"
    transporte = Transporte({FB_R: (302, outro), outro: (302, "https://www.facebook.com/reel/1195289147628387")})
    with pytest.raises(ErroExtracao, match="demorou") as erro:
        resolver_compartilhamento(identificar(FB_R), transporte, relogio=lambda: next(instantes))
    assert erro.value.codigo == CodigoFalha.REDE
    assert transporte.consultas == [(FB_R, 5.0)]


@pytest.mark.parametrize("falha", [
    socket.timeout("tempo"), ConnectionResetError(), rede.ConexaoBloqueada("privado"), OSError("tls"),
])
def test_falha_de_rede(falha):
    with pytest.raises(ErroExtracao, match="Falha de conexão com o Facebook") as erro:
        resolver_compartilhamento(identificar(FB_R), Transporte({FB_R: falha}))
    assert erro.value.codigo == CodigoFalha.REDE


def test_endereco_montado_a_mao_e_validado_antes_de_conectar():
    forjado = Endereco(ORIGENS["facebook"], "video", "https://evil.example/share/r/1ABCdef/", None, compartilhamento=True)
    transporte = Transporte({})
    with pytest.raises(URLInvalidaError):
        resolver_compartilhamento(forjado, transporte)
    assert transporte.consultas == []


# Transporte real, com rede e TLS simulados.

def _dns(monkeypatch, enderecos):
    def getaddrinfo(host, porta, *args, **kwargs):
        return [(socket.AF_INET6 if ":" in ip else socket.AF_INET, socket.SOCK_STREAM, 6, "", (ip, porta))
                for ip in enderecos]
    monkeypatch.setattr(compartilhamento.socket, "getaddrinfo", getaddrinfo)


@pytest.mark.parametrize("enderecos", [
    ["127.0.0.1"], ["10.0.0.5"], ["192.168.1.1"], ["169.254.169.254"], ["::1"], ["::ffff:127.0.0.1"],
    ["157.240.1.35", "10.0.0.5"], [],
])
def test_dns_fora_da_internet_publica_bloqueia_antes_de_conectar(monkeypatch, enderecos):
    _dns(monkeypatch, enderecos)
    conexoes = []
    monkeypatch.setattr(compartilhamento.socket, "create_connection", lambda *a, **k: conexoes.append(a))
    with pytest.raises(ErroExtracao) as erro:
        resolver_compartilhamento(identificar(FB_R))
    assert erro.value.codigo == CodigoFalha.REDE
    assert conexoes == []


def test_dns_respeita_a_ordem_do_sistema(monkeypatch):
    # Em ordem alfabética, "2a03:…" vinha antes de "57.…" e falhava sem rota IPv6.
    _dns(monkeypatch, ["57.144.164.1", "2a03:2880:f352:1:face:b00c:0:25de"])
    assert compartilhamento._ip_conferido("www.facebook.com") == "57.144.164.1"


class _Resposta:
    status = 302

    def getheader(self, nome):
        return {"Location": "https://www.facebook.com/reel/1195289147628387"}.get(nome)

    def read(self, *args):
        raise AssertionError("o corpo não deve ser lido")


def test_salto_conecta_ao_ip_conferido_sem_cookies_proxy_nem_corpo(monkeypatch):
    _dns(monkeypatch, ["157.240.1.35"])
    registro = {}

    class Conexao:
        def __init__(self, host, ip, timeout):
            registro.update(host=host, ip=ip, timeout=timeout)

        def request(self, metodo, caminho, headers):
            registro.update(metodo=metodo, caminho=caminho, headers=headers)

        def getresponse(self):
            return _Resposta()

        def close(self):
            registro["fechada"] = True

        def interromper(self):
            raise AssertionError("sem cancelamento, nada a interromper")

    monkeypatch.setattr(compartilhamento, "_ConexaoConferida", Conexao)
    monkeypatch.setenv("HTTPS_PROXY", "http://10.0.0.1:3128")
    assert consultar_salto("https://www.facebook.com/share/r/1ABCdef/?x=1", 7.5) == (
        302, "https://www.facebook.com/reel/1195289147628387")
    assert registro["host"] == "www.facebook.com" and registro["ip"] == "157.240.1.35"
    assert registro["timeout"] == 7.5 and registro["fechada"]
    assert (registro["metodo"], registro["caminho"]) == ("GET", "/share/r/1ABCdef/?x=1")
    proibidos = {"cookie", "authorization", "proxy-authorization", "x-forwarded-for"}
    assert not proibidos & {h.lower() for h in registro["headers"]}


def test_conexao_usa_o_ip_conferido_com_sni_do_nome(monkeypatch):
    destinos, embrulhos, apertos = [], [], []

    class Socket:
        def close(self):
            pass

        def do_handshake(self):
            apertos.append(True)

    monkeypatch.setattr(compartilhamento.socket, "create_connection",
                        lambda destino, timeout: destinos.append((destino, timeout)) or Socket())
    conexao = compartilhamento._ConexaoConferida("www.facebook.com", "157.240.1.35", 5.0)
    monkeypatch.setattr(conexao._context, "wrap_socket",
                        lambda sock, server_hostname, do_handshake_on_connect:
                        embrulhos.append((server_hostname, do_handshake_on_connect)) or sock, raising=False)
    conexao.connect()
    assert destinos == [(("157.240.1.35", 443), 5.0)]
    # O handshake (e a verificação do certificado) acontece com o socket já visível para interromper().
    assert embrulhos == [("www.facebook.com", False)] and apertos == [True]
    assert conexao._context.check_hostname and conexao._context.verify_mode.name == "CERT_REQUIRED"


def test_salto_real_sob_bloqueio_nao_alcanca_rede_local(monkeypatch):
    """Mesmo se o DNS conferido fosse burlado, o audit hook recusa o IP privado no connect."""
    monkeypatch.setattr(compartilhamento, "_ip_conferido", lambda host: "10.0.0.1")
    with pytest.raises(ErroExtracao) as erro:
        resolver_compartilhamento(identificar(FB_R))
    assert erro.value.codigo == CodigoFalha.REDE
    assert isinstance(erro.value.__cause__, rede.ConexaoBloqueada)
