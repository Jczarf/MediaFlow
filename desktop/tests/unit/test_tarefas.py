from dataclasses import FrozenInstanceError, replace
from datetime import datetime, UTC, timedelta, timezone
from pathlib import Path

import pytest

from mediaflow.domain.tarefas import (
    EstadoTarefa,
    TarefaDownload,
    ESTADOS_TERMINAIS,
    TRANSICOES_PERMITIDAS,
    estado_terminal,
    pode_transicionar,
)


def test_todos_estados_possuem_transicoes_definidas():
    assert set(TRANSICOES_PERMITIDAS) == set(EstadoTarefa)


@pytest.mark.parametrize("estado", list(ESTADOS_TERMINAIS))
def test_estados_terminais(estado):
    assert estado_terminal(estado) is True
    assert not TRANSICOES_PERMITIDAS[estado]


@pytest.mark.parametrize("estado", [
    EstadoTarefa.PENDENTE,
    EstadoTarefa.PREPARANDO,
    EstadoTarefa.BAIXANDO,
    EstadoTarefa.PROCESSANDO,
    EstadoTarefa.CANCELANDO,
])
def test_estados_intermediarios(estado):
    assert estado_terminal(estado) is False


@pytest.mark.parametrize("atual, proximo", [
    (EstadoTarefa.PENDENTE, EstadoTarefa.PREPARANDO),
    (EstadoTarefa.PENDENTE, EstadoTarefa.CANCELADO),
    (EstadoTarefa.PREPARANDO, EstadoTarefa.BAIXANDO),
    (EstadoTarefa.BAIXANDO, EstadoTarefa.PROCESSANDO),
    (EstadoTarefa.PROCESSANDO, EstadoTarefa.CONCLUIDO),
    (EstadoTarefa.BAIXANDO, EstadoTarefa.CANCELANDO),
    (EstadoTarefa.CANCELANDO, EstadoTarefa.CANCELADO),
    (EstadoTarefa.BAIXANDO, EstadoTarefa.INTERROMPIDO),
    (EstadoTarefa.PROCESSANDO, EstadoTarefa.FALHOU),
    (EstadoTarefa.PREPARANDO, EstadoTarefa.PENDENTE),
    (EstadoTarefa.BAIXANDO, EstadoTarefa.PENDENTE),
    (EstadoTarefa.PROCESSANDO, EstadoTarefa.PENDENTE),
])
def test_transicoes_validas(atual, proximo):
    assert pode_transicionar(atual, proximo) is True


@pytest.mark.parametrize("atual, proximo", [
    (EstadoTarefa.PENDENTE, EstadoTarefa.CONCLUIDO),
    (EstadoTarefa.PENDENTE, EstadoTarefa.BAIXANDO),
    (EstadoTarefa.BAIXANDO, EstadoTarefa.CONCLUIDO),
    (EstadoTarefa.BAIXANDO, EstadoTarefa.CANCELADO),
    (EstadoTarefa.CONCLUIDO, EstadoTarefa.BAIXANDO),
    (EstadoTarefa.FALHOU, EstadoTarefa.PENDENTE),
    (EstadoTarefa.CANCELADO, EstadoTarefa.PREPARANDO),
    (EstadoTarefa.INTERROMPIDO, EstadoTarefa.BAIXANDO),
])
def test_transicoes_invalidas(atual, proximo):
    assert pode_transicionar(atual, proximo) is False


@pytest.mark.parametrize("estado", list(EstadoTarefa))
def test_transicao_para_o_mesmo_estado(estado):
    assert pode_transicionar(estado, estado) is False


@pytest.fixture
def tarefa():
    return TarefaDownload.criar(
        url="https://youtu.be/jNQXAC9IVRw",
        formato_id="mp4-240",
        instante=datetime(2026, 11, 27, tzinfo=UTC),
    )


def test_criar_tarefa(tarefa):
    assert tarefa.estado == EstadoTarefa.PENDENTE
    assert tarefa.criado_em == tarefa.atualizado_em
    assert tarefa.iniciado_em is None
    assert tarefa.finalizado_em is None
    assert tarefa.arquivo is None
    assert tarefa.erro is None


def test_identificadores_unicos(tarefa):
    outra = TarefaDownload.criar(tarefa.url, tarefa.formato_id)
    assert tarefa.id != outra.id


def test_tarefa_imutavel(tarefa):
    with pytest.raises(FrozenInstanceError):
        tarefa.estado = EstadoTarefa.CONCLUIDO


def test_preservar_identidade(tarefa):
    nova = tarefa.transicionar(EstadoTarefa.PREPARANDO)
    assert nova.id == tarefa.id
    assert nova.url == tarefa.url
    assert nova.formato_id == tarefa.formato_id
    assert nova.criado_em == tarefa.criado_em
    assert tarefa.estado == EstadoTarefa.PENDENTE
    assert nova.estado == EstadoTarefa.PREPARANDO
    assert nova.iniciado_em is not None


def test_ciclo_completo(tarefa):
    tarefa = tarefa.transicionar(EstadoTarefa.PREPARANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.BAIXANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.PROCESSANDO)
    tarefa = tarefa.transicionar(
        EstadoTarefa.CONCLUIDO,
        arquivo=Path("media.mp4"),
        tamanho_bytes=104040033,
    )
    assert tarefa.estado == EstadoTarefa.CONCLUIDO
    assert tarefa.arquivo == Path("media.mp4")
    assert tarefa.tamanho_bytes == 104040033
    assert tarefa.finalizado_em == tarefa.atualizado_em


def test_rejeitar_transicao_invalida(tarefa):
    with pytest.raises(ValueError):
        tarefa.transicionar(EstadoTarefa.CONCLUIDO)


def test_conclusao_sem_resultado(tarefa):
    tarefa = tarefa.transicionar(EstadoTarefa.PREPARANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.BAIXANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.PROCESSANDO)
    with pytest.raises(ValueError):
        tarefa.transicionar(EstadoTarefa.CONCLUIDO)


def test_cancelamento_pendente(tarefa):
    tarefa = tarefa.transicionar(EstadoTarefa.CANCELADO)
    assert tarefa.iniciado_em is None
    assert tarefa.finalizado_em is not None


def test_cancelamento_em_execucao(tarefa):
    tarefa = tarefa.transicionar(EstadoTarefa.PREPARANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.BAIXANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.CANCELANDO)
    tarefa = tarefa.transicionar(EstadoTarefa.CANCELADO)
    assert tarefa.iniciado_em is not None
    assert tarefa.finalizado_em is not None


def test_falha_com_erro(tarefa):
    tarefa = tarefa.transicionar(EstadoTarefa.PREPARANDO)
    tarefa = tarefa.transicionar(
        EstadoTarefa.FALHOU, erro="Falha simulada.",
    )
    assert tarefa.erro == "Falha simulada."
    assert tarefa.finalizado_em is not None


def test_falha_sem_erro(tarefa):
    tarefa = tarefa.transicionar(EstadoTarefa.PREPARANDO)
    with pytest.raises(ValueError):
        tarefa.transicionar(EstadoTarefa.FALHOU)


def test_timestamp_anterior(tarefa):
    with pytest.raises(ValueError):
        tarefa.transicionar(
            EstadoTarefa.PREPARANDO,
            instante=tarefa.criado_em - timedelta(seconds=1),
        )


def test_timestamp_sem_fuso():
    with pytest.raises(ValueError):
        TarefaDownload.criar(
            url="https://youtu.be/jNQXAC9IVRw",
            formato_id="mp4-240",
            instante=datetime(2026, 11, 27),
        )


def test_mapeamento_transicoes_imutavel():
    with pytest.raises(TypeError):
        TRANSICOES_PERMITIDAS[EstadoTarefa.CONCLUIDO] = (
            frozenset({EstadoTarefa.PENDENTE})
        )


@pytest.mark.parametrize("alteracoes", [
    {"id": "id-invalido"},
    {"url": ""},
    {"url": None},
    {"formato_id": "mp4-0"},
    {"formato_id": "mp3-128"},
    {"estado": "pendente"},
    {"criado_em": None},
    {"atualizado_em": None},
    {"criado_em": datetime(2026, 11, 27, tzinfo=timezone(timedelta(hours=-3)))},
    {"arquivo": Path("media.mp4")},
    {"tamanho_bytes": 1},
    {"erro": "erro indevido"},
])
def test_rejeitar_construcao_inconsistente(tarefa, alteracoes):
    with pytest.raises(ValueError):
        replace(tarefa, **alteracoes)


@pytest.mark.parametrize("arquivo, tamanho", [
    (Path("media.mp3"), 10),
    (Path("media.mp4"), 0),
    (Path("media.mp4"), -1),
    (Path("media.mp4"), True),
    (Path("media.mp4"), 1.5),
    ("media.mp4", 10),
])
def test_rejeitar_resultado_invalido(tarefa, arquivo, tamanho):
    for estado in (
        EstadoTarefa.PREPARANDO, EstadoTarefa.BAIXANDO,
        EstadoTarefa.PROCESSANDO,
    ):
        tarefa = tarefa.transicionar(estado)

    with pytest.raises(ValueError):
        tarefa.transicionar(
            EstadoTarefa.CONCLUIDO,
            arquivo=arquivo,
            tamanho_bytes=tamanho,
        )


def test_volta_para_a_fila_como_se_nao_tivesse_comecado(tarefa):
    devolvida = tarefa.transicionar(EstadoTarefa.PREPARANDO).transicionar(EstadoTarefa.PENDENTE)
    assert devolvida.estado == EstadoTarefa.PENDENTE
    assert devolvida.iniciado_em is None and devolvida.finalizado_em is None and devolvida.erro is None
    assert devolvida.transicionar(EstadoTarefa.PREPARANDO).iniciado_em is not None


def test_ciclo_temporal_deterministico(tarefa):
    inicio = tarefa.criado_em + timedelta(seconds=1)
    tarefa = tarefa.transicionar(EstadoTarefa.PREPARANDO, instante=inicio)
    tarefa = tarefa.transicionar(
        EstadoTarefa.BAIXANDO, instante=inicio + timedelta(seconds=1),
    )
    fim = inicio + timedelta(seconds=2)
    tarefa = tarefa.transicionar(EstadoTarefa.INTERROMPIDO, instante=fim)
    assert tarefa.iniciado_em == inicio
    assert tarefa.finalizado_em == tarefa.atualizado_em == fim

    with pytest.raises(ValueError):
        tarefa.transicionar(EstadoTarefa.PENDENTE)


def test_conclusao_mp3(tarefa):
    tarefa = TarefaDownload.criar(tarefa.url, "mp3-320")
    for estado in (
        EstadoTarefa.PREPARANDO, EstadoTarefa.BAIXANDO,
        EstadoTarefa.PROCESSANDO,
    ):
        tarefa = tarefa.transicionar(estado)
    tarefa = tarefa.transicionar(
        EstadoTarefa.CONCLUIDO,
        arquivo=Path("media.mp3"),
        tamanho_bytes=23863823,
    )
    assert tarefa.estado == EstadoTarefa.CONCLUIDO
    assert tarefa.arquivo == Path("media.mp3")
