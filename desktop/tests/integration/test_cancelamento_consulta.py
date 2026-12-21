"""Cancelamento da consulta de ponta a ponta: yt-dlp real com extrator local e servidor HTTP local.

O extrator de teste faz várias requisições pelo `urlopen` do yt-dlp (o mesmo
caminho dos extratores reais). Uma consulta é abandonada pelo navegador ou
passa do prazo; a outra, em paralelo, precisa terminar normalmente.
"""

import http.client
import json
import socket
import threading
import time
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from unittest.mock import patch

import pytest
import uvicorn
from yt_dlp import YoutubeDL
from yt_dlp.extractor.common import InfoExtractor

from conftest import AUTORIZACAO, TOKEN
from mediaflow.app import criar_app
from mediaflow.api.rotas import midia
from mediaflow.exceptions import ConsultaCancelada
from mediaflow.services.motor.cancelamento import Cancelamento
from mediaflow.services.motor.media import extrair_metadados

LENTA = "aaaaaaaaaa1"
RAPIDA = "bbbbbbbbbb2"
REQUISICOES_LENTAS = 60


class Origem:
    """Servidor local: registra cada caminho pedido; `ao_pedir` permite reagir a um pedido."""

    def __init__(self):
        self.pedidos = []
        self.ao_pedir = lambda caminho: None
        origem = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                origem.pedidos.append(self.path)
                origem.ao_pedir(self.path)
                if LENTA in self.path:
                    time.sleep(0.2)
                corpo = b"<html>ok</html>"
                try:
                    self.send_response(200)
                    self.send_header("Content-Length", str(len(corpo)))
                    self.end_headers()
                    self.wfile.write(corpo)
                except (BrokenPipeError, ConnectionResetError):
                    pass  # o cliente desistiu pelo prazo da consulta

        self.servidor = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.base = f"http://127.0.0.1:{self.servidor.server_address[1]}"
        threading.Thread(target=self.servidor.serve_forever, daemon=True).start()

    def de(self, video):
        return [p for p in self.pedidos if p.startswith(f"/{video}/")]


@contextmanager
def motor_local(origem):
    class LocalIE(InfoExtractor):
        _VALID_URL = r"https://www\.youtube\.com/watch\?v=(?P<id>[A-Za-z0-9_-]{11})"

        def _real_extract(self, url):
            video = self._match_id(url)
            for n in range(REQUISICOES_LENTAS if video == LENTA else 2):
                self._download_webpage(f"{origem.base}/{video}/{n}", video)
            return {"id": video, "title": "Teste sintetico", "duration": 2, "formats": [{
                "format_id": "18", "url": f"{origem.base}/combinado.mp4", "ext": "mp4", "protocol": "https",
                "vcodec": "avc1.42E01E", "acodec": "mp4a.40.2", "width": 640, "height": 360,
            }]}

    class MotorLocal(YoutubeDL):
        def __init__(self, params=None, *args, **kwargs):
            super().__init__(params, *args, **kwargs)
            self.add_info_extractor(LocalIE(self))

        def extract_info(self, url, download=True, **kwargs):
            return super().extract_info(url, download=download, ie_key="Local", **kwargs)

    with patch("mediaflow.services.motor.media.YoutubeDL", MotorLocal):
        yield


def url(video):
    return f"https://www.youtube.com/watch?v={video}"


def test_extrator_para_na_proxima_requisicao_sem_afetar_outra_consulta(capfd):
    origem = Origem()
    sinal = Cancelamento()
    rapida_comecou = threading.Event()

    def ao_pedir(caminho):
        if caminho.startswith(f"/{RAPIDA}/"):
            rapida_comecou.set()
        if caminho == f"/{LENTA}/1":
            rapida_comecou.wait(5)
            sinal.cancelar()

    origem.ao_pedir = ao_pedir
    resultados = {}

    def consultar(video, cancelamento):
        try:
            resultados[video] = extrair_metadados(url(video), "youtube", cancelamento=cancelamento)
        except ConsultaCancelada as erro:
            resultados[video] = erro

    with motor_local(origem):
        tarefas = [threading.Thread(target=consultar, args=(LENTA, sinal)),
                   threading.Thread(target=consultar, args=(RAPIDA, Cancelamento(30)))]
        for tarefa in tarefas:
            tarefa.start()
        for tarefa in tarefas:
            tarefa.join(15)
    assert isinstance(resultados[LENTA], ConsultaCancelada)
    # O pedido em andamento termina; nenhum outro começa depois do cancelamento.
    assert origem.de(LENTA) == [f"/{LENTA}/0", f"/{LENTA}/1"]
    assert resultados[RAPIDA]["tipo"] == "midia" and origem.de(RAPIDA) == [f"/{RAPIDA}/0", f"/{RAPIDA}/1"]
    saida = capfd.readouterr()
    assert "ERROR" not in saida.err and "Traceback" not in saida.err


def test_prazo_da_consulta_limita_cada_requisicao():
    origem = Origem()
    with motor_local(origem):
        inicio = time.monotonic()
        with pytest.raises(ConsultaCancelada):
            extrair_metadados(url(LENTA), "youtube", cancelamento=Cancelamento(0.7))
    assert time.monotonic() - inicio < 2
    assert 2 <= len(origem.de(LENTA)) <= 5


@contextmanager
def servidor(app):
    sock = socket.socket()
    sock.bind(("127.0.0.1", 0))
    porta = sock.getsockname()[1]
    uv = uvicorn.Server(uvicorn.Config(app, log_level="warning", proxy_headers=False))
    thread = threading.Thread(target=uv.run, kwargs={"sockets": [sock]}, daemon=True)
    thread.start()
    fim = time.monotonic() + 10
    while not uv.started and time.monotonic() < fim:
        time.sleep(0.05)
    try:
        yield porta
    finally:
        uv.should_exit = True
        thread.join(10)
        sock.close()


CABECALHOS = {"Content-Type": "application/json", "X-MediaFlow": "1", **AUTORIZACAO}


def pedir(porta, metodo, caminho, corpo=None, timeout=20):
    conexao = http.client.HTTPConnection("127.0.0.1", porta, timeout=timeout)
    try:
        conexao.request(metodo, caminho, body=json.dumps(corpo) if corpo is not None else None, headers=CABECALHOS)
        resposta = conexao.getresponse()
        return resposta.status, resposta.read()
    finally:
        conexao.close()


def aceitar_termos(porta):
    termos = json.loads(pedir(porta, "GET", "/api/termos")[1])
    status, _ = pedir(porta, "POST", "/api/termos", {"versao": termos["versao"], "sha256": termos["sha256"], "confirmado": True})
    assert status == 204


def esperar(condicao, limite=10):
    fim = time.monotonic() + limite
    while time.monotonic() < fim:
        if condicao():
            return True
        time.sleep(0.05)
    return False


def test_navegador_que_desiste_cancela_so_a_propria_consulta(tmp_path, caplog, capfd):
    origem = Origem()
    with motor_local(origem), servidor(criar_app(tmp_path, token=TOKEN)) as porta:
        aceitar_termos(porta)
        # Como o fetch abortado: a conexão é fechada sem esperar a resposta.
        corpo = json.dumps({"url": url(LENTA), "origem": "youtube"}).encode()
        abandonada = socket.create_connection(("127.0.0.1", porta))
        cabecalhos = "".join(f"{k}: {v}\r\n" for k, v in CABECALHOS.items())
        abandonada.sendall(f"POST /api/media/info HTTP/1.1\r\nHost: 127.0.0.1:{porta}\r\n{cabecalhos}"
                           f"Content-Length: {len(corpo)}\r\n\r\n".encode() + corpo)
        rapida = {}
        paralela = threading.Thread(target=lambda: rapida.update(
            resposta=pedir(porta, "POST", "/api/media/info", {"url": url(RAPIDA), "origem": "youtube"})))
        paralela.start()
        assert esperar(lambda: len(origem.de(LENTA)) >= 2)
        abandonada.close()
        no_fechamento = len(origem.de(LENTA))
        paralela.join(15)
        time.sleep(1)
        parado = len(origem.de(LENTA))
        time.sleep(0.8)
        # Só o pedido que estava em andamento termina; depois, nenhum outro.
        assert len(origem.de(LENTA)) == parado <= no_fechamento + 2 < REQUISICOES_LENTAS
        status, conteudo = rapida["resposta"]
        assert status == 200 and json.loads(conteudo)["tipo"] == "midia"
    assert not [r for r in caplog.records if r.levelname in ("WARNING", "ERROR")]
    assert "Traceback" not in capfd.readouterr().err


def test_prazo_da_rota_cancela_a_consulta_e_responde_504(tmp_path, monkeypatch):
    origem = Origem()
    monkeypatch.setattr(midia, "TEMPO_CONSULTA_S", 0.8)
    with motor_local(origem), servidor(criar_app(tmp_path, token=TOKEN)) as porta:
        aceitar_termos(porta)
        inicio = time.monotonic()
        status, conteudo = pedir(porta, "POST", "/api/media/info", {"url": url(LENTA), "origem": "youtube"})
        assert status == 504 and "demorou demais" in conteudo.decode()
        assert time.monotonic() - inicio < 2.5
        depois = len(origem.de(LENTA))
        time.sleep(0.8)
        assert len(origem.de(LENTA)) <= depois + 1 < REQUISICOES_LENTAS
        # A consulta seguinte, sem relação com a cancelada, funciona.
        status, conteudo = pedir(porta, "POST", "/api/media/info", {"url": url(RAPIDA), "origem": "youtube"})
        assert status == 200
