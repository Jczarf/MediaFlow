from datetime import date
from types import SimpleNamespace

import pytest

from mediaflow.services.infraestrutura import prontidao
from mediaflow.services.infraestrutura.prontidao import DIAS_YTDLP_DESATUALIZADO, avisos, data_versao


@pytest.mark.parametrize("versao, esperado", [
    ("2026.11.23", date(2026, 11, 23)),
    ("2026.11.23.232016", date(2026, 11, 23)),  # nightly
    ("2026.02.30", None), ("dev", None), ("2026.11", None), ("", None),
])
def test_data_da_versao(versao, esperado):
    assert data_versao(versao) == esperado


def test_aviso_somente_apos_o_prazo(monkeypatch):
    monkeypatch.delenv("MEDIAFLOW_APPIMAGE", raising=False)
    monkeypatch.delenv("MEDIAFLOW_PACOTE_NATIVO", raising=False)
    monkeypatch.setattr(prontidao, "versao_ytdlp", lambda: "2026.01.01")
    limite = date(2026, 1, 1).toordinal() + DIAS_YTDLP_DESATUALIZADO
    assert avisos(date.fromordinal(limite)) == []
    [aviso] = avisos(date.fromordinal(limite + 1))
    assert aviso["codigo"] == "ytdlp_desatualizado"
    assert f"há {DIAS_YTDLP_DESATUALIZADO + 1} dias" in aviso["mensagem"]
    assert aviso["comando"] == 'python -m pip install -U "yt-dlp[default]"'


def test_aviso_appimage_orienta_a_trocar_o_pacote(monkeypatch):
    monkeypatch.setenv("MEDIAFLOW_APPIMAGE", "1")
    monkeypatch.delenv("MEDIAFLOW_PACOTE_NATIVO", raising=False)
    monkeypatch.setattr(prontidao, "versao_ytdlp", lambda: "2026.01.01")
    [aviso] = avisos(date(2026, 11, 27))
    assert aviso["comando"] is None
    assert "Baixe uma versão mais recente do AppImage." in aviso["mensagem"]


def test_aviso_pacote_nativo_orienta_a_atualizar_o_pacote(monkeypatch):
    # O lançador nativo reusa o AppRun e também herda seu marcador.
    monkeypatch.setenv("MEDIAFLOW_APPIMAGE", "1")
    monkeypatch.setenv("MEDIAFLOW_PACOTE_NATIVO", "1")
    monkeypatch.setattr(prontidao, "versao_ytdlp", lambda: "2026.01.01")
    [aviso] = avisos(date(2026, 11, 27))
    assert aviso["comando"] is None
    assert "Instale uma versão mais recente do pacote do MediaFlow." in aviso["mensagem"]


@pytest.mark.parametrize("versao, aceito", [("v20.9.0", False), ("v22.0.0", True)])
def test_diagnostico_exige_node_compativel(monkeypatch, versao, aceito):
    monkeypatch.setattr(prontidao.shutil, "which", lambda nome: nome)
    saidas = {"ffmpeg": "libmp3lame", "ffprobe": "", "node": versao}
    monkeypatch.setattr(prontidao.subprocess, "run", lambda cmd, **_: SimpleNamespace(stdout=saidas[cmd[0]]))
    problemas = prontidao.diagnosticar()
    assert problemas == ([] if aceito else ["Node.js 22 ou mais recente é necessário para consultar o YouTube."])


def test_versao_desconhecida_avisa(monkeypatch):
    monkeypatch.setattr(prontidao, "versao_ytdlp", lambda: "dev")
    assert avisos(date(2026, 1, 1))[0]["codigo"] == "ytdlp_versao_desconhecida"


def test_versao_instalada_e_reconhecida():
    assert data_versao(prontidao.versao_ytdlp()) is not None


def test_aviso_de_espaco_baixo(monkeypatch, tmp_path):
    from collections import namedtuple
    from mediaflow.services.infraestrutura.prontidao import ESPACO_BAIXO_BYTES, aviso_espaco
    Uso = namedtuple("Uso", "total used free")
    monkeypatch.setattr(prontidao.shutil, "disk_usage", lambda _: Uso(10**12, 0, ESPACO_BAIXO_BYTES))
    assert aviso_espaco(tmp_path) == []
    monkeypatch.setattr(prontidao.shutil, "disk_usage", lambda _: Uso(10**12, 0, 850_000_000))
    [aviso] = aviso_espaco(tmp_path)
    assert aviso["codigo"] == "espaco_baixo"
    assert aviso["mensagem"].startswith("Restam 850 MB livres")
    monkeypatch.setattr(prontidao.shutil, "disk_usage", lambda _: (_ for _ in ()).throw(OSError()))
    assert aviso_espaco(tmp_path) == []
