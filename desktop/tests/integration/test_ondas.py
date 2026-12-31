"""Desenho do som: medido uma vez, só em áudios concluídos, e apagado com a mídia."""

import subprocess
from uuid import UUID

import pytest

from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.services.infraestrutura import ondas
from test_biblioteca import concluir

ENDERECO = "https://www.youtube.com/watch?v=jNQXAC9IVRw"


def nova(client, tmp_path, *, formato="mp3-320", duracao=10.0, conteudo=b"1234", **extras):
    repo = client.app.state.runtime.repositorio
    return concluir(repo, repo.criar(TarefaDownload.criar(ENDERECO, formato), duracao=duracao, **extras), tmp_path, conteudo)[0]


@pytest.fixture
def medicoes(monkeypatch):
    feitas = []
    monkeypatch.setattr(ondas, "_medir", lambda arquivo, duracao: feitas.append(duracao) or [0, 50, 100])
    return feitas


def test_onda_e_medida_uma_vez_e_some_com_a_midia(client, tmp_path, medicoes):
    tarefa = nova(client, tmp_path)
    for _ in range(2):
        resposta = client.get(f"/api/downloads/{tarefa}/onda")
        assert (resposta.status_code, resposta.json()) == (200, {"picos": [0, 50, 100]})
        assert "max-age" in resposta.headers["cache-control"]
    assert medicoes == [10.0]
    guardada = tmp_path / "ondas" / f"{UUID(tarefa).hex}.json"
    assert guardada.is_file()
    assert client.post("/api/biblioteca/excluir", json={"ids": [tarefa]}).json()["excluidos"] == 1
    assert not guardada.exists()


def test_video_nao_tem_onda_e_a_falha_nao_se_repete(client, tmp_path, monkeypatch):
    tentativas = []
    monkeypatch.setattr(ondas, "_medir", lambda *a: tentativas.append(a))
    assert client.get(f"/api/downloads/{nova(client, tmp_path, formato='mp4-1080')}/onda").status_code == 404
    assert not tentativas
    tarefa = nova(client, tmp_path)
    assert [client.get(f"/api/downloads/{tarefa}/onda").status_code for _ in range(3)] == [404] * 3
    assert len(tentativas) == 1


def test_sem_duracao_no_registro_vale_a_do_arquivo(client, tmp_path, medicoes, monkeypatch):
    monkeypatch.setattr(ondas, "_duracao_do_arquivo", lambda arquivo: 42.5)
    assert client.get(f"/api/downloads/{nova(client, tmp_path, duracao=None)}/onda").status_code == 200
    assert medicoes == [42.5]


def test_sem_duracao_nem_no_arquivo_nao_ha_como_dividir_o_som(client, tmp_path, medicoes):
    assert client.get(f"/api/downloads/{nova(client, tmp_path, duracao=None)}/onda").status_code == 404
    assert not medicoes


def test_medida_acompanha_o_volume_do_arquivo(tmp_path):
    arquivo = tmp_path / "som.wav"
    # Quatro segundos: metade em silêncio, metade com um tom.
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=4",
                    "-af", "volume=0:enable='lt(t,2)'", str(arquivo)], check=True, timeout=20)
    picos = ondas._medir(arquivo, 4)
    assert ondas._duracao_do_arquivo(arquivo) == pytest.approx(4, abs=.1)
    assert len(picos) == ondas.PEDACOS
    assert max(picos[:40]) == 0 and min(picos[44:]) > 90


def test_arquivo_ilegivel_nao_tem_onda(tmp_path):
    arquivo = tmp_path / "nada.mp3"
    arquivo.write_bytes(b"isto nao e audio")
    assert ondas._medir(arquivo, 4) is None
