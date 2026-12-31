from datetime import date

import pytest
from pydantic import ValidationError

from mediaflow.schemas.media import (
    ConsultaMedia,
    MetadadosMedia,
)


URL = "https://youtu.be/jNQXAC9IVRw"


@pytest.mark.parametrize("url", [
    URL,
    "a",
    "a" * 2048,
])
def test_consulta_media_valida(url):
    consulta = ConsultaMedia(url=url)

    assert consulta.url == url


@pytest.mark.parametrize("dados", [
    {},
    {"url": ""},
    {"url": "a" * 2049},
    {"url": None},
    {"url": 123},
    {"url": True},
    {"url": URL, "extra": True},
])
def test_consulta_media_invalida(dados):
    with pytest.raises(ValidationError):
        ConsultaMedia.model_validate(dados)

METADADOS_VALIDOS = {
    "tipo": "midia",
    "origem": "youtube",
    "largura": None,
    "altura": None,
    "quadros": None,
    "id": "jNQXAC9IVRw",
    "titulo": "Video de teste",
    "duracao": 19,
    "autor": "Autor",
    "miniatura": "https://example.com/thumb.jpg",
    "url": URL,
    "plataforma": "Youtube",
    "data_publicacao": date(2025, 1, 15),
    "visualizacoes": 1487320,
    "inscritos": None,
    "formatos": [],
}


@pytest.mark.parametrize("duracao", [
    19,
    0,
    19.5,
    None,
])
def test_metadados_media_duracao_valida(duracao):
    dados = {
        **METADADOS_VALIDOS,
        "duracao": duracao,
    }

    metadados = MetadadosMedia.model_validate(dados)

    assert metadados.model_dump() == dados


def test_metadados_media_campos_nulos():
    dados = {
        **METADADOS_VALIDOS,
        "duracao": None,
        "autor": None,
        "miniatura": None,
        "url": None,
        "plataforma": None,
        "data_publicacao": None,
        "visualizacoes": None,
        "inscritos": None,
    }

    metadados = MetadadosMedia.model_validate(dados)

    assert metadados.model_dump() == dados

@pytest.mark.parametrize("campo", [
    "id",
    "titulo",
    "duracao",
    "autor",
    "miniatura",
    "url",
    "plataforma",
    "data_publicacao",
    "visualizacoes",
    "formatos",
])
def test_metadados_media_campo_ausente(campo):
    dados = METADADOS_VALIDOS.copy()

    del dados[campo]

    with pytest.raises(ValidationError):
        MetadadosMedia.model_validate(dados)


@pytest.mark.parametrize("alteracoes", [
    {"id": ""},
    {"titulo": ""},
    {"duracao": -1},
    {"duracao": "19"},
    {"duracao": True},
    {"duracao": float("nan")},
    {"duracao": float("inf")},
    {"autor": 123},
    {"extra": True},
    {"data_publicacao": "2025-01-15"},
    {"visualizacoes": -1},
    {"visualizacoes": True},
    {"visualizacoes": "1487320"},
])
def test_metadados_media_invalido(alteracoes):
    dados = {
        **METADADOS_VALIDOS,
        **alteracoes,
    }

    with pytest.raises(ValidationError):
        MetadadosMedia.model_validate(dados)
