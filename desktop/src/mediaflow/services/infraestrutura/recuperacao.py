"""Recuperação de vínculos de arquivos publicados que foram movidos.

O MediaFlow publica cada arquivo em `<destino>/<id da tarefa>/<nome>`. Quando
as pastas são movidas para dentro da pasta de downloads configurada (o único
escopo aceito: escolhido e validado em Configurações; nenhum caminho vem do
cliente), o vínculo é refeito pela estrutura: pasta com o id da tarefa, nome
esperado (do título ou "media") e o tamanho registrado. Não há hash no banco:
arquivo solto, renomeado ou fora da pasta da tarefa nunca é ligado.

A varredura não segue links simbólicos nem junctions, não entra em outro volume
(ponto de montagem), ignora a área de trabalho e tem limites de profundidade e
de entradas. A prévia é determinística; a aplicação refaz a varredura, liga só
o que continua inequívoco e confirmado, e grava em uma transação condicional.
Nada é movido, copiado ou apagado; grupos, metadados e histórico não mudam.
"""

import os
import stat
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from uuid import UUID

from mediaflow.domain.tarefas import EstadoTarefa, trecho_do_registro
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado, nome_saida
from mediaflow.services.infraestrutura.privado import caminho_redirecionado

PROFUNDIDADE_MAXIMA = 6
ENTRADAS_MAXIMAS = 200_000
# Ordem da prévia e das contagens.
CATEGORIAS = ("recuperavel", "ambiguo", "conflito", "invalido", "ausente")
MOTIVOS = {
    "duplicado": "Há mais de uma cópia da pasta deste arquivo.",
    "em_uso": "Outro registro já aponta para este arquivo.",
    "tamanho": "O arquivo encontrado tem tamanho diferente do registrado.",
    "nome": "A pasta da tarefa existe, mas o arquivo foi renomeado.",
    "link": "O arquivo encontrado é um link ou atalho.",
    "tipo": "O caminho encontrado não é um arquivo comum.",
    "nao_encontrado": "Nenhuma pasta com o identificador deste arquivo na pasta de downloads.",
}


class VarreduraGrandeDemais(ValueError):
    """A pasta tem entradas demais para conferir com segurança numa só prévia."""


@dataclass(frozen=True, slots=True)
class Vinculo:
    registro: object
    categoria: str
    motivo: str | None = None
    novo: Path | None = None


@dataclass(frozen=True, slots=True)
class Previa:
    destino: Path
    disponiveis: frozenset[UUID]
    vinculos: list[Vinculo]


def _pastas_de_tarefas(destino: Path, procurados: set[str]) -> dict[str, list[Path]]:
    """Pastas cujo nome é o id (hex) de uma tarefa procurada, em qualquer nível permitido."""
    dispositivo = destino.stat().st_dev
    encontradas: dict[str, list[Path]] = defaultdict(list)
    pendentes = [(destino, 0)]
    vistas = 0
    while pendentes:
        pasta, nivel = pendentes.pop()
        try:
            with os.scandir(pasta) as iterador:
                entradas = sorted(iterador, key=lambda e: e.name)
        except OSError:
            continue
        for entrada in entradas:
            vistas += 1
            if vistas > ENTRADAS_MAXIMAS:
                raise VarreduraGrandeDemais("A pasta de downloads tem arquivos demais para a recuperação automática.")
            if nivel == 0 and entrada.name == ".mediaflow-work":
                continue
            try:
                if (entrada.is_symlink() or getattr(entrada, "is_junction", lambda: False)()
                        or not entrada.is_dir(follow_symlinks=False)):
                    continue
                caminho = Path(entrada.path)
                if caminho_redirecionado(caminho) or entrada.stat(follow_symlinks=False).st_dev != dispositivo:
                    continue
            except OSError:
                continue
            if entrada.name in procurados:
                encontradas[entrada.name].append(caminho)
            elif nivel < PROFUNDIDADE_MAXIMA:
                pendentes.append((caminho, nivel + 1))
    return {chave: sorted(valor) for chave, valor in encontradas.items()}


def _nomes(registro) -> list[str]:
    t = registro.tarefa
    trecho = trecho_do_registro(registro)
    return sorted({nome_saida(registro.titulo, t.formato_id, trecho), nome_saida(None, t.formato_id, trecho)})


def conferir_arquivo(caminho: Path, tamanho: int, dispositivo: int) -> str | None:
    """None se `caminho` é um arquivo comum, canônico, do mesmo volume e do tamanho registrado."""
    try:
        info = caminho.lstat()
        if caminho_redirecionado(caminho) or caminho_redirecionado(caminho.parent) or caminho.resolve() != caminho:
            return "link"
    except OSError:
        return "tipo"
    if not stat.S_ISREG(info.st_mode) or info.st_dev != dispositivo:
        return "tipo"
    return None if info.st_size == tamanho else "tamanho"


def _avaliar(registro, pastas: list[Path], dispositivo: int, ocupados: dict[Path, UUID]) -> Vinculo:
    if not pastas:
        return Vinculo(registro, "ausente", "nao_encontrado")
    validos, problemas = [], []
    for pasta in pastas:
        achados = [pasta / nome for nome in _nomes(registro) if os.path.lexists(pasta / nome)]
        if not achados:
            problemas.append("nome")
        for candidato in achados:
            problema = conferir_arquivo(candidato, registro.tarefa.tamanho_bytes, dispositivo)
            if problema:
                problemas.append(problema)
            else:
                validos.append(candidato)
    if len(pastas) > 1 or len(validos) > 1:
        return Vinculo(registro, "ambiguo", "duplicado")
    if not validos:
        # O problema mais específico primeiro.
        motivo = next(m for m in ("link", "tipo", "tamanho", "nome") if m in problemas)
        return Vinculo(registro, "invalido", motivo)
    dono = ocupados.get(validos[0])
    if dono is not None and dono != registro.tarefa.id:
        return Vinculo(registro, "conflito", "em_uso", validos[0])
    return Vinculo(registro, "recuperavel", None, validos[0])


def previa(repositorio, destino: Path) -> Previa:
    """Classifica todos os concluídos sem arquivo acessível; não altera nada."""
    concluidos = repositorio.listar(estado=EstadoTarefa.CONCLUIDO)
    indisponiveis = [r for r in concluidos if arquivo_publicado(r) is None]
    ocupados = {r.tarefa.arquivo: r.tarefa.id for r in concluidos if r.tarefa.arquivo is not None}
    pastas = _pastas_de_tarefas(destino, {r.tarefa.id.hex for r in indisponiveis}) if indisponiveis else {}
    dispositivo = destino.stat().st_dev
    vinculos = [_avaliar(r, pastas.get(r.tarefa.id.hex, []), dispositivo, ocupados) for r in indisponiveis]
    vinculos.sort(key=lambda v: (CATEGORIAS.index(v.categoria), (v.registro.titulo or "").casefold(), v.registro.tarefa.id.hex))
    return Previa(destino, frozenset(r.tarefa.id for r in concluidos) - {r.tarefa.id for r in indisponiveis}, vinculos)


def relativo(previa_: Previa, vinculo: Vinculo) -> str | None:
    return vinculo.novo.relative_to(previa_.destino).as_posix() if vinculo.novo is not None else None


def aplicar(repositorio, destino: Path, confirmados: dict[UUID, str]) -> tuple[list[UUID], list[tuple[UUID, str]]]:
    """
    Refaz a prévia e liga só os confirmados que continuam recuperáveis no mesmo
    caminho. Idempotente: um vínculo já refeito aparece como `ja_disponivel`.
    Devolve os ids ligados e os ignorados com o motivo.
    """
    atual = previa(repositorio, destino)
    por_id = {v.registro.tarefa.id: v for v in atual.vinculos}
    dispositivo = destino.stat().st_dev
    pedidos, ignorados = [], []
    for tarefa_id, caminho in confirmados.items():
        vinculo = por_id.get(tarefa_id)
        if vinculo is None:
            ignorados.append((tarefa_id, "ja_disponivel" if tarefa_id in atual.disponiveis else "inexistente"))
        elif vinculo.categoria != "recuperavel":
            ignorados.append((tarefa_id, vinculo.categoria))
        elif relativo(atual, vinculo) != caminho:
            ignorados.append((tarefa_id, "mudou"))
        else:
            r = vinculo.registro
            pedidos.append((tarefa_id, r.versao, r.tarefa.arquivo, vinculo.novo, r.tarefa.tamanho_bytes))
    ligados = repositorio.revincular(pedidos, lambda caminho, tamanho: conferir_arquivo(caminho, tamanho, dispositivo) is None)
    ignorados += [(pedido[0], "mudou") for pedido in pedidos if pedido[0] not in set(ligados)]
    return ligados, ignorados
