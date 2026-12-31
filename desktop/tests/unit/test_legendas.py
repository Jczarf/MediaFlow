"""Legendas: quais idiomas entram, de onde vêm e o que acontece quando falham."""

from io import BytesIO
from uuid import uuid4

import pytest
from yt_dlp.networking.exceptions import RequestError

from mediaflow.services.infraestrutura.legendas import Legendas
from mediaflow.services.motor.legendas import TAMANHO_MAXIMO, baixar_legendas, escolher_idiomas
from mediaflow.services.motor.origens import ORIGENS

VTT = "WEBVTT\n\n00:00.000 --> 00:02.000\nOlá\n".encode()


def faixas(idioma):
    return [{"ext": "json3", "url": f"https://www.youtube.com/api/{idioma}.json"},
            {"ext": "vtt", "url": f"https://www.youtube.com/api/{idioma}"}]


@pytest.mark.parametrize("publicadas, idioma, esperado", [
    (["en", "pt", "pt-PT", "pt-BR", "ja", "de"], "ja", ["pt-BR", "ja", "en"]),
    (["en-US", "pt"], "pt-BR", ["pt", "en-US"]),
    (["de", "fr"], None, []),
    (["live_chat", "../en", "en"], "en", ["en"]),
    ([], "pt", []),
    (["pt-EP72IGCJZ2Y", "en", "no-ur-dpJjj1U0"], "no", ["pt", "no", "en"]),
    (["pt-BR-0AM3iOYSpOA", "pt", "zh-Hans"], "zh", ["pt-BR", "zh-Hans"]),
])
def test_portugues_idioma_do_video_e_ingles(publicadas, idioma, esperado):
    assert list(escolher_idiomas({"subtitles": {i: faixas(i) for i in publicadas}, "language": idioma})) == esperado


def test_entre_duas_do_mesmo_idioma_vale_a_sem_nome():
    publicadas = {i: faixas(i) for i in ("pt-EP72IGCJZ2Y", "pt", "pt-0AM3iOYSpOA")}
    assert escolher_idiomas({"subtitles": publicadas}) == {"pt": publicadas["pt"]}


def test_automaticas_ficam_de_fora():
    assert escolher_idiomas({"automatic_captions": {"pt": faixas("pt")}, "language": "pt"}) == {}


class Motor:
    def __init__(self, respostas):
        self.respostas, self.pedidos = respostas, []

    def urlopen(self, endereco):
        self.pedidos.append(endereco)
        resposta = self.respostas[endereco.rsplit("/", 1)[1]]
        if isinstance(resposta, Exception):
            raise resposta
        return BytesIO(resposta)


def test_uma_falha_nao_impede_as_outras(tmp_path):
    motor = Motor({"pt": RequestError("fora do ar"), "ja": b"<html>", "en": VTT})
    baixar_legendas(motor, {"subtitles": {i: faixas(i) for i in ("pt", "ja", "en")}, "language": "ja"}, ORIGENS["youtube"], tmp_path)
    assert len(motor.pedidos) == 3
    assert [(p.name, p.read_bytes()) for p in tmp_path.iterdir()] == [("legenda.en.vtt", VTT)]


def test_so_enderecos_da_origem_e_tamanho_limitado(tmp_path):
    motor = Motor({"en": VTT + b" " * TAMANHO_MAXIMO})
    fora = {"pt": [{"ext": "vtt", "url": "https://exemplo.com/pt"}], "ja": [{"ext": "vtt", "url": "http://www.youtube.com/ja"}], "en": faixas("en")}
    baixar_legendas(motor, {"subtitles": fora, "language": "ja"}, ORIGENS["youtube"], tmp_path)
    baixar_legendas(motor, {"subtitles": {"pt": faixas("pt")}}, ORIGENS["tiktok"], tmp_path)
    assert motor.pedidos == ["https://www.youtube.com/api/en"] and not list(tmp_path.iterdir())


def test_guarda_ordena_e_apaga(tmp_path):
    origem, dados = tmp_path / "origem", tmp_path / "dados"
    origem.mkdir()
    dados.mkdir()
    for nome, conteudo in {"en": VTT, "pt-BR": VTT, "xx": b"nada", "a b": VTT}.items():
        (origem / f"legenda.{nome}.vtt").write_bytes(conteudo)
    (origem / "legenda.fr.vtt").symlink_to(origem / "legenda.en.vtt")
    legendas, tarefa, outra = Legendas(dados), uuid4(), uuid4()
    assert legendas.idiomas(tarefa) == []
    legendas.guardar(tarefa, origem)
    legendas.guardar(outra, origem)
    assert legendas.idiomas(tarefa) == ["pt-BR", "en"]
    assert legendas.arquivo(tarefa, "en").read_bytes() == VTT and legendas.arquivo(tarefa, "../en") is None
    legendas.apagar([tarefa])
    assert legendas.idiomas(tarefa) == [] and legendas.idiomas(outra) == ["pt-BR", "en"]
