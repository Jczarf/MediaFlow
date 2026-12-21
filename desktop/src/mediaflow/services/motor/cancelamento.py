"""Cancelamento cooperativo de uma consulta.

A rota cria um `Cancelamento` por pedido, com o prazo da consulta, e o aciona
quando o navegador desiste (conexão fechada) ou quando o prazo acaba. Nenhuma
thread é interrompida à força: o motor confere o sinal nos pontos em que pode
parar sem deixar nada pela metade e encerra com `ConsultaCancelada`.

Pontos conferidos:
- antes de cada salto do resolvedor de compartilhamento; durante o salto, o
  cancelamento desliga o socket (shutdown), o que desbloqueia a leitura;
- antes de cada requisição do yt-dlp (`urlopen`), inclusive novas tentativas;
- antes de cada leitura da inspeção de codecs.

Cada chamada bloqueante recebe como tempo-limite o menor entre o seu e o prazo
restante. Limites: uma requisição do yt-dlp já em andamento termina pelo
próprio tempo-limite (até 15 s, ou o prazo restante); a resolução DNS
(getaddrinfo) não tem tempo-limite; o FFprobe da inspeção (arquivo local, até
12 s) e o Node.js que o yt-dlp usa nos desafios do YouTube não são
interrompidos. Nenhum deles inicia outra conexão depois do cancelamento.
"""

import socket
import threading
import time
from collections.abc import Callable, Iterator
from contextlib import contextmanager

from mediaflow.exceptions import ConsultaCancelada


class Cancelamento:
    """Sinal de uma única consulta. Sem prazo e sem `cancelar()`, nunca interrompe."""

    def __init__(self, prazo: float | None = None, *, relogio: Callable[[], float] = time.monotonic):
        self._relogio = relogio
        self._fim = None if prazo is None else relogio() + prazo
        self._evento = threading.Event()
        self._trava = threading.Lock()
        self._acoes: list[Callable[[], None]] = []

    def cancelar(self) -> None:
        with self._trava:
            if self._evento.is_set():
                return
            self._evento.set()
            acoes, self._acoes = self._acoes, []
        for acao in acoes:
            acao()

    @property
    def cancelado(self) -> bool:
        return self._evento.is_set() or (self._fim is not None and self._relogio() >= self._fim)

    def conferir(self) -> None:
        if self.cancelado:
            raise ConsultaCancelada("Consulta cancelada.")

    def limite(self, maximo: float) -> float:
        """Tempo-limite de uma chamada bloqueante: `maximo`, sem passar do prazo."""
        self.conferir()
        return maximo if self._fim is None else min(maximo, self._fim - self._relogio())

    @contextmanager
    def ao_cancelar(self, acao: Callable[[], None]) -> Iterator[None]:
        """Executa `acao` (em outra thread) se o cancelamento chegar durante o bloco."""
        with self._trava:
            registrada = not self._evento.is_set()
            if registrada:
                self._acoes.append(acao)
        try:
            self.conferir()
            yield
        finally:
            with self._trava:
                if registrada and acao in self._acoes:
                    self._acoes.remove(acao)


def desligar(sock: socket.socket | None) -> None:
    """Desbloqueia leituras e escritas pendentes sem fechar o descritor (o dono fecha)."""
    if sock is None:
        return
    try:
        # O shutdown do socket bruto: o de SSLSocket descarta o estado TLS usado pela outra thread.
        socket.socket.shutdown(sock, socket.SHUT_RDWR)
    except OSError:
        pass
