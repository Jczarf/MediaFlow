"""Aviso de versão nova: comparação, decisões da pessoa e falhas de rede."""

import json
from concurrent.futures import Future, ThreadPoolExecutor
from datetime import UTC, datetime, timedelta
from http.client import IncompleteRead
from io import BytesIO
from pathlib import Path
from threading import Event
from urllib.error import HTTPError, URLError

import pytest

from mediaflow.services.infraestrutura import atualizacao
from mediaflow.services.infraestrutura.atualizacao import Atualizacoes, FalhaVerificacao, _SomenteGitHub, destaques, mais_nova
from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha

INICIO = datetime(2027, 1, 10, 12, tzinfo=UTC)
LIMITE_ESPERA = 5
NOTAS = """Texto.

## Destaques

- **Cinco origens:** YouTube e [outras](https://exemplo.invalid/x).
- Item que continua
  na linha seguinte, com `código`.

<details>
- não entra
"""


def release(versao="0.9.0", tag=None, **campos):
    nomes = [f"MediaFlow-{versao}-windows-x86_64-Setup.exe", f"mediaflow-{versao}-1.x86_64.rpm",
             f"mediaflow_{versao}-1_amd64.deb", f"MediaFlow-{versao}-linux-x86_64.AppImage",
             f"mediaflow-{versao}-1.x86_64.rpm.sha256"]
    return {"tag_name": tag or f"computador-v{versao}", "draft": False, "prerelease": False, "body": NOTAS,
            "published_at": "2027-01-09T10:00:00Z",
            "assets": [{"name": n, "state": "uploaded", "size": 1000 + i} for i, n in enumerate(nomes)], **campos}


class Cenario:
    def __init__(self, pasta, formato="rpm", atual="0.8.0"):
        self.pasta, self.formato, self.atual = pasta, formato, atual
        self.instante, self.resposta, self.pedidos = INICIO, [release()], []
        self.reabrir()

    def reabrir(self):
        self.a = Atualizacoes(self.pasta, buscar=self._buscar, agora=lambda: self.instante,
                              atual=self.atual, formato=self.formato)
        return self.a

    def _buscar(self, url):
        self.pedidos.append(url)
        if isinstance(self.resposta, Exception):
            raise self.resposta
        return self.resposta if isinstance(self.resposta, bytes) else json.dumps(self.resposta).encode()

    def passar(self, **tempo):
        self.instante += timedelta(**tempo)


@pytest.fixture
def cenario(tmp_path):
    return Cenario(tmp_path)


@pytest.fixture
def consulta_com_prazo(monkeypatch: pytest.MonkeyPatch) -> Event:
    aguardando = Event()

    class ConsultaComPrazo(Future):
        def result(self, timeout: float | None = None) -> str | None:
            aguardando.set()
            return super().result(LIMITE_ESPERA if timeout is None else timeout)

    monkeypatch.setattr(atualizacao, "Future", ConsultaComPrazo)
    return aguardando


def test_escolhe_a_maior_versao_do_computador_e_ignora_o_resto():
    lista = [release("0.9.0"), release("0.10.0"), release("0.2.0"), release("3.0.0", tag="android-v3.0.0"),
             release("4.0.0", draft=True), release("5.0.0", prerelease=True), release("6.0.0", tag="computador-v6.0"),
             {"tag_name": None, "draft": False, "prerelease": False}, "lixo", None]
    nova = mais_nova(lista, "0.8.0")
    assert nova["versao"] == "0.10.0"
    assert nova["arquivos"]["deb"] == {"nome": "mediaflow_0.10.0-1_amd64.deb", "bytes": 1002}
    assert mais_nova(lista, "0.10.0") is None and mais_nova(lista, "1.0.0") is None
    assert mais_nova([], "0.8.0") is None and mais_nova(lista, "desenvolvimento") is None
    with pytest.raises(FalhaVerificacao):
        mais_nova({"message": "Not Found"}, "0.8.0")


def test_destaques_viram_texto_simples_e_limitado():
    assert destaques(NOTAS) == ["Cinco origens: YouTube e outras.", "Item que continua na linha seguinte, com código."]
    assert destaques(None) == [] and destaques("sem seção") == []
    longos = destaques("## Destaques\n" + "\n".join("- <b>" + "x" * 400 for _ in range(20)))
    assert len(longos) == atualizacao.MAXIMO_DESTAQUES and all(len(i) <= atualizacao.MAXIMO_TEXTO and "<" not in i for i in longos)


@pytest.mark.parametrize("formato, nome", [
    ("windows", "MediaFlow-0.9.0-windows-x86_64-Setup.exe"), ("rpm", "mediaflow-0.9.0-1.x86_64.rpm"),
    ("deb", "mediaflow_0.9.0-1_amd64.deb"), ("appimage", "MediaFlow-0.9.0-linux-x86_64.AppImage"), ("fonte", None)])
def test_oferece_o_arquivo_da_instalacao(tmp_path, formato, nome):
    estado = Cenario(tmp_path, formato).a.verificar()
    base = "https://github.com/Jczarf/MediaFlow/releases"
    assert estado["mostrar"] and estado["novidade"]["pagina"] == f"{base}/tag/computador-v0.9.0"
    assert estado["novidade"]["arquivo"] == (f"{base}/download/computador-v0.9.0/{nome}" if nome else None)


def test_consulta_uma_vez_por_execucao_e_so_a_api_do_github(cenario):
    assert cenario.a.verificar()["abrir_automaticamente"]
    assert not cenario.a.verificar().get("abrir_automaticamente")
    cenario.passar(days=2)
    assert not cenario.a.verificar().get("abrir_automaticamente")
    url = "https://api.github.com/repos/Jczarf/MediaFlow/releases?per_page=30"
    assert cenario.pedidos == [url]
    assert cenario.reabrir().verificar()["abrir_automaticamente"]
    assert cenario.pedidos == [url, url]


def test_desativada_nao_consulta_nem_mostra_mas_a_pedida_funciona(cenario):
    cenario.a.decidir("desativar")
    assert not cenario.reabrir().verificar()["mostrar"] and not cenario.pedidos
    estado = cenario.a.verificar(manual=True)
    assert estado["novidade"]["versao"] == "0.9.0" and not estado["mostrar"]
    assert cenario.a.decidir("ativar")["mostrar"]


def test_quem_adia_e_lembrado_em_sete_dias_e_avisado_de_outra_versao(cenario):
    cenario.a.verificar()
    assert not cenario.a.decidir("adiar", "0.9.0")["mostrar"]
    cenario.passar(days=6, hours=23)
    estado = cenario.reabrir().estado()
    assert not estado["mostrar"] and estado["novidade"]["versao"] == "0.9.0"
    cenario.passar(hours=2)
    assert cenario.a.estado()["mostrar"]
    cenario.a.decidir("adiar", "0.9.0")
    cenario.resposta = [release("0.9.1")]
    assert cenario.reabrir().verificar()["mostrar"]


def test_quem_ignora_so_e_avisado_da_proxima(cenario):
    cenario.a.verificar()
    cenario.a.decidir("ignorar", "0.9.0")
    cenario.passar(days=90)
    estado = cenario.reabrir().verificar()
    assert not estado["mostrar"] and estado["novidade"]["ignorada"]
    cenario.resposta = [release("0.9.1")]
    cenario.passar(days=2)
    assert cenario.reabrir().verificar()["mostrar"]


def test_quem_baixa_e_nao_instala_e_lembrado_no_dia_seguinte(cenario):
    cenario.a.verificar()
    cenario.a.decidir("ignorar", "0.9.0")
    estado = cenario.a.decidir("baixar", "0.9.0")
    assert estado["novidade"]["baixada"] and not estado["novidade"]["ignorada"] and not estado["mostrar"]
    cenario.passar(hours=25)
    assert cenario.reabrir().estado()["mostrar"]
    # Instalou: nada mais a oferecer, mesmo sem consultar.
    cenario.atual = "0.9.0"
    assert cenario.reabrir().estado()["novidade"] is None


def test_decisao_sobre_outra_versao_nao_muda_nada(cenario):
    cenario.a.verificar()
    for versao in ("9.9.9", None):
        assert cenario.a.decidir("ignorar", versao)["mostrar"]


@pytest.mark.parametrize("resposta, trecho", [
    (URLError("sem rede"), "internet"), (TimeoutError(), "internet"), (ConnectionResetError(), "internet"), (IncompleteRead(b""), "internet"),
    (HTTPError("u", 403, "", {}, BytesIO()), "limitou"), (HTTPError("u", 429, "", {}, BytesIO()), "limitou"),
    (HTTPError("u", 404, "", {}, BytesIO()), "não está disponível"), (HTTPError("u", 502, "", {}, BytesIO()), "problemas"),
    (b"<html>", "lida"), (b"\xff\xfe", "lida"), (b'{"message":"x"}', "lida")])
def test_falha_automatica_e_silenciosa_e_preserva_o_que_se_sabia(cenario, resposta, trecho):
    cenario.a.verificar()
    cenario.passar(days=2)
    cenario.resposta = resposta
    estado = cenario.reabrir().verificar()
    assert estado["novidade"]["versao"] == "0.9.0"
    assert not estado.get("abrir_automaticamente")
    with pytest.raises(FalhaVerificacao, match=trecho):
        cenario.a.verificar(manual=True)


@pytest.mark.parametrize("manual_primeiro", [True, False], ids=["manual-primeiro", "automatica-primeiro"])
@pytest.mark.parametrize("falha", [False, True], ids=["sucesso", "sem-rede"])
def test_consultas_concorrentes_compartilham_a_busca(
    cenario: Cenario, monkeypatch: pytest.MonkeyPatch, consulta_com_prazo: Event,
    manual_primeiro: bool, falha: bool,
) -> None:
    cenario.a.verificar(manual=True)
    cenario.passar(days=2)
    a = cenario.reabrir()
    anterior = a.estado()
    assert anterior["mostrar"]
    consulta_com_prazo.clear()
    cenario.pedidos.clear()
    cenario.resposta = URLError("sem rede") if falha else [release("0.9.1")]
    busca_iniciada = Event()
    liberar_busca = Event()

    def buscar(url: str) -> bytes:
        busca_iniciada.set()
        assert liberar_busca.wait(LIMITE_ESPERA), "A busca simulada não foi liberada."
        return cenario._buscar(url)

    monkeypatch.setattr(a, "_buscar", buscar)
    with ThreadPoolExecutor(max_workers=2) as executor:
        primeira = executor.submit(a.verificar, manual=manual_primeiro)
        try:
            assert busca_iniciada.wait(LIMITE_ESPERA), "A primeira consulta não iniciou a busca."
            segunda = executor.submit(a.verificar, manual=not manual_primeiro)
            # Enquanto a busca está bloqueada, só a segunda chamada pode chegar a Future.result().
            assert consulta_com_prazo.wait(LIMITE_ESPERA), "A segunda consulta não aguardou a busca em andamento."
        finally:
            liberar_busca.set()

        manual, automatica = (primeira, segunda) if manual_primeiro else (segunda, primeira)
        estado_automatico = automatica.result(timeout=LIMITE_ESPERA)
        if falha:
            with pytest.raises(FalhaVerificacao, match="Verifique a internet"):
                manual.result(timeout=LIMITE_ESPERA)
            assert estado_automatico == anterior
        else:
            estado_manual = manual.result(timeout=LIMITE_ESPERA)
            assert estado_manual["novidade"]["versao"] == "0.9.1"
            assert "abrir_automaticamente" not in estado_manual
            assert estado_automatico == {**estado_manual, "abrir_automaticamente": True}
    assert len(cenario.pedidos) == 1


def test_excecao_inesperada_libera_a_consulta_seguinte(cenario: Cenario, consulta_com_prazo: Event) -> None:
    cenario.resposta = RuntimeError("falha inesperada na consulta")
    with pytest.raises(RuntimeError, match="falha inesperada na consulta"):
        cenario.a.verificar(manual=True)

    cenario.resposta = [release()]
    estado = cenario.a.verificar(manual=True)
    assert estado["novidade"]["versao"] == "0.9.0"
    assert len(cenario.pedidos) == 2


def test_falha_so_tenta_novamente_ao_reabrir(cenario):
    cenario.resposta = URLError("sem rede")
    assert not cenario.a.verificar().get("abrir_automaticamente")
    cenario.resposta = [release()]
    assert not cenario.a.verificar().get("abrir_automaticamente")
    assert len(cenario.pedidos) == 1
    assert cenario.reabrir().verificar()["abrir_automaticamente"]
    assert len(cenario.pedidos) == 2


def test_consulta_automatica_funciona_sem_gravacao(cenario, monkeypatch):
    def cheio(*_):
        raise OSError("disco cheio")

    monkeypatch.setattr(atualizacao, "gravar_json", cheio)
    assert cenario.a.verificar()["abrir_automaticamente"]
    assert not cenario.a.verificar().get("abrir_automaticamente")
    assert len(cenario.pedidos) == 1


def test_release_retirada_deixa_de_ser_oferecida(cenario):
    cenario.a.verificar()
    cenario.passar(days=2)
    cenario.resposta = []
    assert cenario.reabrir().verificar()["novidade"] is None


@pytest.mark.parametrize("conteudo", [
    "{incompleto", "[]", '{"novidade": 3, "ativada": "não", "lembrar_em": 5}',
    json.dumps({"novidade": {"versao": "9.0.0/../x"}}),
    json.dumps({"novidade": {"versao": "9.0.0", "destaques": [1, None], "arquivos": {"rpm": {"nome": "../mal.rpm"}, "x": 1}}})])
def test_arquivo_local_adulterado_nao_quebra_nem_desvia_o_download(tmp_path, conteudo):
    (tmp_path / "atualizacao.json").write_text(conteudo)
    estado = Cenario(tmp_path).a.estado()
    assert estado["ativada"] and (estado["novidade"] is None or estado["novidade"]["arquivo"] is None)


def test_lembrete_absurdo_no_futuro_nao_cala_o_aviso(cenario):
    cenario.a.verificar()
    cenario.passar(days=3000)
    cenario.a.decidir("adiar", "0.9.0")
    cenario.passar(days=-3000)
    assert cenario.reabrir().estado()["mostrar"]


def test_sem_gravacao_vale_na_memoria_e_a_preferencia_avisa(cenario, monkeypatch):
    cenario.a.verificar()

    def cheio(*_):
        raise OSError("disco cheio")
    monkeypatch.setattr(atualizacao, "gravar_json", cheio)
    assert not cenario.a.decidir("adiar", "0.9.0")["mostrar"]
    with pytest.raises(OSError):
        cenario.a.decidir("desativar")


@pytest.mark.parametrize("destino", ["http://api.github.com/x", "https://exemplo.invalid/x", "https://api.github.com.mal.invalid/"])
def test_desvio_para_fora_do_github_e_recusado(destino):
    with pytest.raises(FalhaVerificacao):
        _SomenteGitHub().redirect_request(None, None, 301, "", {}, destino)


@pytest.mark.parametrize("sistema, esperado", [
    ("ID=fedora\n", "rpm"), ('ID=linuxmint\nID_LIKE="ubuntu debian"\n', "deb"), ("ID=arch\n", "fonte")])
def test_pacote_nativo_pela_familia_do_sistema(monkeypatch, sistema, esperado):
    monkeypatch.setattr(atualizacao.sys, "platform", "linux")
    monkeypatch.setenv("MEDIAFLOW_PACOTE_NATIVO", "1")
    monkeypatch.setattr(atualizacao.Path, "read_text", lambda *_, **__: sistema)
    assert atualizacao.formato_instalado() == esperado


def test_frase_que_leva_a_sugerir_a_atualizacao_e_a_mesma_na_interface():
    js = (Path(__file__).resolve().parents[2] / "src/mediaflow/static/js/atualizacao.js").read_text(encoding="utf-8")
    assert "versão mais nova do MediaFlow" in MENSAGENS[CodigoFalha.EXTRATOR] and "versão mais nova do MediaFlow" in js


def test_pagina_sem_pacote_nao_registra_tentativa_de_download(tmp_path):
    cenario = Cenario(tmp_path, formato="fonte")
    assert cenario.a.verificar()["novidade"]["arquivo"] is None
    estado = cenario.a.decidir("baixar", "0.9.0")
    assert not estado["novidade"]["baixada"]
    assert not estado["mostrar"]
    assert not cenario.reabrir().estado()["novidade"]["baixada"]


@pytest.mark.parametrize("ordem", [False, True])
def test_windows_prefere_instalador_unico_e_preserva_cache(tmp_path, ordem):
    c = Cenario(tmp_path, formato="windows")
    dados = release()
    dados["assets"].append({"name": "MediaFlow-Windows.exe", "state": "uploaded", "size": 2000})
    if ordem:
        dados["assets"].reverse()
    c.resposta = [dados]
    nova = c.a.verificar()["novidade"]
    assert nova["arquivo"] == "https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.9.0/MediaFlow-Windows.exe"
    assert nova["bytes"] == 2000
    assert c.reabrir().estado()["novidade"] == nova


def test_windows_reconhece_release_com_apenas_o_instalador_unico(tmp_path):
    c = Cenario(tmp_path, formato="windows")
    c.resposta = [release(assets=[{"name": "MediaFlow-Windows.exe", "state": "uploaded", "size": 2000}])]
    assert c.a.verificar()["novidade"]["arquivo"].endswith("/computador-v0.9.0/MediaFlow-Windows.exe")


@pytest.mark.parametrize("nome", ["../MediaFlow-Windows.exe", "MediaFlow-Windows.exe.sha256",
                                  "MediaFlow-9.9.9-windows-x86_64-Setup.exe", "MediaFlow-Windows-ARM.exe"])
def test_windows_rejeita_nomes_nao_autorizados(nome):
    dados = release(assets=[{"name": nome, "state": "uploaded", "size": 2000}])
    assert "windows" not in mais_nova([dados], "0.8.0")["arquivos"]


@pytest.mark.parametrize("formato,nome", [
    ("windows", "MediaFlow-Windows.exe"),
    ("rpm", "mediaflow-1.0.0-1.x86_64.rpm"),
    ("deb", "mediaflow_1.0.0-1_amd64.deb"),
    ("appimage", "MediaFlow-1.0.0-linux-x86_64.AppImage"),
])
def test_transicao_para_primeira_versao_estavel(tmp_path, formato, nome):
    c = Cenario(tmp_path, formato=formato, atual="0.8.2")
    dados = release("1.0.0")
    dados["assets"][0]["name"] = "MediaFlow-Windows.exe"
    c.resposta = [release("2.0.0", tag="android-v2.0.0"), release("1.1.0", prerelease=True),
                  release("1.2.0", draft=True), dados]
    estado = c.a.verificar()
    assert estado["mostrar"] and estado["novidade"]["versao"] == "1.0.0"
    assert estado["novidade"]["arquivo"].endswith("/computador-v1.0.0/" + nome)
    c.atual = "1.0.0"
    assert c.reabrir().estado()["novidade"] is None
