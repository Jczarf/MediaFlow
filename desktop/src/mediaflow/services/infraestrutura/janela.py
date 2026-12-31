"""Abertura da interface: em janela própria ou numa aba do navegador padrão.

Os navegadores da família do Chrome abrem um endereço numa janela sem abas nem
barra de endereço (`--app`). A janela usa o mesmo perfil da pessoa, então tema,
ponto em que cada vídeo parou e demais preferências são os da aba. Só o navegador
padrão é usado: com o Firefox, ou se algo falhar, a interface abre numa aba.
"""

import logging
import os
import re
import shlex
import shutil
import subprocess
import webbrowser
from pathlib import Path

from mediaflow.services.infraestrutura.privado import gravar_json, ler_json

logger = logging.getLogger(__name__)

ARQUIVO = "preferencia-janela.json"
# Vale para o nome do atalho no Linux (google-chrome.desktop, com.brave.Browser.desktop) e do programa no Windows.
FAMILIA = re.compile(r"chrome|chromium|msedge|microsoft[-.]edge|brave|vivaldi|helium|thorium", re.IGNORECASE)
# Um navegador que recusa o pedido sai logo; aberto, continua ou passa o pedido adiante e sai com 0.
ESPERA_PELA_RECUSA = 1.5


def janela_preferida(dados: Path) -> bool:
    return ler_json(Path(dados) / ARQUIVO).get("janela") is not False


def salvar_preferencia(dados: Path, janela: bool) -> None:
    gravar_json(Path(dados) / ARQUIVO, {"janela": janela})


def comando_do_navegador() -> list[str] | None:
    """Comando do navegador padrão, se ele abre janelas próprias; None nos demais casos."""
    try:
        return _comando_windows() if os.name == "nt" else _comando_linux()
    except (OSError, ValueError, subprocess.SubprocessError):
        logger.debug("Navegador padrão não identificado.", exc_info=True)
        return None


def _comando_windows():
    import winreg
    escolha = r"Software\Microsoft\Windows\Shell\Associations\UrlAssociations\http\UserChoice"
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, escolha) as chave:
        programa = winreg.QueryValueEx(chave, "ProgId")[0]
    with winreg.OpenKey(winreg.HKEY_CLASSES_ROOT, rf"{programa}\shell\open\command") as chave:
        return comando_do_registro(winreg.QueryValueEx(chave, None)[0])


def comando_do_registro(linha: str) -> list[str] | None:
    """`"C:\\…\\chrome.exe" --single-argument %1` → só o programa: os argumentos são para abrir abas."""
    achado = re.match(r'\s*(?:"([^"]+\.exe)"|(\S+\.exe))', linha, re.IGNORECASE)
    if achado is None:
        return None
    programa = achado[1] or achado[2]
    if not FAMILIA.search(programa.rsplit("\\", 1)[-1]) or not Path(programa).is_file():
        return None
    return [programa]


def _comando_linux():
    # BROWSER é uma escolha explícita: vale mais que o navegador do sistema, como no módulo webbrowser.
    escolhido = os.environ.get("BROWSER", "").split(os.pathsep)[0]
    if escolhido:
        partes = shlex.split(escolhido)
        if len(partes) == 1 and FAMILIA.search(Path(partes[0]).name) and shutil.which(partes[0]):
            return partes
        return None
    atalho = _atalho_padrao()
    if not atalho or not FAMILIA.search(atalho):
        return None
    casa = os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share"
    sistema = os.environ.get("XDG_DATA_DIRS") or "/usr/local/share:/usr/share"
    # Fora de uma sessão completa, os atalhos do Flatpak e do Snap podem não estar em XDG_DATA_DIRS.
    pastas = [casa, *sistema.split(":"), Path.home() / ".local/share/flatpak/exports/share",
              "/var/lib/flatpak/exports/share", "/var/lib/snapd/desktop"]
    for pasta in filter(None, pastas):
        arquivo = Path(pasta) / "applications" / atalho
        if arquivo.is_file():
            return comando_do_atalho(arquivo.read_text(encoding="utf-8", errors="replace"))
    return None


def _atalho_padrao():
    for consulta in (["xdg-settings", "get", "default-web-browser"],
                     ["xdg-mime", "query", "default", "x-scheme-handler/http"]):
        if shutil.which(consulta[0]) is None:
            continue
        resposta = subprocess.run(consulta, stdin=subprocess.DEVNULL, capture_output=True, text=True,
                                  errors="replace", timeout=5, check=False).stdout.strip()
        # Só o nome do atalho: nada de caminhos.
        if re.fullmatch(r"[^/\s]+\.desktop", resposta):
            return resposta
    return None


def comando_do_atalho(texto: str) -> list[str] | None:
    """A linha Exec principal, sem os marcadores de endereço (`%U` e os `@@u … @@` do Flatpak)."""
    principal = re.search(r"^\[Desktop Entry\]$(.*?)(?=^\[|\Z)", texto, re.MULTILINE | re.DOTALL)
    linha = re.search(r"^Exec\s*=\s*(.+)$", principal[1], re.MULTILINE) if principal else None
    if linha is None:
        return None
    partes = [parte.replace("%%", "%") for parte in shlex.split(linha[1])
              if not re.fullmatch(r"%[a-zA-Z]|@@[a-z]?", parte)]
    return partes if partes and shutil.which(partes[0]) else None


def _abrir_janela(endereco: str) -> bool:
    comando = comando_do_navegador()
    if comando is None:
        return False
    try:
        processo = subprocess.Popen([*comando, f"--app={endereco}"], stdin=subprocess.DEVNULL,
                                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                                    # Ctrl+C no terminal encerra o MediaFlow, e não o navegador.
                                    start_new_session=os.name != "nt", close_fds=True)
    except OSError:
        return False
    try:
        return processo.wait(ESPERA_PELA_RECUSA) == 0
    except subprocess.TimeoutExpired:
        return True


def abrir(endereco: str, dados: Path) -> None:
    """Abre a interface do jeito escolhido em Configurações."""
    if not (janela_preferida(dados) and _abrir_janela(endereco)):
        webbrowser.open(endereco)
