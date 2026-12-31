"""Supervisor local: um worker isolado por download, até três ao mesmo tempo, e persistência."""

import json
import logging
import os
import re
import shutil
import signal
import subprocess
import sys
import time
from dataclasses import dataclass, field
from datetime import UTC, datetime, timedelta
from pathlib import Path
from threading import RLock
from uuid import UUID

from mediaflow.services.infraestrutura.arquivos import nome_saida
from mediaflow.services.infraestrutura.configuracao import (
    DestinoIndisponivel, ler_destino, salvar_destino, validar_destino,
)
from mediaflow.services.infraestrutura.legendas import Legendas
from mediaflow.services.infraestrutura.privado import (
    caminho_redirecionado, criar_diretorio, publicar_permissoes,
)
from mediaflow.domain.eventos import EventoExecucao, ProgressoTransferencia
from mediaflow.domain.formatos import cabe_na_politica
from mediaflow.domain.tarefas import EstadoTarefa as E, estado_terminal, trecho_do_registro
from mediaflow.exceptions import MediaFlowError, URLInvalidaError
from mediaflow.services.motor.falhas import (
    FALHA_DOWNLOAD, FALHA_INICIO, FALHA_PROTOCOLO, FALHA_PROTOCOLO_INCOMPLETO, FALHA_PUBLICACAO, FALHA_WORKER,
    FALHAS_PARA_REMOVER, MENSAGENS, PERIODO_FALHAS,
    CodigoFalha, classificar, falha_do_link, mensagem, nome_com_artigo,
)
from mediaflow.services.execucao.esperas import ESPERAS, LIMITE_ATIVAS, RESERVA_DESCONHECIDA, Espera, Esperas, reserva
from mediaflow.services.motor.download import MARGEM_DISCO_BYTES
from mediaflow.services.motor.origens import PREFIXOS_CANONICOS, identificar
from mediaflow.repositories.tarefas import RegistroTarefa, RepositorioTarefas, TarefaNaoEncontrada

logger = logging.getLogger(__name__)

if sys.platform == "linux":
    import fcntl
elif sys.platform == "win32":
    from mediaflow.services.execucao import processos_windows as windows


class ErroSupervisor(MediaFlowError):
    pass


# Sem nenhuma mensagem do worker por este tempo, a tarefa é considerada travada.
# Durante a transferência o progresso chega várias vezes por segundo; a fase
# silenciosa mais longa legítima é a conversão pelo FFmpeg. Num computador lento
# ela pode passar deste limite: enquanto os arquivos da tarefa continuarem
# mudando no disco, o silêncio não conta como travamento.
TEMPO_INATIVIDADE_S = 600.0

# Intervalo entre dois ciclos (0,1 s em uso normal) que indica que o computador
# dormiu: no Windows o relógio monotônico conta a suspensão.
PAUSA_SUSPENSAO_S = 30.0


def _assinatura(pasta: Path):
    """Estado dos arquivos da tarefa: muda enquanto alguém escreve neles."""
    itens = []
    for raiz, _, nomes in os.walk(pasta):
        for nome in nomes:
            try:
                dados = os.stat(os.path.join(raiz, nome), follow_symlinks=False)
            except OSError:
                continue
            itens.append((raiz, nome, dados.st_size, dados.st_mtime_ns))
    return sorted(itens)


def _id_inicializacao():
    return Path("/proc/sys/kernel/random/boot_id").read_text().strip()


def _grupo_vivo(pgid):
    # Um grupo pode sobreviver ao líder; zumbis não executam nem escrevem.
    for pasta in Path("/proc").iterdir():
        if not pasta.name.isdecimal():
            continue
        try:
            campos = (pasta / "stat").read_text().rsplit(")", 1)[1].split()
        except (FileNotFoundError, ProcessLookupError, PermissionError):
            continue
        if int(campos[2]) == pgid and campos[0] not in ("Z", "X"):
            return True
    return False


@dataclass
class _Execucao:
    registro: RegistroTarefa
    pasta: Path
    processo: subprocess.Popen
    leitura: int
    job: object | None = None
    buffer: bytes = b""
    eof: bool = False
    sequencia: int = 0
    ultimo_evento: EventoExecucao | None = None
    resultado: dict | None = None
    erro: str | None = None
    codigo: CodigoFalha | None = None
    parar_em: float | None = None
    # Última mensagem recebida do worker (watchdog de inatividade).
    atividade: float = field(default_factory=time.monotonic)
    # Arquivos da tarefa no meio do período de silêncio, para comparar no fim dele.
    referencia: list | None = None
    interrompida: bool = False
    # MediaFlow fechando: a tarefa não foi cancelada por ninguém, só interrompida.
    encerrando: bool = False

    @property
    def origem(self) -> str:
        return id_da_origem(self.registro.tarefa.url)

    @property
    def progresso(self) -> ProgressoTransferencia | None:
        return self.ultimo_evento.progresso if self.ultimo_evento is not None else None


def id_da_origem(url: str) -> str:
    try:
        return identificar(url).origem.id
    except URLInvalidaError:
        return ""


def nome_da_origem(url: str) -> str:
    try:
        return nome_com_artigo(identificar(url).origem.nome)
    except URLInvalidaError:
        return "A origem"


class SupervisorDownloads:
    """Executa cada tarefa em um worker isolado; quantas ao mesmo tempo, quem diz é `esperas.py`.

    Não tem loop próprio: quem chama ``ciclo()`` é a thread de ``runtime.py``,
    iniciada junto com a API.
    """

    def __init__(self, repositorio: RepositorioTarefas, destino: Path):
        if sys.platform not in ("linux", "win32"):
            raise ErroSupervisor("Supervisão de processos ainda não validada neste sistema.")
        self.repositorio = repositorio
        self.destino = Path(destino).resolve()
        self._mutex = RLock()
        self._ativas: dict[UUID, _Execucao] = {}
        self.esperas = Esperas()
        self._legendas = Legendas(repositorio.caminho.parent)
        # Uma tarefa não coube junto com as outras: nenhuma começa até alguma terminar.
        self._sem_folga = False
        self._fechado = False
        self._ultimo_ciclo = None
        self._windows = sys.platform == "win32"
        self._id_inicializacao = None if self._windows else _id_inicializacao()
        lock = Path(str(repositorio.caminho) + ".lock")
        self._lock = self._bloquear(lock)
        try:
            # A pasta escolhida pode estar num disco desconectado. O MediaFlow abre
            # mesmo assim, sem baixar: `runtime.problemas` explica o que fazer.
            self.destino_indisponivel = None
            try:
                self.destino = ler_destino(repositorio.caminho, self.destino)
            except DestinoIndisponivel as erro:
                self.destino_indisponivel = erro.caminho
                logger.warning("Pasta de downloads salva indisponível; downloads parados.")
            self.destino.mkdir(parents=True, exist_ok=True)
            self._trabalho = self._area_de_trabalho(self.destino)
            if caminho_redirecionado(self._trabalho) or not self._trabalho.is_dir():
                raise ErroSupervisor("Diretório de trabalho inválido.")
            self._recuperar()
        except BaseException:
            os.close(self._lock)
            raise

    @property
    def trabalho(self) -> Path:
        """Área de trabalho em uso na pasta de downloads atual."""
        return self._trabalho

    def _area_de_trabalho(self, destino):
        """
        No Windows, uma área sem acesso (deixada por uma versão antiga aberta "como
        administrador") não pode ser aberta, renomeada nem apagada: usa-se outra ao lado.
        Ela só guarda restos parciais.
        """
        for nome in (".mediaflow-work", ".mediaflow-work-2", ".mediaflow-work-3"):
            trabalho = destino / nome
            try:
                criar_diretorio(trabalho, exist_ok=True)
                for pasta in trabalho.iterdir():
                    if pasta.is_dir() and not caminho_redirecionado(pasta):
                        next(pasta.iterdir(), None)
                return trabalho
            except PermissionError:
                if not self._windows:
                    raise
                logger.warning("Área de trabalho %s sem acesso.", nome)
        raise ErroSupervisor("Sem acesso à área de trabalho da pasta de downloads.")

    def _bloquear(self, caminho):
        try:
            if self._windows:
                return windows.bloquear(caminho)
            fd = os.open(caminho, os.O_CREAT | os.O_RDWR | os.O_NOFOLLOW, 0o600)
            try:
                fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
                return fd
            except BaseException:
                os.close(fd)
                raise
        except BlockingIOError as erro:
            raise ErroSupervisor("Já existe um supervisor ou worker ativo.") from erro

    def __enter__(self):
        return self

    def __exit__(self, *args):
        self.encerrar()

    def _marcar(self, pasta, pgid, job=None):
        dados = {"banco": str(self.repositorio.caminho)}
        if job is None:
            dados.update(boot=self._id_inicializacao, pgid=pgid)
        else:
            dados["job"] = job.id.hex
        temporario = pasta / "execucao.tmp"
        # Gravar no disco antes de renomear: uma queda de energia não pode deixar o marcador vazio.
        with temporario.open("w", encoding="utf-8") as arquivo:
            arquivo.write(json.dumps(dados))
            arquivo.flush()
            os.fsync(arquivo.fileno())
        temporario.replace(pasta / "execucao.json")

    def _limpar(self, registro, pasta):
        tarefa = registro.tarefa
        nome = "media." + tarefa.formato_id.split("-")[0]
        origem = pasta / tarefa.id.hex / nome
        trecho = trecho_do_registro(registro)
        final = self.destino / tarefa.id.hex / nome_saida(registro.titulo, tarefa.formato_id, trecho)
        # Somente desfazer uma publicação comprovadamente pertencente a esta execução.
        if not final.exists():
            final = self.destino / tarefa.id.hex / nome
        if tarefa.estado != E.CONCLUIDO and origem.is_file() and final.is_file():
            if not any(caminho_redirecionado(p) for p in (origem, origem.parent, final, final.parent)):
                if origem.samefile(final):
                    final.unlink()
                    try:
                        final.parent.rmdir()
                    except OSError:
                        pass
        if tarefa.estado != E.CONCLUIDO:
            self._legendas.apagar([tarefa.id])
        shutil.rmtree(pasta)

    @staticmethod
    def _ler_marcador(marcador):
        """Conteúdo do marcador, ou None se ele não existe ou não chegou inteiro ao disco."""
        try:
            return json.loads(marcador.read_text(encoding="utf-8"))
        except FileNotFoundError:
            return None
        except ValueError:
            return None

    def _em_uso(self, pasta):
        if self._windows:
            # Os processos da tarefa pertencem a um Job que termina junto com o MediaFlow.
            return False
        alvo = pasta.name.encode()
        for processo in Path("/proc").iterdir():
            if not processo.name.isdecimal() or int(processo.name) == os.getpid():
                continue
            try:
                # FFmpeg recebe caminhos da área de trabalho; o worker recebe a própria pasta.
                if alvo in (processo / "cmdline").read_bytes():
                    return True
            except OSError:
                continue
        return False

    def _recuperar(self):
        pendentes = []
        # Verificar todas as sessões antes de alterar qualquer estado.
        for pasta in self._trabalho.iterdir():
            if not re.fullmatch(r"[0-9a-f]{32}", pasta.name):
                continue
            if caminho_redirecionado(pasta) or not pasta.is_dir():
                raise ErroSupervisor("Área de trabalho inválida.")
            try:
                registro = self.repositorio.obter(UUID(hex=pasta.name))
            except TarefaNaoEncontrada:
                registro = None
            marcador = pasta / "execucao.json"
            if caminho_redirecionado(marcador):
                raise ErroSupervisor("Marcador inválido.")
            conteudo = self._ler_marcador(marcador)
            if conteudo is None:
                # Queda de energia (marcador ausente, vazio ou cortado) ou saída antes do gate.
                # O bloqueio já provou que não há worker; falta conferir processos órfãos.
                if self._em_uso(pasta):
                    raise ErroSupervisor("Execução anterior ainda possui processos vivos.")
                if registro is None:
                    # Sem tarefa e sem marcador não dá para saber de quem é: fica onde está.
                    logger.warning("Área de trabalho sem identificação mantida; não será usada.")
                    continue
                logger.warning("Tarefa %s: marcador de execução ilegível; tratada como interrompida.", registro.tarefa.id)
            else:
                try:
                    dados = conteudo
                    campos = {"banco", "job"} if self._windows else {"banco", "boot", "pgid"}
                    if not isinstance(dados, dict) or set(dados) != campos:
                        raise ValueError("Campos inválidos.")
                    identidade = UUID(dados["job"] if self._windows else dados["boot"])
                except (ValueError, TypeError, AttributeError) as erro:
                    raise ErroSupervisor("Marcador de execução inválido.") from erro
                if dados.get("banco") != str(self.repositorio.caminho):
                    raise ErroSupervisor("Área de trabalho pertence a outro banco.")
                if self._windows:
                    if windows.job_vivo(identidade):
                        raise ErroSupervisor("Execução anterior ainda possui processos vivos.")
                elif (pgid := dados.get("pgid")) is not None:
                    if type(pgid) is not int or pgid <= 1:
                        raise ErroSupervisor("Grupo de processo inválido.")
                    if dados.get("boot") == self._id_inicializacao and _grupo_vivo(pgid):
                        raise ErroSupervisor("Execução anterior ainda possui processos vivos.")
            pendentes.append((registro and registro.tarefa.id, pasta))
        recuperadas = self.repositorio.recuperar_interrompidas()
        for r in recuperadas:
            logger.warning("Tarefa %s (%s) interrompida por encerramento anterior.", r.tarefa.id, r.tarefa.formato_id)
        for tarefa_id, pasta in pendentes:
            if tarefa_id is None:
                # Marcador deste banco, tarefa que não existe mais (lista refeita): só restos parciais.
                shutil.rmtree(pasta)
                continue
            self._limpar(self.repositorio.obter(tarefa_id), pasta)

    def _comando(self, registro, pasta, escrita):
        t = registro.tarefa
        executavel = Path(sys.executable)
        if self._windows and executavel.name.lower() == "pythonw.exe":
            executavel = executavel.with_name("python.exe")
        trecho = trecho_do_registro(registro)
        return [str(executavel), "-m", "mediaflow.services.execucao.worker", str(t.id),
                t.url, t.formato_id, trecho.argumento if trecho else "-", str(self._reservado()),
                str(pasta), str(escrita), "-" if self._windows else str(self._lock)]

    def _transicionar(self, registro, estado, **kwargs):
        novo = self.repositorio.transicionar(
            registro.tarefa.id, registro.versao, estado,
            instante=max(datetime.now(UTC), registro.tarefa.atualizado_em), **kwargs,
        )
        # Sem URL ou título: identificador, formato, estados e mensagem fixa de falha.
        t = novo.tarefa
        logger.log(
            logging.WARNING if estado == E.FALHOU else logging.INFO,
            "Tarefa %s (%s): %s -> %s%s", t.id, t.formato_id, registro.tarefa.estado.value,
            t.estado.value, f" ({t.erro})" if t.erro else "",
        )
        if estado == E.FALHOU:
            self._remover_insistente(novo)
        return novo

    def _remover_insistente(self, registro):
        """O mesmo link falhou vezes demais: sai da fila, para não ser tentado sem fim. O histórico fica."""
        falhas = self.repositorio.falhas_por_link(
            [registro], desde=datetime.now(UTC) - PERIODO_FALHAS, conta=falha_do_link,
        ).get(registro.tarefa.id, 0)
        if falhas >= FALHAS_PARA_REMOVER and self.repositorio.remover_da_fila([registro.tarefa.id]):
            logger.info("Tarefa %s removida da fila: %s falhas do mesmo link.", registro.tarefa.id, falhas)

    def _iniciar(self, registro):
        pasta = self._trabalho / registro.tarefa.id.hex
        processo = None
        leitura = escrita = None
        job = None
        associado = False
        criada = False
        try:
            criar_diretorio(pasta)
            criada = True
            job = windows.Job() if self._windows else None
            self._marcar(pasta, None, job)
            leitura, escrita = os.pipe()
            if job is not None:
                processo = windows.iniciar(lambda handle: self._comando(registro, pasta, handle), escrita)
                job.associar(processo)
                associado = True
            else:
                os.set_blocking(leitura, False)
                processo = subprocess.Popen(
                    self._comando(registro, pasta, escrita),
                    stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL, start_new_session=True,
                    pass_fds=(escrita, self._lock),
                )
            os.close(escrita)
            escrita = None
            if job is None:
                self._marcar(pasta, processo.pid)
            self._ativas[registro.tarefa.id] = _Execucao(registro, pasta, processo, leitura, job)
            processo.stdin.write(b"1")
            processo.stdin.flush()
        except Exception as erro:
            if processo is not None:
                if processo.stdin:
                    processo.stdin.close()
                # O gate não foi aberto ou o watchdog observa EOF.
                try:
                    processo.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    if job is None:
                        os.killpg(processo.pid, signal.SIGKILL)
                    elif associado:
                        job.encerrar()
                    else:
                        processo.kill()
                    processo.wait(timeout=5)
                vivo = job.vivo() if job is not None else _grupo_vivo(processo.pid)
                if vivo:
                    raise ErroSupervisor("Execução anterior ainda possui processos vivos.")
            if job is not None:
                job.fechar()
            if leitura is not None:
                os.close(leitura)
            if escrita is not None:
                os.close(escrita)
            self._ativas.pop(registro.tarefa.id, None)
            codigo = classificar(erro)
            motivo = MENSAGENS[codigo] if codigo in (CodigoFalha.DISCO, CodigoFalha.PERMISSAO) else FALHA_INICIO
            falha = self._transicionar(registro, E.FALHOU, erro=motivo)
            if criada:
                self._limpar(falha, pasta)

    def _evento(self, a, dados):
        dados = dict(dados)
        dados["tarefa_id"] = UUID(dados["tarefa_id"])
        dados["instante"] = datetime.fromisoformat(dados["instante"])
        dados["estado"] = E(dados["estado"])
        if dados["progresso"] is not None:
            dados["progresso"] = ProgressoTransferencia(**dados["progresso"])
        evento = EventoExecucao(**dados)
        if evento.tarefa_id != a.registro.tarefa.id:
            raise ValueError("Evento de outra tarefa.")
        if evento.sequencia <= a.sequencia:
            return
        if a.ultimo_evento is not None and evento.instante < a.ultimo_evento.instante:
            raise ValueError("Evento temporalmente inconsistente.")
        atual = a.registro.tarefa.estado
        if atual == E.CANCELANDO:
            return
        if evento.estado != atual:
            a.registro = self._transicionar(a.registro, evento.estado)
        a.sequencia = evento.sequencia
        a.ultimo_evento = evento

    def _mensagem(self, a, linha):
        # Após cancelamento ou interrupção por inatividade, o motivo já está
        # decidido; mensagens restantes no pipe não podem substituí-lo.
        if a.registro.tarefa.estado == E.CANCELANDO or a.interrompida:
            return
        dados = json.loads(linha)
        tipo = dados["tipo"]
        if a.resultado is not None or a.erro is not None:
            raise ValueError("Mensagem após resultado terminal do worker.")
        if tipo == "evento":
            self._evento(a, dados["evento"])
        elif tipo == "resultado":
            if dados["formato_id"] != a.registro.tarefa.formato_id or (
                type(dados["tamanho_bytes"]) is not int or dados["tamanho_bytes"] <= 0
            ) or not cabe_na_politica(a.registro.tarefa.formato_id, dados.get("formato_efetivo")):
                raise ValueError("Resultado inválido.")
            a.resultado = dados
        elif tipo == "erro":
            # Código desconhecido é violação de protocolo (ValueError), não texto livre.
            codigo = CodigoFalha(dados.get("codigo", CodigoFalha.DESCONHECIDO))
            logger.info("Tarefa %s: falha do motor classificada como %s.", a.registro.tarefa.id, codigo.value)
            a.codigo = codigo
            a.erro = mensagem(codigo, FALHA_DOWNLOAD, nome_da_origem(a.registro.tarefa.url))
        else:
            raise ValueError("Mensagem desconhecida.")

    def _grupo_ativo(self, a):
        return a.job.vivo() if a.job is not None else _grupo_vivo(a.processo.pid)

    def _sinalizar(self, a, *, forcar=True):
        if a.job is not None:
            # FFmpeg e qualquer descendente do worker pertencem ao mesmo Job.
            a.job.encerrar()
            return
        try:
            os.killpg(a.processo.pid, signal.SIGKILL if forcar else signal.SIGTERM)
        except ProcessLookupError:
            pass

    def _drenar(self, a):
        # Limitar trabalho por ciclo; o pipe aplica backpressure ao worker.
        for _ in range(16):
            if a.eof:
                break
            try:
                bloco = windows.ler(a.leitura, 16384) if self._windows else os.read(a.leitura, 16384)
            except BlockingIOError:
                break
            a.atividade = time.monotonic()
            a.referencia = None
            if not bloco:
                a.eof = True
                if a.buffer and a.registro.tarefa.estado != E.CANCELANDO:
                    a.erro = FALHA_PROTOCOLO_INCOMPLETO
                break
            a.buffer += bloco
            while b"\n" in a.buffer:
                linha, a.buffer = a.buffer.split(b"\n", 1)
                try:
                    if len(linha) > 65536:
                        raise ValueError("Mensagem excessiva.")
                    self._mensagem(a, linha)
                except (ValueError, KeyError, TypeError):
                    logger.warning("Tarefa %s: mensagem inválida do worker; encerrando o grupo.", a.registro.tarefa.id)
                    a.erro = FALHA_PROTOCOLO
                    a.resultado = None
                    self._sinalizar(a)
            if len(a.buffer) > 65536:
                a.erro = FALHA_PROTOCOLO
                a.resultado = None
                a.buffer = b""
                self._sinalizar(a)

    def _publicar(self, a):
        tarefa = a.registro.tarefa
        nome = "media." + tarefa.formato_id.split("-")[0]
        origem = a.pasta / tarefa.id.hex / nome
        if (tarefa.estado != E.PROCESSANDO or not origem.is_file()
                or caminho_redirecionado(origem) or caminho_redirecionado(origem.parent)):
            raise ErroSupervisor("Arquivo resultante inválido.")
        tamanho = origem.stat().st_size
        if tamanho != a.resultado["tamanho_bytes"] or tamanho <= 0:
            raise ErroSupervisor("Tamanho do resultado divergente.")
        nome_final = nome_saida(a.registro.titulo, tarefa.formato_id, trecho_do_registro(a.registro))
        final = self.destino / tarefa.id.hex
        final.mkdir(exist_ok=False)
        try:
            # Preservar a origem até confirmar o commit. Não sobrescrever.
            os.link(origem, final / nome_final)
        except OSError:
            final.rmdir()
            raise
        try:
            publicar_permissoes(final / nome_final)
        except Exception:
            # Falha ao ajustar as permissões não invalida o arquivo já publicado.
            logger.warning("Tarefa %s: permissões do destino não aplicadas.", tarefa.id)
        # Antes de concluir: quem abrir o vídeo em seguida já encontra as legendas.
        self._legendas.guardar(tarefa.id, origem.parent)
        return self._transicionar(
            a.registro, E.CONCLUIDO, arquivo=final / nome_final, tamanho_bytes=tamanho,
            formato_efetivo=a.resultado.get("formato_efetivo") or tarefa.formato_id,
        )

    def _finalizar(self, a, codigo):
        if a.registro.tarefa.estado == E.CANCELANDO:
            registro = self._transicionar(a.registro, E.CANCELADO)
        elif a.encerrando and not (codigo == 0 and a.resultado is not None):
            registro = self._transicionar(a.registro, E.INTERROMPIDO)
        elif codigo == 0 and a.resultado is not None and a.erro is None:
            try:
                registro = self._publicar(a)
            except (OSError, ErroSupervisor) as erro:
                causa = classificar(erro)
                motivo = MENSAGENS[causa] if causa in (CodigoFalha.DISCO, CodigoFalha.PERMISSAO) else FALHA_PUBLICACAO
                registro = self._transicionar(a.registro, E.FALHOU, erro=motivo)
        elif self._tentar_depois(a):
            registro = self._transicionar(a.registro, E.PENDENTE)
        else:
            registro = self._transicionar(
                a.registro, E.FALHOU, erro=a.erro or FALHA_WORKER,
            )
        if registro.tarefa.estado == E.CONCLUIDO:
            self.esperas.funcionou(registro.tarefa.id, a.origem)
        elif registro.tarefa.estado != E.PENDENTE:
            self.esperas.esquecer(registro.tarefa.id)
        a.processo.stdin.close()
        os.close(a.leitura)
        if a.job is not None:
            a.job.fechar()
        del self._ativas[registro.tarefa.id]
        self._sem_folga = registro.tarefa.estado == E.PENDENTE and a.codigo == CodigoFalha.DISCO
        self._limpar(registro, a.pasta)

    def _tentar_depois(self, a):
        """Rede fora, origem limitando ou recusando: a tarefa volta para a fila enquanto tiver tentativas."""
        if a.codigo == CodigoFalha.DISCO and len(self._ativas) > 1 and not a.interrompida:
            # O espaço que falta está com as outras. Sozinha na próxima vez, ela falha de verdade.
            logger.info("Tarefa %s: sem espaço junto com as outras; volta para a fila.", a.registro.tarefa.id)
            return True
        if a.codigo not in ESPERAS or a.interrompida or a.registro.tarefa.estado not in (E.PREPARANDO, E.BAIXANDO):
            return False
        avancou = a.progresso is not None and bool(a.progresso.bytes_transferidos)
        volta = self.esperas.falhou(a.registro.tarefa.id, a.origem, a.codigo, avancou=avancou)
        logger.info("Tarefa %s: %s; %s.", a.registro.tarefa.id, a.codigo.value,
                    "volta para a fila" if volta else "sem mais tentativas")
        return volta

    def paradas(self) -> list[tuple[Espera, datetime]]:
        """Origens em espera, com a hora da próxima tentativa."""
        with self._mutex:
            agora, monotonico = datetime.now(UTC), self.esperas.relogio()
            return [(e, agora + timedelta(seconds=e.ate - monotonico)) for e in self.esperas.paradas()]

    def tentativas(self, tarefa_id) -> int:
        """Quantas vezes a tarefa da fila já ficou sem resposta."""
        return self.esperas.tentativas.get(tarefa_id, 0)

    def tentar_agora(self) -> None:
        """Dispensa a espera de quem ficou sem conexão."""
        with self._mutex:
            self.esperas.apressar()

    def criar_tarefa(self, tarefa, **metadados):
        with self._mutex:
            if self._fechado:
                raise ErroSupervisor("Supervisor encerrado.")
            registro = self.repositorio.criar(tarefa, **metadados)
            # Quem acabou de consultar o link tem conexão.
            self.esperas.apressar()
            if registro.tarefa.id == tarefa.id:
                logger.info("Tarefa %s (%s) criada.", tarefa.id, tarefa.formato_id)
            return registro

    def criar_grupo(self, grupo, itens):
        with self._mutex:
            if self._fechado:
                raise ErroSupervisor("Supervisor encerrado.")
            resultado = self.repositorio.criar_grupo(grupo, itens)
            self.esperas.apressar()
            logger.info("Playlist %s criada com %d tarefas (%s).", grupo.id, len(itens), grupo.formato_id)
            return resultado

    def criar_grupo_com_recibo(self, grupo, itens, ignoradas, operacao):
        with self._mutex:
            if self._fechado:
                raise ErroSupervisor("Supervisor encerrado.")
            resultado = self.repositorio.criar_grupo_com_recibo(grupo, itens, ignoradas, operacao)
            self.esperas.apressar()
            return resultado

    def cancelar_grupo(self, grupo_id):
        """Cancela a tarefa ativa e as pendentes da playlist. Concluídas ficam como estão.

        Tudo sob o mesmo mutex do ciclo: nenhuma pendente do grupo é reservada
        entre um cancelamento e outro.
        """
        with self._mutex:
            canceladas = 0
            for registro in self.repositorio.tarefas_do_grupo(grupo_id):
                if not estado_terminal(registro.tarefa.estado) and registro.tarefa.estado != E.CANCELANDO:
                    self.cancelar(registro.tarefa.id)
                    canceladas += 1
            return canceladas

    def repetir_falhas_grupo(self, grupo_id):
        """Nova tentativa só para os itens com falha, cancelados ou interrompidos."""
        with self._mutex:
            novas = [
                self.repetir(r.tarefa.id) for r in self.repositorio.tarefas_do_grupo(grupo_id)
                if r.tarefa.estado in (E.FALHOU, E.CANCELADO, E.INTERROMPIDO) and not r.arquivado
            ]
            return novas

    def repetir_problemas(self):
        """Nova tentativa das avulsas que falharam ou foram interrompidas."""
        with self._mutex:
            return [self.repetir(i) for i in self.repositorio.problemas_avulsos()]

    def repetir(self, tarefa_id):
        with self._mutex:
            if self._fechado:
                raise ErroSupervisor("Supervisor encerrado.")
            nova = self.repositorio.repetir(tarefa_id)
            self.esperas.apressar()
            logger.info("Tarefa %s criada como nova tentativa de %s.", nova.tarefa.id, tarefa_id)
            return nova

    def alterar_destino(self, valor):
        with self._mutex:
            if self._fechado or self._ativas or any(
                not estado_terminal(r.tarefa.estado) for r in self.repositorio.listar()
            ):
                raise ErroSupervisor("Aguarde a conclusão ou cancelamento da fila.")
            if any(self._trabalho.iterdir()):
                raise ErroSupervisor("Área de trabalho não está vazia.")
            destino = validar_destino(valor)
            trabalho = self._area_de_trabalho(destino)
            salvar_destino(self.repositorio.caminho, destino)
            self.destino, self._trabalho = destino, trabalho
            self.destino_indisponivel = None
            return destino

    def com_fila_parada(self, operacao):
        """
        Executa `operacao` sem tarefa ativa nem pendente, sob o mutex do ciclo:
        nenhuma tarefa é criada ou começa enquanto ela roda.
        """
        with self._mutex:
            if self._fechado or self._ativas or any(
                not estado_terminal(r.tarefa.estado) for r in self.repositorio.listar()
            ):
                raise ErroSupervisor("Aguarde a conclusão ou cancelamento da fila.")
            return operacao()

    def ciclo(self, *, reservar=True):
        """Avança uma iteração sem bloquear durante a transferência."""
        with self._mutex:
            if self._fechado:
                raise ErroSupervisor("Supervisor encerrado.")
            agora = time.monotonic()
            suspenso = self._ultimo_ciclo is not None and agora - self._ultimo_ciclo > PAUSA_SUSPENSAO_S
            self._ultimo_ciclo = agora
            for a in list(self._ativas.values()):
                self._avancar(a, agora, suspenso)
            if reservar and self._cabe_mais_uma():
                evitar = [p for o in self.esperas.lotadas(a.origem for a in self._ativas.values()) for p in PREFIXOS_CANONICOS.get(o, ())]
                registro = self.repositorio.assumir_proxima(evitar=tuple(evitar), tentativas=self.esperas.tentativas)
                if registro is not None:
                    # A reserva é atômica no repositório; registrar aqui a transição.
                    logger.info("Tarefa %s (%s): pendente -> preparando", registro.tarefa.id, registro.tarefa.formato_id)
                    self._iniciar(registro)

    def _cabe_mais_uma(self):
        """Com o que falta receber nas outras, ainda sobra espaço? Sozinha, quem confere é o motor."""
        if not self._ativas:
            return True
        if self._sem_folga or len(self._ativas) >= LIMITE_ATIVAS:
            return False
        try:
            livre = shutil.disk_usage(self.destino).free
        except OSError:
            return False
        return livre - self._reservado() >= MARGEM_DISCO_BYTES + RESERVA_DESCONHECIDA

    def _reservado(self):
        return sum(reserva(a.progresso) for a in self._ativas.values())

    def _avancar(self, a, agora, suspenso):
        self._drenar(a)
        if suspenso:
            # O worker também esteve parado: o tempo dormindo não é inatividade dele.
            a.atividade = agora
            a.referencia = None
        if not a.interrompida and a.parar_em is None and self._travada(a):
            logger.warning("Tarefa %s sem atividade por %.0f s; encerrando o grupo.",
                           a.registro.tarefa.id, TEMPO_INATIVIDADE_S)
            a.interrompida = True
            a.resultado = None
            a.erro = MENSAGENS[CodigoFalha.INATIVIDADE]
            self._sinalizar(a)
        if a.parar_em is not None and time.monotonic() >= a.parar_em:
            self._sinalizar(a)
        codigo = a.processo.poll()
        if codigo is not None:
            self._drenar(a)
            if self._grupo_ativo(a):
                # A vaga só abre quando FFmpeg e os outros descendentes terminam.
                self._sinalizar(a)
            elif a.eof:
                self._finalizar(a, codigo)

    def _travada(self, a):
        silencio = time.monotonic() - a.atividade
        if silencio > TEMPO_INATIVIDADE_S:
            if a.referencia is not None and _assinatura(a.pasta) == a.referencia:
                return True
            # Conversão longa: o worker não fala, mas o arquivo cresce.
            a.atividade = time.monotonic()
            a.referencia = None
        elif a.referencia is None and silencio > TEMPO_INATIVIDADE_S / 2:
            a.referencia = _assinatura(a.pasta)
        return False

    def ultimo_evento(self, tarefa_id):
        with self._mutex:
            a = self._ativas.get(tarefa_id)
            return a.ultimo_evento if a is not None else None

    def cancelar(self, tarefa_id):
        with self._mutex:
            if self._fechado:
                raise ErroSupervisor("Supervisor encerrado.")
            registro = self.repositorio.obter(tarefa_id)
            estado = registro.tarefa.estado
            if estado_terminal(estado) or estado == E.CANCELANDO:
                return registro
            if estado == E.PENDENTE:
                self.esperas.esquecer(tarefa_id)
                return self._transicionar(registro, E.CANCELADO)
            a = self._ativas.get(tarefa_id)
            if a is None:
                raise ErroSupervisor("Tarefa ativa sem worker supervisionado.")
            a.registro = self._transicionar(registro, E.CANCELANDO)
            self._sinalizar(a, forcar=False)
            a.parar_em = time.monotonic() + 1.0
            return a.registro

    def executar_ate_ocioso(self, *, timeout=120):
        prazo = time.monotonic() + timeout
        while True:
            self.ciclo()
            with self._mutex:
                if not self._ativas and not self.repositorio.listar(estado=E.PENDENTE):
                    return
            if time.monotonic() >= prazo:
                raise TimeoutError("Fila ainda não terminou.")
            time.sleep(0.02)

    def abandonar(self):
        """Último recurso após falha interna: encerra os grupos ativos e libera o bloqueio.

        Diferente de encerrar(), não cancela nem altera o estado persistido: a
        recuperação do próximo supervisor marca a tarefa como interrompida e
        limpa a área de trabalho. Se o grupo sobreviver, o bloqueio é mantido
        (o worker herda o descritor) e nenhum supervisor novo pode assumir.
        """
        with self._mutex:
            if self._fechado:
                return
            for a in self._ativas.values():
                self._sinalizar(a)
            for a in list(self._ativas.values()):
                try:
                    a.processo.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    pass
                prazo = time.monotonic() + 5
                while self._grupo_ativo(a):
                    if time.monotonic() >= prazo:
                        raise ErroSupervisor("Grupo ainda vivo após falha do supervisor.")
                    time.sleep(0.02)
                for fechar in (a.processo.stdin.close, lambda: os.close(a.leitura)):
                    try:
                        fechar()
                    except OSError:
                        pass
                if a.job is not None:
                    a.job.fechar()
                del self._ativas[a.registro.tarefa.id]
            self._fechado = True
            os.close(self._lock)

    def encerrar(self):
        with self._mutex:
            if self._fechado:
                return
            for a in self._ativas.values():
                # Fechar o programa não é cancelar: a tarefa fica "interrompida", pronta para repetir.
                if a.registro.tarefa.estado != E.CANCELANDO and a.parar_em is None:
                    a.encerrando = a.interrompida = True
                    self._sinalizar(a, forcar=False)
                    a.parar_em = time.monotonic() + 1.0
            if self._ativas:
                prazo = time.monotonic() + 10
                while self._ativas:
                    self.ciclo(reservar=False)
                    if time.monotonic() >= prazo:
                        raise ErroSupervisor("Não foi possível confirmar o encerramento do grupo.")
                    time.sleep(0.02)
            self._fechado = True
            # Não usar LOCK_UN: o worker pode possuir a mesma descrição de arquivo.
            os.close(self._lock)
