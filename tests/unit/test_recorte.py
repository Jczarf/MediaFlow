"""Regras do trecho: validação, nome do arquivo e conferência com a duração real."""

import pytest

from mediaflow.exceptions import ErroDownload
from mediaflow.services.infraestrutura.arquivos import nome_saida
from mediaflow.services.motor.falhas import CodigoFalha
from mediaflow.services.motor.recorte import PlanoRecorte, Trecho, confere, planejar, relogio


@pytest.mark.parametrize("inicio, fim", [(-1, 5), (5, 5), (6, 5), (0, 360_001), (0.5, 3), (True, 3), ("1", 3)])
def test_trecho_invalido_nao_existe(inicio, fim):
    with pytest.raises(ValueError):
        Trecho(inicio, fim)


def test_argumento_do_worker_ida_e_volta():
    assert Trecho(150, 540).argumento == "150-540"
    assert Trecho.do_argumento("150-540") == Trecho(150, 540)
    assert Trecho.do_argumento("-") is None
    for ruim in ("", "1-", "a-2", "1-2-3", "9999999-1", "5-3"):
        with pytest.raises(ValueError):
            Trecho.do_argumento(ruim)


def test_nome_do_arquivo_leva_o_trecho():
    assert Trecho(150, 540).sufixo() == "(2m30s–9m00s)"
    assert Trecho(3_723, 4_200).sufixo() == "(1h02m03s–1h10m00s)"
    assert nome_saida("Aula: parte 1", "mp3-320", Trecho(150, 540)) == "Aula  parte 1 (2m30s–9m00s).mp3".replace("  ", " ")
    assert nome_saida(None, "mp4-720", Trecho(0, 5)) == "media (0m00s–0m05s).mp4"
    assert nome_saida("Aula", "mp4-720") == "Aula.mp4"
    # Título longo: quem encurta é o título; o trecho fica inteiro e o nome, dentro do limite.
    longo = nome_saida("x" * 400, "mp4-720", Trecho(0, 5))
    assert longo.endswith(" (0m00s–0m05s).mp4") and len(longo.encode()) <= 165


def test_cobre_tudo_e_relogio():
    assert Trecho(0, 600).cobre_tudo(600)
    assert Trecho(0, 600).cobre_tudo(599.4)
    assert not Trecho(1, 600).cobre_tudo(600)
    assert relogio(521) == "8:41" and relogio(3_723) == "1:02:03"


def test_planejar_confere_com_a_duracao_real():
    assert planejar(Trecho(150, 540), 600.0) == PlanoRecorte(150.0, 390.0)
    # Até 1 s além do fim é arredondamento: vai até o fim real.
    assert planejar(Trecho(500, 600), 599.4) == PlanoRecorte(500.0, pytest.approx(99.4))
    for trecho, real in ((Trecho(500, 600), 521.0), (Trecho(530, 540), 521.0), (Trecho(0, 1), 0.0)):
        with pytest.raises(ErroDownload) as erro:
            planejar(trecho, real)
        assert erro.value.codigo == CodigoFalha.TRECHO


def test_duracao_do_recorte_aceita_o_quadro_chave_anterior_so_no_video():
    plano = PlanoRecorte(5.0, 8.0)
    assert confere(plano, 8.02, video=False)
    assert not confere(plano, 9.0, video=False)
    assert confere(plano, 9.0, video=True)
    assert not confere(plano, 7.0, video=True)
    assert not confere(plano, 40.0, video=True)
