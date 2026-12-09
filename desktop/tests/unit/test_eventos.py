from dataclasses import FrozenInstanceError, replace
from datetime import UTC, datetime, timedelta, timezone
from uuid import uuid4

import pytest

from mediaflow.domain.eventos import (
    EventoExecucao,
    ProgressoFluxo,
    ProgressoTransferencia,
    agregar_transferencia,
)
from mediaflow.domain.tarefas import EstadoTarefa


def test_progresso_inicial():
    p = agregar_transferencia((
        ProgressoFluxo("video", bytes_totais=80),
        ProgressoFluxo("audio", bytes_totais=20),
    ))
    assert p.bytes_transferidos == 0
    assert p.bytes_totais == 100
    assert p.percentual == 0
    assert p.eta_transferencia_s is None


def test_agregar_video_e_audio_sem_reiniciar_percentual():
    video = ProgressoFluxo("video", 40, 80)
    audio = ProgressoFluxo("audio", bytes_totais=20)
    p = agregar_transferencia((video, audio), velocidade_bytes_s=10)
    assert p.percentual == 40
    assert p.eta_transferencia_s == 6

    video = replace(video, bytes_transferidos=80, concluido=True)
    p = agregar_transferencia((video, audio), velocidade_bytes_s=10)
    assert p.percentual == 80
    assert p.fluxos_concluidos == 1
    assert p.eta_transferencia_s == 2

    audio = replace(audio, bytes_transferidos=10)
    p = agregar_transferencia((video, audio), velocidade_bytes_s=5)
    assert p.percentual == 90
    assert p.eta_transferencia_s == 2
    assert not p.transferencia_concluida


def test_transferencia_concluida():
    p = agregar_transferencia((
        ProgressoFluxo("video", 80, 80, concluido=True),
        ProgressoFluxo("audio", 20, 20, concluido=True),
    ), velocidade_bytes_s=5)
    assert p.percentual == 100
    assert p.transferencia_concluida
    assert p.eta_transferencia_s == 0
    assert p.velocidade_bytes_s is None
    assert not p.total_estimado


def test_100_reservado_para_confirmacao():
    p = agregar_transferencia((ProgressoFluxo("video", 100, 100),))
    assert p.percentual == 99.9
    assert not p.transferencia_concluida
    assert p.eta_transferencia_s is None


def test_total_desconhecido_inclui_fluxo_nao_iniciado():
    p = agregar_transferencia((
        ProgressoFluxo("video", 40, 80),
        ProgressoFluxo("audio"),
    ), velocidade_bytes_s=10)
    assert p.bytes_transferidos == 40
    assert p.bytes_totais is None
    assert p.percentual is None
    assert p.eta_transferencia_s is None
    assert not p.total_estimado


def test_estimativa_identificada():
    p = agregar_transferencia((
        ProgressoFluxo("video", 40, 80, total_estimado=True),
        ProgressoFluxo("audio", bytes_totais=20),
    ), velocidade_bytes_s=10)
    assert p.bytes_totais == 100
    assert p.total_estimado
    assert p.percentual == 40


def test_estimativa_ultrapassada_retorna_indeterminado():
    p = agregar_transferencia((
        ProgressoFluxo("video", 81, 80, total_estimado=True),
        ProgressoFluxo("audio", bytes_totais=20),
    ), velocidade_bytes_s=10)
    assert p.bytes_transferidos == 81
    assert p.bytes_totais is None
    assert p.percentual is None
    assert p.eta_transferencia_s is None


def test_total_revisado_pode_reduzir_percentual():
    antes = agregar_transferencia((ProgressoFluxo("a", 50, 100, True),))
    depois = agregar_transferencia((ProgressoFluxo("a", 60, 150, True),))
    assert antes.percentual == 50
    assert depois.percentual == 40


@pytest.mark.parametrize("velocidade", [None, 0, 0.0])
def test_eta_indisponivel_sem_velocidade(velocidade):
    p = agregar_transferencia(
        (ProgressoFluxo("a", 5, 10),),
        velocidade_bytes_s=velocidade,
    )
    assert p.eta_transferencia_s is None


@pytest.mark.parametrize("velocidade", [-1, float("nan"), float("inf"), True, "10"])
def test_rejeitar_velocidade_invalida(velocidade):
    with pytest.raises(ValueError):
        agregar_transferencia(
            (ProgressoFluxo("a", 5, 10),),
            velocidade_bytes_s=velocidade,
        )


@pytest.mark.parametrize("alteracoes", [
    {"id": ""},
    {"id": 123},
    {"bytes_transferidos": -1},
    {"bytes_transferidos": True},
    {"bytes_transferidos": 1.5},
    {"bytes_totais": 0},
    {"bytes_totais": -1},
    {"bytes_totais": True},
    {"bytes_totais": 1.5},
    {"bytes_totais": None, "total_estimado": True},
    {"bytes_transferidos": 11, "bytes_totais": 10},
    {"concluido": True},
    {"concluido": True, "bytes_transferidos": 10, "total_estimado": True},
    {"concluido": "sim"},
    {"total_estimado": 1},
])
def test_rejeitar_fluxo_inconsistente(alteracoes):
    with pytest.raises(ValueError):
        replace(ProgressoFluxo("a", 5, 10), **alteracoes)


def test_rejeitar_fluxos_duplicados():
    with pytest.raises(ValueError):
        agregar_transferencia((ProgressoFluxo("a"), ProgressoFluxo("a")))


def test_rejeitar_plano_vazio():
    with pytest.raises(ValueError):
        agregar_transferencia(())


def test_rejeitar_item_invalido():
    with pytest.raises(ValueError):
        agregar_transferencia((None,))


@pytest.mark.parametrize("alteracoes", [
    {"fluxos_total": 0},
    {"fluxos_concluidos": 2},
    {"fluxos_concluidos": True},
    {"bytes_transferidos": -1},
    {"bytes_totais": 4},
    {"bytes_totais": None, "total_estimado": True},
    {"fluxos_concluidos": 1},
    {"total_estimado": 1},
    {"velocidade_bytes_s": float("inf")},
])
def test_rejeitar_progresso_agregado_inconsistente(alteracoes):
    with pytest.raises(ValueError):
        replace(ProgressoTransferencia(5, 10, False, 0, 1), **alteracoes)


@pytest.fixture
def evento():
    return EventoExecucao(
        tarefa_id=uuid4(),
        sequencia=1,
        instante=datetime(2026, 11, 27, tzinfo=UTC),
        estado=EstadoTarefa.PREPARANDO,
    )


def test_evento_de_transferencia(evento):
    p = agregar_transferencia((ProgressoFluxo("a", 5, 10),))
    e = replace(
        evento, sequencia=2, estado=EstadoTarefa.BAIXANDO, progresso=p,
    )
    assert e.tarefa_id == evento.tarefa_id
    assert e.sequencia == 2
    assert e.progresso.percentual == 50


def test_evento_processamento_indeterminado(evento):
    e = replace(evento, sequencia=2, estado=EstadoTarefa.PROCESSANDO)
    assert e.progresso is None


def test_evento_imutavel(evento):
    with pytest.raises(FrozenInstanceError):
        evento.sequencia = 2


@pytest.mark.parametrize("estado", [
    EstadoTarefa.PENDENTE,
    EstadoTarefa.CONCLUIDO,
    EstadoTarefa.FALHOU,
    EstadoTarefa.CANCELANDO,
    EstadoTarefa.CANCELADO,
    EstadoTarefa.INTERROMPIDO,
])
def test_motor_nao_declara_estados_do_supervisor(evento, estado):
    with pytest.raises(ValueError):
        replace(evento, estado=estado)


@pytest.mark.parametrize("alteracoes", [
    {"tarefa_id": "invalido"},
    {"sequencia": 0},
    {"sequencia": -1},
    {"sequencia": True},
    {"instante": datetime(2026, 11, 27)},
    {"instante": datetime(2026, 11, 27, tzinfo=timezone(timedelta(hours=-3)))},
    {"estado": "preparando"},
    {"estado": EstadoTarefa.BAIXANDO},
])
def test_evento_invalido(evento, alteracoes):
    with pytest.raises(ValueError):
        replace(evento, **alteracoes)


@pytest.mark.parametrize("estado", [EstadoTarefa.PREPARANDO, EstadoTarefa.PROCESSANDO])
def test_rejeitar_progresso_fora_da_transferencia(evento, estado):
    with pytest.raises(ValueError):
        replace(evento, estado=estado, progresso=agregar_transferencia(
            (ProgressoFluxo("a", 5, 10),),
        ))
