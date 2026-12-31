"""Quantas transferências cabem e quanto cada origem espera depois de uma falha temporária."""

from types import SimpleNamespace
from uuid import uuid4

import pytest

from mediaflow.services.execucao.esperas import (
    CAUTELA_S, ESPERAS, LIMITE_POR_ORIGEM, RESERVA_DESCONHECIDA, TENTATIVAS_COM_AVANCO, Esperas, reserva,
)
from mediaflow.services.motor.falhas import CodigoFalha

REDE, LIMITE = CodigoFalha.REDE, CodigoFalha.LIMITE


@pytest.fixture
def e():
    agora = [1000.0]
    esperas = Esperas(relogio=lambda: agora[0])
    esperas.andar = lambda s: agora.__setitem__(0, agora[0] + s)
    return esperas


def falta(e, origem="youtube"):
    return next((p.ate - e.relogio() for p in e.paradas() if p.origem == origem), None)


def test_duas_por_origem(e):
    assert LIMITE_POR_ORIGEM == 2
    assert e.lotadas(["youtube"]) == set()
    assert e.lotadas(["youtube", "youtube", "tiktok"]) == {"youtube"}


def test_espera_cresce_e_para_a_origem_inteira(e):
    for segundos in ESPERAS[REDE]:
        assert e.falhou(uuid4(), "youtube", REDE, avancou=False)
        assert falta(e) == segundos
        assert e.lotadas([]) == {"youtube"}
        e.andar(segundos)
        assert e.lotadas([]) == set()
    # Depois da última, a espera se repete; a playlist inteira continua na fila.
    assert e.falhou(uuid4(), "youtube", REDE, avancou=False)
    assert falta(e) == ESPERAS[REDE][-1]


def test_pedido_recusado_tenta_mais_duas_vezes(e):
    """O 403 no meio do download costuma passar com um endereço novo; insistindo, é falha de verdade."""
    a = uuid4()
    for segundos in ESPERAS[CodigoFalha.RECUSA]:
        assert e.falhou(a, "youtube", CodigoFalha.RECUSA, avancou=False)
        assert falta(e) == segundos
        e.andar(segundos)
    assert not e.falhou(a, "youtube", CodigoFalha.RECUSA, avancou=False)
    # Já recebendo o arquivo, também são duas.
    b = uuid4()
    e.andar(1000)
    assert [e.falhou(b, "tiktok", CodigoFalha.RECUSA, avancou=True) for _ in range(3)] == [True, True, False]


def test_a_mesma_queda_conta_uma_vez(e):
    assert e.falhou(uuid4(), "youtube", REDE, avancou=False)
    e.andar(1)
    assert e.falhou(uuid4(), "youtube", REDE, avancou=False)
    assert falta(e) == ESPERAS[REDE][0] - 1
    # Outra origem tem a espera dela.
    assert falta(e, "tiktok") is None


def test_tarefa_desiste_pelas_proprias_tentativas(e):
    a, outra = uuid4(), uuid4()
    for n in range(len(ESPERAS[REDE])):
        assert e.falhou(a, "youtube", REDE, avancou=False)
        assert e.tentativas[a] == n + 1
        e.andar(1000)
    assert not e.falhou(a, "youtube", REDE, avancou=False)
    assert a not in e.tentativas
    e.andar(1000)
    assert e.falhou(outra, "youtube", REDE, avancou=False)


def test_quem_ja_recebia_tenta_menos_e_recomeca_a_espera(e):
    a = uuid4()
    for _ in range(TENTATIVAS_COM_AVANCO):
        assert e.falhou(a, "youtube", REDE, avancou=True)
        # Recebeu alguma coisa: a conexão tinha voltado, e a espera é a primeira de novo.
        assert falta(e) == ESPERAS[REDE][0]
        e.andar(1000)
    assert not e.falhou(a, "youtube", REDE, avancou=True)


def test_sucesso_encerra_a_espera_da_rede_mas_nao_o_limite(e):
    a, b = uuid4(), uuid4()
    e.falhou(a, "youtube", REDE, avancou=False)
    e.funcionou(b, "youtube")
    assert falta(e) is None and e.tentativas[a] == 1
    e.funcionou(a, "youtube")
    assert not e.tentativas

    e.falhou(a, "youtube", LIMITE, avancou=False)
    e.funcionou(b, "youtube")
    assert falta(e) == ESPERAS[LIMITE][0]


def test_apressar_dispensa_a_rede_e_respeita_o_limite(e):
    e.falhou(uuid4(), "youtube", REDE, avancou=False)
    e.falhou(uuid4(), "tiktok", LIMITE, avancou=False)
    e.apressar()
    assert [p.origem for p in e.paradas()] == ["tiktok"]
    # Continuou sem rede: a contagem segue de onde estava.
    e.falhou(uuid4(), "youtube", REDE, avancou=False)
    assert falta(e) == ESPERAS[REDE][1]


def test_origem_que_limitou_recebe_um_pedido_por_vez(e):
    e.falhou(uuid4(), "youtube", LIMITE, avancou=False)
    e.andar(ESPERAS[LIMITE][0])
    assert e.lotadas([]) == set()
    assert e.lotadas(["youtube"]) == {"youtube"}
    e.andar(CAUTELA_S)
    assert e.lotadas(["youtube"]) == set()


def test_reserva_de_espaco():
    def progresso(recebidos, totais):
        return SimpleNamespace(bytes_transferidos=recebidos, bytes_totais=totais)
    assert reserva(None) == reserva(progresso(5, None)) == RESERVA_DESCONHECIDA
    # O que falta e mais uma cópia para o arquivo final.
    assert reserva(progresso(30, 100)) == 170
    assert reserva(progresso(120, 100)) == 100
