from typing import Literal

from pydantic import BaseModel, ConfigDict, Field


class OpcaoFormato(BaseModel):
    model_config = ConfigDict(
        strict=True,
        extra="forbid",
        allow_inf_nan=False,
    )

    id: str = Field(min_length=1)

    formato: Literal["mp4", "mp3"]
    # "video": a origem não tem trilha de áudio (ex.: Reel sem som).
    tipo: Literal["video_audio", "video", "audio"]

    largura: int | None = Field(gt=0)
    altura: int | None = Field(gt=0)
    fps: float | None = Field(gt=0)

    bitrate_audio_kbps: int | None = Field(gt=0)

    tamanho_estimado_bytes: int | None = Field(ge=0)
    # Menor lado do vídeo: 1080 tanto para 1920×1080 quanto para 1080×1920.
    qualidade: int | None = Field(default=None, gt=0)
    # False quando a origem não declarou os codecs; o arquivo é conferido
    # com o FFprobe depois do download e recusado se não for H.264 e AAC.
    codecs_confirmados: bool = True
