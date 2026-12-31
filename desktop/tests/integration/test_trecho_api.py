"""Trecho na API, no banco e no protocolo do worker (o recorte real está em test_recorte_integracao)."""

import sqlite3
import sys
import time
from contextlib import closing

import pytest
from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.tarefas import RepositorioTarefas
from mediaflow.services.execucao.supervisor import SupervisorDownloads
from mediaflow.domain.tarefas import Trecho

URL = "https://youtu.be/jNQXAC9IVRw"
DADOS = {"url": URL, "formato_id": "mp3-320", "titulo": "Aula", "duracao": 600}
HEADERS = {"X-MediaFlow": "1", **AUTORIZACAO}

# Worker real (protocolo e argumentos); o motor só registra o trecho recebido e grava um arquivo.
SCRIPT = """
import sys
from datetime import UTC, datetime
from mediaflow.domain.eventos import EventoExecucao, ProgressoTransferencia
from mediaflow.domain.tarefas import EstadoTarefa as E
from mediaflow.services.motor.download import ResultadoDownload
from mediaflow.services.execucao import worker
def motor(url, formato, destino, *, tarefa_id, publicar_evento, trecho=None, reservado=0):
    publicar_evento(EventoExecucao(tarefa_id, 1, datetime.now(UTC), E.PREPARANDO))
    publicar_evento(EventoExecucao(tarefa_id, 2, datetime.now(UTC), E.BAIXANDO, ProgressoTransferencia(5,10,False,0,1,5)))
    publicar_evento(EventoExecucao(tarefa_id, 3, datetime.now(UTC), E.PROCESSANDO))
    arquivo = destino / tarefa_id.hex / ("media." + formato.split("-")[0])
    arquivo.parent.mkdir()
    arquivo.write_bytes(repr(trecho).encode())
    return ResultadoDownload(arquivo, formato, arquivo.stat().st_size, formato)
worker.executar_download = motor
raise SystemExit(worker.main())
"""


class SupervisorTeste(SupervisorDownloads):
    def _comando(self, registro, pasta, escrita):
        base = super()._comando(registro, pasta, escrita)
        return [sys.executable, "-c", SCRIPT, *base[3:]]


@pytest.fixture
def api(tmp_path):
    with TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=SupervisorTeste), base_url="http://127.0.0.1:8000",
                    client=("127.0.0.1", 50000), headers=HEADERS) as c:
        aceitar_termos(c)
        yield c


def aguardar(api, id, estados):
    prazo = time.monotonic() + 10
    while time.monotonic() < prazo:
        r = api.get(f"/api/downloads/{id}").json()
        if r["estado"] in estados:
            return r
        time.sleep(.03)
    pytest.fail("Estado esperado não alcançado")


def test_trecho_vai_ao_worker_e_ao_nome_do_arquivo(api):
    criado = api.post("/api/downloads", json={**DADOS, "trecho_inicio": 150, "trecho_fim": 540})
    assert criado.status_code == 202, criado.text
    dados = criado.json()
    assert (dados["trecho_inicio"], dados["trecho_fim"], dados["duracao"]) == (150, 540, 390)
    pronto = aguardar(api, dados["id"], {"concluido", "falhou"})
    assert pronto["estado"] == "concluido", pronto
    assert pronto["nome_arquivo"] == "Aula (2m30s–9m00s).mp3"
    arquivo = api.get(pronto["arquivo_url"])
    assert arquivo.status_code == 200
    assert arquivo.content == repr(Trecho(150, 540)).encode()
    assert "Aula (2m30s" in arquivo.headers["content-disposition"] or "Aula%20%282m30s" in arquivo.headers["content-disposition"]
    # Nova tentativa mantém o trecho.
    assert api.get(f"/api/downloads/{dados['id']}").json()["trecho_fim"] == 540


def test_midia_inteira_continua_sem_trecho(api):
    dados = api.post("/api/downloads", json=DADOS).json()
    pronto = aguardar(api, dados["id"], {"concluido", "falhou"})
    assert pronto["nome_arquivo"] == "Aula.mp3"
    assert api.get(pronto["arquivo_url"]).content == b"None"
    # Do início ao fim é a mídia inteira: nada a recortar.
    inteiro = api.post("/api/downloads", json={**DADOS, "trecho_inicio": 0, "trecho_fim": 600}).json()
    assert (inteiro["trecho_inicio"], inteiro["trecho_fim"], inteiro["duracao"]) == (None, None, 600)


@pytest.mark.parametrize("extra, mensagem", [
    ({"trecho_inicio": 10}, "Informe o início e o fim"),
    ({"trecho_inicio": 50, "trecho_fim": 50}, "depois do início"),
    ({"trecho_inicio": 0, "trecho_fim": 601}, "passa da duração"),
    ({"trecho_inicio": 0, "trecho_fim": 10, "duracao": None}, "não informou a duração"),
    ({"trecho_inicio": -1, "trecho_fim": 10}, ""),
    ({"trecho_inicio": 1.5, "trecho_fim": 10}, ""),
])
def test_trecho_invalido_e_recusado_antes_de_criar_tarefa(api, extra, mensagem):
    resposta = api.post("/api/downloads", json={**DADOS, **extra})
    assert resposta.status_code == 422
    assert mensagem in resposta.text
    assert api.get("/api/downloads").json() == []


def test_banco_guarda_o_trecho_e_recusa_trecho_incoerente(tmp_path):
    caminho = tmp_path / "tarefas.sqlite3"
    repo = RepositorioTarefas(caminho)
    registro = repo.criar(TarefaDownload.criar(URL, "mp4-720"), trecho=Trecho(5, 13))
    assert (registro.trecho_inicio, registro.trecho_fim) == (5, 13)
    with pytest.raises(ValueError):
        repo.criar(TarefaDownload.criar(URL, "mp4-ate-720"), trecho=Trecho(5, 13))
    # Mesmo fora do código, o banco não aceita um trecho pela metade ou invertido.
    with closing(sqlite3.connect(caminho)) as c:
        for inicio, fim in ((5, None), (None, 13), (13, 5), (0, 360_001)):
            with pytest.raises(sqlite3.IntegrityError):
                with c:
                    c.execute("UPDATE tarefas SET trecho_inicio = ?, trecho_fim = ? WHERE id = ?",
                              (inicio, fim, registro.tarefa.id.hex))


def test_comando_do_worker_leva_o_trecho(tmp_path):
    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    with SupervisorDownloads(repo, tmp_path / "downloads") as supervisor:
        com = repo.criar(TarefaDownload.criar(URL, "mp3-320"), trecho=Trecho(150, 540))
        sem = repo.criar(TarefaDownload.criar(URL, "mp3-320"))
        assert supervisor._comando(com, tmp_path, 9)[6] == "150-540"
        assert supervisor._comando(sem, tmp_path, 9)[6] == "-"
