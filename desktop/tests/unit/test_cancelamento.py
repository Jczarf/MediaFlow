"""Cancelamento cooperativo da consulta: sinal, resolvedor de compartilhamento e inspeção de codecs."""

import socket
import threading
import time

import pytest

from mediaflow.exceptions import ConsultaCancelada, ErroExtracao
from mediaflow.services.motor import compartilhamento, sondagem
from mediaflow.services.motor.cancelamento import Cancelamento
from mediaflow.services.motor.compartilhamento import consultar_salto, resolver_compartilhamento
from mediaflow.services.motor.origens import identificar

FB_R = "https://www.facebook.com/share/r/1ABCdef/"
FB_V = "https://www.facebook.com/share/v/2XYZabc/"


class Relogio:
    def __init__(self):
        self.agora = 100.0

    def __call__(self):
        return self.agora


def test_sinal_prazo_e_limite():
    relogio = Relogio()
    sinal = Cancelamento(10, relogio=relogio)
    assert not sinal.cancelado and sinal.limite(15) == 10 and sinal.limite(4) == 4
    relogio.agora += 7
    assert sinal.limite(15) == pytest.approx(3)
    relogio.agora += 3
    assert sinal.cancelado
    with pytest.raises(ConsultaCancelada):
        sinal.limite(15)
    sem_prazo = Cancelamento()
    assert sem_prazo.limite(15) == 15 and not sem_prazo.cancelado
    sem_prazo.cancelar()
    sem_prazo.cancelar()
    with pytest.raises(ConsultaCancelada):
        sem_prazo.conferir()


def test_acao_de_cancelamento_vale_so_dentro_do_bloco():
    sinal, chamadas = Cancelamento(), []
    with sinal.ao_cancelar(lambda: chamadas.append("dentro")):
        pass
    with sinal.ao_cancelar(lambda: chamadas.append("ativa")):
        sinal.cancelar()
    assert chamadas == ["ativa"]
    # Já cancelado: o bloco nem começa.
    with pytest.raises(ConsultaCancelada):
        with sinal.ao_cancelar(lambda: chamadas.append("tarde")):
            raise AssertionError("não deveria executar")
    assert chamadas == ["ativa"]


def test_resolvedor_para_entre_saltos_e_respeita_o_prazo_restante():
    relogio = Relogio()
    sinal = Cancelamento(4, relogio=relogio)
    pedidos = []

    def salto(url, restante):
        pedidos.append((url, restante))
        sinal.cancelar()  # o navegador desiste durante o primeiro salto
        return 302, FB_V

    with pytest.raises(ConsultaCancelada):
        resolver_compartilhamento(identificar(FB_R), salto, relogio=relogio, cancelamento=sinal)
    # Um salto só, com o prazo da consulta (4 s), menor que o do resolvedor (15 s).
    assert pedidos == [(identificar(FB_R).url, 4)]


def test_falha_de_socket_depois_do_cancelamento_nao_vira_erro_de_rede():
    sinal = Cancelamento()

    def salto(url, restante):
        sinal.cancelar()
        raise ConnectionResetError("desligado")

    with pytest.raises(ConsultaCancelada):
        resolver_compartilhamento(identificar(FB_R), salto, cancelamento=sinal)
    # Sem cancelamento, a mesma falha continua sendo de rede.
    with pytest.raises(ErroExtracao):
        resolver_compartilhamento(identificar(FB_R), lambda url, restante: (_ for _ in ()).throw(ConnectionResetError()))


@pytest.fixture
def servidor_mudo(monkeypatch):
    """Aceita a conexão TCP e não responde: o handshake TLS fica bloqueado."""
    escuta = socket.create_server(("127.0.0.1", 0))
    aceitas = []
    parar = threading.Event()

    def aceitar():
        escuta.settimeout(0.1)
        while not parar.is_set():
            try:
                aceitas.append(escuta.accept()[0])
            except TimeoutError:
                continue

    thread = threading.Thread(target=aceitar, daemon=True)
    thread.start()
    porta = escuta.getsockname()[1]
    conectar = socket.create_connection
    monkeypatch.setattr(compartilhamento, "_ip_conferido", lambda host: "127.0.0.1")
    monkeypatch.setattr(compartilhamento.socket, "create_connection",
                        lambda destino, timeout: conectar(("127.0.0.1", porta), timeout))
    yield aceitas
    parar.set()
    thread.join(timeout=5)  # fora do accept() antes de fechar o socket
    for conexao in aceitas:
        conexao.close()
    escuta.close()


def test_cancelar_desbloqueia_o_salto_em_andamento_e_fecha_o_socket(servidor_mudo):
    sinal = Cancelamento()
    threading.Timer(0.3, sinal.cancelar).start()
    inicio = time.monotonic()
    with pytest.raises(OSError):
        consultar_salto(identificar(FB_R).url, 10, cancelamento=sinal)
    assert time.monotonic() - inicio < 3, "o salto esperou o próprio tempo-limite"
    # O lado do servidor recebe o ClientHello e depois o fim da conexão (o descritor foi liberado).
    servidor_mudo[0].settimeout(2)
    recebido = b""
    while bloco := servidor_mudo[0].recv(4096):
        recebido += bloco
    assert recebido.startswith(b"\x16")


def test_cancelamento_durante_a_conexao_vale_no_handshake(servidor_mudo, monkeypatch):
    sinal = Cancelamento()
    conectar = compartilhamento.socket.create_connection

    def conectar_e_cancelar(destino, timeout):
        sock = conectar(destino, timeout)
        sinal.cancelar()  # chega antes de o socket TLS existir
        return sock

    monkeypatch.setattr(compartilhamento.socket, "create_connection", conectar_e_cancelar)
    inicio = time.monotonic()
    with pytest.raises(OSError):
        consultar_salto(identificar(FB_R).url, 10, cancelamento=sinal)
    assert time.monotonic() - inicio < 3


def test_salto_sem_cancelamento_segue_o_proprio_tempo_limite(servidor_mudo):
    inicio = time.monotonic()
    with pytest.raises(OSError):
        consultar_salto(identificar(FB_R).url, 0.4)
    assert 0.3 < time.monotonic() - inicio < 3


def test_inspecao_cancelada_nao_faz_requisicao_e_download_inspeciona_normalmente(monkeypatch, tmp_path):
    pedidos = []

    def abrir(pedido, timeout):
        pedidos.append(timeout)
        raise OSError("sem rede no teste")

    monkeypatch.setattr(sondagem._abridor, "open", abrir)
    formato = {"format_id": "a", "url": "https://video.fna.fbcdn.net/a.mp4", "ext": "mp4", "protocol": "https"}
    sinal = Cancelamento()
    sinal.cancelar()
    with pytest.raises(ConsultaCancelada):
        sondagem.inspecionar(formato, sinal)
    assert pedidos == []
    # Prazo da consulta menor que o da inspeção: vale o menor.
    assert sondagem.inspecionar(formato, Cancelamento(3)) is None
    assert 0 < pedidos[-1] <= 3
    # Sem sinal (download), o tempo-limite próprio da inspeção.
    assert sondagem.inspecionar(formato) is None
    assert pedidos[-1] == pytest.approx(sondagem.TEMPO_INSPECAO_S, abs=0.5)
