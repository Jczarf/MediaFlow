"""Contratos de telemetria do motor, independentes de I/O e do yt-dlp."""

import math
from dataclasses import dataclass
from datetime import datetime, timedelta
from uuid import UUID

from mediaflow.domain.tarefas import EstadoTarefa


def _inteiro_nao_negativo(valor: object) -> bool:
    return type(valor) is int and valor >= 0


def _numero_nao_negativo(valor: object) -> bool:
    if type(valor) not in (int, float):
        return False
    try:
        return math.isfinite(valor) and valor >= 0
    except OverflowError:
        return False


@dataclass(frozen=True, slots=True)
class ProgressoFluxo:
    """Fotografia de um fluxo previsto no plano de transferência."""

    id: str
    bytes_transferidos: int = 0
    bytes_totais: int | None = None
    total_estimado: bool = False
    concluido: bool = False

    def __post_init__(self) -> None:
        if not isinstance(self.id, str) or not self.id.strip():
            raise ValueError("Identificador de fluxo inválido.")
        if not _inteiro_nao_negativo(self.bytes_transferidos):
            raise ValueError("Bytes transferidos inválidos.")
        if self.bytes_totais is not None and (
            not _inteiro_nao_negativo(self.bytes_totais)
            or self.bytes_totais == 0
        ):
            raise ValueError("Total de bytes inválido.")
        if type(self.total_estimado) is not bool or type(self.concluido) is not bool:
            raise ValueError("Indicadores de fluxo inválidos.")
        if self.total_estimado and self.bytes_totais is None:
            raise ValueError("Estimativa exige um total conhecido.")
        if (
            self.bytes_totais is not None
            and not self.total_estimado
            and self.bytes_transferidos > self.bytes_totais
        ):
            raise ValueError("Transferência superior ao total exato.")
        if self.concluido and (
            self.bytes_transferidos == 0
            or self.bytes_totais != self.bytes_transferidos
            or self.total_estimado
        ):
            raise ValueError("Fluxo concluído exige tamanho final exato e positivo.")


@dataclass(frozen=True, slots=True)
class ProgressoTransferencia:
    """Progresso agregado dos fluxos, sem incluir processamento."""

    bytes_transferidos: int
    bytes_totais: int | None
    total_estimado: bool
    fluxos_concluidos: int
    fluxos_total: int
    velocidade_bytes_s: float | None = None

    def __post_init__(self) -> None:
        if not _inteiro_nao_negativo(self.bytes_transferidos):
            raise ValueError("Bytes transferidos inválidos.")
        if (
            not _inteiro_nao_negativo(self.fluxos_total)
            or self.fluxos_total == 0
            or not _inteiro_nao_negativo(self.fluxos_concluidos)
            or self.fluxos_concluidos > self.fluxos_total
        ):
            raise ValueError("Contagem de fluxos inválida.")
        if type(self.total_estimado) is not bool:
            raise ValueError("Indicador de estimativa inválido.")
        if self.bytes_totais is None:
            if self.total_estimado:
                raise ValueError("Estimativa exige um total conhecido.")
        elif (
            not _inteiro_nao_negativo(self.bytes_totais)
            or self.bytes_totais == 0
            or self.bytes_totais < self.bytes_transferidos
        ):
            raise ValueError("Total agregado inválido.")
        if self.velocidade_bytes_s is not None and not _numero_nao_negativo(
            self.velocidade_bytes_s
        ):
            raise ValueError("Velocidade inválida.")
        if self.transferencia_concluida and (
            self.bytes_transferidos == 0
            or self.bytes_totais != self.bytes_transferidos
            or self.total_estimado
            or self.velocidade_bytes_s is not None
        ):
            raise ValueError("Transferência concluída inconsistente.")

    @property
    def transferencia_concluida(self) -> bool:
        return self.fluxos_concluidos == self.fluxos_total

    @property
    def percentual(self) -> float | None:
        if self.transferencia_concluida:
            return 100.0
        if self.bytes_totais is None:
            return None
        # Reservar 100% para a confirmação de todos os fluxos.
        return min(99.9, self.bytes_transferidos / self.bytes_totais * 100)

    @property
    def eta_transferencia_s(self) -> float | None:
        """Estimativa da transferência restante à velocidade atual, não do trabalho todo."""
        if self.transferencia_concluida:
            return 0.0
        if (
            self.bytes_totais is None
            or self.velocidade_bytes_s is None
            or self.velocidade_bytes_s == 0
            or self.bytes_totais <= self.bytes_transferidos
        ):
            return None
        try:
            eta = (self.bytes_totais - self.bytes_transferidos) / self.velocidade_bytes_s
        except OverflowError:
            return None
        return eta if math.isfinite(eta) else None


def agregar_transferencia(
    fluxos: tuple[ProgressoFluxo, ...],
    *,
    velocidade_bytes_s: float | None = None,
) -> ProgressoTransferencia:
    """Agregar todos os fluxos do plano, inclusive os ainda não iniciados.

    A velocidade é uma medição atual da transferência sequencial. Não somamos
    velocidades históricas dos fluxos já concluídos.
    """
    if not isinstance(fluxos, tuple) or not fluxos:
        raise ValueError("Informe todos os fluxos previstos no plano.")
    if not all(isinstance(f, ProgressoFluxo) for f in fluxos):
        raise ValueError("Fluxo inválido.")
    if len({f.id for f in fluxos}) != len(fluxos):
        raise ValueError("Identificador de fluxo duplicado.")
    if velocidade_bytes_s is not None and not _numero_nao_negativo(velocidade_bytes_s):
        raise ValueError("Velocidade inválida.")

    transferidos = sum(f.bytes_transferidos for f in fluxos)
    concluidos = sum(f.concluido for f in fluxos)
    # Uma estimativa já ultrapassada deixa de fornecer um denominador útil.
    totais_conhecidos = all(
        f.bytes_totais is not None and f.bytes_totais >= f.bytes_transferidos
        for f in fluxos
    )
    total = sum(f.bytes_totais for f in fluxos) if totais_conhecidos else None
    estimado = totais_conhecidos and any(f.total_estimado for f in fluxos)

    return ProgressoTransferencia(
        bytes_transferidos=transferidos,
        bytes_totais=total,
        total_estimado=estimado,
        fluxos_concluidos=concluidos,
        fluxos_total=len(fluxos),
        velocidade_bytes_s=None if concluidos == len(fluxos) else velocidade_bytes_s,
    )


@dataclass(frozen=True, slots=True)
class EventoExecucao:
    """Evento não terminal do motor, ordenável pela sequência da execução.

    O supervisor será responsável por aceitar eventos em ordem, controlar
    transições e confirmar resultados terminais.
    """

    tarefa_id: UUID
    sequencia: int
    instante: datetime
    estado: EstadoTarefa
    progresso: ProgressoTransferencia | None = None

    def __post_init__(self) -> None:
        if not isinstance(self.tarefa_id, UUID):
            raise ValueError("Identificador de tarefa inválido.")
        if not _inteiro_nao_negativo(self.sequencia) or self.sequencia == 0:
            raise ValueError("Sequência de evento inválida.")
        if (
            not isinstance(self.instante, datetime)
            or self.instante.utcoffset() != timedelta(0)
        ):
            raise ValueError("Timestamp do evento deve estar em UTC.")
        if not isinstance(self.estado, EstadoTarefa) or self.estado not in (
            EstadoTarefa.PREPARANDO,
            EstadoTarefa.BAIXANDO,
            EstadoTarefa.PROCESSANDO,
        ):
            raise ValueError("Estado não reportável pelo motor.")
        if self.estado == EstadoTarefa.BAIXANDO:
            if not isinstance(self.progresso, ProgressoTransferencia):
                raise ValueError("Evento de transferência exige progresso.")
        elif self.progresso is not None:
            raise ValueError("Progresso de transferência fora da fase de download.")
