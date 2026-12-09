"""Contratos da organização e da reprodução da biblioteca desktop."""

from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from mediaflow.schemas.downloads import LoteTarefas

ChaveGrupo = Annotated[str, StringConstraints(
    max_length=41, pattern=r"^(?:colecao|playlist):[a-f0-9]{32}$",
)]
EscopoBiblioteca = Literal["avulsos"] | ChaveGrupo


class NomeGrupoBiblioteca(BaseModel):
    model_config = ConfigDict(extra="forbid")
    titulo: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120)]


class SelecaoOrganizacao(BaseModel):
    model_config = ConfigDict(extra="forbid")
    ids: list[UUID] = Field(min_length=1, max_length=1000)


class CriarColecaoBiblioteca(NomeGrupoBiblioteca, SelecaoOrganizacao):
    pass


class ExcluirDaBiblioteca(LoteTarefas):
    grupo: EscopoBiblioteca | None = None


class GrupoBibliotecaPublico(BaseModel):
    id: ChaveGrupo
    titulo: str
    tipo: Literal["playlist", "colecao"]
    total: int = Field(ge=1)
    audios: int = Field(ge=0)
    videos: int = Field(ge=0)


class PaginaGruposBiblioteca(BaseModel):
    itens: list[GrupoBibliotecaPublico]
    total: int


class PaginaMembrosBiblioteca(BaseModel):
    ids: list[UUID]
    proximo: UUID | None


class FaixaBiblioteca(BaseModel):
    id: UUID
    titulo: str | None
    nome_arquivo: str
    formato_id: str
    estado: Literal["concluido"] = "concluido"
    arquivo_url: str


class PaginaReproducaoBiblioteca(BaseModel):
    itens: list[FaixaBiblioteca]
    proximo: UUID | None
