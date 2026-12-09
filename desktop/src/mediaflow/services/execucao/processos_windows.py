"""Execução no Windows: pipe herdado, exclusão por arquivo e Job Objects."""

import errno
import msvcrt
import os
import subprocess
from uuid import uuid4

import pywintypes
import win32api
import win32con
import win32job
import win32pipe
import winerror

from mediaflow.services.infraestrutura.privado import caminho_redirecionado, proteger_arquivo


def bloquear(caminho):
    if caminho_redirecionado(caminho):
        raise OSError("Bloqueio de tarefas redirecionado.")
    fd = os.open(caminho, os.O_CREAT | os.O_RDWR | os.O_BINARY, 0o600)
    try:
        proteger_arquivo(caminho)
        try:
            msvcrt.locking(fd, msvcrt.LK_NBLCK, 1)
        except OSError as erro:
            if erro.errno in (errno.EACCES, errno.EAGAIN, errno.EDEADLK):
                raise BlockingIOError("Banco já está em uso.") from erro
            raise
        return fd
    except BaseException:
        os.close(fd)
        raise


def _nome(identidade):
    # Uma segunda sessão do mesmo usuário deve encontrar a execução anterior.
    return f"Global\\MediaFlow-{identidade.hex}"


def _vivo(handle):
    dados = win32job.QueryInformationJobObject(handle, win32job.JobObjectBasicAccountingInformation)
    return dados["ActiveProcesses"] > 0


class Job:
    def __init__(self):
        self.id = uuid4()
        self.handle = win32job.CreateJobObject(None, _nome(self.id))
        try:
            limites = win32job.QueryInformationJobObject(self.handle, win32job.JobObjectExtendedLimitInformation)
            limites["BasicLimitInformation"]["LimitFlags"] |= win32job.JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE
            win32job.SetInformationJobObject(self.handle, win32job.JobObjectExtendedLimitInformation, limites)
        except BaseException:
            self.fechar()
            raise

    def associar(self, processo):
        # O worker ainda está retido no gate e não pode iniciar descendentes.
        acesso = win32con.PROCESS_SET_QUOTA | win32con.PROCESS_TERMINATE
        handle = win32api.OpenProcess(acesso, False, processo.pid)
        try:
            win32job.AssignProcessToJobObject(self.handle, handle)
        finally:
            handle.Close()

    def vivo(self):
        return _vivo(self.handle)

    def encerrar(self):
        if self.vivo():
            win32job.TerminateJobObject(self.handle, 1)

    def fechar(self):
        self.handle.Close()


def job_vivo(identidade):
    try:
        handle = win32job.OpenJobObject(win32job.JOB_OBJECT_QUERY, False, _nome(identidade))
    except pywintypes.error as erro:
        if erro.winerror == winerror.ERROR_FILE_NOT_FOUND:
            return False
        raise
    try:
        return _vivo(handle)
    finally:
        handle.Close()


def iniciar(comando, escrita):
    handle = msvcrt.get_osfhandle(escrita)
    startup = subprocess.STARTUPINFO(lpAttributeList={"handle_list": [handle]})
    os.set_handle_inheritable(handle, True)
    try:
        return subprocess.Popen(
            comando(handle), stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL, close_fds=True, startupinfo=startup,
            creationflags=subprocess.CREATE_NO_WINDOW,
        )
    finally:
        os.set_handle_inheritable(handle, False)


def ler(leitura, limite):
    try:
        _, disponivel, _ = win32pipe.PeekNamedPipe(msvcrt.get_osfhandle(leitura), 0)
    except pywintypes.error as erro:
        if erro.winerror == winerror.ERROR_BROKEN_PIPE:
            return b""
        raise
    if not disponivel:
        raise BlockingIOError
    return os.read(leitura, min(disponivel, limite))
