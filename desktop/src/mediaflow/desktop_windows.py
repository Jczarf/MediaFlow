"""Ícone da bandeja e ciclo de vida do aplicativo gráfico para Windows."""

from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import os
from pathlib import Path
import sys
import traceback
from threading import Thread

import win32api
import win32con
import win32gui

from mediaflow.__main__ import endereco_autorizado, main
from mediaflow.abertura_windows import FALHA_JA_EXPLICADA, mostrar, registrar_falha, resumir
from mediaflow.services.infraestrutura import janela

CLASSE = "MediaFlow.Tray"
AVISO_BANDEJA = win32con.WM_APP + 1
ABRIR = 1
ENCERRAR = 2
# O mesmo texto de Configurações → Encerrar o MediaFlow.
AVISO_ANDAMENTO = "O que está baixando agora será interrompido. Depois, use “Tentar novamente” na fila."


class Bandeja:
    def __init__(self, servidor, app, endereco):
        self.servidor = servidor
        self.app = app
        self.endereco = endereco
        self.explorer_reiniciado = win32gui.RegisterWindowMessage("TaskbarCreated")
        arquivo = Path(__file__).parent / "static" / "favicon.ico"
        self.icone = win32gui.LoadImage(0, str(arquivo), win32con.IMAGE_ICON, 0, 0,
                                       win32con.LR_LOADFROMFILE | win32con.LR_DEFAULTSIZE)
        classe = win32gui.WNDCLASS()
        classe.hInstance = win32api.GetModuleHandle(None)
        classe.lpszClassName = CLASSE
        classe.lpfnWndProc = self._mensagem
        try:
            win32gui.RegisterClass(classe)
            self.janela = win32gui.CreateWindow(
                CLASSE, "MediaFlow", 0, 0, 0, 0, 0, 0, 0, classe.hInstance, None,
            )
        except Exception:
            win32gui.DestroyIcon(self.icone)
            raise

    def _adicionar_icone(self):
        flags = win32gui.NIF_ICON | win32gui.NIF_MESSAGE | win32gui.NIF_TIP
        win32gui.Shell_NotifyIcon(
            win32gui.NIM_ADD, (self.janela, 0, flags, AVISO_BANDEJA, self.icone, "MediaFlow"),
        )

    def _abrir(self):
        if self.servidor.started and not self.servidor.should_exit:
            # Fora do laço de mensagens: a abertura espera a resposta do navegador.
            Thread(target=janela.abrir, daemon=True,
                   args=(endereco_autorizado(self.endereco, self.app.state.token), self.app.state.dados)).start()

    def _menu(self):
        menu = win32gui.CreatePopupMenu()
        try:
            win32gui.AppendMenu(menu, win32con.MF_STRING, ABRIR, "Abrir o MediaFlow")
            win32gui.AppendMenu(menu, win32con.MF_STRING, ENCERRAR, "Encerrar o MediaFlow")
            x, y = win32gui.GetCursorPos()
            win32gui.SetForegroundWindow(self.janela)
            selecao = win32gui.TrackPopupMenu(
                menu, win32con.TPM_RETURNCMD | win32con.TPM_RIGHTBUTTON, x, y, 0, self.janela, None,
            )
            win32gui.PostMessage(self.janela, win32con.WM_NULL, 0, 0)
        finally:
            win32gui.DestroyMenu(menu)
        if selecao == ABRIR:
            self._abrir()
        elif selecao == ENCERRAR and self._pode_encerrar():
            self.servidor.should_exit = True

    def _pode_encerrar(self):
        """Como em Configurações: com um download em andamento, pergunta antes de interrompê-lo."""
        try:
            ativa = self.app.state.runtime.repositorio.ativa()
        except Exception:
            ativa = None
        if ativa is None:
            return True
        resposta = win32api.MessageBox(
            self.janela, f"{AVISO_ANDAMENTO}\n\nEncerrar o MediaFlow assim mesmo?", "MediaFlow",
            win32con.MB_YESNO | win32con.MB_ICONWARNING | win32con.MB_DEFBUTTON2 | win32con.MB_SETFOREGROUND,
        )
        return resposta == win32con.IDYES

    def _mensagem(self, janela, mensagem, wparam, lparam):
        if mensagem == AVISO_BANDEJA:
            if lparam == win32con.WM_RBUTTONUP:
                self._menu()
            elif lparam == win32con.WM_LBUTTONDBLCLK:
                self._abrir()
            return 0
        if mensagem == win32con.WM_CLOSE:
            self.servidor.should_exit = True
            return 0
        if mensagem == self.explorer_reiniciado:
            self._adicionar_icone()
            return 0
        return win32gui.DefWindowProc(janela, mensagem, wparam, lparam)

    def executar(self):
        thread = Thread(target=self.servidor.run, name="mediaflow-servidor")
        try:
            self._adicionar_icone()
            thread.start()
            while thread.is_alive():
                win32gui.PumpWaitingMessages()
                thread.join(0.1)
        finally:
            if thread.is_alive():
                self.servidor.should_exit = True
                thread.join()
            try:
                win32gui.Shell_NotifyIcon(win32gui.NIM_DELETE, (self.janela, 0))
            finally:
                win32gui.DestroyWindow(self.janela)
                win32gui.DestroyIcon(self.icone)


def executar_servidor(servidor, app, endereco):
    Bandeja(servidor, app, endereco).executar()


def iniciar():
    pasta_bin = Path(sys.executable).parent.parent / "bin"
    os.environ["PATH"] = str(pasta_bin) + os.pathsep + os.environ.get("PATH", "")
    os.environ["MEDIAFLOW_PACOTE_NATIVO"] = "1"
    # pythonw não tem stderr. Guarde a mensagem acionável do CLI para a janela de erro.
    erros = StringIO()
    with open(os.devnull, "w", encoding="utf-8") as saida, redirect_stdout(saida), redirect_stderr(erros):
        try:
            codigo = main([], executar_servidor=executar_servidor)
        except Exception:
            erros.write("\n" + traceback.format_exc())
            codigo = 1
    if codigo:
        saida = erros.getvalue()
        mostrar(resumir(saida), registrar_falha(saida or "Sem mensagem."))
        return FALHA_JA_EXPLICADA
    return 0


if __name__ == "__main__":
    raise SystemExit(iniciar())
