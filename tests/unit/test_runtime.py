import logging
from unittest.mock import Mock

from mediaflow.services.execucao import runtime


def test_reinicio_respeita_espera_exponencial_e_teto(monkeypatch, caplog):
    monkeypatch.setattr(runtime, "REINICIO_MAXIMO_S", 0.08)
    instancia = runtime.RuntimeDownloads.__new__(runtime.RuntimeDownloads)
    instancia._parar = Mock()
    instancia._parar.wait.return_value = False
    instancia.repositorio = Mock()
    instancia._destino_padrao = Mock()
    instancia.reinicios = 1
    novo_supervisor = Mock()
    instancia._fabrica = Mock(side_effect=[RuntimeError("falha")] * 4 + [novo_supervisor])

    with caplog.at_level(logging.WARNING, logger=runtime.__name__):
        espera = instancia._reiniciar(0.02)

    assert [chamada.args[0] for chamada in instancia._parar.wait.call_args_list] == [
        0.02, 0.04, 0.08, 0.08, 0.08,
    ]
    assert espera == 0.08
    assert instancia.supervisor is novo_supervisor
    mensagens = [r.getMessage() for r in caplog.records if r.levelno == logging.ERROR]
    assert mensagens == [
        f"Falha ao reiniciar o supervisor; nova tentativa em {valor:g} s."
        for valor in (0.04, 0.08, 0.08, 0.08)
    ]


def test_reinicio_respeita_pedido_de_parada():
    instancia = runtime.RuntimeDownloads.__new__(runtime.RuntimeDownloads)
    instancia._parar = Mock()
    instancia._parar.wait.return_value = True
    instancia._fabrica = Mock()

    assert instancia._reiniciar(1.0) == 1.0
    instancia._fabrica.assert_not_called()
