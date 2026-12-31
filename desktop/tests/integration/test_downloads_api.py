import sqlite3
import sys
import time
from contextlib import closing
from datetime import UTC, datetime, timedelta
from threading import Event
from uuid import UUID, uuid4

import pytest
from fastapi.testclient import TestClient

from mediaflow.app import criar_app
from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.tarefas import VERSAO_SCHEMA, RepositorioTarefas
from mediaflow.services.execucao.supervisor import SupervisorDownloads

URL = "https://youtu.be/jNQXAC9IVRw"
DADOS = {"url": URL, "formato_id": "mp4-240", "titulo": "Teste", "miniatura": "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg"}
HEADERS = {"X-MediaFlow": "1", **AUTORIZACAO}
BASE = "http://127.0.0.1:8000"

# Processo independente, protocolo real. A mídia real é validada na suíte do motor.
SCRIPT = """
import sys, time
from datetime import UTC, datetime
from mediaflow.domain.eventos import EventoExecucao, ProgressoTransferencia
from mediaflow.domain.tarefas import EstadoTarefa as E
from mediaflow.services.motor.download import ResultadoDownload
from mediaflow.services.execucao import worker
def motor(url, formato, destino, *, tarefa_id, publicar_evento, reservado=0):
    publicar_evento(EventoExecucao(tarefa_id, 1, datetime.now(UTC), E.PREPARANDO))
    publicar_evento(EventoExecucao(tarefa_id, 2, datetime.now(UTC), E.BAIXANDO, ProgressoTransferencia(5,10,False,0,1,5)))
    time.sleep(.7)
    publicar_evento(EventoExecucao(tarefa_id, 3, datetime.now(UTC), E.PROCESSANDO))
    arquivo = destino / tarefa_id.hex / ("media."+formato.split("-")[0])
    arquivo.parent.mkdir()
    arquivo.write_bytes(b"0123456789")
    # Como o motor real: a política "mp4-ate-N" produz uma qualidade concreta.
    return ResultadoDownload(arquivo, formato, 10, "mp4-720" if formato.startswith("mp4-ate-") else formato)
worker.executar_download = motor
raise SystemExit(worker.main())
"""


class SupervisorTeste(SupervisorDownloads):
    def _comando(self, registro, pasta, escrita):
        base = super()._comando(registro, pasta, escrita)
        return [sys.executable, "-c", SCRIPT, *base[3:]]


@pytest.fixture
def api(tmp_path):
    with TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=SupervisorTeste), base_url=BASE,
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


def test_fluxo_api_e_arquivo(api):
    r = api.post("/api/downloads", json=DADOS)
    assert r.status_code == 202
    t = r.json()
    assert t["estado"] == "pendente"
    assert t["url"] == "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    assert t["titulo"] == "Teste"
    assert "arquivo" not in t
    id = t["id"]
    assert api.get(f"/api/downloads/{id}/arquivo").status_code == 409
    baixando = aguardar(api, id, ["baixando"])
    assert baixando["progresso"]["percentual"] == 50
    assert baixando["progresso"]["eta_transferencia_s"] == 1
    t = aguardar(api, id, ["concluido"])
    assert t["titulo"] == "Teste"
    assert t["progresso"] is None
    assert t["arquivo_url"] == f"/api/downloads/{id}/arquivo"
    arquivo = api.get(t["arquivo_url"])
    assert arquivo.status_code == 200
    assert arquivo.content == b"0123456789"
    assert "attachment" in arquivo.headers["content-disposition"]
    assert api.get("/api/downloads").json() == [t]


def test_cancelar_api(uma_por_vez, api):
    a = api.post("/api/downloads", json=DADOS).json()
    b = api.post("/api/downloads", json=DADOS).json()
    aguardar(api, a["id"], ["baixando"])
    assert api.post(f"/api/downloads/{b['id']}/cancelar", json={}).json()["estado"] == "cancelado"
    assert api.post(f"/api/downloads/{a['id']}/cancelar", json={}).json()["estado"] == "cancelando"
    aguardar(api, a["id"], ["cancelado"])


def test_repetir_api(uma_por_vez, api):
    a = api.post("/api/downloads", json=DADOS).json()
    b = api.post("/api/downloads", json=DADOS).json()
    assert api.post(f"/api/downloads/{b['id']}/cancelar", json={}).json()["estado"] == "cancelado"
    r = api.post(f"/api/downloads/{b['id']}/repetir", json={})
    assert r.status_code == 202
    nova = r.json()
    assert nova["id"] != b["id"] and nova["estado"] == "pendente"
    assert (nova["url"], nova["formato_id"], nova["titulo"], nova["miniatura"]) == (
        b["url"], b["formato_id"], "Teste", DADOS["miniatura"])
    assert api.get(f"/api/downloads/{b['id']}").json()["arquivado"] is True
    repetida = api.post(f"/api/downloads/{b['id']}/repetir", json={})
    assert repetida.status_code == 409
    assert repetida.json() == {"detail": "Esta tarefa não pode ser repetida. Consulte a fila novamente."}
    aguardar(api, nova["id"], ["concluido"])
    assert api.post(f"/api/downloads/{a['id']}/repetir", json={}).status_code == 409
    assert api.post(f"/api/downloads/{b['id']}/repetir", json={}, headers={"X-MediaFlow": ""}).status_code == 403


@pytest.mark.parametrize("headers", [
    {"Host": "malicioso.example"},
    {"Origin": "https://malicioso.example"},
    {"Origin": "http://127.0.0.1:9999"},
    {"Sec-Fetch-Site": "cross-site"},
    {"Sec-Fetch-Site": "same-site"},
    {"X-MediaFlow": ""},
])
def test_protecao_escrita(api, headers):
    assert api.post("/api/downloads", json=DADOS, headers=headers).status_code == 403
    assert api.get("/api/downloads").json() == []


def test_protecao_json(api):
    assert api.post("/api/downloads", content="x").status_code == 415


def test_host_e_origem_na_leitura(api):
    assert api.get("/api/downloads", headers={"Host": "evil.com"}).status_code == 403
    assert api.get("/api/downloads", headers={"Origin": "https://evil.com"}).status_code == 403
    assert api.get("/api/downloads", headers={"Origin": BASE}).status_code == 200
    assert api.get("/api/downloads").headers["cache-control"] == "no-store"


def test_cliente_remoto(tmp_path):
    with TestClient(criar_app(token=TOKEN, dados=tmp_path), base_url=BASE, client=("192.0.2.1", 50000)) as c:
        assert c.get("/api/health").status_code == 403


@pytest.mark.parametrize("dados, status", [
    ({**DADOS, "url": "https://example.com"}, 400),
    ({**DADOS, "formato_id": "best"}, 422),
    ({**DADOS, "destino": "/tmp"}, 422),
    ({**DADOS, "titulo": "x"*513}, 422),
])
def test_contrato(api, dados, status):
    assert api.post("/api/downloads", json=dados).status_code == status
    assert api.get("/api/downloads").json() == []


def test_miniatura_invalida(api):
    t = api.post("/api/downloads", json={**DADOS, "miniatura": "https://evil.com/image.jpg"}).json()
    assert t["miniatura"] is None


def test_tarefa_inexistente(api):
    id = uuid4()
    assert api.get(f"/api/downloads/{id}").status_code == 404
    assert api.post(f"/api/downloads/{id}/cancelar", json={}).status_code == 404
    assert api.post(f"/api/downloads/{id}/repetir", json={}).status_code == 404
    assert api.get(f"/api/downloads/{id}/arquivo").status_code == 404


def test_migracao_schema_1(tmp_path):
    caminho = tmp_path / "tarefas.sqlite3"
    repo = RepositorioTarefas(caminho)
    t = repo.criar(TarefaDownload.criar(URL, "mp3-320"))
    # Reproduzir o schema anterior removendo as duas colunas novas.
    with closing(sqlite3.connect(caminho)) as c, c:
        c.execute("DROP TRIGGER biblioteca_limpar_tarefa")
        c.execute("DROP VIEW biblioteca_organizacao")
        c.execute("DROP TABLE biblioteca_ajustes")
        c.execute("DROP TABLE biblioteca_grupos")
        # Desfaz o schema 5 (playlists e formato efetivo) antes de reduzir mais.
        c.execute("DROP TABLE operacoes")
        # Desfaz o schema 6 (trecho): o fim depende do início, sai primeiro.
        c.execute("ALTER TABLE tarefas DROP COLUMN trecho_fim")
        c.execute("ALTER TABLE tarefas DROP COLUMN trecho_inicio")
        for comando in ("DROP INDEX tarefas_grupo", "ALTER TABLE tarefas DROP COLUMN formato_efetivo",
                        "ALTER TABLE tarefas DROP COLUMN posicao", "ALTER TABLE tarefas DROP COLUMN grupo_id",
                        "DROP TABLE grupos"):
            c.execute(comando)
        c.execute("ALTER TABLE tarefas DROP COLUMN duracao")
        c.execute("ALTER TABLE tarefas DROP COLUMN arquivado")
        c.execute("ALTER TABLE tarefas DROP COLUMN titulo")
        c.execute("ALTER TABLE tarefas DROP COLUMN miniatura")
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 1")
    repo = RepositorioTarefas(caminho)
    assert repo.obter(t.tarefa.id) == t
    with closing(sqlite3.connect(caminho)) as c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == VERSAO_SCHEMA
    outro = repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo="Persistente")
    assert RepositorioTarefas(caminho).obter(outro.tarefa.id).titulo == "Persistente"


def test_configuracao_arquivamento_e_biblioteca(api, tmp_path):
    antigo = api.post("/api/downloads", json={**DADOS, "titulo": "Vídeo: / teste?"}).json()
    aguardar(api, antigo["id"], ["concluido"])
    destino = tmp_path / "novo"
    destino.mkdir()
    r = api.post("/api/configuracoes", json={"destino": str(destino)})
    assert r.status_code == 200
    assert r.json()["destino"] == str(destino)
    assert api.get("/api/configuracoes").json()["destino"] == str(destino)
    novo = api.post("/api/downloads", json={**DADOS, "titulo": "Novo vídeo"}).json()
    novo = aguardar(api, novo["id"], ["concluido"])
    assert novo["nome_arquivo"] == "Novo vídeo.mp4"
    assert (destino / novo["id"].replace("-", "") / novo["nome_arquivo"]).read_bytes() == b"0123456789"
    assert api.get(f"/api/downloads/{antigo['id']}/arquivo").content == b"0123456789"
    arquivados = api.post("/api/downloads/arquivar-concluidos", json={}).json()
    assert arquivados["arquivados"] == 2 and set(arquivados["ids"]) == {antigo["id"], novo["id"]}
    assert all(t["arquivado"] for t in api.get("/api/downloads").json())
    assert api.post("/api/downloads/arquivar-concluidos", json={}).json() == {"arquivados": 0, "ids": []}
    assert api.get(novo["arquivo_url"]).content == b"0123456789"


def test_configuracao_bloqueada_com_fila(api, tmp_path):
    destino = tmp_path / "novo"
    destino.mkdir()
    t = api.post("/api/downloads", json=DADOS).json()
    aguardar(api, t["id"], ["baixando"])
    assert api.post("/api/configuracoes", json={"destino": str(destino)}).status_code == 409


def test_arquivar_item_concluido_preserva_arquivo_e_demais_itens(api):
    primeiro = api.post("/api/downloads", json=DADOS).json()
    segundo = api.post("/api/downloads", json=DADOS).json()
    rota = f"/api/downloads/{primeiro['id']}/arquivar"
    assert api.post(rota, json={}).status_code == 409
    assert api.post(f"/api/downloads/{uuid4()}/arquivar", json={}).status_code == 404
    primeiro = aguardar(api, primeiro["id"], ["concluido"])
    aguardar(api, segundo["id"], ["concluido"])
    assert api.post(rota, json={}).status_code == 204
    assert api.post(rota, json={}).status_code == 204
    assert [t["id"] for t in api.get("/api/fila").json()["itens"]] == [segundo["id"]]
    assert {t["id"] for t in api.get("/api/biblioteca").json()["itens"]} == {primeiro["id"], segundo["id"]}
    assert api.get(primeiro["arquivo_url"]).content == b"0123456789"


@pytest.mark.parametrize("destino", ["relativo", "/", "/diretorio-inexistente-mediaflow"])
def test_destino_invalido(api, destino):
    assert api.post("/api/configuracoes", json={"destino": destino}).status_code == 400


def test_destino_persistido_e_arquivo_anterior(tmp_path):
    from mediaflow.services.infraestrutura.arquivos import arquivo_publicado
    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    raiz = tmp_path / "downloads"
    novo = tmp_path / "novo"
    novo.mkdir()
    with SupervisorTeste(repo, raiz) as s:
        r = repo.criar(TarefaDownload.criar(URL, "mp4-240"), titulo="Primeiro")
        s.executar_ate_ocioso()
        assert s.alterar_destino(str(novo)) == novo
    with SupervisorTeste(repo, raiz) as s:
        assert s.destino == novo
        r = repo.obter(r.tarefa.id)
        assert arquivo_publicado(r) == raiz / r.tarefa.id.hex / "Primeiro.mp4"
        assert repo.arquivar_concluidas() == 1
    assert RepositorioTarefas(repo.caminho).obter(r.tarefa.id).arquivado


def test_arquivo_removido_fica_indisponivel(api):
    t = api.post("/api/downloads", json=DADOS).json()
    t = aguardar(api, t["id"], ["concluido"])
    from uuid import UUID
    registro = api.app.state.runtime.repositorio.obter(UUID(t["id"]))
    registro.tarefa.arquivo.unlink()
    assert api.get(t["arquivo_url"]).status_code == 404
    assert api.get(f"/api/downloads/{t['id']}").json()["arquivo_url"] is None


def test_migracao_schema_2(tmp_path):
    caminho = tmp_path / "tarefas.sqlite3"
    repo = RepositorioTarefas(caminho)
    t = repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo="Persistente")
    with closing(sqlite3.connect(caminho)) as c, c:
        c.execute("DROP TRIGGER biblioteca_limpar_tarefa")
        c.execute("DROP VIEW biblioteca_organizacao")
        c.execute("DROP TABLE biblioteca_ajustes")
        c.execute("DROP TABLE biblioteca_grupos")
        # Desfaz o schema 5 (playlists e formato efetivo) antes de reduzir mais.
        c.execute("DROP TABLE operacoes")
        # Desfaz o schema 6 (trecho): o fim depende do início, sai primeiro.
        c.execute("ALTER TABLE tarefas DROP COLUMN trecho_fim")
        c.execute("ALTER TABLE tarefas DROP COLUMN trecho_inicio")
        for comando in ("DROP INDEX tarefas_grupo", "ALTER TABLE tarefas DROP COLUMN formato_efetivo",
                        "ALTER TABLE tarefas DROP COLUMN posicao", "ALTER TABLE tarefas DROP COLUMN grupo_id",
                        "DROP TABLE grupos"):
            c.execute(comando)
        c.execute("ALTER TABLE tarefas DROP COLUMN duracao")
        c.execute("ALTER TABLE tarefas DROP COLUMN arquivado")
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 2")
    assert RepositorioTarefas(caminho).obter(t.tarefa.id) == t


def test_prontidao_impede_criacao(tmp_path):
    from unittest.mock import patch
    with patch("mediaflow.services.execucao.runtime.diagnosticar", return_value=["FFmpeg ausente."]):
        with TestClient(criar_app(token=TOKEN, dados=tmp_path), base_url=BASE,
                        client=("127.0.0.1", 50000), headers=HEADERS) as c:
            aceitar_termos(c)
            assert c.get("/api/motor").json()["problemas"] == ["FFmpeg ausente."]
            assert c.post("/api/downloads", json=DADOS).status_code == 503


def test_espaco_minimo_na_entrada(api):
    from collections import namedtuple
    from unittest.mock import patch
    from mediaflow.services.motor.download import MARGEM_DISCO_BYTES
    Uso = namedtuple("Uso", "total used free")
    b = api.post("/api/downloads", json=DADOS).json()
    api.post(f"/api/downloads/{b['id']}/cancelar", json={})
    with patch("mediaflow.api.rotas.downloads.shutil.disk_usage", return_value=Uso(10**12, 0, MARGEM_DISCO_BYTES - 1)):
        for resposta in (api.post("/api/downloads", json=DADOS),
                         api.post(f"/api/downloads/{b['id']}/repetir", json={})):
            assert resposta.status_code == 507
            assert resposta.json() == {"detail": "Espaço insuficiente no destino de downloads."}
    assert len(api.get("/api/downloads").json()) == 1


def test_fila_e_biblioteca_paginadas(uma_por_vez, api):
    criadas = [api.post("/api/downloads", json={**DADOS, "titulo": f"Música {i}"}).json() for i in range(3)]
    for t in criadas:
        aguardar(api, t["id"], ["concluido"])
    fila = api.get("/api/fila", params={"limite": 2}).json()
    assert (fila["total"], fila["pagina"], fila["paginas"], fila["ha_concluidos"]) == (3, 0, 2, True)
    assert [t["id"] for t in fila["itens"]] == [t["id"] for t in criadas[:2]]
    assert [t["id"] for t in api.get("/api/fila", params={"limite": 2, "pagina": 9}).json()["itens"]] == [criadas[2]["id"]]
    assert api.post("/api/downloads/arquivar-concluidos", json={}).json()["arquivados"] == 3
    vazia = api.get("/api/fila").json()
    assert (vazia["itens"], vazia["total"], vazia["paginas"], vazia["ha_concluidos"]) == ([], 0, 1, False)
    # Biblioteca: concluídos inclusive arquivados, mais recentes primeiro, busca sem acento de caixa.
    biblioteca = api.get("/api/biblioteca", params={"busca": "MÚSICA"}).json()
    assert [t["id"] for t in biblioteca["itens"]] == [t["id"] for t in reversed(criadas)]
    assert all(t["arquivado"] for t in biblioteca["itens"])
    assert api.get("/api/biblioteca", params={"busca": "música 1"}).json()["total"] == 1


@pytest.mark.parametrize("caminho, params", [
    ("/api/fila", {"limite": 0}), ("/api/fila", {"limite": 101}), ("/api/fila", {"pagina": -1}),
    ("/api/biblioteca", {"busca": "x" * 201}), ("/api/biblioteca", {"limite": "muitos"}),
])
def test_paginacao_valida_parametros(api, caminho, params):
    assert api.get(caminho, params=params).status_code == 422


class SupervisorInstavel(SupervisorTeste):
    """Falha interna uma única vez, durante uma transferência real em andamento."""
    falhar = None

    def ciclo(self, *, reservar=True):
        if SupervisorInstavel.falhar is not None and \
                any(a.registro.tarefa.estado.value == "baixando" for a in self._ativas.values()):
            SupervisorInstavel.falhar = None
            raise RuntimeError("falha interna simulada")
        return super().ciclo(reservar=reservar)


def test_supervisor_reinicia_apos_falha_interna(tmp_path, monkeypatch):
    from mediaflow.services.execucao import runtime as modulo
    from mediaflow.services.execucao.supervisor import _grupo_vivo
    monkeypatch.setattr(modulo, "REINICIO_INICIAL_S", 0.05)
    SupervisorInstavel.falhar = True
    with TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=SupervisorInstavel), base_url=BASE,
                    client=("127.0.0.1", 50000), headers=HEADERS) as api:
        aceitar_termos(api)
        runtime = api.app.state.runtime
        original = runtime.supervisor
        a = api.post("/api/downloads", json=DADOS).json()
        aguardar(api, a["id"], ["baixando"])
        pid = next(iter(original._ativas.values())).processo.pid
        # A tarefa em curso fica interrompida (não cancelada) e pode ser repetida.
        assert aguardar(api, a["id"], ["interrompido"])["erro"] is None
        prazo = time.monotonic() + 10
        while not api.get("/api/motor").json()["pronto"]:
            assert time.monotonic() < prazo
            time.sleep(0.03)
        motor = api.get("/api/motor").json()
        assert (motor["reiniciando"], motor["reinicios"]) == (False, 1)
        assert runtime.supervisor is not original and not _grupo_vivo(pid)
        assert not list((tmp_path / "downloads" / ".mediaflow-work").iterdir())
        # O novo supervisor processa a fila normalmente.
        b = api.post(f"/api/downloads/{a['id']}/repetir", json={}).json()
        assert aguardar(api, b["id"], ["concluido"])["arquivo_url"]


def test_reinicio_persistente_recupera_supervisor(tmp_path, monkeypatch):
    from mediaflow.services.execucao import runtime as modulo
    monkeypatch.setattr(modulo, "REINICIO_INICIAL_S", 0.02)
    monkeypatch.setattr(modulo, "REINICIO_MAXIMO_S", 0.08)
    tentativas = []
    ultima_tentativa = Event()
    liberar = Event()

    class Fabrica(SupervisorTeste):
        criadas = 0
        def __init__(self, *args):
            Fabrica.criadas += 1
            if Fabrica.criadas > 1:
                tentativas.append(Fabrica.criadas)
                if len(tentativas) < 5:
                    raise RuntimeError("destino indisponível")
                ultima_tentativa.set()
                if not liberar.wait(10):
                    raise RuntimeError("Teste não liberou a última tentativa.")
            super().__init__(*args)
        def ciclo(self, *, reservar=True):
            if Fabrica.criadas == 1:
                raise RuntimeError("falha interna")
            return super().ciclo(reservar=reservar)

    with TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=Fabrica), base_url=BASE,
                    client=("127.0.0.1", 50000), headers=HEADERS) as api:
        try:
            assert ultima_tentativa.wait(10)
            estado = api.get("/api/motor").json()
            assert estado["reiniciando"] and not estado["ativo"]
        finally:
            liberar.set()
        prazo = time.monotonic() + 10
        while not api.get("/api/motor").json()["ativo"]:
            assert time.monotonic() < prazo
            time.sleep(0.01)
        assert api.get("/api/motor").json()["reinicios"] == 1
    assert len(tentativas) == 5


def test_registro_em_arquivo_sem_dados_da_midia(tmp_path):
    import logging
    from unittest.mock import patch
    antes = list(logging.getLogger("mediaflow").handlers)
    with TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=SupervisorTeste), base_url=BASE,
                    client=("127.0.0.1", 50000), headers=HEADERS, raise_server_exceptions=False) as api:
        aceitar_termos(api)
        t = api.post("/api/downloads", json={**DADOS, "titulo": "Título secreto"}).json()
        aguardar(api, t["id"], ["concluido"])
        config = api.get("/api/configuracoes").json()
        assert config["registro"] == str(tmp_path / "logs" / "mediaflow.log")
        assert config["versoes"]["mediaflow"] and config["avisos"] == []
        motor = api.get("/api/motor").json()
        assert motor["versoes"]["mediaflow"] and motor["versoes"]["yt_dlp"] and motor["avisos"] == []
        # Exceção não tratada: rota e pilha registradas, mensagem (com URL) não.
        with patch("mediaflow.api.rotas.midia.extrair_metadados", side_effect=RuntimeError("https://youtu.be/segredo")):
            assert api.post("/api/media/info", json={"url": URL}).status_code == 500
    texto = (tmp_path / "logs" / "mediaflow.log").read_text(encoding="utf-8")
    assert "MediaFlow" in texto and "iniciado; yt-dlp" in texto and "MediaFlow encerrado." in texto
    assert f"Tarefa {t['id']} (mp4-240) criada." in texto
    assert f"Tarefa {t['id']} (mp4-240): pendente -> preparando" in texto
    assert f"Tarefa {t['id']} (mp4-240): processando -> concluido" in texto
    assert "Erro não tratado em POST /api/media/info." in texto and "builtins.RuntimeError" in texto
    for privado in ("youtu", "jNQXAC9IVRw", "Título secreto", "segredo", str(tmp_path / "downloads")):
        assert privado not in texto, privado
    # Handler removido no encerramento: nada vaza entre instâncias.
    assert logging.getLogger("mediaflow").handlers == antes


def test_dados_privados_para_outros_usuarios(tmp_path):
    import stat as st
    modo = lambda p: st.S_IMODE(p.stat().st_mode)
    dados = tmp_path / "dados"
    # Instalação anterior com permissões abertas: o MediaFlow as restringe.
    (dados / "logs").mkdir(parents=True, mode=0o755)
    dados.chmod(0o755)
    (dados / "logs" / "mediaflow.log.1").write_text("antigo")
    (dados / "logs" / "mediaflow.log.1").chmod(0o644)
    with TestClient(criar_app(token=TOKEN, dados=dados, fabrica=SupervisorTeste), base_url=BASE,
                    client=("127.0.0.1", 50000), headers=HEADERS) as api:
        destino = tmp_path / "destino"; destino.mkdir()
        assert api.post("/api/configuracoes", json={"destino": str(destino)}).status_code == 200
    assert modo(dados) == 0o700 and modo(dados / "logs") == 0o700
    for arquivo in ("tarefas.sqlite3", "configuracao.json", "logs/mediaflow.log", "logs/mediaflow.log.1"):
        assert modo(dados / arquivo) == 0o600, arquivo


def test_diretorio_compartilhado_nao_e_alterado(tmp_path):
    from mediaflow.services.infraestrutura.privado import preparar_diretorio
    compartilhado = tmp_path / "compartilhado"; compartilhado.mkdir(mode=0o755)
    compartilhado.chmod(0o755)
    (compartilhado / "documento.txt").write_text("do usuário")
    preparar_diretorio(compartilhado)
    assert compartilhado.stat().st_mode & 0o777 == 0o755


def test_configuracoes_mesmo_contrato_no_get_e_no_post(tmp_path, monkeypatch):
    from mediaflow.services.execucao import runtime as modulo
    aviso = [{"codigo": "ytdlp_desatualizado", "mensagem": "Antigo.", "comando": "pip install -U yt-dlp"}]
    monkeypatch.setattr(modulo, "avisos", lambda: aviso)
    with TestClient(criar_app(token=TOKEN, dados=tmp_path / "dados", fabrica=SupervisorTeste), base_url=BASE,
                    client=("127.0.0.1", 50000), headers=HEADERS) as api:
        lido = api.get("/api/configuracoes").json()
        destino = tmp_path / "destino"; destino.mkdir()
        salvo = api.post("/api/configuracoes", json={"destino": str(destino)}).json()
    assert set(salvo) == set(lido) == {"destino", "problemas", "avisos", "registro", "versoes", "espaco"}
    assert salvo["avisos"] == lido["avisos"] == aviso
    assert salvo["destino"] == str(destino)


def test_migracao_schema_3_e_duracao(tmp_path):
    caminho = tmp_path / "tarefas.sqlite3"
    repo = RepositorioTarefas(caminho)
    t = repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo="Persistente")
    with closing(sqlite3.connect(caminho)) as c, c:
        c.execute("DROP TRIGGER biblioteca_limpar_tarefa")
        c.execute("DROP VIEW biblioteca_organizacao")
        c.execute("DROP TABLE biblioteca_ajustes")
        c.execute("DROP TABLE biblioteca_grupos")
        # Desfaz o schema 5 (playlists e formato efetivo) antes de reduzir mais.
        c.execute("DROP TABLE operacoes")
        # Desfaz o schema 6 (trecho): o fim depende do início, sai primeiro.
        c.execute("ALTER TABLE tarefas DROP COLUMN trecho_fim")
        c.execute("ALTER TABLE tarefas DROP COLUMN trecho_inicio")
        for comando in ("DROP INDEX tarefas_grupo", "ALTER TABLE tarefas DROP COLUMN formato_efetivo",
                        "ALTER TABLE tarefas DROP COLUMN posicao", "ALTER TABLE tarefas DROP COLUMN grupo_id",
                        "DROP TABLE grupos"):
            c.execute(comando)
        c.execute("ALTER TABLE tarefas DROP COLUMN duracao")
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 3")
    repo = RepositorioTarefas(caminho)
    assert repo.obter(t.tarefa.id) == t and repo.obter(t.tarefa.id).duracao is None
    with closing(sqlite3.connect(caminho)) as c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == VERSAO_SCHEMA
    com = repo.criar(TarefaDownload.criar(URL, "mp4-240"), duracao=624.5)
    assert RepositorioTarefas(caminho).obter(com.tarefa.id).duracao == 624.5
    for invalida in (-1, float("inf"), float("nan"), "10", 1e8):
        with pytest.raises(ValueError):
            repo.criar(TarefaDownload.criar(URL, "mp4-240"), duracao=invalida)
    # A restrição também vale no próprio banco.
    with closing(sqlite3.connect(caminho)) as c, pytest.raises(sqlite3.IntegrityError):
        c.execute("UPDATE tarefas SET duracao = -5")


def test_duracao_na_api_e_na_repeticao(api):
    t = api.post("/api/downloads", json={**DADOS, "duracao": 624}).json()
    assert t["duracao"] == 624
    assert api.post("/api/downloads", json={**DADOS, "duracao": -1}).status_code == 422
    b = api.post("/api/downloads", json={**DADOS, "duracao": 19.5}).json()
    api.post(f"/api/downloads/{b['id']}/cancelar", json={})
    assert api.post(f"/api/downloads/{b['id']}/repetir", json={}).json()["duracao"] == 19.5


def test_reproducao_inline_com_intervalo(api):
    t = api.post("/api/downloads", json=DADOS).json()
    t = aguardar(api, t["id"], ["concluido"])
    salvar = api.get(t["arquivo_url"])
    assert salvar.headers["content-type"] == "application/octet-stream"
    assert salvar.headers["content-disposition"].startswith("attachment")
    tocar = api.get(t["arquivo_url"], params={"reproduzir": "true"}, headers={"Range": "bytes=2-5"})
    assert tocar.status_code == 206 and tocar.content == b"2345"
    assert tocar.headers["content-type"] == "video/mp4"
    assert tocar.headers["content-disposition"].startswith("inline")


def test_atividade_recente(api):
    a = api.post("/api/downloads", json={**DADOS, "titulo": "Primeiro"}).json()
    aguardar(api, a["id"], ["concluido"])
    b = api.post("/api/downloads", json={**DADOS, "titulo": "Segundo"}).json()
    aguardar(api, b["id"], ["concluido"])
    pendente = api.post("/api/downloads", json=DADOS).json()
    api.post(f"/api/downloads/{pendente['id']}/cancelar", json={})
    dados = api.get("/api/atividade", params={"limite": 5}).json()
    # Mais recente primeiro; cancelados pelo próprio usuário não viram notificação.
    assert [t["titulo"] for t in dados["itens"]] == ["Segundo", "Primeiro"]
    assert dados["avisos"] == []


def test_abrir_destino_somente_o_configurado(api):
    from unittest.mock import patch
    with patch("mediaflow.api.rotas.sistema.subprocess.Popen") as popen:
        r = api.post("/api/destino/abrir", json={"caminho": "/etc"})
    assert r.status_code == 204
    argumentos = popen.call_args.args[0]
    assert argumentos[0].endswith("xdg-open")
    assert argumentos[1] == api.get("/api/configuracoes").json()["destino"]
    with patch("mediaflow.api.rotas.sistema.shutil.which", return_value=None):
        assert api.post("/api/destino/abrir", json={}).status_code == 501


def test_tarefa_de_outra_origem_guarda_endereco_canonico(api):
    r = api.post("/api/downloads", json={
        "url": "https://twitter.com/perfil/status/719944021058060289/video/1", "formato_id": "mp4-720",
        "titulo": "Publicação", "miniatura": "https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/a.jpg",
    })
    assert r.status_code == 202
    dados = r.json()
    assert dados["url"] == "https://x.com/i/status/719944021058060289"
    assert dados["miniatura"] == "https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/a.jpg"
    aguardar(api, dados["id"], {"concluido"})

    # Miniatura de outro domínio é descartada; playlist não vira tarefa única.
    r = api.post("/api/downloads", json={
        "url": "https://www.tiktok.com/@a/video/7059698374567611694", "formato_id": "mp4-576",
        "miniatura": "https://i.ytimg.com/vi/x/hq.jpg",
    })
    assert r.status_code == 202 and r.json()["miniatura"] is None
    r = api.post("/api/downloads", json={
        "url": "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf", "formato_id": "mp4-720",
    })
    assert r.status_code == 400


PLAYLIST = {
    "url": "https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
    "titulo": "Curso", "autor": "Canal", "total": 4, "formato_id": "mp4-ate-720",
    "itens": [
        {"posicao": 1, "id": "aaaaaaaaaa1", "titulo": "Aula 1", "duracao": 60},
        {"posicao": 3, "id": "aaaaaaaaaa3", "titulo": "Aula 3"},
        {"posicao": 4, "id": "aaaaaaaaaa1", "titulo": "Aula 1 (repetida)"},
    ],
}


def test_playlist_em_lote_sequencial_cancelavel_e_repetivel(api):
    r = api.post("/api/playlists", json={**PLAYLIST, "ignorar_existentes": False})
    assert r.status_code == 202, r.text
    criado = r.json()
    assert (criado["criadas"], criado["ignoradas"]) == (3, 0)
    grupo = criado["grupo"]["id"]

    detalhe = api.get(f"/api/grupos/{grupo}").json()
    assert [(i["posicao"], i["titulo"]) for i in detalhe["itens"]] == [(1, "Aula 1"), (3, "Aula 3"), (4, "Aula 1 (repetida)")]
    # Nas seções, a playlist vem resumida; os itens, só se estiver aberta, e nunca misturados às avulsas.
    s = api.get("/api/fila/secoes").json()
    assert ([g["id"] for g in s["grupos"]], s["itens_grupos"], s["fila"], s["problemas"]) == ([grupo], {}, [], [])
    s = api.get("/api/fila/secoes", params={"abertas": [grupo], "playlist": 2}).json()
    assert {i["grupo_id"] for i in s["itens_grupos"][grupo]} == {grupo} and len(s["itens_grupos"][grupo]) <= 2
    assert all(i["grupo_id"] == grupo and i["origem"] == "youtube" for i in detalhe["itens"])

    # A fila traz o resumo da playlist junto com as tarefas da página.
    fila = api.get("/api/fila").json()
    resumo = next(g for g in fila["grupos"] if g["id"] == grupo)
    assert resumo["selecionados"] == 3 and resumo["titulo"] == "Curso"

    # Cancelar a playlist com o primeiro item em andamento: os demais nunca começam.
    aguardar(api, detalhe["itens"][0]["id"], ["baixando"])
    assert api.post(f"/api/grupos/{grupo}/cancelar", json={}).json()["canceladas"] == 3
    for item in detalhe["itens"]:
        aguardar(api, item["id"], ["cancelado"])
    assert api.get(f"/api/grupos/{grupo}").json()["grupo"]["contagem"] == {"cancelado": 3}

    # Repetir só os itens sem sucesso: novas tentativas na mesma posição, executadas em ordem.
    assert api.post(f"/api/grupos/{grupo}/repetir", json={}).json() == {"repetidas": 3}
    itens = api.get(f"/api/grupos/{grupo}").json()["itens"]
    assert [i["posicao"] for i in itens] == [1, 3, 4]
    for item in itens:
        aguardar(api, item["id"], ["concluido"])
    assert api.get(f"/api/grupos/{grupo}").json()["grupo"]["contagem"] == {"concluido": 3}
    assert api.post(f"/api/grupos/{grupo}/repetir", json={}).json() == {"repetidas": 0}

    # Vídeos já baixados no formato equivalente são reconhecidos e podem ser pulados.
    assert api.get(f"/api/grupos/{grupo}").json()["itens"][0]["formato_efetivo"] == "mp4-720"
    existentes = {"ids": ["aaaaaaaaaa1", "zzzzzzzzzzz"], "formato_id": "mp4-ate-720"}
    assert api.post("/api/playlists/existentes", json=existentes).json() == {"ids": ["aaaaaaaaaa1"]}
    assert api.post("/api/playlists/existentes", json={**existentes, "formato_id": "mp4-ate-480"}).json() == {"ids": []}
    assert api.post("/api/playlists/existentes", json={**existentes, "formato_id": "mp3-320"}).json() == {"ids": []}
    # Todos os vídeos já estão na biblioteca: nada é criado, nem a playlist.
    assert api.post("/api/playlists", json=PLAYLIST).json() == {"grupo": None, "criadas": 0, "ignoradas": 3}
    biblioteca = api.get("/api/biblioteca", params={"origem": "youtube"}).json()
    assert biblioteca["total"] == 3
    # Arquivo apagado fora do app: o registro concluído não basta para pular o vídeo.
    repositorio = api.app.state.runtime.repositorio
    for tarefa in repositorio.tarefas_do_grupo(UUID(grupo)):
        if tarefa.tarefa.url.endswith("aaaaaaaaaa1"):
            tarefa.tarefa.arquivo.unlink()
    assert api.post("/api/playlists/existentes", json=existentes).json() == {"ids": []}
    assert api.get("/api/biblioteca", params={"origem": "tiktok"}).json()["total"] == 0
    assert api.get("/api/biblioteca", params={"origem": "vimeo"}).status_code == 400


@pytest.mark.parametrize("formato, status", [
    ("mp4-1080", 202), ("mp4-2160-vp9", 202), ("mp4-1440-av1", 202), ("mp3-320", 202), ("m4a-original", 202),
    ("mp4-ate-1080", 422), ("mp4-max-2160", 422), ("mp4-1080-hevc", 422), ("m4a-128", 422), ("mp4-2160-vp9\n", 422),
])
def test_formatos_aceitos_num_download(api, formato, status):
    assert api.post("/api/downloads", json={**DADOS, "formato_id": formato}).status_code == status


@pytest.mark.parametrize("formato, status", [
    ("mp4-ate-1080", 202), ("mp4-max-2160", 202), ("mp4-max-1440", 202), ("m4a-original", 202),
    ("mp4-max-4320", 422), ("mp4-2160-vp9", 422), ("mp4-max-2160-vp9", 422),
])
def test_formatos_aceitos_numa_playlist(api, formato, status):
    resposta = api.post("/api/playlists", json={**PLAYLIST, "formato_id": formato})
    assert resposta.status_code == status
    if status == 202:
        grupo = resposta.json()["grupo"]
        assert grupo["formato_id"] == formato
        assert {i["formato_id"] for i in api.get(f"/api/grupos/{grupo['id']}").json()["itens"]} == {formato}


def test_playlist_valida_endereco_e_itens(api):
    assert api.post("/api/playlists", json={**PLAYLIST, "url": "https://www.youtube.com/watch?v=aaaaaaaaaa1"}).status_code == 400
    assert api.post("/api/playlists", json={**PLAYLIST, "url": "https://x.com/a/status/719944021058060289"}).status_code == 400
    assert api.post("/api/playlists", json={**PLAYLIST, "formato_id": "mp4-720"}).status_code == 422
    assert api.post("/api/playlists", json={**PLAYLIST, "itens": []}).status_code == 422
    assert api.post("/api/playlists", json={**PLAYLIST, "itens": [PLAYLIST["itens"][0], PLAYLIST["itens"][0]]}).status_code == 422
    # Mesmo limite da consulta: no máximo 1.000 vídeos por playlist.
    demais = [{"posicao": n, "id": f"v{n:010d}", "titulo": f"V{n}"} for n in range(1, 1002)]
    assert api.post("/api/playlists", json={**PLAYLIST, "itens": demais}).status_code == 422
    assert api.post("/api/playlists", json={**PLAYLIST, "itens": [{"posicao": 1, "id": "../etc/pass"}]}).status_code == 422
    assert api.get(f"/api/grupos/{uuid4()}").status_code == 404
    assert api.get("/api/fila").json()["total"] == 0


def test_concluidos_saem_da_fila_sozinhos(api, monkeypatch):
    from datetime import timedelta
    from mediaflow.api.rotas import downloads
    t = aguardar(api, api.post("/api/downloads", json=DADOS).json()["id"], ["concluido"])
    assert [i["id"] for i in api.get("/api/fila").json()["itens"]] == [t["id"]]
    monkeypatch.setattr(downloads, "CONCLUIDAS_NA_FILA", timedelta(0))
    fila = api.get("/api/fila").json()
    assert (fila["itens"], fila["total"], fila["paginas"]) == ([], 0, 1)
    # Continua na biblioteca, sem precisar ser arquivado.
    assert [i["id"] for i in api.get("/api/biblioteca").json()["itens"]] == [t["id"]]
    # Cancelados e falhas pedem decisão: ficam.
    cancelada = api.post("/api/downloads", json=DADOS).json()["id"]
    api.post(f"/api/downloads/{cancelada}/cancelar", json={})
    estado = aguardar(api, cancelada, ["cancelado", "concluido"])["estado"]
    assert api.get("/api/fila").json()["total"] == (1 if estado == "cancelado" else 0)


def test_secoes_da_fila(uma_por_vez, api):
    a = api.post("/api/downloads", json=DADOS).json()
    b = api.post("/api/downloads", json=DADOS).json()
    c = api.post("/api/downloads", json=DADOS).json()
    aguardar(api, a["id"], ["baixando"])
    api.post(f"/api/downloads/{b['id']}/cancelar", json={})
    s = api.get("/api/fila/secoes").json()
    assert [[i["id"] for i in s[nome]] for nome in ("andamento", "fila", "problemas")] == [[a["id"]], [c["id"]], [b["id"]]]
    assert s["totais"] == {"ativas": 1, "pendentes": 1, "fila": 1, "problemas": 1, "repetiveis": 0, "total": 3}
    # A cancelada não é repetida; limpar esconde antes (Desfazer) e depois tira da fila.
    assert api.post("/api/fila/problemas/repetir", json={}).json() == {"repetidas": 0}
    ate = s["problemas"][0]["finalizado_em"]
    assert api.get("/api/fila/secoes", params={"problemas_apos": ate}).json()["problemas"] == []
    assert len(api.get("/api/fila/secoes").json()["problemas"]) == 1
    assert api.post("/api/fila/problemas/remover", json={"ate": ate}).json() == {"removidos": 1}
    assert api.get("/api/fila/secoes").json()["problemas"] == []
    assert api.post("/api/fila/problemas/remover", json={"ate": "2026-01-01T00:00:00"}).status_code == 422
    assert api.post("/api/fila/problemas/remover", json={"ate": ate}, headers={"X-MediaFlow": ""}).status_code == 403
    assert api.post("/api/fila/problemas/repetir", json={}, headers={"X-MediaFlow": ""}).status_code == 403
    assert api.get("/api/fila/secoes", params={"fila": 0}).status_code == 422
    assert "problemas_apos" not in s


def test_origem_parada_aparece_na_fila_e_pode_tentar_ja(uma_por_vez, api):
    from mediaflow.services.motor.falhas import CodigoFalha
    supervisor = api.app.state.runtime.supervisor
    assert api.get("/api/fila/secoes").json()["paradas"] == []
    a = api.post("/api/downloads", json=DADOS).json()
    b = api.post("/api/downloads", json=DADOS).json()
    aguardar(api, a["id"], ["baixando"])
    antes = datetime.now(UTC)
    with supervisor._mutex:
        for _ in range(3):
            supervisor.esperas.falhou(UUID(b["id"]), "youtube", CodigoFalha.REDE, avancou=False)
            supervisor.esperas.falhou(uuid4(), "tiktok", CodigoFalha.LIMITE, avancou=False)
    s = api.get("/api/fila/secoes").json()
    # Só a origem que tem alguém esperando; o TikTok não tem nada na fila.
    (parada,) = s["paradas"]
    assert (parada["origem"], parada["motivo"]) == ("youtube", "rede")
    assert timedelta(0) < datetime.fromisoformat(parada["proxima_tentativa"]) - antes < timedelta(seconds=10)
    assert [(i["id"], i["tentativas"]) for i in s["fila"]] == [(b["id"], 3)]
    assert s["andamento"][0]["tentativas"] == 0

    assert api.post("/api/fila/tentar-agora", json={}, headers={"X-MediaFlow": ""}).status_code == 403
    assert api.post("/api/fila/tentar-agora", json={}).status_code == 204
    assert api.get("/api/fila/secoes").json()["paradas"] == []
    # O download em curso termina e a vez passa para quem esperava.
    aguardar(api, b["id"], ["concluido"])


def test_remover_da_fila(uma_por_vez, api):
    a = api.post("/api/downloads", json=DADOS).json()
    b = api.post("/api/downloads", json=DADOS).json()
    aguardar(api, a["id"], ["baixando"])
    api.post(f"/api/downloads/{b['id']}/cancelar", json={})
    # A ativa não sai por aqui.
    assert api.post("/api/downloads/remover", json={"ids": [a["id"], b["id"]]}).json() == {"removidos": 1}
    assert [i["id"] for i in api.get("/api/fila").json()["itens"]] == [a["id"]]
    assert api.post("/api/downloads/remover", json={"ids": []}).status_code == 422
    assert api.post("/api/downloads/remover", json={"ids": [a["id"]]}, headers={"X-MediaFlow": ""}).status_code == 403


def test_desfazer_limpar_concluidos(api):
    t = aguardar(api, api.post("/api/downloads", json=DADOS).json()["id"], ["concluido"])
    ids = api.post("/api/downloads/arquivar-concluidos", json={}).json()["ids"]
    assert api.get("/api/fila").json()["total"] == 0
    assert api.post("/api/downloads/desarquivar", json={"ids": ids}).json() == {"desarquivados": 1}
    assert [i["id"] for i in api.get("/api/fila").json()["itens"]] == [t["id"]]
    # Desarquivar de novo, ou uma tarefa desconhecida, não altera nada.
    assert api.post("/api/downloads/desarquivar", json={"ids": [t["id"], str(uuid4())]}).json() == {"desarquivados": 0}
    assert api.post("/api/downloads/desarquivar", json={"ids": []}).status_code == 422


def test_excluir_da_biblioteca_apaga_so_o_que_foi_publicado(api, tmp_path):
    video = aguardar(api, api.post("/api/downloads", json={**DADOS, "titulo": "Vídeo"}).json()["id"], ["concluido"])
    audio = aguardar(api, api.post("/api/downloads", json={**DADOS, "formato_id": "mp3-320", "titulo": "Áudio"}).json()["id"], ["concluido"])
    pendente = api.post("/api/downloads", json={**DADOS, "titulo": "Pendente"}).json()
    destino = api.get("/api/configuracoes").json()["destino"]
    from pathlib import Path
    arquivo_video = Path(destino) / video["id"].replace("-", "") / video["nome_arquivo"]
    arquivo_audio = Path(destino) / audio["id"].replace("-", "") / audio["nome_arquivo"]
    # Alterado fora do MediaFlow: o registro sai, mas o arquivo não é apagado.
    arquivo_audio.write_bytes(b"alterado pelo usuario")
    r = api.post("/api/biblioteca/excluir", json={"ids": [video["id"], audio["id"], pendente["id"], str(uuid4())]})
    assert r.json() == {"excluidos": 2, "falhas": 1}
    assert not arquivo_video.exists() and not arquivo_video.parent.exists()
    assert arquivo_audio.read_bytes() == b"alterado pelo usuario"
    assert api.get("/api/biblioteca").json()["total"] == 0
    # A tarefa ainda não concluída continua na fila.
    assert api.get(f"/api/downloads/{pendente['id']}").status_code == 200
    assert api.post("/api/biblioteca/excluir", json={"ids": ["nao-e-uuid"]}).status_code == 422
    assert api.post("/api/biblioteca/excluir", json={"ids": [str(uuid4())] * 101}).status_code == 422


def test_exclusao_interrompida_preserva_arquivo_e_demais_registros(tmp_path, monkeypatch):
    from pathlib import Path
    from mediaflow.api.rotas import downloads

    def cliente():
        return TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=SupervisorTeste),
                          base_url=BASE, client=("127.0.0.1", 50000), headers=HEADERS)

    with cliente() as c:
        aceitar_termos(c)
        alvo = aguardar(c, c.post("/api/downloads", json=DADOS).json()["id"], ["concluido"])
        outro = aguardar(c, c.post("/api/downloads", json={**DADOS, "formato_id": "mp3-320"}).json()["id"], ["concluido"])
        destino = Path(c.get("/api/configuracoes").json()["destino"])
        arquivo = destino / UUID(alvo["id"]).hex / alvo["nome_arquivo"]
        preservado = destino / UUID(outro["id"]).hex / outro["nome_arquivo"]

        def interromper(registro):
            assert registro.tarefa.id == UUID(alvo["id"])
            assert arquivo.read_bytes() == b"0123456789"
            raise RuntimeError("Interrupção antes de apagar o arquivo")

        with monkeypatch.context() as m:
            m.setattr(downloads, "apagar_publicado", interromper)
            resposta = c.post("/api/biblioteca/excluir", json={"ids": [alvo["id"]]})
            assert resposta.status_code == 500

    with cliente() as c:
        assert [t["id"] for t in c.get("/api/biblioteca").json()["itens"]] == [outro["id"]]
        assert arquivo.read_bytes() == preservado.read_bytes() == b"0123456789"
        assert c.post("/api/biblioteca/excluir", json={"ids": [alvo["id"]]}).json() == {"excluidos": 0, "falhas": 0}
        assert arquivo.read_bytes() == b"0123456789"
    with sqlite3.connect(tmp_path / "tarefas.sqlite3") as banco:
        assert banco.execute("PRAGMA integrity_check").fetchone()[0] == "ok"


def test_excluir_exige_cabecalho_da_interface(api):
    t = aguardar(api, api.post("/api/downloads", json=DADOS).json()["id"], ["concluido"])
    r = api.post("/api/biblioteca/excluir", json={"ids": [t["id"]]}, headers={"X-MediaFlow": ""})
    assert r.status_code in (400, 403)
    assert api.get("/api/biblioteca").json()["total"] == 1


def test_biblioteca_por_tipo_e_ordem(api):
    criadas = []
    for titulo, formato in (("banana", "mp4-240"), ("Ábaco", "mp3-320"), ("cereja", "mp3-320")):
        criadas.append(aguardar(api, api.post("/api/downloads", json={**DADOS, "titulo": titulo, "formato_id": formato}).json()["id"], ["concluido"]))
    titulos = lambda **p: [t["titulo"] for t in api.get("/api/biblioteca", params=p).json()["itens"]]
    assert titulos(tipo="audio") == ["cereja", "Ábaco"]
    assert titulos(tipo="video") == ["banana"]
    assert titulos(ordem="nome") == ["Ábaco", "banana", "cereja"]
    assert titulos(tipo="audio", ordem="nome") == ["Ábaco", "cereja"]
    assert api.get("/api/biblioteca", params={"tipo": "imagem"}).status_code == 422
    assert api.get("/api/biblioteca", params={"ordem": "aleatoria"}).status_code == 422

def test_download_idempotente_reabre_e_nao_recria_excluido(tmp_path):
    chave = {"Idempotency-Key": str(uuid4())}
    def cliente():
        return TestClient(criar_app(token=TOKEN, dados=tmp_path, fabrica=SupervisorTeste), base_url=BASE,
                          client=("127.0.0.1", 50000), headers=HEADERS)
    with cliente() as c:
        aceitar_termos(c)
        primeiro = c.post("/api/downloads", json=DADOS, headers=chave)
        assert primeiro.status_code == 202, primeiro.text
        identidade = primeiro.json()["id"]
        assert c.post("/api/downloads", json=DADOS, headers=chave).json()["id"] == identidade
        assert c.post("/api/downloads", json={**DADOS, "formato_id": "mp3-320"}, headers=chave).status_code == 409
        assert c.post("/api/downloads", json=DADOS, headers={"Idempotency-Key": "invalida"}).status_code == 400
        assert len(c.get("/api/downloads").json()) == 1
        aguardar(c, identidade, ["concluido"])
    with cliente() as c:
        assert c.post("/api/downloads", json=DADOS, headers=chave).json()["id"] == identidade
        assert len(c.get("/api/downloads").json()) == 1
        assert c.post("/api/biblioteca/excluir", json={"ids": [identidade]}).json()["excluidos"] == 1
        assert c.post("/api/downloads", json=DADOS, headers=chave).status_code == 410
        assert c.get("/api/downloads").json() == []
        assert c.post("/api/downloads", json=DADOS, headers={"Idempotency-Key": str(uuid4())}).json()["id"] != identidade


def test_playlist_idempotente_inclusive_quando_todos_ignorados(api):
    chave = {"Idempotency-Key": str(uuid4())}
    r = api.post("/api/playlists", json=PLAYLIST, headers=chave)
    assert r.status_code == 202, r.text
    grupo = r.json()["grupo"]["id"]
    assert api.post("/api/playlists", json=PLAYLIST, headers=chave).json()["grupo"]["id"] == grupo
    assert len(api.get("/api/downloads").json()) == 3
    assert api.post("/api/downloads", json=DADOS, headers=chave).status_code == 409
    assert api.post("/api/playlists", json={**PLAYLIST, "ignorar_existentes": False}, headers=chave).status_code == 409
    for item in api.get(f"/api/grupos/{grupo}").json()["itens"]:
        aguardar(api, item["id"], ["concluido"])
    assert api.post("/api/playlists", json=PLAYLIST, headers=chave).json()["criadas"] == 3
    outra = {"Idempotency-Key": str(uuid4())}
    vazio = {"grupo": None, "criadas": 0, "ignoradas": 3}
    assert api.post("/api/playlists", json=PLAYLIST, headers=outra).json() == vazio
    ids = [i["id"] for i in api.get("/api/downloads").json()]
    assert api.post("/api/biblioteca/excluir", json={"ids": ids}).json()["excluidos"] == 3
    assert api.post("/api/playlists", json=PLAYLIST, headers=outra).json() == vazio
    assert api.get("/api/downloads").json() == []


@pytest.mark.parametrize("url", [
    "https://www.facebook.com/share/r/1ABCdef/", "https://fb.watch/abcDEF123/",
    "https://www.instagram.com/share/reel/BAabc12345/",
])
def test_fila_recusa_link_de_compartilhamento_nao_resolvido(api, url):
    r = api.post("/api/downloads", json={"url": url, "formato_id": "mp4-720"})
    assert r.status_code == 400
    assert "consultados antes de baixar" in r.json()["detail"]
    assert api.get("/api/downloads").json() == []
