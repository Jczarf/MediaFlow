import pytest
from mediaflow.services.infraestrutura.arquivos import nome_saida


@pytest.mark.parametrize("titulo, esperado", [
    (None, "media.mp4"), ("../vídeo: música?", "vídeo música.mp4"),
    ("CON", "_CON.mp4"), ("LPT1.txt", "_LPT1.txt.mp4"),
    ("COM²", "_COM².mp4"), ("... ", "media.mp4"),
    ("a\x00b\u202ec", "a b c.mp4"), ("Café", "Café.mp4"),
])
def test_nomes_portaveis(titulo, esperado):
    assert nome_saida(titulo, "mp4-720") == esperado


def test_limite_unicode():
    nome = nome_saida("é" * 512, "mp3-320")
    assert len(nome.encode("utf-8")) <= 164
    assert nome.endswith(".mp3")
