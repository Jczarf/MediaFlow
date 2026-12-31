"""Organização da biblioteca e reprodução sobre registros publicados."""

from datetime import UTC, datetime
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from conftest import AUTORIZACAO, TOKEN, aceitar_termos
from mediaflow.app import criar_app
from mediaflow.services.execucao.supervisor import SupervisorDownloads

from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
from mediaflow.repositories.tarefas import ItemGrupo, RegistroGrupo, RepositorioTarefas


class SupervisorBiblioteca(SupervisorDownloads):
    """As mídias sintéticas são publicadas pelo próprio teste."""
    def ciclo(self, *, reservar=True):
        return super().ciclo(reservar=False)


@pytest.fixture
def client(tmp_path):
    with TestClient(criar_app(tmp_path, token=TOKEN, fabrica=SupervisorBiblioteca),
                    base_url="http://127.0.0.1:8000", client=("127.0.0.1", 50000),
                    headers={"X-MediaFlow": "1", **AUTORIZACAO}) as c:
        aceitar_termos(c)
        yield c


def concluir(repo, registro, destino, conteudo=b"1234"):
    for estado in (E.PREPARANDO, E.BAIXANDO, E.PROCESSANDO):
        registro = repo.transicionar(registro.tarefa.id, registro.versao, estado)
    tarefa = registro.tarefa
    arquivo = destino / tarefa.id.hex / ("media." + tarefa.formato_id.split("-")[0])
    arquivo.parent.mkdir(parents=True)
    arquivo.write_bytes(conteudo)
    repo.transicionar(tarefa.id, registro.versao, E.CONCLUIDO, arquivo=arquivo, tamanho_bytes=len(conteudo))
    return str(tarefa.id), arquivo


def playlist(repo, destino, *, externo="PLteste", formato="mp3-320", conteudo=b"1234"):
    url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    grupo = RegistroGrupo(uuid4(), "youtube", externo, "https://www.youtube.com/playlist?list=" + externo,
                          "Mesmo nome", None, None, 1, formato, datetime.now(UTC))
    _, (registro,) = repo.criar_grupo(grupo, [ItemGrupo(TarefaDownload.criar(url, formato), 1, "Faixa")])
    return concluir(repo, registro, destino, conteudo)


def test_o_que_ja_se_tem_de_um_link(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    url, outra = (f"https://www.youtube.com/watch?v={v}" for v in ("jNQXAC9IVRw", "abcdefghijk"))
    pronto, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(url, "mp3-320")), tmp_path)
    fila = str(repo.criar(TarefaDownload.criar(url, "mp4-1080")).tarefa.id)
    concluir(repo, repo.criar(TarefaDownload.criar(outra, "mp3-320")), tmp_path)

    def do_link(endereco):
        r = client.get("/api/biblioteca/do-link", params={"url": endereco})
        assert r.status_code == 200, r.text
        return {t["id"] for t in r.json()}

    # O mesmo vídeo por qualquer endereço dele.
    for endereco in (url, "https://youtu.be/jNQXAC9IVRw?t=10", "https://www.youtube.com/shorts/jNQXAC9IVRw"):
        assert do_link(endereco) == {pronto, fila}
    arquivo.unlink()
    assert do_link(url) == {fila}
    assert do_link("https://www.youtube.com/watch?v=zzzzzzzzzzz") == set()
    assert do_link("https://www.youtube.com/playlist?list=PLteste1234567890") == set()
    assert client.get("/api/biblioteca/do-link", params={"url": "https://exemplo.com/x"}).status_code == 400


def test_sobreposicao_exclusiva_e_supressao_persistente(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    a, arquivo = playlist(repo, tmp_path)
    b, _ = playlist(repo, tmp_path)
    c, _ = playlist(repo, tmp_path, externo="PLoutra", formato="mp4-240")
    url = "https://www.tiktok.com/@canal/video/7123456789012345678"
    d, _ = concluir(repo, repo.criar(TarefaDownload.criar(url, "mp3-320")), tmp_path)
    grupos = "/api/biblioteca/grupos"

    resultados = client.get(grupos).json()["itens"]
    assert sorted(g["total"] for g in resultados) == [1, 1, 1]
    auto_a = next(g["id"] for g in resultados if client.get("/api/biblioteca", params={"grupo": g["id"]}).json()["itens"][0]["id"] == a)
    auto_b = next(g["id"] for g in resultados if client.get("/api/biblioteca", params={"grupo": g["id"]}).json()["itens"][0]["id"] == b)
    assert auto_a != auto_b
    manual = client.post(grupos, json={"titulo": "Mesmo nome", "ids": [a, d]}).json()["id"]
    itens = client.get("/api/biblioteca", params={"grupo": manual}).json()["itens"]
    assert {i["id"] for i in itens} == {a, d}
    assert next(i for i in itens if i["id"] == a)["grupo_titulo"] == "Mesmo nome"
    assert client.post(f"{grupos}/{manual}/renomear", json={"titulo": "Coleção"}).status_code == 204
    assert client.get(grupos, params={"busca": "coleção"}).json()["itens"][0]["id"] == manual
    assert client.post(f"{grupos}/{manual}/retirar", json={"ids": [a]}).status_code == 204
    resposta = client.post(f"{grupos}/{manual}/desagrupar", json={})
    assert resposta.status_code == 204 and resposta.content == b""
    assert "application/json" not in resposta.headers.get("content-type", "")
    assert client.post(f"{grupos}/{auto_b}/desagrupar", json={}).status_code == 204
    assert {i["id"] for i in client.get("/api/biblioteca", params={"grupo": "avulsos"}).json()["itens"]} == {a, b, d}
    assert arquivo.is_file()
    reaberto = RepositorioTarefas(repo.caminho)
    assert reaberto.paginar(limite=10, grupo_biblioteca="avulsos").total == 3
    assert len(client.get(grupos).json()["itens"]) == 1
    assert client.get("/api/biblioteca/reproducao").json()["itens"]
    assert {i["id"] for i in client.get("/api/biblioteca/reproducao").json()["itens"]} == {a, b, d}
    assert client.get("/api/biblioteca/reproducao", params={"grupo": resultados[0]["id"]}).status_code == 200
    assert c not in {i["id"] for i in client.get("/api/biblioteca/reproducao").json()["itens"]}


def test_colecao_grande_e_reproducao_paginada(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    ids = [concluir(repo, repo.criar(TarefaDownload.criar(url, "mp3-320")), tmp_path)[0] for _ in range(1000)]
    video, _ = concluir(repo, repo.criar(TarefaDownload.criar(url, "mp4-240")), tmp_path)
    rota = "/api/biblioteca/grupos"
    grupo = client.post(rota, json={"titulo": "Mil áudios", "ids": ids[:100]}).json()["id"]
    for total, inicio in [(500, 100), (1000, 500)]:
        assert client.post(f"{rota}/{grupo}/mover", json={"ids": ids[inicio:total]}).status_code == 204
        assert client.get(rota).json()["itens"][0]["total"] == total
    for endpoint, chave in [(f"{rota}/{grupo}/membros", "ids"), ("/api/biblioteca/reproducao", "itens")]:
        encontrados = []
        params = {"limite": 100}
        if chave == "itens":
            params["grupo"] = grupo
        while True:
            resposta = client.get(endpoint, params=params).json()
            encontrados.extend(resposta[chave] if chave == "ids" else [i["id"] for i in resposta[chave]])
            if resposta["proximo"] is None:
                break
            params["apos"] = resposta["proximo"]
        assert len(encontrados) == 1000 and set(encontrados) == set(ids)
        assert video not in encontrados

def test_composicao_e_remocao_de_playlist(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    a, arquivo = playlist(repo, tmp_path)
    v, _ = playlist(repo, tmp_path, formato="mp4-240")
    grupos = client.get("/api/biblioteca/grupos").json()["itens"]
    assert {(g["audios"],g["videos"]) for g in grupos} == {(1,0),(0,1)}
    colecao = client.post("/api/biblioteca/grupos", json={"titulo":"Misto","ids":[a,v]}).json()["id"]
    assert client.get("/api/biblioteca/composicao", params={"grupo":colecao}).json() == {
        "total": 2, "audios": 1, "videos": 1, "bytes": 8, "segundos_audio": 0, "segundos": 0, "titulo": "Misto"}
    assert client.get("/api/biblioteca/composicao").json() == {
        "total": 2, "audios": 1, "videos": 1, "bytes": 8, "segundos_audio": 0, "segundos": 0, "origens": ["youtube"]}
    # Com a plataforma, os totais são só dela; a lista do que há na biblioteca não muda.
    concluir(repo, repo.criar(TarefaDownload.criar("https://www.tiktok.com/@canal/video/7123456789012345678", "mp4-240")), tmp_path)
    totais = [client.get("/api/biblioteca/composicao", params={"origem": o}).json() for o in ("tiktok", "youtube", "")]
    assert [(t["total"], t["audios"], t["videos"], t["origens"]) for t in totais] == [
        (1, 0, 1, ["youtube", "tiktok"]), (2, 1, 1, ["youtube", "tiktok"]), (3, 1, 2, ["youtube", "tiktok"])]
    assert client.get("/api/biblioteca/composicao", params={"origem": "outra"}).status_code == 422
    assert {i["id"] for i in client.get("/api/biblioteca/reproducao",params={"grupo":colecao}).json()["itens"]} == {a}
    from uuid import UUID
    # Cria uma playlist com um concluído, um cancelado e um pendente.
    lote = RegistroGrupo(uuid4(),"youtube","PLretirar","https://www.youtube.com/playlist?list=PLretirar","Retirar",None,None,3,"mp3-320",datetime.now(UTC))
    _, regs = repo.criar_grupo(lote,[ItemGrupo(TarefaDownload.criar("https://www.youtube.com/watch?v=abcdefghijk","mp3-320"),i+1,"Faixa") for i in range(3)])
    id_ok, f = concluir(repo,regs[0],tmp_path)
    repo.transicionar(regs[1].tarefa.id,regs[1].versao,E.CANCELADO)
    rota = f"/api/grupos/{lote.id}/remover"
    assert client.post(rota, json={}).status_code == 409
    assert not repo.obter(regs[1].tarefa.id).arquivado
    repo.transicionar(regs[2].tarefa.id,regs[2].versao,E.CANCELADO)
    assert client.post(rota, json={}).json() == {"removidos":2}
    assert client.post(rota, json={}).json() == {"removidos":0}
    assert repo.obter(regs[1].tarefa.id).arquivado
    assert repo.obter(regs[2].tarefa.id).arquivado
    assert repo.obter(UUID(id_ok)).tarefa.estado == E.CONCLUIDO
    assert f.read_bytes() == arquivo.read_bytes() == b"1234"


def test_formatos_novos_em_filtros_grupos_reproducao_e_entrega(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    mp3, _ = playlist(repo, tmp_path)
    m4a, _ = playlist(repo, tmp_path, externo="PLm4a", formato="m4a-original")
    vp9, _ = playlist(repo, tmp_path, externo="PLvp9", formato="mp4-2160-vp9")

    def ids(rota, **params):
        return {i["id"] for i in client.get(rota, params=params).json()["itens"]}

    assert ids("/api/biblioteca", tipo="audio") == {mp3, m4a}
    assert ids("/api/biblioteca", tipo="video") == {vp9}
    assert ids("/api/biblioteca", busca="m4a") == {m4a}
    # Uma página por vez: o total considera os dois formatos de áudio.
    paginas = [client.get("/api/biblioteca", params={"tipo": "audio", "limite": 1, "pagina": n}).json() for n in (0, 1)]
    assert [p["total"] for p in paginas] == [2, 2] and {p["itens"][0]["id"] for p in paginas} == {mp3, m4a}
    assert ids("/api/biblioteca/reproducao") == {mp3, m4a}
    # O nome da coleção segue a mesma busca: sem acento e em qualquer ordem.
    client.post("/api/biblioteca/grupos", json={"titulo": "Aulas de Cálculo", "ids": [vp9]})
    assert [g["titulo"] for g in client.get("/api/biblioteca/grupos", params={"busca": "calculo aulas"}).json()["itens"]] == ["Aulas de Cálculo"]
    grupos = client.get("/api/biblioteca/grupos", params={"tipo": "audio"}).json()
    assert [(g["audios"], g["videos"]) for g in grupos["itens"]] == [(1, 0), (1, 0)]
    assert client.get("/api/biblioteca/composicao").json() == {
        "total": 3, "audios": 2, "videos": 1, "bytes": 12, "segundos_audio": 0, "segundos": 0, "origens": ["youtube"]}
    for tarefa, tipo in ((m4a, "audio/mp4"), (vp9, "video/mp4"), (mp3, "audio/mpeg")):
        resposta = client.get(f"/api/downloads/{tarefa}/arquivo", params={"reproduzir": True}, headers={"Range": "bytes=0-1"})
        assert (resposta.status_code, resposta.headers["content-type"], resposta.content) == (206, tipo, b"12")
    anexo = client.get(f"/api/downloads/{m4a}/arquivo").headers["content-disposition"]
    assert "Faixa.m4a" in anexo


def test_reproducao_segue_recorte_e_ordem_da_listagem(client, tmp_path):
    """Busca, origem, grupo e ordem da tela; indisponíveis ficam de fora, inclusive páginas inteiras."""
    repo = client.app.state.runtime.repositorio
    yt, tk = "https://www.youtube.com/watch?v=jNQXAC9IVRw", "https://www.tiktok.com/@canal/video/7123456789012345678"
    faixas = [("Ária", yt, "mp3-320", 5), ("banda", tk, "m4a-original", 9), ("Côro", yt, "m4a-original", 2),
              ("ária dupla", yt, "mp3-320", 7), ("Duo", tk, "mp3-320", 3), ("Bis", yt, "mp3-320", 4)]
    ids = {}
    for titulo, url, formato, tamanho in faixas:
        ids[titulo], _ = concluir(repo, repo.criar(TarefaDownload.criar(url, formato), titulo=titulo), tmp_path, b"x" * tamanho)
    video, _ = concluir(repo, repo.criar(TarefaDownload.criar(yt, "mp4-240"), titulo="ária em vídeo"), tmp_path)
    # Sem arquivo no disco: continua na listagem, nunca na reprodução.
    sumido, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(yt, "mp3-320"), titulo="ária sumida"), tmp_path)
    arquivo.unlink()
    colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Coro", "ids": [ids["Côro"], ids["banda"], ids["Bis"], video]}).json()["id"]

    def tocar(**params):
        vistos, apos, paginas = [], None, 0
        while True:
            resposta = client.get("/api/biblioteca/reproducao", params={**params, "limite": 1, **({"apos": apos} if apos else {})})
            assert resposta.status_code == 200, resposta.text
            pagina = resposta.json()
            vistos += [i["id"] for i in pagina["itens"]]
            paginas += 1
            apos = pagina["proximo"]
            if apos is None:
                return vistos, paginas

    def listados(**params):
        grupo = params.pop("grupo", None)
        resposta = client.get("/api/biblioteca", params={**params, "tipo": "audio", "limite": 100, **({"grupo": grupo} if grupo else {})})
        return [i["id"] for i in resposta.json()["itens"] if i["id"] != sumido]

    for ordem in ("recentes", "nome", "tamanho", "colecao"):
        for filtros in ({}, {"busca": "ária"}, {"busca": "ÁRIA"}, {"origem": "tiktok"}, {"grupo": colecao},
                        {"grupo": colecao, "busca": "co"}, {"grupo": colecao, "origem": "youtube"}):
            esperado = listados(ordem=ordem, **filtros)
            obtidos, _ = tocar(ordem=ordem, **filtros)
            assert obtidos == esperado, (ordem, filtros)
    assert tocar(ordem="nome", busca="ÁRIA")[0] == [ids["Ária"], ids["ária dupla"]]
    assert tocar(ordem="tamanho")[0][:2] == [ids["banda"], ids["ária dupla"]]
    # O item sem arquivo ocupa uma página vazia, e o percurso segue até o fim.
    obtidos, paginas = tocar(ordem="nome", busca="ária")
    assert obtidos == [ids["Ária"], ids["ária dupla"]] and paginas == 3
    assert tocar(ordem="nome", busca="vídeo") == ([], 1)
    assert tocar(ordem="nome", busca="vídeo", tipo="video") == ([video], 1)
    assert tocar(tipo="video", grupo=colecao) == ([video], 1)
    assert client.get("/api/biblioteca/reproducao", params={"tipo": "imagem"}).status_code == 422
    assert tocar(ordem="recentes", busca="nada corresponde") == ([], 1)


def test_reproducao_ordenada_continua_apos_exclusao_e_recusa_posicao_invalida(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    ids = [concluir(repo, repo.criar(TarefaDownload.criar(url, "mp3-320"), titulo=f"Faixa {n}"), tmp_path)[0] for n in range(5)]
    rota = "/api/biblioteca/reproducao"
    primeira = client.get(rota, params={"ordem": "nome", "limite": 2}).json()
    assert [i["id"] for i in primeira["itens"]] == ids[:2]
    # O último item entregue sai da biblioteca: a posição não depende dele.
    assert client.post("/api/biblioteca/excluir", json={"ids": [ids[1]]}).json()["excluidos"] == 1
    resto = client.get(rota, params={"ordem": "nome", "limite": 10, "apos": primeira["proximo"]}).json()
    assert [i["id"] for i in resto["itens"]] == ids[2:] and resto["proximo"] is None
    for params in ({"ordem": "tamanho", "apos": primeira["proximo"]}, {"ordem": "nome", "apos": "x"},
                   {"ordem": "nome", "apos": "W10"}, {"busca": "faixa", "apos": primeira["proximo"]},
                   {"origem": "outra"}):
        assert client.get(rota, params=params).status_code == 400, params
    # Sem ordem, busca e origem: o percurso original por id, com UUID.
    assert client.get(rota, params={"apos": "nao-e-uuid"}).status_code == 422
    original = client.get(rota, params={"limite": 2}).json()
    assert [i["id"] for i in original["itens"]] == sorted(set(ids) - {ids[1]}, key=lambda i: i.replace("-", ""))[:2]
    assert original["proximo"] == original["itens"][-1]["id"]


def test_editar_nome_e_artista_sem_mexer_no_arquivo(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    musica, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(url, "mp3-320"), titulo="Komiku - Opening"), tmp_path)
    outra, _ = concluir(repo, repo.criar(TarefaDownload.criar(url, "mp3-320"), titulo="Meio"), tmp_path)
    filme, _ = concluir(repo, repo.criar(TarefaDownload.criar(url, "mp4-1080"), titulo="Spring - Blender"), tmp_path)

    def editar(*itens):
        return client.post("/api/biblioteca/nomes", json={"itens": list(itens)})

    def listar(**filtros):
        return [i["id"] for i in client.get("/api/biblioteca", params=filtros).json()["itens"]]

    resposta = editar({"id": musica, "nome": "  Abertura\n do  jogo ", "artista": "Komiku"},
                      {"id": filme, "nome": "Primavera", "artista": ""})
    assert resposta.status_code == 204, resposta.text
    item = client.get(f"/api/downloads/{musica}").json()
    assert (item["titulo"], item["nome"], item["artista"]) == ("Komiku - Opening", "Abertura do jogo", "Komiku")
    # A ordem e a busca seguem o nome novo; o da origem também continua achando.
    assert listar(ordem="nome") == [musica, outra, filme]
    assert listar(busca="abertura komiku") == listar(busca="opening") == [musica]
    faixas = client.get("/api/biblioteca/reproducao", params={"ordem": "nome"}).json()["itens"]
    assert [(f["nome"], f["artista"]) for f in faixas] == [("Abertura do jogo", "Komiku"), (None, None)]
    # O arquivo fica onde está, com o nome que tinha; a cópia salva sai com o novo.
    assert arquivo.is_file() and item["arquivo_url"]
    assert "Komiku%20-%20Abertura%20do%20jogo.mp3" in client.get(item["arquivo_url"]).headers["content-disposition"].replace('"', "").replace(" ", "%20")
    # Sem nome, volta ao da origem.
    assert editar({"id": musica, "nome": None}).status_code == 204
    item = client.get(f"/api/downloads/{musica}").json()
    assert (item["nome"], item["artista"]) == (None, None)

    antes = client.get(f"/api/downloads/{filme}").json()
    assert editar({"id": filme, "nome": "Outro"}, {"id": str(uuid4()), "nome": "Sumiu"}).status_code == 409
    for invalido in ({"id": filme, "nome": " \n "}, {"id": filme, "nome": None, "artista": "Só artista"},
                     {"id": filme, "nome": "x" * 513}, {"id": filme, "nome": "x", "titulo": "y"}):
        assert editar(invalido).status_code == 422, invalido
    assert client.get(f"/api/downloads/{filme}").json() == antes


def test_ordem_da_colecao_segue_a_playlist(client, tmp_path):
    """A fila conclui fora de ordem, e a playlist pode vir em partes: a coleção continua na ordem do original."""
    repo = client.app.state.runtime.repositorio

    def baixar(posicoes, externo="PLcurso"):
        grupo = RegistroGrupo(uuid4(), "youtube", externo, "https://www.youtube.com/playlist?list=" + externo,
                              "Curso", None, None, 5, "mp4-720", datetime.now(UTC))
        _, registros = repo.criar_grupo(grupo, [
            ItemGrupo(TarefaDownload.criar(f"https://www.youtube.com/watch?v=aula{n:07}", "mp4-720"), n, f"Aula {n}") for n in posicoes])
        return registros

    avulso = repo.criar(TarefaDownload.criar("https://www.youtube.com/watch?v=jNQXAC9IVRw", "mp4-720"), titulo="Apresentação")
    finais, primeiras = baixar((3, 10)), baixar((1, 2))
    ids = [concluir(repo, r, tmp_path)[0] for r in (*reversed(finais), *reversed(primeiras), avulso)]
    colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Curso inteiro", "ids": ids}).json()["id"]
    parametros = {"grupo": colecao, "ordem": "colecao"}
    esperado = ["Apresentação", "Aula 1", "Aula 2", "Aula 3", "Aula 10"]
    assert [i["titulo"] for i in client.get("/api/biblioteca", params=parametros).json()["itens"]] == esperado
    vistos, apos = [], None
    while True:
        pagina = client.get("/api/biblioteca/reproducao", params={
            **parametros, "tipo": "video", "limite": 2, **({"apos": apos} if apos else {})}).json()
        vistos += [i["titulo"] for i in pagina["itens"]]
        apos = pagina["proximo"]
        if apos is None:
            break
    assert vistos == esperado
