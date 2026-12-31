"""Capas guardadas: de onde vêm, o que é aceito e quando saem."""

import subprocess
from threading import Thread
from uuid import UUID

import pytest

from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.services.infraestrutura import capas
from test_biblioteca import concluir

JPG = b"\xff\xd8\xff\xe0" + b"j" * 40
MINIATURA = "https://i.ytimg.com/vi_webp/jNQXAC9IVRw/maxresdefault.webp"
ENDERECO = "https://www.youtube.com/watch?v=jNQXAC9IVRw"


@pytest.fixture
def rede(monkeypatch):
    """Registra os pedidos e responde com o que o teste combinar; nada sai para a internet."""
    pedidos, respostas = [], {}
    monkeypatch.setattr(capas, "_baixar", lambda origem, endereco: pedidos.append(endereco) or respostas.get(endereco))
    return pedidos, respostas


def nova(client, tmp_path, *, formato="mp3-320", miniatura=MINIATURA, conteudo=b"1234"):
    repo = client.app.state.runtime.repositorio
    return concluir(repo, repo.criar(TarefaDownload.criar(ENDERECO, formato), miniatura=miniatura), tmp_path, conteudo)[0]


def test_capa_e_buscada_uma_vez_e_some_com_a_midia(client, tmp_path, rede):
    pedidos, respostas = rede
    respostas[MINIATURA] = JPG
    tarefa = nova(client, tmp_path)
    for _ in range(2):
        resposta = client.get(f"/api/downloads/{tarefa}/capa")
        assert (resposta.status_code, resposta.content, resposta.headers["content-type"]) == (200, JPG, "image/jpeg")
        assert "max-age" in resposta.headers["cache-control"]
    assert pedidos == [MINIATURA]
    guardada = client.app.state.capas.guardada(UUID(tarefa))
    assert guardada.is_file()
    assert client.post("/api/biblioteca/excluir", json={"ids": [tarefa]}).json()["excluidos"] == 1
    assert not guardada.exists()


def test_sem_a_maior_vale_a_menor_e_a_falha_nao_se_repete(client, tmp_path, rede):
    pedidos, respostas = rede
    menor = "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg"
    respostas[menor] = JPG
    assert client.get(f"/api/downloads/{nova(client, tmp_path)}/capa").content == JPG
    assert pedidos == [MINIATURA, menor]
    respostas.clear()
    outra = nova(client, tmp_path)
    assert [client.get(f"/api/downloads/{outra}/capa").status_code for _ in range(3)] == [404] * 3
    assert pedidos.count(MINIATURA) == 2


def test_pedidos_simultaneos_viram_uma_busca(client, tmp_path, rede):
    pedidos, respostas = rede
    respostas[MINIATURA] = JPG
    registro = client.app.state.runtime.repositorio.obter(UUID(nova(client, tmp_path)))
    threads = [Thread(target=client.app.state.capas.obter, args=(registro,)) for _ in range(8)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    assert pedidos == [MINIATURA]


def test_quadro_do_video_quando_a_origem_nao_tem_imagem(client, tmp_path, rede):
    video = tmp_path / "v.mp4"
    subprocess.run(["ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i", "color=c=blue:s=320x180:d=2", str(video)], check=True)
    tarefa = nova(client, tmp_path, formato="mp4-240", miniatura=None, conteudo=video.read_bytes())
    resposta = client.get(f"/api/downloads/{tarefa}/capa")
    assert resposta.status_code == 200 and capas.tipo_da_imagem(resposta.content) == "jpg"
    assert rede[0] == []


def test_so_dominios_da_origem_e_so_imagens(client, rede):
    pedidos, respostas = rede
    respostas[MINIATURA] = JPG
    pedir = lambda origem, endereco: client.get("/api/media/capa", params={"origem": origem, "endereco": endereco}).status_code
    assert pedir("youtube", MINIATURA) == 200
    for origem, endereco in [("youtube", "https://exemplo.invalid/a.jpg"), ("youtube", "http://i.ytimg.com/a.jpg"),
                             ("youtube", "https://127.0.0.1/a.jpg"), ("tiktok", MINIATURA), ("outra", MINIATURA)]:
        assert pedir(origem, endereco) == 404, endereco
    assert pedidos == [MINIATURA]
    assert capas.tipo_da_imagem(b"<svg xmlns='http://www.w3.org/2000/svg'/>") is None
    assert capas.tipo_da_imagem(b"RIFF\0\0\0\0WEBPVP8 ") == "webp"
