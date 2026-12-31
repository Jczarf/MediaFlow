"""Testes em bancos SQLite reais, isolados em diretórios temporários."""

import sqlite3
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
from dataclasses import replace
from datetime import UTC, datetime, timedelta
from pathlib import Path
from threading import Barrier
from uuid import uuid4

import pytest

from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
from mediaflow.repositories.tarefas import (
    APPLICATION_ID,
    VERSAO_SCHEMA,
    ConflitoTarefa,
    Operacao,
    RepositorioTarefas,
    SchemaIncompativel,
    TarefaNaoEncontrada,
)


URL = "https://youtu.be/jNQXAC9IVRw"


@pytest.fixture
def banco(tmp_path):
    return tmp_path / "dados" / "tarefas.sqlite3"


@pytest.fixture
def repo(banco):
    return RepositorioTarefas(banco)


def nova(repo, *, instante=None, formato="mp4-240"):
    return repo.criar(TarefaDownload.criar(URL, formato, instante=instante))


def mudar(repo, registro, estado, **kwargs):
    return repo.transicionar(registro.tarefa.id, registro.versao, estado, **kwargs)


def test_schema_versionado_e_reabertura(banco, repo):
    r = nova(repo)
    with closing(sqlite3.connect(banco)) as c, c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == VERSAO_SCHEMA
        assert c.execute("PRAGMA application_id").fetchone()[0] == APPLICATION_ID
    outro = RepositorioTarefas(banco)
    assert outro.obter(r.tarefa.id) == r
    assert outro.listar() == [r]
    assert r.versao == 0


@pytest.mark.parametrize("versao, app", [
    (VERSAO_SCHEMA + 1, APPLICATION_ID), (1, 0), (0, 123), (VERSAO_SCHEMA, 0),
])
def test_rejeitar_schema_desconhecido(banco, versao, app):
    banco.parent.mkdir()
    with closing(sqlite3.connect(banco)) as c, c:
        c.execute(f"PRAGMA user_version = {versao}")
        c.execute(f"PRAGMA application_id = {app}")
    with pytest.raises(SchemaIncompativel):
        RepositorioTarefas(banco)
    with closing(sqlite3.connect(banco)) as c, c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == versao
        assert c.execute("PRAGMA application_id").fetchone()[0] == app


def test_nao_adotar_banco_alheio(banco):
    banco.parent.mkdir()
    with closing(sqlite3.connect(banco)) as c, c:
        c.execute("CREATE TABLE terceiros (valor TEXT)")
        c.execute("INSERT INTO terceiros VALUES ('preservar')")
    with pytest.raises(SchemaIncompativel):
        RepositorioTarefas(banco)
    with closing(sqlite3.connect(banco)) as c, c:
        assert c.execute("SELECT valor FROM terceiros").fetchone()[0] == "preservar"
        assert c.execute("PRAGMA user_version").fetchone()[0] == 0


def test_tarefa_duplicada(repo):
    r = nova(repo)
    with pytest.raises(ConflitoTarefa):
        repo.criar(r.tarefa)
    assert repo.listar() == [r]


def test_nao_insere_tarefa_iniciada(repo):
    tarefa = TarefaDownload.criar(URL, "mp3-320").transicionar(E.PREPARANDO)
    with pytest.raises(ValueError):
        repo.criar(tarefa)
    assert repo.listar() == []


def test_nao_insere_pendente_com_atualizacao(repo):
    t = TarefaDownload.criar(URL, "mp3-320")
    with pytest.raises(ValueError):
        repo.criar(replace(t, atualizado_em=t.criado_em + timedelta(seconds=1)))


def test_nao_encontrada(repo):
    with pytest.raises(TarefaNaoEncontrada):
        repo.obter(uuid4())
    with pytest.raises(TarefaNaoEncontrada):
        repo.transicionar(uuid4(), 0, E.CANCELADO)


def test_listagem_fifo_e_filtro(repo):
    agora = datetime.now(UTC)
    recente = nova(repo, instante=agora)
    antiga = nova(repo, instante=agora - timedelta(seconds=1))
    empate = nova(repo, instante=agora)
    assert repo.listar() == [antiga, recente, empate]
    cancelada = mudar(repo, recente, E.CANCELADO)
    assert repo.listar(estado=E.PENDENTE) == [antiga, empate]
    assert repo.listar(estado=E.CANCELADO) == [cancelada]
    assert repo.assumir_proxima().tarefa.id == antiga.tarefa.id


@pytest.mark.parametrize("formato, extensao", [("mp4-240", ".mp4"), ("mp3-320", ".mp3")])
def test_ciclo_completo_persistido(banco, repo, formato, extensao):
    r = nova(repo, formato=formato)
    identidade = r.tarefa.id
    for i, estado in enumerate((E.PREPARANDO, E.BAIXANDO, E.PROCESSANDO), 1):
        r = mudar(repo, r, estado)
        assert r.versao == i
        assert r == RepositorioTarefas(banco).obter(identidade)
    arquivo = banco.parent / identidade.hex / ("media" + extensao)
    r = mudar(repo, r, E.CONCLUIDO, arquivo=arquivo, tamanho_bytes=12345)
    assert r.versao == 4
    assert r.tarefa.arquivo == arquivo
    assert r.tarefa.tamanho_bytes == 12345
    assert r.tarefa.finalizado_em == r.tarefa.atualizado_em
    assert RepositorioTarefas(banco).obter(identidade) == r
    with pytest.raises(ValueError):
        mudar(repo, r, E.BAIXANDO)
    assert repo.obter(identidade) == r


def test_erro_e_cancelamento_persistidos(banco, repo):
    r = mudar(repo, nova(repo), E.PREPARANDO)
    falha = mudar(repo, r, E.FALHOU, erro="Falha simulada.")
    cancelada = mudar(repo, nova(repo), E.CANCELADO)
    assert cancelada.tarefa.iniciado_em is None
    assert cancelada.tarefa.finalizado_em is not None
    outro = RepositorioTarefas(banco)
    assert outro.obter(falha.tarefa.id) == falha
    assert outro.obter(cancelada.tarefa.id) == cancelada


def test_conflito_revisao_mesmo_timestamp(banco, repo):
    r = nova(repo)
    outra = RepositorioTarefas(banco)
    novo = mudar(repo, r, E.PREPARANDO, instante=r.tarefa.criado_em)
    assert novo.tarefa.atualizado_em == r.tarefa.atualizado_em
    with pytest.raises(ConflitoTarefa):
        mudar(outra, r, E.CANCELADO, instante=r.tarefa.criado_em)
    assert outra.obter(r.tarefa.id) == novo


def test_transicao_invalida_nao_altera_banco(repo):
    r = nova(repo)
    with pytest.raises(ValueError):
        mudar(repo, r, E.CONCLUIDO, arquivo=Path("media.mp4"), tamanho_bytes=10)
    assert repo.obter(r.tarefa.id) == r
    ativa = mudar(repo, r, E.PREPARANDO)
    with pytest.raises(ValueError):
        mudar(repo, ativa, E.FALHOU)
    assert repo.obter(r.tarefa.id) == ativa


def test_rollback_em_falha_sql(banco, repo):
    r = nova(repo)
    with closing(sqlite3.connect(banco)) as c, c:
        c.execute("""CREATE TRIGGER falhar BEFORE UPDATE ON tarefas
                     BEGIN SELECT RAISE(ABORT, 'falha simulada'); END""")
    with pytest.raises(sqlite3.IntegrityError):
        repo.assumir_proxima()
    assert repo.obter(r.tarefa.id) == r
    with closing(sqlite3.connect(banco)) as c, c:
        c.execute("DROP TRIGGER falhar")
    assert repo.assumir_proxima().tarefa.id == r.tarefa.id


def test_ate_tres_tarefas_ativas(repo):
    a, b, c, d = (nova(repo) for _ in range(4))
    ativas = [repo.assumir_proxima() for _ in range(3)]
    assert [r.tarefa.id for r in ativas] == [a.tarefa.id, b.tarefa.id, c.tarefa.id]
    assert repo.assumir_proxima() is None
    with pytest.raises(ConflitoTarefa):
        mudar(repo, d, E.PREPARANDO)
    assert repo.obter(d.tarefa.id) == d
    assert repo.ativa() == ativas[0]
    mudar(repo, ativas[1], E.FALHOU, erro="Falha")
    assert repo.assumir_proxima().tarefa.id == d.tarefa.id
    assert repo.assumir_proxima() is None


def test_proxima_evita_origens_e_deixa_quem_ja_tentou_por_ultimo(repo):
    def criar(url):
        return repo.criar(TarefaDownload.criar(url, "mp4-240")).tarefa.id
    a, b = criar("https://www.youtube.com/watch?v=aaaaaaaaaaa"), criar("https://www.youtube.com/watch?v=bbbbbbbbbbb")
    c = criar("https://x.com/i/status/1234567890")
    youtube, x = "https://www.youtube.com/", "https://x.com/"
    assert repo.ha_pendentes((youtube,)) and not repo.ha_pendentes(("https://www.tiktok.com/",)) and not repo.ha_pendentes(())
    assert repo.assumir_proxima(evitar=(youtube, x)) is None
    assert repo.assumir_proxima(evitar=(youtube,)).tarefa.id == c
    # Só as que já tentaram: primeiro a que tentou menos, mesmo tendo chegado depois.
    assert repo.assumir_proxima(tentativas={a: 2, b: 1}).tarefa.id == b
    d = criar("https://www.youtube.com/watch?v=ddddddddddd")
    assert repo.assumir_proxima(tentativas={a: 2}).tarefa.id == d


def test_fila_vazia(repo):
    assert repo.assumir_proxima() is None
    assert repo.recuperar_interrompidas() == []


def test_reserva_concorrente(banco, repo):
    ids = [nova(repo).tarefa.id for _ in range(5)]
    barreira = Barrier(5)

    def reservar():
        r = RepositorioTarefas(banco)
        barreira.wait(timeout=5)
        return r.assumir_proxima()

    with ThreadPoolExecutor(max_workers=5) as pool:
        resultados = list(pool.map(lambda _: reservar(), range(5)))
    ativos = {r.tarefa.id for r in resultados if r is not None}
    # Cinco pedidos ao mesmo tempo, três vagas: ninguém reserva a mesma nem passa do limite.
    assert ativos == set(ids[:3]) == {r.tarefa.id for r in repo.listar(estado=E.PREPARANDO)}


def test_cancelamento_concorrente_com_reserva(banco, repo):
    r = nova(repo)
    barreira = Barrier(2)

    def reservar():
        outro = RepositorioTarefas(banco)
        barreira.wait(timeout=5)
        return outro.assumir_proxima()

    def cancelar():
        outro = RepositorioTarefas(banco)
        barreira.wait(timeout=5)
        try:
            return mudar(outro, r, E.CANCELADO)
        except ConflitoTarefa:
            return None

    with ThreadPoolExecutor(max_workers=2) as pool:
        f1, f2 = pool.submit(reservar), pool.submit(cancelar)
        a, b = f1.result(), f2.result()
    assert (a is None) != (b is None)
    assert repo.obter(r.tarefa.id) == (a or b)


@pytest.mark.parametrize("estado", [E.PREPARANDO, E.BAIXANDO, E.PROCESSANDO, E.CANCELANDO])
def test_recuperar_estado_ativo_sem_alterar_pendentes(banco, repo, estado):
    a, b, c = nova(repo), nova(repo), nova(repo)
    cancelada = mudar(repo, c, E.CANCELADO)
    ativa = repo.assumir_proxima()
    if estado in (E.BAIXANDO, E.PROCESSANDO, E.CANCELANDO):
        ativa = mudar(repo, ativa, E.BAIXANDO)
    if estado == E.PROCESSANDO:
        ativa = mudar(repo, ativa, E.PROCESSANDO)
    if estado == E.CANCELANDO:
        ativa = mudar(repo, ativa, E.CANCELANDO)

    outro = RepositorioTarefas(banco)
    assert outro.obter(a.tarefa.id) == ativa  # Abrir não recupera implicitamente.
    recuperadas = outro.recuperar_interrompidas()
    assert len(recuperadas) == 1
    r = recuperadas[0]
    assert r.tarefa.id == a.tarefa.id
    assert r.tarefa.estado == E.INTERROMPIDO
    assert r.versao == ativa.versao + 1
    assert r.tarefa.finalizado_em == r.tarefa.atualizado_em
    assert outro.obter(b.tarefa.id) == b
    assert outro.obter(c.tarefa.id) == cancelada
    assert outro.recuperar_interrompidas() == []
    assert outro.assumir_proxima().tarefa.id == b.tarefa.id


def test_reabrir_apos_saida_abrupta(banco, repo):
    r = nova(repo)
    script = """
import os, sys
from pathlib import Path
from mediaflow.repositories.tarefas import RepositorioTarefas
r = RepositorioTarefas(Path(sys.argv[1]))
assert r.assumir_proxima() is not None
os._exit(17)
"""
    p = subprocess.run([sys.executable, "-c", script, str(banco)], timeout=15)
    assert p.returncode == 17
    outro = RepositorioTarefas(banco)
    assert outro.obter(r.tarefa.id).tarefa.estado == E.PREPARANDO
    assert outro.recuperar_interrompidas()[0].tarefa.estado == E.INTERROMPIDO


@pytest.mark.parametrize("versao", [-1, True, 0.5, "0"])
def test_revisao_invalida(repo, versao):
    r = nova(repo)
    with pytest.raises(ValueError):
        repo.transicionar(r.tarefa.id, versao, E.CANCELADO)
    assert repo.obter(r.tarefa.id) == r


def test_secoes_da_fila(repo):
    desde = datetime.now(UTC) - timedelta(seconds=10)

    def falhar(registro):
        return mudar(repo, mudar(repo, registro, E.PREPARANDO), E.FALHOU, erro="Rede.")

    def secoes(**opcoes):
        return repo.secoes_da_fila(**{"concluidas_desde": desde, "limite_fila": 20, "limite_problemas": 20, **opcoes})

    ids = lambda registros: [r.tarefa.id for r in registros]
    falhas = [falhar(repo.criar(TarefaDownload.criar(URL, f"mp4-{q}"))) for q in (240, 360, 480)]
    cancelada = mudar(repo, repo.criar(TarefaDownload.criar(URL, "mp3-320")), E.CANCELADO)
    espera = [repo.criar(TarefaDownload.criar(URL, "mp4-720")) for _ in range(3)]
    ativa = mudar(repo, repo.criar(TarefaDownload.criar(URL, "mp4-1080")), E.PREPARANDO)
    s = secoes(limite_fila=2, limite_problemas=2)
    assert ids(s.andamento) == [ativa.tarefa.id]
    assert ids(s.fila) == ids(espera[:2])
    # Da mais recente à mais antiga, e os totais contam o que não coube.
    assert ids(s.problemas) == [cancelada.tarefa.id, falhas[2].tarefa.id]
    assert s.totais == {"ativas": 1, "pendentes": 3, "fila": 3, "problemas": 4, "repetiveis": 3, "total": 8}
    assert s.grupos == [] and s.itens_grupos == {}
    # As canceladas não entram em "Tentar todos".
    assert repo.problemas_avulsos() == ids(falhas)
    # Limpar até um instante: o que falhou depois fica.
    corte = falhas[1].tarefa.finalizado_em
    assert secoes(problemas_apos=corte).totais["problemas"] == 2
    assert repo.remover_problemas(corte) == 2
    assert ids(secoes().problemas) == [cancelada.tarefa.id, falhas[2].tarefa.id]
    # Falhas recentes: só com o instante pedido, só o que falhou (não as canceladas), mesmo já fora da fila.
    assert secoes().falhas_recentes == []
    assert ids(secoes(falhas_desde=desde).falhas_recentes) == ids(falhas)
    assert secoes(falhas_desde=datetime.now(UTC) + timedelta(hours=1)).falhas_recentes == []
    with pytest.raises(ValueError):
        secoes(limite_fila=0)


def test_falhas_do_mesmo_link_e_remocao_da_fila(repo):
    def falhar(registro):
        return mudar(repo, mudar(repo, registro, E.PREPARANDO), E.FALHOU, erro="Rede.")

    def falhas(registro, desde=None):
        desde = desde or datetime.now(UTC) - timedelta(hours=24)
        return repo.falhas_por_link([repo.obter(registro.tarefa.id)], desde=desde).get(registro.tarefa.id)

    primeira = falhar(repo.criar(TarefaDownload.criar(URL, "mp3-320")))
    assert falhas(primeira) == 1
    segunda = falhar(repo.repetir(primeira.tarefa.id))
    assert falhas(segunda) == 2
    # Outro formato do mesmo link é outro pedido; falhas antigas não contam.
    outro = falhar(repo.criar(TarefaDownload.criar(URL, "mp4-720")))
    assert falhas(outro) == 1
    assert falhas(segunda, desde=datetime.now(UTC) + timedelta(hours=1)) is None
    # Só as sem sucesso saem, e o registro continua existindo.
    pendente = repo.criar(TarefaDownload.criar(URL, "mp4-480"))
    assert repo.remover_da_fila([segunda.tarefa.id, pendente.tarefa.id]) == 1
    assert repo.remover_da_fila([segunda.tarefa.id]) == 0
    fila = {r.tarefa.id for r in repo.paginar(limite=100, arquivado=False).registros}
    assert fila == {outro.tarefa.id, pendente.tarefa.id}
    assert repo.obter(segunda.tarefa.id).tarefa == segunda.tarefa
    with pytest.raises(ConflitoTarefa):
        repo.repetir(segunda.tarefa.id)


@pytest.mark.parametrize("estado", [E.FALHOU, E.CANCELADO, E.INTERROMPIDO])
def test_repetir_cria_tentativa_e_arquiva_original(repo, estado):
    original = repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo="Título", miniatura="https://i.ytimg.com/a.jpg")
    if estado == E.CANCELADO:
        original = mudar(repo, original, E.CANCELADO)
    else:
        original = mudar(repo, original, E.PREPARANDO)
        original = mudar(repo, original, estado, **({"erro": "Este vídeo é privado."} if estado == E.FALHOU else {}))
    nova_tentativa = repo.repetir(original.tarefa.id)
    t = nova_tentativa.tarefa
    assert (t.url, t.formato_id, t.estado) == (original.tarefa.url, "mp3-320", E.PENDENTE)
    assert t.id != original.tarefa.id and t.criado_em >= original.tarefa.atualizado_em
    assert (nova_tentativa.titulo, nova_tentativa.miniatura, nova_tentativa.arquivado) == ("Título", "https://i.ytimg.com/a.jpg", False)
    arquivada = repo.obter(original.tarefa.id)
    # Histórico intacto: somente o indicador de arquivamento muda.
    assert arquivada.arquivado and arquivada.tarefa == original.tarefa and arquivada.versao == original.versao
    with pytest.raises(ConflitoTarefa):
        repo.repetir(original.tarefa.id)
    assert len(repo.listar()) == 2


def test_repetir_recusa_ativa_pendente_e_concluida(repo):
    pendente = nova(repo)
    with pytest.raises(ConflitoTarefa):
        repo.repetir(pendente.tarefa.id)
    ativa = mudar(repo, pendente, E.PREPARANDO)
    with pytest.raises(ConflitoTarefa):
        repo.repetir(ativa.tarefa.id)
    ativa = mudar(repo, ativa, E.BAIXANDO)
    ativa = mudar(repo, ativa, E.PROCESSANDO)
    concluida = mudar(repo, ativa, E.CONCLUIDO, arquivo=Path("/tmp/x.mp4"), tamanho_bytes=1)
    with pytest.raises(ConflitoTarefa):
        repo.repetir(concluida.tarefa.id)
    with pytest.raises(TarefaNaoEncontrada):
        repo.repetir(uuid4())
    assert len(repo.listar()) == 1


def test_repetir_e_atomico(repo, monkeypatch):
    original = mudar(repo, nova(repo), E.CANCELADO)
    def falhar(*args):
        raise sqlite3.OperationalError("falha simulada")
    monkeypatch.setattr(RepositorioTarefas, "_inserir", falhar)
    with pytest.raises(sqlite3.OperationalError):
        repo.repetir(original.tarefa.id)
    monkeypatch.undo()
    assert not repo.obter(original.tarefa.id).arquivado
    assert len(repo.listar()) == 1


def test_repetir_concorrente_cria_uma_tentativa(banco, repo):
    original = mudar(repo, nova(repo), E.CANCELADO)
    barreira = Barrier(4)
    def tentar():
        barreira.wait()
        try:
            return RepositorioTarefas(banco).repetir(original.tarefa.id)
        except ConflitoTarefa:
            return None
    with ThreadPoolExecutor(4) as executor:
        resultados = list(executor.map(lambda _: tentar(), range(4)))
    assert sum(r is not None for r in resultados) == 1
    assert len(repo.listar()) == 2


def _concluir(repo, registro, nome):
    r = mudar(repo, registro, E.PREPARANDO)
    r = mudar(repo, r, E.BAIXANDO)
    r = mudar(repo, r, E.PROCESSANDO)
    return mudar(repo, r, E.CONCLUIDO, arquivo=Path(f"/destino/{r.tarefa.id.hex}/{nome}"), tamanho_bytes=10)


def test_paginar_limita_e_ajusta_pagina(repo):
    base = datetime(2026, 1, 1, tzinfo=UTC)
    ids = [nova(repo, instante=base + timedelta(seconds=i)).tarefa.id for i in range(7)]
    p = repo.paginar(limite=3)
    assert ([r.tarefa.id for r in p.registros], p.total, p.pagina, p.paginas) == (ids[:3], 7, 0, 3)
    assert [r.tarefa.id for r in repo.paginar(limite=3, pagina=2).registros] == ids[6:]
    # Página além do fim cai na última, nunca vazia quando há itens.
    alem = repo.paginar(limite=3, pagina=99)
    assert (alem.pagina, [r.tarefa.id for r in alem.registros]) == (2, ids[6:])
    assert [r.tarefa.id for r in repo.paginar(limite=3, ordem="recentes").registros] == ids[:-4:-1]


def test_paginar_vazio_tem_uma_pagina(repo):
    p = repo.paginar(limite=25)
    assert (p.registros, p.total, p.pagina, p.paginas) == ([], 0, 0, 1)


def test_paginar_filtra_arquivado_estado_e_busca(repo):
    musica = _concluir(repo, repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo="Música Ártica — 東京"), "Musica Artica.mp3")
    video = _concluir(repo, repo.criar(TarefaDownload.criar(URL, "mp4-240"), titulo="Documentário"), "Documentario.mp4")
    pendente = repo.criar(TarefaDownload.criar(URL, "mp4-240"), titulo="Música pendente")
    repo.arquivar_concluidas()
    ids = lambda **f: {r.tarefa.id for r in repo.paginar(limite=100, **f).registros}
    assert ids(arquivado=False) == {pendente.tarefa.id}
    assert ids(estado=E.CONCLUIDO) == {musica.tarefa.id, video.tarefa.id}
    # casefold: caixa e acentos fora do ASCII, como a interface exibe.
    assert ids(estado=E.CONCLUIDO, busca="MÚSICA ÁRTICA") == {musica.tarefa.id}
    assert ids(estado=E.CONCLUIDO, busca="東京") == {musica.tarefa.id}
    # Sem acento e com as palavras fora de ordem; todas precisam aparecer.
    assert ids(estado=E.CONCLUIDO, busca="artica  musica") == {musica.tarefa.id}
    assert ids(estado=E.CONCLUIDO, busca="documentario") == {video.tarefa.id}
    assert ids(estado=E.CONCLUIDO, busca="musica documentario") == set()
    # O endereço só conta quando se busca um pedaço de link.
    assert ids(estado=E.CONCLUIDO, busca="youtube") == set()
    assert ids(estado=E.CONCLUIDO, busca=URL) == {musica.tarefa.id, video.tarefa.id}
    # Nome do arquivo conta; o diretório de destino, não.
    assert ids(estado=E.CONCLUIDO, busca="documentario.mp4") == {video.tarefa.id}
    assert ids(estado=E.CONCLUIDO, busca="destino") == set()
    assert ids(estado=E.CONCLUIDO, busca="mp3-320") == {musica.tarefa.id}
    assert ids(estado=E.CONCLUIDO, busca="   ") == {musica.tarefa.id, video.tarefa.id}
    assert ids(busca="100%_") == set()
    assert repo.existe(arquivado=False, estado=E.CONCLUIDO) is False
    assert repo.existe(arquivado=True, estado=E.CONCLUIDO) is True


@pytest.mark.parametrize("kwargs", [
    {"limite": 0}, {"limite": 101}, {"limite": "25"}, {"limite": 25, "pagina": -1},
    {"limite": 25, "ordem": "criado_em; DROP TABLE tarefas"}, {"limite": 25, "arquivado": 1},
    {"limite": 25, "estado": "concluido"}, {"limite": 25, "busca": 3},
])
def test_paginar_rejeita_parametros(repo, kwargs):
    with pytest.raises(ValueError):
        repo.paginar(**kwargs)


# DDL do schema 4, como gravado pela versão 0.2.0 (commit 5af1908).
_SCHEMA_4 = """
CREATE TABLE tarefas (
    id TEXT PRIMARY KEY NOT NULL, url TEXT NOT NULL, formato_id TEXT NOT NULL,
    estado TEXT NOT NULL CHECK (estado IN ('pendente', 'preparando', 'baixando', 'processando',
        'concluido', 'falhou', 'cancelando', 'cancelado', 'interrompido')),
    criado_em TEXT NOT NULL, atualizado_em TEXT NOT NULL, iniciado_em TEXT, finalizado_em TEXT,
    arquivo TEXT, tamanho_bytes INTEGER, erro TEXT, titulo TEXT, miniatura TEXT,
    arquivado INTEGER NOT NULL DEFAULT 0 CHECK (arquivado IN (0, 1)),
    duracao REAL CHECK (duracao IS NULL OR (typeof(duracao) IN ('real', 'integer') AND duracao >= 0 AND duracao < 1e7)),
    versao INTEGER NOT NULL DEFAULT 0 CHECK (typeof(versao) = 'integer' AND versao >= 0),
    CHECK ((estado = 'concluido' AND arquivo IS NOT NULL AND tamanho_bytes IS NOT NULL AND tamanho_bytes > 0)
        OR (estado <> 'concluido' AND arquivo IS NULL AND tamanho_bytes IS NULL)),
    CHECK ((estado = 'falhou' AND erro IS NOT NULL AND length(trim(erro)) > 0) OR (estado <> 'falhou' AND erro IS NULL))
);
CREATE INDEX tarefas_fila ON tarefas(estado, criado_em);
CREATE UNIQUE INDEX tarefas_uma_ativa ON tarefas((1)) WHERE estado IN ('preparando', 'baixando', 'processando', 'cancelando');
"""


def test_migracao_do_schema_4_preserva_historico(banco):
    banco.parent.mkdir()
    concluida, falha = uuid4(), uuid4()
    with closing(sqlite3.connect(banco)) as c, c:
        c.executescript(_SCHEMA_4)
        c.execute(f"PRAGMA application_id = {APPLICATION_ID}")
        c.execute("PRAGMA user_version = 4")
        c.execute("""INSERT INTO tarefas (id, url, formato_id, estado, criado_em, atualizado_em, iniciado_em, finalizado_em,
                     arquivo, tamanho_bytes, titulo, miniatura, duracao, versao)
                     VALUES (?, 'https://www.youtube.com/watch?v=jNQXAC9IVRw', 'mp4-240', 'concluido',
                     '2026-11-27T10:00:00.000000+00:00', '2026-11-27T10:01:00.000000+00:00',
                     '2026-11-27T10:00:01.000000+00:00', '2026-11-27T10:01:00.000000+00:00',
                     '/dados/downloads/x/Video.mp4', 1234, 'Vídeo antigo', 'https://i.ytimg.com/vi/x/hq.jpg', 19, 4)""",
                  (concluida.hex,))
        c.execute("""INSERT INTO tarefas (id, url, formato_id, estado, criado_em, atualizado_em, iniciado_em,
                     finalizado_em, erro, versao)
                     VALUES (?, 'https://www.youtube.com/watch?v=jNQXAC9IVRw', 'mp3-320', 'falhou',
                     '2026-11-27T11:00:00.000000+00:00', '2026-11-27T11:00:02.000000+00:00',
                     '2026-11-27T11:00:01.000000+00:00', '2026-11-27T11:00:02.000000+00:00', 'Falha antiga.', 2)""",
                  (falha.hex,))

    repo = RepositorioTarefas(banco)

    antiga = repo.obter(concluida)
    assert (antiga.tarefa.estado, antiga.titulo, antiga.duracao, antiga.versao) == (E.CONCLUIDO, "Vídeo antigo", 19, 4)
    assert (antiga.grupo_id, antiga.posicao, antiga.formato_efetivo) == (None, None, None)
    assert (antiga.trecho_inicio, antiga.trecho_fim) == (None, None)
    assert repo.obter(falha).tarefa.erro == "Falha antiga."
    # A tentativa nova de uma tarefa antiga continua sem grupo.
    assert repo.repetir(falha).grupo_id is None
    with closing(sqlite3.connect(banco)) as c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == VERSAO_SCHEMA
    # Reabrir não migra de novo.
    assert RepositorioTarefas(banco).obter(concluida).versao == 4
    # O índice das versões antigas, de uma tarefa por vez, sai na migração.
    nova(repo)
    assert repo.assumir_proxima() is not None and repo.assumir_proxima() is not None


def test_playlist_e_criada_inteira_ou_nao_e_criada(repo):
    from mediaflow.repositories.tarefas import ItemGrupo, RegistroGrupo
    agora = datetime.now(UTC)
    grupo = RegistroGrupo(uuid4(), "youtube", "PLx", "https://www.youtube.com/playlist?list=PLx", "Curso",
                          "Canal", None, 3, "mp4-ate-720", agora)
    itens = [ItemGrupo(TarefaDownload.criar(f"https://www.youtube.com/watch?v=aaaaaaaaaa{n}", "mp4-ate-720", instante=agora),
                       posicao=n, titulo=f"Aula {n}") for n in (1, 2)]
    invalido = ItemGrupo(TarefaDownload.criar("https://www.youtube.com/watch?v=aaaaaaaaaa3", "mp4-ate-720", instante=agora),
                         posicao=0)
    with pytest.raises(ValueError):
        repo.criar_grupo(grupo, [*itens, invalido])
    assert repo.listar() == []

    _, registros = repo.criar_grupo(grupo, itens)
    assert [(r.posicao, r.grupo_id) for r in registros] == [(1, grupo.id), (2, grupo.id)]
    _, contagem = repo.resumir_grupos({grupo.id})[grupo.id]
    assert contagem == {"pendente": 2}

    # Uma nova tentativa substitui a anterior no resumo e mantém grupo e posição.
    primeira = registros[0]
    repo.transicionar(primeira.tarefa.id, primeira.versao, E.CANCELADO)
    nova = repo.repetir(primeira.tarefa.id)
    assert (nova.grupo_id, nova.posicao) == (grupo.id, 1)
    assert repo.resumir_grupos({grupo.id})[grupo.id][1] == {"pendente": 2}
    assert [r.tarefa.id for r in repo.tarefas_do_grupo(grupo.id)] == [nova.tarefa.id, registros[1].tarefa.id]


def test_playlist_com_mil_videos_numa_transacao(repo):
    import time
    from mediaflow.repositories.tarefas import ItemGrupo, RegistroGrupo
    agora = datetime.now(UTC)
    grupo = RegistroGrupo(uuid4(), "youtube", "PLx", "https://www.youtube.com/playlist?list=PLx", "Grande",
                          None, None, 1000, "mp3-320", agora)
    itens = [ItemGrupo(TarefaDownload.criar(f"https://www.youtube.com/watch?v=v{n:010d}", "mp3-320", instante=agora),
                       posicao=n, titulo=f"Vídeo {n}") for n in range(1, 1001)]
    inicio = time.monotonic()
    repo.criar_grupo(grupo, itens)
    duracao = time.monotonic() - inicio
    ordem = [r.posicao for r in repo.tarefas_do_grupo(grupo.id)]
    assert ordem == list(range(1, 1001))
    assert repo.resumir_grupos({grupo.id})[grupo.id][1] == {"pendente": 1000}
    # Na ordem de chegada da fila, a playlist entra inteira e em sequência.
    assert [r.posicao for r in repo.listar()][:3] == [1, 2, 3]
    assert duracao < 10, duracao


def test_playlist_nao_pula_recorte_ou_arquivo_alterado(repo, tmp_path):
    from mediaflow.domain.tarefas import Trecho
    from mediaflow.services.infraestrutura.arquivos import nome_saida
    url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"

    def concluida(trecho=None):
        r = repo.criar(TarefaDownload.criar(url, "mp3-320"), titulo="Mídia", trecho=trecho)
        r = mudar(repo, r, E.PREPARANDO)
        r = mudar(repo, r, E.BAIXANDO)
        r = mudar(repo, r, E.PROCESSANDO)
        arquivo = tmp_path / r.tarefa.id.hex / nome_saida(r.titulo, r.tarefa.formato_id, trecho)
        arquivo.parent.mkdir()
        arquivo.write_bytes(b"0123456789")
        mudar(repo, r, E.CONCLUIDO, arquivo=arquivo, tamanho_bytes=10)
        return arquivo

    concluida(Trecho(0, 10))
    assert repo.concluidas_com_url([url]) == {}
    inteira = concluida()
    assert repo.concluidas_com_url([url]) == {url: [("mp3-320", "mp3-320")]}
    inteira.write_bytes(b"alterado")
    assert repo.concluidas_com_url([url]) == {}

def test_schema_6_para_7_preserva_dados_e_recibo(banco, repo):
    r = nova(repo)
    with closing(sqlite3.connect(banco)) as c, c:
        c.execute("DROP TABLE operacoes")
        c.execute("DROP TRIGGER biblioteca_limpar_tarefa")
        c.execute("DROP VIEW biblioteca_organizacao")
        c.execute("DROP TABLE biblioteca_ajustes")
        c.execute("DROP TABLE biblioteca_grupos")
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 6")
    novo = RepositorioTarefas(banco)
    assert novo.obter(r.tarefa.id) == r
    operacao = Operacao(uuid4(), "download", "resumo")
    criado = novo.criar(TarefaDownload.criar(URL, "mp3-320"), operacao=operacao)
    assert RepositorioTarefas(banco).recibo(operacao).id == criado.tarefa.id
    assert len(novo.listar()) == 2


def test_schema_8_preserva_a_fila_e_a_politica_antiga(banco, repo):
    """O schema 8 é o da 1.1.0. O 9 só marca os formatos que ela não conhece; o 10 traz nome e artista."""
    antigas = [nova(repo, formato=f) for f in ("mp4-ate-1080", "mp4-1080", "mp3-320")]
    with closing(sqlite3.connect(banco)) as c, c:
        tabelas = c.execute("SELECT name, sql FROM sqlite_master ORDER BY name").fetchall()
        for coluna in ("artista", "nome"):
            c.execute(f"ALTER TABLE tarefas DROP COLUMN {coluna}")
        c.execute("PRAGMA user_version = 8")
    novo = RepositorioTarefas(banco)
    assert novo.listar() == antigas
    criada = nova(novo, formato="mp4-max-2160")
    assert novo.obter(criada.tarefa.id).tarefa.formato_id == "mp4-max-2160"
    with closing(sqlite3.connect(banco)) as c:
        assert c.execute("PRAGMA user_version").fetchone()[0] == VERSAO_SCHEMA
        assert c.execute("SELECT name, sql FROM sqlite_master ORDER BY name").fetchall() == tabelas


@pytest.mark.parametrize("formato", ["mp4-ate-720", "mp4-max-720"])
def test_trecho_nao_vale_para_politica_de_playlist(repo, formato):
    from mediaflow.domain.tarefas import Trecho
    with pytest.raises(ValueError, match="Trecho"):
        repo.criar(TarefaDownload.criar(URL, formato), duracao=60, trecho=Trecho(1, 2))


def test_recibo_e_tarefa_atomicos_entre_conexoes(banco, repo):
    operacao = Operacao(uuid4(), "download", "resumo")
    barreira = Barrier(8)
    def criar(_):
        outro = RepositorioTarefas(banco)
        barreira.wait(timeout=10)
        return outro.criar(TarefaDownload.criar(URL, "mp3-320"), operacao=operacao).tarefa.id
    with ThreadPoolExecutor(max_workers=8) as executor:
        ids = set(executor.map(criar, range(8)))
    assert len(ids) == 1
    assert len(repo.listar()) == 1
    assert repo.recibo(operacao).id in ids


def test_falha_no_recibo_reverte_criacao(repo, monkeypatch):
    operacao = Operacao(uuid4(), "download", "resumo")
    def falhar(*args):
        raise sqlite3.OperationalError("falha simulada na gravação")
    with monkeypatch.context() as m:
        m.setattr(repo, "_registrar_recibo", falhar)
        with pytest.raises(sqlite3.OperationalError):
            repo.criar(TarefaDownload.criar(URL, "mp3-320"), operacao=operacao)
    assert repo.listar() == []
    assert repo.recibo(operacao) is None
    repo.criar(TarefaDownload.criar(URL, "mp3-320"), operacao=operacao)
    assert len(repo.listar()) == 1
