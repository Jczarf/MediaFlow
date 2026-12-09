"""Grupos visuais e filas de reprodução da biblioteca local."""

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
    ChaveGrupo, CriarColecaoBiblioteca, FaixaBiblioteca, GrupoBibliotecaPublico, NomeGrupoBiblioteca,
    PaginaGruposBiblioteca, PaginaMembrosBiblioteca, PaginaReproducaoBiblioteca, SelecaoOrganizacao,
)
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
def composicao(request: Request, grupo: ChaveGrupo | None = None) -> dict[str, int | str | None]:
    with _organizacao(request) as repo:
        return repo.composicao(grupo)


@router.get("/reproducao", response_model=PaginaReproducaoBiblioteca)
def reproducao(
    request: Request, grupo: ChaveGrupo | None = None, apos: UUID | None = None,
    limite: int = Query(LIMITE_PAGINA, ge=1, le=LIMITE_PAGINA),
) -> PaginaReproducaoBiblioteca:
    registros, proximo = obter_runtime(request).repositorio.percorrer_biblioteca(
        apos=apos, limite=limite, grupo=grupo, somente_audio=True,
    )
    itens = []
    for registro in registros:
        tarefa = registro.tarefa
        arquivo = arquivo_publicado(registro)
        if arquivo is not None:
            itens.append(FaixaBiblioteca(id=tarefa.id, titulo=registro.titulo, nome_arquivo=arquivo.name,
                                        formato_id=tarefa.formato_id, arquivo_url=f"/api/downloads/{tarefa.id}/arquivo"))
    return PaginaReproducaoBiblioteca(itens=itens, proximo=proximo)
