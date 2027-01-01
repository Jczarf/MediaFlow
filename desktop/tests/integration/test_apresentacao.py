import hashlib
import json
from dataclasses import replace
from datetime import UTC, datetime
from pathlib import Path
from threading import Event
from uuid import uuid4

from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.tarefas import RepositorioTarefas
from mediaflow.services.execucao.supervisor import SupervisorDownloads
from mediaflow.services.infraestrutura import apresentacao
from mediaflow.services.infraestrutura.apresentacao import ApresentacaoLocal, DocumentoTermos

URL = "https://youtu.be/jNQXAC9IVRw"


def cliente(dados, **opcoes):
    return TestClient(criar_app(dados, token=TOKEN, **opcoes), base_url="http://127.0.0.1:8000",
                      client=("127.0.0.1", 50000), headers={"X-MediaFlow": "1", **AUTORIZACAO})


def test_documento_integral_concorda_com_fonte_e_licenca():
    raiz = Path(__file__).resolve().parents[3]
    blocos = (raiz / "docs/transparencia/termos-e-privacidade.md").read_text().strip().split("\n\n")
    # O cabeçalho e os divisores do GitHub ficam fora do texto aceito.
    _, versao, *partes = [bloco for bloco in blocos if not bloco.startswith("<p")]
    texto = "\n\n".join(partes)
    documento = DocumentoTermos.carregar()
    assert "<" not in documento.texto
    assert texto.strip() == documento.texto
    assert versao == f"Versão {documento.versao}"
    assert hashlib.sha256(documento.texto.encode()).hexdigest() == documento.sha256
    assert (raiz / "desktop/src/mediaflow/documentos/MediaFlow-MIT.txt").read_bytes() == (raiz / "LICENSE").read_bytes()


def test_aceite_explicito_bloqueia_operacoes_diretas_e_preserva_a_fila(tmp_path, monkeypatch):
    id_tarefa = uuid4()
    id_grupo = uuid4()
    entradas = [
        ("/api/media/info", {"url": URL}),
        ("/api/downloads", {"url": URL, "titulo": "Mídia", "formato_id": "mp4-240"}),
        ("/api/playlists", {}),
        (f"/api/downloads/{id_tarefa}/repetir", {}),
        (f"/api/grupos/{id_grupo}/repetir", {}),
    ]
    monkeypatch.setattr("mediaflow.services.execucao.runtime.diagnosticar", lambda: [])
    ciclo_bloqueado = Event()
    ciclo_liberado = Event()

    class Supervisor(SupervisorDownloads):
        def ciclo(self, *, reservar=True):
            (ciclo_liberado if reservar else ciclo_bloqueado).set()

    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    pendente = repo.criar(TarefaDownload.criar(URL, "mp4-240"), titulo="Pendente")
    aceite = tmp_path / "aceite-termos.json"
    with cliente(tmp_path, fabrica=Supervisor) as c:
        assert ciclo_bloqueado.wait(3)
        assert not ciclo_liberado.is_set()
        assert c.get("/api/fila").json()["itens"][0]["id"] == str(pendente.tarefa.id)
        assert c.get("/api/biblioteca").status_code == 200
        assert c.get("/api/licencas/mediaflow").text.startswith("MIT License")
        assert "Roboto-OFL-1.1.txt" in c.get("/api/licencas/terceiros").text
        assert not c.get("/api/motor").json()["pronto"]
        sobre = c.get("/api/sobre").json()
        assert sobre["desenvolvedor"] == "https://github.com/Jczarf"
        assert sobre["repositorio"] == "https://github.com/Jczarf/MediaFlow"
        assert not sobre["apoio"]
        for rota, corpo in entradas:
            assert c.post(rota, json=corpo).status_code == 403
        termos = c.get("/api/termos").json()
        assert not termos["aceito"]
        dados = {"versao": termos["versao"], "sha256": termos["sha256"]}
        for confirmado in (False, 1, "true"):
            assert c.post("/api/termos", json={**dados, "confirmado": confirmado}).status_code == 422
        assert c.post("/api/termos", json={**dados, "confirmado": True, "sha256": "obsoleto"}).status_code == 409
        assert c.post("/api/termos", json={**dados, "confirmado": True}, headers={"Origin": "https://exemplo.invalid"}).status_code == 403
        assert not aceite.exists()
        assert c.post("/api/sobre", json={"ocultar": True}).status_code == 204
        assert not c.get("/api/termos").json()["aceito"]
        aceitar_termos(c)
        assert ciclo_liberado.wait(3)
        assert c.get("/api/motor").json()["pronto"]
    registro = json.loads(aceite.read_text())
    assert registro == {**dados, "aceito_em": registro["aceito_em"]}
    assert datetime.fromisoformat(registro["aceito_em"]).tzinfo is UTC
    assert repo.obter(pendente.tarefa.id) == pendente

    with cliente(tmp_path, fabrica=Supervisor) as c:
        assert c.get("/api/termos").json()["aceito"]
        assert c.get("/api/sobre").json()["ocultar"]
        assert c.post("/api/sobre", json={"ocultar": False}).status_code == 204
        assert json.loads(aceite.read_text()) == registro


def test_aceite_corrompido_falha_de_gravacao_e_termos_atualizados(tmp_path, monkeypatch):
    caminho = tmp_path / "aceite-termos.json"
    caminho.write_text("{incompleto")
    with cliente(tmp_path) as c:
        documento = c.get("/api/termos").json()
        assert not documento["aceito"]
        corpo = {"versao": documento["versao"], "sha256": documento["sha256"], "confirmado": True}
        with monkeypatch.context() as falha:
            def disco_indisponivel(*_):
                raise OSError("Simulação de falha de escrita")

            falha.setattr(apresentacao, "gravar_json", disco_indisponivel)
            assert c.post("/api/termos", json=corpo).status_code == 503
            assert not c.get("/api/termos").json()["aceito"]
        aceitar_termos(c)

    original = DocumentoTermos.carregar()
    for novo in (replace(original, versao="2.0"),
                 replace(original, texto=original.texto + "!", sha256=hashlib.sha256((original.texto + "!").encode()).hexdigest())):
        monkeypatch.setattr(DocumentoTermos, "carregar", lambda: novo)
        assert not ApresentacaoLocal(tmp_path).aceito


def test_abertura_em_janela_fica_salva_com_o_programa(tmp_path, monkeypatch):
    from mediaflow.services.infraestrutura import janela
    monkeypatch.setattr(janela, "comando_do_navegador", lambda: ["chromium"])
    with cliente(tmp_path) as c:
        assert c.get("/api/janela").json() == {"janela": True, "disponivel": True}
        assert c.post("/api/janela", json={"janela": "não"}).status_code == 422
        assert c.post("/api/janela", json={"janela": False}).status_code == 204
        assert c.get("/api/janela").json()["janela"] is False
    monkeypatch.setattr(janela, "comando_do_navegador", lambda: None)
    with cliente(tmp_path) as c:
        assert c.get("/api/janela").json() == {"janela": False, "disponivel": False}
