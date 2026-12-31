"""Playlist pela interface real: escolha, seleção, confirmação, fila agrupada e biblioteca.

Usa Chromium headless (MEDIAFLOW_BROWSER), o servidor e o supervisor reais,
workers em subprocesso com FFmpeg real e mídia sintética servida em
127.0.0.1. Só a consulta ao YouTube é simulada.
"""

import json
import subprocess
import sys
from unittest.mock import patch
from urllib.request import Request, urlopen

from conftest import AUTORIZACAO, TOKEN
from navegador import servidor_e_navegador
from test_navegador import LIBERAR_ORIGEM_LOCAL

from mediaflow.app import criar_app
from mediaflow.services.execucao.supervisor import SupervisorDownloads

LISTA = "PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"
URL_MISTA = f"https://www.youtube.com/watch?v=aaaaaaaaaa1&list={LISTA}"
URL_AVULSA = "https://www.youtube.com/watch?v=fffffffffff"

# Worker de teste: a mídia vem da origem local. "bbbbbbbbbb2" falha na
# primeira tentativa; "ddddddddddd" demora para permitir o cancelamento.
SCRIPT = LIBERAR_ORIGEM_LOCAL + """
import json, os, sys, time
from pathlib import Path
from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadError
from mediaflow.services.execucao import worker
from mediaflow.services.motor import download
formatos = json.loads(sys.argv.pop(1))
marcas = Path(sys.argv.pop(1))
video = sys.argv[2].split("v=")[1][:11]
if video == "ddddddddddd":
    time.sleep(60)
class MotorLocal(YoutubeDL):
    def extract_info(self, url, download=True, **kwargs):
        marca = marcas / video
        if video == "bbbbbbbbbb2" and not marca.exists():
            marca.touch()
            raise DownloadError("ERROR: falha simulada")
        return self.process_ie_result({
            "_type": "video", "id": video, "title": video, "duration": 1,
            "extractor": "youtube", "extractor_key": "Youtube",
            "webpage_url": url, "original_url": url, "formats": formatos,
        }, download=download)
download.YoutubeDL = MotorLocal
raise SystemExit(worker.main())
"""


def item(posicao, video, titulo, disponivel=True):
    return {"posicao": posicao, "id": video, "url": f"https://www.youtube.com/watch?v={video}", "titulo": titulo,
            "duracao": 60, "autor": None, "miniatura": None, "disponivel": disponivel}


PLAYLIST = {
    "tipo": "playlist", "origem": "youtube", "id": LISTA,
    "url": f"https://www.youtube.com/playlist?list={LISTA}", "titulo": "Curso de teste",
    "autor": "Canal sintético", "miniatura": None, "total": 6, "parcial": False,
    "itens": [
        item(1, "aaaaaaaaaa1", "Aula 1"), item(2, "bbbbbbbbbb2", "Aula 2"), item(3, "ccccccccccc", "Aula 3"),
        item(4, "ddddddddddd", "Aula 4"), item(5, "eeeeeeeeeee", "[Private video]", disponivel=False),
        item(6, "aaaaaaaaaa1", "Aula 1"),
    ],
}

VIDEO = {
    "tipo": "midia", "origem": "youtube", "id": "fffffffffff", "titulo": "Vídeo avulso", "autor": "Canal",
    "duracao": 1, "miniatura": None, "url": URL_AVULSA, "plataforma": "YouTube", "data_publicacao": None,
    "visualizacoes": None, "largura": 320, "altura": 240,
    "formatos": [{"id": "mp4-240", "formato": "mp4", "tipo": "video_audio", "largura": 320, "altura": 240,
                  "fps": 15.0, "bitrate_audio_kbps": None, "tamanho_estimado_bytes": 45000}],
}


def consulta(url, origem=None, modo=None, **_):
    if url == URL_MISTA and modo is None:
        return {"tipo": "escolha", "origem": "youtube", "url_video": "https://www.youtube.com/watch?v=aaaaaaaaaa1",
                "url_playlist": PLAYLIST["url"]}
    if modo == "playlist" or "list=" in url:
        return PLAYLIST
    return VIDEO


AJUDANTES = """
window.grupo = () => document.querySelector('#fila-lista-playlists > li.grupo-fila');
window.resumo = () => grupo()?.querySelector('.grupo-resumo')?.textContent ?? '';
window.acaoGrupo = texto => [...grupo().querySelectorAll('.grupo-acoes button')].find(b => b.textContent === texto);
window.caixas = () => [...document.querySelectorAll('#playlist-itens input[type=checkbox]')];
window.selecao = () => document.querySelector('#playlist-selecao').textContent;
window.dialogo = () => document.querySelector('dialog.painel-dialogo[open]');
window.botaoDialogo = texto => [...dialogo().querySelectorAll('button')].find(b => b.textContent === texto);
window.linhas = () => Object.fromEntries([...dialogo().querySelectorAll('dt')].map(dt => [dt.textContent, dt.nextElementSibling.textContent]));
"""


def api(base, caminho):
    with urlopen(Request(base + caminho, headers=AUTORIZACAO), timeout=5) as r:
        return json.load(r)


def consultar_playlist(p, base):
    p.js("""const campo = document.querySelector('#url-media');
        campo.value = arguments[0]; campo.dispatchEvent(new Event('input'));
        document.querySelector('#consultar-media').click();""", URL_MISTA)
    # Link com vídeo e playlist: nada é consultado sem a escolha.
    p.esperar("return !document.querySelector('#escolha-playlist').hidden")
    p.js("document.querySelector('#escolher-playlist').click()")
    p.esperar("return !document.querySelector('#resultado-playlist').hidden && caixas().length === 6")


def test_playlist_pela_interface(origem, tmp_path, monkeypatch):
    marcas = tmp_path / "marcas"
    marcas.mkdir()

    class SupervisorLocal(SupervisorDownloads):
        def _comando(self, registro, pasta, escrita):
            base = super()._comando(registro, pasta, escrita)
            return [sys.executable, "-c", SCRIPT, json.dumps(origem["separado"]), str(marcas), *base[3:]]

    app = criar_app(tmp_path / "dados", fabrica=SupervisorLocal, token=TOKEN)
    with patch("mediaflow.api.rotas.midia.extrair_metadados", side_effect=consulta), \
            servidor_e_navegador(app, tmp_path) as (p, base):
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        p.esperar("return document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'")
        p.js(AJUDANTES)

        # Seleção
        consultar_playlist(p, base)
        assert p.js("return document.querySelector('#playlist-titulo').textContent") == "Curso de teste"
        # Padrão: todos os disponíveis, uma vez cada. Indisponível e repetido ficam desmarcados.
        assert p.js("return caixas().map(c => c.checked)") == [True, True, True, True, False, False]
        assert p.js("return caixas()[4].disabled")
        assert p.js("return document.querySelector('#playlist-todos').checked")
        p.js("document.querySelector('#playlist-todos').click()")
        assert p.js("return caixas().some(c => c.checked)") is False
        assert p.js("return document.querySelector('#playlist-adicionar').disabled")
        p.js("document.querySelector('#playlist-todos').click()")
        assert p.js("return caixas().filter(c => c.checked).length") == 4
        # Seleção parcial: sem a Aula 4. A caixa geral fica no estado intermediário.
        p.js("caixas()[3].click()")
        assert p.js("return [document.querySelector('#playlist-todos').indeterminate, caixas().filter(c => c.checked).length]") == [True, 3]
        p.js("const s = document.querySelector('#playlist-qualidade'); s.value = 'mp4-ate-360'; s.dispatchEvent(new Event('change'))")
        assert "3" in p.js("return selecao()")

        # Confirmação
        p.js("document.querySelector('#playlist-adicionar').click()")
        p.esperar("return !!dialogo()")
        linhas = p.js("return linhas()")
        assert (linhas["Selecionados"], linhas["Indisponíveis"], linhas["Vídeos na playlist"]) == ("3", "1", "6")
        assert linhas["Formato"] == "MP4, melhor qualidade até 360p"
        assert p.js("return !dialogo().querySelector('input[type=checkbox]')")  # nenhum já baixado
        p.js("botaoDialogo('Adicionar à fila').click()")
        # Enfileirada: consulta limpa após o sucesso.
        p.esperar("return document.querySelector('#status-media').textContent === '3 vídeos adicionados à fila.'")
        assert p.js("return document.querySelector('#url-media').value === '' && document.querySelector('#resultado-playlist').hidden")

        # Fila agrupada e repetição de falhas
        p.esperar("return !!grupo()")
        assert p.js("return grupo().querySelector('.grupo-titulo').textContent") == "Curso de teste"
        p.esperar("return resumo() === '2 de 3 concluídos · 1 com falha'", timeout=60)
        grupo_id = api(base, "/api/fila/secoes")["grupos"][0]["id"]
        itens = api(base, f"/api/grupos/{grupo_id}")["itens"]
        assert [(i["posicao"], i["estado"]) for i in itens] == [(1, "concluido"), (2, "falhou"), (3, "concluido")]
        # Começam na ordem da playlist, duas por vez: a terceira espera uma das primeiras.
        assert itens[0]["iniciado_em"] <= itens[1]["iniciado_em"] <= itens[2]["iniciado_em"]
        assert min(itens[0]["finalizado_em"], itens[1]["finalizado_em"]) <= itens[2]["iniciado_em"]
        assert p.js("return [grupo().querySelector('progress').value, grupo().querySelector('progress').max]") == [2, 3]
        # Recolhida por padrão; aberta, mostra só o que falta ou falhou (os concluídos estão na biblioteca).
        assert p.js("return grupo().querySelector('.grupo-alternar').getAttribute('aria-expanded')") == "false"
        assert p.js("return document.querySelectorAll('#fila-lista-playlists > li.item-grupo').length") == 0
        p.js("grupo().querySelector('.grupo-alternar').click()")
        p.esperar("return document.querySelectorAll('#fila-lista-playlists > li.item-grupo').length === 1")
        p.js("grupo().querySelector('.grupo-alternar').click()")
        p.esperar("return document.querySelectorAll('#fila-lista-playlists > li.item-grupo').length === 0")
        # Segura a resposta enquanto o polling continua: os botões do grupo
        # não podem ser reabilitados, nem enviar uma segunda operação.
        p.js(r"""window.fetchOriginal = window.fetch; window.repeticoesGrupo = 0;
            window.fetch = (url, opcoes) => {
                if (String(url).match(/^\/api\/grupos\/[^/]+\/repetir$/)) {
                    window.repeticoesGrupo++;
                    return new Promise(resolve => {
                        window.liberarRepeticao = () => resolve(fetchOriginal(url, opcoes));
                    });
                }
                return fetchOriginal(url, opcoes);
            };""")
        p.js("acaoGrupo('Repetir itens').click()")
        p.esperar("return window.repeticoesGrupo === 1 && !!window.liberarRepeticao")
        # Expansão provoca uma atualização da fila durante a operação.
        p.js("grupo().querySelector('.grupo-alternar').click()")
        p.esperar("return grupo().querySelector('.grupo-alternar').getAttribute('aria-expanded') === 'true'")
        assert p.js("return acaoGrupo('Repetir itens').disabled")
        p.js("acaoGrupo('Repetir itens').click()")
        assert p.js("return window.repeticoesGrupo") == 1
        p.js("window.liberarRepeticao(); window.fetch = window.fetchOriginal")
        p.esperar("return resumo() === '3 de 3 concluídos'", timeout=60)
        itens = api(base, f"/api/grupos/{grupo_id}")["itens"]
        assert [i["posicao"] for i in itens] == [1, 2, 3]
        # Política "até 360p": a origem só tem 240p, que é o produzido.
        assert {i["formato_id"] for i in itens} == {"mp4-ate-360"} and {i["formato_efetivo"] for i in itens} == {"mp4-240"}
        for tarefa in itens:
            arquivo = tmp_path / f"{tarefa['posicao']}.mp4"
            with urlopen(Request(base + f"/api/downloads/{tarefa['id']}/arquivo", headers=AUTORIZACAO), timeout=5) as r:
                arquivo.write_bytes(r.read())
            subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-i", str(arquivo), "-f", "null", "-"], check=True, timeout=20)

        # Playlist concluída: sai da fila com o último item.
        p.esperar("return !grupo()", timeout=20)

        # Biblioteca, filtro por origem e player
        # Origem num seletor (uma biblioteca só; a origem é propriedade de cada mídia).
        # Só aparecem as plataformas que têm arquivo.
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length === 3 && document.querySelectorAll('#biblioteca-lista-grupos > li').length === 1")
        assert p.js("return [...document.querySelector('#biblioteca-origem').options].map(o => o.text)") == ["Todas as plataformas", "YouTube"]
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return !document.querySelector('#biblioteca-voltar').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false' && document.querySelectorAll('.biblioteca-lista > li').length === 3")
        p.js("document.querySelector('.biblioteca-lista .botao-tocar').click()")
        p.esperar("const m = document.querySelector('#player-midia > *'); return !document.querySelector('#player').hidden && m && m.readyState >= 1")
        p.js("document.querySelector('#player .fechar-dialogo').click()")

        # Duplicatas, cancelamento coletivo e tarefa independente
        consultar_playlist(p, base)
        p.js("const s = document.querySelector('#playlist-qualidade'); s.value = 'mp4-ate-360'; s.dispatchEvent(new Event('change'))")
        # O que a biblioteca já tem neste formato vem desmarcado e com aviso; dá para marcar de novo.
        p.esperar("return document.querySelectorAll('.playlist-item[data-ja-tem]').length >= 3 && caixas().filter(c => c.checked).length === 1")
        assert p.js("return document.querySelector('#playlist-escala [value=mp4-ate-360]').checked")
        p.js("document.querySelector('#playlist-todos').click()")
        assert p.js("return caixas().filter(c => c.checked).length") == 4
        p.js("document.querySelector('#playlist-adicionar').click()")
        p.esperar("return !!dialogo()")
        assert "3 vídeos já estão na biblioteca neste formato" in p.js("return dialogo().textContent")
        p.js("botaoDialogo('Voltar').click()")
        # Falha da pré-consulta: informar que a verificação não foi concluída.
        p.js("""window.fetchOriginal = window.fetch;
            window.fetch = (url, opcoes) => url === '/api/playlists/existentes'
                ? Promise.reject(new Error('offline sintético')) : fetchOriginal(url, opcoes);
            document.querySelector('#playlist-adicionar').click();""")
        p.esperar("return !!dialogo()")
        assert "Não foi possível verificar os arquivos existentes" in p.js("return dialogo().textContent")
        p.js("window.fetch = window.fetchOriginal; botaoDialogo('Adicionar à fila').click()")
        p.esperar("return document.querySelector('#status-media').textContent === "
                  "'1 vídeo adicionado à fila. 3 já baixados foram pulados.'")
        grupos = api(base, "/api/fila/secoes")["grupos"]
        novo = next(g["id"] for g in grupos if g["id"] != grupo_id)
        lenta = api(base, f"/api/grupos/{novo}")["itens"][0]
        assert lenta["posicao"] == 4
        esperar_estado = "return arguments[0] && fetch('/api/downloads/' + arguments[0]).then(r => r.json()).then(t => t.estado === arguments[1])"
        p.esperar(esperar_estado, lenta["id"], "preparando", timeout=30)

        # Um vídeo avulso entra na fila depois da playlist e baixa ao lado dela.
        p.js("""const campo = document.querySelector('#url-media');
            campo.value = arguments[0]; campo.dispatchEvent(new Event('input'));
            document.querySelector('#consultar-media').click();""", URL_AVULSA)
        p.esperar("return !document.querySelector('#resultado-media').hidden && !document.querySelector('#adicionar-fila').disabled")
        p.js("document.querySelector('#adicionar-fila').click()")
        avulsa = p.esperar("return fetch('/api/fila').then(r => r.json()).then(f => f.itens.find(t => !t.grupo_id)?.id)")

        # Uma falha no polling conserva os registros anteriores, mas impede
        # operações baseadas em estados desatualizados.
        p.js("""window.fetchOriginal = window.fetch;
            window.fetch = (url, opcoes) => String(url).startsWith('/api/fila/secoes?')
                ? Promise.reject(new Error('offline sintético')) : fetchOriginal(url, opcoes);""")
        p.esperar("return document.querySelector('#fila-status').hasAttribute('data-desatualizada')")
        assert p.js("return !!grupo() && [...grupo().querySelectorAll('.grupo-acoes button')].every(b => b.disabled)")
        p.js("window.fetch = window.fetchOriginal")
        p.esperar("return !document.querySelector('#fila-status').hasAttribute('data-desatualizada')")
        # Cancelar a playlist com o item em andamento: a tarefa avulsa não é afetada.
        p.js("[...document.querySelectorAll('#fila-lista-playlists > li.grupo-fila')].at(-1).querySelector('.grupo-acoes button').click()")
        p.esperar(esperar_estado, lenta["id"], "cancelado", timeout=30)
        p.esperar(esperar_estado, avulsa, "concluido", timeout=60)
        assert api(base, f"/api/grupos/{novo}")["grupo"]["contagem"] == {"cancelado": 1}
        assert api(base, f"/api/grupos/{grupo_id}")["grupo"]["contagem"] == {"concluido": 3}
        # Retirar a playlist cancelada sem tocar no grupo concluído.
        p.esperar("return [...document.querySelectorAll('[data-acao=remover-grupo-fila]')].some(b=>!b.hidden)")
        p.js("[...document.querySelectorAll('[data-acao=remover-grupo-fila]')].find(b=>!b.hidden).click()")
        p.esperar("return !!document.querySelector('#retirar-playlist-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('#fila-lista-playlists > li.grupo-fila').length === 0")
        assert api(base, f"/api/grupos/{novo}")["itens"] == []
        assert api(base, f"/api/downloads/{lenta['id']}")["arquivado"] is True
        assert api(base, f"/api/grupos/{grupo_id}")["grupo"]["contagem"] == {"concluido": 3}

        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length === 4")
        assert p.js("return document.querySelectorAll('#biblioteca-lista-grupos > li').length") == 1

        # A interface inteira rodou sem violar a política de conteúdo; o
        # vigia funciona (uma violação proposital é registrada).
        assert p.js("return window.violacoesCsp") == []
        p.js("document.body.setAttribute('style', 'color: red')")
        p.esperar("return window.violacoesCsp.length === 1")
