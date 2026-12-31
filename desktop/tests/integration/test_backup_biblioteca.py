"""Backup e restauração da biblioteca: exportação por fotografia, validação rígida e mescla sem perda."""

import json
import os
import shutil
import sqlite3
import stat
from contextlib import closing
from pathlib import Path
from uuid import UUID

import pytest

from conftest import TOKEN, aceitar_termos
from test_biblioteca import concluir, playlist
from test_recuperacao_vinculos import abrir, criar

from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
from mediaflow.repositories.backup import RepositorioBackup
from mediaflow.repositories.tarefas import listas_isoladas
from mediaflow.services.infraestrutura import backup
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado

ROTA = "/api/biblioteca/backup"
URL = "https://www.youtube.com/watch?v=jNQXAC9IVRw"


def exportar(client):
    resposta = client.get(ROTA)
    assert resposta.status_code == 200, resposta.text
    return resposta


def enviar(client, caminho, conteudo, **params):
    return client.post(f"{ROTA}/{caminho}", content=conteudo, params=params,
                       headers={"Content-Type": "application/json"})


def previa(client, conteudo):
    resposta = enviar(client, "previa", conteudo)
    assert resposta.status_code == 200, resposta.text
    return resposta.json()


def restaurar(client, conteudo, dados=None):
    dados = dados or previa(client, conteudo)
    return enviar(client, "restaurar", conteudo, assinatura=dados["assinatura"])


def banco(repo):
    """Todas as tabelas da biblioteca, para comparar antes e depois."""
    with closing(sqlite3.connect(repo.caminho)) as c:
        return {t: c.execute(f"SELECT * FROM {t} ORDER BY 1").fetchall()
                for t in ("tarefas", "grupos", "biblioteca_grupos", "biblioteca_ajustes", "operacoes")}


def biblioteca_logica(repo):
    """O que a restauração precisa reproduzir: tudo menos caminho absoluto, revisão e miniatura."""
    with closing(sqlite3.connect(repo.caminho)) as c:
        c.row_factory = sqlite3.Row
        tarefas = [(r["id"], r["url"], r["formato_id"], r["formato_efetivo"], r["titulo"], r["duracao"], r["tamanho_bytes"],
                    r["criado_em"], r["atualizado_em"], r["iniciado_em"], r["finalizado_em"], r["arquivado"], r["grupo_id"],
                    r["posicao"], r["trecho_inicio"], r["trecho_fim"], Path(r["arquivo"]).name)
                   for r in c.execute("SELECT * FROM tarefas WHERE estado = 'concluido' ORDER BY id")]
        grupos = c.execute("SELECT id, origem, id_externo, url, titulo, autor, total_origem, formato_id, criado_em"
                           " FROM grupos ORDER BY id").fetchall()
        nomes = c.execute("SELECT * FROM biblioteca_grupos ORDER BY id").fetchall()
        organizacao = c.execute("SELECT id, grupo FROM biblioteca_organizacao ORDER BY id").fetchall()
    return tarefas, [tuple(g) for g in grupos], [tuple(n) for n in nomes], [tuple(o) for o in organizacao]


@pytest.fixture
def origem(tmp_path):
    """Biblioteca completa: playlist renomeada, coleção, supressão, trecho, arquivado e itens fora da biblioteca."""
    with abrir(tmp_path / "a") as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        destino = client.app.state.runtime.supervisor.destino
        a, _ = criar(repo, destino, "Faixa A")
        b, _ = criar(repo, destino / "Recuperados", "Faixa B", "m4a-original", b"123456")
        v, _ = criar(repo, destino, "Vídeo", "mp4-240", b"12345678")
        fora, _ = criar(repo, tmp_path / "antiga", "Fora da pasta")
        lista1, _ = playlist(repo, destino, externo="PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf")
        lista2, _ = playlist(repo, destino, externo="PLrAXtmErZgOeiKm4sgNOknGvNjby9efdg")
        colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Coleção", "ids": [str(a), str(v)]}).json()["id"]
        grupos = client.get("/api/biblioteca/grupos").json()["itens"]
        auto = next(g["id"] for g in grupos if g["id"].startswith("playlist:"))
        assert client.post(f"/api/biblioteca/grupos/{auto}/renomear", json={"titulo": "Playlist renomeada"}).status_code == 204
        assert client.post("/api/downloads/arquivar-concluidos", json={}).status_code == 200
        with closing(sqlite3.connect(repo.caminho)) as c, c:
            # Trecho, formato efetivo, duração e miniatura (que nunca sai no backup).
            c.execute("UPDATE tarefas SET trecho_inicio = 5, trecho_fim = 65, formato_efetivo = 'mp4-240', duracao = 60.5,"
                      " miniatura = 'https://cdn.exemplo/thumb.jpg?oh=assinatura-secreta' WHERE id = ?", (v.hex,))
            c.execute("UPDATE tarefas SET arquivo = ? WHERE id = ?",
                      (str(destino / v.hex / "Vídeo (0m05s–1m05s).mp4"), v.hex))
        (destino / v.hex / "media.mp4").rename(destino / v.hex / "Vídeo (0m05s–1m05s).mp4")
        # Fila: pendente, falha com erro e cancelada não entram no backup.
        falha = repo.criar(TarefaDownload.criar(URL, "mp3-320"))
        for estado in (E.PREPARANDO, E.BAIXANDO):
            falha = repo.transicionar(falha.tarefa.id, falha.versao, estado)
        repo.transicionar(falha.tarefa.id, falha.versao, E.FALHOU, erro="Erro com detalhe-sensivel")
        cancelada = repo.criar(TarefaDownload.criar(URL, "mp3-320"))
        repo.transicionar(cancelada.tarefa.id, cancelada.versao, E.CANCELADO)
        (tmp_path / "a" / "configuracao.json").write_text(json.dumps({"destino": str(destino)}))
        yield {"client": client, "repo": repo, "destino": destino, "ids": {"a": a, "b": b, "v": v, "fora": fora,
               "lista1": UUID(lista1), "lista2": UUID(lista2)}, "colecao": colecao, "auto": auto, "dados": tmp_path / "a"}


def test_exportacao_so_registros_permitidos_sem_midias_nem_segredos(origem, tmp_path):
    client, repo = origem["client"], origem["repo"]
    antes = banco(repo)
    resposta = exportar(client)
    assert resposta.headers["content-disposition"].startswith('attachment; filename="MediaFlow-biblioteca-')
    assert resposta.headers["cache-control"] == "no-store" and resposta.headers["x-mediaflow-registros"] == "6"
    texto = resposta.content.decode()
    dados = json.loads(texto)
    assert dados["tipo"] == backup.TIPO and dados["versao"] == 2 and dados["inclui_midias"] is False
    assert {r["id"] for r in dados["registros"]} == {i.hex for i in origem["ids"].values()}
    por_id = {r["id"]: r for r in dados["registros"]}
    ids = origem["ids"]
    assert por_id[ids["a"].hex]["caminho"] == f"{ids['a'].hex}/media.mp3"
    assert por_id[ids["b"].hex]["caminho"] == f"Recuperados/{ids['b'].hex}/media.m4a"
    assert por_id[ids["fora"].hex]["caminho"] is None and por_id[ids["fora"].hex]["nome"] == "media.mp3"
    assert por_id[ids["v"].hex]["trecho"] == [5, 65] and por_id[ids["v"].hex]["formato_efetivo"] == "mp4-240"
    assert all(r["arquivado"] for r in dados["registros"])
    assert len(dados["playlists"]) == 2 and {g["titulo"] for g in dados["grupos"]} == {"Coleção", "Playlist renomeada"}
    # Nada de caminhos absolutos, miniaturas, erros, token, configuração ou campos internos.
    for proibido in (str(tmp_path), TOKEN, "assinatura-secreta", "detalhe-sensivel", "miniatura", "versao\": 0",
                     "erro", "operacoes", "configuracao"):
        assert proibido not in texto, proibido
    assert banco(repo) == antes, "exportar não pode alterar o banco"


def test_fotografia_do_banco_aberto_em_wal(origem):
    client, repo = origem["client"], origem["repo"]
    externo = sqlite3.connect(repo.caminho, autocommit=True)
    try:
        assert externo.execute("PRAGMA journal_mode=WAL").fetchone()[0] == "wal"
        externo.execute("PRAGMA wal_autocheckpoint=0")
        externo.execute("UPDATE tarefas SET titulo = 'Só no WAL' WHERE id = ?", (origem["ids"]["a"].hex,))
        assert Path(str(repo.caminho) + "-wal").stat().st_size > 0
        dados = json.loads(exportar(client).content)
        assert {r["titulo"] for r in dados["registros"]} >= {"Só no WAL"}
    finally:
        externo.close()


def test_copia_anterior_e_sincronizada_com_descritor_de_escrita(origem, tmp_path, monkeypatch):
    # No Windows, fsync em arquivo aberto só para leitura falha e desfazia toda restauração.
    sincronizar = os.fsync

    def como_no_windows(descritor):
        os.write(descritor, b"")
        sincronizar(descritor)

    monkeypatch.setattr("mediaflow.repositories.backup.os.fsync", como_no_windows)
    copia = tmp_path / "copia.sqlite3"
    RepositorioBackup(origem["repo"]).guardar_copia(copia)
    with closing(sqlite3.connect(copia)) as c:
        assert c.execute("SELECT COUNT(*) FROM tarefas WHERE estado = 'concluido'").fetchone()[0] == 6


def test_restaurar_em_biblioteca_vazia_reproduz_grupos_ordem_e_formatos(origem, tmp_path):
    conteudo = exportar(origem["client"]).content
    esperado = biblioteca_logica(origem["repo"])
    with abrir(tmp_path / "b") as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        destino = client.app.state.runtime.supervisor.destino
        # As mídias chegam pela pasta (o backup não as inclui): cópia da pasta de downloads antiga.
        shutil.copytree(origem["destino"], destino, dirs_exist_ok=True)
        dados = previa(client, conteudo)
        assert (dados["registros"], dados["novos"], dados["existentes"], dados["conflitos"]) == (6, 6, 0, 0)
        assert dados["inclui_midias"] is False and dados["fila_ativa"] == 0
        assert (dados["playlists_novas"], dados["grupos_novos"]) == (2, 2)
        assert (dados["disponiveis"], dados["indisponiveis"]) == (5, 1)
        assert banco(repo)["tarefas"] == [], "a prévia não grava"
        resposta = restaurar(client, conteudo, dados)
        assert resposta.status_code == 200, resposta.text
        resultado = resposta.json()
        assert resultado["inseridos"] == 6 and resultado["copia_anterior"] == "tarefas.sqlite3.antes-da-restauracao"
        assert biblioteca_logica(repo) == esperado
        ids = origem["ids"]
        assert repo.obter(ids["b"]).tarefa.arquivo == destino / "Recuperados" / ids["b"].hex / "media.m4a"
        assert repo.obter(ids["fora"]).tarefa.arquivo == destino / ids["fora"].hex / "media.mp3"
        assert all(r.miniatura is None and r.versao == 0 for r in repo.listar())
        assert {r.tarefa.id for r in repo.listar() if arquivo_publicado(r)} == set(ids.values()) - {ids["fora"]}
        assert client.get("/api/biblioteca/composicao", params={"grupo": origem["colecao"]}).json()["total"] == 2
        nomes = {g["id"]: g["titulo"] for g in client.get("/api/biblioteca/grupos").json()["itens"]}
        assert nomes[origem["colecao"]] == "Coleção" and nomes[origem["auto"]] == "Playlist renomeada"
        assert client.get(f"/api/downloads/{ids['v']}/arquivo").content == b"12345678"
        # Repetir não duplica nada nem guarda outra cópia.
        copia = repo.caminho.with_name("tarefas.sqlite3.antes-da-restauracao")
        marca = copia.stat().st_mtime_ns
        dados = previa(client, conteudo)
        assert (dados["novos"], dados["existentes"], dados["divergentes"]) == (0, 6, 0)
        resposta = restaurar(client, conteudo, dados)
        assert resposta.json()["inseridos"] == 0 and resposta.json()["copia_anterior"] is None
        assert biblioteca_logica(repo) == esperado and copia.stat().st_mtime_ns == marca


def test_mescla_sobre_biblioteca_existente_nao_altera_o_que_ja_existe(origem, tmp_path):
    conteudo = exportar(origem["client"]).content
    documento = json.loads(conteudo)
    ids = origem["ids"]
    with abrir(tmp_path / "b") as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        destino = client.app.state.runtime.supervisor.destino
        propria, _ = criar(repo, destino, "Própria")
        colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Minha", "ids": [str(propria)]}).json()["id"]
        # O mesmo id com outro conteúdo (conflito) e o mesmo item com outro título (divergente).
        with closing(sqlite3.connect(repo.caminho)) as c, c:
            for chave, tamanho, titulo in (("a", 999, "Outra coisa"), ("b", 6, "Renomeado aqui")):
                r = next(x for x in documento["registros"] if x["id"] == ids[chave].hex)
                c.execute("INSERT INTO tarefas (id, url, formato_id, estado, criado_em, atualizado_em, iniciado_em,"
                          " finalizado_em, arquivo, tamanho_bytes, titulo) VALUES (?, ?, ?, 'concluido', ?, ?, ?, ?, ?, ?, ?)",
                          (r["id"], r["url"], r["formato_id"], r["criado_em"], r["atualizado_em"], r["iniciado_em"],
                           r["finalizado_em"], str(destino / r["id"] / r["nome"]), tamanho, titulo))
        pendente = repo.criar(TarefaDownload.criar(URL, "mp3-320"))
        repo.transicionar(pendente.tarefa.id, pendente.versao, E.CANCELADO)
        antes = banco(repo)
        dados = previa(client, conteudo)
        assert (dados["novos"], dados["existentes"], dados["divergentes"], dados["conflitos"]) == (4, 1, 1, 1)
        assert dados["itens_conflito"][0]["id"] == str(ids["a"]) and "outro conteúdo" in dados["itens_conflito"][0]["motivo"]
        assert restaurar(client, conteudo, dados).json()["inseridos"] == 4
        depois = banco(repo)
        # Nenhuma linha que existia mudou (inclusive o conflito, o divergente, a fila e a coleção própria).
        for tabela, linhas in antes.items():
            assert set(linhas) <= set(depois[tabela]), tabela
        assert repo.obter(ids["a"]).titulo == "Outra coisa" and repo.obter(ids["b"]).titulo == "Renomeado aqui"
        assert client.get("/api/biblioteca/composicao", params={"grupo": colecao}).json()["total"] == 1
        # A cópia da lista anterior é privada, íntegra e igual ao estado de antes; não vira aviso de lista refeita.
        copia = repo.caminho.with_name("tarefas.sqlite3.antes-da-restauracao")
        assert stat.S_IMODE(copia.stat().st_mode) == 0o600
        with closing(sqlite3.connect(copia)) as c:
            assert c.execute("PRAGMA quick_check").fetchone()[0] == "ok"
            assert sorted(c.execute("SELECT * FROM tarefas ORDER BY 1").fetchall()) == sorted(antes["tarefas"])
        assert listas_isoladas(repo.caminho) == []
        assert not any(a["codigo"] == "lista_refeita" for a in client.app.state.runtime.avisos())


def _documento(**registro):
    base = {"id": "a" * 32, "url": URL, "formato_id": "mp3-320", "formato_efetivo": None, "titulo": "Faixa",
            "duracao": None, "tamanho_bytes": 4, "criado_em": "2026-01-01T00:00:00+00:00",
            "atualizado_em": "2026-01-01T00:01:00+00:00", "iniciado_em": "2026-01-01T00:00:10+00:00",
            "finalizado_em": "2026-01-01T00:01:00+00:00", "arquivado": False, "playlist": None, "posicao": None,
            "trecho": None, "caminho": None, "nome": "media.mp3"}
    return {"tipo": backup.TIPO, "versao": 1, "exportado_em": "2026-01-02T00:00:00+00:00", "aplicativo": "1.2.0",
            "inclui_midias": False, "registros": [{**base, **registro}], "playlists": [], "grupos": [], "organizacao": []}


def _bytes(documento):
    return json.dumps(documento).encode()


@pytest.fixture
def vazio(tmp_path):
    with abrir(tmp_path / "b") as client:
        aceitar_termos(client)
        yield client, client.app.state.runtime.repositorio, client.app.state.runtime.supervisor.destino


def test_caminhos_do_backup_nunca_saem_da_pasta_atual(vazio, tmp_path):
    client, repo, destino = vazio
    externo = tmp_path / "externo" / ("b" * 32)
    externo.mkdir(parents=True)
    (externo / "media.mp3").write_bytes(b"1234")
    casos = {
        "b" * 32: str(externo / "media.mp3"),          # absoluto, arquivo real fora da pasta
        "c" * 32: f"../externo/{'c' * 32}/media.mp3",  # sai da pasta
        "d" * 32: f"C:\\x\\{'d' * 32}\\media.mp3",       # caminho do Windows
        "e" * 32: f"sub/{'f' * 32}/media.mp3",         # pasta de outra tarefa
        "f" * 32: f"x:y/{'f' * 32}/media.mp3",         # dois-pontos (unidade ou fluxo alternativo)
        "1" * 32: f"ok/{'1' * 32}/Faixa.mp3",          # aceito: publicação dentro da pasta
    }
    documento = _documento()
    documento["registros"] = [{**documento["registros"][0], "id": i, "caminho": c} for i, c in casos.items()]
    resposta = restaurar(client, _bytes(documento))
    assert resposta.status_code == 200, resposta.text
    for i in casos:
        arquivo = repo.obter(UUID(hex=i)).tarefa.arquivo
        assert arquivo.is_relative_to(destino) and arquivo.parent.name == i, (i, arquivo)
        assert arquivo_publicado(repo.obter(UUID(hex=i))) is None
    assert repo.obter(UUID(hex="1" * 32)).tarefa.arquivo == destino / "ok" / ("1" * 32) / "Faixa.mp3"
    assert repo.obter(UUID(hex="b" * 32)).tarefa.arquivo == destino / ("b" * 32) / "media.mp3"
    # Excluir o registro restaurado não alcança o arquivo de fora.
    assert client.post("/api/biblioteca/excluir", json={"ids": [str(UUID(hex="b" * 32))]}).json()["excluidos"] == 1
    assert (externo / "media.mp3").read_bytes() == b"1234"


def test_nome_editado_vai_e_volta_no_backup(origem, tmp_path):
    client, repo, ids = origem["client"], origem["repo"], origem["ids"]
    itens = [{"id": str(ids["a"]), "nome": "Nome novo", "artista": "Artista"}, {"id": str(ids["v"]), "nome": "Sem artista", "artista": ""}]
    assert client.post("/api/biblioteca/nomes", json={"itens": itens}).status_code == 204
    conteudo = exportar(client).content
    with abrir(tmp_path / "volta") as novo:
        aceitar_termos(novo)
        assert restaurar(novo, conteudo).status_code == 200
        volta = novo.app.state.runtime.repositorio
        for chave in ("a", "v", "b"):
            antes, depois = repo.obter(ids[chave]), volta.obter(ids[chave])
            assert (depois.titulo, depois.nome, depois.artista) == (antes.titulo, antes.nome, antes.artista)
        assert volta.obter(ids["v"]).artista == "" and volta.obter(ids["b"]).nome is None


@pytest.mark.parametrize("editado", [["", "x"], ["x"], ["x", None], "x", [1, "x"], ["x" * 513, ""]])
def test_nome_editado_invalido_recusa_o_backup(vazio, editado):
    client, repo, _ = vazio
    documento = {**_documento(editado=editado), "versao": 2}
    assert enviar(client, "previa", _bytes(documento)).status_code == 422
    # A versão 1 não conhece o campo.
    assert enviar(client, "previa", _bytes(_documento(editado=["x", ""]))).status_code == 422


def test_texto_com_sql_e_guardado_como_dado(vazio):
    client, repo, _ = vazio
    titulo = "x'); DROP TABLE tarefas; --"
    documento = _documento(titulo=titulo)
    documento["grupos"] = [{"id": "colecao:" + "9" * 32, "titulo": "'; DELETE FROM biblioteca_grupos; --"}]
    documento["organizacao"] = [{"id": "a" * 32, "grupo": "colecao:" + "9" * 32}]
    assert restaurar(client, _bytes(documento)).status_code == 200
    assert repo.obter(UUID(hex="a" * 32)).titulo == titulo
    assert banco(repo)["biblioteca_grupos"] == [("colecao:" + "9" * 32, "'; DELETE FROM biblioteca_grupos; --")]


def _alterar(chave, valor):
    def aplicar(documento):
        documento["registros"][0][chave] = valor
        return documento
    return aplicar


HOSTIS = {
    "não é JSON": lambda d: b"isto nao e json",
    "UTF-8 inválido": lambda d: b"\xff\xfe{}",
    "NaN": lambda d: _bytes(d).replace(b'"duracao": null', b'"duracao": NaN'),
    "aninhamento profundo": lambda d: b"[" * 100_000 + b"]" * 100_000,
    "banco SQLite com gatilhos": lambda d: b"SQLite format 3\x00" + b"CREATE TRIGGER t AFTER INSERT ON tarefas BEGIN DELETE FROM tarefas; END;",
    "manifesto do Android": lambda d: _bytes({"tipo": "mediaflow-biblioteca", "versao": 1, "biblioteca": {}}),
    "versão zero": lambda d: {**d, "versao": 0},
    "versão texto": lambda d: {**d, "versao": "1"},
    "chave extra": lambda d: {**d, "sql": "DROP TABLE tarefas"},
    "diz incluir mídias": lambda d: {**d, "inclui_midias": True},
    "registro com chave extra": lambda d: (d["registros"][0].update(miniatura="https://x"), d)[1],
    "id inválido": _alterar("id", "../" + "a" * 29),
    "id repetido": lambda d: {**d, "registros": d["registros"] * 2},
    "endereço javascript": _alterar("url", "javascript:alert(1)"),
    "endereço sem https": _alterar("url", "http://www.youtube.com/watch?v=jNQXAC9IVRw"),
    "site não suportado": _alterar("url", "https://exemplo.com/video"),
    "endereço de playlist": _alterar("url", "https://www.youtube.com/playlist?list=PLteste"),
    "formato inválido": _alterar("formato_id", "exe-1"),
    "tamanho zero": _alterar("tamanho_bytes", 0),
    "tamanho booleano": _alterar("tamanho_bytes", True),
    "data sem fuso": _alterar("criado_em", "2026-01-01T00:00:00"),
    "atualizado antes de criado": _alterar("atualizado_em", "2025-01-01T00:00:00+00:00"),
    "playlist inexistente": lambda d: (d["registros"][0].update(playlist="b" * 32, posicao=1), d)[1],
    "posição sem playlist": _alterar("posicao", 3),
    "trecho invertido": _alterar("trecho", [10, 5]),
    "título enorme": _alterar("titulo", "x" * 5000),
    "organização de id desconhecido": lambda d: {**d, "organizacao": [{"id": "c" * 32, "grupo": None}]},
    "coleção sem nome": lambda d: {**d, "organizacao": [{"id": "a" * 32, "grupo": "colecao:" + "1" * 32}]},
    "grupo com nome vazio": lambda d: {**d, "grupos": [{"id": "colecao:" + "1" * 32, "titulo": "  "}]},
    "lista no lugar de objeto": lambda d: _bytes([d]),
}


@pytest.mark.parametrize("caso", HOSTIS)
def test_arquivo_hostil_ou_corrompido_e_recusado_sem_alterar_nada(vazio, caso):
    client, repo, _ = vazio
    criar(repo, client.app.state.runtime.supervisor.destino, "Já existente")
    antes = banco(repo)
    documento = HOSTIS[caso](_documento())
    conteudo = documento if isinstance(documento, bytes) else _bytes(documento)
    assert enviar(client, "previa", conteudo).status_code == 422
    assert enviar(client, "restaurar", conteudo, assinatura="0" * 64).status_code == 422
    assert banco(repo) == antes


def test_versao_futura_tamanho_e_cabecalhos(vazio, monkeypatch):
    client, repo, _ = vazio
    resposta = enviar(client, "previa", _bytes({**_documento(), "versao": 3}))
    assert resposta.status_code == 422 and "versão mais nova" in resposta.json()["detail"]
    monkeypatch.setattr(backup, "LIMITE_BYTES", 1000)
    assert enviar(client, "previa", b" " * 1001).status_code == 413
    assert client.post(f"{ROTA}/previa", content=_bytes(_documento()), headers={"Content-Type": "text/plain"}).status_code == 415
    assert client.post(f"{ROTA}/previa", content=_bytes(_documento()),
                       headers={"Content-Type": "application/json", "X-MediaFlow": ""}).status_code == 403
    assert enviar(client, "restaurar", _bytes(_documento()), assinatura="x").status_code == 422
    assert banco(repo)["tarefas"] == []


def test_fila_ocupada_e_mudanca_desde_a_previa(vazio):
    client, repo, destino = vazio
    conteudo = _bytes(_documento())
    pendente = repo.criar(TarefaDownload.criar(URL, "mp3-320"))
    dados = previa(client, conteudo)
    assert dados["fila_ativa"] == 1
    resposta = restaurar(client, conteudo, dados)
    assert resposta.status_code == 409 and "fila" in resposta.json()["detail"]
    assert [r.tarefa.id for r in repo.listar()] == [pendente.tarefa.id]
    repo.transicionar(pendente.tarefa.id, pendente.versao, E.CANCELADO)
    # Outro item com o mesmo id aparece entre a prévia e a confirmação.
    dados = previa(client, conteudo)
    with closing(sqlite3.connect(repo.caminho)) as c, c:
        c.execute("UPDATE tarefas SET id = ? WHERE id = ?", ("a" * 32, pendente.tarefa.id.hex))
    resposta = restaurar(client, conteudo, dados)
    assert resposta.status_code == 409 and "mudaram" in resposta.json()["detail"]
    assert len(repo.listar()) == 1


def test_falha_no_meio_desfaz_tudo_e_conferencia_relata_a_copia(vazio, monkeypatch):
    client, repo, destino = vazio
    documento = _documento()
    documento["registros"].append({**documento["registros"][0], "id": "b" * 32})
    conteudo = _bytes(documento)
    criar(repo, destino, "Já existente")
    antes = banco(repo)
    inserir = RepositorioBackup.inserir

    def falhar(c, tarefas, *args):
        inserir(c, tarefas[:1], [], [], [])
        raise sqlite3.OperationalError("disk I/O error")

    monkeypatch.setattr(RepositorioBackup, "inserir", staticmethod(falhar))
    resposta = restaurar(client, conteudo)
    assert resposta.status_code == 500 and "nada foi alterado" in resposta.json()["detail"]
    assert banco(repo) == antes

    monkeypatch.setattr(RepositorioBackup, "inserir", staticmethod(inserir))
    monkeypatch.setattr(RepositorioBackup, "conferir", lambda self, ids: ("ok", {}))
    resposta = restaurar(client, conteudo)
    assert resposta.status_code == 500 and "tarefas.sqlite3.antes-da-restauracao" in resposta.json()["detail"]
    with closing(sqlite3.connect(repo.caminho.with_name("tarefas.sqlite3.antes-da-restauracao"))) as c:
        assert sorted(c.execute("SELECT * FROM tarefas").fetchall()) == sorted(antes["tarefas"])


def test_backup_de_biblioteca_da_1_1_0_restaura(tmp_path):
    """Banco no schema 8 (1.1.0): abre (migra), exporta e restaura numa instalação nova."""
    dados = tmp_path / "antiga"
    with abrir(dados) as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        destino = client.app.state.runtime.supervisor.destino
        ids = [criar(repo, destino, f"Faixa {n}")[0] for n in range(3)]
        concluir(repo, repo.criar(TarefaDownload.criar(URL, "mp4-240"), titulo="Vídeo"), destino, b"12345678")
        colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Antiga", "ids": [str(i) for i in ids[:2]]}).json()["id"]
        banco_antigo = repo.caminho
    with closing(sqlite3.connect(banco_antigo)) as c, c:
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 8")
    with abrir(dados) as client:
        with closing(sqlite3.connect(banco_antigo)) as c:
            assert c.execute("PRAGMA user_version").fetchone()[0] == 10
        conteudo = exportar(client).content
        esperado = biblioteca_logica(client.app.state.runtime.repositorio)
        origem = client.app.state.runtime.supervisor.destino
    with abrir(tmp_path / "nova") as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        shutil.copytree(origem, client.app.state.runtime.supervisor.destino, dirs_exist_ok=True)
        assert restaurar(client, conteudo).json()["inseridos"] == 4
        assert biblioteca_logica(repo) == esperado
        assert client.get("/api/biblioteca/composicao", params={"grupo": colecao}).json()["total"] == 2
        assert all(arquivo_publicado(r) is not None for r in repo.listar())
        assert os.path.exists(repo.caminho.with_name("tarefas.sqlite3.antes-da-restauracao"))
