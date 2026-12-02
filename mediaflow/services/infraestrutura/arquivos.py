"""Nomes portáveis e validação de arquivos publicados."""

import re
import unicodedata
from pathlib import Path

from mediaflow.services.infraestrutura.privado import caminho_redirecionado
from mediaflow.services.motor.recorte import trecho_do_registro


def nome_saida(titulo: str | None, formato_id: str, trecho=None) -> str:
    """Nome do arquivo publicado; um trecho entra como sufixo e nunca é cortado pelo limite."""
    extensao = formato_id.split("-")[0]
    sufixo = f" {trecho.sufixo()}" if trecho is not None else ""
    if not titulo:
        return f"media{sufixo}.{extensao}"
    nome = unicodedata.normalize("NFC", titulo)
    nome = "".join(" " if c in '<>:"/\\|?*' or unicodedata.category(c).startswith("C") else c for c in nome)
    nome = re.sub(r"\s+", " ", nome).strip(" .")
    # Limitar bytes, não somente caracteres, para sistemas de arquivos comuns.
    nome = nome.encode("utf-8")[:160 - len(sufixo.encode("utf-8"))].decode("utf-8", errors="ignore").rstrip(" .")
    if not nome:
        nome = "media"
    if re.fullmatch(r"(?:CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:\..*)?", nome, re.I):
        nome = "_" + nome
    return f"{nome}{sufixo}.{extensao}"


def apagar_publicado(registro) -> bool:
    """
    Apaga o arquivo que o MediaFlow publicou para a tarefa e a pasta própria
    dela, se ficar vazia. Só o que [arquivo_publicado] reconhece é apagado:
    um arquivo trocado, renomeado ou fora da pasta da tarefa fica onde está.
    """
    caminho = arquivo_publicado(registro)
    if caminho is None:
        return False
    try:
        caminho.unlink()
    except OSError:
        return False
    try:
        caminho.parent.rmdir()
    except OSError:
        pass
    return True


def arquivo_publicado(registro) -> Path | None:
    t = registro.tarefa
    p = t.arquivo
    if p is None or not p.is_absolute() or p.parent.name != t.id.hex:
        return None
    trecho = trecho_do_registro(registro)
    if p.name not in (nome_saida(registro.titulo, t.formato_id, trecho), nome_saida(None, t.formato_id, trecho)):
        return None
    try:
        if caminho_redirecionado(p) or caminho_redirecionado(p.parent) or p.resolve() != p:
            return None
        if not p.is_file() or p.stat().st_size != t.tamanho_bytes:
            return None
    except OSError:
        return None
    return p
