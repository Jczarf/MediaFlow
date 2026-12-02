"""Teste E2E opcional com Chromium headless via DevTools, sem Selenium."""

import base64
from contextlib import ExitStack
import json
import os
import socket
import signal
import subprocess
import sys
import time
from pathlib import Path
from threading import Thread
from types import SimpleNamespace
from urllib.request import Request, urlopen
from websockets.sync.client import connect
from unittest.mock import patch

import pytest
import uvicorn

from mediaflow.app import criar_app
from conftest import AUTORIZACAO, TOKEN
from mediaflow.services.execucao.supervisor import SupervisorDownloads

# Reutiliza a origem HTTP real e a mídia sintética dos testes do motor.
from test_download_integracao import origem


# Liberação explícita da origem local de teste, como a fixture origem_local (tests/conftest.py).
LIBERAR_ORIGEM_LOCAL = """
from dataclasses import replace as _replace
from mediaflow.services.motor import origens as _origens
_origens.ORIGENS["youtube"] = _replace(
    _origens.ORIGENS["youtube"], hosts_midia=_origens.ORIGENS["youtube"].hosts_midia + ("127.0.0.1", "x"))
from mediaflow.services.motor import rede as _rede
_rede.permitidos.update({"127.0.0.1", "::1"})
"""

SCRIPT = LIBERAR_ORIGEM_LOCAL + """
import json, sys
from yt_dlp import YoutubeDL
from mediaflow.services.execucao import worker
from mediaflow.services.motor import download
formatos = json.loads(sys.argv.pop(1))
import time
if sys.argv[3] == "mp4-480":
    time.sleep(30)
class MotorLocal(YoutubeDL):
    def extract_info(self, url, download=True, **kwargs):
        return self.process_ie_result({
            "_type":"video", "id":"jNQXAC9IVRw", "title":"Mídia de teste",
            "duration":1, "extractor":"youtube", "extractor_key":"Youtube",
            "webpage_url":url, "original_url":url, "formats":formatos,
        }, download=download)
download.YoutubeDL = MotorLocal
raise SystemExit(worker.main())
"""


VIGIAR_CSP = """
window.violacoesCsp = [];
document.addEventListener('securitypolicyviolation', e =>
    window.violacoesCsp.push(e.violatedDirective + ' ' + (e.blockedURI || 'inline')));
"""


def esperar(condicao, timeout=15):
    fim = time.monotonic() + timeout
    while time.monotonic() < fim:
        resultado = condicao()
        if resultado:
            return resultado
        time.sleep(.1)
    pytest.fail("Condição não alcançada no navegador.")


def test_fluxo_web_navegador(origem, tmp_path, monkeypatch):
    chrome = os.environ.get("MEDIAFLOW_BROWSER")
    if sys.platform != "linux" or not chrome or not Path(chrome).is_file():
        pytest.skip("Defina MEDIAFLOW_BROWSER com um Chromium headless disponível.")

    # A rota executa um abridor isolado que registra a pasta sem abrir uma janela.
    pasta_bin = tmp_path / "bin"
    pasta_bin.mkdir()
    abridor = pasta_bin / "xdg-open"
    abridor.write_text('#!/bin/sh\nprintf "%s\\n" "$1" > "$MEDIAFLOW_TESTE_PASTA"\n')
    abridor.chmod(0o700)
    pasta_aberta = tmp_path / "pasta-aberta"
    monkeypatch.setenv("PATH", str(pasta_bin), prepend=os.pathsep)
    monkeypatch.setenv("MEDIAFLOW_TESTE_PASTA", str(pasta_aberta))

    class SupervisorLocal(SupervisorDownloads):
        def _comando(self, registro, pasta, escrita):
            base = super()._comando(registro, pasta, escrita)
            return [sys.executable, "-c", SCRIPT, json.dumps(origem["separado"]), *base[3:]]

    url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
    metadata = {
        "id":"jNQXAC9IVRw","titulo":"Teste de mídia — validação de ponta a ponta",
        "autor":"Origem sintética","duracao":1,"miniatura":None,"url":url,
        "plataforma":"YouTube","data_publicacao":None,"visualizacoes":None,
        "formatos":[
            {"id":"mp4-240","formato":"mp4","tipo":"video_audio","largura":320,"altura":240,"fps":15.0,"bitrate_audio_kbps":None,"tamanho_estimado_bytes":45000},
            {"id":"mp3-320","formato":"mp3","tipo":"audio","largura":None,"altura":None,"fps":None,"bitrate_audio_kbps":320,"tamanho_estimado_bytes":40000},
            {"id":"mp4-480","formato":"mp4","tipo":"video_audio","largura":640,"altura":480,"fps":15.0,"bitrate_audio_kbps":None,"tamanho_estimado_bytes":None},
        ],
    }

    sock = socket.socket()
    sock.bind(("127.0.0.1", 0))
    porta = sock.getsockname()[1]
    base = f"http://127.0.0.1:{porta}"
    app = criar_app(tmp_path / "dados", fabrica=SupervisorLocal, token=TOKEN)
    servidor = uvicorn.Server(uvicorn.Config(app, log_level="warning", proxy_headers=False))
    thread = Thread(target=servidor.run, kwargs={"sockets":[sock]}, daemon=True)

    with socket.socket() as reserva:
        reserva.bind(("127.0.0.1", 0))
        porta_devtools = reserva.getsockname()[1]
    devtools = f"http://127.0.0.1:{porta_devtools}"
    # A saída do Chromium vai para um arquivo e aparece no relatório se o teste falhar.
    registro_chromium = tmp_path / "chromium.log"
    processo = subprocess.Popen([
        chrome, "--headless=new", "--disable-dev-shm-usage", "--no-first-run",
        f"--user-data-dir={tmp_path / 'perfil'}",
        f"--remote-debugging-port={porta_devtools}", "--remote-debugging-address=127.0.0.1",
        "--window-size=1536,1024", "about:blank",
    ], stdout=subprocess.DEVNULL, stderr=registro_chromium.open("wb"), start_new_session=True)
    conexao = None
    recursos = ExitStack()
    sequencia = 0

    def alvo():
        try:
            with urlopen(devtools+"/json/list", timeout=1) as r:
                return next((x["webSocketDebuggerUrl"] for x in json.load(r) if x["type"]=="page"), None)
        except OSError:
            return None

    def cdp(metodo, parametros=None):
        nonlocal sequencia
        sequencia += 1
        conexao.send(json.dumps({"id":sequencia,"method":metodo,"params":parametros or {}}))
        prazo = time.monotonic() + 10
        while time.monotonic() < prazo:
            resposta = json.loads(conexao.recv(timeout=max(.01,prazo-time.monotonic())))
            if resposta.get("id") == sequencia:
                if "error" in resposta:
                    raise RuntimeError(resposta["error"])
                return resposta.get("result", {})
        raise TimeoutError(metodo)

    with patch("mediaflow.api.rotas.midia.extrair_metadados", return_value=metadata):
        thread.start()
        try:
            esperar(lambda: servidor.started)
            conexao = recursos.enter_context(connect(esperar(alvo), open_timeout=10, max_size=10_000_000))
            cdp("Page.enable")
            cdp("Runtime.enable")
            # Violações da Content-Security-Policy ficam registradas em cada página carregada.
            cdp("Page.addScriptToEvaluateOnNewDocument", {"source": VIGIAR_CSP})
            cdp("Emulation.setDeviceMetricsOverride", {"width":1536,"height":1024,"deviceScaleFactor":1,"mobile":False})
            cdp("Page.navigate", {"url":base})

            def js(script, args=None):
                resultado = cdp("Runtime.evaluate", {
                    "expression":"(function(){"+script+"}).apply(null,"+json.dumps(args or [])+")",
                    "returnByValue":True,
                })
                if "exceptionDetails" in resultado:
                    raise RuntimeError(resultado["exceptionDetails"])
                return resultado.get("result",{}).get("value")

            # Sem sessão, a página explica como entrar; com o token, troca por cookie
            # HttpOnly (invisível ao JavaScript) e remove o token do endereço.
            esperar(lambda: js("return document.querySelector('h1')?.textContent === 'Sessão não autorizada'"))
            # O estilo embutido da página de sessão é liberado pelo hash na política.
            assert js("return [window.violacoesCsp, getComputedStyle(document.body).marginTop]") == [[], "0px"]
            cdp("Page.navigate", {"url":base + "/?token=" + TOKEN})
            esperar(lambda: js("return location.search === '' && location.pathname === '/' && !!document.querySelector('#estado-motor')"))
            assert js("return document.cookie") == ""
            esperar(lambda: js("return document.querySelector('#termos')?.open"))
            assert js("return [document.querySelector('#confirmar-termos').checked, document.querySelector('#aceitar-termos').disabled]") == [False, True]
            assert js("return document.querySelector('#texto-termos').textContent.includes('Serviços externos e marcas')")
            js("document.querySelector('#recusar-termos').click()")
            assert js("return document.querySelector('#interface-mediaflow').hidden && !document.querySelector('#termos').open")
            js("document.querySelector('#reabrir-termos').click(); document.querySelector('#confirmar-termos').click()")
            js("document.querySelector('#aceitar-termos').click()")
            esperar(lambda: js("return document.querySelector('#sobre')?.open"))
            assert js("return [document.querySelector('#ocultar-sobre').checked, document.querySelector('#apoio-oficial').hidden]") == [False, True]
            js("document.querySelector('#ler-termos').click()")
            assert js("return document.querySelector('#termos').open && !document.querySelector('#sobre').open")
            js("document.querySelector('#fechar-termos').click(); document.querySelector('#continuar-sobre').click()")
            esperar(lambda: js("return document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'"))
            assert js("return window.violacoesCsp") == []
            # Ajudantes de página: ações dos menus ⋮ como o usuário faria (abrir e escolher).
            AJUDANTES = """
                window.itens = () => [...document.querySelectorAll('.fila-secao li.item')];
                window.estadoItem = li => li?.querySelector('.fila-estado')?.textContent;
                window.menuDe = li => li.querySelector('.item-acoes button[aria-haspopup=menu]');
                window.escolher = (botao, acao) => {
                    botao.click();
                    document.getElementById(botao.getAttribute('aria-controls')).querySelector('[data-acao="' + acao + '"]').click();
                };
            """
            js(AJUDANTES)
            # Fila vazia: mensagem com próximo passo, sem lista vazia.
            esperar(lambda: js("return !document.querySelector('#fila-vazia').hidden && document.querySelector('#fila-tabela').hidden"))
            assert js("return document.title") == "MediaFlow"
            # Foco inicial só com ponteiro fino (desktop); em toque, o teclado não abre sozinho.
            assert js("return !matchMedia('(pointer: fine)').matches || document.activeElement.id === 'url-media'")
            js("document.querySelector('#fila-comecar').focus(); document.querySelector('#fila-comecar').click()")
            assert js("return document.activeElement.id") == "url-media"
            # Link de pular: primeiro link do documento, leva ao conteúdo principal.
            assert js("return document.querySelector('a[href]').getAttribute('href')") == "#conteudo"
            # Atalho "/" leva ao campo de endereço a partir de qualquer ponto da página.
            js("document.activeElement.blur(); document.body.dispatchEvent(new KeyboardEvent('keydown', {key: '/', bubbles: true}))")
            assert js("return document.activeElement.id") == "url-media"

            js("""const campo = document.querySelector('#url-media');
                campo.value = arguments[0];
                campo.dispatchEvent(new Event('input'));
                const busca = document.querySelector('#buscar-biblioteca');
                busca.focus();
                busca.dispatchEvent(new KeyboardEvent('keydown', {key: 'k', ctrlKey: true, bubbles: true}));""", [url])
            assert js("const c = document.activeElement; return [c.id, c.selectionStart, c.selectionEnd]") == [
                "url-media", 0, len(url),
            ]
            js("document.querySelector('#consultar-media').click()")
            esperar(lambda: js("return !document.querySelector('#resultado-media').hidden && !document.querySelector('#adicionar-fila').disabled"))
            assert js("return document.querySelector('#media-inicio').hidden && document.querySelector('#media-carregando').hidden")
            # Sugestão: melhor qualidade até 1080p (aqui, 480p); a escolha explícita prevalece.
            assert js("return document.querySelector('input[name=formato-media]:checked').value") == "mp4-480"
            js("document.querySelector('input[value=mp4-240]').click(); document.querySelector('#adicionar-fila').click()")
            # Enfileirado: a consulta volta ao começo, sem link nem resultado, com a confirmação no status.
            esperar(lambda: js("return document.querySelector('#url-media').value === '' && document.querySelector('#resultado-media').hidden"))
            assert js("return document.querySelector('#status-media').textContent") == "Adicionado à fila: " + metadata["titulo"]
            assert js("return document.querySelector('#limpar-url').hidden && !document.querySelector('#media-inicio').hidden")
            esperar(lambda: js("return estadoItem(itens()[0]) === 'Concluído'"))

            def consultar_de_novo():
                # Outro formato do mesmo vídeo: cola-se o link de novo, como faria o usuário.
                js("""const campo = document.querySelector('#url-media');
                    campo.value = arguments[0]; campo.dispatchEvent(new Event('input'));
                    document.querySelector('#consultar-media').click();""", [url])
                esperar(lambda: js("return !document.querySelector('#resultado-media').hidden && !document.querySelector('#adicionar-fila').disabled"))
            assert js("return itens()[0].querySelector('.item-titulo').textContent") == metadata["titulo"]
            # O arquivo já está no computador: o menu não oferece salvar uma cópia.
            assert js("return !document.getElementById(menuDe(itens()[0]).getAttribute('aria-controls')).querySelector('[data-acao=salvar]')")
            # A segunda tarefa usa a aba de áudio.
            consultar_de_novo()
            js("document.querySelector('#aba-audio').click()")
            assert js("return document.querySelector('#aba-audio').getAttribute('aria-selected')") == "true"
            js("""document.querySelector('input[value=mp3-320]').click();
                document.querySelector('#formato-padrao').click();
                document.querySelector('#adicionar-fila').click();""")
            # O primeiro já saiu ou está saindo: conta o que chegou à biblioteca.
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2"))
            with urlopen(Request(base+"/api/downloads", headers=AUTORIZACAO), timeout=5) as r:
                tarefas=json.load(r)
            assert len(tarefas)==2
            for t in tarefas:
                with urlopen(Request(base+t["arquivo_url"], headers=AUTORIZACAO), timeout=5) as r:
                    dados=r.read()
                assert len(dados)==t["tamanho_bytes"]>0
                arquivo=tmp_path/("validacao."+t["formato_id"].split("-")[0])
                arquivo.write_bytes(dados)
                subprocess.run(["ffmpeg","-v","error","-xerror","-i",str(arquivo),"-f","null","-"],check=True,timeout=10)
            js("document.activeElement.blur()")
            saida=os.environ.get("MEDIAFLOW_SCREENSHOT")
            if saida:
                Path(saida).write_bytes(base64.b64decode(cdp("Page.captureScreenshot", {"format":"png"})["data"]))

            # Player: a biblioteca toca o arquivo baixado no próprio navegador.
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2"))
            js("document.querySelector('.biblioteca-lista .botao-tocar').click()")
            esperar(lambda: js("const m = document.querySelector('#player-midia > *'); return document.querySelector('#player').open && m && m.readyState >= 1"))
            assert js("return document.querySelector('#player-midia > *').currentSrc").endswith("/arquivo?reproduzir=true")
            js("document.querySelector('#player .fechar-dialogo').click()")
            esperar(lambda: js("return !document.querySelector('#player').open && document.querySelector('#player-midia').children.length === 0"))

            # Concluídos saem sozinhos da fila e continuam na biblioteca.
            esperar(lambda: js("return itens().length === 0 && !document.querySelector('#fila-vazia').hidden"))
            assert js("return document.querySelectorAll('.biblioteca-lista > li').length") == 2

            # Menu ⋮ por teclado: seta abre e foca o primeiro item; Esc fecha e devolve o foco.
            js("window.itemBiblioteca = document.querySelector('.biblioteca-lista > li')")
            js("menuDe(itemBiblioteca).focus(); menuDe(itemBiblioteca).dispatchEvent(new KeyboardEvent('keydown', {key: 'ArrowDown', bubbles: true}))")
            assert js("return document.activeElement.getAttribute('role')") == "menuitem"
            assert js("return menuDe(itemBiblioteca).getAttribute('aria-expanded')") == "true"
            js("document.activeElement.dispatchEvent(new KeyboardEvent('keydown', {key: 'Escape', bubbles: true}))")
            assert js("return document.activeElement === menuDe(itemBiblioteca) && menuDe(itemBiblioteca).getAttribute('aria-expanded') === 'false'")

            # Cancelamento durante uma execução deliberadamente lenta.
            consultar_de_novo()
            js("document.querySelector('#aba-video').click(); document.querySelector('input[value=mp4-480]').click(); document.querySelector('#adicionar-fila').click()")
            esperar(lambda: js("return itens().length === 1"))
            esperar(lambda: js("return ['Preparando…','Baixando…'].includes(estadoItem(itens()[0]))"))
            titulo_aba = js("return document.title")
            assert titulo_aba != "MediaFlow" and titulo_aba.endswith(" · MediaFlow"), titulo_aba
            # Em execução: a primeira escolha só pede confirmação, e o menu permanece aberto.
            js("escolher(menuDe(itens()[0]), 'cancelar')")
            assert js("return document.getElementById(menuDe(itens()[0]).getAttribute('aria-controls')).querySelector('[data-acao=cancelar]').textContent") == "Confirmar cancelamento"
            assert js("return estadoItem(itens()[0])") != "Cancelado"
            js("document.getElementById(menuDe(itens()[0]).getAttribute('aria-controls')).querySelector('[data-acao=cancelar]').click()")
            esperar(lambda: js("return estadoItem(itens()[0]) === 'Cancelado'"))
            # Repetir: a original sai da fila e o foco segue para a nova tentativa.
            js("window.itemCancelado = itens()[0]; escolher(menuDe(window.itemCancelado), 'repetir')")
            esperar(lambda: js("return !window.itemCancelado.isConnected && itens().length === 1"))
            esperar(lambda: js("return ['Na fila','Preparando…','Baixando…'].includes(estadoItem(itens()[0]))"))
            esperar(lambda: js("return document.activeElement === menuDe(itens()[0])"))
            assert js("return itens()[0].querySelector('.item-titulo').textContent") == metadata["titulo"]
            js("""escolher(menuDe(itens()[0]), 'cancelar');
                const item = document.getElementById(menuDe(itens()[0]).getAttribute('aria-controls')).querySelector('[data-acao=cancelar]');
                if (item.textContent === 'Confirmar cancelamento') item.click();""")
            esperar(lambda: js("return estadoItem(itens()[0]) === 'Cancelado'"))

            # Central de notificações: a falha simulada acende o indicador até ser lida.
            from mediaflow.domain.tarefas import TarefaDownload, EstadoTarefa
            supervisor = app.state.runtime.supervisor
            repo = supervisor.repositorio
            with supervisor._mutex:
                r_falha = repo.criar(TarefaDownload.criar(url, "mp4-240"), titulo="Falha visível")
                r_falha = repo.transicionar(r_falha.tarefa.id, r_falha.versao, EstadoTarefa.PREPARANDO)
                repo.transicionar(
                    r_falha.tarefa.id, r_falha.versao, EstadoTarefa.FALHOU, erro="Falha simulada."
                )
            esperar(lambda: js("return !document.querySelector('#notificacoes-indicador').hidden"))
            js("document.querySelector('#abrir-notificacoes').click()")
            esperar(lambda: js("return document.querySelector('#notificacoes').matches(':popover-open')"))
            assert "Falha visível: Falha simulada." in js("return document.querySelector('#notificacoes-lista').textContent")
            esperar(lambda: js("return document.querySelector('#notificacoes-indicador').hidden"))
            js("document.querySelector('#notificacoes .fechar-painel').click()")

            # Configurações: painel flutuante; fila ociosa; alteração pelo formulário real.
            novo_destino = tmp_path / "novo-destino"
            novo_destino.mkdir()
            # Clique real: o botão recebe o foco antes de abrir o painel.
            js("document.querySelector('#abrir-configuracoes').focus(); document.querySelector('#abrir-configuracoes').click()")
            assert "opacity" in js("return getComputedStyle(document.querySelector('#configuracoes')).transitionProperty")
            esperar(lambda: js("const s=getComputedStyle(document.querySelector('#configuracoes')); return s.opacity === '1' && s.transform === 'none'"))
            assert js("return document.querySelector('#abrir-configuracoes').getAttribute('aria-expanded')") == "true"
            esperar(lambda: js("return !document.querySelector('#salvar-configuracoes').disabled"))
            # Foco dentro do painel: no campo da pasta assim que ele carrega.
            esperar(lambda: js("return document.activeElement.id === 'destino-downloads'"))
            assert js("return document.querySelector('#versoes-motor').textContent").startswith("MediaFlow ")
            assert js("return document.querySelector('#registro-motor').textContent").endswith("logs/mediaflow.log")
            assert js("return document.querySelector('#avisos-motor').hidden") is True
            js("document.querySelector('#destino-downloads').value=arguments[0]; document.querySelector('#salvar-configuracoes').click()", [str(novo_destino)])
            esperar(lambda: js("return document.querySelector('#configuracoes-status').textContent === 'Pasta salva.'"))
            # Tema escuro: aplicado na hora e mantido após recarregar a página.
            js("document.querySelector('input[name=tema][value=escuro]').click()")
            assert js("return document.documentElement.dataset.tema") == "escuro"
            assert js("return getComputedStyle(document.documentElement).colorScheme") == "dark"
            js("document.querySelector('#configuracoes .fechar-painel').click()")
            esperar(lambda: js("return document.activeElement.id === 'abrir-configuracoes' && document.querySelector('#abrir-configuracoes').getAttribute('aria-expanded') === 'false'"))
            cdp("Page.reload")
            esperar(lambda: js("return document.readyState === 'complete' && document.documentElement.dataset.tema === 'escuro' "
                               "&& !document.querySelector('#interface-mediaflow')?.inert"))
            js(AJUDANTES)
            js("document.querySelector('#abrir-pasta').click()")
            esperar(lambda: pasta_aberta.exists() and pasta_aberta.read_text().strip() == str(novo_destino))
            js("document.querySelector('#abrir-configuracoes').click()")
            esperar(lambda: js("return document.querySelector('input[name=tema][value=escuro]').checked"))
            js("document.querySelector('input[name=tema][value=sistema]').click(); document.querySelector('#configuracoes').hidePopover()")
            assert js("return 'tema' in document.documentElement.dataset") is False
            # Ajuda pelo atalho "?": versão instalada e atalhos documentados.
            js("document.body.dispatchEvent(new KeyboardEvent('keydown', {key: '?', bubbles: true}))")
            esperar(lambda: js("return document.querySelector('#ajuda').matches(':popover-open') && document.querySelector('#ajuda-versoes').textContent.startsWith('MediaFlow ')"))
            js("document.querySelector('#ajuda').hidePopover()")

            # Concluídos saem sozinhos da fila e continuam na biblioteca.
            esperar(lambda: js("return itens().every(li => li.dataset.estado !== 'concluido')"))
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2"))
            # Busca no servidor: caixa e acentos fora do ASCII também são ignorados.
            js("const campo=document.querySelector('#buscar-biblioteca'); campo.value='MÍDIA';campo.dispatchEvent(new Event('input'))")
            esperar(lambda: js("return document.querySelector('#biblioteca-status').textContent === '2 arquivos'"))
            js("const campo=document.querySelector('#buscar-biblioteca'); campo.value='mp3';campo.dispatchEvent(new Event('input'))")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 1"))
            js("const campo=document.querySelector('#buscar-biblioteca'); campo.value='inexistente';campo.dispatchEvent(new Event('input'))")
            esperar(lambda: js("return document.querySelector('#biblioteca-status').textContent === 'Nenhum arquivo corresponde à busca.'"))
            js("const campo=document.querySelector('#buscar-biblioteca'); campo.value='';campo.dispatchEvent(new Event('input'))")
            # Os itens existentes sobrevivem às atualizações do polling.
            js("window.itemOriginal = itens()[0]")
            time.sleep(1.2)
            assert js("return window.itemOriginal === itens()[0]")
            # yt-dlp desatualizado: aviso sem bloquear downloads, com indicador na central.
            aviso = [{"codigo": "ytdlp_desatualizado", "mensagem": "yt-dlp antigo.", "comando": "pip install -U yt-dlp"}]
            with patch("mediaflow.services.execucao.runtime.avisos", return_value=aviso):
                esperar(lambda: js("const m=document.querySelector('#estado-motor'); return m.dataset.estado === 'aviso' && m.textContent === 'Motor ativo · atualize o yt-dlp'"))
                esperar(lambda: js("return !document.querySelector('#notificacoes-indicador').hidden"))
                # Aviso não bloqueante: o banner de indisponibilidade não aparece.
                assert js("return document.querySelector('#estado-motor').getBoundingClientRect().height") <= 1
            esperar(lambda: js("return document.querySelector('#estado-motor').textContent === 'Motor local ativo'"))
            # Espaço baixo atravessa prontidão, API e sino sem bloquear o motor.
            with patch("mediaflow.services.infraestrutura.prontidao.shutil.disk_usage",
                       return_value=SimpleNamespace(free=850_000_000)):
                esperar(lambda: js("return !document.querySelector('#notificacoes-indicador').hidden"))
                js("document.querySelector('#abrir-notificacoes').click()")
                esperar(lambda: js("return document.querySelector('#notificacoes-lista').textContent.includes('Espaço em disco baixo')"))
                assert "850 MB" in js("return document.querySelector('#notificacoes-lista').textContent")
                assert js("return document.querySelector('#estado-motor').dataset.estado") == "aviso"
                esperar(lambda: js("return document.querySelector('#notificacoes-indicador').hidden"))
                js("document.querySelector('#notificacoes .fechar-painel').click()")
            esperar(lambda: js("return document.querySelector('#estado-motor').textContent === 'Motor local ativo'"))
            # Aba oculta não consulta a API; ao voltar, atualiza imediatamente.
            js("""window.chamadas = 0; const original = window.fetch;
                window.fetch = (...a) => { window.chamadas++; return original(...a); };
                Object.defineProperty(document, 'hidden', {configurable: true, get: () => true});
                document.dispatchEvent(new Event('visibilitychange'));""")
            time.sleep(0.3)
            js("window.chamadas = 0")
            time.sleep(2.2)
            assert js("return window.chamadas") == 0
            js("""Object.defineProperty(document, 'hidden', {configurable: true, get: () => false});
                document.dispatchEvent(new Event('visibilitychange'));""")
            esperar(lambda: js("return window.chamadas >= 2"), timeout=0.5)
            # Seis larguras: sem rolagem horizontal; ícones do cabeçalho alinhados entre si.
            for largura in (1536, 1440, 1024, 768, 390, 320):
                cdp("Emulation.setDeviceMetricsOverride", {"width":largura,"height":1024,"deviceScaleFactor":1,"mobile":False})
                assert js("return document.documentElement.scrollWidth <= innerWidth + 1"), largura
                centros = js("return [...document.querySelectorAll('.utilitarios > button')].map(b => { const r = b.getBoundingClientRect(); return r.top + r.height / 2; })")
                assert max(centros) - min(centros) < 0.5, (largura, centros)
            cdp("Emulation.setDeviceMetricsOverride", {"width":1536,"height":1024,"deviceScaleFactor":1,"mobile":False})
            cdp("Emulation.setEmulatedMedia", {"features":[{"name":"prefers-reduced-motion","value":"reduce"}]})
            # Sem deslocamento nem escala; cor e opacidade permanecem porque não movem nada.
            for seletor in ("#consultar-media", "#abrir-pasta", "#configuracoes", ".botao-tocar"):
                propriedades = js("return getComputedStyle(document.querySelector(arguments[0])).transitionProperty", [seletor])
                assert "transform" not in propriedades, (seletor, propriedades)
            js("document.querySelector('#abrir-configuracoes').click()")
            esperar(lambda: js("return getComputedStyle(document.querySelector('#configuracoes')).transform === 'none'"))
            js("document.querySelector('#configuracoes').hidePopover()")
            # Estresse de conteúdo sem alterar o banco ou inserir tarefas fictícias.
            metadata["titulo"] = "Café e música — 東京 🎵 " + "X" * 480
            # A página foi recarregada (teste do tema): o endereço precisa ser informado de novo.
            js("document.querySelector('#url-media').value=arguments[0]; document.querySelector('#url-media').dispatchEvent(new Event('input'))", [url])
            js("document.querySelector('#consultar-media').click()")
            esperar(lambda: js("return document.querySelector('#media-titulo').textContent.startsWith('Café e música')"))
            assert js("return document.querySelector('input[name=formato-media]:checked').value") == "mp3-320"
            assert js("return document.querySelector('#formato-padrao').checked")
            assert js("return document.documentElement.scrollWidth <= innerWidth + 1")
            # Título RTL alinha pela própria escrita, sem inverter a página.
            metadata["titulo"] = "نور الهدى — موسيقى هادئة للدراسة"
            metadata["autor"] = "عبد الرحمن"
            js("document.querySelector('#consultar-media').click()")
            esperar(lambda: js("return document.querySelector('#media-titulo').textContent.startsWith('نور')"))
            assert js("return getComputedStyle(document.querySelector('#media-titulo')).direction") == "rtl"
            assert js("return document.querySelector('#media-autor').textContent") == "⁨عبد الرحمن⁩"
            assert js("return getComputedStyle(document.body).direction") == "ltr"
            assert js("return [...document.querySelectorAll('.item-titulo')].every(e => e.dir === 'auto')")
            # Dataset adversarial pelo repositório, sem inserir dados no produto real.
            supervisor = app.state.runtime.supervisor
            total_antes = len([r for r in repo.listar() if not r.arquivado and r.tarefa.estado is not EstadoTarefa.CONCLUIDO])
            with supervisor._mutex:
                for i in range(1000):
                    t = supervisor.repositorio.criar(
                        TarefaDownload.criar(url, "mp3-320"),
                        titulo=None if i % 3 == 0 else ("Música — 東京 🎵 " + "X" * 480 if i == 1 else f"Arquivo {i}"),
                    )
                    supervisor.repositorio.transicionar(t.tarefa.id, t.versao, EstadoTarefa.CANCELADO)
            total = total_antes + 1000
            esperar(lambda: js("return document.querySelector('#fila-contagem').textContent") == f"{total:,}".replace(",", "."))
            # "Com problema" mostra 20, dos mais recentes aos mais antigos, e cresce a pedido.
            problemas = lambda: js("return [...document.querySelectorAll('#fila-lista-problemas > li .item-titulo')].map(e => e.textContent)")
            esperar(lambda: len(problemas()) == 20)
            with urlopen(Request(base + "/api/fila/secoes?problemas=40", headers=AUTORIZACAO), timeout=5) as r:
                esperado = [t["titulo"] or t["url"] for t in json.load(r)["problemas"]]
            assert problemas() == esperado[:20]
            js("document.querySelector('#fila-mais-problemas').click()")
            esperar(lambda: problemas() == esperado)
            # Só há canceladas (e talvez uma falha): Limpar some com todas e Desfazer as traz de volta.
            js("document.querySelector('#fila-limpar').click()")
            esperar(lambda: js("return document.querySelector('#fila-secao-problemas').hidden"))
            js("document.querySelector('#aviso-desfazer-acao').click()")
            esperar(lambda: problemas() == esperado)
            js("document.documentElement.style.fontSize='200%'")
            assert js("return document.documentElement.scrollWidth <= innerWidth + 1")
            js("document.documentElement.style.fontSize=''")
            assert js("return window.violacoesCsp") == []
        except BaseException as erro:
            cadeia = []
            atual = erro
            while atual is not None and len(cadeia) < 5:
                cadeia.append(f"{type(atual).__module__}.{type(atual).__name__}: {atual}")
                atual = atual.__cause__ or atual.__context__
            print("Cadeia da falha:", *cadeia, sep="\n  ")
            if registro_chromium.exists():
                print("Saída do Chromium (fim):", registro_chromium.read_text(errors="replace")[-4000:], sep="\n")
            raise
        finally:
            recursos.close()
            try:
                os.killpg(processo.pid, signal.SIGTERM)
            except ProcessLookupError:
                pass
            try:
                processo.wait(timeout=5)
            except subprocess.TimeoutExpired:
                os.killpg(processo.pid, signal.SIGKILL)
                processo.wait(timeout=5)
            servidor.should_exit=True
            thread.join(timeout=20)
            sock.close()
