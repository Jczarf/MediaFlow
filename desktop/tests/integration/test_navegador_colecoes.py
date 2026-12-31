"""Organização e reprodução por escopo, exercitadas no navegador real."""

from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir, playlist
from test_navegador_fluxos import clicar_em, teclar
from test_navegador_historico import abrir

from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload


def test_colecoes_pela_interface(origem, tmp_path):
    chromium()
    amostra = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=20", "-c:a", "libmp3lame", str(amostra))
    conteudo = amostra.read_bytes()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        a, arquivo_a = playlist(repo, tmp_path, conteudo=conteudo)
        b, arquivo_b = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path, conteudo)
        c, arquivo_c = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp3-320")), tmp_path, conteudo)
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 1 && document.querySelectorAll('.biblioteca-lista > li').length === 3 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        p.js("document.querySelector('.biblioteca-lista .item-marcar').click(); document.querySelector('#selecao-agrupar').click()")
        p.js("document.querySelector(':popover-open [data-acao=criar]').click()")
        p.esperar("return !!document.querySelector('#organizar-biblioteca-titulo')")
        p.js("const d=document.querySelector('dialog[open]'); const i=d.querySelector('input'); i.value='Brega'; i.dispatchEvent(new Event('input')); d.querySelector('button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 2 && document.querySelectorAll('.biblioteca-lista > li').length === 3")
        p.js("Array.from(document.querySelectorAll('[data-acao=abrir-grupo]')).find(b=>b.textContent.includes('Brega')).click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent === 'Brega' && document.querySelectorAll('.biblioteca-lista > li').length === 1 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        assert p.js("return !document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca-voltar').getAttribute('aria-label') === 'Voltar à biblioteca'")
        membro = p.js("return document.querySelector('.biblioteca-lista > li').dataset.id")
        assert membro in (b, c)
        p.js("document.querySelector('#biblioteca-tocar-grupo').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.getAttribute('src')?.includes(arguments[0]+'/arquivo?reproduzir=true&sessao=') && document.querySelector('#player-midia audio').readyState >= 1", membro)
        assert p.js("return document.querySelector('#player-proxima').disabled")
        p.js("document.querySelector('#player .fechar-dialogo').click(); document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 2 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        assert p.js("return document.querySelector('#biblioteca-caminho').hidden && document.activeElement.id === 'buscar-biblioteca'")
        # A reprodução contínua segue o recorte exibido: busca sem resultados não toca nada.
        p.js("const b=document.querySelector('#buscar-biblioteca'); b.value='nenhum resultado xyz'; b.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelector('#biblioteca-status').textContent.includes('Nenhum arquivo') && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        p.js("document.querySelector('#biblioteca-tocar-tudo').click()")
        p.esperar("return document.body.textContent.includes('Nenhum áudio disponível nesta busca')")
        assert p.js("return document.querySelector('#player').hidden")
        p.js("const b=document.querySelector('#buscar-biblioteca'); b.value=''; b.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelector('#biblioteca-tocar-tudo strong').textContent === 'Tocar tudo' && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        p.js("document.querySelector('#biblioteca-tocar-tudo').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.readyState >= 1")
        ids = []
        for i in range(3):
            ids.append(p.js("return document.querySelector('#player-midia audio').getAttribute('src').split('/').at(-2)"))
            if i != 2:
                assert not p.js("return document.querySelector('#player-proxima').disabled")
                p.js("document.querySelector('#player-proxima').click()")
        assert set(ids) == {a, b, c}
        assert p.js("return document.querySelector('#player-proxima').disabled")
        p.js("document.querySelector('#player .fechar-dialogo').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 2 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        p.js("Array.from(document.querySelectorAll('[data-acao=abrir-grupo]')).find(b=>b.textContent.includes('Brega')).click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent === 'Brega' && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        p.js("document.querySelector('#biblioteca-grupo-menu button').click(); document.querySelector(':popover-open [data-acao=adicionar]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-escolher-arquivos input').length === 2")
        p.js("document.querySelector('.biblioteca-escolher-arquivos input').click(); document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length === 2")
        p.js("document.querySelector('#biblioteca-grupo-menu button').click(); document.querySelector(':popover-open [data-acao=desagrupar]').click()")
        p.esperar("return document.querySelector('#organizar-biblioteca-titulo')?.textContent.includes('Desagrupar')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').hidden && document.querySelectorAll('.biblioteca-lista > li').length >= 2")
        p.esperar("return document.body.textContent.includes('Arquivos desagrupados')")
        assert not p.js("return document.body.textContent.includes('Não foi possível organizar a biblioteca')")
        assert all(f.read_bytes() == conteudo for f in (arquivo_a, arquivo_b, arquivo_c))
        assert p.js("return window.violacoesCsp") == []


def test_grupos_de_video_e_mistos(origem, tmp_path):
    chromium()
    amostra = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=20", "-c:a", "libmp3lame", str(amostra))
    conteudo = amostra.read_bytes()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        from uuid import UUID
        from mediaflow.repositories.biblioteca import RepositorioBiblioteca
        repo = app.state.runtime.repositorio
        org = RepositorioBiblioteca(repo)
        a, _ = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path, conteudo)
        v, _ = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp4-240")), tmp_path)
        v2, _ = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=cccccccccc3", "mp4-240")), tmp_path)
        org.organizar([UUID(a), UUID(v)], titulo="Misto")
        org.organizar([UUID(v2)], titulo="Vídeos")
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 2")
        p.js("window.grupoPorNome=n=>[...document.querySelectorAll('#biblioteca-lista-grupos > li')].find(e=>e.querySelector('strong').textContent===n)")
        assert p.js("return grupoPorNome('Vídeos').querySelector('.biblioteca-grupo-tocar').title") == "Assistir"
        assert p.js("return grupoPorNome('Misto').textContent.includes('1 áudio · 1 vídeo')")
        p.js("grupoPorNome('Vídeos').querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Vídeos' && document.querySelectorAll('.biblioteca-lista > li').length===1")
        # Só com vídeos, a coleção também toca inteira.
        assert p.js("return [document.querySelector('#biblioteca-tocar-grupo').innerText.trim(), document.querySelector('#biblioteca-reproducao-dica').hidden]") == ["Tocar coleção", True]
        # O alto da coleção diz o que ela é, e a lista abre numerada.
        assert p.js("return [document.querySelector('#biblioteca-grupo-tipo').textContent, document.querySelector('#biblioteca-grupo-resumo > span').textContent, document.querySelector('#biblioteca-lista .item-numero').textContent, document.querySelector('#biblioteca-lista').dataset.modo]") == ["Coleção de vídeos", "1 vídeo", "01", "lista"]
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return !!grupoPorNome('Misto')")
        p.js("grupoPorNome('Misto').querySelector('.biblioteca-grupo-tocar').click()")
        p.esperar("return !!document.querySelector('#reproduzir-audios-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.readyState >= 1")
        assert p.js("return document.querySelector('#player-midia audio').getAttribute('src').includes(arguments[0])", a)
        assert p.js("return document.querySelector('#player-proxima').disabled")
        assert p.js("return window.violacoesCsp") == []


def test_escolher_arquivos_numa_biblioteca_grande(tmp_path):
    """Filtros, seleção de tudo e do trecho, e a lista que só desenha o que se vê."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1500, altura=1000) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(230):
            url = f"https://www.youtube.com/watch?v=abcdefg{n:04}" if n % 2 else f"https://www.tiktok.com/@canal/video/7{n:018}"
            concluir(repo, repo.criar(TarefaDownload.criar(url, "mp4-1080" if n % 10 == 0 else "mp3-320"), titulo=f"Banda - Faixa {n:03}", duracao=60), tmp_path)
        abrir(p, base)
        caixas = "return [...document.querySelectorAll('.biblioteca-escolher-arquivos input')]"
        topo = "return [document.querySelector('.escolha-topo label').textContent, document.querySelector('.escolha-topo button').textContent]"
        p.js("document.querySelector('.nova-colecao').click()")
        p.esperar("return !!document.querySelector('dialog[open] input')")
        p.js("const i = document.querySelector('dialog[open] input'); i.value = 'Muitas'; i.dispatchEvent(new Event('input')); document.querySelector('dialog[open] [type=submit]').click()")
        p.esperar(caixas + ".length > 5")
        assert p.js(topo)[0] == "Selecionar os 230 arquivos"
        assert p.js("return document.querySelector('dialog[open] [type=submit]').disabled")
        assert p.js(caixas + ".length") < 25
        # Longe do começo, a página que falta é buscada na hora.
        p.js("document.querySelector('.biblioteca-escolher-arquivos').scrollTop = 1e6")
        p.esperar("return [...document.querySelectorAll('.biblioteca-escolher-arquivos strong')].at(-1)?.textContent.includes('Banda')")
        p.js("document.querySelector('.biblioteca-escolher-arquivos').scrollTop = 0")

        # Com Shift, tudo o que está entre os dois cliques.
        p.js(caixas + "[1].click()")
        p.js(caixas + "[5].dispatchEvent(new MouseEvent('click', {bubbles: true, cancelable: true, shiftKey: true}))")
        p.esperar(topo + "[1] === 'Ver os 5 selecionados'")
        # A seleção atravessa os filtros; Enter na busca não cria a coleção.
        clicar_em(p, ".escolha-alto [data-tipo=video]")
        p.esperar(topo + "[0] === 'Selecionar os 23 arquivos'")
        p.js("document.querySelector('.escolha-topo input').click()")
        p.esperar(topo + "[1] === 'Ver os 28 selecionados'")
        p.js("const s = document.querySelector('.escolha-filtros [aria-label=Plataforma]'); s.value = 'youtube'; s.dispatchEvent(new Event('change'))")
        p.esperar("return document.querySelector('.escolha-estado').textContent === 'Nenhum arquivo com esses filtros.'")
        clicar_em(p, ".escolha-alto [data-tipo='']")
        p.esperar(topo + "[0] === 'Selecionar os 115 arquivos'")
        clicar_em(p, "dialog[open] input[type=search]")
        p.js("document.activeElement.value = 'Faixa 003'; document.activeElement.dispatchEvent(new Event('input'))")
        teclar(p, "Enter", 13, "\r")
        p.esperar(topo + "[0] === 'Selecionar o arquivo'")
        assert p.js("return !!document.querySelector('dialog[open]')")

        # Só os escolhidos: desmarcar um ali o deixa à vista, e a conta diminui.
        clicar_em(p, ".escolha-topo button")
        p.esperar(topo + "[0] === 'Selecionar os 28 arquivos'")
        p.js(caixas + "[0].click()")
        clicar_em(p, ".escolha-topo button")
        p.esperar(topo + "[1] === 'Ver os 27 selecionados'")
        p.js("document.querySelector('dialog[open] [type=submit]').click()")
        p.esperar("return !document.querySelector('dialog[open]') && document.querySelectorAll('#biblioteca-lista-grupos > li').length === 1")
        audios, videos = p.js("return document.querySelector('.biblioteca-grupo-texto .texto-auxiliar').textContent.match(/\\d+/g).slice(0, 2).map(Number)")
        assert audios + videos == 27
        assert p.js("return window.errosExecucao") == []
