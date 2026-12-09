"""Entrada do aplicativo gráfico no Windows: nenhuma falha de abertura pode ser muda.

O pythonw não tem terminal. Uma DLL ausente ou um módulo que não carrega
derrubaria o processo antes de qualquer janela; aqui a falha vira uma
mensagem e fica registrada em `logs/abertura.log`. Só depende da biblioteca
padrão até o restante ser importado com sucesso.
"""

import os
import platform
import re
import sys
import traceback
from datetime import datetime
from pathlib import Path

# O lançador (MediaFlow.exe) não mostra a mensagem genérica quando esta saída indica que já houve uma.
FALHA_JA_EXPLICADA = 3
TAMANHO_MAXIMO = 256 * 1024


def caminho_registro_abertura(dados: Path) -> Path:
    return Path(dados) / "logs" / "abertura.log"


def _dados() -> Path:
    if os.environ.get("MEDIAFLOW_DATA_DIR"):
        return Path(os.environ["MEDIAFLOW_DATA_DIR"])
    local = os.environ.get("LOCALAPPDATA") or Path.home() / "AppData" / "Local"
    return Path(local) / "MediaFlow"


def registrar_falha(detalhe: str) -> Path | None:
    """Acrescenta a falha ao registro de abertura; devolve o caminho, ou None se não foi possível gravar."""
    caminho = caminho_registro_abertura(_dados())
    try:
        caminho.parent.mkdir(parents=True, exist_ok=True)
        modo = "w" if caminho.exists() and caminho.stat().st_size > TAMANHO_MAXIMO else "a"
        with caminho.open(modo, encoding="utf-8") as arquivo:
            arquivo.write(f"{datetime.now().astimezone().isoformat(timespec='seconds')} "
                          f"{platform.platform()} {platform.machine()} Python {sys.version.split()[0]}\n"
                          f"{detalhe.rstrip()}\n\n")
    except OSError:
        return None
    return caminho


def resumir(saida: str) -> str:
    """As linhas úteis da saída de erro: sem pilha, cores do terminal, prefixos nem avisos que só apontam para cima."""
    saida = re.sub(r"\x1b\[[0-9;]*m", "", saida)
    linhas = [re.sub(r"^(?:ERROR:\s*)?(?:ValueError:\s*)?", "", linha).strip() for linha in saida.splitlines()
              if linha.strip() and not linha.startswith((" ", "\t", "Traceback"))
              and not re.match(r"ERROR:\s*(Traceback|Application startup failed)", linha)
              and "Veja a mensagem acima" not in linha]
    return "\n".join(linhas[-3:]) or "Não foi possível iniciar o MediaFlow."


def mostrar(mensagem: str, registro: Path | None) -> None:
    import ctypes
    if registro is not None:
        mensagem += f"\n\nDetalhes para o suporte:\n{registro}"
    ctypes.windll.user32.MessageBoxW(0, mensagem, "MediaFlow", 0x10)


def iniciar() -> int:
    try:
        from mediaflow.desktop_windows import iniciar as abrir
        return abrir()
    except Exception as erro:
        registro = registrar_falha(traceback.format_exc())
        mostrar(f"Não foi possível abrir o MediaFlow ({type(erro).__name__}). "
                "Reinstale o aplicativo; se continuar, envie os detalhes ao suporte.", registro)
        return FALHA_JA_EXPLICADA


if __name__ == "__main__":
    raise SystemExit(iniciar())
