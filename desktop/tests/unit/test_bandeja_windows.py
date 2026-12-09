"""Ícone do Windows: encerrar se comporta como Configurações → Encerrar o MediaFlow."""

import importlib
import sys
from types import ModuleType, SimpleNamespace

import pytest


@pytest.fixture
def bandeja(monkeypatch):
    mensagens = []
    win32con = ModuleType("win32con")
    for i, nome in enumerate(("WM_APP", "MB_YESNO", "MB_ICONWARNING", "MB_DEFBUTTON2", "MB_SETFOREGROUND")):
        setattr(win32con, nome, 1 << i)
    win32con.IDYES, win32con.IDNO = 6, 7
    win32api = ModuleType("win32api")
    win32api.resposta = win32con.IDNO
    win32api.MessageBox = lambda janela, texto, titulo, tipo: mensagens.append(texto) or win32api.resposta
    monkeypatch.setitem(sys.modules, "win32con", win32con)
    monkeypatch.setitem(sys.modules, "win32api", win32api)
    monkeypatch.setitem(sys.modules, "win32gui", ModuleType("win32gui"))
    sys.modules.pop("mediaflow.desktop_windows", None)
    desktop_windows = importlib.import_module("mediaflow.desktop_windows")
    yield desktop_windows, win32api, mensagens
    sys.modules.pop("mediaflow.desktop_windows", None)


def _com(desktop_windows, ativa):
    objeto = object.__new__(desktop_windows.Bandeja)
    repositorio = SimpleNamespace(ativa=lambda: ativa)
    objeto.app = SimpleNamespace(state=SimpleNamespace(runtime=SimpleNamespace(repositorio=repositorio)))
    objeto.janela = 0
    return objeto


def test_sem_download_encerra_sem_perguntar(bandeja):
    desktop_windows, _, mensagens = bandeja
    assert _com(desktop_windows, None)._pode_encerrar()
    assert mensagens == []


def test_com_download_pergunta_e_respeita_a_resposta(bandeja):
    desktop_windows, win32api, mensagens = bandeja
    objeto = _com(desktop_windows, object())
    assert not objeto._pode_encerrar()
    win32api.resposta = sys.modules["win32con"].IDYES
    assert objeto._pode_encerrar()
    assert all(desktop_windows.AVISO_ANDAMENTO in m for m in mensagens)


def test_aviso_igual_ao_de_configuracoes(bandeja):
    from pathlib import Path
    desktop_windows, _, _ = bandeja
    js = Path(desktop_windows.__file__).parent / "static" / "js" / "configuracoes.js"
    assert desktop_windows.AVISO_ANDAMENTO in js.read_text(encoding="utf-8")
