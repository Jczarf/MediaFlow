"""Backup e restauração da biblioteca do computador.

O backup é um documento JSON versionado com os registros concluídos, as
playlists, os nomes de grupos e coleções e a organização. Não inclui os
arquivos de vídeo e áudio, nem fila, tarefas em andamento, erros, miniaturas
(podem ser URLs assinadas), recibos, configurações, token de sessão ou logs.
Os dados saem de uma fotografia feita pela API de backup do SQLite.

Os caminhos vão relativos à pasta de downloads de quem exportou e, na
restauração, são sempre refeitos dentro da pasta de downloads atual: um
backup não aponta o MediaFlow para outro lugar do disco. O que não estiver lá
fica indisponível e pode voltar por "Procurar arquivos movidos".

A restauração mescla, sem substituir: só acrescenta registros, playlists,
nomes e ajustes que faltam. Registros já existentes (mesmo id) e conflitantes
ficam como estão. Tudo numa transação, com a fila parada e uma cópia da lista
anterior guardada antes, pela mesma API de backup.
"""

import hashlib
import json
import math
import re
from dataclasses import dataclass, field, replace
from datetime import UTC, datetime
from pathlib import Path, PurePosixPath
from uuid import UUID

from mediaflow import __version__
from mediaflow.domain.formatos import formato_valido
from mediaflow.domain.tarefas import LIMITE_NOME, EstadoTarefa, TarefaDownload, trecho_do_registro
from mediaflow.exceptions import URLInvalidaError
from mediaflow.repositories.backup import RepositorioBackup
from mediaflow.repositories.tarefas import RegistroTarefa
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado, nome_saida
from mediaflow.services.motor.origens import ORIGENS, identificar

TIPO = "mediaflow-biblioteca-computador"
# A versão 2 leva o nome e o artista editados.
VERSAO = 2
LIMITE_BYTES = 32 * 1024**2
LIMITE_REGISTROS = 50_000
SUFIXO_COPIA = ".antes-da-restauracao"
_HEX = re.compile(r"[0-9a-f]{32}")
_GRUPO = re.compile(r"(?:colecao|playlist):[0-9a-f]{32}")
_CHAVES = {"tipo", "versao", "exportado_em", "aplicativo", "inclui_midias", "registros", "playlists", "grupos",
           "organizacao"}
_CHAVES_REGISTRO = {"id", "url", "formato_id", "formato_efetivo", "titulo", "duracao", "tamanho_bytes", "criado_em",
                    "atualizado_em", "iniciado_em", "finalizado_em", "arquivado", "playlist", "posicao", "trecho",
                    "caminho", "nome"}
_CHAVES_REGISTRO_V2 = _CHAVES_REGISTRO | {"editado"}
_CHAVES_PLAYLIST = {"id", "origem", "id_externo", "url", "titulo", "autor", "total_origem", "formato_id", "criado_em"}
MOTIVOS = {
    "outro_conteudo": "Já existe um registro com o mesmo identificador e outro conteúdo.",
    "nao_concluido": "O identificador pertence a um item da fila que não está concluído.",
}


class BackupInvalido(ValueError):
    """Arquivo que não é um backup válido desta versão; nada é alterado."""


class BackupFuturo(BackupInvalido):
    """Backup de uma versão mais nova do formato."""


class RestauracaoRecusada(ValueError):
    """O estado mudou desde a prévia ou a fila não está parada."""


class ConferenciaFalhou(RuntimeError):
    """Gravou, mas a releitura não confere: a cópia anterior está guardada."""


# --- Exportação ---------------------------------------------------------------------------------


def _relativo(arquivo: str | None, destino: Path | None) -> tuple[str | None, str]:
    caminho = Path(arquivo)
    if destino is not None and caminho.is_absolute() and caminho.is_relative_to(destino):
        return caminho.relative_to(destino).as_posix(), caminho.name
    return None, caminho.name


def _url_aceita(url, playlist: bool = False) -> bool:
    if not isinstance(url, str) or not url.startswith("https://") or len(url) > 4096:
        return False
    try:
        endereco = identificar(url)
    except (URLInvalidaError, ValueError):
        return False
    return (endereco.tipo == "playlist") == playlist and not endereco.compartilhamento


def exportar(repositorio, destino: Path | None) -> tuple[bytes, int, int]:
    """Documento do backup, total exportado e registros deixados de fora (endereço não reconhecido)."""
    backup = RepositorioBackup(repositorio)
    with backup.instantaneo() as c:
        tarefas, playlists, grupos, ajustes = backup.ler(c)
    registros, ignorados = [], 0
    for t in tarefas:
        if not _url_aceita(t["url"]):
            ignorados += 1
            continue
        caminho, nome = _relativo(t["arquivo"], destino)
        registros.append({
            "id": t["id"], "url": t["url"], "formato_id": t["formato_id"], "formato_efetivo": t["formato_efetivo"],
            "titulo": t["titulo"], "duracao": t["duracao"], "tamanho_bytes": t["tamanho_bytes"],
            "criado_em": t["criado_em"], "atualizado_em": t["atualizado_em"], "iniciado_em": t["iniciado_em"],
            "finalizado_em": t["finalizado_em"], "arquivado": bool(t["arquivado"]), "playlist": t["grupo_id"],
            "posicao": t["posicao"],
            "trecho": [t["trecho_inicio"], t["trecho_fim"]] if t["trecho_inicio"] is not None else None,
            "caminho": caminho, "nome": nome,
            "editado": [t["nome"], t["artista"]] if t["nome"] is not None else None,
        })
    ids = {r["id"] for r in registros}
    usadas = {r["playlist"] for r in registros if r["playlist"]}
    listas = [{k: p[k] for k in _CHAVES_PLAYLIST} for p in playlists
              if p["id"] in usadas and _url_aceita(p["url"], playlist=True)]
    validas = {p["id"] for p in listas}
    for r in registros:
        if r["playlist"] not in validas:
            r["playlist"] = r["posicao"] = None
    organizacao = [{"id": a["tarefa_id"], "grupo": a["grupo"]} for a in ajustes if a["tarefa_id"] in ids
                   and (a["grupo"] is None or a["grupo"].startswith("colecao:") or a["grupo"][9:] in validas)]
    citados = {o["grupo"] for o in organizacao if o["grupo"]} | {f"playlist:{p}" for p in validas}
    documento = {
        "tipo": TIPO, "versao": VERSAO, "exportado_em": datetime.now(UTC).isoformat(timespec="seconds"),
        "aplicativo": __version__, "inclui_midias": False, "registros": registros, "playlists": listas,
        "grupos": [{"id": g["id"], "titulo": g["titulo"]} for g in grupos if g["id"] in citados],
        "organizacao": organizacao,
    }
    conteudo = json.dumps(documento, ensure_ascii=False, indent=1).encode("utf-8")
    # Conferir antes de entregar: o que sai precisa ser restaurável.
    if len(conteudo) > LIMITE_BYTES or len(ler(conteudo).registros) != len(registros):
        raise BackupInvalido("A biblioteca é grande demais para um backup.")
    return conteudo, len(registros), ignorados


# --- Leitura e validação ------------------------------------------------------------------------


@dataclass(frozen=True, slots=True)
class ItemBackup:
    registro: RegistroTarefa  # arquivo provisório: o caminho real é refeito na pasta atual
    caminho: tuple[str, ...] | None
    nome: str


@dataclass(frozen=True, slots=True)
class Backup:
    resumo: str
    exportado_em: str
    registros: list[ItemBackup]
    playlists: dict[str, dict]
    grupos: dict[str, str]
    organizacao: dict[str, str | None]


def _exigir(condicao, mensagem="O arquivo não é um backup válido da biblioteca."):
    if not condicao:
        raise BackupInvalido(mensagem)


def _texto(valor, limite, *, nulo=False, vazio=False):
    if valor is None:
        _exigir(nulo)
        return None
    _exigir(isinstance(valor, str) and len(valor) <= limite and "\x00" not in valor and (vazio or valor.strip()))
    return valor


def _inteiro(valor, minimo, maximo, *, nulo=False):
    if valor is None:
        _exigir(nulo)
        return None
    _exigir(type(valor) is int and minimo <= valor <= maximo)
    return valor


def _data(valor, *, nulo=False) -> datetime | None:
    if valor is None:
        _exigir(nulo)
        return None
    _exigir(isinstance(valor, str) and len(valor) <= 40)
    try:
        data = datetime.fromisoformat(valor)
    except ValueError:
        raise BackupInvalido("O arquivo não é um backup válido da biblioteca.") from None
    _exigir(data.utcoffset() is not None)
    return data.astimezone(UTC)


def _partes(caminho) -> tuple[str, ...] | None:
    """Caminho relativo portável; qualquer coisa que saia da pasta é recusada (o item vai para o lugar padrão)."""
    if caminho is None:
        return None
    _exigir(isinstance(caminho, str) and 0 < len(caminho) <= 4096)
    partes = PurePosixPath(caminho).parts
    if (caminho.startswith("/") or not partes or len(partes) > 16
            or any(p in (".", "..") or "\\" in p or ":" in p or "\x00" in p or len(p.encode()) > 255 for p in partes)):
        return None
    return partes


def _registro(dados, versao: int = VERSAO) -> ItemBackup:
    _exigir(isinstance(dados, dict) and set(dados) == (_CHAVES_REGISTRO if versao == 1 else _CHAVES_REGISTRO_V2))
    _exigir(isinstance(dados["id"], str) and _HEX.fullmatch(dados["id"]))
    _exigir(_url_aceita(dados["url"]))
    _exigir(formato_valido(dados["formato_id"]))
    _exigir(dados["formato_efetivo"] is None or formato_valido(dados["formato_efetivo"]))
    titulo = _texto(dados["titulo"], 2048, nulo=True)
    duracao = dados["duracao"]
    _exigir(duracao is None or (type(duracao) in (int, float) and math.isfinite(duracao) and 0 <= duracao < 1e7))
    tamanho = _inteiro(dados["tamanho_bytes"], 1, 2**53)
    _exigir(type(dados["arquivado"]) is bool)
    playlist = dados["playlist"]
    _exigir(playlist is None or (isinstance(playlist, str) and _HEX.fullmatch(playlist)))
    posicao = _inteiro(dados["posicao"], 1, 10**9, nulo=playlist is None)
    _exigir((playlist is None) == (posicao is None))
    trecho = dados["trecho"]
    if trecho is not None:
        _exigir(isinstance(trecho, list) and len(trecho) == 2)
        _inteiro(trecho[0], 0, 359_999)
        _inteiro(trecho[1], trecho[0] + 1, 360_000)
    nome = _texto(dados["nome"], 255)
    editado = dados.get("editado")
    if editado is not None:
        _exigir(isinstance(editado, list) and len(editado) == 2)
        _exigir(bool(_texto(editado[0], LIMITE_NOME).strip()) and isinstance(editado[1], str) and len(editado[1]) <= LIMITE_NOME)
    extensao = dados["formato_id"].split("-")[0]
    try:
        tarefa = TarefaDownload(
            id=UUID(hex=dados["id"]), url=dados["url"], formato_id=dados["formato_id"], estado=EstadoTarefa.CONCLUIDO,
            criado_em=_data(dados["criado_em"]), atualizado_em=_data(dados["atualizado_em"]),
            iniciado_em=_data(dados["iniciado_em"]), finalizado_em=_data(dados["finalizado_em"]),
            arquivo=Path(f"provisorio.{extensao}"), tamanho_bytes=tamanho,
        )
    except ValueError as erro:
        raise BackupInvalido("O arquivo não é um backup válido da biblioteca.") from erro
    registro = RegistroTarefa(
        tarefa=tarefa, versao=0, titulo=titulo, arquivado=dados["arquivado"], duracao=duracao,
        grupo_id=UUID(hex=playlist) if playlist else None, posicao=posicao, formato_efetivo=dados["formato_efetivo"],
        trecho_inicio=trecho[0] if trecho else None, trecho_fim=trecho[1] if trecho else None,
        nome=editado[0] if editado else None, artista=editado[1] if editado else None,
    )
    return ItemBackup(registro, _partes(dados["caminho"]), nome)


def _playlist(dados) -> dict:
    _exigir(isinstance(dados, dict) and set(dados) == _CHAVES_PLAYLIST)
    _exigir(isinstance(dados["id"], str) and _HEX.fullmatch(dados["id"]))
    _exigir(dados["origem"] in ORIGENS)
    _texto(dados["id_externo"], 128)
    _exigir(_url_aceita(dados["url"], playlist=True) and len(dados["url"]) <= 2048)
    _texto(dados["titulo"], 512)
    _texto(dados["autor"], 512, nulo=True)
    _inteiro(dados["total_origem"], 0, 10**9, nulo=True)
    _exigir(formato_valido(dados["formato_id"]))
    _data(dados["criado_em"])
    return dict(dados)


def ler(conteudo: bytes) -> Backup:
    """Validação rígida: tipo, versão, chaves, tipos, limites e referências cruzadas."""
    _exigir(isinstance(conteudo, bytes) and len(conteudo) <= LIMITE_BYTES, "O backup excede o tamanho aceito.")
    try:
        texto = conteudo.decode("utf-8")
        dados = json.loads(texto, parse_constant=lambda nome: (_ for _ in ()).throw(ValueError(nome)))
    except (UnicodeDecodeError, ValueError, RecursionError):
        raise BackupInvalido("O arquivo não é um backup válido da biblioteca.") from None
    _exigir(isinstance(dados, dict) and dados.get("tipo") == TIPO,
            "O arquivo não é um backup da biblioteca do MediaFlow para computador.")
    versao = dados.get("versao")
    _exigir(type(versao) is int and versao >= 1)
    if versao > VERSAO:
        raise BackupFuturo("O backup foi feito por uma versão mais nova do MediaFlow. Atualize o MediaFlow para restaurá-lo.")
    _exigir(set(dados) == _CHAVES and dados["inclui_midias"] is False)
    _texto(dados["aplicativo"], 64)
    _data(dados["exportado_em"])
    for chave in ("registros", "playlists", "grupos", "organizacao"):
        _exigir(isinstance(dados[chave], list) and len(dados[chave]) <= LIMITE_REGISTROS, "O backup excede o limite de itens.")

    registros = [_registro(r, versao) for r in dados["registros"]]
    ids = {i.registro.tarefa.id.hex for i in registros}
    _exigir(len(ids) == len(registros))
    playlists = {}
    for p in map(_playlist, dados["playlists"]):
        _exigir(p["id"] not in playlists)
        playlists[p["id"]] = p
    _exigir(all(i.registro.grupo_id is None or i.registro.grupo_id.hex in playlists for i in registros))
    grupos = {}
    for g in dados["grupos"]:
        _exigir(isinstance(g, dict) and set(g) == {"id", "titulo"} and isinstance(g["id"], str)
                and _GRUPO.fullmatch(g["id"]) and g["id"] not in grupos)
        grupos[g["id"]] = _texto(g["titulo"], 120).strip()
    organizacao = {}
    for o in dados["organizacao"]:
        _exigir(isinstance(o, dict) and set(o) == {"id", "grupo"} and o["id"] in ids and o["id"] not in organizacao)
        grupo = o["grupo"]
        _exigir(grupo is None or (isinstance(grupo, str) and _GRUPO.fullmatch(grupo)))
        _exigir(grupo is None or not grupo.startswith("colecao:") or grupo in grupos)
        organizacao[o["id"]] = grupo
    return Backup(hashlib.sha256(conteudo).hexdigest(), dados["exportado_em"], registros, playlists, grupos, organizacao)


# --- Prévia (plano) e restauração ----------------------------------------------------------------


@dataclass
class Plano:
    destino: Path
    resumo: str
    novos: list[tuple[ItemBackup, RegistroTarefa]] = field(default_factory=list)
    existentes: list[str] = field(default_factory=list)
    divergentes: list[str] = field(default_factory=list)
    conflitos: list[tuple[ItemBackup, str]] = field(default_factory=list)
    playlists_novas: list[dict] = field(default_factory=list)
    playlists_em_conflito: set[str] = field(default_factory=set)
    grupos_novos: dict[str, str] = field(default_factory=dict)
    ajustes: list[tuple[str, str | None]] = field(default_factory=list)
    disponiveis: int = 0
    fila_ativa: int = 0

    @property
    def assinatura(self) -> str:
        partes = [self.resumo, str(self.destino), json.dumps(
            [sorted((i.registro.tarefa.id.hex, str(r.tarefa.arquivo), r.grupo_id.hex if r.grupo_id else "")
                    for i, r in self.novos),
             sorted(self.existentes), sorted((i.registro.tarefa.id.hex, m) for i, m in self.conflitos),
             sorted(p["id"] for p in self.playlists_novas), sorted(self.grupos_novos), sorted(map(str, self.ajustes))])]
        return hashlib.sha256("\n".join(partes).encode()).hexdigest()


def _arquivo(item: ItemBackup, destino: Path) -> Path:
    """Sempre dentro da pasta atual: o caminho exportado, se for o de uma publicação; senão, o padrão."""
    r = item.registro
    trecho = trecho_do_registro(r)
    nomes = (nome_saida(r.titulo, r.tarefa.formato_id, trecho), nome_saida(None, r.tarefa.formato_id, trecho))
    partes = item.caminho
    if partes and len(partes) >= 2 and partes[-2] == r.tarefa.id.hex and partes[-1] in nomes:
        caminho = destino.joinpath(*partes)
        if caminho.is_relative_to(destino):
            return caminho
    nome = item.nome if item.nome in nomes else nomes[0]
    return destino / r.tarefa.id.hex / nome


def _grupo_efetivo(item: ItemBackup, backup: Backup) -> str | None:
    hexa = item.registro.tarefa.id.hex
    if hexa in backup.organizacao:
        return backup.organizacao[hexa]
    return f"playlist:{item.registro.grupo_id.hex}" if item.registro.grupo_id else None


def planejar(c, backup: Backup, destino: Path) -> Plano:
    """Decide, a partir do estado atual lido em `c`, o que seria acrescentado. Não grava."""
    repo = RepositorioBackup(None)
    plano = Plano(destino, backup.resumo, fila_ativa=repo.fila_ativa(c))
    atuais = repo.tarefas(c, [i.registro.tarefa.id.hex for i in backup.registros])
    organizacao_atual = repo.organizacao(c, list(atuais))
    playlists_atuais = repo.playlists(c, list(backup.playlists))
    for item in backup.registros:
        r = item.registro
        atual = atuais.get(r.tarefa.id.hex)
        if atual is None:
            continue
        if atual["estado"] != "concluido":
            plano.conflitos.append((item, "nao_concluido"))
        elif (atual["url"], atual["formato_id"], atual["tamanho_bytes"], atual["trecho_inicio"], atual["trecho_fim"]) != (
                r.tarefa.url, r.tarefa.formato_id, r.tarefa.tamanho_bytes, r.trecho_inicio, r.trecho_fim):
            plano.conflitos.append((item, "outro_conteudo"))
        else:
            plano.existentes.append(r.tarefa.id.hex)
            if (atual["titulo"], atual["nome"], atual["artista"], bool(atual["arquivado"]),
                    organizacao_atual.get(r.tarefa.id.hex)) != (
                    r.titulo, r.nome, r.artista, r.arquivado, _grupo_efetivo(item, backup)):
                plano.divergentes.append(r.tarefa.id.hex)

    novos = [i for i in backup.registros if i.registro.tarefa.id.hex not in atuais]
    # Playlists: reaproveitadas se forem a mesma; outra com o mesmo id não é tocada e o item fica avulso.
    disponiveis_playlists = set()
    for hexa in sorted({i.registro.grupo_id.hex for i in novos if i.registro.grupo_id}):
        p = backup.playlists[hexa]
        atual = playlists_atuais.get(hexa)
        if atual is None:
            plano.playlists_novas.append(p)
            disponiveis_playlists.add(hexa)
        elif (atual["origem"], atual["id_externo"], atual["formato_id"]) == (p["origem"], p["id_externo"], p["formato_id"]):
            disponiveis_playlists.add(hexa)
        else:
            plano.playlists_em_conflito.add(hexa)
    citados = set()
    for item in novos:
        r = item.registro
        if r.grupo_id is not None and r.grupo_id.hex not in disponiveis_playlists:
            r = replace(r, grupo_id=None, posicao=None)
        arquivo = _arquivo(item, destino)
        final = replace(r, tarefa=replace(r.tarefa, arquivo=arquivo))
        plano.novos.append((item, final))
        if arquivo_publicado(final) is not None:
            plano.disponiveis += 1
        hexa = r.tarefa.id.hex
        if hexa in backup.organizacao:
            grupo = backup.organizacao[hexa]
            if grupo is None or grupo.startswith("colecao:") or grupo[9:] in disponiveis_playlists:
                plano.ajustes.append((hexa, grupo))
                if grupo:
                    citados.add(grupo)
        if r.grupo_id is not None:
            citados.add(f"playlist:{r.grupo_id.hex}")
    existentes = repo.nomes_de_grupos(c, sorted(citados))
    plano.grupos_novos = {g: backup.grupos[g] for g in sorted(citados) if g in backup.grupos and g not in existentes}
    return plano


def _texto_data(data: datetime | None) -> str | None:
    return data.isoformat(timespec="microseconds") if data is not None else None


def _linha(r: RegistroTarefa) -> tuple:
    t = r.tarefa
    return (t.id.hex, t.url, t.formato_id, r.formato_efetivo, r.titulo,
            float(r.duracao) if r.duracao is not None else None, t.tamanho_bytes, _texto_data(t.criado_em),
            _texto_data(t.atualizado_em), _texto_data(t.iniciado_em), _texto_data(t.finalizado_em), int(r.arquivado),
            r.grupo_id.hex if r.grupo_id else None, r.posicao, r.trecho_inicio, r.trecho_fim, str(t.arquivo),
            r.nome, r.artista)


def previa(repositorio, backup: Backup, destino: Path) -> Plano:
    with repositorio._conexao(instantaneo=True) as c:
        return planejar(c, backup, destino)


def copia_anterior(repositorio) -> Path:
    return repositorio.caminho.with_name(repositorio.caminho.name + SUFIXO_COPIA)


def restaurar(repositorio, backup: Backup, destino: Path, assinatura: str) -> tuple[Plano, Path | None]:
    """
    Refaz o plano dentro da transação; se mudou desde a prévia, nada é gravado.
    Guarda a lista anterior (API de backup) e acrescenta numa transação só.
    Chamar com a fila parada (`SupervisorDownloads.com_fila_parada`).
    """
    repo = RepositorioBackup(repositorio)
    guardada = copia_anterior(repositorio)

    def operar(c):
        plano = planejar(c, backup, destino)
        if plano.fila_ativa:
            raise RestauracaoRecusada("Aguarde a conclusão ou cancelamento da fila.")
        if plano.assinatura != assinatura:
            raise RestauracaoRecusada("A biblioteca ou o backup mudaram desde a prévia. Confira de novo.")
        if not plano.novos:
            return plano, None
        repo.guardar_copia(guardada)
        repo.inserir(
            c, [_linha(r) for _, r in plano.novos],
            [tuple(p[k] if k != "criado_em" else _texto_data(_data(p[k])) for k in
                   ("id", "origem", "id_externo", "url", "titulo", "autor", "total_origem", "formato_id", "criado_em"))
             for p in plano.playlists_novas],
            list(plano.grupos_novos.items()), plano.ajustes,
        )
        return plano, guardada

    plano, guardada_ = repo.em_transacao(operar)
    if plano.novos:
        integridade, linhas = repo.conferir([r.tarefa.id.hex for _, r in plano.novos])
        esperado = {r.tarefa.id.hex: _linha(r) for _, r in plano.novos}
        if integridade != "ok" or {k: tuple(v) for k, v in linhas.items()} != esperado:
            raise ConferenciaFalhou(
                f"A restauração foi gravada, mas a conferência não bateu. A lista anterior está em {guardada.name}.")
    return plano, guardada_
