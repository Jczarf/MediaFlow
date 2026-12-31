"""Transferência dos arquivos da biblioteca para a pasta de downloads atual (prévia, execução e falhas)."""

import errno
import os
import shutil
import sqlite3
import tempfile
import threading
import time
from contextlib import closing
from pathlib import Path
from uuid import UUID

import pytest

from conftest import aceitar_termos
from test_biblioteca import playlist
from test_recuperacao_vinculos import abrir, criar, estado

from mediaflow.services.infraestrutura import transferencia
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado

ROTA = "/api/biblioteca/transferencia"


@pytest.fixture
def ambiente(tmp_path):
    with abrir(tmp_path / "dados") as client:
        aceitar_termos(client)
        yield client, client.app.state.runtime.repositorio, client.app.state.runtime.supervisor.destino, tmp_path / "antiga"


@pytest.fixture
def copiar(monkeypatch):
    """Força o caminho de outro volume (cópia conferida) mesmo no mesmo disco."""
    monkeypatch.setattr(transferencia, "_mesmo_volume", lambda origem, destino: False)


def previa(client):
    resposta = client.get(ROTA)
    assert resposta.status_code == 200, resposta.text
    dados = resposta.json()
    return dados, {UUID(i["id"]): i for i in dados["itens"]}


def iniciar(client, dados, remover=False):
    return client.post(ROTA, json={"destino": dados["destino"], "assinatura": dados["assinatura"],
                                   "remover_originais": remover})


def aguardar(client, limite=20):
    fim = time.monotonic() + limite
    while time.monotonic() < fim:
        andamento = client.get(f"{ROTA}/andamento").json()
        if andamento["fase"] != "transferindo":
            return andamento
        time.sleep(0.02)
    raise AssertionError("a transferência não terminou")


def transferir(client, remover=False):
    dados, _ = previa(client)
    resposta = iniciar(client, dados, remover)
    assert resposta.status_code == 202, resposta.text
    return aguardar(client)


def arquivos(*raizes):
    return {p: (p.stat().st_ino, p.read_bytes()) for raiz in raizes if raiz.exists()
            for p in sorted(raiz.rglob("*")) if p.is_file()}


def sem_temporarios(client):
    trabalho = client.app.state.runtime.supervisor.trabalho
    assert not (trabalho / transferencia.PASTA_TEMPORARIA).exists()
    assert not any(trabalho.iterdir())


def outro_volume(tmp_path):
    """Pasta temporária em outro sistema de arquivos, se houver um gravável."""
    for base in (Path("/dev/shm"), Path.home() / ".config"):
        try:
            if base.is_dir() and os.access(base, os.W_OK) and base.stat().st_dev != tmp_path.stat().st_dev:
                return Path(tempfile.mkdtemp(prefix="mediaflow-transferencia-", dir=base))
        except OSError:
            continue
    return None


def test_mesmo_volume_move_por_hard_link_preservando_registros_e_grupos(ambiente):
    client, repo, destino, antiga = ambiente
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    b, _ = criar(repo, antiga, "Faixa B", "m4a-original", b"123456")
    v, _ = criar(repo, antiga, "Vídeo", "mp4-240", b"12345678")
    lista, _ = playlist(repo, antiga)
    colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Coleção", "ids": [str(a), str(v)]}).json()["id"]
    ja, _ = criar(repo, destino, "Já no lugar")
    inode_a = arquivo_a.stat().st_ino
    antes = estado(repo)
    conteudo = arquivos(antiga, destino)

    dados, itens = previa(client)
    assert dados["destino"] == str(destino) and not dados["truncado"]
    assert dados["totais"] == {"transferivel": 4, "conflito": 0, "no_destino": 1, "indisponivel": 0}
    assert dados["bytes_transferir"] == 4 + 6 + 8 + 4 and dados["espaco_necessario"] == 0 and dados["espaco_suficiente"]
    assert {i["modo"] for i in itens.values()} == {"vinculo"} and ja not in itens
    assert arquivos(antiga, destino) == conteudo, "a prévia alterou arquivos"

    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida", andamento
    assert (andamento["transferidos"], andamento["originais_removidos"], andamento["feitos"]) == (4, 4, 4)
    assert andamento["ignorados"] == andamento["residuais"] == andamento["originais_mantidos"] == []
    assert andamento["bytes_feitos"] == andamento["bytes_total"] == 22
    novo_a = destino / a.hex / "media.mp3"
    assert repo.obter(a).tarefa.arquivo == novo_a and novo_a.stat().st_ino == inode_a
    assert all(arquivo_publicado(r) is not None and r.tarefa.arquivo.is_relative_to(destino) for r in repo.listar())
    # Pastas antigas das tarefas saíram; nada além delas foi tocado.
    assert not any(antiga.iterdir())
    # Só o caminho mudou: títulos, datas, tamanhos, grupos, playlist e organização iguais.
    assert estado(repo) == antes
    assert client.get("/api/biblioteca/composicao", params={"grupo": colecao}).json()["total"] == 2
    tocaveis = {i["id"] for i in client.get("/api/biblioteca/reproducao").json()["itens"]}
    assert {str(a), str(b), lista} <= tocaveis
    assert client.get(f"/api/downloads/{a}/arquivo").content == b"1234"
    sem_temporarios(client)
    # Repetir: tudo já está no destino; nada a fazer.
    dados, _ = previa(client)
    assert dados["totais"]["transferivel"] == 0 and dados["totais"]["no_destino"] == 5
    assert iniciar(client, dados).status_code == 409


@pytest.mark.parametrize("volume_real", [False, True])
def test_copia_conferida_mantendo_originais(ambiente, tmp_path, monkeypatch, volume_real):
    client, repo, destino, antiga = ambiente
    if volume_real:
        antiga = outro_volume(tmp_path)
        if antiga is None:
            pytest.skip("Nenhum outro sistema de arquivos gravável para o teste.")
    else:
        monkeypatch.setattr(transferencia, "_mesmo_volume", lambda origem, destino: False)
    try:
        a, arquivo_a = criar(repo, antiga, "Faixa A", conteudo=os.urandom(3 * 1024 * 1024 + 5))
        b, _ = criar(repo, antiga, "Faixa B", conteudo=b"abc")
        os.utime(arquivo_a, ns=(1_600_000_000_000_000_000, 1_600_000_000_000_000_000))
        originais = arquivos(antiga)
        antes = estado(repo)
        dados, itens = previa(client)
        assert {i["modo"] for i in itens.values()} == {"copia"}
        assert dados["espaco_necessario"] == arquivo_a.stat().st_size + 3

        andamento = transferir(client)
        assert andamento["fase"] == "concluida" and andamento["transferidos"] == 2
        assert andamento["originais_removidos"] == 0 and not andamento["remover_originais"]
        novo = repo.obter(a).tarefa.arquivo
        assert novo == destino / a.hex / "media.mp3" and novo.read_bytes() == arquivo_a.read_bytes()
        assert novo.stat().st_ino != arquivo_a.stat().st_ino
        assert novo.stat().st_mtime_ns == 1_600_000_000_000_000_000
        assert arquivos(antiga) == originais, "os originais deviam ficar intactos"
        assert estado(repo) == antes
        sem_temporarios(client)
    finally:
        if volume_real:
            shutil.rmtree(antiga, ignore_errors=True)


def test_mesma_pasta_nao_transfere(ambiente):
    client, repo, destino, _ = ambiente
    criar(repo, destino, "No destino")
    criar(repo, destino / "subpasta", "Recuperado num subnível")
    dados, itens = previa(client)
    assert dados["totais"] == {"transferivel": 0, "conflito": 0, "no_destino": 2, "indisponivel": 0}
    assert itens == {}
    resposta = iniciar(client, dados)
    assert resposta.status_code == 409 and "Nenhum arquivo" in resposta.json()["detail"]
    assert client.get(f"{ROTA}/andamento").json()["fase"] == "ociosa"


def test_conflitos_indisponiveis_e_copia_anterior(ambiente):
    client, repo, destino, antiga = ambiente
    ocupado, _ = criar(repo, antiga, "Pasta ocupada")
    (destino / ocupado.hex).mkdir()
    (destino / ocupado.hex / "outro.mp3").write_bytes(b"alheio")
    link, _ = criar(repo, antiga, "Pasta por link")
    externo = antiga.parent / "externo"
    externo.mkdir()
    (destino / link.hex).symlink_to(externo, target_is_directory=True)
    sumido, arquivo_sumido = criar(repo, antiga, "Sumido")
    arquivo_sumido.unlink()
    renomeado, arquivo_renomeado = criar(repo, antiga, "Renomeado")
    arquivo_renomeado.rename(arquivo_renomeado.with_name("outro.mp3"))
    retomada, arquivo_retomada = criar(repo, antiga, "Cópia anterior", conteudo=b"igual")
    (destino / retomada.hex).mkdir()
    shutil.copy2(arquivo_retomada, destino / retomada.hex / "media.mp3")
    divergente, arquivo_divergente = criar(repo, antiga, "Cópia divergente", conteudo=b"AAAA")
    (destino / divergente.hex).mkdir()
    (destino / divergente.hex / "media.mp3").write_bytes(b"BBBB")
    normal, _ = criar(repo, antiga, "Normal")
    por_link, arquivo_por_link = criar(repo, antiga, "Original por link")
    alvo_link = externo / "alvo.mp3"
    alvo_link.write_bytes(b"1234")
    arquivo_por_link.unlink()
    arquivo_por_link.symlink_to(alvo_link)
    conteudo = arquivos(antiga, destino, externo)

    dados, itens = previa(client)
    assert dados["totais"] == {"transferivel": 3, "conflito": 2, "no_destino": 0, "indisponivel": 3}
    assert {k for k, i in itens.items() if i["categoria"] == "conflito"} == {ocupado, link}
    assert itens[retomada]["modo"] == itens[divergente]["modo"] == "retomada" and itens[retomada]["motivo"]
    assert itens[normal]["modo"] == "vinculo" and not {sumido, renomeado, por_link} & set(itens)
    assert arquivos(antiga, destino, externo) == conteudo

    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida", andamento
    assert andamento["transferidos"] == 2 and andamento["originais_removidos"] == 2
    assert [(UUID(i["id"]), i["motivo"]) for i in andamento["ignorados"]] == [(divergente, "conflito")]
    # A cópia anterior idêntica foi adotada; a divergente e as pastas ocupadas ficaram como estavam.
    assert repo.obter(retomada).tarefa.arquivo == destino / retomada.hex / "media.mp3"
    assert not arquivo_retomada.exists()
    assert repo.obter(divergente).tarefa.arquivo == arquivo_divergente and arquivo_divergente.read_bytes() == b"AAAA"
    assert (destino / divergente.hex / "media.mp3").read_bytes() == b"BBBB"
    assert (destino / ocupado.hex / "outro.mp3").read_bytes() == b"alheio" and (destino / link.hex).is_symlink()
    assert [p.name for p in externo.iterdir()] == ["alvo.mp3"] and arquivo_por_link.is_symlink()
    assert arquivo_renomeado.with_name("outro.mp3").read_bytes() == b"1234"
    assert repo.obter(sumido).tarefa.arquivo == arquivo_sumido


def test_alteracoes_entre_previa_e_confirmacao(ambiente):
    client, repo, destino, antiga = ambiente
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    criar(repo, antiga, "Faixa B")
    dados, _ = previa(client)
    # Mesmo tamanho, conteúdo trocado: outro inode e outra data.
    arquivo_a.unlink()
    arquivo_a.write_bytes(b"4321")
    resposta = iniciar(client, dados)
    assert resposta.status_code == 409 and "mudou" in resposta.json()["detail"]
    dados, _ = previa(client)
    assert client.post(ROTA, json={"destino": "/outra", "assinatura": dados["assinatura"],
                                   "remover_originais": False}).status_code == 409
    assert client.post(ROTA, json={"destino": dados["destino"], "assinatura": "x" * 64,
                                   "remover_originais": False}).status_code == 422
    assert client.post(ROTA, json={"destino": dados["destino"], "assinatura": dados["assinatura"]}).status_code == 422
    assert client.post(ROTA, json={"destino": dados["destino"], "assinatura": dados["assinatura"],
                                   "remover_originais": False, "caminho": "/etc"}).status_code == 422
    assert client.post(ROTA, json={"destino": dados["destino"], "assinatura": dados["assinatura"],
                                   "remover_originais": False}, headers={"X-MediaFlow": ""}).status_code == 403
    assert all(r.tarefa.arquivo.is_relative_to(antiga) for r in repo.listar())


def test_mudanca_durante_a_execucao_e_exclusao_concorrente(ambiente, monkeypatch):
    client, repo, destino, antiga = ambiente
    mudado, arquivo_mudado = criar(repo, antiga, "Mudado")
    excluido, arquivo_excluido = criar(repo, antiga, "Excluído logo depois da cópia")
    removido, arquivo_removido = criar(repo, antiga, "Excluído antes")
    normal, _ = criar(repo, antiga, "Normal")
    publicar = transferencia.Transferencia._publicar
    item_original = transferencia.Transferencia._item

    def item(self, alvo):
        tarefa_id = alvo.registro.tarefa.id
        if tarefa_id == mudado:
            arquivo_mudado.unlink()
            arquivo_mudado.write_bytes(b"9999")
        elif tarefa_id == removido:
            assert client.post("/api/biblioteca/excluir", json={"ids": [str(removido)]}).json()["excluidos"] == 1
        return item_original(self, alvo)

    def publicar_e_excluir(self, alvo):
        nova = publicar(self, alvo)
        if alvo.registro.tarefa.id == excluido:
            # A exclusão vence a corrida: o registro e o original saem antes do vínculo.
            assert client.post("/api/biblioteca/excluir", json={"ids": [str(excluido)]}).json() == {"excluidos": 1, "falhas": 0}
        return nova

    monkeypatch.setattr(transferencia.Transferencia, "_item", item)
    monkeypatch.setattr(transferencia.Transferencia, "_publicar", publicar_e_excluir)
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida", andamento
    assert sorted((UUID(i["id"]), i["motivo"]) for i in andamento["ignorados"]) == sorted(
        [(mudado, "mudou"), (excluido, "mudou"), (removido, "removido")])
    assert andamento["transferidos"] == 1 and andamento["residuais"] == []
    # A cópia criada para o excluído saiu junto; nenhum resto no destino.
    assert not (destino / excluido.hex).exists() and not arquivo_excluido.exists() and not arquivo_removido.exists()
    assert repo.obter(mudado).tarefa.arquivo == arquivo_mudado and arquivo_mudado.read_bytes() == b"9999"
    assert not (destino / mudado.hex).exists()
    assert repo.obter(normal).tarefa.arquivo.is_relative_to(destino)


def test_espaco_insuficiente(ambiente, copiar, monkeypatch):
    client, repo, destino, antiga = ambiente
    criar(repo, antiga, "Faixa A")
    real = shutil.disk_usage
    monkeypatch.setattr(transferencia.shutil, "disk_usage",
                        lambda caminho: real(caminho)._replace(free=transferencia.MARGEM_BYTES))
    dados, _ = previa(client)
    assert not dados["espaco_suficiente"] and dados["espaco_livre"] == transferencia.MARGEM_BYTES
    resposta = iniciar(client, dados)
    assert resposta.status_code == 409 and "Espaço insuficiente" in resposta.json()["detail"]
    assert client.get(f"{ROTA}/andamento").json()["fase"] == "ociosa"


def test_disco_cheio_durante_a_copia(ambiente, copiar, monkeypatch):
    client, repo, destino, antiga = ambiente
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    b, _ = criar(repo, antiga, "Faixa B")
    original = transferencia._copiar

    def cheio(item, temporario, sinal, avancar):
        original(item, temporario, sinal, avancar)
        raise OSError(errno.ENOSPC, "Sem espaço")

    monkeypatch.setattr(transferencia, "_copiar", cheio)
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "interrompida" and "Espaço insuficiente" in andamento["erro"]
    assert andamento["transferidos"] == 0 and andamento["feitos"] == 0
    assert all(r.tarefa.arquivo.is_relative_to(antiga) for r in repo.listar())
    assert arquivo_a.read_bytes() == b"1234" and not any(p.name != ".mediaflow-work" for p in destino.iterdir())
    sem_temporarios(client)


def test_copia_que_nao_confere_e_falha_de_publicacao(ambiente, copiar, monkeypatch):
    client, repo, destino, antiga = ambiente
    criar(repo, antiga, "Faixa A")
    hash_real = transferencia._hash_arquivo
    monkeypatch.setattr(transferencia, "_hash_arquivo", lambda caminho, sinal: (hash_real(caminho, sinal)[0], "0" * 64))
    andamento = transferir(client)
    assert andamento["fase"] == "interrompida" and "original continua" in andamento["erro"]
    assert not any(p.name != ".mediaflow-work" for p in destino.iterdir())
    sem_temporarios(client)

    monkeypatch.setattr(transferencia, "_hash_arquivo", hash_real)
    link_real = os.link

    def falhar_link(origem, destino_, **kw):
        if str(destino_).endswith(".mp3"):
            raise PermissionError(errno.EACCES, "Sem permissão")
        return link_real(origem, destino_, **kw)

    monkeypatch.setattr(transferencia.os, "link", falhar_link)
    andamento = transferir(client)
    assert andamento["fase"] == "interrompida" and andamento["transferidos"] == 0
    assert not any(p.name != ".mediaflow-work" for p in destino.iterdir())
    assert all(r.tarefa.arquivo.is_relative_to(antiga) for r in repo.listar())
    sem_temporarios(client)


@pytest.mark.parametrize("modo", ["vinculo", "copia"])
def test_falha_do_banco_desfaz_a_copia(ambiente, monkeypatch, modo):
    client, repo, destino, antiga = ambiente
    if modo == "copia":
        monkeypatch.setattr(transferencia, "_mesmo_volume", lambda origem, destino: False)
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    criar(repo, antiga, "Faixa B")
    antes = estado(repo)

    def falhar(*args, **kwargs):
        raise sqlite3.OperationalError("database is locked")

    monkeypatch.setattr(repo, "revincular", falhar)
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "interrompida" and "gravar a biblioteca" in andamento["erro"]
    assert andamento["residuais"] == [] and andamento["transferidos"] == 0
    assert repo.obter(a).tarefa.arquivo == arquivo_a and arquivo_a.read_bytes() == b"1234"
    assert not any(p.name != ".mediaflow-work" for p in destino.iterdir())
    assert estado(repo) == antes
    sem_temporarios(client)


def test_copia_residual_e_relatada_e_nunca_apagada_as_cegas(ambiente, copiar, monkeypatch):
    client, repo, destino, antiga = ambiente
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    monkeypatch.setattr(repo, "revincular", lambda *args, **kwargs: [])
    apagar = transferencia._apagar_com_pasta

    def em_uso(caminho):
        if caminho.is_relative_to(destino):
            raise PermissionError(errno.EACCES, "Em uso")
        apagar(caminho)

    monkeypatch.setattr(transferencia, "_apagar_com_pasta", em_uso)
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida"
    assert andamento["residuais"] == [{"id": str(a), "titulo": "Faixa A", "motivo": "em_uso",
                                       "caminho": f"{a.hex}/media.mp3"}]
    assert andamento["ignorados"][0]["motivo"] == "mudou" and andamento["originais_removidos"] == 0
    assert arquivo_a.is_file() and (destino / a.hex / "media.mp3").is_file()


def test_original_em_uso_ou_trocado_fica_e_e_relatado(ambiente, monkeypatch):
    client, repo, destino, antiga = ambiente
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    b, arquivo_b = criar(repo, antiga, "Faixa B")
    c, arquivo_c = criar(repo, antiga, "Faixa C")
    apagar = transferencia._apagar_com_pasta
    revincular = repo.revincular

    def trocar_depois(vinculos, conferir):
        ligados = revincular(vinculos, conferir)
        if vinculos[0][0] == c:
            # Outro programa grava um arquivo novo no lugar do original logo depois do vínculo.
            arquivo_c.unlink()
            arquivo_c.write_bytes(b"novo")
        return ligados

    monkeypatch.setattr(repo, "revincular", trocar_depois)

    def bloqueado(caminho):
        if caminho == arquivo_a:
            raise PermissionError(errno.EACCES, "O arquivo está aberto em outro programa")
        apagar(caminho)

    monkeypatch.setattr(transferencia, "_apagar_com_pasta", bloqueado)
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida" and andamento["transferidos"] == 3
    assert andamento["originais_removidos"] == 1
    assert andamento["originais_mantidos"] == [{"id": str(a), "titulo": "Faixa A", "motivo": "em_uso", "caminho": None},
                                               {"id": str(c), "titulo": "Faixa C", "motivo": "mudou", "caminho": None}]
    assert arquivo_a.is_file() and not arquivo_b.exists() and arquivo_c.read_bytes() == b"novo"
    assert (destino / c.hex / "media.mp3").read_bytes() == b"1234"
    assert repo.obter(a).tarefa.arquivo == destino / a.hex / "media.mp3"


def test_cancelamento_e_interrupcao(ambiente, copiar, monkeypatch):
    client, repo, destino, antiga = ambiente
    primeiro, arquivo_1 = criar(repo, antiga, "1 primeiro", conteudo=b"x" * 64)
    segundo, arquivo_2 = criar(repo, antiga, "2 segundo", conteudo=b"y" * 64)
    terceiro, arquivo_3 = criar(repo, antiga, "3 terceiro", conteudo=b"z" * 64)
    monkeypatch.setattr(transferencia, "BLOCO", 16)
    em_copia, liberar = threading.Event(), threading.Event()
    resumo = transferencia._resumo

    def lento(descritor, sinal, avancar=lambda n: None, saida=None):
        def passo(n):
            avancar(n)
            if saida is not None and client.get(f"{ROTA}/andamento").json()["feitos"] == 1:
                em_copia.set()
                liberar.wait(5)
        return resumo(descritor, sinal, passo, saida)

    monkeypatch.setattr(transferencia, "_resumo", lento)
    dados, _ = previa(client)
    assert iniciar(client, dados, remover=True).status_code == 202
    assert em_copia.wait(5)
    # Durante a transferência: nenhuma outra começa e a pasta não muda.
    assert client.get(ROTA).status_code == 409
    assert iniciar(client, dados).status_code == 409
    assert client.post("/api/configuracoes", json={"destino": str(antiga)}).status_code == 409
    temporario = client.app.state.runtime.supervisor.trabalho / "transferencia" / f"{segundo.hex}.parcial"
    assert temporario.is_file()
    assert client.post(f"{ROTA}/cancelar", json={}).status_code == 204
    liberar.set()
    andamento = aguardar(client)
    assert andamento["fase"] == "cancelada" and andamento["transferidos"] == 1 and andamento["feitos"] == 1
    assert repo.obter(primeiro).tarefa.arquivo.is_relative_to(destino) and not arquivo_1.exists()
    for tarefa_id, arquivo in ((segundo, arquivo_2), (terceiro, arquivo_3)):
        assert repo.obter(tarefa_id).tarefa.arquivo == arquivo and arquivo.is_file()
        assert not (destino / tarefa_id.hex).exists()
    sem_temporarios(client)
    # Retomar depois: só o que faltou.
    monkeypatch.setattr(transferencia, "_resumo", resumo)
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida" and andamento["transferidos"] == 2


def test_encerrar_o_mediaflow_interrompe_sem_perda(tmp_path, monkeypatch):
    monkeypatch.setattr(transferencia, "_mesmo_volume", lambda origem, destino: False)
    monkeypatch.setattr(transferencia, "BLOCO", 8)
    em_copia = threading.Event()
    resumo = transferencia._resumo

    def lento(descritor, sinal, avancar=lambda n: None, saida=None):
        def passo(n):
            avancar(n)
            if saida is not None:
                em_copia.set()
                time.sleep(0.01)
        return resumo(descritor, sinal, passo, saida)

    monkeypatch.setattr(transferencia, "_resumo", lento)
    with abrir(tmp_path / "dados") as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        a, arquivo_a = criar(repo, tmp_path / "antiga", "Faixa", conteudo=b"w" * 4096)
        dados, _ = previa(client)
        assert iniciar(client, dados, remover=True).status_code == 202
        assert em_copia.wait(5)
        destino = client.app.state.runtime.supervisor.destino
        trabalho = client.app.state.runtime.supervisor.trabalho
    # O encerramento do servidor cancela: o original e o vínculo continuam; nenhum temporário sobra.
    with abrir(tmp_path / "dados") as client:
        assert client.app.state.runtime.repositorio.obter(a).tarefa.arquivo == arquivo_a
    assert arquivo_a.read_bytes() == b"w" * 4096
    assert not (destino / a.hex).exists() and not (trabalho / "transferencia").exists()


def test_restos_de_queda_retomam_e_temporarios_proprios_sao_limpos(ambiente):
    client, repo, destino, antiga = ambiente
    a, arquivo_a = criar(repo, antiga, "Faixa A")
    trabalho = client.app.state.runtime.supervisor.trabalho
    # Queda depois de publicar e antes do vínculo: cópia idêntica no destino e temporário órfão.
    (destino / a.hex).mkdir()
    shutil.copy2(arquivo_a, destino / a.hex / "media.mp3")
    (trabalho / "transferencia").mkdir()
    (trabalho / "transferencia" / f"{'f' * 32}.parcial").write_bytes(b"resto")
    # A troca de pasta limpa só os temporários próprios.
    novo = antiga.parent / "nova"
    novo.mkdir()
    (trabalho / "transferencia" / "alheio.txt").write_bytes(b"x")
    assert client.post("/api/configuracoes", json={"destino": str(novo)}).status_code == 409
    assert (trabalho / "transferencia" / "alheio.txt").is_file()
    assert not (trabalho / "transferencia" / f"{'f' * 32}.parcial").exists()
    (trabalho / "transferencia" / "alheio.txt").unlink()
    (trabalho / "transferencia" / f"{'e' * 32}.parcial").write_bytes(b"resto")

    dados, itens = previa(client)
    assert itens[a]["modo"] == "retomada"
    andamento = transferir(client, remover=True)
    assert andamento["fase"] == "concluida" and andamento["transferidos"] == 1
    assert repo.obter(a).tarefa.arquivo == destino / a.hex / "media.mp3" and not arquivo_a.exists()
    sem_temporarios(client)
    assert client.post("/api/configuracoes", json={"destino": str(novo)}).status_code == 200


def test_biblioteca_da_1_1_0_transfere_depois_de_atualizar(tmp_path):
    """Banco no schema 8 (1.1.0): a transferência funciona depois da atualização, com grupos intactos."""
    dados = tmp_path / "dados"
    with abrir(dados) as client:
        aceitar_termos(client)
        repo = client.app.state.runtime.repositorio
        banco = repo.caminho
        ids = [criar(repo, tmp_path / "antiga", f"Faixa {n}")[0] for n in range(3)]
        colecao = client.post("/api/biblioteca/grupos", json={"titulo": "Antiga", "ids": [str(i) for i in ids[:2]]}).json()["id"]
    with closing(sqlite3.connect(banco)) as c, c:
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 8")
    with abrir(dados) as client:
        repo = client.app.state.runtime.repositorio
        with closing(sqlite3.connect(repo.caminho)) as c:
            assert c.execute("PRAGMA user_version").fetchone()[0] == 10
        antes = estado(repo)
        assert transferir(client, remover=True)["transferidos"] == 3
        assert estado(repo) == antes
        assert client.get("/api/biblioteca/composicao", params={"grupo": colecao}).json()["total"] == 2
        assert all(arquivo_publicado(repo.obter(i)) is not None for i in ids)
