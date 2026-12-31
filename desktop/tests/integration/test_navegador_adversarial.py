"""Falhas induzidas e ações acidentais, sobre dados descartáveis."""
import pytest
from uuid import UUID

from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca


def abrir(p, base):
    p.cdp("Page.addScriptToEvaluateOnNewDocument", {"source": """
        window.errosExecucao=[];
        addEventListener('error', e=>{if(e instanceof ErrorEvent) errosExecucao.push(e.message)});
        addEventListener('unhandledrejection', e=>errosExecucao.push(String(e.reason)));
    """})
    p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
    p.esperar("return document.querySelector('#termos')?.open")
    p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
    p.esperar("return document.querySelector('#sobre')?.open")
    p.js("document.querySelector('#ocultar-sobre').click(); document.querySelector('#continuar-sobre').click()")
    p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")


def test_falha_de_biblioteca_vazia_e_resposta_truncada(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        abrir(p, base)
        p.esperar("return document.querySelector('#biblioteca').hasAttribute('data-vazia')")
        # Vazia, a folha tem a arrumação de sempre: as vistas, a busca e as três partes, uma por vista.
        partes = "return [...document.querySelectorAll('.inicio-parte')].filter(x => x.offsetHeight).map(x => x.querySelector('h3').textContent)"
        assert p.js(partes) == ["Coleções e playlists", "Áudios", "Vídeos"]
        assert p.js("return ['#biblioteca-tipos', '.campo-busca'].every(s => document.querySelector(s).checkVisibility({visibilityProperty: true}))")
        p.esperar("return [...document.querySelectorAll('.inicio img')].every(i => i.complete && i.naturalWidth > 0)")
        for vista, titulo in (("colecoes", "Coleções e playlists"), ("audio", "Áudios"), ("video", "Vídeos")):
            p.js("document.querySelector(`#biblioteca-tipos [data-tipo='${arguments[0]}']`).click()", vista)
            p.esperar(f"return document.querySelector('#biblioteca').dataset.vista === '{vista}' && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
            assert p.js(partes) == [titulo]
        p.js('document.querySelector("#biblioteca-tipos [data-tipo=\'\']").click()')
        p.esperar("return document.querySelector('#biblioteca').dataset.vista === 'todos' && document.querySelector('#biblioteca').getAttribute('aria-busy') === 'false'")
        p.js("""window.fetchOriginal=window.fetch;
            window.fetch=(url,opcoes)=>String(url).startsWith('/api/biblioteca')
                ? Promise.resolve(new Response('{', {status:200,headers:{'Content-Type':'application/json'}}))
                : fetchOriginal(url,opcoes);
            window.dispararBusca=()=>document.querySelector('#buscar-biblioteca').dispatchEvent(new Event('input'));
            dispararBusca();""")
        p.esperar("return document.querySelector('#biblioteca-status').textContent.includes('desatualizada')")
        assert p.js("return document.querySelector('#biblioteca-status').getBoundingClientRect().height>10"), "erro oculto pelo estado vazio"
        assert p.js("return document.querySelector('#biblioteca-status').textContent.includes('Resposta inválida do servidor')")
        p.js("window.fetch=fetchOriginal; document.querySelector('#biblioteca-recarregar').click()")
        p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-recarregar').hidden")
        assert p.js("return window.errosExecucao") == []


def test_cada_parte_troca_os_cartoes_pelos_arquivos(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    partes = """return ['inicio-colecoes', 'inicio-audio', 'inicio-video', 'biblioteca-grupos', 'biblioteca-secao-audio', 'biblioteca-secao-video']
        .filter(id => document.getElementById(id).offsetHeight).join(' ')"""
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio

        def baixar(formato, n):
            return concluir(repo, repo.criar(TarefaDownload.criar(f"https://www.youtube.com/watch?v=abcdefgh{n:03d}", formato)), tmp_path, b"x" * 32)[0]

        def recarregar():
            p.js("document.querySelector('#buscar-biblioteca').dispatchEvent(new Event('input'))")

        abrir(p, base)
        p.esperar("return document.querySelector('#biblioteca').hasAttribute('data-vazia')")
        assert p.js("return ['inicio-restaurar', 'inicio-procurar', 'inicio-nova-colecao'].map(id => document.getElementById(id).hidden)") == [False, False, True]
        primeiro = baixar("mp4-720", 0)
        recarregar()
        p.esperar(f"return (() => {{ {partes} }})() === 'inicio-colecoes inicio-audio biblioteca-secao-video'")
        assert p.js("return ['inicio-restaurar', 'inicio-procurar', 'inicio-nova-colecao'].map(id => document.getElementById(id).hidden)") == [True, True, False]
        baixar("mp3-320", 1)
        recarregar()
        p.esperar(f"return (() => {{ {partes} }})() === 'inicio-colecoes biblioteca-secao-audio biblioteca-secao-video'")
        RepositorioBiblioteca(repo).organizar([UUID(primeiro)], titulo="Grupo A")
        recarregar()
        p.esperar(f"return (() => {{ {partes} }})() === 'biblioteca-grupos biblioteca-secao-audio biblioteca-secao-video'")
        assert p.js("return window.errosExecucao") == []


def test_com_dez_arquivos_os_cartoes_saem_de_todos(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(10):
            concluir(repo, repo.criar(TarefaDownload.criar(f"https://www.youtube.com/watch?v=abcdefgh{n:03d}", "mp4-720")), tmp_path, b"x" * 32)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca .biblioteca-lista .item').length === 10")
        visiveis = "return [...document.querySelectorAll('.inicio-parte')].filter(x => x.offsetHeight).map(x => x.id)"
        assert p.js(visiveis) == []
        # Na vista de um tipo que ainda não tem nada, eles continuam explicando.
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelector('#inicio-audio').offsetHeight > 0")
        assert p.js(visiveis) == ["inicio-audio"]


def test_reproducao_atrasada_ao_sair_de_grupo(origem, tmp_path):
    chromium()
    audio = tmp_path / "sintetico.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=3", "-c:a", "libmp3lame", str(audio))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        id_, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path, audio.read_bytes())
        RepositorioBiblioteca(repo).organizar([UUID(id_)], titulo="Grupo A")
        abrir(p, base)
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return document.querySelector('.biblioteca-lista > li') && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("""window.fetchOriginal=window.fetch;
            window.fetch=async (url,opcoes)=>{
                const resposta=await fetchOriginal(url,opcoes);
                if(String(url).startsWith('/api/biblioteca/reproducao?'))
                    await new Promise(r=>window.soltar=r);
                return resposta;
            };
            document.querySelector('#biblioteca-tocar-grupo').click();""")
        p.esperar("return typeof window.soltar==='function'")
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("soltar(); window.fetch=fetchOriginal")
        p.js("return new Promise(r=>setTimeout(r,400))")
        assert p.js("return document.querySelector('#player').hidden"), "grupo abandonado iniciou reprodução tardia"
        assert arquivo.is_file()
        assert p.js("return window.errosExecucao") == []


def test_exclusao_acidental_recarregar_e_esc(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        a, arq_a = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)
        b, arq_b = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp3-320")), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===2")
        p.js("document.querySelector('.biblioteca-lista .item-marcar').click(); document.querySelector('#selecao-excluir').click()")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.cdp("Input.dispatchKeyEvent", {"type":"rawKeyDown","key":"Escape","code":"Escape","windowsVirtualKeyCode":27})
        p.cdp("Input.dispatchKeyEvent", {"type":"keyUp","key":"Escape","code":"Escape","windowsVirtualKeyCode":27})
        p.esperar("return !document.querySelector('#confirmar-exclusao-titulo')")
        assert arq_a.is_file() and arq_b.is_file()
        p.js("document.querySelector('#selecao-excluir').click()")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===1")
        p.cdp("Page.reload")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===2 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert arq_a.is_file() and arq_b.is_file()
        assert p.js("return window.errosExecucao") == []


def test_exclusao_pendente_com_arquivo_movido_por_outra_sessao(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        a, arq_a = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)
        b, arq_b = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp3-320")), tmp_path)
        org = RepositorioBiblioteca(repo)
        g = org.organizar([UUID(a),UUID(b)], titulo="Original")
        abrir(p, base)
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===2 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("document.querySelector('#biblioteca-lista li[data-id='+CSS.escape(arguments[0])+'] .item-marcar').click()", a)
        p.js("document.querySelector('#selecao-excluir').click()")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===1")
        # A outra sessão reorganiza o arquivo antes de expirar o prazo de desfazer.
        destino = org.organizar([UUID(a)], titulo="Novo destino")
        p.esperar("return document.body.textContent.includes('A seleção mudou durante a exclusão')", timeout=20)
        assert arq_a.is_file() and arq_b.is_file()
        assert repo.paginar(grupo_biblioteca=destino, limite=10).total == 1
        assert repo.paginar(grupo_biblioteca=g, limite=10).total == 1
        assert p.js("return window.errosExecucao") == []


@pytest.mark.parametrize("semente", [20261205, 1729, 94103])
def test_sequencia_imprevisivel_de_interacoes(origem, tmp_path, semente):
    """Sequência pseudoaleatória reproduzível de ações não destrutivas."""
    import random
    chromium()
    rng = random.Random(semente)
    audio = tmp_path / "sintetico.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=12", "-c:a", "libmp3lame", str(audio))
    conteudo = audio.read_bytes()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1280, altura=720) as (p, base):
        repo = app.state.runtime.repositorio
        registros = [concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path, conteudo) for _ in range(6)]
        org = RepositorioBiblioteca(repo)
        org.organizar([UUID(i) for i, _ in registros[:2]], titulo="Áudio & <nome> 🎵")
        org.organizar([UUID(i) for i, _ in registros[2:4]], titulo="Grupo " + "X"*110)
        abrir(p, base)
        p.cdp("Emulation.setEmulatedMedia", {"features":[{"name":"prefers-reduced-motion","value":"reduce"}]})
        acoes = [
            "#biblioteca-modo-lista", "#biblioteca-modo-grade",
            "#biblioteca-voltar", "[data-acao=abrir-grupo]",
            "#biblioteca-tocar-tudo", "#biblioteca-tocar-grupo",
            ".biblioteca-lista .botao-tocar", ".biblioteca-lista .item-marcar",
            "#selecao-fechar", "#player-minimizar", "#player-alternar",
            "#player-anterior", "#player-proxima", "#player .fechar-dialogo",
            "#biblioteca-tipos [data-tipo=audio]", "#biblioteca-tipos [data-tipo='']",
            "#biblioteca-tipos [data-tipo=video]",
        ]
        executadas = 0
        for etapa in range(144):
            if etapa % 12 == 0:
                largura, altura = rng.choice([(1440,900),(1024,768),(390,844),(320,640)])
                p.cdp("Emulation.setDeviceMetricsOverride", {"width":largura,"height":altura,"deviceScaleFactor":1,"mobile":False})
            # Entre ações, escolha apenas controles realmente visíveis e habilitados.
            # Ações podem ocorrer enquanto uma consulta anterior ainda está pendente.
            opcoes = p.js("""return arguments[0].filter(s=>{
                const e=document.querySelector(s);
                return e && !e.disabled && !e.closest('[inert]') && e.getBoundingClientRect().height>0;
            })""", acoes)
            if opcoes:
                s = rng.choice(opcoes)
                p.js("document.querySelector(arguments[0]).click()", s)
                executadas += 1
            if etapa % 9 == 0:
                p.js("""const b=document.querySelector('#buscar-biblioteca');
                    b.value=arguments[0]; b.dispatchEvent(new Event('input'))""", rng.choice(["", "inexistente", "Grupo", "Áudio"]))
            if etapa % 8 == 0:
                p.cdp("Input.dispatchKeyEvent", {"type":"rawKeyDown","key":"Escape","code":"Escape","windowsVirtualKeyCode":27})
                p.cdp("Input.dispatchKeyEvent", {"type":"keyUp","key":"Escape","code":"Escape","windowsVirtualKeyCode":27})
            if etapa % 6 == 0:
                p.js("return new Promise(r=>setTimeout(r,250))")
            assert p.js("return document.querySelectorAll('#player-midia audio, #player-midia video').length<=1"), etapa
            assert p.js("return document.documentElement.scrollWidth<=innerWidth+1"), etapa
        assert executadas >= 100
        p.js("""document.querySelector('#player .fechar-dialogo').click();
            // Sair do grupo devolve a busca de antes: a limpeza vem depois.
            if(!document.querySelector('#biblioteca-voltar').hidden) document.querySelector('#biblioteca-voltar').click();
            const b=document.querySelector('#buscar-biblioteca'); b.value=''; b.dispatchEvent(new Event('input'));
            document.querySelector("#biblioteca-tipos [data-tipo='']").click();""")
        p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false' && document.querySelectorAll('#biblioteca-lista-grupos>li').length===2")
        assert p.js("return document.querySelector('#biblioteca-contagem').textContent==='6'")
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []
        assert all(f.read_bytes()==conteudo for _,f in registros)


def test_duas_abas_organizacao_concorrente(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        a, arq_a = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)
        b, arq_b = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp3-320")), tmp_path)
        org = RepositorioBiblioteca(repo)
        org.organizar([UUID(a),UUID(b)], titulo="Original")
        abrir(p, base)
        p.cdp("Runtime.evaluate", {"expression": "window.segunda=window.open(location.href,'segunda-teste')", "userGesture": True})
        p.esperar("return window.segunda?.document.querySelector('#biblioteca-lista-grupos strong')?.textContent==='Original'")
        # As duas abas entram no mesmo grupo; uma confirma exclusão e a outra desagrupa.
        p.js("""document.querySelector('[data-acao=abrir-grupo]').click();
            segunda.document.querySelector('[data-acao=abrir-grupo]').click()""")
        p.esperar("return [document,segunda.document].every(d=>d.querySelectorAll('.biblioteca-lista > li').length===2 && d.querySelector('#biblioteca').getAttribute('aria-busy')==='false')")
        p.js("document.querySelector('li[data-id='+CSS.escape(arguments[0])+'] .item-marcar').click(); document.querySelector('#selecao-excluir').click()", a)
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===1")
        # A segunda aba usa sua própria sessão de interface, não chamadas diretas ao banco.
        p.js("segunda.document.querySelector('#biblioteca-grupo-menu button').click()")
        p.esperar("return [...segunda.document.querySelectorAll(':popover-open button')].some(b=>b.textContent.includes('Desagrupar'))")
        p.js("[...segunda.document.querySelectorAll(':popover-open button')].find(b=>b.textContent.includes('Desagrupar')).click()")
        p.esperar("return !!segunda.document.querySelector('dialog[open] button[type=submit]')")
        p.js("segunda.document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return segunda.document.querySelector('#biblioteca-caminho').hidden && segunda.document.querySelector('#biblioteca-contagem').textContent==='2'")
        # A primeira aba não deve apagar a mídia que deixou de pertencer ao grupo.
        p.esperar("return document.body.textContent.includes('A seleção mudou durante a exclusão')", timeout=20)
        assert arq_a.is_file() and arq_b.is_file()
        assert repo.paginar(grupo_biblioteca="avulsos", limite=10).total == 2
        assert p.js("return window.errosExecucao") == []
        p.js("segunda.close()")


def test_menus_descartados_liberam_listeners_globais(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        ids = [concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)[0] for _ in range(5)]
        RepositorioBiblioteca(repo).organizar([UUID(i) for i in ids[:3]], titulo="Coleção")
        p.cdp("Page.addScriptToEvaluateOnNewDocument", {"source": """
            window.listenersResize = new Set();
            const adicionar = window.addEventListener, remover = window.removeEventListener;
            window.addEventListener = function(tipo, fn, opcoes) {
                if(tipo==='resize') listenersResize.add(fn);
                return adicionar.call(this,tipo,fn,opcoes);
            };
            window.removeEventListener = function(tipo, fn, opcoes) {
                if(tipo==='resize') listenersResize.delete(fn);
                return remover.call(this,tipo,fn,opcoes);
            };
        """})
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===5")
        p.esperar("return document.querySelector('#estado-motor')?.textContent === 'Motor local ativo'")
        inicial = None
        for _ in range(12):
            p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
            p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
            p.js("document.querySelector('#biblioteca-voltar').click()")
            p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===5 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
            atual = p.js("return listenersResize.size")
            if inicial is None:
                inicial = atual
            else:
                assert atual == inicial
        assert p.js("return window.errosExecucao") == []
