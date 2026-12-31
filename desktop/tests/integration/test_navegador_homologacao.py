"""Interações de biblioteca e player em janelas de diferentes tamanhos."""
import pytest
from uuid import UUID

from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca


@pytest.mark.parametrize("largura,altura", [(1440,900), (1024,768), (390,844), (320,640)])
def test_biblioteca_player_responsivos(origem, tmp_path, largura, altura):
    chromium()
    audio = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=20", "-c:a", "libmp3lame", str(audio))
    conteudo = audio.read_bytes()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=largura, altura=altura) as (p, base):
        repo = app.state.runtime.repositorio
        ids = []
        arquivos = []
        for i in range(3):
            id_, arq = concluir(repo, repo.criar(TarefaDownload.criar(
                "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path, conteudo)
            ids.append(id_)
            arquivos.append(arq)
        org = RepositorioBiblioteca(repo)
        org.organizar([UUID(x) for x in ids], titulo="Coleção de músicas com nome longo — teste de largura")
        if largura <= 390:
            p.cdp("Emulation.setTouchEmulationEnabled", {"enabled": True})
        p.cdp("Page.addScriptToEvaluateOnNewDocument", {"source": """
            window.errosExecucao=[];
            addEventListener('error', e=>{if(e instanceof ErrorEvent) errosExecucao.push(e.message)});
            addEventListener('unhandledrejection', e=>errosExecucao.push(String(e.reason)));
        """})
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length === 1 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-contagem').textContent==='3' && !document.querySelector('#biblioteca-contagem').hidden")
        assert p.js("return document.documentElement.scrollWidth <= innerWidth+1")
        # Preferências persistem e não removem a coleção.
        p.js("document.querySelector('#biblioteca-modo-grade').click()")
        p.esperar("return document.querySelector('#biblioteca-lista-grupos').dataset.modo==='grade'")
        p.js("document.querySelector('#abrir-configuracoes').click(); document.querySelector('input[name=tema][value=escuro]').click()")
        assert p.js("return document.documentElement.dataset.tema==='escuro'")
        p.js("document.querySelector('#configuracoes').hidePopover()")
        p.esperar("return !document.querySelector('#configuracoes').matches(':popover-open') && !document.querySelector('#biblioteca-lista-grupos').inert")
        p.cdp("Emulation.setEmulatedMedia", {"features":[{"name":"prefers-reduced-motion","value":"reduce"}]})
        p.js("document.querySelector('[data-acao=abrir-grupo]').focus()")
        assert p.js("return document.activeElement.matches('[data-acao=abrir-grupo]')")
        p.cdp("Page.bringToFront")
        p.cdp("Input.dispatchKeyEvent", {"type":"rawKeyDown","key":"Enter","code":"Enter","windowsVirtualKeyCode":13,"nativeVirtualKeyCode":13})
        p.cdp("Input.dispatchKeyEvent", {"type":"char","text":"\r","unmodifiedText":"\r","key":"Enter","code":"Enter","windowsVirtualKeyCode":13})
        p.cdp("Input.dispatchKeyEvent", {"type":"keyUp","key":"Enter","code":"Enter","windowsVirtualKeyCode":13})
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.documentElement.scrollWidth <= innerWidth+1")
        p.js("document.querySelector('#biblioteca-modo-lista').click(); document.querySelector('.biblioteca-lista > li:last-child .botao-tocar').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.readyState>=2 && !document.querySelector('#player-midia audio').paused")
        p.js("document.querySelector('#player-alternar').click()")
        p.esperar("return document.querySelector('#player-midia audio').paused")
        p.js("document.querySelector('.biblioteca-lista > li:last-child .botao-tocar').click()")
        p.esperar("return !document.querySelector('#player-midia audio').paused")
        # A última faixa da coleção termina e para; as outras emendam na seguinte.
        p.js("document.querySelector('#player-midia audio').currentTime=19.95")
        p.esperar("return document.querySelector('#player-midia audio').ended")
        p.js("document.querySelector('.biblioteca-lista > li:last-child .botao-tocar').click()")
        p.esperar("return !document.querySelector('#player-midia audio').paused && document.querySelector('#player-midia audio').currentTime<5")
        p.js("document.querySelector('#biblioteca-tocar-grupo').click()")
        p.esperar("return !document.querySelector('#player-proxima').hidden && !document.querySelector('#player-proxima').disabled")
        # Controles visíveis e contidos no painel, inclusive em janela estreita.
        assert p.js("""const painel=document.querySelector('#player'), r=painel.getBoundingClientRect();
            return r.left>=0 && r.right<=innerWidth+1 && r.bottom<=innerHeight+1 &&
                [...painel.querySelectorAll('.player-acoes button:not([hidden])')].every(b=>{
                    const a=b.getBoundingClientRect(); return a.left>=r.left && a.right<=r.right+1 && a.height>=40 && a.width>=40;
                });""")
        # Numa coluna só, o áudio já começa na barra.
        p.js("if (!document.querySelector('#player').hasAttribute('data-minimizado')) document.querySelector('#player-minimizar').click(); document.querySelector('#player-proxima').click()")
        assert p.js("return document.querySelector('#player').hasAttribute('data-minimizado') && !document.querySelector('#player-anterior').disabled")
        p.js("document.querySelector('#player-anterior').click(); document.querySelector('#player .fechar-dialogo').click()")
        assert p.js("return document.querySelector('#player').hidden && !document.querySelector('#player-midia audio')")
        # Confirmação de exclusão e desfazer, sem apagar os arquivos.
        p.js("document.querySelector('.biblioteca-lista .item-marcar').click(); document.querySelector('#selecao-excluir').click()")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===2")
        p.js("document.querySelector('#aviso-desfazer-acao').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3")
        assert all(a.read_bytes()==conteudo for a in arquivos)
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return !document.querySelector('#biblioteca').hasAttribute('data-vazia') && document.querySelectorAll('#biblioteca-lista-grupos > li').length===1")
        # Uma busca vazia mantém as vistas e o total, não oferece tocar o que não achou e diz como sair dela.
        p.js("const b=document.querySelector('#buscar-biblioteca'); b.value='sem correspondencia xyz'; b.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelector('#biblioteca-status').textContent.includes('Nenhum arquivo') && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-contagem').textContent==='3' && document.querySelector('#biblioteca-tipos').offsetWidth>0 && document.querySelector('#biblioteca-tocar-tudo').hidden && !document.querySelector('#biblioteca-limpar-busca').hidden")
        assert p.js("return window.violacoesCsp") == []
        assert p.js("return window.errosExecucao") == []


def test_biblioteca_volumosa_e_arquivo_indisponivel(origem, tmp_path):
    chromium()
    audio = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=3", "-c:a", "libmp3lame", str(audio))
    conteudo = audio.read_bytes()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        org = RepositorioBiblioteca(repo)
        registros = [concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path, conteudo) for _ in range(151)]
        id_video, arquivo_video = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp4-240")), tmp_path)
        grupo = org.organizar([UUID(i) for i, _ in registros[:120]] + [UUID(id_video)], titulo="Grande coleção")
        for n, (id_, _) in enumerate(registros[120:150]):
            org.organizar([UUID(id_)], titulo=f"Álbuns {n:02d}")
        registros[0][1].unlink()
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#continuar-sobre').click()")
        # Em Todos, só as primeiras coleções; "Ver todas" leva à lista delas.
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===6 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-contagem').textContent==='152' && document.querySelector('#biblioteca-todos-grupos').getAttribute('aria-label')") == "Ver todas as 31 coleções"
        p.js("document.querySelector('#biblioteca-todos-grupos').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===24 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-todos-grupos').hidden")
        # Segura uma revalidação periódica enquanto o usuário pede a próxima página.
        p.js("""window.fetchOriginal=window.fetch; window.soltarGrupos=null;
            const agora=Date.now;
            window.fetch=async (url,opcoes)=>{
                const resposta=await fetchOriginal(url,opcoes);
                if(String(url).startsWith('/api/biblioteca/grupos?') && !window.soltarGrupos){
                    Date.now=agora;
                    await new Promise(resolve=>window.soltarGrupos=resolve);
                }
                return resposta;
            };
            Date.now=()=>agora()+16000;""")
        p.esperar("return typeof window.soltarGrupos==='function'")
        assert p.js("return !document.querySelector('#biblioteca-mais-grupos').disabled")
        p.js("document.querySelector('#biblioteca-mais-grupos').click()")
        try:
            p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===31")
        finally:
            p.js("soltarGrupos(); window.fetch=fetchOriginal")
        p.js("return new Promise(r=>setTimeout(r,300))")
        assert p.js("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===31")
        assert p.js("return new Set([...document.querySelectorAll('#biblioteca-lista-grupos > li')].map(e=>e.dataset.grupo)).size===31")
        p.js("Array.from(document.querySelectorAll('[data-acao=abrir-grupo]')).find(b=>b.textContent.includes('Grande coleção')).click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Grande coleção' && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-contagem').textContent==='121'")
        p.js("document.querySelector('#biblioteca-tocar-grupo').click()")
        p.esperar("return !!document.querySelector('#reproduzir-audios-titulo')")
        p.js("document.querySelector('dialog[open] button[type=button]').click()")
        p.esperar("return !document.querySelector('dialog[open]')")
        assert p.js("return document.querySelector('#player').hidden")
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=video]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===1 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('.biblioteca-lista > li').dataset.id") == id_video
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false' && document.querySelectorAll('.biblioteca-lista > li').length>=24")
        # Carregue todas as páginas com a ação existente, sem alterar os filtros.
        for _ in range(6):
            if p.js("return document.querySelector('#biblioteca-mais').hidden"):
                break
            antes = p.js("return document.querySelectorAll('.biblioteca-lista > li').length")
            p.js("document.querySelector('#biblioteca-mais').click()")
            p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length>arguments[0] || document.querySelector('#biblioteca-mais').hidden", antes)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===120")
        assert p.js("return new Set([...document.querySelectorAll('.biblioteca-lista > li')].map(e=>e.dataset.id)).size===120")
        assert p.js("return [...document.querySelectorAll('.biblioteca-lista > li')].find(e=>e.dataset.id===arguments[0]).querySelector('.botao-tocar').disabled", registros[0][0])
        # A reprodução ignora o arquivo ausente e o vídeo.
        p.js("document.querySelector('#biblioteca-tocar-grupo').click()")
        p.esperar("return !!document.querySelector('#reproduzir-audios-titulo')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.readyState>=1")
        assert p.js("return !document.querySelector('#player-midia audio').src.includes(arguments[0])", registros[0][0])
        p.js("document.querySelector('#player .fechar-dialogo').click()")
        p.js("document.querySelector('#biblioteca-voltar').click(); document.querySelector('#biblioteca-tipos [data-tipo=\"\"]').click()")
        p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false' && document.querySelector('#biblioteca-contagem').textContent==='152'")
        assert repo.paginar(limite=1, grupo_biblioteca=grupo).total == 121
        assert arquivo_video.is_file() and all(f.is_file() for _,f in registros[1:])
        assert p.js("return window.violacoesCsp") == []


def test_busca_atrasada_nao_sobrescreve_contexto(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        org = RepositorioBiblioteca(repo)
        a, arq_a = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)
        b, arq_b = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp4-240")), tmp_path)
        org.organizar([UUID(a)], titulo="Alfa")
        org.organizar([UUID(b)], titulo="Beta")
        p.cdp("Page.navigate", {"url": base + "/?token=" + TOKEN})
        p.esperar("return document.querySelector('#termos')?.open")
        p.js("document.querySelector('#confirmar-termos').click(); document.querySelector('#aceitar-termos').click()")
        p.esperar("return document.querySelector('#sobre')?.open")
        p.js("document.querySelector('#ocultar-sobre').click(); document.querySelector('#continuar-sobre').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===2 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("""window.fetchOriginal=window.fetch; window.respostasAntigas=[];
            window.fetch=async (url,opcoes)=>{
                const resposta=await fetchOriginal(url,opcoes);
                if(typeof url==='string' && url.startsWith('/api/biblioteca') &&
                   new URL(url,location.origin).searchParams.get('busca')==='Alfa'){
                    await new Promise(resolver=>respostasAntigas.push(resolver));
                }
                return resposta;
            };
            window.buscar=termo=>{const b=document.querySelector('#buscar-biblioteca');
                b.value=termo; b.dispatchEvent(new Event('input'))};
            buscar('Alfa');""")
        p.esperar("return respostasAntigas.length===2")
        p.js("buscar('Beta')")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===1 && document.querySelector('#biblioteca-lista-grupos strong').textContent==='Beta' && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("respostasAntigas.forEach(r=>r()); window.fetch=fetchOriginal")
        p.js("return new Promise(r=>setTimeout(r,300))")
        assert p.js("return document.querySelector('#biblioteca-lista-grupos strong').textContent==='Beta'")
        assert p.js("return document.querySelector('#biblioteca-contagem').textContent==='2'")
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return document.querySelector('.biblioteca-lista > li')?.dataset.id===arguments[0]", b)
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar("return document.querySelector('#biblioteca-lista-grupos strong')?.textContent==='Beta' && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#buscar-biblioteca').value==='Beta'")
        p.js("document.querySelector('#biblioteca-modo-grade').click(); document.querySelector('#abrir-configuracoes').click(); document.querySelector('input[name=tema][value=escuro]').click()")
        p.esperar("return document.querySelector('#biblioteca-lista-grupos').dataset.modo==='grade'")
        p.cdp("Page.reload")
        p.esperar("return document.querySelectorAll('#biblioteca-lista-grupos > li').length===2 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.documentElement.dataset.tema==='escuro' && document.querySelector('#biblioteca-lista-grupos').dataset.modo==='grade'")
        assert arq_a.is_file() and arq_b.is_file()
        assert p.js("return window.violacoesCsp") == []
