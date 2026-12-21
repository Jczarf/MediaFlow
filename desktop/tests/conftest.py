from dataclasses import replace

import pytest
from yt_dlp import YoutubeDL

from mediaflow.services.motor import origens, rede

# Os testes servem mídia sintética por HTTP em 127.0.0.1 (e usam o host "x" em
# catálogos simulados). Em uso real, o MediaFlow só baixa fluxos das CDNs de
# cada origem; aqui a exceção é explícita e vale só para o teste que a pede.
HOSTS_DE_TESTE = ("127.0.0.1", "x")

# Mesma liberação para scripts executados em subprocesso (worker de teste).
LIBERAR_ORIGEM_LOCAL = """
from dataclasses import replace as _replace
from mediaflow.services.motor import origens as _origens
_origens.ORIGENS["youtube"] = _replace(
    _origens.ORIGENS["youtube"], hosts_midia=_origens.ORIGENS["youtube"].hosts_midia + ("127.0.0.1", "x"))
from mediaflow.services.motor import rede as _rede
_rede.permitidos.update({"127.0.0.1", "::1"})
"""


@pytest.fixture
def origem_local(monkeypatch):
    youtube = origens.ORIGENS["youtube"]
    monkeypatch.setitem(origens.ORIGENS, "youtube", replace(youtube, hosts_midia=youtube.hosts_midia + HOSTS_DE_TESTE))
    # O bloqueio de rede (rede.py) recusa loopback; a origem local é liberada aqui.
    monkeypatch.setattr(rede, "permitidos", rede.permitidos | {"127.0.0.1", "::1"})


@pytest.fixture(autouse=True)
def _sem_consulta_de_versao(monkeypatch):
    """Nenhum teste consulta o GitHub: quem precisa de uma resposta a fornece."""
    def recusar(url):
        raise OSError("rede desligada nos testes")
    monkeypatch.setattr("mediaflow.services.infraestrutura.atualizacao.buscar", recusar)


@pytest.fixture
def catalogo_do_extrator():
    """Formatos montados pelo extrator instalado a partir de uma resposta sintética, sem rede."""
    def montar(extrator, metodo, resposta):
        with YoutubeDL({"quiet": True}) as motor:
            formatos = getattr(motor.get_info_extractor(extrator), metodo)(resposta)
            if isinstance(formatos, dict):
                formatos = formatos["formats"]
            for formato in formatos:
                # O yt-dlp testaria estas URLs pela rede.
                formato.pop("__needs_testing", None)
            return motor.process_ie_result({
                "id": "1", "title": "Teste sintetico", "duration": 4, "formats": formatos,
                "extractor": extrator, "extractor_key": extrator, "webpage_url": "https://exemplo.invalid/1",
            }, download=False)["formats"]
    return montar
