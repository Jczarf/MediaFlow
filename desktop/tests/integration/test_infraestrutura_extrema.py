"""Falhas de armazenamento, pausa de processo e queda na publicação."""
import errno
import os
import signal
import sqlite3
import subprocess
import sys
import time

import pytest

from mediaflow.domain.tarefas import EstadoTarefa as E
from mediaflow.services.motor.falhas import CodigoFalha, MENSAGENS
from test_supervisor import SupervisorTeste, FAKE, ate, nova, unica
from test_supervisor import repo as fixture_repo, destino as fixture_destino

repo = fixture_repo
destino = fixture_destino

pytestmark = pytest.mark.skipif(sys.platform != "linux", reason="Processos Linux")


class SupervisorDisco(SupervisorTeste):
    def _comando(self, registro, pasta, escrita):
        comando = super()._comando(registro, pasta, escrita)
        comando[2] = FAKE.replace('arquivo.write_bytes(b"0123456789")',
            'arquivo.write_bytes(b"0123")\n    if modo == "disco":\n        import errno\n        raise OSError(errno.ENOSPC, "No space left on device")\n    arquivo.write_bytes(b"0123456789")')
        return comando


def test_disco_cheio_durante_worker_e_repeticao(repo, destino):
    r = nova(repo)
    with SupervisorDisco(repo, destino) as s:
        s.modo = "disco"
        s.executar_ate_ocioso(timeout=10)
        falha = repo.obter(r.tarefa.id)
        assert falha.tarefa.estado == E.FALHOU
        assert falha.tarefa.erro == MENSAGENS[CodigoFalha.DISCO]
        assert not falha.arquivado
        assert not list((destino / ".mediaflow-work").iterdir())
        s.modo = "ok"
        novo = s.repetir(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(novo.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"


@pytest.mark.skipif(not os.path.exists("/dev/full"), reason="Dispositivo /dev/full indisponível")
def test_enospc_real_do_kernel_no_worker(repo, destino):
    class SupervisorDispositivoCheio(SupervisorTeste):
        def _comando(self, registro, pasta, escrita):
            comando = super()._comando(registro, pasta, escrita)
            if self.modo == "disco":
                comando[2] = FAKE.replace(
                    'arquivo.write_bytes(b"0123456789")',
                    'arquivo.write_bytes(b"0123")\n'
                    '    with open("/dev/full", "wb", buffering=0) as cheio:\n'
                    '        cheio.write(b"0123456789")',
                )
            return comando

    preservada = nova(repo)
    with SupervisorDispositivoCheio(repo, destino) as s:
        s.executar_ate_ocioso(timeout=10)
        r = nova(repo)
        arquivo = repo.obter(preservada.tarefa.id).tarefa.arquivo
        assert arquivo.read_bytes() == b"0123456789"
        s.modo = "disco"
        s.executar_ate_ocioso(timeout=10)
        falha = repo.obter(r.tarefa.id).tarefa
        assert falha.estado == E.FALHOU
        assert falha.erro == MENSAGENS[CodigoFalha.DISCO]
        assert falha.arquivo is None
        assert not (destino / r.tarefa.id.hex).exists()
        assert not list(s._trabalho.iterdir())
        s.modo = "ok"
        novo = s.repetir(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(novo.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"
    assert arquivo.read_bytes() == b"0123456789"
    with sqlite3.connect(repo.caminho) as c:
        assert c.execute("PRAGMA integrity_check").fetchone()[0] == "ok"


@pytest.mark.skipif(getattr(os, "geteuid", lambda: -1)() == 0, reason="Permissão efetiva do usuário")
def test_perda_de_escrita_entre_processamento_e_publicacao(repo, destino):
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.ciclo()
        unica(s).processo.wait(timeout=5)
        modo = destino.stat().st_mode & 0o777
        destino.chmod(0o500)
        try:
            s.executar_ate_ocioso(timeout=10)
            falha = repo.obter(r.tarefa.id)
            assert falha.tarefa.estado == E.FALHOU
            assert falha.tarefa.erro == MENSAGENS[CodigoFalha.PERMISSAO]
            assert not (destino / r.tarefa.id.hex).exists()
        finally:
            destino.chmod(modo)
        novo = s.repetir(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(novo.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"


def test_disco_cheio_na_publicacao(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.ciclo()
        unica(s).processo.wait(timeout=5)
        def sem_espaco(*args, **kwargs):
            raise OSError(errno.ENOSPC, "No space left on device")
        with monkeypatch.context() as m:
            m.setattr(modulo.os, "link", sem_espaco)
            s.executar_ate_ocioso(timeout=10)
        falha = repo.obter(r.tarefa.id)
        assert falha.tarefa.estado == E.FALHOU
        assert falha.tarefa.erro == MENSAGENS[CodigoFalha.DISCO]
        assert not (destino / r.tarefa.id.hex).exists()
        assert not list((destino / ".mediaflow-work").iterdir())
        novo = s.repetir(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(novo.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"


def test_worker_pausado_e_retomado(repo, destino, monkeypatch):
    import mediaflow.services.execucao.supervisor as modulo
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        s.modo = "lento"
        ate(s, lambda: s.ultimo_evento(r.tarefa.id) is not None)
        pid = unica(s).processo.pid
        os.killpg(pid, signal.SIGSTOP)
        try:
            # Pausa real do grupo; relógio e limiares comprimem o tempo de suspensão.
            monkeypatch.setattr(modulo, "PAUSA_SUSPENSAO_S", .1)
            monkeypatch.setattr(modulo, "TEMPO_INATIVIDADE_S", .2)
            time.sleep(.5)
        finally:
            os.killpg(pid, signal.SIGCONT)
        s.ciclo()
        assert repo.obter(r.tarefa.id).tarefa.estado == E.BAIXANDO
        assert unica(s).processo.poll() is None
        monkeypatch.undo()
        s.cancelar(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(r.tarefa.id).tarefa.estado == E.CANCELADO


@pytest.mark.parametrize("depois_commit", [False, True])
def test_sigkill_na_janela_de_publicacao(repo, destino, depois_commit):
    a, b = nova(repo), nova(repo)
    script = """
import importlib.util, os, signal, sys
from pathlib import Path
spec = importlib.util.spec_from_file_location("teste_supervisor", "test_supervisor.py")
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)
from mediaflow.services.execucao import esperas
esperas.LIMITE_POR_ORIGEM = 1
class Queda(mod.SupervisorTeste):
    def _transicionar(self, registro, estado, **kwargs):
        if estado == mod.E.CONCLUIDO:
            assert kwargs["arquivo"].read_bytes() == b"0123456789"
            if sys.argv[3] == "True":
                super()._transicionar(registro, estado, **kwargs)
            os.kill(os.getpid(), signal.SIGKILL)
        return super()._transicionar(registro, estado, **kwargs)
with Queda(mod.RepositorioTarefas(Path(sys.argv[1])), Path(sys.argv[2])) as s:
    s.executar_ate_ocioso(timeout=10)
"""
    p = subprocess.run([sys.executable, "-c", script, str(repo.caminho), str(destino), str(depois_commit)], timeout=15, cwd=os.path.dirname(__file__))
    assert p.returncode == -signal.SIGKILL
    assert list((destino / a.tarefa.id.hex).iterdir())
    with SupervisorTeste(repo, destino) as s:
        r = repo.obter(a.tarefa.id)
        assert r.tarefa.estado == (E.CONCLUIDO if depois_commit else E.INTERROMPIDO)
        if depois_commit:
            assert r.tarefa.arquivo.read_bytes() == b"0123456789"
        else:
            assert not (destino / a.tarefa.id.hex).exists()
        assert repo.obter(b.tarefa.id).tarefa.estado == E.PENDENTE
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(b.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"
    assert not list((destino / ".mediaflow-work").iterdir())
    with sqlite3.connect(repo.caminho) as c:
        assert c.execute("PRAGMA integrity_check").fetchone()[0] == "ok"


def test_permissao_na_area_de_trabalho_antes_do_worker(repo, destino):
    if os.geteuid() == 0:
        pytest.skip("Permissão efetiva do usuário")
    r = nova(repo)
    with SupervisorTeste(repo, destino) as s:
        modo = s._trabalho.stat().st_mode & 0o777
        s._trabalho.chmod(0o500)
        try:
            s.executar_ate_ocioso(timeout=10)
            assert repo.obter(r.tarefa.id).tarefa.erro == MENSAGENS[CodigoFalha.PERMISSAO]
        finally:
            s._trabalho.chmod(modo)
        novo = s.repetir(r.tarefa.id)
        s.executar_ate_ocioso(timeout=10)
    assert repo.obter(novo.tarefa.id).tarefa.estado == E.CONCLUIDO


def test_ciclos_repetidos_sem_descritores_ou_workers_orfaos(repo, destino):
    from pathlib import Path
    from test_supervisor import _grupo_vivo
    from gc import collect
    def recursos():
        collect()
        smaps = Path("/proc/self/smaps_rollup").read_text().splitlines()
        pss = int(next(l.split()[1] for l in smaps if l.startswith("Pss:")))
        return len(list(Path("/proc/self/fd").iterdir())), pss
    with SupervisorTeste(repo, destino) as s:
        amostras = []
        for lote in range(5):
            ids = [nova(repo).tarefa.id for _ in range(12)]
            pids = set()
            while repo.listar(estado=E.PENDENTE) or s._ativas:
                s.ciclo()
                pids |= {a.processo.pid for a in s._ativas.values()}
                time.sleep(0.02)
            assert len(pids) == 12
            assert not any(_grupo_vivo(pid) for pid in pids)
            assert not list(s._trabalho.iterdir())
            assert all(repo.obter(id_).tarefa.arquivo.read_bytes() == b"0123456789" for id_ in ids)
            amostras.append(recursos())
        print("Amostras (descritores, PSS KiB) após lotes de 12:", amostras)
        assert len({fds for fds, _ in amostras}) == 1
        assert len(repo.listar(estado=E.CONCLUIDO)) == 60


def test_sqlite_full_depois_do_link_antes_do_commit(uma_por_vez, repo, destino, monkeypatch):
    a, b = nova(repo), nova(repo)
    s = SupervisorTeste(repo, destino)
    transicionar = repo.transicionar
    try:
        def sem_espaco(tarefa_id, versao, estado, **kwargs):
            if tarefa_id == a.tarefa.id and estado == E.CONCLUIDO:
                assert kwargs["arquivo"].read_bytes() == b"0123456789"
                erro = sqlite3.OperationalError("database or disk is full")
                erro.sqlite_errorcode = sqlite3.SQLITE_FULL
                erro.sqlite_errorname = "SQLITE_FULL"
                raise erro
            return transicionar(tarefa_id, versao, estado, **kwargs)
        with monkeypatch.context() as m:
            m.setattr(repo, "transicionar", sem_espaco)
            with pytest.raises(sqlite3.OperationalError, match="disk is full"):
                s.executar_ate_ocioso(timeout=10)
        assert repo.obter(a.tarefa.id).tarefa.estado == E.PROCESSANDO
        assert list((destino / a.tarefa.id.hex).iterdir())
    finally:
        s.abandonar()
    with SupervisorTeste(repo, destino) as novo:
        assert repo.obter(a.tarefa.id).tarefa.estado == E.INTERROMPIDO
        assert not (destino / a.tarefa.id.hex).exists()
        assert repo.obter(b.tarefa.id).tarefa.estado == E.PENDENTE
        novo.executar_ate_ocioso(timeout=10)
        assert repo.obter(b.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"
        repetir = novo.repetir(a.tarefa.id)
        novo.executar_ate_ocioso(timeout=10)
        assert repo.obter(repetir.tarefa.id).tarefa.arquivo.read_bytes() == b"0123456789"
    with sqlite3.connect(repo.caminho) as c:
        assert c.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
    assert not list((destino / ".mediaflow-work").iterdir())
