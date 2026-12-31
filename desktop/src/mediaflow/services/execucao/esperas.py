"""Quantos downloads correm juntos e quanto esperar quando a rede cai ou a origem limita ou recusa.

A espera é da origem, não da tarefa: com a conexão fora, tentar a próxima da lista só gastaria a
playlist inteira em falhas. Depois dela, a vez é de quem tentou menos, e uma tarefa só desiste pelas
próprias tentativas. Nada aqui vai para o banco: ao reabrir o MediaFlow, a fila tenta de novo.
"""

import time
from collections.abc import Iterable
from dataclasses import dataclass
from uuid import UUID

from mediaflow.repositories.tarefas import LIMITE_ATIVAS
from mediaflow.services.motor.falhas import CodigoFalha

# Da mesma origem, menos: muitos pedidos juntos são o que faz uma plataforma limitar a conexão.
LIMITE_POR_ORIGEM = 2
# Por quanto tempo uma origem que limitou a conexão recebe um pedido por vez.
CAUTELA_S = 600.0
# Segundos até a próxima tentativa, conforme as falhas seguidas da origem; a última se repete.
ESPERAS = {
    CodigoFalha.REDE: (4, 15, 45, 120, 300, 600, 900),
    CodigoFalha.LIMITE: (45, 150, 420, 900),
    # Endereço negado no meio do caminho: duas novas consultas bastam para saber se era passageiro.
    CodigoFalha.RECUSA: (5, 30),
}
# Quem já recebia o arquivo recomeça do zero a cada queda: tenta menos vezes.
TENTATIVAS_COM_AVANCO = 4


@dataclass(frozen=True, slots=True)
class Espera:
    origem: str
    motivo: CodigoFalha
    # No relógio monotônico, como `Esperas.relogio`.
    ate: float
    seguidas: int


class Esperas:
    def __init__(self, relogio=time.monotonic):
        self.relogio = relogio
        self._origens: dict[str, Espera] = {}
        self._limitadas: dict[str, float] = {}
        # Falhas temporárias de cada tarefa ainda na fila.
        self.tentativas: dict[UUID, int] = {}

    def falhou(self, tarefa_id: UUID, origem: str, motivo: CodigoFalha, *, avancou: bool) -> bool:
        """Anota a falha temporária e diz se a tarefa volta para a fila. `avancou`: já recebia o arquivo."""
        agora = self.relogio()
        esperas = ESPERAS[motivo]
        if motivo == CodigoFalha.LIMITE:
            self._limitadas[origem] = agora
        atual = self._origens.get(origem)
        # Outra transferência da mesma queda não aumenta a espera.
        if atual is None or atual.motivo != motivo or atual.ate <= agora:
            seguidas = atual.seguidas if atual is not None and atual.motivo == motivo and not avancou else 0
            self._origens[origem] = Espera(origem, motivo, agora + esperas[min(seguidas, len(esperas) - 1)], seguidas + 1)
        feitas = self.tentativas.get(tarefa_id, 0) + 1
        if feitas > (min(TENTATIVAS_COM_AVANCO, len(esperas)) if avancou else len(esperas)):
            self.tentativas.pop(tarefa_id, None)
            return False
        self.tentativas[tarefa_id] = feitas
        return True

    def funcionou(self, tarefa_id: UUID, origem: str) -> None:
        self.tentativas.pop(tarefa_id, None)
        atual = self._origens.get(origem)
        # Uma transferência que já corria quando a origem limitou não prova que ela voltou.
        if atual is not None and not (atual.motivo == CodigoFalha.LIMITE and atual.ate > self.relogio()):
            del self._origens[origem]

    def esquecer(self, tarefa_id: UUID) -> None:
        self.tentativas.pop(tarefa_id, None)

    def paradas(self) -> list[Espera]:
        agora = self.relogio()
        return [e for e in self._origens.values() if e.ate > agora]

    def apressar(self) -> None:
        """A rede voltou ou alguém pediu para tentar já. O limite da plataforma continua valendo."""
        for origem, e in list(self._origens.items()):
            if e.motivo == CodigoFalha.REDE:
                self._origens[origem] = Espera(origem, e.motivo, self.relogio(), e.seguidas)

    def lotadas(self, em_curso: Iterable[str]) -> set[str]:
        """Origens que não podem começar outra agora: paradas ou já com o máximo em andamento."""
        em_curso = list(em_curso)
        agora = self.relogio()

        def vagas(origem):
            return 1 if agora - self._limitadas.get(origem, float("-inf")) < CAUTELA_S else LIMITE_POR_ORIGEM
        return {e.origem for e in self.paradas()} | {o for o in em_curso if em_curso.count(o) >= vagas(o)}


# Espaço para uma mídia de tamanho ainda desconhecido, além da margem de sempre.
RESERVA_DESCONHECIDA = 300 * 1024**2


def reserva(progresso) -> int:
    """O que ainda falta receber de uma transferência e mais uma cópia, para juntar as faixas ou converter."""
    if progresso is None or not progresso.bytes_totais:
        return RESERVA_DESCONHECIDA
    return max(progresso.bytes_totais - (progresso.bytes_transferidos or 0), 0) + progresso.bytes_totais


__all__ = ["ESPERAS", "LIMITE_ATIVAS", "LIMITE_POR_ORIGEM", "RESERVA_DESCONHECIDA", "Espera", "Esperas", "reserva"]
