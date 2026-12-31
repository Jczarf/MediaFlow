"""Legendas pela API: lista, entrega em WebVTT e saída junto com o vídeo."""

from uuid import UUID, uuid4

from mediaflow.domain.tarefas import TarefaDownload
from test_biblioteca import concluir

VTT = "WEBVTT\n\n00:00.000 --> 00:02.000\nOlá\n".encode()


def test_lista_entrega_e_exclui(client, tmp_path):
    repo = client.app.state.runtime.repositorio
    tarefa = concluir(repo, repo.criar(TarefaDownload.criar("https://www.youtube.com/watch?v=jNQXAC9IVRw", "mp4-720")), tmp_path)[0]
    base = f"/api/downloads/{tarefa}/legendas"
    assert client.get(base).json() == []
    origem = tmp_path / "origem"
    origem.mkdir()
    for idioma in ("en", "pt-BR"):
        (origem / f"legenda.{idioma}.vtt").write_bytes(VTT)
    client.app.state.legendas.guardar(UUID(tarefa), origem)
    assert client.get(base).json() == ["pt-BR", "en"]
    resposta = client.get(f"{base}/pt-BR")
    assert (resposta.status_code, resposta.content, resposta.headers["content-type"]) == (200, VTT, "text/vtt; charset=utf-8")
    assert [client.get(f"{base}/{idioma}").status_code for idioma in ("fr", "..%2Fen", "*")] == [404] * 3
    assert client.get(f"/api/downloads/{uuid4()}/legendas").status_code == 404
    assert client.post("/api/biblioteca/excluir", json={"ids": [tarefa]}).json()["excluidos"] == 1
    assert client.app.state.legendas.idiomas(UUID(tarefa)) == []
