"""Teste de aceitação do AppImage ou do pacote instalado, com dados temporários."""

import argparse
import http.cookiejar
import json
import os
from pathlib import Path
import signal
import socket
import subprocess
from tempfile import TemporaryDirectory
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import HTTPCookieProcessor, Request, build_opener, urlopen


def aguardar_servidor(base, processo):
    prazo = time.monotonic() + 25
    while time.monotonic() < prazo and processo.poll() is None:
        try:
            with urlopen(base + "/api/health", timeout=1) as resposta:
                assert json.load(resposta) == {"status": "ok"}
                return
        except URLError:
            time.sleep(.15)
    raise RuntimeError("O MediaFlow não iniciou o servidor.")


def aguardar_porta_livre(porta):
    """O processo esperado pode ser o runtime do AppImage, que sai antes do
    servidor; a rodada seguinte só começa quando a porta não responde mais."""
    prazo = time.monotonic() + 20
    while time.monotonic() < prazo:
        try:
            socket.create_connection(("127.0.0.1", porta), timeout=.5).close()
        except OSError:
            return
        time.sleep(.1)
    raise RuntimeError("O servidor anterior não liberou a porta.")


def verificar_sessao(base, token, versao):
    try:
        urlopen(base + "/api/fila", timeout=3).close()
    except HTTPError as erro:
        assert erro.code == 401
    else:
        raise AssertionError("A fila respondeu sem sessão.")
    cliente = build_opener(HTTPCookieProcessor(http.cookiejar.CookieJar()))
    try:
        pagina = cliente.open(base + "/?" + urlencode({"token": token}), timeout=3)
    except URLError:
        raise RuntimeError("Falha na abertura de uma sessão do navegador.") from None
    with pagina:
        assert pagina.url == base + "/"
        assert b'id="biblioteca-lista"' in pagina.read()
    with cliente.open(base + "/static/css/base.css", timeout=3) as resposta:
        assert b"--cor-primaria" in resposta.read()
    # Este perfil descartável segue o aceite exigido pelo aplicativo.
    # Builds anteriores à introdução dos termos devolvem 404 nesta rota.
    try:
        with cliente.open(base + "/api/termos", timeout=4) as resposta:
            termos = json.load(resposta)
    except HTTPError as erro:
        if erro.code != 404:
            raise
    else:
        if not termos["aceito"]:
            with cliente.open(base + "/api/motor", timeout=4) as resposta:
                assert not json.load(resposta)["pronto"]
            corpo = {"versao": termos["versao"], "sha256": termos["sha256"], "confirmado": True}
            pedido = Request(base + "/api/termos", json.dumps(corpo).encode(), method="POST",
                             headers={"Content-Type": "application/json", "X-MediaFlow": "1"})
            with cliente.open(pedido, timeout=4) as resposta:
                assert resposta.status == 204
    with cliente.open(base + "/api/motor", timeout=4) as resposta:
        motor = json.load(resposta)
        assert motor["pronto"] and motor["problemas"] == [], motor["problemas"]
        assert motor["versoes"]["mediaflow"] == versao


def validar(arquivo, versao, *, extrair):
    ambiente = os.environ.copy()
    ambiente.pop("APPIMAGE_EXTRACT_AND_RUN", None)
    if extrair:
        ambiente["APPIMAGE_EXTRACT_AND_RUN"] = "1"
    subprocess.run([arquivo, "--diagnostico"], env=ambiente, check=True, timeout=45)
    resultado = subprocess.check_output([arquivo, "--versao"], env=ambiente, text=True, timeout=45)
    assert resultado.strip() == f"MediaFlow {versao}"

    with TemporaryDirectory(prefix="mediaflow-validacao-") as pasta:
        pasta = Path(pasta)
        with socket.socket() as reserva:
            reserva.bind(("127.0.0.1", 0))
            porta = reserva.getsockname()[1]
        base = f"http://127.0.0.1:{porta}"

        # Simula a chamada ao navegador padrão e verifica o URL entregue sem registrá-lo.
        abridor = pasta / "navegador"
        acionado = pasta / "navegador-acionado"
        abridor.write_text('#!/bin/sh\ncase "$1" in http://127.0.0.1:*/?token=*) touch "$MEDIAFLOW_TESTE_ABRIU";; esac\n')
        abridor.chmod(0o700)
        ambiente.update(BROWSER=str(abridor), DISPLAY=":99", MEDIAFLOW_TESTE_ABRIU=str(acionado))
        dados = pasta / "dados"

        token_anterior = None
        for rodada in range(2):
            parametros = [arquivo, "--porta", str(porta), "--dados", dados]
            if rodada:
                parametros.append("--sem-navegador")
            with (pasta / "servidor.log").open("w+") as log:
                processo = subprocess.Popen(parametros, env=ambiente, start_new_session=True,
                                            stdout=log, stderr=subprocess.STDOUT)
                try:
                    aguardar_servidor(base, processo)
                    token = (dados / "sessao.token").read_text()
                    if token_anterior is not None:
                        assert token == token_anterior
                    token_anterior = token
                    assert (dados / "sessao.token").stat().st_mode & 0o777 == 0o600
                    verificar_sessao(base, token, versao)
                    if rodada == 0:
                        prazo = time.monotonic() + 5
                        while not acionado.exists() and time.monotonic() < prazo:
                            time.sleep(.05)
                        assert acionado.exists(), "O MediaFlow não chamou o navegador padrão."
                except BaseException:
                    # O registro do servidor some com a pasta temporária; mostrar antes.
                    log.flush()
                    log.seek(0)
                    print(f"Saída do servidor (rodada {rodada + 1}, código {processo.poll()}):", log.read()[-4000:], sep="\n")
                    raise
                finally:
                    if processo.poll() is None:
                        os.killpg(processo.pid, signal.SIGINT)
                        try:
                            processo.wait(timeout=20)
                        except subprocess.TimeoutExpired:
                            os.killpg(processo.pid, signal.SIGKILL)
                            processo.wait()
                            raise
                    aguardar_porta_livre(porta)
        print("MediaFlow validado: dependências, navegador padrão, sessão, interface e reinício.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("executavel", type=Path)
    parser.add_argument("--versao", required=True)
    modo = parser.add_mutually_exclusive_group()
    modo.add_argument("--fuse", action="store_true", help="executa o AppImage com FUSE")
    modo.add_argument("--nativo", action="store_true", help="executa o comando instalado pelo RPM ou DEB")
    argumentos = parser.parse_args()
    validar(argumentos.executavel.resolve(), argumentos.versao, extrair=not (argumentos.fuse or argumentos.nativo))
