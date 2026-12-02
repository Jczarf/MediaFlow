"""Adaptação dos hooks do yt-dlp para eventos do domínio."""

import math
from collections.abc import Callable
from datetime import UTC, datetime
from uuid import UUID

from mediaflow.domain.eventos import (
    EventoExecucao,
    ProgressoFluxo,
    agregar_transferencia,
)
from mediaflow.domain.tarefas import EstadoTarefa


def _bytes(valor: object, *, positivo: bool = False) -> int | None:
    if type(valor) is int and valor >= (1 if positivo else 0):
        return valor
    return None


def _velocidade(valor: object) -> float | None:
    if type(valor) not in (int, float):
        return None
    try:
        if math.isfinite(valor) and valor >= 0:
            return float(valor)
    except OverflowError:
        pass
    return None


class TelemetriaDownload:
    """Um adaptador por execução, para transferências sequenciais."""

    def __init__(
        self, tarefa_id: UUID, publicar: Callable[[EventoExecucao], None],
    ):
        self._id = tarefa_id
        self._publicar = publicar
        self._sequencia = 0
        self._ultimo_instante = None
        self._estado = None
        self._fluxos: dict[str, ProgressoFluxo] = {}

    def _emitir(self, estado, progresso=None):
        instante = datetime.now(UTC)
        if self._ultimo_instante is not None:
            instante = max(instante, self._ultimo_instante)
        self._sequencia += 1
        self._ultimo_instante = instante
        self._estado = estado
        self._publicar(EventoExecucao(
            tarefa_id=self._id,
            sequencia=self._sequencia,
            instante=instante,
            estado=estado,
            progresso=progresso,
        ))

    def preparar(self):
        if self._estado is None:
            self._emitir(EstadoTarefa.PREPARANDO)

    def definir_fluxos(self, formatos: list[dict], ids: tuple[str, ...]):
        if self._estado != EstadoTarefa.PREPARANDO or self._fluxos:
            raise ValueError("Plano de telemetria já definido ou fora da preparação.")
        if not ids or len(set(ids)) != len(ids):
            raise ValueError("Plano de fluxos inválido.")

        por_id = {f["format_id"]: f for f in formatos if "format_id" in f}
        for id_fluxo in ids:
            formato = por_id[id_fluxo]
            exato = _bytes(formato.get("filesize"), positivo=True)
            estimado = _bytes(formato.get("filesize_approx"), positivo=True)
            self._fluxos[id_fluxo] = ProgressoFluxo(
                id_fluxo,
                bytes_totais=exato if exato is not None else estimado,
                total_estimado=exato is None and estimado is not None,
            )

    def _emitir_progresso(self, velocidade=None):
        self._emitir(
            EstadoTarefa.BAIXANDO,
            agregar_transferencia(
                tuple(self._fluxos.values()), velocidade_bytes_s=velocidade,
            ),
        )

    def progresso_hook(self, dados: dict):
        status = dados.get("status")
        if status not in ("downloading", "finished"):
            return
        if self._estado not in (EstadoTarefa.PREPARANDO, EstadoTarefa.BAIXANDO):
            return
        info = dados.get("info_dict")
        if not isinstance(info, dict):
            return
        id_fluxo = info.get("format_id")
        if not isinstance(id_fluxo, str):
            return
        anterior = self._fluxos.get(id_fluxo)
        if anterior is None or anterior.concluido:
            return

        transferidos = _bytes(dados.get("downloaded_bytes"))
        exato = _bytes(dados.get("total_bytes"), positivo=True)
        estimado = _bytes(dados.get("total_bytes_estimate"), positivo=True)
        if status == "finished":
            # O tamanho final reportado pelo hook prevalece sobre o catálogo.
            final = transferidos if transferidos is not None else exato
            if final is None or final == 0:
                return
            fluxo = ProgressoFluxo(id_fluxo, final, final, concluido=True)
        else:
            if transferidos is None:
                return
            if exato is not None:
                total, aproximado = exato, False
            elif estimado is not None:
                total, aproximado = estimado, True
            else:
                total, aproximado = anterior.bytes_totais, anterior.total_estimado
            if total is not None and not aproximado and transferidos > total:
                # Uma medição contraditória não é um total confiável.
                total = None
            fluxo = ProgressoFluxo(id_fluxo, transferidos, total, aproximado)

        self._fluxos[id_fluxo] = fluxo
        self._emitir_progresso(
            _velocidade(dados.get("speed")) if status == "downloading" else None,
        )

    def posprocessamento_hook(self, dados: dict):
        if dados.get("status") in ("started", "processing") and self._fluxos and all(
            f.concluido for f in self._fluxos.values()
        ):
            self.processar()

    def processar(self):
        if self._estado == EstadoTarefa.PROCESSANDO:
            return
        if not self._fluxos:
            return
        # A transferência pode terminar sem um hook com métricas completas.
        # Não inventar 100%; registrar a mudança de fase confirmada pelo motor.
        if self._estado == EstadoTarefa.PREPARANDO:
            self._emitir_progresso()
        self._emitir(EstadoTarefa.PROCESSANDO)
