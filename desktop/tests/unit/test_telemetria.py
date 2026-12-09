from uuid import uuid4

import pytest

from mediaflow.domain.tarefas import EstadoTarefa
from mediaflow.services.motor.telemetria import TelemetriaDownload


@pytest.fixture
def telemetria():
    eventos = []
    tarefa_id = uuid4()
    adaptador = TelemetriaDownload(tarefa_id, eventos.append)
    adaptador.preparar()
    adaptador.definir_fluxos([
        {"format_id": "v", "filesize": 80},
        {"format_id": "a", "filesize": 20},
    ], ("v", "a"))
    return adaptador, eventos


def hook(adaptador, id_fluxo, status="downloading", **dados):
    adaptador.progresso_hook({
        "status": status, "info_dict": {"format_id": id_fluxo}, **dados,
    })


def test_agregacao_sequencial(telemetria):
    a, eventos = telemetria
    hook(a, "v", downloaded_bytes=40, speed=10)
    assert eventos[-1].progresso.percentual == 40
    assert eventos[-1].progresso.eta_transferencia_s == 6
    hook(a, "v", "finished", downloaded_bytes=80)
    assert eventos[-1].progresso.percentual == 80
    assert eventos[-1].progresso.velocidade_bytes_s is None
    hook(a, "a", downloaded_bytes=10, speed=5)
    assert eventos[-1].progresso.percentual == 90
    hook(a, "a", "finished", downloaded_bytes=20)
    assert eventos[-1].progresso.transferencia_concluida
    assert eventos[-1].progresso.percentual == 100
    a.posprocessamento_hook({"status": "started"})
    assert eventos[-1].estado == EstadoTarefa.PROCESSANDO
    assert eventos[-1].progresso is None
    assert [e.sequencia for e in eventos] == list(range(1, len(eventos) + 1))


def test_hook_precoce_nao_muda_fase(telemetria):
    a, eventos = telemetria
    a.posprocessamento_hook({"status": "started"})
    assert len(eventos) == 1
    hook(a, "v", "finished", downloaded_bytes=80)
    a.posprocessamento_hook({"status": "started"})
    assert eventos[-1].estado == EstadoTarefa.BAIXANDO


def test_finalizacao_sem_hook_completo_nao_inventa_100(telemetria):
    a, eventos = telemetria
    a.processar()
    assert [e.estado for e in eventos] == [
        EstadoTarefa.PREPARANDO, EstadoTarefa.BAIXANDO, EstadoTarefa.PROCESSANDO,
    ]
    assert eventos[1].progresso.percentual == 0
    a.processar()
    assert len(eventos) == 3
    hook(a, "v", downloaded_bytes=10)
    assert len(eventos) == 3


def test_estimativa_revisada(telemetria):
    a, eventos = telemetria
    hook(a, "v", downloaded_bytes=40, total_bytes_estimate=100)
    p = eventos[-1].progresso
    assert p.total_estimado
    assert p.bytes_totais == 120
    hook(a, "v", downloaded_bytes=101, total_bytes_estimate=100)
    assert eventos[-1].progresso.percentual is None
    hook(a, "v", "finished", downloaded_bytes=105)
    assert eventos[-1].progresso.bytes_totais == 125
    assert not eventos[-1].progresso.total_estimado


def test_total_exato_contraditorio(telemetria):
    a, eventos = telemetria
    hook(a, "v", downloaded_bytes=81, total_bytes=80)
    assert eventos[-1].progresso.bytes_totais is None


def test_total_desconhecido():
    eventos = []
    a = TelemetriaDownload(uuid4(), eventos.append)
    a.preparar()
    a.definir_fluxos([{"format_id": "v"}, {"format_id": "a", "filesize_approx": 20}], ("v", "a"))
    hook(a, "v", downloaded_bytes=10)
    assert eventos[-1].progresso.percentual is None
    hook(a, "v", "finished", downloaded_bytes=30)
    assert eventos[-1].progresso.total_estimado
    assert eventos[-1].progresso.bytes_totais == 50


@pytest.mark.parametrize("dados", [
    {"status": "desconhecido"},
    {"status": "error"},
    {"status": "downloading", "info_dict": None},
    {"status": "downloading", "info_dict": {"format_id": []}},
    {"status": "downloading", "info_dict": {"format_id": "x"}, "downloaded_bytes": 10},
    {"status": "downloading", "info_dict": {"format_id": "v"}, "downloaded_bytes": -1},
    {"status": "downloading", "info_dict": {"format_id": "v"}, "downloaded_bytes": True},
    {"status": "finished", "info_dict": {"format_id": "v"}},
])
def test_ignorar_hook_incompleto_ou_desconhecido(telemetria, dados):
    a, eventos = telemetria
    a.progresso_hook(dados)
    assert len(eventos) == 1


@pytest.mark.parametrize("speed", [None, -1, float("inf"), float("nan"), True, "10"])
def test_velocidade_invalida_nao_interrompe_download(telemetria, speed):
    a, eventos = telemetria
    hook(a, "v", downloaded_bytes=10, speed=speed)
    assert eventos[-1].progresso.velocidade_bytes_s is None


def test_ignorar_duplicata_de_fluxo_concluido(telemetria):
    a, eventos = telemetria
    hook(a, "v", "finished", downloaded_bytes=80)
    hook(a, "v", "finished", downloaded_bytes=80)
    hook(a, "v", downloaded_bytes=5)
    assert len(eventos) == 2


def test_rejeitar_redefinicao_do_plano(telemetria):
    a, eventos = telemetria
    with pytest.raises(ValueError):
        a.definir_fluxos([{"format_id": "v"}], ("v",))
