from datetime import datetime
from uuid import UUID

from math import ceil
from typing import Literal

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, model_validator

from mediaflow.domain.formatos import M4A_ORIGINAL, PADRAO_EXATO
from mediaflow.domain.tarefas import EstadoTarefa


class CriarDownload(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    url: str = Field(min_length=1, max_length=2048)
    formato_id: str = Field(pattern=f"^{PADRAO_EXATO}$")
    titulo: str | None = Field(default=None, min_length=1, max_length=512)
    miniatura: str | None = Field(default=None, max_length=2048)
    duracao: int | float | None = Field(default=None, ge=0, lt=10_000_000, allow_inf_nan=False)
    # Trecho em segundos inteiros; os dois juntos ou nenhum (mídia inteira).
    trecho_inicio: int | None = Field(default=None, ge=0, lt=360_000)
    trecho_fim: int | None = Field(default=None, gt=0, le=360_000)

    @model_validator(mode="after")
    def _validar_trecho(self):
        if (self.trecho_inicio is None) != (self.trecho_fim is None):
            raise ValueError("Informe o início e o fim do trecho.")
        if self.trecho_inicio is None:
            return self
        if self.trecho_fim <= self.trecho_inicio:
            raise ValueError("O fim do trecho precisa ser depois do início.")
        if not self.duracao:
            raise ValueError("A origem não informou a duração; baixe a mídia inteira.")
        if self.trecho_fim > ceil(self.duracao):
            raise ValueError("O trecho passa da duração da mídia.")
        return self


class ItemSelecionado(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    posicao: int = Field(ge=1, le=100_000)
    id: str = Field(pattern=r"^[A-Za-z0-9_-]{11}$")
    titulo: str | None = Field(default=None, min_length=1, max_length=512)
    miniatura: str | None = Field(default=None, max_length=2048)
    duracao: int | float | None = Field(default=None, ge=0, lt=10_000_000, allow_inf_nan=False)


class CriarPlaylist(BaseModel):
    """Vídeos escolhidos de uma playlist consultada, com uma política de qualidade."""
    model_config = ConfigDict(strict=True, extra="forbid")
    url: str = Field(min_length=1, max_length=2048)
    titulo: str = Field(min_length=1, max_length=512)
    autor: str | None = Field(default=None, max_length=512)
    miniatura: str | None = Field(default=None, max_length=2048)
    total: int | None = Field(default=None, ge=0)
    # Melhor qualidade até o limite ("ate", em H.264; "max", em qualquer codec)
    # ou áudio. Uma qualidade exata não faz sentido numa playlist com vídeos de
    # resoluções diferentes.
    formato_id: str = Field(pattern=f"^(?:mp4-(?:ate|max)-(?:2160|1440|1080|720|480|360)|mp3-320|{M4A_ORIGINAL})$")
    itens: list[ItemSelecionado] = Field(min_length=1, max_length=1000)
    # Vídeos já baixados no mesmo formato: pular ou baixar de novo.
    ignorar_existentes: bool = True

    @model_validator(mode="after")
    def _posicoes_unicas(self):
        if len({item.posicao for item in self.itens}) != len(self.itens):
            raise ValueError("Posições duplicadas na playlist.")
        return self


class VerificarExistentes(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    ids: list[str] = Field(max_length=1000)
    formato_id: str = Field(pattern=f"^(?:mp4-(?:ate|max)-[1-9][0-9]{{0,4}}|mp3-320|{M4A_ORIGINAL})$")


class GrupoDownload(BaseModel):
    id: UUID
    origem: str
    titulo: str
    url: str
    autor: str | None
    miniatura: str | None
    formato_id: str
    total_origem: int | None
    # Tentativas atuais por estado; somadas dão a quantidade selecionada.
    contagem: dict[str, int]
    selecionados: int


class ProgressoDownload(BaseModel):
    bytes_transferidos: int
    bytes_totais: int | None
    total_estimado: bool
    percentual: float | None
    velocidade_bytes_s: float | None
    eta_transferencia_s: float | None


class DownloadPublico(BaseModel):
    id: UUID
    url: str
    titulo: str | None
    miniatura: str | None
    formato_id: str
    estado: EstadoTarefa
    criado_em: datetime
    atualizado_em: datetime
    iniciado_em: datetime | None
    finalizado_em: datetime | None
    tamanho_bytes: int | None
    erro: str | None
    progresso: ProgressoDownload | None
    arquivo_url: str | None
    nome_arquivo: str | None = None
    # Editados na biblioteca; nulos, vale o título da origem.
    nome: str | None = None
    artista: str | None = None
    arquivado: bool = False
    duracao: float | None = None
    origem: str | None = None
    grupo_id: UUID | None = None
    grupo_titulo: str | None = None
    posicao: int | None = None
    formato_efetivo: str | None = None
    trecho_inicio: int | None = None
    trecho_fim: int | None = None
    # Na fila: vezes que o mesmo pedido já falhou nas últimas 24 horas.
    falhas: int = 0
    # Na fila: vezes que esta tarefa ficou sem resposta e voltou a esperar.
    tentativas: int = 0


class OndaAudio(BaseModel):
    """Volume de cada pedaço do áudio, de 0 a 100, na ordem do tempo."""
    picos: list[int]


class PaginaDownloads(BaseModel):
    itens: list[DownloadPublico]
    total: int
    pagina: int
    paginas: int


class FilaDownloads(PaginaDownloads):
    ha_concluidos: bool
    # Em execução, mesmo fora da página: alimenta o título da aba.
    ativa: DownloadPublico | None = None
    # Resumo das playlists que aparecem na página.
    grupos: list[GrupoDownload] = []


class TotaisFila(BaseModel):
    ativas: int
    # Esperando, inclusive as de playlists.
    pendentes: int
    # Esperando e fora de playlists (seção "Na fila").
    fila: int
    problemas: int
    # Dos problemas, os que "Tentar todos" repete (as canceladas não).
    repetiveis: int
    total: int


class OrigemParada(BaseModel):
    """A conexão caiu ou a origem limitou os pedidos: a fila dela tenta de novo sozinha."""
    origem: str
    motivo: Literal["rede", "limite", "recusa"]
    proxima_tentativa: datetime


class SecoesDaFila(BaseModel):
    andamento: list[DownloadPublico]
    fila: list[DownloadPublico]
    grupos: list[GrupoDownload]
    # Itens que faltam ou falharam, só das playlists abertas na interface.
    itens_grupos: dict[UUID, list[DownloadPublico]]
    problemas: list[DownloadPublico]
    # Avisadas uma vez pela interface, mesmo que tenham falhado entre duas consultas.
    falhas_recentes: list[DownloadPublico]
    paradas: list[OrigemParada]
    totais: TotaisFila


class RemoverProblemas(BaseModel):
    """Até quando foram encerradas: o que falhar depois não some sem ser visto."""
    model_config = ConfigDict(extra="forbid")
    ate: AwareDatetime


class LoteTarefas(BaseModel):
    """Tarefas escolhidas na interface (seleção da biblioteca, remoção da fila, desfazer um arquivamento)."""
    model_config = ConfigDict(extra="forbid")
    ids: list[UUID] = Field(min_length=1, max_length=100)


class ConfigurarDestino(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    destino: str = Field(min_length=1, max_length=4096)


class Aviso(BaseModel):
    codigo: str
    mensagem: str
    comando: str | None = None


class Versoes(BaseModel):
    mediaflow: str
    yt_dlp: str


class EspacoEmDisco(BaseModel):
    """Bytes ocupados pela biblioteca e livres no disco da pasta de downloads."""
    biblioteca: int
    livre: int
    total: int


class EstadoConfiguracoes(BaseModel):
    """Mesmo contrato no GET e no POST: a interface nunca perde avisos ao salvar."""
    destino: str
    problemas: list[str]
    avisos: list[Aviso]
    registro: str
    versoes: Versoes
    # Nulo quando a pasta está inacessível (um disco removido, por exemplo).
    espaco: EspacoEmDisco | None = None


class AtividadeRecente(BaseModel):
    itens: list[DownloadPublico]
    avisos: list[Aviso]
