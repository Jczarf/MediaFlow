"""Persistência transacional do domínio de tarefas em SQLite."""

import logging
import sqlite3
import unicodedata
from collections.abc import Iterator
from contextlib import contextmanager
from dataclasses import dataclass, replace
from datetime import UTC, datetime
from pathlib import Path
from uuid import UUID

from mediaflow.domain.formatos import EXTENSOES_AUDIO, politica
from mediaflow.domain.tarefas import EstadoTarefa, TarefaDownload, Trecho, trecho_do_registro
from mediaflow.exceptions import MediaFlowError
from mediaflow.repositories.biblioteca import criar_organizacao, chave_do_escopo
from mediaflow.services.infraestrutura.privado import proteger_arquivo
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado

logger = logging.getLogger(__name__)


VERSAO_SCHEMA = 10
# Identificador de aplicação "MFLW", para não migrar bancos de terceiros.
APPLICATION_ID = 0x4D464C57
# Downloads em execução ao mesmo tempo. Quem escolhe o próximo é o supervisor (services/execucao/esperas.py).
LIMITE_ATIVAS = 3
_SQL_ATIVOS = "estado IN ('preparando', 'baixando', 'processando', 'cancelando')"
_SQL_DURACAO = "duracao IS NULL OR (typeof(duracao) IN ('real', 'integer') AND duracao >= 0 AND duracao < 1e7)"
_SQL_SEM_SUCESSO = "estado IN ('falhou', 'cancelado', 'interrompido')"
# Terminais sem sucesso: uma nova tentativa cria outra tarefa.
ESTADOS_REPETIVEIS = frozenset({EstadoTarefa.FALHOU, EstadoTarefa.CANCELADO, EstadoTarefa.INTERROMPIDO})


class ErroRepositorio(MediaFlowError):
    pass


class SchemaIncompativel(ErroRepositorio):
    pass


class TarefaNaoEncontrada(ErroRepositorio):
    pass


class ConflitoTarefa(ErroRepositorio):
    """Identidade duplicada, revisão desatualizada ou execução concorrente."""


class OperacaoRemovida(ErroRepositorio):
    """A operação foi registrada, mas seu resultado já foi excluído."""


@dataclass(frozen=True, slots=True)
class Operacao:
    chave: UUID
    tipo: str
    resumo: str


@dataclass(frozen=True, slots=True)
class Recibo:
    id: UUID | None
    criadas: int
    ignoradas: int = 0


_SQL_OPERACOES = """
    CREATE TABLE operacoes (
        chave TEXT PRIMARY KEY NOT NULL,
        tipo TEXT NOT NULL CHECK (tipo IN ('download', 'playlist')),
        resumo TEXT NOT NULL,
        resultado TEXT,
        criadas INTEGER NOT NULL CHECK (criadas >= 0),
        ignoradas INTEGER NOT NULL CHECK (ignoradas >= 0)
    )
"""


@dataclass(frozen=True, slots=True)
class RegistroTarefa:
    tarefa: TarefaDownload
    versao: int
    titulo: str | None = None
    miniatura: str | None = None
    arquivado: bool = False
    duracao: float | None = None
    # Playlist à qual a tarefa pertence e posição do vídeo nela (1 = primeiro).
    grupo_id: UUID | None = None
    posicao: int | None = None
    # Plano produzido: o mesmo formato_id, ou a qualidade escolhida pela política da playlist.
    formato_efetivo: str | None = None
    # Nome da playlist, preenchido nas listagens paginadas (fila e biblioteca).
    grupo_titulo: str | None = None
    # Trecho pedido, em segundos inteiros; nenhum dos dois é a mídia inteira.
    trecho_inicio: int | None = None
    trecho_fim: int | None = None
    # Nome e artista editados na biblioteca: os dois juntos ou nenhum ("" é sem artista).
    # `titulo` continua o da origem, que dá nome ao arquivo no disco.
    nome: str | None = None
    artista: str | None = None

    @property
    def exibido(self) -> str | None:
        """O nome inteiro numa linha, na ordem de costume: na música, o artista vem antes."""
        if self.nome is None or not self.artista:
            return self.nome or self.titulo
        partes = (self.artista, self.nome) if self.tarefa.formato_id.split("-")[0] in EXTENSOES_AUDIO else (self.nome, self.artista)
        return " - ".join(partes)


@dataclass(frozen=True, slots=True)
class RegistroGrupo:
    """Playlist enfileirada: um agrupamento de tarefas individuais."""
    id: UUID
    origem: str
    id_externo: str
    url: str
    titulo: str
    autor: str | None
    miniatura: str | None
    # Quantidade de vídeos informada pela origem na consulta (não a selecionada).
    total_origem: int | None
    formato_id: str
    criado_em: datetime


@dataclass(frozen=True, slots=True)
class ItemGrupo:
    tarefa: TarefaDownload
    posicao: int
    titulo: str | None = None
    miniatura: str | None = None
    duracao: float | None = None


# Uma tentativa substituída por outra (repetida) não conta no resumo do grupo.
_SQL_TENTATIVA_ATUAL = "NOT (arquivado = 1 AND estado IN ('falhou', 'cancelado', 'interrompido'))"


def _data(valor: str | None) -> datetime | None:
    return datetime.fromisoformat(valor) if valor is not None else None


def _texto(data: datetime | None) -> str | None:
    return data.isoformat(timespec="microseconds") if data is not None else None


def _chave_nome(texto: str | None) -> str:
    """O nome sem acento e sem caixa: "Ábaco" vem antes de "banana" e aparece na busca por "abaco"."""
    if not isinstance(texto, str):
        return ""
    return "".join(c for c in unicodedata.normalize("NFKD", texto) if not unicodedata.combining(c)).casefold()


def _contem(texto: str | None, url: str | None, termo: str) -> bool:
    """
    O texto tem todas as palavras de `termo` (ver `_termo_busca`), em qualquer ordem.
    O endereço só conta para um pedaço de link: "vídeo" não acha todo `/video/` do TikTok.
    """
    chave, endereco = _chave_nome(texto), _chave_nome(url)
    return all(palavra in chave or ("/" in palavra and palavra in endereco) for palavra in termo.split())


def _nome_arquivo(caminho: str | None) -> str:
    return Path(caminho).name if isinstance(caminho, str) else ""


@dataclass(frozen=True, slots=True)
class PaginaTarefas:
    registros: list
    total: int
    pagina: int
    paginas: int


@dataclass(frozen=True, slots=True)
class SecoesFila:
    """A fila em seções; os itens de playlist só vêm das playlists pedidas."""
    andamento: list[RegistroTarefa]
    fila: list[RegistroTarefa]
    problemas: list[RegistroTarefa]
    # Falhas desde `falhas_desde`, inclusive de playlists e já fora da fila, da mais antiga à mais nova.
    falhas_recentes: list[RegistroTarefa]
    grupos: list[UUID]
    itens_grupos: dict[UUID, list[RegistroTarefa]]
    # ativas, pendentes, fila, problemas, repetiveis e total.
    totais: dict[str, int]


LIMITE_SECAO = 1000
LIMITE_PAGINA = 100
# Ordens da biblioteca: chave e sentido, o mesmo para a chave e para o rowid que desempata.
# A listagem e a reprodução contínua usam a mesma definição.
_CHAVES_BIBLIOTECA = {
    "recentes": ("coalesce(finalizado_em, criado_em)", "DESC"),
    # Pelo nome exibido (sem acento e sem caixa) e pelo maior arquivo.
    "nome": ("mf_chave_nome(coalesce(nome, titulo, mf_nome(arquivo)))", "ASC"),
    "tamanho": ("tamanho_bytes", "DESC"),
    # Dentro de uma coleção: a playlist na ordem dela, mesmo baixada em partes, e o resto na ordem em que foi pedido.
    "colecao": (
        "coalesce((SELECT min(i.criado_em) FROM grupos g JOIN grupos i ON i.origem = g.origem AND i.id_externo = g.id_externo"
        " WHERE g.id = tarefas.grupo_id), criado_em) || substr('000000' || coalesce(posicao, 0), -6)", "ASC"),
}
_ORDENS = {
    "fila": "criado_em, rowid",
    **{ordem: f"{chave} {sentido}, rowid {sentido}" for ordem, (chave, sentido) in _CHAVES_BIBLIOTECA.items()},
}
# Tipo de mídia pelo prefixo do formato ("mp4-1080", "mp3-320", "m4a-original").
_TIPOS = {"video": ("mp4",), "audio": EXTENSOES_AUDIO}
_SQL_ESCOPO_BIBLIOTECA = (
    "EXISTS (SELECT 1 FROM biblioteca_organizacao o WHERE o.id = tarefas.id AND o.grupo IS ?)"
)
# Itens por pedido de exclusão ou desarquivamento: o mesmo teto de uma página.
LIMITE_LOTE = 100


def _registro(linha: sqlite3.Row) -> RegistroTarefa:
    return RegistroTarefa(
        tarefa=TarefaDownload(
            id=UUID(linha["id"]),
            url=linha["url"],
            formato_id=linha["formato_id"],
            estado=EstadoTarefa(linha["estado"]),
            criado_em=_data(linha["criado_em"]),
            atualizado_em=_data(linha["atualizado_em"]),
            iniciado_em=_data(linha["iniciado_em"]),
            finalizado_em=_data(linha["finalizado_em"]),
            arquivo=Path(linha["arquivo"]) if linha["arquivo"] is not None else None,
            tamanho_bytes=linha["tamanho_bytes"],
            erro=linha["erro"],
        ),
        versao=linha["versao"],
        titulo=linha["titulo"],
        miniatura=linha["miniatura"],
        arquivado=bool(linha["arquivado"]),
        duracao=linha["duracao"],
        grupo_id=UUID(linha["grupo_id"]) if linha["grupo_id"] is not None else None,
        posicao=linha["posicao"],
        formato_efetivo=linha["formato_efetivo"],
        grupo_titulo=linha["grupo_titulo"] if "grupo_titulo" in linha.keys() else None,
        trecho_inicio=linha["trecho_inicio"],
        trecho_fim=linha["trecho_fim"],
        nome=linha["nome"],
        artista=linha["artista"],
    )


def _grupo(linha: sqlite3.Row) -> RegistroGrupo:
    return RegistroGrupo(
        id=UUID(linha["id"]), origem=linha["origem"], id_externo=linha["id_externo"], url=linha["url"],
        titulo=linha["titulo"], autor=linha["autor"], miniatura=linha["miniatura"],
        total_origem=linha["total_origem"], formato_id=linha["formato_id"], criado_em=_data(linha["criado_em"]),
    )


_SQL_GRUPOS = """
    CREATE TABLE grupos (
        id TEXT PRIMARY KEY NOT NULL,
        origem TEXT NOT NULL,
        id_externo TEXT NOT NULL,
        url TEXT NOT NULL,
        titulo TEXT NOT NULL,
        autor TEXT,
        miniatura TEXT,
        total_origem INTEGER CHECK (total_origem IS NULL OR total_origem >= 0),
        formato_id TEXT NOT NULL,
        criado_em TEXT NOT NULL
    )
"""


class RepositorioTarefas:
    """Banco local em disco; inicialização idempotente, sem recuperação implícita."""

    def __init__(self, caminho: Path):
        self._caminho = Path(caminho).resolve()
        # O chamador define o diretório de dados; não aceitamos um caminho da API.
        self._caminho.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        self._inicializar()
        # O histórico revela o que foi baixado: somente o dono lê o banco.
        # O SQLite cria journal/WAL com as mesmas permissões do banco.
        proteger_arquivo(self._caminho)

    @property
    def caminho(self) -> Path:
        return self._caminho

    @contextmanager
    def _conexao(self, *, escrita: bool = False, instantaneo: bool = False) -> Iterator[sqlite3.Connection]:
        """`instantaneo` agrupa leituras numa transação: contagem e página coerentes."""
        conexao = sqlite3.connect(
            self._caminho, timeout=5.0, autocommit=True,
        )
        try:
            conexao.row_factory = sqlite3.Row
            conexao.create_function("mf_contem", 3, _contem, deterministic=True)
            conexao.create_function("mf_nome", 1, _nome_arquivo, deterministic=True)
            conexao.create_function("mf_chave_nome", 1, _chave_nome, deterministic=True)
            if escrita:
                conexao.execute("BEGIN IMMEDIATE")
            elif instantaneo:
                conexao.execute("BEGIN")
            yield conexao
            if escrita or instantaneo:
                conexao.execute("COMMIT")
        except BaseException:
            if conexao.in_transaction:
                conexao.execute("ROLLBACK")
            raise
        finally:
            conexao.close()

    def _inicializar(self) -> None:
        with self._conexao(escrita=True) as c:
            versao = c.execute("PRAGMA user_version").fetchone()[0]
            app = c.execute("PRAGMA application_id").fetchone()[0]
            if versao == VERSAO_SCHEMA and app == APPLICATION_ID:
                return
            if versao == 1 and app == APPLICATION_ID:
                c.execute("ALTER TABLE tarefas ADD COLUMN titulo TEXT")
                c.execute("ALTER TABLE tarefas ADD COLUMN miniatura TEXT")
                versao = 2
            if versao == 2 and app == APPLICATION_ID:
                c.execute("ALTER TABLE tarefas ADD COLUMN arquivado INTEGER NOT NULL DEFAULT 0 CHECK (arquivado IN (0, 1))")
                versao = 3
            if versao == 3 and app == APPLICATION_ID:
                # Duração da mídia para a apresentação (miniaturas da fila e da biblioteca).
                c.execute(f"ALTER TABLE tarefas ADD COLUMN duracao REAL CHECK ({_SQL_DURACAO})")
                versao = 4
            if versao == 4 and app == APPLICATION_ID:
                # Playlists e formato efetivo. Tarefas antigas ficam sem grupo e
                # sem formato efetivo: o valor não é deduzido.
                c.execute(_SQL_GRUPOS)
                self._colunas_v5(c)
                versao = 5
            if versao == 5 and app == APPLICATION_ID:
                # Trecho escolhido. Tarefas antigas ficam sem trecho (mídia inteira).
                self._colunas_v6(c)
                versao = 6
            if versao == 6 and app == APPLICATION_ID:
                c.execute(_SQL_OPERACOES)
                versao = 7
            if versao == 7 and app == APPLICATION_ID:
                criar_organizacao(c)
                versao = 8
            if versao == 8 and app == APPLICATION_ID:
                # As tabelas não mudam, mas passam a aceitar VP9, AV1 e M4A. Uma versão
                # que não conhece esses formatos falharia ao listar a biblioteca; com o
                # número novo, ela recusa o banco inteiro e o deixa intacto.
                versao = 9
            if versao == 9 and app == APPLICATION_ID:
                self._colunas_v10(c)
                c.execute(f"PRAGMA user_version = {VERSAO_SCHEMA}")
                return
            if versao != 0 or app not in (0, APPLICATION_ID):
                raise SchemaIncompativel("Banco não pertence ao MediaFlow ou schema incompatível.")
            if c.execute(
                "SELECT 1 FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' LIMIT 1"
            ).fetchone() is not None:
                raise SchemaIncompativel("Banco não vazio sem versão reconhecida.")
            c.execute(f"""
                CREATE TABLE tarefas (
                    id TEXT PRIMARY KEY NOT NULL,
                    url TEXT NOT NULL,
                    formato_id TEXT NOT NULL,
                    estado TEXT NOT NULL CHECK (estado IN (
                        'pendente', 'preparando', 'baixando', 'processando',
                        'concluido', 'falhou', 'cancelando', 'cancelado', 'interrompido'
                    )),
                    criado_em TEXT NOT NULL,
                    atualizado_em TEXT NOT NULL,
                    iniciado_em TEXT,
                    finalizado_em TEXT,
                    arquivo TEXT,
                    tamanho_bytes INTEGER,
                    erro TEXT,
                    titulo TEXT,
                    miniatura TEXT,
                    arquivado INTEGER NOT NULL DEFAULT 0 CHECK (arquivado IN (0, 1)),
                    duracao REAL CHECK ({_SQL_DURACAO}),
                    versao INTEGER NOT NULL DEFAULT 0
                        CHECK (typeof(versao) = 'integer' AND versao >= 0),
                    CHECK (
                        (estado = 'concluido' AND arquivo IS NOT NULL
                            AND tamanho_bytes IS NOT NULL AND tamanho_bytes > 0)
                        OR (estado <> 'concluido' AND arquivo IS NULL AND tamanho_bytes IS NULL)
                    ),
                    CHECK (
                        (estado = 'falhou' AND erro IS NOT NULL AND length(trim(erro)) > 0)
                        OR (estado <> 'falhou' AND erro IS NULL)
                    )
                )
            """)
            c.execute("CREATE INDEX tarefas_fila ON tarefas(estado, criado_em)")
            c.execute(_SQL_GRUPOS)
            self._colunas_v5(c)
            self._colunas_v6(c)
            self._colunas_v10(c)
            c.execute(_SQL_OPERACOES)
            criar_organizacao(c)
            c.execute(f"PRAGMA application_id = {APPLICATION_ID}")
            c.execute(f"PRAGMA user_version = {VERSAO_SCHEMA}")

    @staticmethod
    def _colunas_v5(c: sqlite3.Connection) -> None:
        c.execute("ALTER TABLE tarefas ADD COLUMN grupo_id TEXT REFERENCES grupos(id)")
        c.execute("ALTER TABLE tarefas ADD COLUMN posicao INTEGER CHECK (posicao IS NULL OR (typeof(posicao) = 'integer' AND posicao >= 1))")
        c.execute("ALTER TABLE tarefas ADD COLUMN formato_efetivo TEXT")
        c.execute("CREATE INDEX tarefas_grupo ON tarefas(grupo_id, posicao)")

    @staticmethod
    def _colunas_v6(c: sqlite3.Connection) -> None:
        c.execute("ALTER TABLE tarefas ADD COLUMN trecho_inicio INTEGER CHECK (trecho_inicio IS NULL OR "
                  "(typeof(trecho_inicio) = 'integer' AND trecho_inicio >= 0))")
        # Os dois juntos ou nenhum; fim depois do início e até 99:59:59.
        c.execute("ALTER TABLE tarefas ADD COLUMN trecho_fim INTEGER CHECK ("
                  "(trecho_inicio IS NULL AND trecho_fim IS NULL) OR (typeof(trecho_fim) = 'integer' "
                  "AND trecho_inicio IS NOT NULL AND trecho_fim > trecho_inicio AND trecho_fim <= 360000))")

    @staticmethod
    def _colunas_v10(c: sqlite3.Connection) -> None:
        # Até a 1.2.0, um índice único deixava só uma tarefa em execução.
        c.execute("DROP INDEX IF EXISTS tarefas_uma_ativa")
        c.execute("ALTER TABLE tarefas ADD COLUMN nome TEXT CHECK (nome IS NULL OR length(trim(nome)) > 0)")
        c.execute("ALTER TABLE tarefas ADD COLUMN artista TEXT CHECK ((nome IS NULL) = (artista IS NULL))")

    @staticmethod
    def _obter(c: sqlite3.Connection, tarefa_id: UUID) -> RegistroTarefa:
        if not isinstance(tarefa_id, UUID):
            raise ValueError("Identificador inválido.")
        linha = c.execute(
            "SELECT * FROM tarefas WHERE id = ?", (tarefa_id.hex,),
        ).fetchone()
        if linha is None:
            raise TarefaNaoEncontrada("Tarefa não encontrada.")
        return _registro(linha)

    @staticmethod
    def _recibo(c, operacao: Operacao) -> Recibo | None:
        linha = c.execute("SELECT * FROM operacoes WHERE chave = ?", (operacao.chave.hex,)).fetchone()
        if linha is None:
            return None
        if (linha["tipo"], linha["resumo"]) != (operacao.tipo, operacao.resumo):
            raise ConflitoTarefa("Chave de operação já usada com outro pedido.")
        return Recibo(UUID(linha["resultado"]) if linha["resultado"] else None, linha["criadas"], linha["ignoradas"])

    @staticmethod
    def _registrar_recibo(c, operacao: Operacao, recibo: Recibo) -> None:
        c.execute("INSERT INTO operacoes VALUES (?, ?, ?, ?, ?, ?)",
                  (operacao.chave.hex, operacao.tipo, operacao.resumo,
                   recibo.id.hex if recibo.id else None, recibo.criadas, recibo.ignoradas))

    def recibo(self, operacao: Operacao) -> Recibo | None:
        with self._conexao() as c:
            return self._recibo(c, operacao)

    def download_do_recibo(self, recibo: Recibo) -> RegistroTarefa:
        try:
            return self.obter(recibo.id)
        except TarefaNaoEncontrada as erro:
            raise OperacaoRemovida("Esta operação já foi concluída, mas a tarefa foi removida.") from erro

    def criar(self, tarefa: TarefaDownload, *, titulo=None, miniatura=None, duracao=None, trecho=None, operacao: Operacao | None = None) -> RegistroTarefa:
        self._validar_nova(tarefa)
        if titulo is not None and (not isinstance(titulo, str) or not titulo.strip() or len(titulo) > 512):
            raise ValueError("Título inválido.")
        if miniatura is not None and (not isinstance(miniatura, str) or len(miniatura) > 2048):
            raise ValueError("Miniatura inválida.")
        if duracao is not None and (type(duracao) not in (int, float) or not 0 <= duracao < 1e7):
            raise ValueError("Duração inválida.")
        if trecho is not None and (not isinstance(trecho, Trecho) or politica(tarefa.formato_id) is not None):
            raise ValueError("Trecho inválido.")
        with self._conexao(escrita=True) as c:
            if operacao is not None:
                recibo = self._recibo(c, operacao)
                if recibo is not None:
                    try:
                        return self._obter(c, recibo.id)
                    except TarefaNaoEncontrada as erro:
                        raise OperacaoRemovida("Esta operação já foi concluída, mas a tarefa foi removida.") from erro
            registro = self._inserir(c, tarefa, titulo, miniatura, duracao, trecho=trecho)
            if operacao is not None:
                self._registrar_recibo(c, operacao, Recibo(tarefa.id, 1))
            return registro

    @staticmethod
    def _validar_nova(tarefa: TarefaDownload) -> None:
        if not isinstance(tarefa, TarefaDownload) or tarefa.estado != EstadoTarefa.PENDENTE:
            raise ValueError("Somente tarefas novas e pendentes podem ser inseridas.")
        if tarefa.criado_em != tarefa.atualizado_em:
            raise ValueError("Tarefa nova possui atualização anterior à inserção.")

    def _inserir(self, c, tarefa, titulo, miniatura, duracao=None, grupo_id=None, posicao=None, trecho=None) -> RegistroTarefa:
        if c.execute("SELECT 1 FROM tarefas WHERE id = ?", (tarefa.id.hex,)).fetchone():
            raise ConflitoTarefa("Tarefa já cadastrada.")
        c.execute(
            """INSERT INTO tarefas (id, url, formato_id, estado, criado_em, atualizado_em, titulo, miniatura, duracao,
                                    grupo_id, posicao, trecho_inicio, trecho_fim)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (tarefa.id.hex, tarefa.url, tarefa.formato_id, tarefa.estado.value,
             _texto(tarefa.criado_em), _texto(tarefa.atualizado_em), titulo, miniatura,
             float(duracao) if duracao is not None else None,
             grupo_id.hex if grupo_id is not None else None, posicao,
             trecho.inicio if trecho else None, trecho.fim if trecho else None),
        )
        return self._obter(c, tarefa.id)

    def criar_grupo(self, grupo: RegistroGrupo, itens: list[ItemGrupo]) -> tuple[RegistroGrupo, list[RegistroTarefa]]:
        """Grava grupo e tarefas em uma única transação."""
        self._validar_grupo(grupo, itens)
        with self._conexao(escrita=True) as c:
            return self._inserir_grupo(c, grupo, itens)

    def _validar_grupo(self, grupo, itens):
        if not isinstance(grupo, RegistroGrupo) or not itens:
            raise ValueError("Playlist sem itens.")
        for campo, valor, limite in (("título", grupo.titulo, 512), ("endereço", grupo.url, 2048),
                                     ("identificador", grupo.id_externo, 128)):
            if not isinstance(valor, str) or not valor.strip() or len(valor) > limite:
                raise ValueError(f"Playlist com {campo} inválido.")
        if len({item.posicao for item in itens}) != len(itens):
            raise ValueError("Posições duplicadas na playlist.")
        for item in itens:
            self._validar_nova(item.tarefa)
            if type(item.posicao) is not int or item.posicao < 1:
                raise ValueError("Posição inválida.")

    def _inserir_grupo(self, c, grupo, itens):
        c.execute(
            """INSERT INTO grupos (id, origem, id_externo, url, titulo, autor, miniatura, total_origem, formato_id, criado_em)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (grupo.id.hex, grupo.origem, grupo.id_externo, grupo.url, grupo.titulo, grupo.autor, grupo.miniatura,
             grupo.total_origem, grupo.formato_id, _texto(grupo.criado_em)),
        )
        registros = [
            self._inserir(c, i.tarefa, i.titulo, i.miniatura, i.duracao, grupo.id, i.posicao) for i in itens
        ]
        return grupo, registros

    def criar_grupo_com_recibo(self, grupo: RegistroGrupo | None, itens: list[ItemGrupo],
                               ignoradas: int, operacao: Operacao) -> Recibo:
        if itens:
            self._validar_grupo(grupo, itens)
        with self._conexao(escrita=True) as c:
            recibo = self._recibo(c, operacao)
            if recibo is not None:
                return recibo
            if itens:
                self._inserir_grupo(c, grupo, itens)
            recibo = Recibo(grupo.id if itens else None, len(itens), ignoradas)
            self._registrar_recibo(c, operacao, recibo)
            return recibo

    def obter_grupo(self, grupo_id: UUID) -> RegistroGrupo:
        with self._conexao() as c:
            linha = c.execute("SELECT * FROM grupos WHERE id = ?", (grupo_id.hex,)).fetchone()
            if linha is None:
                raise TarefaNaoEncontrada("Playlist não encontrada.")
            return _grupo(linha)

    def tarefas_do_grupo(self, grupo_id: UUID) -> list[RegistroTarefa]:
        """Tentativas atuais da playlist, na ordem dela."""
        with self._conexao() as c:
            linhas = c.execute(
                f"SELECT * FROM tarefas WHERE grupo_id = ? AND {_SQL_TENTATIVA_ATUAL} ORDER BY posicao, criado_em, rowid",
                (grupo_id.hex,),
            )
            return [_registro(linha) for linha in linhas]

    def resumir_grupos(self, ids: set[UUID]) -> dict[UUID, tuple[RegistroGrupo, dict[str, int]]]:
        """Contagem por estado das tentativas atuais de cada playlist."""
        if not ids:
            return {}
        marcadores = ",".join("?" * len(ids))
        hexes = [i.hex for i in ids]
        with self._conexao(instantaneo=True) as c:
            grupos = {UUID(l["id"]): _grupo(l) for l in c.execute(f"SELECT * FROM grupos WHERE id IN ({marcadores})", hexes)}
            contagens = {g: {} for g in grupos}
            for linha in c.execute(
                f"SELECT grupo_id, estado, count(*) AS n FROM tarefas WHERE grupo_id IN ({marcadores})"
                f" AND {_SQL_TENTATIVA_ATUAL} GROUP BY grupo_id, estado", hexes,
            ):
                contagens[UUID(linha["grupo_id"])][linha["estado"]] = linha["n"]
            return {g: (grupos[g], contagens[g]) for g in grupos}

    def do_link(self, url: str) -> list[RegistroTarefa]:
        """Os downloads deste endereço que terminaram ou ainda vão terminar, do mais recente ao mais antigo."""
        with self._conexao() as c:
            return [_registro(linha) for linha in c.execute(
                f"SELECT * FROM tarefas WHERE url = ? AND (estado = 'concluido' OR {_SQL_ATIVOS} OR estado = 'pendente')"
                " ORDER BY coalesce(finalizado_em, criado_em) DESC, rowid DESC LIMIT 50", (url,))]

    def concluidas_com_url(self, urls: list[str]) -> dict[str, list[tuple[str, str]]]:
        """Formatos (pedido, produzido) já baixados para cada endereço: tarefa concluída
        e arquivo ainda no disco (o usuário pode ter apagado o arquivo fora do app)."""
        if not urls:
            return {}
        resultado: dict[str, list[tuple[str, str]]] = {}
        with self._conexao() as c:
            for inicio in range(0, len(urls), 500):
                parte = urls[inicio:inicio + 500]
                for linha in c.execute(
                    f"SELECT * FROM tarefas"
                    f" WHERE estado = 'concluido' AND trecho_inicio IS NULL AND url IN ({','.join('?' * len(parte))})", parte,
                ):
                    registro = _registro(linha)
                    if arquivo_publicado(registro) is not None:
                        resultado.setdefault(linha["url"], []).append(
                            (linha["formato_id"], linha["formato_efetivo"] or linha["formato_id"]))
        return resultado

    def repetir(self, tarefa_id: UUID, *, instante: datetime | None = None) -> RegistroTarefa:
        """Cria uma nova tentativa e arquiva a original na mesma transação.

        A original permanece no histórico, intacta; arquivá-la impede que uma
        segunda solicitação crie tentativas duplicadas.
        """
        with self._conexao(escrita=True) as c:
            original = self._obter(c, tarefa_id)
            if original.tarefa.estado not in ESTADOS_REPETIVEIS or original.arquivado:
                raise ConflitoTarefa("Tarefa não pode ser repetida.")
            nova = TarefaDownload.criar(
                original.tarefa.url, original.tarefa.formato_id,
                instante=max(instante or datetime.now(UTC), original.tarefa.atualizado_em),
            )
            if c.execute(
                "UPDATE tarefas SET arquivado = 1 WHERE id = ? AND versao = ? AND arquivado = 0",
                (tarefa_id.hex, original.versao),
            ).rowcount != 1:
                raise ConflitoTarefa("Revisão da tarefa desatualizada.")
            return self._inserir(c, nova, original.titulo, original.miniatura, original.duracao,
                                 original.grupo_id, original.posicao, trecho_do_registro(original))

    def remover_da_fila(self, ids) -> int:
        """
        Tira da fila as tarefas sem sucesso pedidas. O registro fica: uma pasta de
        trabalho que tenha sobrado só é reconhecida na abertura se a tarefa existir.
        """
        marcas = ",".join("?" * len(ESTADOS_REPETIVEIS))
        with self._conexao(escrita=True) as c:
            return sum(c.execute(
                f"UPDATE tarefas SET arquivado = 1 WHERE id = ? AND arquivado = 0 AND estado IN ({marcas})",
                (i.hex, *(e.value for e in ESTADOS_REPETIVEIS)),
            ).rowcount for i in self._lote(ids))

    def remover_grupo_da_fila(self, grupo_id: UUID) -> int:
        """Arquiva somente itens encerrados de um lote, sem tocar nas mídias."""
        with self._conexao(escrita=True) as c:
            if c.execute(
                f"SELECT 1 FROM tarefas WHERE grupo_id = ? AND arquivado = 0"
                f" AND (estado = 'pendente' OR {_SQL_ATIVOS}) LIMIT 1", (grupo_id.hex,),
            ).fetchone():
                raise ConflitoTarefa("A playlist ainda tem downloads pendentes ou em andamento.")
            return c.execute(
                f"UPDATE tarefas SET arquivado = 1 WHERE grupo_id = ? AND arquivado = 0 AND {_SQL_SEM_SUCESSO}",
                (grupo_id.hex,),
            ).rowcount

    def falhas_por_link(self, registros, *, desde: datetime, conta=lambda erro: True) -> dict[UUID, int]:
        """
        Para cada tarefa com falha, quantas vezes o mesmo pedido (link, formato e
        trecho) falhou até ela, a partir de `desde` e sem sucesso no meio. `conta`
        recebe a mensagem e diz se a falha entra na conta.
        """
        urls = {r.tarefa.url for r in registros if r.tarefa.estado is EstadoTarefa.FALHOU}
        if not urls:
            return {}
        pedidas = {r.tarefa.id for r in registros}
        contagem, resultado = {}, {}
        with self._conexao() as c:
            for linha in c.execute(
                "SELECT id, url, formato_id, trecho_inicio, trecho_fim, estado, erro FROM tarefas"
                f" WHERE url IN ({','.join('?' * len(urls))}) AND estado IN ('falhou', 'concluido') AND finalizado_em >= ?"
                " ORDER BY criado_em, rowid", [*urls, _texto(desde)],
            ):
                pedido = tuple(linha)[1:5]
                if linha["estado"] == "falhou" and not conta(linha["erro"]):
                    continue
                contagem[pedido] = contagem.get(pedido, 0) + 1 if linha["estado"] == "falhou" else 0
                if linha["estado"] == "falhou" and UUID(linha["id"]) in pedidas:
                    resultado[UUID(linha["id"])] = contagem[pedido]
        return resultado

    def arquivar_concluidas(self) -> int:
        return len(self.arquivar_concluidas_ids())

    def arquivar_concluidas_ids(self) -> list[UUID]:
        """Arquiva todas as concluídas da fila e devolve quais foram (para desfazer)."""
        with self._conexao(escrita=True) as c:
            ids = [UUID(linha[0]) for linha in c.execute(
                "SELECT id FROM tarefas WHERE estado = 'concluido' AND arquivado = 0")]
            c.execute("UPDATE tarefas SET arquivado = 1 WHERE estado = 'concluido' AND arquivado = 0")
            return ids

    @staticmethod
    def _lote(ids) -> list[UUID]:
        unicos = list(dict.fromkeys(ids))
        if not all(isinstance(i, UUID) for i in unicos) or len(unicos) > LIMITE_LOTE:
            raise ValueError("Lote de tarefas inválido.")
        return unicos

    def desarquivar_concluidas(self, ids) -> int:
        """Desfaz o arquivamento: as concluídas pedidas voltam para a fila."""
        with self._conexao(escrita=True) as c:
            return sum(c.execute(
                "UPDATE tarefas SET arquivado = 0 WHERE id = ? AND estado = 'concluido' AND arquivado = 1", (i.hex,),
            ).rowcount for i in self._lote(ids))

    def excluir_concluidas(self, ids, *, grupo_biblioteca: str | None = None) -> list[RegistroTarefa]:
        """
        Tira da biblioteca as concluídas pedidas e devolve os registros removidos,
        para quem chama apagar os arquivos depois. Tarefas em outro estado ficam.
        """
        chaves = [tarefa_id.hex for tarefa_id in self._lote(ids)]
        if not chaves:
            return []
        marcas = ",".join("?" for _ in chaves)
        where = f"estado = 'concluido' AND id IN ({marcas})"
        parametros = [*chaves]
        if grupo_biblioteca is not None:
            where += f" AND {_SQL_ESCOPO_BIBLIOTECA}"
            parametros.append(chave_do_escopo(grupo_biblioteca))
        with self._conexao(escrita=True) as c:
            linhas = c.execute(f"SELECT * FROM tarefas WHERE {where}", parametros).fetchall()
            c.executemany("DELETE FROM tarefas WHERE id = ?", [(linha["id"],) for linha in linhas])
            return [_registro(linha) for linha in linhas]

    def arquivar_concluida(self, tarefa_id: UUID) -> None:
        """Retira da fila uma tarefa concluída, preservando o arquivo e o histórico."""
        with self._conexao(escrita=True) as c:
            registro = self._obter(c, tarefa_id)
            if registro.tarefa.estado != EstadoTarefa.CONCLUIDO:
                raise ConflitoTarefa("Apenas downloads concluídos podem ser arquivados.")
            if not registro.arquivado:
                c.execute("UPDATE tarefas SET arquivado = 1 WHERE id = ?", (tarefa_id.hex,))

    def obter(self, tarefa_id: UUID) -> RegistroTarefa:
        with self._conexao() as c:
            return self._obter(c, tarefa_id)

    def listar(self, *, estado: EstadoTarefa | None = None) -> list[RegistroTarefa]:
        if estado is not None and not isinstance(estado, EstadoTarefa):
            raise ValueError("Estado inválido.")
        with self._conexao() as c:
            if estado is None:
                linhas = c.execute("SELECT * FROM tarefas ORDER BY criado_em, rowid")
            else:
                linhas = c.execute(
                    "SELECT * FROM tarefas WHERE estado = ? ORDER BY criado_em, rowid",
                    (estado.value,),
                )
            return [_registro(linha) for linha in linhas]

    @staticmethod
    def _termo_busca(busca: str | None) -> str:
        return " ".join(dict.fromkeys(_chave_nome(busca).split()))

    @staticmethod
    def _filtro(arquivado, estado, busca, prefixos=None, tipo=None):
        condicoes, parametros = [], []
        if tipo is not None:
            if tipo not in _TIPOS:
                raise ValueError("Tipo de mídia inválido.")
            condicoes.append(f"substr(formato_id, 1, 3) IN ({','.join('?' * len(_TIPOS[tipo]))})")
            parametros += _TIPOS[tipo]
        if prefixos:
            condicoes.append("(" + " OR ".join("substr(url, 1, ?) = ?" for _ in prefixos) + ")")
            for prefixo in prefixos:
                parametros += [len(prefixo), prefixo]
        if arquivado is not None:
            if type(arquivado) is not bool:
                raise ValueError("Filtro de arquivamento inválido.")
            condicoes.append("arquivado = ?")
            parametros.append(int(arquivado))
        if estado is not None:
            if not isinstance(estado, EstadoTarefa):
                raise ValueError("Estado inválido.")
            condicoes.append("estado = ?")
            parametros.append(estado.value)
        if busca is not None and not isinstance(busca, str):
            raise ValueError("Busca inválida.")
        termo = RepositorioTarefas._termo_busca(busca)
        if termo:
            condicoes.append(
                "mf_contem(coalesce(nome, '') || char(10) || coalesce(artista, '')"
                " || char(10) || coalesce(titulo, '') || char(10) || mf_nome(arquivo)"
                " || char(10) || formato_id, url, ?)"
            )
            parametros.append(termo)
        return (" WHERE " + " AND ".join(condicoes)) if condicoes else "", parametros

    def paginar(
        self, *, limite: int, pagina: int = 0, arquivado: bool | None = None,
        estado: EstadoTarefa | None = None, busca: str | None = None, ordem: str = "fila",
        prefixos: tuple[str, ...] | None = None, tipo: str | None = None,
        concluidas_desde: datetime | None = None, grupo_biblioteca: str | None = None,
        fora_grupo_biblioteca: str | None = None,
    ) -> PaginaTarefas:
        """
        Página limitada; uma página além do fim é ajustada para a última. Com
        `concluidas_desde`, as concluídas antes desse instante ficam de fora.
        """
        if type(limite) is not int or not 1 <= limite <= LIMITE_PAGINA:
            raise ValueError("Limite de página inválido.")
        if type(pagina) is not int or pagina < 0:
            raise ValueError("Página inválida.")
        if ordem not in _ORDENS:
            raise ValueError("Ordem inválida.")
        where, parametros = self._filtro(arquivado, estado, busca, prefixos, tipo)
        if grupo_biblioteca is not None:
            where += (" AND " if where else " WHERE ") + _SQL_ESCOPO_BIBLIOTECA
            parametros.append(chave_do_escopo(grupo_biblioteca))
        if fora_grupo_biblioteca is not None:
            where += (" AND " if where else " WHERE ") + "id NOT IN (SELECT id FROM biblioteca_organizacao WHERE grupo = ?)"
            parametros.append(fora_grupo_biblioteca)
        if concluidas_desde is not None:
            where += (" AND " if where else " WHERE ") + "(estado <> 'concluido' OR finalizado_em >= ?)"
            parametros = [*parametros, _texto(concluidas_desde)]
        with self._conexao(instantaneo=True) as c:
            total = c.execute(f"SELECT count(*) FROM tarefas{where}", parametros).fetchone()[0]
            paginas = max(1, -(-total // limite))
            pagina = min(pagina, paginas - 1)
            linhas = c.execute(
                "SELECT *, (SELECT titulo FROM grupos WHERE grupos.id = tarefas.grupo_id) AS grupo_titulo"
                f" FROM tarefas{where} ORDER BY {_ORDENS[ordem]} LIMIT ? OFFSET ?",
                [*parametros, limite, pagina * limite],
            )
            return PaginaTarefas([_registro(linha) for linha in linhas], total, pagina, paginas)

    def percorrer_biblioteca(
        self, *, apos: UUID | None, limite: int, grupo: str | None = None, tipo: str | None = None,
    ) -> tuple[list[RegistroTarefa], UUID | None]:
        """Percorre membros por ID estável, inclusive quando páginas anteriores mudam."""
        where = "estado = 'concluido' AND id > ?"
        parametros = [apos.hex if apos else ""]
        if grupo is not None:
            where += f" AND {_SQL_ESCOPO_BIBLIOTECA}"
            parametros.append(chave_do_escopo(grupo))
        if tipo is not None:
            where += f" AND substr(formato_id, 1, 3) IN ({','.join('?' * len(_TIPOS[tipo]))})"
            parametros += _TIPOS[tipo]
        with self._conexao() as c:
            linhas = c.execute(
                f"SELECT * FROM tarefas WHERE {where} ORDER BY id LIMIT ?", [*parametros, limite + 1],
            ).fetchall()
        registros = [_registro(linha) for linha in linhas[:limite]]
        return registros, registros[-1].tarefa.id if len(linhas) > limite else None

    def percorrer_midias(
        self, *, tipo: str, ordem: str, apos: tuple[str | int, int] | None, limite: int, grupo: str | None = None,
        busca: str | None = None, prefixos: tuple[str, ...] | None = None,
    ) -> tuple[list[RegistroTarefa], tuple[str | int, int] | None]:
        """
        Áudios ou vídeos concluídos com os filtros e a ordem da listagem, a partir de uma
        posição (chave da ordem e rowid do último item entregue). A posição não
        depende de o último item continuar existindo.
        """
        if ordem not in _CHAVES_BIBLIOTECA:
            raise ValueError("Ordem inválida.")
        if type(limite) is not int or not 1 <= limite <= LIMITE_PAGINA:
            raise ValueError("Limite de página inválido.")
        chave, sentido = _CHAVES_BIBLIOTECA[ordem]
        where, parametros = self._filtro(None, EstadoTarefa.CONCLUIDO, busca, prefixos, tipo)
        if grupo is not None:
            where += f" AND {_SQL_ESCOPO_BIBLIOTECA}"
            parametros.append(chave_do_escopo(grupo))
        if apos is not None:
            where += f" AND ({chave}, rowid) {'<' if sentido == 'DESC' else '>'} (?, ?)"
            parametros += list(apos)
        with self._conexao() as c:
            linhas = c.execute(
                f"SELECT *, {chave} AS mf_chave, rowid AS mf_linha FROM tarefas{where} ORDER BY {_ORDENS[ordem]} LIMIT ?",
                [*parametros, limite + 1],
            ).fetchall()
        ultima = linhas[limite - 1] if len(linhas) > limite else None
        return [_registro(linha) for linha in linhas[:limite]], (ultima["mf_chave"], ultima["mf_linha"]) if ultima else None

    def secoes_da_fila(
        self, *, concluidas_desde: datetime, limite_fila: int, limite_problemas: int,
        grupos_abertos=(), limite_grupo: int = 50, problemas_apos: datetime | None = None,
        falhas_desde: datetime | None = None,
    ) -> SecoesFila:
        """
        O que está em andamento (e o recém-concluído), o que espera, as playlists
        e as tarefas avulsas sem sucesso, estas da mais recente à mais antiga. Com
        `problemas_apos`, as avulsas encerradas até esse instante ficam de fora.
        """
        for limite in (limite_fila, limite_problemas, limite_grupo):
            if type(limite) is not int or not 1 <= limite <= LIMITE_SECAO:
                raise ValueError("Limite de seção inválido.")
        desde = _texto(concluidas_desde)
        colunas = "SELECT *, (SELECT titulo FROM grupos WHERE grupos.id = tarefas.grupo_id) AS grupo_titulo FROM tarefas"
        recentes = f"({_SQL_ATIVOS} OR (estado = 'concluido' AND finalizado_em >= ?))"
        problema = f"grupo_id IS NULL AND {_SQL_SEM_SUCESSO}"
        p_problema = []
        if problemas_apos is not None:
            problema += " AND finalizado_em > ?"
            p_problema = [_texto(problemas_apos)]
        with self._conexao(instantaneo=True) as c:
            def listar(condicao, parametros, ordem, limite):
                return [_registro(l) for l in c.execute(
                    f"{colunas} WHERE arquivado = 0 AND {condicao} ORDER BY {ordem} LIMIT ?", [*parametros, limite])]

            def contar(condicao, parametros=()):
                return c.execute(f"SELECT count(*) FROM tarefas WHERE arquivado = 0 AND {condicao}", list(parametros)).fetchone()[0]

            grupos = [UUID(l[0]) for l in c.execute(
                "SELECT grupo_id FROM tarefas WHERE arquivado = 0 AND grupo_id IS NOT NULL"
                " AND (estado <> 'concluido' OR finalizado_em >= ?) GROUP BY grupo_id ORDER BY min(rowid)", (desde,))]
            abertos = set(grupos_abertos)
            avulsas, problemas = contar("grupo_id IS NULL AND estado = 'pendente'"), contar(problema, p_problema)
            ativas, pendentes = contar(_SQL_ATIVOS), contar("estado = 'pendente'")
            return SecoesFila(
                andamento=listar(recentes, [desde], "criado_em, rowid", LIMITE_SECAO),
                fila=listar("grupo_id IS NULL AND estado = 'pendente'", [], "criado_em, rowid", limite_fila),
                problemas=listar(problema, p_problema, "finalizado_em DESC, rowid DESC", limite_problemas),
                falhas_recentes=[_registro(l) for l in c.execute(
                    f"{colunas} WHERE estado = 'falhou' AND finalizado_em >= ? ORDER BY finalizado_em, rowid LIMIT 50",
                    (_texto(falhas_desde),))] if falhas_desde is not None else [],
                grupos=grupos,
                itens_grupos={
                    g: listar(f"grupo_id = ? AND (estado = 'pendente' OR {_SQL_SEM_SUCESSO})", [g.hex],
                              "posicao, criado_em, rowid", limite_grupo)
                    for g in grupos if g in abertos
                },
                totais={
                    "ativas": ativas, "pendentes": pendentes, "fila": avulsas, "problemas": problemas,
                    "repetiveis": contar(f"{problema} AND estado <> 'cancelado'", p_problema),
                    "total": contar(recentes, [desde]) + pendentes + problemas
                    + contar(f"grupo_id IS NOT NULL AND {_SQL_SEM_SUCESSO}"),
                },
            )

    def problemas_avulsos(self) -> list[UUID]:
        """Tarefas fora de playlists que falharam ou foram interrompidas (não as canceladas), por ordem de chegada."""
        with self._conexao() as c:
            return [UUID(l[0]) for l in c.execute(
                "SELECT id FROM tarefas WHERE arquivado = 0 AND grupo_id IS NULL"
                " AND estado IN ('falhou', 'interrompido') ORDER BY criado_em, rowid")]

    def remover_problemas(self, ate: datetime) -> int:
        """Tira da fila as avulsas sem sucesso encerradas até `ate`; as posteriores, que ninguém viu, ficam."""
        with self._conexao(escrita=True) as c:
            return c.execute(
                f"UPDATE tarefas SET arquivado = 1 WHERE arquivado = 0 AND grupo_id IS NULL AND {_SQL_SEM_SUCESSO}"
                " AND finalizado_em <= ?", (_texto(ate),)).rowcount

    def finalizadas_recentes(self, limite: int = 10) -> list[RegistroTarefa]:
        """Concluídas e com falha, da mais recente à mais antiga (central de atividade)."""
        if type(limite) is not int or not 1 <= limite <= LIMITE_PAGINA:
            raise ValueError("Limite inválido.")
        with self._conexao() as c:
            linhas = c.execute(
                "SELECT * FROM tarefas WHERE estado IN ('concluido', 'falhou', 'interrompido')"
                " ORDER BY finalizado_em DESC, rowid DESC LIMIT ?", (limite,),
            )
            return [_registro(linha) for linha in linhas]

    def ativa(self) -> RegistroTarefa | None:
        """A primeira tarefa em execução, se houver, por ordem de chegada."""
        with self._conexao() as c:
            linha = c.execute(f"SELECT * FROM tarefas WHERE {_SQL_ATIVOS} ORDER BY criado_em, rowid LIMIT 1").fetchone()
            return _registro(linha) if linha is not None else None

    def revincular(self, vinculos, conferir) -> list[UUID]:
        """
        Troca o caminho de concluídos cujo arquivo foi movido. Cada vínculo é
        (id, versão, caminho antigo, caminho novo, tamanho). A linha só muda se
        continua igual à da prévia e se `conferir(caminho, tamanho)` aceita o
        arquivo dentro da mesma transação. Muda só o caminho (e a revisão).
        """
        alterados = []
        with self._conexao(escrita=True) as c:
            for tarefa_id, versao, antigo, novo, tamanho in vinculos:
                if not conferir(novo, tamanho):
                    continue
                cursor = c.execute(
                    "UPDATE tarefas SET arquivo = ?, versao = versao + 1"
                    " WHERE id = ? AND estado = 'concluido' AND versao = ? AND arquivo = ?",
                    (str(novo), tarefa_id.hex, versao, str(antigo)),
                )
                if cursor.rowcount == 1:
                    alterados.append(tarefa_id)
        return alterados

    def ha_pendentes(self, prefixos: tuple[str, ...]) -> bool:
        """Há tarefa na fila com um destes começos de endereço?"""
        condicao = " OR ".join("substr(url, 1, ?) = ?" for _ in prefixos) or "0"
        with self._conexao() as c:
            return c.execute(f"SELECT EXISTS (SELECT 1 FROM tarefas WHERE estado = 'pendente' AND ({condicao}))",
                             [v for p in prefixos for v in (len(p), p)]).fetchone()[0] == 1

    def existe(self, *, arquivado: bool | None = None, estado: EstadoTarefa | None = None) -> bool:
        where, parametros = self._filtro(arquivado, estado, None)
        with self._conexao() as c:
            return c.execute(f"SELECT EXISTS (SELECT 1 FROM tarefas{where})", parametros).fetchone()[0] == 1

    @staticmethod
    def _atualizar(
        c: sqlite3.Connection, registro: RegistroTarefa, nova: TarefaDownload,
    ) -> RegistroTarefa:
        cursor = c.execute(
            """UPDATE tarefas SET estado = ?, atualizado_em = ?, iniciado_em = ?,
                finalizado_em = ?, arquivo = ?, tamanho_bytes = ?, erro = ?,
                versao = versao + 1 WHERE id = ? AND versao = ?""",
            (nova.estado.value, _texto(nova.atualizado_em), _texto(nova.iniciado_em),
             _texto(nova.finalizado_em), str(nova.arquivo) if nova.arquivo is not None else None,
             nova.tamanho_bytes, nova.erro, nova.id.hex, registro.versao),
        )
        if cursor.rowcount != 1:
            raise ConflitoTarefa("Revisão da tarefa desatualizada.")
        return replace(registro, tarefa=nova, versao=registro.versao + 1)

    def transicionar(
        self,
        tarefa_id: UUID,
        versao_esperada: int,
        proximo: EstadoTarefa,
        *,
        instante: datetime | None = None,
        arquivo: Path | None = None,
        tamanho_bytes: int | None = None,
        erro: str | None = None,
        formato_efetivo: str | None = None,
    ) -> RegistroTarefa:
        if type(versao_esperada) is not int or versao_esperada < 0:
            raise ValueError("Revisão inválida.")
        if formato_efetivo is not None and proximo != EstadoTarefa.CONCLUIDO:
            raise ValueError("Formato efetivo só existe em tarefa concluída.")
        with self._conexao(escrita=True) as c:
            registro = self._obter(c, tarefa_id)
            if registro.versao != versao_esperada:
                raise ConflitoTarefa("Revisão da tarefa desatualizada.")
            nova = registro.tarefa.transicionar(
                proximo, instante=instante, arquivo=arquivo,
                tamanho_bytes=tamanho_bytes, erro=erro,
            )
            if proximo == EstadoTarefa.PREPARANDO and self._ativas(c) >= LIMITE_ATIVAS:
                raise ConflitoTarefa("Já há downloads demais em execução.")
            atualizado = self._atualizar(c, registro, nova)
            if formato_efetivo is not None:
                c.execute("UPDATE tarefas SET formato_efetivo = ? WHERE id = ?", (formato_efetivo, tarefa_id.hex))
                atualizado = replace(atualizado, formato_efetivo=formato_efetivo)
            return atualizado

    @staticmethod
    def _ativas(c: sqlite3.Connection) -> int:
        return c.execute(f"SELECT count(*) FROM tarefas WHERE {_SQL_ATIVOS}").fetchone()[0]

    def assumir_proxima(
        self, *, instante: datetime | None = None, evitar: tuple[str, ...] = (), tentativas: dict[UUID, int] | None = None,
    ) -> RegistroTarefa | None:
        """
        Reserva atomicamente a tarefa pendente mais antiga, se ainda couber mais uma.
        `evitar`: começos de endereço que não podem agora. As que já tentaram ficam
        por último, primeiro as de menos `tentativas`.
        """
        tentativas = {i.hex: n for i, n in (tentativas or {}).items()}
        where = "estado = 'pendente'" + " AND substr(url, 1, ?) <> ?" * len(evitar)
        parametros = [v for prefixo in evitar for v in (len(prefixo), prefixo)]
        marcas = ",".join("?" * len(tentativas))
        with self._conexao(escrita=True) as c:
            if self._ativas(c) >= LIMITE_ATIVAS:
                return None
            linha = c.execute(
                f"SELECT * FROM tarefas WHERE {where} AND id NOT IN ({marcas}) ORDER BY criado_em, rowid LIMIT 1",
                [*parametros, *tentativas],
            ).fetchone()
            if linha is None and tentativas:
                repetidas = c.execute(
                    f"SELECT * FROM tarefas WHERE {where} AND id IN ({marcas}) ORDER BY criado_em, rowid", [*parametros, *tentativas],
                ).fetchall()
                linha = min(repetidas, key=lambda l: tentativas[l["id"]], default=None)
            if linha is None:
                return None
            registro = _registro(linha)
            nova = registro.tarefa.transicionar(EstadoTarefa.PREPARANDO, instante=instante)
            return self._atualizar(c, registro, nova)

    def recuperar_interrompidas(self) -> list[RegistroTarefa]:
        """Somente após comprovar que não existe supervisor/worker anterior ativo.

        Recupera o estado persistido; não mata processos, nem altera arquivos.
        """
        with self._conexao(escrita=True) as c:
            registros = [_registro(linha) for linha in c.execute(
                f"SELECT * FROM tarefas WHERE {_SQL_ATIVOS} ORDER BY criado_em, rowid"
            )]
            recuperadas = []
            agora = datetime.now(UTC)
            for registro in registros:
                nova = registro.tarefa.transicionar(
                    EstadoTarefa.INTERROMPIDO,
                    instante=max(agora, registro.tarefa.atualizado_em),
                )
                recuperadas.append(self._atualizar(c, registro, nova))
            return recuperadas


# Nada é apagado: a lista danificada fica ao lado, com este sufixo.
SUFIXO_ILEGIVEL = ".ilegivel-"
DIAS_AVISO_LISTA = 7


def _danificado(caminho: Path) -> bool:
    if not caminho.exists():
        return False
    try:
        conexao = sqlite3.connect(caminho, timeout=5.0, autocommit=True)
        try:
            return conexao.execute("PRAGMA quick_check(1)").fetchone()[0] != "ok"
        finally:
            conexao.close()
    except sqlite3.DatabaseError as erro:
        # Só o que o SQLite afirma ser dano no conteúdo; banco ocupado ou sem permissão não é dano.
        return erro.sqlite_errorcode & 0xFF in (sqlite3.SQLITE_CORRUPT, sqlite3.SQLITE_NOTADB)


def abrir_repositorio(caminho: Path) -> RepositorioTarefas:
    """Abre a lista; se o arquivo estiver danificado (queda de energia, disco), guarda-o à parte e começa outra."""
    caminho = Path(caminho).resolve()
    if _danificado(caminho):
        sufixo = SUFIXO_ILEGIVEL + datetime.now().strftime("%Y%m%d-%H%M%S")
        for extra in ("", "-journal", "-wal", "-shm"):
            arquivo = Path(str(caminho) + extra)
            if arquivo.exists():
                arquivo.rename(str(caminho) + sufixo + extra)
        logger.error("Lista de downloads danificada; guardada à parte e recomeçada.")
    return RepositorioTarefas(caminho)


def listas_isoladas(caminho: Path) -> list[Path]:
    """Listas danificadas guardadas há pouco tempo, para o aviso na interface."""
    limite = datetime.now().timestamp() - DIAS_AVISO_LISTA * 86400
    return sorted(p for p in caminho.parent.glob(caminho.name + SUFIXO_ILEGIVEL + "*")
                  if p.name.count("-", len(caminho.name)) == 2 and p.stat().st_ctime >= limite)
