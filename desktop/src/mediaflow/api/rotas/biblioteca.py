"""Grupos visuais e filas de reprodução da biblioteca local."""

import base64
import json
from collections.abc import Iterator
from contextlib import contextmanager
from dataclasses import asdict
from uuid import UUID

from fastapi import APIRouter, HTTPException, Query, Request, Response

from mediaflow.api.dependencias import obter_runtime, protecao_docs
from mediaflow.repositories.biblioteca import (
    GrupoBibliotecaInexistente, RepositorioBiblioteca, SelecaoBibliotecaDesatualizada,
)
from mediaflow.repositories.tarefas import LIMITE_PAGINA
from mediaflow.schemas.biblioteca import (
    AndamentoTransferencia, AplicarRecuperacao, ChaveGrupo, CriarColecaoBiblioteca, EditarNomes, FaixaBiblioteca, GrupoBibliotecaPublico,
    IgnoradoRecuperacao, IniciarTransferencia, ItemRecuperacao, ItemTransferencia, NomeGrupoBiblioteca,
    OcorrenciaTransferencia, PaginaGruposBiblioteca, PaginaMembrosBiblioteca,
    PaginaReproducaoBiblioteca, PreviaRecuperacao, PreviaTransferencia, ResultadoRecuperacao, SelecaoOrganizacao,
)
from mediaflow.repositories.tarefas import TarefaNaoEncontrada
from mediaflow.services.infraestrutura import recuperacao, transferencia
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado
from mediaflow.services.motor.origens import PREFIXOS_CANONICOS

router = APIRouter(prefix="/api/biblioteca")


@contextmanager
def _organizacao(request: Request) -> Iterator[RepositorioBiblioteca]:
    try:
        yield RepositorioBiblioteca(obter_runtime(request).repositorio)
    except GrupoBibliotecaInexistente as erro:
        raise HTTPException(404, str(erro)) from erro
    except SelecaoBibliotecaDesatualizada as erro:
        raise HTTPException(409, str(erro)) from erro


@router.get("/grupos", response_model=PaginaGruposBiblioteca)
def listar_grupos(
    request: Request, busca: str = Query("", max_length=200), origem: str = Query("", max_length=20),
    tipo: str = Query("", pattern="^(?:video|audio)?$"),
    ordem: str = Query("recentes", pattern="^(?:recentes|nome|tamanho)$"),
    pagina: int = Query(0, ge=0, le=10**9), limite: int = Query(24, ge=1, le=LIMITE_PAGINA),
) -> PaginaGruposBiblioteca:
    if origem and origem not in PREFIXOS_CANONICOS:
        raise HTTPException(400, "Origem desconhecida.")
    with _organizacao(request) as repo:
        itens, total = repo.grupos(busca=busca, prefixos=PREFIXOS_CANONICOS.get(origem), tipo=tipo or None,
                                  pagina=pagina, limite=limite, ordem=ordem)
    return PaginaGruposBiblioteca(itens=[GrupoBibliotecaPublico(**asdict(g)) for g in itens], total=total)


@router.post("/grupos", status_code=201, dependencies=[protecao_docs])
def criar_colecao(dados: CriarColecaoBiblioteca, request: Request) -> dict[str, str | None]:
    with _organizacao(request) as repo:
        return {"id": repo.organizar(dados.ids, titulo=dados.titulo)}


@router.post("/grupos/{grupo}/renomear", status_code=204, response_class=Response, dependencies=[protecao_docs])
def renomear_grupo(grupo: ChaveGrupo, dados: NomeGrupoBiblioteca, request: Request) -> None:
    with _organizacao(request) as repo:
        repo.renomear(grupo, dados.titulo)


@router.post("/nomes", status_code=204, response_class=Response, dependencies=[protecao_docs])
def editar_nomes(dados: EditarNomes, request: Request) -> None:
    """Muda como os arquivos aparecem no programa e nas cópias salvas; o arquivo na pasta não muda."""
    with _organizacao(request) as repo:
        repo.editar_nomes({i.id: (i.nome, i.artista) if i.nome is not None else None for i in dados.itens})


@router.post("/grupos/{grupo}/mover", status_code=204, response_class=Response, dependencies=[protecao_docs])
def mover_para_grupo(grupo: ChaveGrupo, dados: SelecaoOrganizacao, request: Request) -> None:
    with _organizacao(request) as repo:
        repo.organizar(dados.ids, destino=grupo)


@router.post("/grupos/{grupo}/retirar", status_code=204, response_class=Response, dependencies=[protecao_docs])
def retirar_do_grupo(grupo: ChaveGrupo, dados: SelecaoOrganizacao, request: Request) -> None:
    with _organizacao(request) as repo:
        repo.organizar(dados.ids, origem=grupo)


@router.post("/grupos/{grupo}/desagrupar", status_code=204, response_class=Response, dependencies=[protecao_docs])
def desagrupar(grupo: ChaveGrupo, request: Request) -> None:
    with _organizacao(request) as repo:
        repo.desagrupar(grupo)


@router.get("/grupos/{grupo}/membros", response_model=PaginaMembrosBiblioteca)
def membros(
    grupo: ChaveGrupo, request: Request, apos: UUID | None = None,
    limite: int = Query(LIMITE_PAGINA, ge=1, le=LIMITE_PAGINA),
) -> PaginaMembrosBiblioteca:
    registros, proximo = obter_runtime(request).repositorio.percorrer_biblioteca(
        apos=apos, limite=limite, grupo=grupo,
    )
    return PaginaMembrosBiblioteca(ids=[r.tarefa.id for r in registros], proximo=proximo)


@router.get("/composicao")
def composicao(
    request: Request, grupo: ChaveGrupo | None = None, origem: str = Query("", max_length=20),
) -> dict[str, int | str | list[str] | None]:
    """Totais do escopo; com `origem`, só os dela. `origens` lista sempre todas as que têm arquivo."""
    if origem and origem not in PREFIXOS_CANONICOS:
        raise HTTPException(422, "Origem não reconhecida.")
    prefixos = PREFIXOS_CANONICOS.get(origem)
    with _organizacao(request) as repo:
        if grupo is not None:
            return repo.composicao(grupo, prefixos)
        return {**repo.composicao(prefixos=prefixos), "origens": repo.origens(PREFIXOS_CANONICOS)}


def _codificar_posicao(ordem: str, posicao: tuple[str | int, int] | None) -> str | None:
    if posicao is None:
        return None
    return base64.urlsafe_b64encode(json.dumps([ordem, *posicao]).encode()).decode().rstrip("=")


def _ler_posicao(ordem: str, valor: str) -> tuple[str | int, int]:
    """Posição opaca devolvida em `proximo`: ordem, chave da ordem e rowid."""
    try:
        dados = json.loads(base64.urlsafe_b64decode(valor + "=" * (-len(valor) % 4)))
    except ValueError:
        dados = None
    tipo_chave = int if ordem == "tamanho" else str
    if (not isinstance(dados, list) or len(dados) != 3 or dados[0] != ordem
            or type(dados[1]) is not tipo_chave or type(dados[2]) is not int):
        raise HTTPException(400, "Posição de reprodução inválida.")
    return dados[1], dados[2]


@router.get("/reproducao", response_model=PaginaReproducaoBiblioteca)
def reproducao(
    request: Request, grupo: ChaveGrupo | None = None, apos: str | None = Query(None, max_length=2048),
    limite: int = Query(LIMITE_PAGINA, ge=1, le=LIMITE_PAGINA),
    busca: str = Query("", max_length=200), origem: str = Query("", max_length=20),
    ordem: str | None = Query(None, pattern="^(?:recentes|nome|tamanho|colecao)$"),
    tipo: str = Query("audio", pattern="^(?:video|audio)$"),
) -> PaginaReproducaoBiblioteca:
    """
    Áudios ou vídeos disponíveis do escopo. Sem `ordem`, `busca` e `origem`, percorre por
    id e `apos` é o UUID do último item. Com eles, segue os filtros e a ordem
    da listagem da biblioteca, e `apos`/`proximo` são posições opacas.
    """
    if origem and origem not in PREFIXOS_CANONICOS:
        raise HTTPException(400, "Origem desconhecida.")
    repositorio = obter_runtime(request).repositorio
    if ordem is None and not busca.strip() and not origem:
        try:
            anterior = UUID(apos) if apos is not None else None
        except ValueError as erro:
            raise HTTPException(422, "Posição de reprodução inválida.") from erro
        registros, ultimo = repositorio.percorrer_biblioteca(
            apos=anterior, limite=limite, grupo=grupo, tipo=tipo,
        )
        proximo = str(ultimo) if ultimo else None
    else:
        ordem = ordem or "recentes"
        registros, posicao = repositorio.percorrer_midias(
            tipo=tipo, ordem=ordem, apos=_ler_posicao(ordem, apos) if apos is not None else None, limite=limite,
            grupo=grupo, busca=busca, prefixos=PREFIXOS_CANONICOS.get(origem),
        )
        proximo = _codificar_posicao(ordem, posicao)
    itens = []
    for registro in registros:
        tarefa = registro.tarefa
        arquivo = arquivo_publicado(registro)
        if arquivo is not None:
            itens.append(FaixaBiblioteca(id=tarefa.id, titulo=registro.titulo, nome=registro.nome,
                                        artista=registro.artista, nome_arquivo=arquivo.name,
                                        formato_id=tarefa.formato_id, duracao=registro.duracao,
                                        arquivo_url=f"/api/downloads/{tarefa.id}/arquivo"))
    return PaginaReproducaoBiblioteca(itens=itens, proximo=proximo)


# Itens descritos numa prévia; os recuperáveis vêm primeiro.
LIMITE_PREVIA = 2000


def _destino_da_recuperacao(request: Request):
    supervisor = obter_runtime(request).supervisor
    if getattr(supervisor, "destino_indisponivel", None) is not None:
        raise HTTPException(409, "A pasta de downloads está indisponível. Confira Configurações.")
    return supervisor.destino


@router.get("/recuperacao", response_model=PreviaRecuperacao)
def previa_recuperacao(request: Request) -> PreviaRecuperacao:
    """
    Prévia, sem alterar nada, dos arquivos indisponíveis que podem voltar a ser
    ligados dentro da pasta de downloads configurada (pasta da tarefa, nome e
    tamanho). O escopo nunca vem do cliente.
    """
    destino = _destino_da_recuperacao(request)
    try:
        previa = recuperacao.previa(obter_runtime(request).repositorio, destino)
    except recuperacao.VarreduraGrandeDemais as erro:
        raise HTTPException(422, str(erro)) from erro
    totais = dict.fromkeys(recuperacao.CATEGORIAS, 0)
    for vinculo in previa.vinculos:
        totais[vinculo.categoria] += 1
    itens = [ItemRecuperacao(
        id=v.registro.tarefa.id, titulo=v.registro.exibido, categoria=v.categoria,
        motivo=recuperacao.MOTIVOS.get(v.motivo), caminho=recuperacao.relativo(previa, v),
    ) for v in previa.vinculos[:LIMITE_PREVIA]]
    return PreviaRecuperacao(destino=str(destino), disponiveis=len(previa.disponiveis), totais=totais,
                             itens=itens, truncado=len(previa.vinculos) > LIMITE_PREVIA)


@router.post("/recuperacao", response_model=ResultadoRecuperacao, dependencies=[protecao_docs])
def aplicar_recuperacao(dados: AplicarRecuperacao, request: Request) -> ResultadoRecuperacao:
    """Liga os vínculos confirmados que continuam inequívocos; o resto volta com o motivo."""
    destino = _destino_da_recuperacao(request)
    if dados.destino != str(destino):
        raise HTTPException(409, "A pasta de downloads mudou. Refaça a busca.")
    confirmados = {v.id: v.caminho for v in dados.vinculos}
    try:
        ligados, ignorados = recuperacao.aplicar(obter_runtime(request).repositorio, destino, confirmados)
    except recuperacao.VarreduraGrandeDemais as erro:
        raise HTTPException(422, str(erro)) from erro
    return ResultadoRecuperacao(vinculados=len(ligados),
                                ignorados=[IgnoradoRecuperacao(id=i, motivo=m) for i, m in ignorados])


# Ocorrências descritas no andamento de uma transferência.
LIMITE_OCORRENCIAS = 200


def _previa_transferencia(runtime):
    destino = runtime.destino_atual()
    if destino is None:
        raise HTTPException(409, "A pasta de downloads está indisponível. Confira Configurações.")
    try:
        return transferencia.previa(runtime.repositorio, destino)
    except transferencia.TransferenciaRecusada as erro:
        raise HTTPException(409, str(erro)) from erro


@router.get("/transferencia", response_model=PreviaTransferencia)
def previa_transferencia(request: Request) -> PreviaTransferencia:
    """
    Prévia, sem alterar nada, da transferência dos arquivos já cadastrados e
    disponíveis para a pasta de downloads atual. Só o banco é consultado; o
    destino nunca vem do cliente.
    """
    runtime = obter_runtime(request)
    if runtime.transferencias.ativa():
        raise HTTPException(409, "Uma transferência da biblioteca já está em andamento.")
    previa = _previa_transferencia(runtime)
    totais = dict.fromkeys(transferencia.CATEGORIAS, 0)
    for item in previa.itens:
        totais[item.categoria] += 1
    descritos = [i for i in previa.itens if i.categoria in ("transferivel", "conflito")]
    itens = [ItemTransferencia(
        id=i.registro.tarefa.id, titulo=i.registro.exibido, categoria=i.categoria,
        tamanho_bytes=i.registro.tarefa.tamanho_bytes, motivo=transferencia.MOTIVOS.get(i.motivo), modo=i.modo,
    ) for i in descritos[:LIMITE_PREVIA]]
    return PreviaTransferencia(
        destino=str(previa.destino), totais=totais,
        bytes_transferir=sum(i.registro.tarefa.tamanho_bytes for i in previa.transferiveis),
        espaco_necessario=previa.espaco_necessario, espaco_livre=previa.espaco_livre,
        espaco_suficiente=previa.espaco_suficiente, itens=itens, truncado=len(descritos) > LIMITE_PREVIA,
        assinatura=previa.assinatura,
    )


def _andamento(runtime) -> AndamentoTransferencia:
    a = runtime.transferencias.andamento()
    titulos = {}

    def titulo(tarefa_id):
        if tarefa_id not in titulos:
            try:
                titulos[tarefa_id] = runtime.repositorio.obter(tarefa_id).exibido
            except TarefaNaoEncontrada:
                titulos[tarefa_id] = None
        return titulos[tarefa_id]

    def ocorrencias(lista):
        return [OcorrenciaTransferencia(id=o[0], titulo=titulo(o[0]), motivo=o[1], caminho=o[2] if len(o) > 2 else None)
                for o in lista[:LIMITE_OCORRENCIAS]]

    return AndamentoTransferencia(
        fase=a.fase, remover_originais=a.remover_originais, total=a.total, feitos=a.feitos,
        bytes_total=a.bytes_total, bytes_feitos=a.bytes_feitos, atual=a.atual, transferidos=a.transferidos,
        originais_removidos=a.originais_removidos, originais_mantidos=ocorrencias(a.originais_mantidos),
        ignorados=ocorrencias(a.ignorados), residuais=ocorrencias(a.residuais), erro=a.erro,
    )


@router.post("/transferencia", status_code=202, response_model=AndamentoTransferencia, dependencies=[protecao_docs])
def iniciar_transferencia(dados: IniciarTransferencia, request: Request) -> AndamentoTransferencia:
    """
    Começa a transferência confirmada. A prévia é refeita: se a pasta, algum
    item ou o espaço mudaram, nada começa (409). Remover os originais só com
    `remover_originais` explícito, e cada um só depois do vínculo conferido.
    """
    runtime = obter_runtime(request)
    try:
        with runtime.transferencias.exclusivo():
            previa = _previa_transferencia(runtime)
            if dados.destino != str(previa.destino):
                raise HTTPException(409, "A pasta de downloads mudou. Confira a prévia de novo.")
            if dados.assinatura != previa.assinatura:
                raise HTTPException(409, "A biblioteca mudou desde a prévia. Confira de novo.")
            if not previa.transferiveis:
                raise HTTPException(409, "Nenhum arquivo para transferir.")
            if not previa.espaco_suficiente:
                raise HTTPException(409, "Espaço insuficiente na pasta de downloads.")
            runtime.transferencias.iniciar(
                runtime.repositorio, previa, runtime.supervisor.trabalho,
                remover_originais=dados.remover_originais, destino_atual=runtime.destino_atual,
            )
    except transferencia.TransferenciaRecusada as erro:
        raise HTTPException(409, str(erro)) from erro
    return _andamento(runtime)


@router.get("/transferencia/andamento", response_model=AndamentoTransferencia)
def andamento_transferencia(request: Request) -> AndamentoTransferencia:
    return _andamento(obter_runtime(request))


@router.post("/transferencia/cancelar", status_code=204, response_class=Response, dependencies=[protecao_docs])
def cancelar_transferencia(request: Request) -> None:
    """Pede a parada; o arquivo em cópia é descartado e os que faltam ficam onde estão."""
    obter_runtime(request).transferencias.cancelar()
