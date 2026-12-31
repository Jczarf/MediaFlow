"""Abertura da interface em janela própria: só com o navegador padrão, e com a aba como saída."""

import os
import sys
from types import SimpleNamespace

import pytest

from mediaflow.services.infraestrutura import janela

ENDERECO = "http://127.0.0.1:8000/?token=abc"
so_linux = pytest.mark.skipif(os.name == "nt", reason="Atalhos .desktop são do Linux.")


def _programa(pasta, nome, corpo):
    pasta.mkdir(parents=True, exist_ok=True)
    arquivo = pasta / nome
    arquivo.write_text(f"#!/bin/sh\n{corpo}\n", encoding="utf-8")
    arquivo.chmod(0o755)
    return arquivo


@pytest.fixture
def sistema(tmp_path, monkeypatch):
    """Um computador de mentira, com o navegador padrão que o teste escolher."""
    abas = []
    monkeypatch.setattr("webbrowser.open", abas.append)
    monkeypatch.delenv("BROWSER", raising=False)
    monkeypatch.setenv("PATH", f"{tmp_path / 'bin'}{os.pathsep}/usr/bin{os.pathsep}/bin")
    monkeypatch.setenv("XDG_DATA_HOME", str(tmp_path / "dados"))
    monkeypatch.setenv("XDG_DATA_DIRS", str(tmp_path / "sistema"))
    pedido = tmp_path / "pedido"

    def instalar(atalho, *, saida=0, execucao=None):
        navegador = _programa(tmp_path / "bin", "navegador", f'printf "%s\\n" "$@" > "{pedido}"\nexit {saida}')
        _programa(tmp_path / "bin", "xdg-settings", f'echo "{atalho}"')
        pasta = tmp_path / "dados" / "applications"
        pasta.mkdir(parents=True, exist_ok=True)
        (pasta / atalho).write_text(
            f"[Desktop Entry]\nName=Navegador\nExec={execucao or f'{navegador} %U'}\n\n"
            f"[Desktop Action nova]\nExec={navegador} --incognito\n", encoding="utf-8")
    return SimpleNamespace(instalar=instalar, abas=abas, dados=tmp_path,
                           pedido=lambda: pedido.read_text().splitlines() if pedido.exists() else None)


@so_linux
@pytest.mark.parametrize("atalho", ["google-chrome.desktop", "com.brave.Browser.desktop", "microsoft-edge.desktop",
                                    "chromium_chromium.desktop", "helium.desktop", "vivaldi-stable.desktop"])
def test_familia_do_chrome_abre_em_janela(sistema, atalho):
    sistema.instalar(atalho)
    janela.abrir(ENDERECO, sistema.dados)
    assert sistema.pedido() == [f"--app={ENDERECO}"]
    assert sistema.abas == []


@so_linux
def test_outro_navegador_abre_em_aba(sistema):
    sistema.instalar("firefox.desktop")
    janela.abrir(ENDERECO, sistema.dados)
    assert sistema.pedido() is None and sistema.abas == [ENDERECO]


@so_linux
def test_janela_recusada_vira_aba(sistema):
    sistema.instalar("google-chrome.desktop", saida=1)
    janela.abrir(ENDERECO, sistema.dados)
    assert sistema.pedido() and sistema.abas == [ENDERECO]


@so_linux
def test_preferencia_pela_aba(sistema):
    sistema.instalar("google-chrome.desktop")
    assert janela.janela_preferida(sistema.dados)
    janela.salvar_preferencia(sistema.dados, False)
    janela.abrir(ENDERECO, sistema.dados)
    assert sistema.pedido() is None and sistema.abas == [ENDERECO]


@so_linux
def test_variavel_browser_vale_mais_que_o_sistema(sistema, tmp_path, monkeypatch):
    sistema.instalar("google-chrome.desktop")
    monkeypatch.setenv("BROWSER", "firefox")
    assert janela.comando_do_navegador() is None
    chromium = _programa(tmp_path / "bin", "chromium", "exit 0")
    monkeypatch.setenv("BROWSER", str(chromium))
    assert janela.comando_do_navegador() == [str(chromium)]


@so_linux
@pytest.mark.parametrize("resposta", ["", "../../chrome.desktop", "google-chrome.desktop"])
def test_sem_atalho_utilizavel(sistema, tmp_path, resposta):
    # Nada configurado, resposta com caminho e atalho que não existe mais.
    for consulta in ("xdg-settings", "xdg-mime"):
        _programa(tmp_path / "bin", consulta, f'echo "{resposta}"')
    assert janela.comando_do_navegador() is None


@so_linux
def test_atalho_do_flatpak_perde_os_marcadores(monkeypatch):
    monkeypatch.setattr(janela.shutil, "which", lambda nome: nome)
    assert janela.comando_do_atalho(
        "[Desktop Entry]\nExec=/usr/bin/flatpak run --command=/app/bin/chrome --file-forwarding "
        "com.google.Chrome @@u %U @@\n",
    ) == ["/usr/bin/flatpak", "run", "--command=/app/bin/chrome", "--file-forwarding", "com.google.Chrome"]
    assert janela.comando_do_atalho('[Desktop Entry]\nExec="/opt/meu navegador/chrome" %u') == ["/opt/meu navegador/chrome"]
    assert janela.comando_do_atalho("[Desktop Entry]\nName=Sem comando\n") is None


def test_comando_do_registro_do_windows(monkeypatch):
    monkeypatch.setattr(janela.Path, "is_file", lambda self: True)
    chrome = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
    assert janela.comando_do_registro(f'"{chrome}" --single-argument %1') == [chrome]
    assert janela.comando_do_registro(r"C:\Edge\msedge.exe -- %1") == [r"C:\Edge\msedge.exe"]
    # A pasta não conta: o que vale é o nome do programa.
    assert janela.comando_do_registro(r'"C:\Chrome antigo\firefox.exe" -osint -url "%1"') is None
    assert janela.comando_do_registro("") is None


def test_navegador_que_continua_aberto_nao_abre_aba(monkeypatch, tmp_path):
    abas = []
    monkeypatch.setattr("webbrowser.open", abas.append)
    monkeypatch.setattr(janela, "ESPERA_PELA_RECUSA", 0.1)
    monkeypatch.setattr(janela, "comando_do_navegador",
                        lambda: [sys.executable, "-c", "import time; time.sleep(1)"])
    janela.abrir(ENDERECO, tmp_path)
    assert abas == []


def test_programa_que_sumiu_vira_aba(monkeypatch, tmp_path):
    abas = []
    monkeypatch.setattr("webbrowser.open", abas.append)
    monkeypatch.setattr(janela, "comando_do_navegador", lambda: [str(tmp_path / "nao-existe")])
    janela.abrir(ENDERECO, tmp_path)
    assert abas == [ENDERECO]
