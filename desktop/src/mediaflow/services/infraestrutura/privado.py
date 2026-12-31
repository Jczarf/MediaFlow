"""Permissões do diretório de dados: histórico, registros e configuração privados.

O banco revela o que o usuário baixou; outros usuários locais não devem lê-lo.
Os arquivos baixados seguem as permissões normais do destino escolhido.
"""

import json
import logging
import os
import stat
from pathlib import Path
from tempfile import NamedTemporaryFile

logger = logging.getLogger(__name__)

MODO_DIRETORIO = 0o700
MODO_ARQUIVO = 0o600
NOME_BANCO = "tarefas.sqlite3"


def _do_mediaflow(nome: str) -> bool:
    return (nome.startswith(NOME_BANCO) or nome.startswith(".configuracao-")
            or nome.startswith(".apresentacao-")
            or nome in {"configuracao.json", "sessao.token", "logs", "downloads", "capas", "ondas", "legendas",
                        "aceite-termos.json", "preferencia-sobre.json", "preferencia-janela.json", "atualizacao.json",
                        # Gravado na raiz pela 0.6.1; hoje os avisos ficam em logs/.
                        "aviso.html"})


def caminho_redirecionado(caminho: Path) -> bool:
    try:
        info = caminho.lstat()
    except FileNotFoundError:
        return False
    # No Windows, junctions e outros reparse points também redirecionam o acesso.
    return stat.S_ISLNK(info.st_mode) or bool(
        getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT
    )


def pertence_ao_usuario(caminho: Path) -> bool:
    if caminho_redirecionado(caminho):
        return False
    if os.name == "nt":
        from mediaflow.services.infraestrutura import privado_windows
        return privado_windows.pertence_ao_usuario(caminho)
    return caminho.lstat().st_uid == os.getuid()


def preparar_diretorio(dados: Path) -> None:
    """Cria o diretório privado; restringe um existente somente se for dedicado.

    Dedicado significa conter apenas itens criados pelo MediaFlow (banco,
    configuração, logs/, downloads/): um --dados apontado por engano para uma
    pasta compartilhada não tem o modo alterado.
    """
    dados = Path(dados)
    dados.mkdir(mode=MODO_DIRETORIO, parents=True, exist_ok=True)
    if not pertence_ao_usuario(dados):
        if os.name == "nt":
            raise ValueError(f"A pasta de dados do MediaFlow pertence a outra conta do Windows: {dados}")
        return
    nomes = [item.name for item in dados.iterdir()]
    dedicado = all(_do_mediaflow(nome) for nome in nomes)
    if os.name == "nt":
        # Com a lista de downloads ali, a pasta já é a do MediaFlow: um arquivo a mais
        # (cópia do usuário, versão futura) não pode impedir o programa de abrir.
        if not dedicado and NOME_BANCO not in nomes:
            raise ValueError("Use um diretório próprio e dedicado aos dados do MediaFlow.")
        restringir_diretorio(dados)
    elif dedicado and stat.S_IMODE(dados.stat().st_mode) != MODO_DIRETORIO:
        os.chmod(dados, MODO_DIRETORIO)


def restringir_diretorio(caminho: Path) -> None:
    """Para subdiretórios que pertencem sempre ao MediaFlow (ex.: logs/)."""
    caminho = Path(caminho)
    if os.name == "nt":
        from mediaflow.services.infraestrutura import privado_windows
        if not pertence_ao_usuario(caminho):
            raise ValueError("Diretório privado não pertence ao usuário local.")
        privado_windows.restringir(caminho, diretorio=True)
    elif pertence_ao_usuario(caminho) and stat.S_IMODE(caminho.stat().st_mode) != MODO_DIRETORIO:
        os.chmod(caminho, MODO_DIRETORIO)


def criar_diretorio(caminho: Path, *, exist_ok: bool = False) -> None:
    """
    Cria um diretório privado. No Windows, o mode=0o700 do Python dá acesso ao
    dono e aos Administradores; criado "como administrador", o dono é o grupo e
    a própria pessoa perderia o acesso na abertura seguinte. Aqui vale o usuário.
    """
    caminho = Path(caminho)
    caminho.mkdir(mode=MODO_DIRETORIO, exist_ok=exist_ok)
    ceder_ao_usuario(caminho)


def ceder_ao_usuario(caminho: Path) -> None:
    """Dá o diretório à própria pessoa. Numa pasta de rede ou num disco sem permissões, fica como está."""
    if os.name == "nt":
        from mediaflow.services.infraestrutura import privado_windows
        try:
            if pertence_ao_usuario(caminho):
                privado_windows.restringir(caminho, diretorio=True)
        except Exception:
            logger.debug("Permissões do diretório não aplicadas.", exc_info=True)


def publicar_permissoes(caminho: Path) -> None:
    """O arquivo concluído segue as permissões do destino, e não as da área de trabalho."""
    if os.name == "nt":
        from mediaflow.services.infraestrutura import privado_windows
        privado_windows.herdar(caminho)


def proteger_arquivo(caminho: Path) -> None:
    caminho = Path(caminho)
    if os.name == "nt":
        from mediaflow.services.infraestrutura import privado_windows
        if not pertence_ao_usuario(caminho):
            raise ValueError("Arquivo privado não pertence ao usuário local.")
        privado_windows.restringir(caminho)
    elif caminho.exists() and pertence_ao_usuario(caminho) and stat.S_IMODE(caminho.stat().st_mode) != MODO_ARQUIVO:
        os.chmod(caminho, MODO_ARQUIVO)


def abrir_privado(caminho: Path, modo: str = "a", encoding: str | None = "utf-8", errors: str | None = None):
    """Abre para escrita criando com 600, independentemente do umask."""
    flags = os.O_WRONLY | os.O_CREAT | (os.O_APPEND if "a" in modo else os.O_TRUNC)
    if os.name == "nt" and caminho_redirecionado(caminho):
        raise ValueError("Arquivo privado redirecionado.")
    descritor = os.open(caminho, flags, MODO_ARQUIVO)
    try:
        if os.name == "nt":
            proteger_arquivo(caminho)
        else:
            os.fchmod(descritor, MODO_ARQUIVO)
        return open(descritor, modo, encoding=encoding, errors=errors)
    except BaseException:
        os.close(descritor)
        raise


def ler_json(arquivo: Path) -> dict:
    """Objeto JSON local; ausente, inválido ou redirecionado vale como vazio."""
    try:
        if not caminho_redirecionado(arquivo):
            dado = json.loads(arquivo.read_text(encoding="utf-8"))
            if isinstance(dado, dict):
                return dado
    except (ValueError, OSError):
        pass
    return {}


def gravar_json(arquivo: Path, dados: dict) -> None:
    """Troca atômica por um temporário privado no mesmo diretório."""
    temporario = None
    try:
        with NamedTemporaryFile(mode="w", encoding="utf-8", dir=arquivo.parent,
                                prefix=".apresentacao-", delete=False) as f:
            temporario = Path(f.name)
            json.dump(dados, f)
            f.flush()
            os.fsync(f.fileno())
        proteger_arquivo(temporario)
        temporario.replace(arquivo)
    finally:
        if temporario is not None:
            temporario.unlink(missing_ok=True)
