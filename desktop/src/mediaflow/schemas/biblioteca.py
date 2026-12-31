"""Contratos da organização e da reprodução da biblioteca desktop."""

from typing import Annotated, Literal
from uuid import UUID

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StringConstraints, model_validator

from mediaflow.domain.tarefas import LIMITE_NOME
from mediaflow.schemas.downloads import LoteTarefas

ChaveGrupo = Annotated[str, StringConstraints(
    max_length=41, pattern=r"^(?:colecao|playlist):[a-f0-9]{32}$",
)]
EscopoBiblioteca = Literal["avulsos"] | ChaveGrupo


class NomeGrupoBiblioteca(BaseModel):
    model_config = ConfigDict(extra="forbid")
    titulo: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120)]


def _uma_linha(texto: str) -> str:
    return " ".join("".join(c if c.isprintable() else " " for c in texto).split())


class NomeEditado(BaseModel):
    """Nome e artista de um arquivo; sem nome, volta ao da origem."""
    model_config = ConfigDict(extra="forbid")
    id: UUID
    nome: Annotated[str, AfterValidator(_uma_linha), Field(min_length=1, max_length=LIMITE_NOME)] | None = None
    artista: Annotated[str, AfterValidator(_uma_linha), Field(max_length=LIMITE_NOME)] = ""

    @model_validator(mode="after")
    def _validar(self):
        if self.nome == "" or (self.nome is None and self.artista):
            raise ValueError("Informe o nome.")
        return self


class EditarNomes(BaseModel):
    model_config = ConfigDict(extra="forbid")
    itens: list[NomeEditado] = Field(min_length=1, max_length=1000)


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
    capas: list[UUID] = []
    segundos: int = 0


class PaginaGruposBiblioteca(BaseModel):
    itens: list[GrupoBibliotecaPublico]
    total: int


class PaginaMembrosBiblioteca(BaseModel):
    ids: list[UUID]
    proximo: UUID | None


class FaixaBiblioteca(BaseModel):
    id: UUID
    titulo: str | None
    nome: str | None = None
    artista: str | None = None
    nome_arquivo: str
    formato_id: str
    duracao: float | None = None
    estado: Literal["concluido"] = "concluido"
    arquivo_url: str


class PaginaReproducaoBiblioteca(BaseModel):
    itens: list[FaixaBiblioteca]
    # UUID do último item no percurso por id; posição opaca no percurso ordenado.
    proximo: str | None


CategoriaRecuperacao = Literal["recuperavel", "ambiguo", "conflito", "invalido", "ausente"]


class ItemRecuperacao(BaseModel):
    id: UUID
    titulo: str | None
    categoria: CategoriaRecuperacao
    motivo: str | None
    # Relativo à pasta de downloads, só quando há um arquivo encontrado.
    caminho: str | None


class PreviaRecuperacao(BaseModel):
    destino: str
    disponiveis: int
    totais: dict[CategoriaRecuperacao, int]
    itens: list[ItemRecuperacao]
    truncado: bool


class VinculoConfirmado(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: UUID
    caminho: Annotated[str, StringConstraints(min_length=1, max_length=4096)]


class AplicarRecuperacao(BaseModel):
    model_config = ConfigDict(extra="forbid")
    destino: Annotated[str, StringConstraints(min_length=1, max_length=4096)]
    vinculos: list[VinculoConfirmado] = Field(min_length=1, max_length=1000)


class IgnoradoRecuperacao(BaseModel):
    id: UUID
    motivo: str


class ResultadoRecuperacao(BaseModel):
    vinculados: int
    ignorados: list[IgnoradoRecuperacao]


CategoriaTransferencia = Literal["transferivel", "conflito", "no_destino", "indisponivel"]


class ItemTransferencia(BaseModel):
    id: UUID
    titulo: str | None
    categoria: CategoriaTransferencia
    tamanho_bytes: int
    motivo: str | None
    # "vinculo" (mesmo disco, sem cópia), "copia" (outro disco) ou "retomada" (cópia anterior a conferir).
    modo: Literal["vinculo", "copia", "retomada"] | None


class PreviaTransferencia(BaseModel):
    destino: str
    totais: dict[CategoriaTransferencia, int]
    bytes_transferir: int
    espaco_necessario: int
    espaco_livre: int
    espaco_suficiente: bool
    # Itens transferíveis e em conflito, até o limite da prévia.
    itens: list[ItemTransferencia]
    truncado: bool
    assinatura: str


class IniciarTransferencia(BaseModel):
    model_config = ConfigDict(extra="forbid")
    destino: Annotated[str, StringConstraints(min_length=1, max_length=4096)]
    assinatura: Annotated[str, StringConstraints(pattern=r"^[0-9a-f]{64}$")]
    remover_originais: bool


class OcorrenciaTransferencia(BaseModel):
    id: UUID
    titulo: str | None
    motivo: str
    # Relativo à pasta de downloads: cópia que sobrou e não foi apagada.
    caminho: str | None = None


class AndamentoTransferencia(BaseModel):
    fase: Literal["ociosa", "transferindo", "concluida", "cancelada", "interrompida"]
    remover_originais: bool
    total: int
    feitos: int
    bytes_total: int
    bytes_feitos: int
    atual: str | None
    transferidos: int
    originais_removidos: int
    originais_mantidos: list[OcorrenciaTransferencia]
    ignorados: list[OcorrenciaTransferencia]
    residuais: list[OcorrenciaTransferencia]
    erro: str | None


class ConflitoBackup(BaseModel):
    id: UUID
    titulo: str | None
    motivo: str


class PreviaBackup(BaseModel):
    destino: str
    exportado_em: str
    # O backup guarda registros e organização, nunca os arquivos de mídia.
    inclui_midias: bool
    registros: int
    novos: int
    existentes: int
    divergentes: int
    conflitos: int
    playlists_novas: int
    grupos_novos: int
    disponiveis: int
    indisponiveis: int
    fila_ativa: int
    itens_conflito: list[ConflitoBackup]
    assinatura: str


class ResultadoBackup(BaseModel):
    inseridos: int
    existentes: int
    conflitos: int
    playlists_novas: int
    grupos_novos: int
    disponiveis: int
    indisponiveis: int
    # Nome da cópia da lista anterior, guardada na pasta de dados do MediaFlow.
    copia_anterior: str | None
