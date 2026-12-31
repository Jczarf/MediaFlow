"""Entradas incomuns, restrições do navegador e respostas perdidas."""
import pytest
from uuid import UUID
from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_adversarial import abrir
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca


def test_armazenamento_bloqueado_com_fila(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        repo.criar(TarefaDownload.criar("https://www.youtube.com/watch?v=abcdefghijk", "mp3-320"))
        id_, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=bbbbbbbbbb2", "mp3-320")), tmp_path)
        p.cdp("Page.addScriptToEvaluateOnNewDocument", {"source": """
            for(const chave of ['localStorage','sessionStorage'])
                Object.defineProperty(window,chave,{get(){throw new DOMException('Storage blocked','SecurityError')}});
            Object.defineProperty(Notification,'permission',{get:()=> 'default'});
        """})
        abrir(p, base)
        p.esperar("return !document.querySelector('#fila-avisos-sistema').hidden && document.querySelector('#biblioteca-contagem').textContent==='1'", timeout=5)
        p.js("document.querySelector('#dispensar-avisos-sistema').click()")
        p.esperar("return document.querySelector('#fila-avisos-sistema').hidden")
        p.js("document.querySelector('#biblioteca-modo-grade').click();document.querySelector('#abrir-configuracoes').click();document.querySelector('input[name=tema][value=escuro]').click()")
        assert p.js("return document.documentElement.dataset.tema==='escuro'")
        assert p.js("return window.errosExecucao") == []
        assert arquivo.is_file()


def test_colagem_global_nao_trunca_link(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        abrir(p, base)
        p.js("""window.consultas=0;window.fetchOriginal=window.fetch;
            window.fetch=(url,opcoes)=>{if(url==='/api/media/info'){consultas++;return Promise.resolve(new Response(JSON.stringify({detail:'Link de teste'}),{status:400,headers:{'Content-Type':'application/json'}}))}return fetchOriginal(url,opcoes)};
            const c=document.querySelector('#url-media');c.value='https://www.youtube.com/watch?v=abcdefghijk';c.dispatchEvent(new Event('input'));
            document.activeElement.blur();
            const d=new DataTransfer();d.setData('text/plain','https://www.youtube.com/watch?v=abcdefghijk&x='+'a'.repeat(2100));
            document.body.dispatchEvent(new ClipboardEvent('paste',{clipboardData:d,bubbles:true,cancelable:true}));""")
        assert p.js("return consultas===0"), "endereço truncado foi consultado"
        assert p.js("return document.querySelector('#url-media').value==='https://www.youtube.com/watch?v=abcdefghijk'")
        assert p.js("return document.body.textContent.includes('2048 caracteres')")
        assert p.js("return window.errosExecucao") == []


def test_resposta_perdida_apos_criar_colecao(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        id_, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===1")
        p.js("""window.fetchOriginal=window.fetch;window.perdeu=false;
            window.fetch=async (url,opcoes)=>{
                const r=await fetchOriginal(url,opcoes);
                if(url==='/api/biblioteca/grupos' && opcoes?.method==='POST' && !perdeu){perdeu=true;throw new TypeError('Failed to fetch')}
                return r;
            };
            document.querySelector('.biblioteca-lista .item-marcar').click();document.querySelector('#selecao-agrupar').click();""")
        p.esperar("return !!document.querySelector(':popover-open [data-acao=criar]')")
        p.js("document.querySelector(':popover-open [data-acao=criar]').click()")
        p.js("const i=document.querySelector('dialog[open] input');i.value='Resposta perdida';i.dispatchEvent(new Event('input'));document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return perdeu")
        p.esperar("return document.querySelector('#biblioteca-lista-grupos strong')?.textContent==='Resposta perdida' && document.querySelectorAll('.biblioteca-lista > li').length===1", timeout=4)
        assert arquivo.is_file()
        assert len(RepositorioBiblioteca(repo).grupos(busca="",prefixos=None,tipo=None,pagina=0,limite=24,ordem="recentes")[0])==1
        assert p.js("return window.errosExecucao") == []


def test_midia_corrompida_e_nova_tentativa(origem, tmp_path):
    chromium()
    audio=tmp_path / "valido.mp3"
    gerar("-f","lavfi","-i","sine=frequency=440:duration=5","-c:a","libmp3lame",str(audio))
    dados=audio.read_bytes()
    app=criar_app(tmp_path / "dados",token=TOKEN,fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app,tmp_path) as (p,base):
        repo=app.state.runtime.repositorio
        a,arquivo=concluir(repo,repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk","mp3-320")),tmp_path,b"\0"*len(dados))
        abrir(p,base)
        p.esperar("return !!document.querySelector('.biblioteca-lista .botao-tocar')")
        p.js("document.querySelector('.biblioteca-lista .botao-tocar').click()")
        p.esperar("return !document.querySelector('#player-repetir').hidden")
        assert p.js("return !document.querySelector('#player-erro').hidden")
        arquivo.write_bytes(dados)
        x,y = p.js("""const r=document.querySelector('#player-repetir').getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2]""")
        assert p.js("return document.elementFromPoint(arguments[0],arguments[1])?.closest('button')?.id", x,y)=="player-repetir"
        p.cdp("Input.dispatchMouseEvent", {"type":"mousePressed","x":x,"y":y,"button":"left","clickCount":1})
        p.cdp("Input.dispatchMouseEvent", {"type":"mouseReleased","x":x,"y":y,"button":"left","clickCount":1})
        p.esperar("return document.querySelector('#player-midia audio')?.readyState>=2 && !document.querySelector('#player-midia audio').paused")
        p.js("document.querySelector('#player .fechar-dialogo').click()")
        assert p.js("return document.querySelector('#player').hidden && !document.querySelector('#player-midia audio')")
        assert p.js("return window.errosExecucao") == []


def test_enderecos_invalidos_e_perda_de_cookie(origem,tmp_path):
    chromium()
    app=criar_app(tmp_path/"dados",token=TOKEN,fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app,tmp_path) as (p,base):
        repo=app.state.runtime.repositorio
        id_,arquivo=concluir(repo,repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk","mp3-320")),tmp_path)
        abrir(p,base)
        for url in ("https://www.youtube.com.evil.example/watch?v=abcdefghijk",
                    "https://www.youtube.com/watch?v=abcdefghijk\u200b",
                    "https://youtube.com@127.0.0.1/watch?v=abcdefghijk",
                    "file:///tmp/mediaflow-teste", "http://www.youtube.com/watch?v=abcdefghijk"):
            p.js("""const c=document.querySelector('#url-media');c.value=arguments[0];c.dispatchEvent(new Event('input'));
                document.querySelector('#form-media').requestSubmit()""",url)
            p.esperar("return !document.querySelector('#consultar-media').disabled && document.body.textContent.includes('Não foi possível consultar')")
            assert p.js("return document.querySelector('#resultado-media').hidden && document.querySelector('#adicionar-fila').disabled")
        assert arquivo.is_file()
        assert len(repo.listar())==1
        # Remove apenas os cookies do perfil temporário de Chromium.
        p.cdp("Network.clearBrowserCookies")
        assert p.js("return fetch('/api/biblioteca').then(r=>r.status)")==401
        p.cdp("Page.reload")
        p.esperar("return document.body?.textContent.includes('Sessão não autorizada')")
        p.cdp("Page.navigate", {"url":base+"/?token="+TOKEN})
        p.esperar("return document.querySelector('#biblioteca-contagem')?.textContent==='1'")
        assert arquivo.is_file()


def test_navegacao_teclado_em_dialogo(origem,tmp_path):
    chromium()
    app=criar_app(tmp_path/"dados",token=TOKEN,fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app,tmp_path) as (p,base):
        repo=app.state.runtime.repositorio
        id_,arquivo=concluir(repo,repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk","mp3-320")),tmp_path)
        RepositorioBiblioteca(repo).organizar([UUID(id_)],titulo="Teclado")
        abrir(p,base)
        def tecla(key,code,vk,mod=0):
            p.cdp("Input.dispatchKeyEvent",{"type":"rawKeyDown","key":key,"code":code,"windowsVirtualKeyCode":vk,"nativeVirtualKeyCode":vk,"modifiers":mod})
            if key == "Enter":
                p.cdp("Input.dispatchKeyEvent",{"type":"char","text":"\r","unmodifiedText":"\r","key":key,"code":code,"windowsVirtualKeyCode":vk})
            p.cdp("Input.dispatchKeyEvent",{"type":"keyUp","key":key,"code":code,"windowsVirtualKeyCode":vk,"modifiers":mod})
        p.cdp("Page.bringToFront")
        p.js("document.querySelector('[data-acao=abrir-grupo]').focus()")
        assert p.js("return document.activeElement.matches('[data-acao=abrir-grupo]')")
        tecla("Enter","Enter",13)
        p.esperar("return !document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("document.querySelector('#biblioteca-grupo-menu button').focus()")
        tecla("ArrowDown","ArrowDown",40)
        p.esperar("return document.activeElement.matches('[role=menuitem]')")
        # End seleciona a última ação do menu; Enter abre a confirmação, sem excluir.
        tecla("End","End",35)
        tecla("Enter","Enter",13)
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        assert p.js("return document.activeElement.textContent==='Voltar'")
        tecla("?", "Slash",191,8)
        assert p.js("return !document.querySelector('#ajuda').matches(':popover-open')")
        tecla("Tab","Tab",9)
        assert p.js("return document.activeElement.closest('dialog[open]')!==null")
        tecla("Escape","Escape",27)
        p.esperar("return !document.querySelector('#confirmar-exclusao-titulo')")
        assert arquivo.is_file()
        assert p.js("return window.errosExecucao")==[]


@pytest.mark.parametrize("zoom",[.5,1,1.5,2])
def test_layout_em_escala_equivalente_ao_zoom(origem,tmp_path,zoom):
    chromium()
    app=criar_app(tmp_path/"dados",token=TOKEN,fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app,tmp_path,largura=1280,altura=800) as (p,base):
        repo=app.state.runtime.repositorio
        registros=[concluir(repo,repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk","mp3-320")),tmp_path) for _ in range(3)]
        RepositorioBiblioteca(repo).organizar([UUID(x) for x,_ in registros],titulo="Coleção "+("á"*100))
        abrir(p,base)
        # Refluxo equivalente ao zoom: mesma área física, viewport CSS inversamente proporcional.
        p.cdp("Emulation.setDeviceMetricsOverride",{"width":int(1280/zoom),"height":int(800/zoom),"deviceScaleFactor":zoom,"mobile":False})
        p.esperar("return innerWidth===arguments[0]",int(1280/zoom))
        assert p.js("return document.documentElement.scrollWidth<=innerWidth+1")
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3 && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.documentElement.scrollWidth<=innerWidth+1")
        # Na janela estreita, os downloads recém-concluídos ficam acima e empurram o cabeçalho.
        p.js("const b=document.querySelector('#biblioteca-grupo-menu button'); b.scrollIntoView({block: 'center', behavior: 'instant'}); b.click()")
        p.esperar("return !!document.querySelector('.menu:popover-open')")
        assert p.js("""const r=document.querySelector('.menu:popover-open').getBoundingClientRect();
            return r.left>=0 && r.right<=innerWidth+1 && r.top>=0 && r.bottom<=innerHeight+1""")
        assert all(f.is_file() for _,f in registros)


def test_renomeacao_sem_resposta_libera_interface(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        id_, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path)
        RepositorioBiblioteca(repo).organizar([UUID(id_)], titulo="Original")
        abrir(p, base)
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return !document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        p.js("""window.fetchOriginal=window.fetch;
            window.timeoutOriginal=AbortSignal.timeout;
            AbortSignal.timeout=ms=>timeoutOriginal.call(AbortSignal,ms===15000?350:ms);
            window.fetch=(url,opcoes)=>{
                if(String(url).endsWith('/renomear')){
                    window.houveSinal=!!opcoes.signal;
                    if(!opcoes.signal) return new Promise(()=>{});
                    return new Promise((_,rej)=>opcoes.signal.addEventListener('abort',()=>rej(opcoes.signal.reason),{once:true}));
                }
                return fetchOriginal(url,opcoes);
            };""")
        from test_navegador_limites import menu
        menu(p, "Renomear")
        p.js("const i=document.querySelector('dialog[open] input');i.value='Sem resposta';i.dispatchEvent(new Event('input'));document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return window.houveSinal===true")
        p.esperar("return document.body.textContent.includes('Não foi possível confirmar a alteração')")
        p.js("window.fetch=fetchOriginal;AbortSignal.timeout=timeoutOriginal")
        p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Original'")
        menu(p, "Renomear")
        p.js("const i=document.querySelector('dialog[open] input');i.value='Confirmado';i.dispatchEvent(new Event('input'));document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Confirmado'")
        assert arquivo.is_file()
        assert p.js("return window.errosExecucao") == []
