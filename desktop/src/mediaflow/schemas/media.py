from datetime import date
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

from mediaflow.schemas.formatos import OpcaoFormato

IdOrigem = Literal["youtube", "instagram", "tiktok", "facebook", "twitter"]


class PreviaMedia(BaseModel):
    """O que dá para mostrar antes da consulta completa."""
    origem: str
    titulo: str
    autor: str | None
    miniatura: str | None


class ConsultaMedia(BaseModel):
    model_config = ConfigDict(
        strict=True,
        extra="forbid"
    )

    url: str = Field(min_length=1, max_length=2048)
    # Origem escolhida na interface. O backend confere se o endereço pertence a ela.
    origem: IdOrigem | None = None
    # Resposta à escolha entre o vídeo e a playlist de um link que tem os dois.
    modo: Literal["video", "playlist"] | None = None


class QuadrosMedia(BaseModel):
    """Quadros do vídeo que a origem já traz na consulta, em folhas de colunas por linhas."""
    model_config = ConfigDict(strict=True, extra="forbid", allow_inf_nan=False)

    folhas: list[str] = Field(min_length=1, max_length=1000)
    largura: int = Field(gt=0)
    altura: int = Field(gt=0)
    colunas: int = Field(gt=0)
    linhas: int = Field(gt=0)
    # Segundos entre um quadro e o seguinte.
    intervalo: float = Field(gt=0)


class MetadadosMedia(BaseModel):
    model_config = ConfigDict(
        strict=True,
        extra="forbid",
        allow_inf_nan=False
    )

    tipo: Literal["midia"] = "midia"
    origem: IdOrigem | None = None
    id: str = Field(min_length=1)
    titulo: str = Field(min_length=1)
    duracao: int | float | None = Field(ge=0)
    autor: str | None
    miniatura: str | None
    url: str | None
    plataforma: str | None
    data_publicacao: date | None
    visualizacoes: int | None = Field(ge=0)
    # Seguidores do canal (channel_follower_count), quando o extrator informa.
    inscritos: int | None = Field(default=None, ge=0)
    # Dimensões da mídia, para a interface respeitar a proporção da miniatura.
    largura: int | None = Field(default=None, gt=0)
    altura: int | None = Field(default=None, gt=0)
    # Só o YouTube oferece; nas demais, o trecho usa a barra de tempo.
    quadros: QuadrosMedia | None = None
    formatos: list[OpcaoFormato]


class ItemPlaylist(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid", allow_inf_nan=False)

    posicao: int = Field(ge=1)
    id: str = Field(min_length=1, max_length=64)
    url: str
    titulo: str = Field(min_length=1)
    duracao: int | float | None = Field(default=None, ge=0)
    autor: str | None = None
    miniatura: str | None = None
    disponivel: bool


class PlaylistMedia(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid", allow_inf_nan=False)

    tipo: Literal["playlist"] = "playlist"
    origem: IdOrigem
    id: str
    url: str
    titulo: str
    autor: str | None
    miniatura: str | None
    # Quantidade informada pelo YouTube; pode diferir dos itens carregados.
    total: int | None = Field(ge=0)
    parcial: bool
    itens: list[ItemPlaylist]


class EscolhaMedia(BaseModel):
    """Link com vídeo e playlist: a interface pergunta o que consultar."""
    model_config = ConfigDict(strict=True, extra="forbid")

    tipo: Literal["escolha"] = "escolha"
    origem: IdOrigem
    url_video: str
    url_playlist: str
