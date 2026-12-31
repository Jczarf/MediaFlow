import re

from dataclasses import dataclass, replace
from datetime import datetime, UTC, timedelta
from enum import StrEnum
from math import ceil
from pathlib import Path
from types import MappingProxyType
from uuid import UUID, uuid4

from mediaflow.domain.formatos import formato_valido


class EstadoTarefa(StrEnum):
    PENDENTE = "pendente"
    PREPARANDO = "preparando"
    BAIXANDO = "baixando"
    PROCESSANDO = "processando"
    CONCLUIDO = "concluido"
    FALHOU = "falhou"
    CANCELANDO = "cancelando"
    CANCELADO = "cancelado"
    INTERROMPIDO = "interrompido"


ESTADOS_TERMINAIS = frozenset({
    EstadoTarefa.CONCLUIDO,
    EstadoTarefa.FALHOU,
    EstadoTarefa.CANCELADO,
    EstadoTarefa.INTERROMPIDO,
})

TRANSICOES_PERMITIDAS = MappingProxyType({
    EstadoTarefa.PENDENTE: frozenset({
        EstadoTarefa.PREPARANDO,
        EstadoTarefa.CANCELADO,
    }),

    EstadoTarefa.PREPARANDO: frozenset({
        EstadoTarefa.BAIXANDO,
        # Rede fora, origem limitando a conexão ou disco ocupado pelas outras: volta para a fila.
        EstadoTarefa.PENDENTE,
        EstadoTarefa.FALHOU,
        EstadoTarefa.CANCELANDO,
        EstadoTarefa.INTERROMPIDO,
    }),

    EstadoTarefa.BAIXANDO: frozenset({
        EstadoTarefa.PROCESSANDO,
        EstadoTarefa.PENDENTE,
        EstadoTarefa.FALHOU,
        EstadoTarefa.CANCELANDO,
        EstadoTarefa.INTERROMPIDO,
    }),

    EstadoTarefa.PROCESSANDO: frozenset({
        EstadoTarefa.CONCLUIDO,
        EstadoTarefa.PENDENTE,
        EstadoTarefa.FALHOU,
        EstadoTarefa.CANCELANDO,
        EstadoTarefa.INTERROMPIDO,
    }),

    EstadoTarefa.CANCELANDO: frozenset({
        EstadoTarefa.CANCELADO,
        EstadoTarefa.FALHOU,
        EstadoTarefa.INTERROMPIDO,
    }),

    EstadoTarefa.CONCLUIDO: frozenset(),
    EstadoTarefa.FALHOU: frozenset(),
    EstadoTarefa.CANCELADO: frozenset(),
    EstadoTarefa.INTERROMPIDO: frozenset(),
})


def estado_terminal(estado: EstadoTarefa) -> bool:
    return estado in ESTADOS_TERMINAIS


def pode_transicionar(
    atual: EstadoTarefa,
    proximo: EstadoTarefa,
) -> bool:
    return proximo in TRANSICOES_PERMITIDAS[atual]


@dataclass(frozen=True, slots=True)
class TarefaDownload:
    id: UUID
    url: str
    formato_id: str

    estado: EstadoTarefa

    criado_em: datetime
    atualizado_em: datetime

    iniciado_em: datetime | None = None
    finalizado_em: datetime | None = None

    arquivo: Path | None = None
    tamanho_bytes: int | None = None
    erro: str | None = None

    def __post_init__(self) -> None:
        if not isinstance(self.id, UUID):
            raise ValueError("Identificador inválido.")

        if not isinstance(self.url, str) or not self.url.strip():
            raise ValueError("URL obrigatória.")

        if not formato_valido(self.formato_id):
            raise ValueError("Formato inválido.")

        if not isinstance(self.estado, EstadoTarefa):
            raise ValueError("Estado inválido.")

        self._validar_timestamps()
        self._validar_resultado()

    def _validar_timestamps(self) -> None:
        datas = (
            self.criado_em,
            self.atualizado_em,
            self.iniciado_em,
            self.finalizado_em,
        )

        for data in datas:
            if data is not None and (
                not isinstance(data, datetime)
                or data.utcoffset() != timedelta(0)
            ):
                raise ValueError("Timestamp deve estar em UTC.")

        if self.criado_em is None or self.atualizado_em is None:
            raise ValueError("Timestamps obrigatórios.")

        if self.atualizado_em < self.criado_em:
            raise ValueError("Atualização anterior à criação.")

        if self.iniciado_em is not None and not (
            self.criado_em <= self.iniciado_em <= self.atualizado_em
        ):
            raise ValueError("Início da tarefa inválido.")

        if self.estado == EstadoTarefa.PENDENTE:
            if self.iniciado_em is not None:
                raise ValueError("Tarefa pendente já iniciada.")
        elif self.estado != EstadoTarefa.CANCELADO:
            if self.iniciado_em is None:
                raise ValueError("Início da tarefa obrigatório.")

        if estado_terminal(self.estado):
            if self.finalizado_em != self.atualizado_em:
                raise ValueError("Finalização inválida.")
        elif self.finalizado_em is not None:
            raise ValueError("Tarefa não terminal finalizada.")

    def _validar_resultado(self) -> None:
        if self.estado == EstadoTarefa.CONCLUIDO:
            if not isinstance(self.arquivo, Path):
                raise ValueError("Arquivo resultante obrigatório.")

            if type(self.tamanho_bytes) is not int or self.tamanho_bytes <= 0:
                raise ValueError("Tamanho do arquivo inválido.")

            extensao = self.formato_id.split("-")[0]
            if self.arquivo.suffix.lower() != f".{extensao}":
                raise ValueError("Extensão do arquivo incompatível.")

        elif self.arquivo is not None or self.tamanho_bytes is not None:
            raise ValueError("Somente tarefas concluídas possuem resultado.")

        if self.estado == EstadoTarefa.FALHOU:
            if not isinstance(self.erro, str) or not self.erro.strip():
                raise ValueError("Descrição do erro obrigatória.")
        elif self.erro is not None:
            raise ValueError("Somente tarefas com falha possuem erro.")

    @classmethod
    def criar(
        cls,
        url: str,
        formato_id: str,
        *,
        instante: datetime | None = None,
    ) -> "TarefaDownload":
        agora = datetime.now(UTC) if instante is None else instante

        return cls(
            id=uuid4(),
            url=url,
            formato_id=formato_id,
            estado=EstadoTarefa.PENDENTE,
            criado_em=agora,
            atualizado_em=agora,
        )

    def transicionar(
        self,
        proximo: EstadoTarefa,
        *,
        instante: datetime | None = None,
        arquivo: Path | None = None,
        tamanho_bytes: int | None = None,
        erro: str | None = None,
    ) -> "TarefaDownload":
        if not isinstance(proximo, EstadoTarefa):
            raise ValueError("Estado inválido.")

        if not pode_transicionar(self.estado, proximo):
            raise ValueError(
                f"Transição inválida: {self.estado} -> {proximo}"
            )

        agora = datetime.now(UTC) if instante is None else instante

        if (
            not isinstance(agora, datetime)
            or agora.utcoffset() != timedelta(0)
        ):
            raise ValueError("Timestamp deve estar em UTC.")

        if agora < self.atualizado_em:
            raise ValueError("Transição temporal inválida.")

        iniciado_em = self.iniciado_em
        if proximo == EstadoTarefa.PREPARANDO:
            iniciado_em = agora
        elif proximo == EstadoTarefa.PENDENTE:
            iniciado_em = None

        finalizado_em = agora if estado_terminal(proximo) else None

        return replace(
            self,
            estado=proximo,
            atualizado_em=agora,
            iniciado_em=iniciado_em,
            finalizado_em=finalizado_em,
            arquivo=arquivo,
            tamanho_bytes=tamanho_bytes,
            erro=erro,
        )


# Até 99:59:59, o máximo que os campos aceitam.
LIMITE_TRECHO_S = 360_000
# Nome e artista editados na biblioteca, em caracteres: o mesmo teto do título da origem.
LIMITE_NOME = 512


@dataclass(frozen=True)
class Trecho:
    inicio: int
    fim: int

    def __post_init__(self):
        if (type(self.inicio) is not int or type(self.fim) is not int
                or not 0 <= self.inicio < self.fim <= LIMITE_TRECHO_S):
            raise ValueError("Trecho inválido.")

    @property
    def duracao(self) -> int:
        return self.fim - self.inicio

    @property
    def argumento(self) -> str:
        """Forma usada na linha de comando do worker: "150-540"."""
        return f"{self.inicio}-{self.fim}"

    @classmethod
    def do_argumento(cls, valor: str) -> "Trecho | None":
        if valor == "-":
            return None
        partes = re.fullmatch(r"([0-9]{1,6})-([0-9]{1,6})", valor)
        if partes is None:
            raise ValueError("Trecho inválido.")
        return cls(int(partes[1]), int(partes[2]))

    def sufixo(self) -> str:
        """"(2m30s–9m00s)": sem ":", proibido em nomes de arquivo no Windows."""
        return f"({_tempo_no_nome(self.inicio)}–{_tempo_no_nome(self.fim)})"

    def cobre_tudo(self, duracao: float) -> bool:
        return self.inicio == 0 and self.fim >= ceil(duracao)


def _tempo_no_nome(segundos: int) -> str:
    h, resto = divmod(segundos, 3600)
    m, s = divmod(resto, 60)
    return f"{h}h{m:02d}m{s:02d}s" if h else f"{segundos // 60}m{s:02d}s"


def trecho_do_registro(registro) -> Trecho | None:
    inicio, fim = getattr(registro, "trecho_inicio", None), getattr(registro, "trecho_fim", None)
    return Trecho(inicio, fim) if inicio is not None and fim is not None else None
