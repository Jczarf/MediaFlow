"""Identificadores de formato gravados nas tarefas.

- `mp4-N`: vídeo H.264 cujo menor lado é N.
- `mp4-N-vp9` e `mp4-N-av1`: o mesmo, no codec indicado.
- `mp4-ate-N`: playlist; a maior qualidade em H.264 até N.
- `mp4-max-N`: playlist; a maior qualidade até N, em qualquer codec do catálogo.
- `mp3-320`: áudio convertido. `m4a-original`: cópia da faixa AAC da origem.

O prefixo é a extensão do arquivo. O codec faz parte do identificador para que
um pedido em H.264, inclusive o de uma fila antiga, nunca seja atendido em outro.
"""

import re

EXTENSOES_AUDIO = ("mp3", "m4a")
M4A_ORIGINAL = "m4a-original"

_N = r"[1-9][0-9]{0,4}"
# Um único vídeo ou áudio, consultado individualmente.
PADRAO_EXATO = rf"(?:mp4-{_N}(?:-vp9|-av1)?|mp3-320|{M4A_ORIGINAL})"
PADRAO_FORMATO = rf"(?:{PADRAO_EXATO}|mp4-(?:ate|max)-{_N})"


def formato_valido(valor: object) -> bool:
    return isinstance(valor, str) and re.fullmatch(PADRAO_FORMATO, valor) is not None


def politica(formato_id: str) -> tuple[str, int] | None:
    """("ate" ou "max", limite) de um pedido de playlist; None para um formato exato."""
    partes = re.fullmatch(rf"mp4-(ate|max)-({_N})", formato_id)
    return (partes[1], int(partes[2])) if partes else None


def _video(formato_id: object) -> tuple[int, str] | None:
    """(qualidade, codec) de um vídeo exato."""
    partes = re.fullmatch(rf"mp4-({_N})(?:-(vp9|av1))?", formato_id) if isinstance(formato_id, str) else None
    return (int(partes[1]), partes[2] or "h264") if partes else None


def cabe_na_politica(pedido: str, efetivo: object) -> bool:
    """O formato produzido é o pedido ou uma qualidade que a política permite."""
    if efetivo == pedido:
        return True
    limite, video = politica(pedido), _video(efetivo)
    if limite is None or video is None:
        return False
    return video[0] <= limite[1] and (limite[0] == "max" or video[1] == "h264")


def ja_atendido(pedido: str, existentes: list[tuple[str, str]]) -> bool:
    """Algum arquivo existente, dado por (pedido, produzido), equivale ao pedido?

    Para "max", um arquivo abaixo do limite só equivale se a tarefa dele também
    buscou a maior qualidade até ali: do contrário, pode haver uma melhor.
    """
    limite = politica(pedido)
    for origem, produzido in existentes:
        if not cabe_na_politica(pedido, produzido):
            continue
        if limite is None or limite[0] == "ate" or _video(produzido)[0] == limite[1]:
            return True
        anterior = politica(origem)
        if anterior is not None and anterior[0] == "max" and anterior[1] >= limite[1]:
            return True
    return False
