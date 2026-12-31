"""Recuperação de vínculos de arquivos movidos para dentro da pasta de downloads (prévia e aplicação)."""

import os
import shutil
import sqlite3
from contextlib import closing
from uuid import UUID

import pytest
from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from test_biblioteca import SupervisorBiblioteca, concluir, playlist

from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.services.infraestrutura import recuperacao
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado

URL = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
ROTA = "/api/biblioteca/recuperacao"


def abrir(dados):
    return TestClient(criar_app(dados, token=TOKEN, fabrica=SupervisorBiblioteca), base_url="http://127.0.0.1:8000",
                      client=("127.0.0.1", 50000), headers={"X-MediaFlow": "1", **AUTORIZACAO})


@pytest.fixture
def ambiente(tmp_path):
    with abrir(tmp_path / "dados") as client:
        aceitar_termos(client)
        yield client, client.app.state.runtime.repositorio, client.app.state.runtime.supervisor.destino, tmp_path / "antiga"


def criar(repo, antiga, titulo, formato="mp3-320", conteudo=b"1234"):
    id_, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(URL, formato), titulo=titulo), antiga, conteudo)
    return UUID(id_), arquivo


def mover(origem, destino):
    destino.parent.mkdir(parents=True, exist_ok=True)
    shutil.move(origem, destino)
    return destino


def previa(client):
    resposta = client.get(ROTA)
    assert resposta.status_code == 200, resposta.text
    dados = resposta.json()
    return dados, {UUID(i["id"]): i for i in dados["itens"]}


def aplicar(client, dados, ids=None):
    vinculos = [{"id": i["id"], "caminho": i["caminho"]} for i in dados["itens"]
                if i["categoria"] == "recuperavel" and (ids is None or UUID(i["id"]) in ids)]
    return client.post(ROTA, json={"destino": dados["destino"], "vinculos": vinculos})


def estado(repo, banco_tabela="biblioteca_organizacao"):
    with closing(sqlite3.connect(repo.caminho)) as c:
        tarefas = c.execute("SELECT id, titulo, formato_id, estado, criado_em, finalizado_em, tamanho_bytes, arquivado,"
                            " grupo_id, posicao FROM tarefas ORDER BY id").fetchall()
        organizacao = c.execute(f"SELECT * FROM {banco_tabela} ORDER BY id").fetchall()
        grupos = c.execute("SELECT * FROM biblioteca_grupos ORDER BY id").fetchall()
    return tarefas, organizacao, grupos


def arquivos(raiz):
    return sorted((p.relative_to(raiz).as_posix(), p.stat().st_ino, p.read_bytes()) for p in raiz.rglob("*") if p.is_file())


def test_pasta_inteira_movida_volta_sem_alterar_grupos_metadados_nem_arquivos(ambiente):
    client, repo, destino, antiga = ambiente
    a, _ = criar(repo, antiga, "Faixa A")
    b, _ = criar(repo, antiga, "Faixa B", "m4a-original", b"123456")
    v, _ = criar(repo, antiga, "Vídeo", "mp4-240", b"12345678")
    lista, _ = playlist(repo, antiga)
    colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Coleção", "ids": [str(a), str(v)]}).json()["id"]
    ja, _ = criar(repo, destino, "Já no lugar")
    antes = estado(repo)
    # A pasta antiga inteira vai para dentro da pasta de downloads, num subnível.
    mover(antiga, destino / "Biblioteca antiga" / "2026")
    conteudo = arquivos(destino)
    assert sum(arquivo_publicado(r) is None for r in repo.listar()) == 4

    dados, itens = previa(client)
    assert dados["destino"] == str(destino) and dados["disponiveis"] == 1 and not dados["truncado"]
    assert dados["totais"] == {"recuperavel": 4, "ambiguo": 0, "conflito": 0, "invalido": 0, "ausente": 0}
    assert itens[a]["caminho"] == f"Biblioteca antiga/2026/{a.hex}/media.mp3" and ja not in itens
    assert arquivos(destino) == conteudo, "a prévia alterou arquivos"

    resposta = aplicar(client, dados)
    assert resposta.status_code == 200 and resposta.json() == {"vinculados": 4, "ignorados": []}
    assert all(arquivo_publicado(r) is not None for r in repo.listar())
    # Só o caminho mudou; grupos, playlist, títulos, datas e tamanhos iguais; nenhum arquivo copiado ou movido.
    assert estado(repo) == antes
    assert arquivos(destino) == conteudo
    assert client.get("/api/biblioteca/composicao", params={"grupo": colecao}).json()["total"] == 2
    tocaveis = {i["id"] for i in client.get("/api/biblioteca/reproducao").json()["itens"]}
    assert {str(a), str(b), lista} <= tocaveis
    # Idempotente: repetir não muda nada.
    repetido = client.post(ROTA, json={"destino": dados["destino"], "vinculos": [{"id": str(a), "caminho": itens[a]["caminho"]}]})
    assert repetido.json() == {"vinculados": 0, "ignorados": [{"id": str(a), "motivo": "ja_disponivel"}]}
    assert previa(client)[0]["totais"]["recuperavel"] == 0


def test_categorias_da_previa(ambiente, tmp_path):
    client, repo, destino, antiga = ambiente
    ok, _ = criar(repo, antiga, "Recuperável")
    dup, _ = criar(repo, antiga, "Duplicado")
    tam, _ = criar(repo, antiga, "Tamanho")
    renomeado, _ = criar(repo, antiga, "Renomeado")
    solto, arquivo_solto = criar(repo, antiga, "Solto")
    sumido, _ = criar(repo, antiga, "Sumido")
    link_arquivo, _ = criar(repo, antiga, "Link de arquivo")
    link_pasta, _ = criar(repo, antiga, "Link de pasta")
    externo, _ = criar(repo, antiga, "Fora por link")
    trabalho, _ = criar(repo, antiga, "Área de trabalho")
    disputado, _ = criar(repo, antiga, "Disputado")
    mesmo, arquivo_mesmo = criar(repo, destino, "Mesmo destino")

    mover(antiga / ok.hex, destino / "a" / ok.hex)
    mover(antiga / dup.hex, destino / "a" / dup.hex)
    shutil.copytree(destino / "a" / dup.hex, destino / "b" / dup.hex)
    mover(antiga / tam.hex, destino / "a" / tam.hex)
    (destino / "a" / tam.hex / "media.mp3").write_bytes(b"12345")
    mover(antiga / renomeado.hex, destino / "a" / renomeado.hex)
    (destino / "a" / renomeado.hex / "media.mp3").rename(destino / "a" / renomeado.hex / "outro nome.mp3")
    # Mesmo nome e tamanho, mas fora da pasta da tarefa: nunca é ligado.
    mover(arquivo_solto, destino / "soltos" / "media.mp3")
    shutil.rmtree(antiga / sumido.hex)
    mover(antiga / link_arquivo.hex, tmp_path / "fora" / link_arquivo.hex)
    (destino / "a" / link_arquivo.hex).mkdir(parents=True)
    os.symlink(tmp_path / "fora" / link_arquivo.hex / "media.mp3", destino / "a" / link_arquivo.hex / "media.mp3")
    mover(antiga / link_pasta.hex, tmp_path / "fora" / link_pasta.hex)
    os.symlink(tmp_path / "fora" / link_pasta.hex, destino / "a" / link_pasta.hex)
    mover(antiga / externo.hex, tmp_path / "externa" / externo.hex)
    os.symlink(tmp_path / "externa", destino / "atalho")
    mover(antiga / trabalho.hex, destino / ".mediaflow-work" / trabalho.hex)
    mover(antiga / disputado.hex, destino / "a" / disputado.hex)
    # Outro registro já aponta para o arquivo encontrado.
    with closing(sqlite3.connect(repo.caminho)) as c, c:
        c.execute("UPDATE tarefas SET arquivo = ? WHERE id = ?", (str(destino / "a" / disputado.hex / "media.mp3"), solto.hex))
    # Mudou de lugar dentro da própria pasta de downloads.
    mover(arquivo_mesmo.parent, destino / "c" / mesmo.hex)

    dados, itens = previa(client)
    categorias = {i: (itens[i]["categoria"], itens[i]["motivo"]) for i in itens}
    m = recuperacao.MOTIVOS
    assert categorias == {
        ok: ("recuperavel", None), mesmo: ("recuperavel", None),
        dup: ("ambiguo", m["duplicado"]), disputado: ("conflito", m["em_uso"]),
        tam: ("invalido", m["tamanho"]), renomeado: ("invalido", m["nome"]), link_arquivo: ("invalido", m["link"]),
        solto: ("ausente", m["nao_encontrado"]), sumido: ("ausente", m["nao_encontrado"]),
        link_pasta: ("ausente", m["nao_encontrado"]), externo: ("ausente", m["nao_encontrado"]),
        trabalho: ("ausente", m["nao_encontrado"]),
    }
    assert itens[disputado]["caminho"] == f"a/{disputado.hex}/media.mp3" and itens[tam]["caminho"] is None
    # Ordem determinística: categoria, título, id.
    assert [i["categoria"] for i in dados["itens"]] == sorted((i["categoria"] for i in dados["itens"]),
                                                               key=recuperacao.CATEGORIAS.index)
    assert dados == previa(client)[0]
    # Só os inequívocos são aceitos; o resto volta com a categoria.
    resposta = client.post(ROTA, json={"destino": dados["destino"], "vinculos": [
        {"id": str(i), "caminho": itens[i]["caminho"] or "x"} for i in (ok, mesmo, dup, disputado, tam)]})
    assert resposta.status_code == 200
    assert resposta.json()["vinculados"] == 2
    assert {(UUID(i["id"]), i["motivo"]) for i in resposta.json()["ignorados"]} == {
        (dup, "ambiguo"), (disputado, "conflito"), (tam, "invalido")}
    assert os.path.islink(destino / "a" / link_arquivo.hex / "media.mp3")


def test_mudancas_entre_previa_e_aplicacao(ambiente):
    client, repo, destino, antiga = ambiente
    ids = [criar(repo, antiga, f"Faixa {n}")[0] for n in range(5)]
    mover(antiga, destino / "movida")
    dados, itens = previa(client)
    assert dados["totais"]["recuperavel"] == 5
    some, duplica, encolhe, outro_caminho, fica = ids
    shutil.rmtree(destino / "movida" / some.hex)
    shutil.copytree(destino / "movida" / duplica.hex, destino / "copia" / duplica.hex)
    (destino / "movida" / encolhe.hex / "media.mp3").write_bytes(b"1")
    pedido = [{"id": i["id"], "caminho": i["caminho"]} for i in dados["itens"]]
    pedido[[UUID(p["id"]) for p in pedido].index(outro_caminho)]["caminho"] = f"outra/{outro_caminho.hex}/media.mp3"
    resposta = client.post(ROTA, json={"destino": dados["destino"], "vinculos": pedido})
    assert resposta.json()["vinculados"] == 1
    assert {(UUID(i["id"]), i["motivo"]) for i in resposta.json()["ignorados"]} == {
        (some, "ausente"), (duplica, "ambiguo"), (encolhe, "invalido"), (outro_caminho, "mudou")}
    assert arquivo_publicado(repo.obter(fica)) is not None
    assert all(arquivo_publicado(repo.obter(i)) is None for i in (some, duplica, encolhe, outro_caminho))
    # Destino diferente do da prévia: nada é feito.
    assert client.post(ROTA, json={"destino": "/outro", "vinculos": pedido}).status_code == 409
    for invalido in ({"destino": dados["destino"], "vinculos": []},
                     {"destino": dados["destino"], "vinculos": [{"id": "x", "caminho": "a"}]},
                     {"destino": dados["destino"], "vinculos": pedido, "extra": 1}):
        assert client.post(ROTA, json=invalido).status_code == 422


def test_transacao_revalida_revisao_e_arquivo(ambiente):
    client, repo, destino, antiga = ambiente
    a, antigo_a = criar(repo, antiga, "A")
    b, antigo_b = criar(repo, antiga, "B")
    mover(antiga, destino / "m")
    novo = {i: destino / "m" / i.hex / "media.mp3" for i in (a, b)}
    ra, rb = repo.obter(a), repo.obter(b)
    # Revisão desatualizada (a linha mudou depois da prévia) e arquivo recusado na conferência final.
    pedidos = [(a, ra.versao + 1, antigo_a, novo[a], 4), (b, rb.versao, antigo_b, novo[b], 4)]
    assert repo.revincular(pedidos, lambda caminho, tamanho: caminho != novo[b]) == []
    assert repo.obter(a).tarefa.arquivo == antigo_a and repo.obter(b).tarefa.arquivo == antigo_b
    assert repo.revincular([(b, rb.versao, antigo_b, novo[b], 4)], lambda *_: True) == [b]
    assert repo.obter(b).versao == rb.versao + 1 and repo.obter(b).tarefa.arquivo == novo[b]


def test_limite_da_varredura(ambiente, monkeypatch):
    client, repo, destino, antiga = ambiente
    criar(repo, antiga, "A")
    shutil.rmtree(antiga)
    for n in range(10):
        (destino / f"pasta {n}").mkdir(parents=True)
    monkeypatch.setattr(recuperacao, "ENTRADAS_MAXIMAS", 5)
    resposta = client.get(ROTA)
    assert resposta.status_code == 422 and "demais" in resposta.json()["detail"]


def test_biblioteca_da_1_1_0_recupera_depois_de_atualizar(tmp_path):
    """Banco no schema 8 (1.1.0), com arquivos movidos antes da atualização."""
    dados = tmp_path / "dados"
    with abrir(dados) as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        destino = client.app.state.runtime.supervisor.destino
        banco = repo.caminho
        ids = [criar(repo, tmp_path / "antiga", f"Faixa {n}")[0] for n in range(3)]
        colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Antiga", "ids": [str(i) for i in ids[:2]]}).json()["id"]
    with closing(sqlite3.connect(banco)) as c, c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == 10
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 8")
    mover(tmp_path / "antiga", destino / "da versão anterior")
    with abrir(dados) as client:
        repo = client.app.state.runtime.repositorio
        with closing(sqlite3.connect(repo.caminho)) as c:
            assert c.execute("PRAGMA user_version").fetchone()[0] == 10
        dados_previa, _ = previa(client)
        assert dados_previa["totais"]["recuperavel"] == 3
        assert aplicar(client, dados_previa).json() == {"vinculados": 3, "ignorados": []}
        assert all(arquivo_publicado(repo.obter(i)) is not None for i in ids)
        assert client.get("/api/biblioteca/composicao", params={"grupo": colecao}).json()["total"] == 2
