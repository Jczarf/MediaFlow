from pathlib import Path
from datetime import datetime, timezone
from uuid import uuid4, UUID
import hashlib, json, sqlite3, sys

# Execute apenas em ambiente descartável; dados sintéticos em pasta exclusiva.
acao, versao, pasta = sys.argv[1:]
p = Path(pasta)
if acao == "criar":
    p.mkdir(exist_ok=False)
if acao != "preservar":
    from mediaflow import __version__
    from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
    from mediaflow.repositories.tarefas import (
        RegistroGrupo,
        ItemGrupo,
        RepositorioTarefas,
    )

    assert __version__ == versao

b = p / "tarefas.sqlite3"
recibo = p / "recibo.json"


def schema():
    with sqlite3.connect(b) as c:
        assert c.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
        return c.execute("PRAGMA user_version").fetchone()[0]


def sha(f):
    return hashlib.sha256(f.read_bytes()).hexdigest()


def conferir():
    r = json.loads(recibo.read_text())
    for item in r["itens"]:
        assert sha(Path(item["arquivo"])) == item["sha"]
    return r


if acao == "criar":
    repo = RepositorioTarefas(b)
    grupo = RegistroGrupo(
        uuid4(),
        "youtube",
        "PLteste",
        "https://www.youtube.com/playlist?list=PLteste",
        "Música",
        None,
        None,
        2,
        "mp3-320",
        datetime.now(timezone.utc),
    )
    tarefas = [
        TarefaDownload.criar("https://www.youtube.com/watch?v=" + i, "mp3-320")
        for i in ["abcdefghijk", "bbbbbbbbbb2", "cccccccccc3"]
    ]
    _, registros = repo.criar_grupo(
        grupo, [ItemGrupo(t, i + 1, "Faixa") for i, t in enumerate(tarefas[:2])]
    )
    registros = list(registros) + [repo.criar(tarefas[2])]
    itens = []
    for reg in registros:
        for e in (E.PREPARANDO, E.BAIXANDO, E.PROCESSANDO):
            reg = repo.transicionar(reg.tarefa.id, reg.versao, e)
        f = p / "downloads" / reg.tarefa.id.hex / "media.mp3"
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_bytes(b"media-sintetica-" + reg.tarefa.id.bytes)
        repo.transicionar(
            reg.tarefa.id,
            reg.versao,
            E.CONCLUIDO,
            arquivo=f,
            tamanho_bytes=f.stat().st_size,
        )
        itens.append(dict(id=str(reg.tarefa.id), arquivo=str(f), sha=sha(f)))
    recibo.write_text(
        json.dumps(dict(schema=schema(), grupo=grupo.id.hex, itens=itens))
    )
    print("Dados anteriores:", schema(), "3 arquivos, playlist com 2 e avulso com 1")
elif acao == "migrar":
    r = conferir()
    repo = RepositorioTarefas(b)
    assert schema() >= r["schema"]
    r["schema_novo"] = schema()
    if versao == "1.0.0" and r["schema"] == 6:
        assert r["schema_novo"] == 8
    ids = [UUID(i["id"]) for i in r["itens"]]
    assert {x.tarefa.id for x in repo.listar(estado=E.CONCLUIDO)} == set(ids)
    from mediaflow.repositories.biblioteca import RepositorioBiblioteca

    org = RepositorioBiblioteca(repo)
    g = "playlist:" + r["grupo"]
    assert repo.paginar(limite=10, grupo_biblioteca=g).total == 2
    assert repo.paginar(limite=10, grupo_biblioteca="avulsos").total == 1
    c = org.organizar([ids[0], ids[2]], titulo="Brega")
    assert repo.paginar(limite=10, grupo_biblioteca=c).total == 2
    assert repo.paginar(limite=10, grupo_biblioteca=g).total == 1
    r["colecao"] = c
    recibo.write_text(json.dumps(r))
    print(
        "Migração",
        r["schema"],
        "->",
        r["schema_novo"],
        "; IDs preservados; coleção manual criada.",
    )
elif acao == "reabrir":
    r = conferir()
    repo = RepositorioTarefas(b)
    assert schema() == r["schema_novo"]
    assert repo.paginar(limite=10, grupo_biblioteca=r["colecao"]).total == 2
    assert len(repo.listar(estado=E.CONCLUIDO)) == 3
    print("Reabertura: coleção persistida e 3 arquivos intactos.")

elif acao == "preservar":
    r = conferir()
    assert schema() == r["schema_novo"]
    assert len(r["itens"]) == 3
    print("POS_REMOCAO_SHA256_SQLITE_OK")
else:
    raise ValueError("Etapa desconhecida.")
