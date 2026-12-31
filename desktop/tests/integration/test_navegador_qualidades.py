"""VP9, AV1 e M4A pela interface real: escolha, aviso, preferência, fila, biblioteca e player."""

import json
import sys
from unittest.mock import patch

from conftest import TOKEN
from navegador import esperar, servidor_e_navegador
from test_navegador_playlist import AJUDANTES, PLAYLIST, SCRIPT, URL_AVULSA, VIDEO, api

from mediaflow.app import criar_app
from mediaflow.services.execucao.supervisor import SupervisorDownloads

URL_PLAYLIST = PLAYLIST["url"]


def opcao(formato_id, largura, altura, codec="h264"):
    return {**VIDEO["formatos"][0], "id": formato_id, "largura": largura, "altura": altura, "qualidade": min(largura, altura),
            "codec_video": codec, "compatibilidade": "ampla" if codec == "h264" else "restrita"}


AUDIO = {**VIDEO["formatos"][0], "tipo": "audio", "largura": None, "altura": None, "fps": None}
MIDIA = {**VIDEO, "duracao": 60, "formatos": [
    opcao("mp4-2160-vp9", 3840, 2160, "vp9"), opcao("mp4-1440-av1", 2560, 1440, "av1"), opcao("mp4-240", 320, 240),
    {**AUDIO, "id": "mp3-320", "formato": "mp3", "bitrate_audio_kbps": 320},
    {**AUDIO, "id": "m4a-original", "formato": "m4a", "bitrate_audio_kbps": None},
]}

LOCAIS = AJUDANTES + """
window.q = s => document.querySelector(s);
window.escolhido = () => q('input[name=formato-media]:checked')?.value;
window.escolher = id => q(`input[value="${id}"]`).click();
window.aviso = () => { const a = q('#formatos-compatibilidade'); return a.checkVisibility() ? a.textContent : ''; };
window.consultar = url => { const c = q('#url-media'); c.value = url; c.dispatchEvent(new Event('input')); q('#consultar-media').click(); };
"""


def test_qualidades_e_m4a_pela_interface(origem, tmp_path):
    marcas = tmp_path / "marcas"
    marcas.mkdir()

    class SupervisorLocal(SupervisorDownloads):
        def _comando(self, registro, pasta, escrita):
            base = super()._comando(registro, pasta, escrita)
            return [sys.executable, "-c", SCRIPT, json.dumps(origem["separado"]), str(marcas), *base[3:]]

    def consulta(url, origem=None, modo=None, **_):
        return PLAYLIST if "list=" in url else MIDIA

    app = criar_app(tmp_path / "dados", fabrica=SupervisorLocal, token=TOKEN)
    with patch("mediaflow.api.rotas.midia.extrair_metadados", side_effect=consulta), \
            servidor_e_navegador(app, tmp_path) as (p, base):
        def abrir():
            p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
            p.esperar("return document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'")
            p.js(LOCAIS)

        def consultar(url=URL_AVULSA):
            p.js("consultar(arguments[0])", url)

        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        # Padrão gravado pela 1.1.0: segue em H.264, sem VP9 por conta própria.
        p.js("localStorage.setItem('mediaflow.formatoPadrao', JSON.stringify({tipo: 'mp4', altura: 2160}))")
        abrir()
        consultar()
        p.esperar("return !q('#resultado-media').hidden && escolhido() === 'mp4-240'")
        assert p.js("return aviso()") == ""
        assert p.js("return [...document.querySelectorAll('.formato-codec')].map(e => e.textContent)") == ["AV1", "VP9"]

        p.js("escolher('mp4-2160-vp9')")
        assert p.js("return aviso()").startswith("Este vídeo vem em VP9.")
        assert p.js("return q('#formatos-selecao').textContent") == "Selecionado: MP4 2160p (Ultra HD) em VP9, menos compatível"
        assert p.js("return !q('#adicionar-fila').disabled")
        # Em tela estreita a coluna de resolução some; codec e aviso continuam à vista, sem rolagem lateral.
        for largura in (320, 1536):
            p.cdp("Emulation.setDeviceMetricsOverride", {"width": largura, "height": 900, "deviceScaleFactor": 1, "mobile": False})
            assert p.js("return q('.formato-codec').checkVisibility() && aviso() !== ''")
            assert p.js("return document.documentElement.scrollWidth <= innerWidth"), largura
            assert p.js("const t = q('#formatos-tabela'); return t.scrollWidth <= t.clientWidth"), largura

        # Salvar um VP9 muda o padrão para a maior qualidade, e a escolha sobrevive ao recarregar.
        p.js("q('#formato-padrao').click()")
        abrir()
        consultar()
        p.esperar("return escolhido() === 'mp4-2160-vp9'")
        assert p.js("return q('#formato-padrao').checked && aviso() !== ''")

        # M4A: teclado na aba, fila, biblioteca e player.
        p.js("q('#aba-video').focus(); q('#aba-video').dispatchEvent(new KeyboardEvent('keydown', {key: 'ArrowRight', bubbles: true}))")
        assert p.js("return document.activeElement.id") == "aba-audio"
        assert p.js("return [...document.querySelectorAll('input[name=formato-media]')].map(r => r.value)") == ["mp3-320", "m4a-original"]
        p.js("escolher('m4a-original')")
        assert p.js("return aviso()") == ""
        p.js("q('input[name=trecho-modo][value=trecho]').click()")
        assert "quadro-chave" not in p.js("return q('#trecho-nota').textContent")
        p.js("q('input[name=trecho-modo][value=inteiro]').click(); q('#adicionar-fila').click()")
        p.esperar("return q('#biblioteca').textContent.replaceAll('\\u00a0', ' ').includes('M4A áudio original')", timeout=40)
        item, = api(base, "/api/biblioteca?tipo=audio")["itens"]
        assert (item["formato_id"], item["nome_arquivo"]) == ("m4a-original", "Vídeo avulso.m4a")
        assert [f["id"] for f in api(base, "/api/biblioteca/reproducao")["itens"]] == [item["id"]]

        p.js("q('#biblioteca [aria-label=\"Reproduzir Vídeo avulso\"]').click()")
        p.esperar("const a = q('audio'); return a && !a.error && a.readyState > 0 && Math.abs(a.duration - 1) < .1")

        # Playlist: começa pelo padrão salvo (o VP9 de antes); cada opção explica o que muda.
        consultar(URL_PLAYLIST)
        p.esperar("return !q('#resultado-playlist').hidden")
        assert p.js("return [q('#playlist-qualidade').value, q('#playlist-escala :checked').value]") == ["mp4-max-2160"] * 2
        p.js("q('#playlist-escala [value=mp4-ate-1080]').click()")
        assert p.js("return q('#playlist-qualidade').value") == "mp4-ate-1080"
        assert "H.264" in p.js("return q('#playlist-nota').textContent")
        p.js("q('#playlist-video').focus(); q('#playlist-video').dispatchEvent(new KeyboardEvent('keydown', {key: 'ArrowRight', bubbles: true}))")
        assert p.js("return [document.activeElement.id, q('#playlist-audio').ariaSelected, q('#playlist-video').tabIndex]") == ["playlist-audio", "true", -1]
        p.js("q('#playlist-video').click()")
        p.js("const s = q('#playlist-qualidade'); s.value = 'mp4-max-2160'; s.dispatchEvent(new Event('change'))")
        assert "VP9 ou AV1" in p.js("return q('#playlist-nota').textContent")
        p.js("q('#playlist-audio').click()")
        assert p.js("return [q('#playlist-qualidade').checkVisibility(), q('#playlist-formato-audio').checkVisibility()]") == [False, True]
        p.js("q('#playlist-video').click(); q('#playlist-todos').click(); caixas()[0].click(); q('#playlist-adicionar').click()")
        p.esperar("return !!dialogo()")
        assert p.js("return linhas().Formato") == "MP4, maior qualidade até 2160p (pode vir em VP9 ou AV1)"
        p.js("botaoDialogo('Adicionar à fila').click()")
        baixado, = esperar(lambda: api(base, "/api/biblioteca?tipo=video")["itens"], timeout=40)
        assert (baixado["formato_id"], baixado["formato_efetivo"]) == ("mp4-max-2160", "mp4-240")
        assert p.js("return window.violacoesCsp") == []


def test_oito_qualidades_cabem_na_escala_sem_encostar(tmp_path):
    alturas = (144, 240, 360, 480, 720, 1080, 1440, 2160)
    midia = {**VIDEO, "duracao": 60, "formatos": [opcao(f"mp4-{a}", a * 16 // 9, a) for a in alturas]}
    app = criar_app(tmp_path / "dados", token=TOKEN)
    with patch("mediaflow.api.rotas.midia.extrair_metadados", side_effect=lambda *a, **_: midia), \
            servidor_e_navegador(app, tmp_path, largura=1280, altura=800) as (p, base):
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        p.js(LOCAIS)
        p.js("consultar(arguments[0])", URL_AVULSA)
        p.esperar("return !q('#resultado-media').hidden && document.querySelectorAll('.formato-qualidade').length === 8")
        p.js("""window.folgas = () => {
            const textos = [...document.querySelectorAll('.formato-qualidade')].map(e => {
                const r = document.createRange(); r.selectNodeContents(e); return r.getBoundingClientRect(); });
            return textos.slice(1).map((r, i) => r.left - textos[i].right); };""")
        for largura in (1280, 1000, 390):
            p.cdp("Emulation.setDeviceMetricsOverride", {"width": largura, "height": 800, "deviceScaleFactor": 1, "mobile": False})
            for escolhida in ("mp4-144", "mp4-1080", "mp4-2160"):
                p.js(f"escolher('{escolhida}')")
                assert min(p.js("return folgas()")) >= 4, (largura, escolhida, p.js("return folgas()"))
