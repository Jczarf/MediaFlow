"""Organização e reprodução por escopo, exercitadas no navegador real."""

from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir, playlist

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
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 1 && document.querySelectorAll('.biblioteca-lista > li').length === 2 && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        assert p.js("return [...document.querySelectorAll('.inicio-passos li')].every(e => e.getBoundingClientRect().height > 0)")
        p.js("document.querySelector('.biblioteca-lista .item-marcar').click(); document.querySelector('#selecao-agrupar').click()")
        p.js("document.querySelector(':popover-open [data-acao=criar]').click()")
        p.esperar("return !!document.querySelector('#organizar-biblioteca-titulo')")
        p.js("const d=document.querySelector('dialog[open]'); const i=d.querySelector('input'); i.value='Brega'; i.dispatchEvent(new Event('input')); d.querySelector('button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 2 && document.querySelectorAll('.biblioteca-lista > li').length === 1")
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
        p.esperar("return document.querySelector('#biblioteca-tocar-tudo').textContent.trim() === 'Reproduzir todos os áudios' && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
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
        assert p.js("return grupoPorNome('Vídeos').querySelector('.biblioteca-grupo-tocar').hidden")
        assert p.js("return grupoPorNome('Misto').textContent.includes('1 áudio · 1 vídeo')")
        p.js("grupoPorNome('Vídeos').querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Vídeos' && document.querySelectorAll('.biblioteca-lista > li').length===1")
        assert p.js("return document.querySelector('#biblioteca-tocar-grupo').hidden && !document.querySelector('#biblioteca-reproducao-dica').hidden")
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return !!grupoPorNome('Misto')")
        p.js("grupoPorNome('Misto').querySelector('.biblioteca-grupo-tocar').click()")
        p.esperar("return !!document.querySelector('#reproduzir-audios-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.readyState >= 1")
        assert p.js("return document.querySelector('#player-midia audio').getAttribute('src').includes(arguments[0])", a)
        assert p.js("return document.querySelector('#player-proxima').disabled")
        assert p.js("return window.violacoesCsp") == []
