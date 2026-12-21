"""Integração com downloader e FFmpeg reais, sem depender do YouTube."""

from unittest.mock import patch
from uuid import uuid4
import json
import subprocess
import sys

import pytest
from yt_dlp import YoutubeDL

from mediaflow.domain.tarefas import EstadoTarefa
from mediaflow.services.motor.download import executar_download


@pytest.mark.parametrize("origem_tipo, formato", [
    ("separado", "mp4-240"),
    ("separado", "mp3-320"),
    ("separado", "m4a-original"),
    ("combinado", "mp4-240"),
    ("combinado", "mp3-320"),
    ("combinado", "m4a-original"),
    ("opus", "mp3-320"),
])
@pytest.mark.parametrize("com_telemetria", [False, True])
def test_download_midia_sintetica(origem, origem_tipo, formato, tmp_path, com_telemetria):
    class MotorLocal(YoutubeDL):
        def extract_info(self, url, download=True, **kwargs):
            return self.process_ie_result({
                "_type": "video", "id": "jNQXAC9IVRw", "title": "Teste sintetico",
                "duration": 1, "extractor": "youtube", "extractor_key": "Youtube",
                "webpage_url": url, "original_url": url,
                "formats": [dict(f) for f in origem[origem_tipo]],
            }, download=download)

    tarefa_id = uuid4()
    eventos = []
    opcoes = {"tarefa_id": tarefa_id, "publicar_evento": eventos.append} if com_telemetria else {}
    with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal):
        resultado = executar_download("https://youtu.be/jNQXAC9IVRw", formato, tmp_path, **opcoes)

    if com_telemetria:
        assert resultado.arquivo.parent.name == tarefa_id.hex
        assert eventos[0].estado == EstadoTarefa.PREPARANDO
        assert eventos[-1].estado == EstadoTarefa.PROCESSANDO
        assert [e.sequencia for e in eventos] == list(range(1, len(eventos) + 1))
        assert all(e.tarefa_id == tarefa_id for e in eventos)
        assert all(a.instante <= b.instante for a, b in zip(eventos, eventos[1:]))
        assert all(e.estado == EstadoTarefa.BAIXANDO for e in eventos[1:-1])
        progresso = [e.progresso for e in eventos if e.progresso is not None]
        assert progresso
        assert progresso[-1].transferencia_concluida
        assert progresso[-1].percentual == 100
        assert all(not p.transferencia_concluida for p in progresso[:-1])
        assert all(a.bytes_transferidos <= b.bytes_transferidos for a, b in zip(progresso, progresso[1:]))
        esperado = 2 if origem_tipo == "separado" and formato == "mp4-240" else 1
        assert all(p.fluxos_total == esperado for p in progresso)
        if esperado == 2:
            assert any(p.fluxos_concluidos == 1 and p.percentual < 100 for p in progresso)
        print("TELEMETRIA", origem_tipo, formato, "eventos", len(eventos),
              "fluxos", esperado, "bytes", progresso[-1].bytes_transferidos)


    assert resultado.arquivo.is_file()
    assert resultado.tamanho_bytes == resultado.arquivo.stat().st_size > 0
    assert resultado.formato_id == formato
    assert resultado.arquivo.suffix == "." + formato.split("-")[0]
    assert list(tmp_path.iterdir()) == [resultado.arquivo.parent]
    if formato == "mp3-320":
        dados = json.loads(subprocess.check_output([
            "ffprobe", "-v", "error", "-show_streams", "-of", "json",
            str(resultado.arquivo),
        ], text=True, timeout=10))
        assert int(dados["streams"][0]["bit_rate"]) == 320000
    print(f"{origem_tipo} -> {formato}: {resultado.tamanho_bytes} bytes")


@pytest.mark.parametrize("origem_id, url, extrator", [
    ("instagram", "https://www.instagram.com/reel/MediaFlowTest/", "Instagram"),
    ("tiktok", "https://www.tiktok.com/@teste/video/1234567890123456789", "TikTok"),
    ("facebook", "https://www.facebook.com/watch/?v=123456789012345", "Facebook"),
    ("twitter", "https://x.com/teste/status/1234567890123456789", "Twitter"),
])
@pytest.mark.parametrize("formato", ["mp4-240", "mp3-320"])
def test_download_sintetico_por_origem(origem, origem_id, url, extrator, formato, tmp_path, monkeypatch):
    from dataclasses import replace
    from mediaflow.services.motor.origens import ORIGENS, identificar

    fonte = ORIGENS[origem_id]
    monkeypatch.setitem(ORIGENS, origem_id, replace(fonte, hosts_midia=fonte.hosts_midia + ("127.0.0.1",)))

    class MotorLocal(YoutubeDL):
        def extract_info(self, url, download=True, **kwargs):
            assert self.params["allowed_extractors"] == list(fonte.extratores)
            return self.process_ie_result({
                "_type": "video", "id": identificar(url).id_externo, "title": "Teste sintetico",
                "duration": 1, "extractor": origem_id, "extractor_key": extrator,
                "webpage_url": url, "original_url": url,
                "formats": [dict(f) for f in origem["combinado"]],
            }, download=download)

    with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal):
        resultado = executar_download(url, formato, tmp_path)
    assert resultado.arquivo.is_file()
    assert resultado.formato_id == formato
    assert resultado.tamanho_bytes == resultado.arquivo.stat().st_size > 0
    subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-i", str(resultado.arquivo),
                    "-f", "null", "-"], check=True, timeout=10)



@pytest.mark.skipif(sys.platform not in ("linux", "win32"), reason="Exige supervisor Linux ou Windows")
def test_supervisor_motor_real(origem, tmp_path):
    from mediaflow.domain.tarefas import TarefaDownload
    from mediaflow.repositories.tarefas import RepositorioTarefas
    from mediaflow.services.execucao.supervisor import SupervisorDownloads

    script = """
from dataclasses import replace as _replace
from mediaflow.services.motor import origens as _origens
_origens.ORIGENS["youtube"] = _replace(
    _origens.ORIGENS["youtube"], hosts_midia=_origens.ORIGENS["youtube"].hosts_midia + ("127.0.0.1",))
from mediaflow.services.motor import rede as _rede
_rede.permitidos.update({"127.0.0.1", "::1"})
import json, sys
from yt_dlp import YoutubeDL
from mediaflow.services.execucao import worker
from mediaflow.services.motor import download
formatos = json.loads(sys.argv.pop(1))
class MotorLocal(YoutubeDL):
    def extract_info(self, url, download=True, **kwargs):
        return self.process_ie_result({
            "_type": "video", "id": "jNQXAC9IVRw", "title": "Teste sintetico",
            "duration": 1, "extractor": "youtube", "extractor_key": "Youtube",
            "webpage_url": url, "original_url": url, "formats": formatos,
        }, download=download)
download.YoutubeDL = MotorLocal
raise SystemExit(worker.main())
"""
    class SupervisorLocal(SupervisorDownloads):
        def _comando(self, registro, pasta, escrita):
            base = super()._comando(registro, pasta, escrita)
            return [sys.executable, "-c", script, json.dumps(origem["separado"]), *base[3:]]

    repo = RepositorioTarefas(tmp_path / "tarefas.sqlite3")
    for formato in ("mp4-240", "mp3-320", "m4a-original"):
        repo.criar(TarefaDownload.criar("https://youtu.be/jNQXAC9IVRw", formato))
    with SupervisorLocal(repo, tmp_path / "downloads") as supervisor:
        supervisor.executar_ate_ocioso(timeout=20)

    registros = repo.listar()
    assert [r.tarefa.estado for r in registros] == [EstadoTarefa.CONCLUIDO] * 3
    for r in registros:
        arquivo = r.tarefa.arquivo
        assert arquivo.is_file()
        assert arquivo.stat().st_size == r.tarefa.tamanho_bytes
        assert arquivo.parent.name == r.tarefa.id.hex
        subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-i", str(arquivo), "-f", "null", "-"], check=True, timeout=10)
        print("SUPERVISOR MOTOR REAL", r.tarefa.formato_id, r.tarefa.tamanho_bytes, "bytes")
    assert not list((tmp_path / "downloads" / ".mediaflow-work").iterdir())


@pytest.mark.parametrize("formato", ["mp4-240", "mp3-320", "m4a-original"])
def test_espaco_insuficiente_antes_da_transferencia(origem, formato, tmp_path):
    from collections import namedtuple
    from mediaflow.services.motor import download
    from mediaflow.services.motor.falhas import CodigoFalha, MENSAGENS, classificar

    transferidos = []

    class MotorLocal(YoutubeDL):
        def extract_info(self, url, download=True, **kwargs):
            self.add_progress_hook(lambda d: transferidos.append(d.get("downloaded_bytes")))
            return self.process_ie_result({
                "_type": "video", "id": "jNQXAC9IVRw", "title": "Teste sintetico",
                "duration": 1, "extractor": "youtube", "extractor_key": "Youtube",
                "webpage_url": url, "original_url": url,
                "formats": [dict(f) for f in origem["separado"]],
            }, download=download)

    Uso = namedtuple("Uso", "total used free")
    # Mesma duração da extração: o MP3 conta a própria estimativa.
    plano = download.resolver_plano(origem["separado"], formato, 1)
    # Um byte abaixo do necessário: a regra é exata, não aproximada.
    livre = download.espaco_necessario(plano.opcao.tamanho_estimado_bytes, plano.tamanho_origem) - 1
    with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal), \
         patch("mediaflow.services.motor.download.shutil.disk_usage", return_value=Uso(10**12, 0, livre)):
        with pytest.raises(Exception) as erro:
            download.executar_download("https://youtu.be/jNQXAC9IVRw", formato, tmp_path)
    assert classificar(erro.value) == CodigoFalha.DISCO
    assert MENSAGENS[CodigoFalha.DISCO] == "Espaço insuficiente no destino de downloads."
    assert transferidos == []
    assert list(tmp_path.iterdir()) == []

    # Com exatamente o necessário, o download prossegue.
    with patch("mediaflow.services.motor.download.YoutubeDL", MotorLocal), \
         patch("mediaflow.services.motor.download.shutil.disk_usage", return_value=Uso(10**12, 0, livre + 1)):
        assert download.executar_download("https://youtu.be/jNQXAC9IVRw", formato, tmp_path).arquivo.is_file()


def test_espaco_necessario():
    from mediaflow.services.motor.download import MARGEM_DISCO_BYTES, espaco_necessario
    assert espaco_necessario(None) == MARGEM_DISCO_BYTES
    assert espaco_necessario(0) == MARGEM_DISCO_BYTES
    assert espaco_necessario(10**9) == MARGEM_DISCO_BYTES + 2 * 10**9


def test_estimativa_de_espaco_igual_ao_catalogo():
    """O motor reconstrói o plano com a mesma estimativa que o catálogo exibiu."""
    from mediaflow.services.motor.download import espaco_necessario, resolver_plano
    from mediaflow.services.motor.formatos import listar_planos_formatos
    audio = {"format_id": "140", "url": "https://x/a", "protocol": "https", "ext": "m4a",
             "vcodec": "none", "acodec": "mp4a.40.2", "abr": 128}
    info = {"formats": [audio], "duration": 3600}
    catalogo = {p.opcao.id: p.opcao.tamanho_estimado_bytes for p in listar_planos_formatos(info)}
    motor = resolver_plano(info["formats"], "mp3-320", info["duration"]).opcao.tamanho_estimado_bytes
    assert motor == catalogo["mp3-320"] == 144_000_000  # 1 h a 320 kbps
    assert round(espaco_necessario(motor) / 1e6, 1) == 355.1
