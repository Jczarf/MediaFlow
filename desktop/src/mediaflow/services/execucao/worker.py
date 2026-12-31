"""Processo de execução: não escreve no banco nem decide estados terminais."""

import json
import os
import signal
import sys
from dataclasses import asdict
from pathlib import Path
from threading import Thread
from uuid import UUID

from mediaflow.services.motor.download import executar_download
from mediaflow.services.motor.falhas import classificar
from mediaflow.domain.tarefas import Trecho


def executar_worker(tarefa_id, url, formato_id, destino, publicar, trecho=None, reservado=0):
    # O trecho e a reserva só vão quando existem: a chamada da mídia inteira fica como sempre foi.
    extras = {"trecho": trecho} if trecho is not None else {}
    if reservado:
        extras["reservado"] = reservado
    resultado = executar_download(
        url, formato_id, destino, tarefa_id=tarefa_id, **extras,
        publicar_evento=lambda evento: publicar({
            "tipo": "evento", "evento": {
                **asdict(evento),
                "tarefa_id": str(evento.tarefa_id),
                "instante": evento.instante.isoformat(),
                "estado": evento.estado.value,
            },
        }),
    )
    publicar({
        "tipo": "resultado", "formato_id": resultado.formato_id,
        "formato_efetivo": resultado.formato_efetivo or resultado.formato_id,
        "tamanho_bytes": resultado.tamanho_bytes,
    })


def _vigiar_supervisor():
    # O pipe de controle permanece aberto durante toda a execução.
    # EOF significa que o supervisor morreu ou abandonou a execução.
    os.read(0, 1)
    os.killpg(os.getpgrp(), signal.SIGKILL)


def main():
    tarefa_id, url, formato_id, trecho, reservado, destino, fd, _lock_fd = sys.argv[1:]
    windows = sys.platform == "win32"
    if windows:
        import msvcrt
        if _lock_fd != "-":
            raise RuntimeError("Worker exige o protocolo Windows.")
        fd = msvcrt.open_osfhandle(int(fd), os.O_WRONLY | os.O_BINARY)
    else:
        if os.getpid() != os.getpgrp() or os.getpid() != os.getsid(0):
            raise RuntimeError("Worker exige sessão isolada.")
        fd = int(fd)
        os.set_inheritable(int(_lock_fd), False)
    os.set_inheritable(fd, False)
    with os.fdopen(fd, "w", encoding="utf-8", buffering=1, newline="\n") as saida:
        # Não iniciar I/O de mídia até o supervisor registrar o grupo.
        if os.read(0, 1) != b"1":
            return 2
        if not windows:
            # No Windows, fechar o último handle do Job encerra o worker e descendentes.
            Thread(target=_vigiar_supervisor, daemon=True).start()

        def publicar(mensagem):
            saida.write(json.dumps(mensagem, allow_nan=False) + "\n")
            saida.flush()

        try:
            executar_worker(UUID(tarefa_id), url, formato_id, Path(destino), publicar,
                            Trecho.do_argumento(trecho), int(reservado))
        except Exception as erro:
            # Somente um código fixo cruza o IPC: nunca URLs, credenciais ou traceback.
            try:
                publicar({"tipo": "erro", "codigo": classificar(erro).value})
            except OSError:
                pass
            return 1
        return 0


if __name__ == "__main__":
    raise SystemExit(main())
