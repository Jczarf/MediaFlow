"""Configuração local persistente; somente sob o lock do supervisor."""

import json
import os
from pathlib import Path
from tempfile import NamedTemporaryFile, TemporaryDirectory

from mediaflow.services.infraestrutura.privado import caminho_redirecionado, pertence_ao_usuario


class DestinoIndisponivel(ValueError):
    """A pasta salva não está acessível agora (disco desconectado) ou não pôde ser lida."""

    def __init__(self, caminho: str):
        super().__init__("Destino salvo indisponível.")
        self.caminho = caminho


def ler_destino(banco: Path, padrao: Path) -> Path:
    config = banco.with_name("configuracao.json")
    if not config.exists():
        return padrao.resolve()
    try:
        dados = json.loads(config.read_text(encoding="utf-8"))
    except ValueError:
        raise DestinoIndisponivel("") from None
    if not isinstance(dados, dict) or set(dados) != {"destino"} or not isinstance(dados["destino"], str):
        raise DestinoIndisponivel("")
    caminho = Path(dados["destino"])
    try:
        disponivel = caminho.is_absolute() and caminho.is_dir() and caminho.resolve() == caminho
    except (OSError, ValueError):
        disponivel = False
    if not disponivel:
        raise DestinoIndisponivel(str(caminho))
    return caminho


def validar_destino(valor: str) -> Path:
    if not isinstance(valor, str) or not valor.strip():
        raise ValueError("Informe um diretório absoluto existente.")
    caminho = Path(valor)
    if not caminho.is_absolute() or not caminho.is_dir():
        raise ValueError("Informe um diretório absoluto existente.")
    if caminho_redirecionado(caminho):
        raise ValueError("Escolha um diretório sem redirecionamento.")
    caminho = caminho.resolve()
    if caminho == Path(caminho.anchor) or not pertence_ao_usuario(caminho):
        raise ValueError("Escolha um diretório pertencente ao usuário local.")
    trabalho = caminho / ".mediaflow-work"
    if caminho_redirecionado(trabalho) or (trabalho.exists() and (not trabalho.is_dir() or any(trabalho.iterdir()))):
        raise ValueError("O destino contém uma área de trabalho não vazia ou inválida.")
    # Testar escrita e hard link sem tocar nos arquivos do usuário.
    with TemporaryDirectory(prefix=".mediaflow-probe-", dir=caminho) as tmp:
        a = Path(tmp) / "a"
        a.write_bytes(b"mediaflow")
        os.link(a, Path(tmp) / "b")
    return caminho


def salvar_destino(banco: Path, destino: Path):
    config = banco.with_name("configuracao.json")
    temporario = None
    try:
        with NamedTemporaryFile(mode="w", encoding="utf-8", dir=config.parent,
                                prefix=".configuracao-", delete=False) as f:
            temporario = Path(f.name)
            json.dump({"destino": str(destino)}, f, ensure_ascii=False)
            f.flush()
            os.fsync(f.fileno())
        temporario.replace(config)
    finally:
        if temporario is not None:
            temporario.unlink(missing_ok=True)
