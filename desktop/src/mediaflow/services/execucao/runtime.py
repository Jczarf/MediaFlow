"""Ciclo de vida do supervisor integrado ao servidor web."""

import logging
import os
import time
from pathlib import Path
from threading import Event, Lock, Thread

from mediaflow.repositories.tarefas import abrir_repositorio, listas_isoladas
from mediaflow.services.infraestrutura.privado import preparar_diretorio
from mediaflow.services.infraestrutura.prontidao import aviso_espaco, aviso_lista, avisos, diagnosticar
from mediaflow.services.infraestrutura.transferencia import Transferencias
from mediaflow.services.execucao.supervisor import SupervisorDownloads

logger = logging.getLogger(__name__)

# Reinício com espera exponencial; um período estável zera a espera.
REINICIO_INICIAL_S = 1.0
REINICIO_MAXIMO_S = 60.0
PERIODO_ESTAVEL_S = 60.0


class RuntimeDownloads:
    def __init__(self, dados: Path, fabrica=SupervisorDownloads, *, autorizado):
        preparar_diretorio(dados)
        self.repositorio = abrir_repositorio(dados / "tarefas.sqlite3")
        self._fabrica = fabrica
        self._autorizado = autorizado
        self._destino_padrao = dados / "downloads"
        # Falha na inicialização é imediata e visível: o servidor não sobe.
        self.supervisor = fabrica(self.repositorio, self._destino_padrao)
        # Transferência da biblioteca para a pasta atual (uma por vez, cancelável).
        self.transferencias = Transferencias()
        self._trava_diagnostico = Lock()
        self._problemas = []
        self._validade_diagnostico = 0.0
        self._parar = Event()
        self._reiniciando = Event()
        self.reinicios = 0
        self._thread_supervisor = Thread(target=self._executar, name="mediaflow-supervisor")
        self._thread_supervisor.start()

    def _ciclos(self):
        while not self._parar.is_set():
            self._retomar_destino()
            self.supervisor.ciclo(reservar=self._autorizado() and not self.problemas())
            self._parar.wait(0.1)

    def _retomar_destino(self):
        """O disco da pasta escolhida voltou: usa-a de novo, sem precisar reabrir o MediaFlow."""
        caminho = self.supervisor.destino_indisponivel
        if caminho and Path(caminho).is_dir():
            self.supervisor.encerrar()
            self.supervisor = self._fabrica(self.repositorio, self._destino_padrao)

    def _descartar(self):
        try:
            self.supervisor.abandonar()
        except Exception:
            logger.exception("Supervisor anterior não pôde ser descartado; reinício aguardará o bloqueio.")

    def _reiniciar(self, espera):
        """Tenta criar um supervisor novo até conseguir ou receber o pedido de parada."""
        while not self._parar.wait(espera):
            try:
                self.supervisor = self._fabrica(self.repositorio, self._destino_padrao)
                logger.warning("Supervisor reiniciado (reinício %d).", self.reinicios)
                return espera
            except Exception:
                espera = min(espera * 2, REINICIO_MAXIMO_S)
                logger.exception("Falha ao reiniciar o supervisor; nova tentativa em %g s.", espera)
        return espera

    def _executar(self):
        espera = REINICIO_INICIAL_S
        try:
            while not self._parar.is_set():
                inicio = time.monotonic()
                try:
                    self._ciclos()
                    return
                except Exception:
                    logger.exception("Supervisor interrompido por falha interna; reiniciando.")
                if time.monotonic() - inicio >= PERIODO_ESTAVEL_S:
                    espera = REINICIO_INICIAL_S
                self.reinicios += 1
                self._reiniciando.set()
                try:
                    self._descartar()
                    espera = min(self._reiniciar(espera) * 2, REINICIO_MAXIMO_S)
                finally:
                    self._reiniciando.clear()
        finally:
            self._parar.set()
            try:
                self.supervisor.encerrar()
            except Exception:
                logger.exception("Falha ao encerrar o supervisor.")
                self._descartar()

    def ativo(self):
        return self._thread_supervisor.is_alive() and not self._parar.is_set() and not self._reiniciando.is_set()

    def reiniciando(self):
        return self._reiniciando.is_set() and not self._parar.is_set()

    def problemas(self):
        with self._trava_diagnostico:
            if time.monotonic() >= self._validade_diagnostico:
                self._problemas = diagnosticar()
                self._validade_diagnostico = time.monotonic() + 30
            problemas = list(self._problemas)
        salvo = self.supervisor.destino_indisponivel
        if salvo is not None:
            problemas.append(
                f"A pasta de downloads escolhida não está disponível: {salvo}. Conecte o disco ou escolha outra pasta em Configurações."
                if salvo else "A pasta de downloads salva não pôde ser lida. Escolha a pasta de novo em Configurações.")
            return problemas
        destino = self.supervisor.destino
        if not destino.is_dir() or not os.access(destino, os.W_OK | os.X_OK):
            problemas.append("Diretório de downloads indisponível para escrita.")
        return problemas

    def avisos(self):
        """Não bloqueiam downloads; calculados localmente, sem rede."""
        return avisos() + aviso_espaco(self.supervisor.destino) + aviso_lista(
            listas_isoladas(self.repositorio.caminho), self.supervisor.destino)

    def pronto(self):
        return self._autorizado() and self.ativo() and not self.problemas()

    def destino_atual(self):
        """Pasta de downloads em uso, ou None se a salva está indisponível."""
        supervisor = self.supervisor
        return None if supervisor.destino_indisponivel is not None else supervisor.destino

    def encerrar(self):
        # Cancelamento cooperativo: o arquivo em cópia é descartado e o original fica.
        self.transferencias.encerrar()
        self._parar.set()
        self._thread_supervisor.join(timeout=20)
        if self._thread_supervisor.is_alive():
            raise RuntimeError("Supervisor não encerrou.")
