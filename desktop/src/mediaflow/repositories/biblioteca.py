"""Organização visual dos arquivos publicados, independente da fila."""

import sqlite3
from dataclasses import dataclass
from typing import TYPE_CHECKING
from uuid import UUID, uuid4

if TYPE_CHECKING:
    from mediaflow.repositories.tarefas import RepositorioTarefas

AVULSOS = "avulsos"
CAPAS_POR_GRUPO = 4
_ORDENS_GRUPOS = {
    "recentes": "recente DESC, id",
    "nome": "mf_chave_nome(titulo), id",
    "tamanho": "tamanho DESC, id",
}


@dataclass(frozen=True, slots=True)
class GrupoBiblioteca:
    id: str
    titulo: str
    tipo: str
    total: int
    audios: int
    videos: int
    # Itens mais recentes que têm capa, sem repetir imagem.
    capas: tuple[UUID, ...] = ()
    segundos: int = 0


class GrupoBibliotecaInexistente(Exception):
    pass


class SelecaoBibliotecaDesatualizada(Exception):
    pass


def criar_organizacao(c: sqlite3.Connection) -> None:
    """Executada dentro da transação de migração do repositório de tarefas."""
    c.execute("""
        CREATE TABLE biblioteca_grupos (
            id TEXT PRIMARY KEY NOT NULL,
            titulo TEXT NOT NULL CHECK (length(trim(titulo)) > 0)
        )
    """)
    c.execute("""
        CREATE TABLE biblioteca_ajustes (
            tarefa_id TEXT PRIMARY KEY NOT NULL,
            grupo TEXT
        )
    """)
    c.execute("CREATE INDEX biblioteca_ajustes_grupo ON biblioteca_ajustes(grupo)")
    # Uma linha com grupo nulo suprime o vínculo automático. Sem linha, vale a
    # identidade do lote original de download.
    c.execute("""
        CREATE VIEW biblioteca_organizacao AS
        SELECT t.id,
            CASE WHEN a.tarefa_id IS NOT NULL THEN a.grupo
                 WHEN g.id IS NOT NULL THEN 'playlist:' || g.id
            END AS grupo,
            g.titulo AS titulo_origem
        FROM tarefas t
        LEFT JOIN biblioteca_ajustes a ON a.tarefa_id = t.id
        LEFT JOIN grupos g ON g.id = t.grupo_id
        WHERE t.estado = 'concluido'
    """)
    c.execute("""
        CREATE TRIGGER biblioteca_limpar_tarefa AFTER DELETE ON tarefas
        BEGIN
            DELETE FROM biblioteca_grupos
                WHERE id LIKE 'colecao:%'
                AND id = (SELECT grupo FROM biblioteca_ajustes WHERE tarefa_id = OLD.id)
                AND NOT EXISTS (
                    SELECT 1 FROM biblioteca_ajustes WHERE grupo = biblioteca_grupos.id AND tarefa_id <> OLD.id
                );
            DELETE FROM biblioteca_ajustes WHERE tarefa_id = OLD.id;
        END
    """)


def chave_do_escopo(grupo: str) -> str | None:
    """O escopo dos avulsos é o grupo visual nulo."""
    return None if grupo == AVULSOS else grupo


class RepositorioBiblioteca:
    def __init__(self, tarefas: RepositorioTarefas) -> None:
        self._tarefas = tarefas

    @staticmethod
    def _grupo(c: sqlite3.Connection, grupo: str) -> str:
        linha = c.execute("""
            SELECT coalesce(max(g.titulo), min(o.titulo_origem)) AS titulo
            FROM biblioteca_organizacao o LEFT JOIN biblioteca_grupos g ON g.id = o.grupo
            WHERE o.grupo = ? GROUP BY o.grupo
        """, (grupo,)).fetchone()
        if linha is None:
            raise GrupoBibliotecaInexistente("Grupo da biblioteca não encontrado.")
        return linha["titulo"]

    def grupos(
        self, *, busca: str, prefixos: tuple[str, ...] | None, tipo: str | None, pagina: int, limite: int,
        ordem: str,
    ) -> tuple[list[GrupoBiblioteca], int]:
        where, args = self._tarefas._filtro(None, None, None, prefixos, tipo)
        termo = self._tarefas._termo_busca(busca)
        # A contagem do cartão é do grupo inteiro. Os filtros decidem se ele aparece.
        where_midia, args_midia = self._tarefas._filtro(None, None, busca)
        filtro_midia = f"t.id IN (SELECT id FROM tarefas{where_midia})" if where_midia else "1"
        filtro = f"t.id IN (SELECT id FROM tarefas{where})" if where else "1"
        consulta = f"""
            WITH grupos_visiveis AS (
                SELECT o.grupo AS id, coalesce(max(g.titulo), min(o.titulo_origem)) AS titulo,
                    count(*) AS total, sum(tamanho_bytes) AS tamanho,
                    sum(CASE WHEN t.formato_id LIKE 'mp4-%' THEN 0 ELSE 1 END) AS audios,
                    sum(CASE WHEN t.formato_id LIKE 'mp4-%' THEN 1 ELSE 0 END) AS videos,
                    CAST(coalesce(sum(coalesce(t.trecho_fim - t.trecho_inicio, t.duracao)), 0) AS INTEGER) AS segundos,
                    max(coalesce(finalizado_em, criado_em)) AS recente,
                    max(CASE WHEN ({filtro}) AND ({filtro_midia}) THEN 1 ELSE 0 END) AS corresponde,
                    max(CASE WHEN ({filtro}) THEN 1 ELSE 0 END) AS tipo_origem
                FROM biblioteca_organizacao o
                JOIN tarefas t ON t.id = o.id
                LEFT JOIN biblioteca_grupos g ON g.id = o.grupo
                WHERE o.grupo IS NOT NULL GROUP BY o.grupo
            )
            SELECT id, titulo, total, audios, videos, segundos, recente, tamanho FROM grupos_visiveis
            WHERE corresponde OR (tipo_origem AND mf_contem(titulo, NULL, ?))
        """
        parametros = [*args, *args_midia, *args, termo]
        with self._tarefas._conexao(instantaneo=True) as c:
            total = c.execute(f"SELECT count(*) FROM ({consulta})", parametros).fetchone()[0]
            linhas = c.execute(
                consulta + f" ORDER BY {_ORDENS_GRUPOS[ordem]} LIMIT ? OFFSET ?",
                [*parametros, limite, pagina * limite],
            )
            itens = [GrupoBiblioteca(l["id"], l["titulo"],
                                    "playlist" if l["id"].startswith("playlist:") else "colecao", l["total"], l["audios"], l["videos"],
                                    self._capas(c, l["id"]), l["segundos"])
                     for l in linhas.fetchall()]
            return itens, total

    @staticmethod
    def _capas(c: sqlite3.Connection, grupo: str) -> tuple[UUID, ...]:
        linhas = c.execute("""
            SELECT t.id, max(coalesce(t.finalizado_em, t.criado_em)) AS recente
            FROM biblioteca_organizacao o JOIN tarefas t ON t.id = o.id
            WHERE o.grupo = ? AND t.miniatura IS NOT NULL
            GROUP BY t.miniatura ORDER BY recente DESC, t.id LIMIT ?
        """, (grupo, CAPAS_POR_GRUPO))
        return tuple(UUID(l["id"]) for l in linhas)

    def origens(self, prefixos: dict[str, tuple[str, ...]]) -> list[str]:
        """Origens que têm ao menos um arquivo na biblioteca, na ordem recebida."""
        with self._tarefas._conexao() as c:
            return [origem for origem, enderecos in prefixos.items() if any(
                c.execute("SELECT 1 FROM tarefas WHERE estado = 'concluido' AND substr(url, 1, ?) = ? LIMIT 1", (len(e), e)).fetchone()
                for e in enderecos
            )]

    def composicao(self, grupo: str | None = None, prefixos: tuple[str, ...] | None = None) -> dict[str, int | str | None]:
        where = "t.estado = 'concluido'"
        args = []
        if grupo is not None:
            where += " AND o.grupo = ?"
            args.append(grupo)
        if prefixos:
            where += " AND (" + " OR ".join("substr(t.url, 1, ?) = ?" for _ in prefixos) + ")"
            for prefixo in prefixos:
                args += [len(prefixo), prefixo]
        with self._tarefas._conexao() as c:
            linha = c.execute(f"""
                SELECT count(*) AS total,
                    count(CASE WHEN t.formato_id NOT LIKE 'mp4-%' THEN 1 END) AS audios,
                    count(CASE WHEN t.formato_id LIKE 'mp4-%' THEN 1 END) AS videos,
                    coalesce(sum(t.tamanho_bytes), 0) AS bytes,
                    CAST(coalesce(sum(CASE WHEN t.formato_id NOT LIKE 'mp4-%'
                        THEN coalesce(t.trecho_fim - t.trecho_inicio, t.duracao) END), 0) AS INTEGER) AS segundos_audio,
                    CAST(coalesce(sum(coalesce(t.trecho_fim - t.trecho_inicio, t.duracao)), 0) AS INTEGER) AS segundos,
                    coalesce(max(g.titulo), min(o.titulo_origem)) AS titulo
                FROM tarefas t JOIN biblioteca_organizacao o ON o.id = t.id
                LEFT JOIN biblioteca_grupos g ON g.id = o.grupo
                WHERE {where}
            """, args).fetchone()
            resultado = dict(linha)
            if grupo is None:
                resultado.pop("titulo")
            return resultado

    @staticmethod
    def _nomear(c: sqlite3.Connection, grupo: str, titulo: str) -> None:
        c.execute("""
            INSERT INTO biblioteca_grupos(id, titulo) VALUES (?, ?)
            ON CONFLICT(id) DO UPDATE SET titulo = excluded.titulo
        """, (grupo, titulo))

    def renomear(self, grupo: str, titulo: str) -> None:
        with self._tarefas._conexao(escrita=True) as c:
            self._grupo(c, grupo)
            self._nomear(c, grupo, titulo)

    def editar_nomes(self, nomes: dict[UUID, tuple[str, str] | None]) -> None:
        """Grava nome e artista de cada arquivo; None volta ao nome da origem. Ou todos mudam, ou nenhum."""
        with self._tarefas._conexao(escrita=True) as c:
            for id_, par in nomes.items():
                nome, artista = par or (None, None)
                if c.execute(
                    "UPDATE tarefas SET nome = ?, artista = ? WHERE id = ? AND estado = 'concluido'",
                    (nome, artista, id_.hex),
                ).rowcount != 1:
                    raise SelecaoBibliotecaDesatualizada("A seleção mudou. Atualize a biblioteca e tente novamente.")

    def organizar(
        self, ids: list[UUID], *, destino: str | None = None, titulo: str | None = None,
        origem: str | None = None,
    ) -> str | None:
        """Valida a seleção inteira antes de alterar o pertencimento."""
        unicos = list(dict.fromkeys(ids))
        if not 1 <= len(unicos) <= 1000 or not all(isinstance(i, UUID) for i in unicos):
            raise SelecaoBibliotecaDesatualizada("Selecione entre 1 e 1000 arquivos.")
        chaves = [id_.hex for id_ in unicos]
        marcas = ",".join("?" for _ in chaves)
        with self._tarefas._conexao(escrita=True) as c:
            if origem is not None:
                self._grupo(c, origem)
            linhas = c.execute(
                f"SELECT id, grupo FROM biblioteca_organizacao WHERE id IN ({marcas})", chaves,
            ).fetchall()
            if len(linhas) != len(chaves) or (origem is not None and any(l["grupo"] != origem for l in linhas)):
                raise SelecaoBibliotecaDesatualizada("A seleção mudou. Atualize a biblioteca e tente novamente.")
            if titulo is not None:
                destino = f"colecao:{uuid4().hex}"
                self._nomear(c, destino, titulo)
            elif destino is not None:
                nome = self._grupo(c, destino)
                # Guarda o nome se o grupo automático vier a ter apenas membros sobrepostos.
                c.execute("INSERT OR IGNORE INTO biblioteca_grupos(id, titulo) VALUES (?, ?)", (destino, nome))
            c.executemany("""
                INSERT INTO biblioteca_ajustes(tarefa_id, grupo) VALUES (?, ?)
                ON CONFLICT(tarefa_id) DO UPDATE SET grupo = excluded.grupo
            """, [(chave, destino) for chave in chaves])
            self._limpar_colecoes(c)
            return destino

    def desagrupar(self, grupo: str) -> None:
        with self._tarefas._conexao(escrita=True) as c:
            self._grupo(c, grupo)
            c.execute("""
                INSERT INTO biblioteca_ajustes(tarefa_id, grupo)
                SELECT id, NULL FROM biblioteca_organizacao WHERE grupo = ?
                ON CONFLICT(tarefa_id) DO UPDATE SET grupo = NULL
            """, (grupo,))
            if grupo.startswith("playlist:"):
                c.execute("""
                    INSERT INTO biblioteca_ajustes(tarefa_id, grupo)
                    SELECT id, NULL FROM tarefas WHERE grupo_id = ?
                    AND id NOT IN (SELECT tarefa_id FROM biblioteca_ajustes)
                """, (grupo.removeprefix("playlist:"),))
            self._limpar_colecoes(c)

    @staticmethod
    def _limpar_colecoes(c: sqlite3.Connection) -> None:
        c.execute("""
            DELETE FROM biblioteca_grupos WHERE id LIKE 'colecao:%'
            AND NOT EXISTS (SELECT 1 FROM biblioteca_ajustes WHERE grupo = biblioteca_grupos.id)
        """)
