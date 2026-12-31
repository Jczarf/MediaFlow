"""Leitura consistente e inserção da biblioteca para backup e restauração.

O banco aberto nunca é copiado como arquivo (nem o WAL): a fotografia sai da
API de backup do SQLite. Só tabelas e colunas conhecidas são lidas e gravadas;
nenhum SQL vem de fora.
"""

import os
import sqlite3
from collections.abc import Callable, Iterator
from contextlib import closing, contextmanager
from pathlib import Path
from typing import TYPE_CHECKING, TypeVar

from mediaflow.services.infraestrutura.privado import proteger_arquivo

if TYPE_CHECKING:
    from mediaflow.repositories.tarefas import RepositorioTarefas

T = TypeVar("T")

COLUNAS_TAREFA = ("id", "url", "formato_id", "formato_efetivo", "titulo", "duracao", "tamanho_bytes", "criado_em",
                  "atualizado_em", "iniciado_em", "finalizado_em", "arquivado", "grupo_id", "posicao",
                  "trecho_inicio", "trecho_fim", "arquivo", "nome", "artista")
COLUNAS_PLAYLIST = ("id", "origem", "id_externo", "url", "titulo", "autor", "total_origem", "formato_id", "criado_em")
_LOTE = 500


class RepositorioBackup:
    def __init__(self, tarefas: "RepositorioTarefas") -> None:
        self._tarefas = tarefas

    @contextmanager
    def instantaneo(self) -> Iterator[sqlite3.Connection]:
        """Cópia em memória do banco aberto, feita pela API de backup do SQLite."""
        with closing(sqlite3.connect(self._tarefas.caminho, timeout=5.0, autocommit=True)) as origem, \
                closing(sqlite3.connect(":memory:", autocommit=True)) as copia:
            origem.backup(copia)
            copia.row_factory = sqlite3.Row
            yield copia

    @staticmethod
    def ler(c: sqlite3.Connection) -> tuple[list[sqlite3.Row], list[sqlite3.Row], list[sqlite3.Row], list[sqlite3.Row]]:
        """Concluídos, playlists, nomes de grupos e ajustes de organização (tabelas, nunca views)."""
        tarefas = c.execute(f"SELECT {', '.join(COLUNAS_TAREFA)} FROM tarefas WHERE estado = 'concluido'"
                            " ORDER BY criado_em, rowid").fetchall()
        playlists = c.execute(f"SELECT {', '.join(COLUNAS_PLAYLIST)} FROM grupos ORDER BY criado_em, id").fetchall()
        grupos = c.execute("SELECT id, titulo FROM biblioteca_grupos ORDER BY id").fetchall()
        ajustes = c.execute("SELECT tarefa_id, grupo FROM biblioteca_ajustes ORDER BY tarefa_id").fetchall()
        return tarefas, playlists, grupos, ajustes

    @staticmethod
    def _por_ids(c: sqlite3.Connection, consulta: str, ids: list[str]) -> list[sqlite3.Row]:
        linhas = []
        for inicio in range(0, len(ids), _LOTE):
            lote = ids[inicio:inicio + _LOTE]
            linhas += c.execute(consulta.format(marcas=",".join("?" * len(lote))), lote).fetchall()
        return linhas

    def tarefas(self, c, ids: list[str]) -> dict[str, sqlite3.Row]:
        return {l["id"]: l for l in self._por_ids(
            c, "SELECT id, url, formato_id, estado, tamanho_bytes, trecho_inicio, trecho_fim, titulo, arquivado,"
               " nome, artista"
               " FROM tarefas WHERE id IN ({marcas})", ids)}

    def organizacao(self, c, ids: list[str]) -> dict[str, str | None]:
        return {l["id"]: l["grupo"] for l in self._por_ids(
            c, "SELECT id, grupo FROM biblioteca_organizacao WHERE id IN ({marcas})", ids)}

    def playlists(self, c, ids: list[str]) -> dict[str, sqlite3.Row]:
        return {l["id"]: l for l in self._por_ids(
            c, "SELECT id, origem, id_externo, formato_id FROM grupos WHERE id IN ({marcas})", ids)}

    def nomes_de_grupos(self, c, ids: list[str]) -> set[str]:
        return {l["id"] for l in self._por_ids(c, "SELECT id FROM biblioteca_grupos WHERE id IN ({marcas})", ids)}

    @staticmethod
    def fila_ativa(c) -> int:
        return c.execute("SELECT count(*) FROM tarefas WHERE estado NOT IN"
                         " ('concluido', 'falhou', 'cancelado', 'interrompido')").fetchone()[0]

    def em_transacao(self, operacao: Callable[[sqlite3.Connection], T]) -> T:
        """`operacao` lê o estado atual e grava na mesma transação BEGIN IMMEDIATE."""
        with self._tarefas._conexao(escrita=True) as c:
            return operacao(c)

    def guardar_copia(self, destino: Path) -> None:
        """
        Fotografia do banco em `destino`, por uma segunda conexão. Chamada com a
        transação de escrita da restauração já aberta: ninguém mais grava, e a
        cópia é exatamente o estado anterior. (A API de backup não pode partir
        da conexão que está na transação: ela esperaria por si mesma.)
        """
        parcial = destino.with_name(destino.name + ".parcial")
        parcial.unlink(missing_ok=True)
        try:
            with closing(sqlite3.connect(self._tarefas.caminho, timeout=5.0, autocommit=True)) as origem, \
                    closing(sqlite3.connect(parcial, autocommit=True)) as copia:
                origem.backup(copia)
                if copia.execute("PRAGMA quick_check(1)").fetchone()[0] != "ok":
                    raise sqlite3.DatabaseError("Cópia da lista anterior não conferiu.")
            proteger_arquivo(parcial)
            # O Windows só sincroniza um arquivo aberto para escrita.
            with open(parcial, "rb+") as arquivo:
                os.fsync(arquivo.fileno())
            os.replace(parcial, destino)
        finally:
            parcial.unlink(missing_ok=True)

    @staticmethod
    def inserir(c, tarefas: list[tuple], playlists: list[tuple], grupos: list[tuple], ajustes: list[tuple]) -> None:
        """Só INSERT em colunas conhecidas; as restrições do schema continuam valendo."""
        c.executemany(f"INSERT INTO grupos ({', '.join(COLUNAS_PLAYLIST)}) VALUES ({', '.join('?' * len(COLUNAS_PLAYLIST))})",
                      playlists)
        c.executemany(f"INSERT INTO tarefas (estado, versao, {', '.join(COLUNAS_TAREFA)})"
                      f" VALUES ('concluido', 0, {', '.join('?' * len(COLUNAS_TAREFA))})", tarefas)
        c.executemany("INSERT INTO biblioteca_grupos (id, titulo) VALUES (?, ?)", grupos)
        c.executemany("INSERT INTO biblioteca_ajustes (tarefa_id, grupo) VALUES (?, ?)", ajustes)

    def conferir(self, ids: list[str]) -> tuple[str, dict[str, sqlite3.Row]]:
        """Depois do commit: integridade do banco e as linhas gravadas."""
        with self._tarefas._conexao() as c:
            integridade = c.execute("PRAGMA quick_check(1)").fetchone()[0]
            linhas = {l["id"]: l for l in self._por_ids(
                c, f"SELECT {', '.join(COLUNAS_TAREFA)} FROM tarefas WHERE estado = 'concluido' AND id IN ({{marcas}})", ids)}
        return integridade, linhas
