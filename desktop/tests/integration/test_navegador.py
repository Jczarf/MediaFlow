"""Teste E2E opcional com Chromium headless via DevTools, sem Selenium."""

import base64
import json
import os
import subprocess
import sys
import time
from pathlib import Path
from types import SimpleNamespace
from urllib.request import Request, urlopen
from unittest.mock import patch


from mediaflow.app import criar_app
from conftest import AUTORIZACAO, TOKEN
from navegador import chromium, esperar, servidor_e_navegador
from mediaflow.services.execucao.supervisor import SupervisorDownloads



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


def test_fluxo_web_navegador(origem, tmp_path, monkeypatch):
    chromium()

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

    app = criar_app(tmp_path / "dados", fabrica=SupervisorLocal, token=TOKEN)
    with patch("mediaflow.api.rotas.midia.extrair_metadados", return_value=metadata):
        with servidor_e_navegador(app, tmp_path) as (pagina, base):
            cdp = pagina.cdp
            cdp("Page.navigate", {"url": base})

            def js(script, args=None):
                return pagina.js(script, *(args or []))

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
                window.rapidaDe = li => li.querySelector('.item-rapida');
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
            # A consulta cancelável fica na mesma linha do estado, sem ocupar a coluna inteira.
            js("""window.fetchConsultaOriginal = window.fetch;
                window.fetch = (url, opcoes) => url === '/api/media/info'
                    ? new Promise((_, reject) => opcoes.signal.addEventListener('abort',
                        () => reject(opcoes.signal.reason), {once:true}))
                    : fetchConsultaOriginal(url, opcoes);
                document.querySelector('#consultar-media').click();""")
            esperar(lambda: js("return !document.querySelector('#cancelar-consulta').hidden"))
            assert js("""const b=document.querySelector('#cancelar-consulta'), r=b.getBoundingClientRect(),
                s=document.querySelector('#status-media').getBoundingClientRect();
                return r.width < b.parentElement.clientWidth / 2 && Math.abs((r.top+r.height/2)-(s.top+s.height/2)) < 2;""")
            js("document.querySelector('#cancelar-consulta').click(); window.fetch=window.fetchConsultaOriginal")
            assert js("return document.querySelector('#resultado-media').hidden && document.querySelector('#cancelar-consulta').hidden && document.activeElement.id==='url-media'")
            js("document.querySelector('#consultar-media').click()")
            esperar(lambda: js("return !document.querySelector('#resultado-media').hidden && !document.querySelector('#adicionar-fila').disabled"))
            assert js("return !document.querySelector('#resultado-media').hidden")
            # Sugestão: melhor qualidade até 1080p (aqui, 480p); a escolha explícita prevalece.
            assert js("return document.querySelector('input[name=formato-media]:checked').value") == "mp4-480"
            # A primeira resposta é perdida após o servidor confirmar a criação.
            js("""window.fetchEnvioOriginal = window.fetch; window.chavesEnvio = [];
                window.fetch = async (url, opcoes) => {
                    if (url !== '/api/downloads' || opcoes?.method !== 'POST') return fetchEnvioOriginal(url, opcoes);
                    chavesEnvio.push(opcoes.headers['Idempotency-Key']);
                    const r = await fetchEnvioOriginal(url, opcoes);
                    if (chavesEnvio.length === 1 && r.ok) throw new Error('resposta perdida depois da criação');
                    return r;
                };
                document.querySelector('input[value=mp4-240]').click();
                for(let i=0;i<10;i++) document.querySelector('#adicionar-fila').click();""")
            esperar(lambda: js("return chavesEnvio.length === 1 && !document.querySelector('#adicionar-fila').disabled"))
            with urlopen(Request(base+"/api/downloads", headers=AUTORIZACAO), timeout=5) as r:
                primeira_tarefa = json.load(r)
            assert len(primeira_tarefa) == 1
            js("document.querySelector('#adicionar-fila').click()")
            esperar(lambda: js("return chavesEnvio.length === 2 && document.querySelector('#resultado-media').hidden && document.querySelector('#url-media').value === ''"))
            assert js("return chavesEnvio[0] === chavesEnvio[1]")
            with urlopen(Request(base+"/api/downloads", headers=AUTORIZACAO), timeout=5) as r:
                repetida = json.load(r)
            assert [i["id"] for i in repetida] == [primeira_tarefa[0]["id"]]
            js("window.fetch = window.fetchEnvioOriginal")
            # Após a confirmação do servidor, o resultado desaparece e o campo é liberado.
            assert js("return document.querySelector('#resultado-media').hidden && document.querySelector('#url-media').value === ''")
            assert js("return document.querySelector('#resultado-media').hidden && document.querySelector('#limpar-url').hidden")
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
            # Outro formato exige uma nova consulta após o envio.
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

            # Player: mídia real, painel não modal, minimização e troca de sessão.
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2"))
            js("document.querySelector('.biblioteca-lista .botao-tocar').click()")
            esperar(lambda: js("const m = document.querySelector('#player-midia > *'); return !document.querySelector('#player').hidden && m && m.readyState >= 1"))
            assert js("const u=new URL(document.querySelector('#player-midia > *').currentSrc); return u.pathname.endsWith('/arquivo') && u.searchParams.get('reproduzir')==='true'")
            consultar_de_novo()
            # O rodapé não pode acompanhar a altura do player ou encobrir o recorte.
            js("""window.medirRodape = () => {
                const f=document.querySelector('.opcoes-rodape'), c=f.closest('.opcoes'), t=document.querySelector('#trecho');
                return [getComputedStyle(f).position, Math.round(f.getBoundingClientRect().top-c.getBoundingClientRect().top),
                    f.getBoundingClientRect().top >= t.getBoundingClientRect().bottom];
            }; window.rodapeExpandido = medirRodape();""")
            # A ação fica sempre à vista no pé da mesa; rolada até o fim, ela não cobre o recorte.
            assert js("return rodapeExpandido[0] === 'sticky' && rodapeExpandido[2]")
            # A consulta tomou a mesa: a reprodução seguiu na barra, com a mesma mídia, e pode voltar para a mesa.
            assert js("return document.querySelector('#player').hasAttribute('data-minimizado') && document.querySelector('#mesa').dataset.foco === 'consulta'")
            js("window.midiaOriginal = document.querySelector('#player-midia > *'); document.querySelector('#player-minimizar').click()")
            esperar(lambda: js("return document.querySelector('#mesa').dataset.foco === 'player'"))
            js("document.querySelector('#player-minimizar').click()")
            esperar(lambda: js("return document.querySelector('#mesa').dataset.foco === 'consulta'"))
            assert js("return JSON.stringify(medirRodape()) === JSON.stringify(rodapeExpandido)")
            js("document.querySelector('#limpar-url').click()")

            assert js("return document.querySelector('#player').hasAttribute('data-minimizado') && document.querySelector('#player-midia > *') === midiaOriginal")
            # Título longo e comandos de toque em telas estreitas.
            js("window.tituloOriginalPlayer = document.querySelector('#titulo-player').textContent; document.querySelector('#titulo-player').textContent = 'Título de mídia ' + 'X'.repeat(480)")
            for largura, altura in ((390, 844), (320, 700)):
                cdp("Emulation.setDeviceMetricsOverride", {"width": largura, "height": altura, "deviceScaleFactor": 1, "mobile": False})
                assert js("return document.querySelector('#player').getBoundingClientRect().height <= 96")
                assert js("return document.documentElement.scrollWidth <= innerWidth + 1")
                assert js("""return [...document.querySelectorAll('#player .player-acoes button:not([hidden])')].every(b => {
                    const r = b.getBoundingClientRect(); return r.width >= 44 && r.height >= 44 && !!b.getAttribute('aria-label');
                })""")
                assert js("return document.querySelector('#player-midia > *') === midiaOriginal")
                js("document.querySelector('#player-minimizar').click()")
                assert js("return document.querySelector('#player-minimizar').getAttribute('aria-expanded') === 'true'")
                # Aberto, ele faz parte da página e rola com ela, em vez de cobrir a tela.
                assert js("return getComputedStyle(document.querySelector('#player')).position") == "relative"
                assert js("return document.documentElement.scrollWidth <= innerWidth + 1")
                js("document.querySelector('#player-minimizar').click()")
            js("document.querySelector('#titulo-player').textContent = tituloOriginalPlayer")
            cdp("Emulation.setDeviceMetricsOverride", {"width": 1536, "height": 1024, "deviceScaleFactor": 1, "mobile": False})
            js("document.querySelector('#url-media').focus()")
            assert js("return document.activeElement.id") == "url-media"
            js("document.querySelector('#player-minimizar').click()")
            assert js("return !document.querySelector('#player').hasAttribute('data-minimizado') && document.querySelector('#player-midia > *') === midiaOriginal")
            js("document.querySelectorAll('.biblioteca-lista .botao-tocar')[1].click()")
            esperar(lambda: js("const m = document.querySelector('#player-midia > *'); return m !== midiaOriginal && m.readyState >= 1"))
            assert js("return midiaOriginal.paused && !midiaOriginal.hasAttribute('src')")
            js("document.querySelector('#player-midia > *').dispatchEvent(new Event('error'))")
            assert js("return !document.querySelector('#player-repetir').hidden && document.querySelector('#player-estado').textContent.includes('Não foi possível reproduzir')")
            cdp("Emulation.setDeviceMetricsOverride", {"width": 320, "height": 700, "deviceScaleFactor": 1, "mobile": False})
            assert js("return document.querySelector('#player-midia').hidden && !document.querySelector('#player-erro').hidden")
            # O motivo aparece inteiro, no lugar do vídeo, sem alargar a página.
            assert js("return document.querySelector('#player-erro').getBoundingClientRect().height > 0 && document.documentElement.scrollWidth <= innerWidth + 1")
            js("document.querySelector('#player-minimizar').click()")
            assert js("return document.querySelector('#player').getBoundingClientRect().height <= 96")
            assert js("return document.querySelector('#player-repetir').getBoundingClientRect().width >= 44")
            js("document.querySelector('#player-minimizar').click()")
            cdp("Emulation.setDeviceMetricsOverride", {"width": 1536, "height": 1024, "deviceScaleFactor": 1, "mobile": False})
            js("window.midiaFalha = document.querySelector('#player-midia > *'); document.querySelector('#player-repetir').click()")
            esperar(lambda: js("const m = document.querySelector('#player-midia > *'); return m !== midiaFalha && m.readyState >= 1"))
            assert js("return !midiaFalha.hasAttribute('src')")
            js("document.querySelector('#player .fechar-dialogo').click()")
            esperar(lambda: js("return document.querySelector('#player').hidden && document.querySelector('#player-midia').children.length === 0"))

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
            # Em execução: o primeiro clique no X só pede confirmação.
            js("rapidaDe(itens()[0]).click()")
            assert js("return [rapidaDe(itens()[0]).textContent, rapidaDe(itens()[0]).ariaLabel.startsWith('Confirmar cancelamento de ')]") == ["Cancelar?", True]
            assert js("return estadoItem(itens()[0])") != "Cancelado"
            js("rapidaDe(itens()[0]).click()")
            esperar(lambda: js("return estadoItem(itens()[0]) === 'Cancelado'"))
            # Repetir: a original sai da fila e o foco segue para a nova tentativa.
            js("window.itemCancelado = itens()[0]; escolher(menuDe(window.itemCancelado), 'repetir')")
            esperar(lambda: js("return !window.itemCancelado.isConnected && itens().length === 1"))
            esperar(lambda: js("return ['1º da fila','Preparando…','Baixando…'].includes(estadoItem(itens()[0]))"))
            esperar(lambda: js("return document.activeElement === rapidaDe(itens()[0])"))
            assert js("return itens()[0].querySelector('.item-titulo').textContent") == metadata["titulo"]
            js("rapidaDe(itens()[0]).click(); if (rapidaDe(itens()[0]).textContent === 'Cancelar?') rapidaDe(itens()[0]).click()")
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
            # Retém a leitura para verificar que uma resposta tardia não rouba o foco.
            js("""window.fetchConfigOriginal = window.fetch;
                window.fetch = (url, opcoes) => String(url) === '/api/configuracoes' && (!opcoes?.method || opcoes.method === 'GET')
                    ? new Promise(resolve => { window.liberarConfig = () => resolve(fetchConfigOriginal(url, opcoes)); })
                    : fetchConfigOriginal(url, opcoes);
                document.querySelector('#abrir-configuracoes').focus();
                document.querySelector('#abrir-configuracoes').click();""")
            esperar(lambda: js("return typeof window.liberarConfig === 'function'"))
            js("document.querySelector('#configuracoes .fechar-painel').focus(); window.liberarConfig(); window.fetch = window.fetchConfigOriginal")
            assert "opacity" in js("return getComputedStyle(document.querySelector('#configuracoes')).transitionProperty")
            esperar(lambda: js("const s=getComputedStyle(document.querySelector('#configuracoes')); return s.opacity === '1' && s.transform === 'none'"))
            assert js("return document.querySelector('#abrir-configuracoes').getAttribute('aria-expanded')") == "true"
            esperar(lambda: js("return !document.querySelector('#salvar-configuracoes').disabled"))
            # A resposta não desloca o foco que o usuário escolheu.
            assert js("return document.activeElement === document.querySelector('#configuracoes .fechar-painel')")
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
            esperar(lambda: js("return window.chamadas >= 2"), timeout=1.5)
            # Seis larguras: sem rolagem horizontal; ícones do cabeçalho alinhados entre si.
            for largura in (1536, 1440, 1024, 768, 390, 320):
                cdp("Emulation.setDeviceMetricsOverride", {"width":largura,"height":1024,"deviceScaleFactor":1,"mobile":False})
                assert js("return document.documentElement.scrollWidth <= innerWidth + 1"), largura
                centros = js("return [...document.querySelectorAll('.utilitarios > button')].filter(b => b.checkVisibility()).map(b => { const r = b.getBoundingClientRect(); return r.top + r.height / 2; })")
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
            # "Não concluídos" mostra 20, dos mais recentes aos mais antigos, e cresce a pedido.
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

            # Seleção antiga não pode excluir itens durante a mudança de busca.
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'"))
            js("document.querySelector('.biblioteca-lista .item-marcar').click()")
            assert js("return document.querySelector('#selecao-contagem').textContent") == "1 selecionado"
            js("""window.fetchBibliotecaOriginal = window.fetch; window.buscasRetidas = [];
                window.fetch = (url, opcoes) => String(url).startsWith('/api/biblioteca?') && String(url).includes('busca=mp3')
                    ? new Promise(resolve => buscasRetidas.push(() => resolve(fetchBibliotecaOriginal(url, opcoes))))
                    : fetchBibliotecaOriginal(url, opcoes);
                const campo = document.querySelector('#buscar-biblioteca');
                campo.value = 'mp3'; campo.dispatchEvent(new Event('input'));""")
            assert js("return document.querySelector('#barra-selecao').inert && [...document.querySelectorAll('.biblioteca-lista')].every(l => l.inert)")
            esperar(lambda: js("return buscasRetidas.length === 1"))
            js("""const campo = document.querySelector('#buscar-biblioteca');
                campo.value = 'inexistente'; campo.dispatchEvent(new Event('input'));""")
            esperar(lambda: js("return document.querySelector('#biblioteca-status').textContent === 'Nenhum arquivo corresponde à busca.'"))
            js("buscasRetidas[0](); window.fetch = window.fetchBibliotecaOriginal")
            time.sleep(.3)
            assert js("return document.querySelector('#biblioteca-status').textContent") == "Nenhum arquivo corresponde à busca."
            js("""const campo = document.querySelector('#buscar-biblioteca');
                campo.value = ''; campo.dispatchEvent(new Event('input'));""")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'"))

            # Excluir uma mídia em reprodução exige confirmação; desfazer não encerra a sessão.
            js("document.querySelector('.biblioteca-lista .botao-tocar:not(:disabled)').click()")
            esperar(lambda: js("return !document.querySelector('#player').hidden && document.querySelector('#player-midia > *')?.readyState >= 1"))
            js("window.midiaEmUso = document.querySelector('#player-midia > *'); document.querySelector('.biblioteca-lista .item-marcar').click(); document.querySelector('#selecao-excluir').click()")
            esperar(lambda: js("return document.querySelector('#confirmar-exclusao-titulo')?.textContent === 'Excluir arquivo?'"))
            assert js("return document.querySelector('#confirmar-exclusao-titulo').closest('dialog').textContent.includes('reprodução deste arquivo será encerrada')")
            js("document.querySelector('#confirmar-exclusao-titulo').closest('dialog').querySelector('.botao-perigo').click()")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 1"))
            assert js("return document.querySelector('#player-midia > *') === midiaEmUso")
            js("document.querySelector('#aviso-desfazer-acao').click()")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2"))
            assert js("return document.querySelector('#player-midia > *') === midiaEmUso")
            js("document.querySelector('#player .fechar-dialogo').click()")

            # Excluir dois arquivos exige confirmação; desfazer mantém os dois no disco.
            arquivos_biblioteca = [r.tarefa.arquivo for r in repo.listar() if r.tarefa.estado is EstadoTarefa.CONCLUIDO]
            assert len(arquivos_biblioteca) == 2 and all(p.is_file() for p in arquivos_biblioteca)
            assert js("return document.querySelector('#selecao-todos').hidden")
            js("document.querySelectorAll('.biblioteca-lista .item-marcar').forEach(b => b.click())")
            assert js("return document.querySelector('#selecao-contagem').textContent") == "2 selecionados"
            js("document.querySelector('#selecao-excluir').click()")
            esperar(lambda: js("return document.querySelector('#confirmar-exclusao-titulo')?.textContent === 'Excluir 2 arquivos?'"))
            js("document.querySelector('#confirmar-exclusao-titulo').closest('dialog').querySelector('.botao-secundario').click()")
            assert js("return document.querySelectorAll('.biblioteca-lista > li').length") == 2
            js("document.querySelector('#selecao-excluir').click()")
            js("document.querySelector('#confirmar-exclusao-titulo').closest('dialog').querySelector('.botao-perigo').click()")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 0"))
            assert all(p.is_file() for p in arquivos_biblioteca)
            js("document.querySelector('#aviso-desfazer-acao').click()")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 2"))
            assert all(p.is_file() for p in arquivos_biblioteca)

            # Mudança externa: arquivo indisponível aparece em texto e não pode ser reproduzido.
            arquivos_biblioteca[0].unlink()
            # Avança somente o relógio da página: a revalidação periódica deve
            # detectar a alteração sem editar a busca ou mudar tarefas.
            js("window.agoraOriginal = Date.now; Date.now = () => agoraOriginal() + 16000")
            esperar(lambda: js("return [...document.querySelectorAll('.item-disponibilidade:not([hidden])')].some(e => e.textContent === 'Indisponível')"))
            assert js("return document.querySelector('#biblioteca-ausentes strong').textContent") == "Um arquivo não está mais na pasta de downloads"
            js("Date.now = window.agoraOriginal")
            assert js("return document.querySelector('.item-disponibilidade:not([hidden])').closest('li').querySelector('.botao-tocar').disabled")
            js("document.querySelector('#biblioteca-modo-grade').click()")
            esperar(lambda: js("return [...document.querySelectorAll('.biblioteca-lista')].every(l => l.dataset.modo === 'grade')"))
            cdp("Emulation.setDeviceMetricsOverride", {"width":320,"height":700,"deviceScaleFactor":1,"mobile":False})
            assert js("return document.documentElement.scrollWidth <= innerWidth + 1")
            # A exclusão efetivada só remove a mídia escolhida, após a janela de recuperação.
            js("document.querySelector('.biblioteca-lista .botao-tocar:not(:disabled)').click()")
            esperar(lambda: js("return document.querySelector('#player-midia > *')?.readyState >= 1"))
            js("window.midiaAExcluir = document.querySelector('#player-midia > *'); document.querySelector('.biblioteca-lista .botao-tocar:not(:disabled)').closest('li').querySelector('.item-marcar').click(); document.querySelector('#selecao-excluir').click()")
            esperar(lambda: js("return document.querySelector('#confirmar-exclusao-titulo')?.textContent === 'Excluir arquivo?'"))
            js("document.querySelector('#confirmar-exclusao-titulo').closest('dialog').querySelector('.botao-perigo').click()")
            esperar(lambda: js("return document.querySelectorAll('.biblioteca-lista > li').length === 1"))
            assert arquivos_biblioteca[1].is_file()
            assert js("return document.querySelector('#player-midia > *') === midiaAExcluir")
            esperar(lambda: not arquivos_biblioteca[1].exists(), timeout=12)
            assert js("return document.querySelector('#player').hidden && midiaAExcluir.paused && !midiaAExcluir.hasAttribute('src')")
            assert len([r for r in repo.listar() if r.tarefa.estado is EstadoTarefa.CONCLUIDO]) == 1
            assert js("return window.violacoesCsp") == []
