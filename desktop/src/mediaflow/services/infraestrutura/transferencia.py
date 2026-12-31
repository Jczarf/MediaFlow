"""Transferência dos arquivos da biblioteca para a pasta de downloads configurada.

Trocar a pasta em Configurações vale só para os próximos downloads. Esta ação,
sempre explícita, traz para a pasta atual os arquivos publicados que já estão
cadastrados e disponíveis (os que `arquivo_publicado` reconhece). Nada fora do
banco é varrido, movido ou apagado; indisponíveis ficam para a recuperação de
vínculos.

Cada arquivo vai para `<destino>/<id da tarefa>/<mesmo nome>`, como na
publicação de um download: pasta criada de forma exclusiva e `os.link`, sem
sobrescrever nada. No mesmo volume, o novo nome é um hard link do original
(mesmo inode, nenhum espaço extra). Em outro volume, a cópia é escrita na área
de trabalho do destino, relida e comparada com a origem por tamanho e SHA-256
calculados nos dois arquivos. Só então o vínculo muda, numa transação
condicional (versão e caminho antigo) que muda apenas o caminho. O original só
é apagado depois disso, se a confirmação pediu, e se ainda é o mesmo arquivo
(volume, inode, tamanho e data de modificação). Na dúvida, o original fica e a
cópia que sobrou é relatada, nunca apagada às cegas.
"""

import hashlib
import json
import logging
import os
import re
import shutil
import stat
from contextlib import contextmanager
from dataclasses import dataclass, field
from pathlib import Path
from threading import Event, Lock, Thread
from uuid import UUID

from mediaflow.domain.tarefas import EstadoTarefa
from mediaflow.repositories.tarefas import TarefaNaoEncontrada
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado
from mediaflow.services.infraestrutura.privado import caminho_redirecionado, publicar_permissoes

logger = logging.getLogger(__name__)

CATEGORIAS = ("transferivel", "conflito", "no_destino", "indisponivel")
# Folga mantida livre no destino depois das cópias.
MARGEM_BYTES = 64 * 1024**2
BLOCO = 1024 * 1024
PASTA_TEMPORARIA = "transferencia"
_TEMPORARIO = re.compile(r"[0-9a-f]{32}\.parcial")
MOTIVOS = {
    "pasta_ocupada": "Já existe uma pasta com o identificador deste arquivo na pasta de downloads.",
    "copia_anterior": "Há uma cópia de uma transferência anterior; ela será conferida antes de ser usada.",
}


class TransferenciaRecusada(ValueError):
    """A transferência não pode começar: a mensagem explica o motivo."""


class _Mudou(Exception):
    pass


class _Cancelada(Exception):
    pass


@dataclass(frozen=True, slots=True)
class Identidade:
    dispositivo: int
    inode: int
    tamanho: int
    modificado_ns: int

    @classmethod
    def de(cls, info: os.stat_result) -> "Identidade":
        return cls(info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns)


@dataclass(frozen=True, slots=True)
class Item:
    registro: object
    categoria: str
    motivo: str | None = None
    origem: Path | None = None
    final: Path | None = None
    identidade: Identidade | None = None
    # "vinculo" (mesmo volume), "copia" (outro volume) ou "retomada" (cópia anterior a conferir).
    modo: str | None = None


@dataclass(frozen=True, slots=True)
class Previa:
    destino: Path
    itens: list[Item]
    espaco_livre: int

    @property
    def transferiveis(self) -> list[Item]:
        return [i for i in self.itens if i.categoria == "transferivel"]

    @property
    def espaco_necessario(self) -> int:
        return sum(i.registro.tarefa.tamanho_bytes for i in self.transferiveis if i.modo == "copia")

    @property
    def espaco_suficiente(self) -> bool:
        return self.espaco_necessario == 0 or self.espaco_livre >= self.espaco_necessario + MARGEM_BYTES

    @property
    def assinatura(self) -> str:
        """Muda se qualquer item transferível mudar entre a prévia e a confirmação."""
        partes = [str(self.destino)] + sorted(
            json.dumps([i.registro.tarefa.id.hex, i.registro.versao, str(i.origem), i.modo,
                        i.identidade.inode, i.identidade.tamanho, i.identidade.modificado_ns])
            for i in self.transferiveis)
        return hashlib.sha256("\n".join(partes).encode()).hexdigest()


def destino_valido(destino: Path) -> bool:
    try:
        return (destino.is_absolute() and not caminho_redirecionado(destino) and destino.is_dir()
                and destino.resolve() == destino)
    except OSError:
        return False


def _mesmo_volume(origem: int, destino: int) -> bool:
    """No mesmo volume, o novo nome é um hard link; em outro, uma cópia conferida."""
    return origem == destino


def _avaliar(registro, destino: Path, dispositivo: int) -> Item:
    origem = arquivo_publicado(registro)
    if origem is None:
        return Item(registro, "indisponivel")
    if origem.is_relative_to(destino):
        return Item(registro, "no_destino", origem=origem)
    try:
        identidade = Identidade.de(origem.lstat())
    except OSError:
        return Item(registro, "indisponivel")
    pasta = destino / registro.tarefa.id.hex
    final = pasta / origem.name
    modo = "vinculo" if _mesmo_volume(identidade.dispositivo, dispositivo) else "copia"
    if os.path.lexists(pasta):
        try:
            info = final.lstat()
            retomavel = (not caminho_redirecionado(pasta) and pasta.is_dir() and stat.S_ISREG(info.st_mode)
                         and info.st_size == identidade.tamanho and final.resolve() == final
                         and sorted(os.listdir(pasta)) == [origem.name])
        except OSError:
            retomavel = False
        if not retomavel:
            return Item(registro, "conflito", "pasta_ocupada", origem, final, identidade)
        modo = "retomada"
    return Item(registro, "transferivel", "copia_anterior" if modo == "retomada" else None,
                origem, final, identidade, modo)


def previa(repositorio, destino: Path) -> Previa:
    """Classifica os concluídos pela pasta de downloads atual; não altera nada."""
    if not destino_valido(destino):
        raise TransferenciaRecusada("A pasta de downloads está indisponível. Confira Configurações.")
    dispositivo = destino.stat().st_dev
    itens = [_avaliar(r, destino, dispositivo) for r in repositorio.listar(estado=EstadoTarefa.CONCLUIDO)]
    itens.sort(key=lambda i: (CATEGORIAS.index(i.categoria), (i.registro.titulo or "").casefold(), i.registro.tarefa.id.hex))
    return Previa(destino, itens, shutil.disk_usage(destino).free)


def limpar_temporarios(trabalho: Path) -> list[str]:
    """
    Apaga só os temporários desta funcionalidade (`<id>.parcial`, arquivos comuns)
    deixados por uma transferência interrompida. Devolve o que ficou por não ser dela.
    """
    pasta = trabalho / PASTA_TEMPORARIA
    if not os.path.lexists(pasta):
        return []
    if caminho_redirecionado(pasta) or not pasta.is_dir():
        return [pasta.name]
    estranhos = []
    for entrada in os.scandir(pasta):
        if _TEMPORARIO.fullmatch(entrada.name) and entrada.is_file(follow_symlinks=False):
            Path(entrada.path).unlink(missing_ok=True)
        else:
            estranhos.append(entrada.name)
    if not estranhos:
        pasta.rmdir()
    return estranhos


# --- Execução -----------------------------------------------------------------------------------


@dataclass
class Andamento:
    """Estado observável da transferência (lido pela rota de andamento)."""
    fase: str = "ociosa"
    remover_originais: bool = False
    total: int = 0
    feitos: int = 0
    bytes_total: int = 0
    bytes_feitos: int = 0
    atual: str | None = None
    transferidos: int = 0
    originais_removidos: int = 0
    originais_mantidos: list[tuple[UUID, str]] = field(default_factory=list)
    ignorados: list[tuple[UUID, str]] = field(default_factory=list)
    # (id, motivo, caminho relativo da cópia que sobrou)
    residuais: list[tuple[UUID, str, str]] = field(default_factory=list)
    erro: str | None = None


def _abrir_origem(caminho: Path, identidade: Identidade) -> int:
    descritor = os.open(caminho, os.O_RDONLY | getattr(os, "O_BINARY", 0) | getattr(os, "O_NOFOLLOW", 0))
    if Identidade.de(os.fstat(descritor)) != identidade:
        os.close(descritor)
        raise _Mudou
    return descritor


def _resumo(descritor: int, sinal: Event, avancar=lambda n: None, saida: int | None = None) -> tuple[int, str]:
    """Lê até o fim; devolve tamanho e SHA-256 do que foi lido (e escrito em `saida`)."""
    resumo = hashlib.sha256()
    total = 0
    while bloco := os.read(descritor, BLOCO):
        if sinal.is_set():
            raise _Cancelada
        resumo.update(bloco)
        total += len(bloco)
        if saida is not None:
            vista = memoryview(bloco)
            while vista:
                vista = vista[os.write(saida, vista):]
        avancar(len(bloco))
    return total, resumo.hexdigest()


def _hash_arquivo(caminho: Path, sinal: Event) -> tuple[int, str]:
    descritor = os.open(caminho, os.O_RDONLY | getattr(os, "O_BINARY", 0) | getattr(os, "O_NOFOLLOW", 0))
    try:
        return _resumo(descritor, sinal)
    finally:
        os.close(descritor)


def _hash_origem(item: Item, sinal: Event, avancar=lambda n: None, saida: int | None = None) -> tuple[int, str]:
    """Lê a origem já aberta e conferida; falha se ela mudou durante a leitura."""
    descritor = _abrir_origem(item.origem, item.identidade)
    try:
        resultado = _resumo(descritor, sinal, avancar, saida)
        if Identidade.de(os.fstat(descritor)) != item.identidade or resultado[0] != item.identidade.tamanho:
            raise _Mudou
        return resultado
    finally:
        os.close(descritor)


def _copiar(item: Item, temporario: Path, sinal: Event, avancar) -> None:
    """Cópia para a área de trabalho, conferida por tamanho e SHA-256 relidos dos dois lados."""
    saida = os.open(temporario, os.O_WRONLY | os.O_CREAT | os.O_EXCL | getattr(os, "O_BINARY", 0)
                    | getattr(os, "O_NOFOLLOW", 0), 0o600)
    try:
        lido = _hash_origem(item, sinal, avancar, saida)
        os.fsync(saida)
    finally:
        os.close(saida)
    if os.name != "nt":
        os.chmod(temporario, stat.S_IMODE(item.origem.stat().st_mode) & 0o777)
    os.utime(temporario, ns=(item.identidade.modificado_ns, item.identidade.modificado_ns))
    if _hash_arquivo(temporario, sinal) != lido:
        raise OSError("A cópia não confere com o original (tamanho ou SHA-256).")


def _conferir_nova(caminho: Path, esperada: Identidade) -> bool:
    try:
        info = caminho.lstat()
        return (not caminho_redirecionado(caminho) and not caminho_redirecionado(caminho.parent)
                and stat.S_ISREG(info.st_mode) and caminho.resolve() == caminho
                and (info.st_dev, info.st_ino, info.st_size) == (esperada.dispositivo, esperada.inode, esperada.tamanho))
    except OSError:
        return False


def _apagar_com_pasta(caminho: Path) -> None:
    caminho.unlink()
    try:
        caminho.parent.rmdir()
    except OSError:
        pass


class Transferencia:
    """Execução de uma prévia confirmada, um arquivo por vez."""

    def __init__(self, repositorio, previa_: Previa, trabalho: Path, *, remover_originais: bool,
                 destino_atual, sinal: Event, andamento: Andamento, trava: Lock):
        self.repositorio = repositorio
        self.previa = previa_
        self.trabalho = trabalho
        self.remover = remover_originais
        self.destino_atual = destino_atual
        self.sinal = sinal
        self.andamento = andamento
        self.trava = trava

    def _atualizar(self, **campos):
        with self.trava:
            for chave, valor in campos.items():
                setattr(self.andamento, chave, valor)

    def _anotar(self, lista: str, valor):
        with self.trava:
            getattr(self.andamento, lista).append(valor)

    def _avancar(self, n: int):
        with self.trava:
            self.andamento.bytes_feitos += n

    def executar(self) -> Andamento:
        itens = self.previa.transferiveis
        self._atualizar(fase="transferindo", remover_originais=self.remover, total=len(itens),
                        bytes_total=sum(i.registro.tarefa.tamanho_bytes for i in itens))
        fim, erro = "concluida", None
        try:
            limpar_temporarios(self.trabalho)
            for item in itens:
                if self.sinal.is_set():
                    raise _Cancelada
                self._atualizar(atual=item.registro.exibido)
                self._item(item)
                with self.trava:
                    self.andamento.feitos += 1
        except _Cancelada:
            fim = "cancelada"
        except TransferenciaRecusada as motivo:
            fim, erro = "interrompida", str(motivo)
        except Exception:
            logger.exception("Transferência da biblioteca interrompida por falha inesperada.")
            fim, erro = "interrompida", "Falha inesperada; os originais que faltavam continuam no lugar."
        finally:
            try:
                limpar_temporarios(self.trabalho)
            except OSError:
                logger.warning("Temporários da transferência não puderam ser limpos agora.")
            self._atualizar(fase=fim, erro=erro, atual=None)
        return self.andamento

    def _item(self, item: Item) -> None:
        tarefa_id = item.registro.tarefa.id
        tamanho = item.registro.tarefa.tamanho_bytes
        destino = self.previa.destino
        if self.destino_atual() != destino or not destino_valido(destino):
            raise TransferenciaRecusada("A pasta de downloads mudou ou ficou indisponível.")
        # Revalidar contra o banco e o disco: nada pode ter mudado desde a prévia.
        try:
            registro = self.repositorio.obter(tarefa_id)
        except TarefaNaoEncontrada:
            self._anotar("ignorados", (tarefa_id, "removido"))
            return
        try:
            atual = Identidade.de(item.origem.lstat())
        except OSError:
            atual = None
        if (registro.versao != item.registro.versao or registro.tarefa.arquivo != item.origem
                or arquivo_publicado(registro) != item.origem or atual != item.identidade):
            self._anotar("ignorados", (tarefa_id, "mudou"))
            return
        if item.modo == "copia" and shutil.disk_usage(destino).free < tamanho + MARGEM_BYTES:
            raise TransferenciaRecusada("Espaço insuficiente na pasta de downloads.")

        criada = item.modo != "retomada"
        try:
            nova = self._publicar(item)
        except FileExistsError:
            self._anotar("ignorados", (tarefa_id, "conflito"))
            return
        except _Mudou:
            self._anotar("ignorados", (tarefa_id, "mudou"))
            return
        except _Cancelada:
            raise
        except OSError as falha:
            raise TransferenciaRecusada(
                "Espaço insuficiente na pasta de downloads." if getattr(falha, "errno", None) == 28
                else "Não foi possível copiar um arquivo; o original continua no lugar.") from falha
        if nova is None:
            # Cópia anterior divergente: fica onde está, sem uso.
            self._anotar("ignorados", (tarefa_id, "conflito"))
            return
        if item.modo == "vinculo":
            self._avancar(tamanho)

        try:
            ligados = self.repositorio.revincular(
                [(tarefa_id, item.registro.versao, item.origem, item.final, tamanho)],
                lambda caminho, _tamanho: _conferir_nova(caminho, nova))
        except Exception as falha:
            logger.warning("Tarefa %s: vínculo da transferência não gravado (%s).", tarefa_id, type(falha).__name__)
            self._desfazer(tarefa_id, item, nova, criada)
            raise TransferenciaRecusada("Não foi possível gravar a biblioteca; o original continua no lugar.") from falha
        if tarefa_id not in ligados:
            self._desfazer(tarefa_id, item, nova, criada)
            self._anotar("ignorados", (tarefa_id, "mudou"))
            return
        with self.trava:
            self.andamento.transferidos += 1
        if self.remover:
            self._remover_original(tarefa_id, item)

    def _publicar(self, item: Item) -> Identidade | None:
        """Põe o arquivo no destino sem sobrescrever; devolve a identidade do que ficou lá."""
        if item.modo == "retomada":
            if not _conferir_nova(item.final, Identidade.de(item.final.lstat())):
                raise _Mudou
            antes = Identidade.de(item.final.lstat())
            if _hash_arquivo(item.final, self.sinal) != _hash_origem(item, self.sinal, self._avancar):
                return None
            return antes if Identidade.de(item.final.lstat()) == antes else None
        pasta = item.final.parent
        os.mkdir(pasta)
        try:
            if item.modo == "vinculo":
                try:
                    os.link(item.origem, item.final, follow_symlinks=False)
                except (NotImplementedError, TypeError):
                    os.link(item.origem, item.final)
                if Identidade.de(item.final.lstat()) != item.identidade:
                    item.final.unlink()
                    raise _Mudou
            else:
                temporarios = self.trabalho / PASTA_TEMPORARIA
                temporarios.mkdir(mode=0o700, exist_ok=True)
                if caminho_redirecionado(temporarios):
                    raise OSError("Área temporária inválida.")
                temporario = temporarios / f"{item.registro.tarefa.id.hex}.parcial"
                try:
                    _copiar(item, temporario, self.sinal, self._avancar)
                    os.link(temporario, item.final)
                finally:
                    temporario.unlink(missing_ok=True)
        except BaseException:
            try:
                pasta.rmdir()
            except OSError:
                pass
            raise
        try:
            publicar_permissoes(item.final)
        except Exception:
            logger.warning("Tarefa %s: permissões do destino não aplicadas.", item.registro.tarefa.id)
        return Identidade.de(item.final.lstat())

    def _desfazer(self, tarefa_id: UUID, item: Item, nova: Identidade, criada: bool) -> None:
        """O vínculo não mudou: a cópia nova sai, se for comprovadamente a criada aqui."""
        relativo = item.final.relative_to(self.previa.destino).as_posix()
        try:
            registrado = self.repositorio.obter(tarefa_id).tarefa.arquivo
        except TarefaNaoEncontrada:
            registrado = None
        except Exception:
            self._anotar("residuais", (tarefa_id, "banco", relativo))
            return
        if registrado == item.final:
            return
        if not criada:
            self._anotar("residuais", (tarefa_id, "anterior", relativo))
            return
        if not _conferir_nova(item.final, nova):
            self._anotar("residuais", (tarefa_id, "mudou", relativo))
            return
        try:
            _apagar_com_pasta(item.final)
        except OSError:
            self._anotar("residuais", (tarefa_id, "em_uso", relativo))

    def _remover_original(self, tarefa_id: UUID, item: Item) -> None:
        try:
            nova = arquivo_publicado(self.repositorio.obter(tarefa_id))
        except TarefaNaoEncontrada:
            nova = None
        if nova != item.final:
            # Excluído ou alterado por outra ação logo depois: o original não é tocado.
            self._anotar("originais_mantidos", (tarefa_id, "mudou"))
            return
        try:
            intacto = (not caminho_redirecionado(item.origem) and not caminho_redirecionado(item.origem.parent)
                       and item.origem.resolve() == item.origem
                       and Identidade.de(item.origem.lstat()) == item.identidade)
        except OSError:
            intacto = False
        if not intacto:
            self._anotar("originais_mantidos", (tarefa_id, "mudou"))
            return
        try:
            _apagar_com_pasta(item.origem)
        except PermissionError:
            # Windows: o arquivo está aberto (player ou outro programa).
            self._anotar("originais_mantidos", (tarefa_id, "em_uso"))
            return
        except OSError:
            self._anotar("originais_mantidos", (tarefa_id, "erro"))
            return
        with self.trava:
            self.andamento.originais_removidos += 1


class Transferencias:
    """Uma transferência por vez, em thread própria; a rota só inicia, consulta e cancela."""

    def __init__(self):
        self._trava = Lock()
        self._exclusiva = Lock()
        self._sinal = Event()
        self._thread: Thread | None = None
        self._andamento = Andamento()

    def ativa(self) -> bool:
        return self._thread is not None and self._thread.is_alive()

    @contextmanager
    def exclusivo(self):
        """Impede que a pasta de downloads mude enquanto uma transferência começa ou corre."""
        with self._exclusiva:
            if self.ativa():
                raise TransferenciaRecusada("Aguarde a transferência da biblioteca terminar.")
            yield

    def iniciar(self, repositorio, previa_: Previa, trabalho: Path, *, remover_originais: bool, destino_atual) -> Andamento:
        """Chamar dentro de `exclusivo()`."""
        self._sinal = Event()
        self._andamento = Andamento(fase="transferindo", remover_originais=remover_originais,
                                    total=len(previa_.transferiveis))
        trabalho_ = Transferencia(repositorio, previa_, trabalho, remover_originais=remover_originais,
                                  destino_atual=destino_atual, sinal=self._sinal, andamento=self._andamento,
                                  trava=self._trava)
        self._thread = Thread(target=trabalho_.executar, name="mediaflow-transferencia", daemon=True)
        self._thread.start()
        return self.andamento()

    def andamento(self) -> Andamento:
        with self._trava:
            a = self._andamento
            return Andamento(a.fase, a.remover_originais, a.total, a.feitos, a.bytes_total, a.bytes_feitos, a.atual,
                             a.transferidos, a.originais_removidos, list(a.originais_mantidos), list(a.ignorados),
                             list(a.residuais), a.erro)

    def cancelar(self) -> None:
        self._sinal.set()

    def encerrar(self, timeout: float = 20) -> None:
        self._sinal.set()
        if self._thread is not None:
            self._thread.join(timeout)
