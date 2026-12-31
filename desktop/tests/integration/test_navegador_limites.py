"""Entradas acidentais e sincronização entre sessões da biblioteca."""
from uuid import UUID

from conftest import TOKEN
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_adversarial import abrir
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca


def preparar(app, tmp_path):
    repo = app.state.runtime.repositorio
    registros = [concluir(repo, repo.criar(TarefaDownload.criar(
        "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path) for _ in range(2)]
    org = RepositorioBiblioteca(repo)
    grupo = org.organizar([UUID(registros[0][0])], titulo="Original")
    return org, grupo, registros


def menu(p, nome, aba="document"):
    p.js(f"{aba}.querySelector('#biblioteca-grupo-menu button').click()")
    p.esperar(f"return [...{aba}.querySelectorAll(':popover-open button')].some(b=>b.textContent.includes(arguments[0]))", nome)
    p.js(f"[...{aba}.querySelectorAll(':popover-open button')].find(b=>b.textContent.includes(arguments[0])).click()", nome)


def test_nome_so_espacos_nao_fecha_dialogo(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        org, grupo, registros = preparar(app, tmp_path)
        abrir(p, base)
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return !document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        menu(p, "Renomear")
        p.esperar("return !!document.querySelector('dialog[open] input')")
        p.js("const i=document.querySelector('dialog[open] input');i.value='   ';i.dispatchEvent(new Event('input'));document.querySelector('dialog[open] button[type=submit]').click()")
        assert p.js("return !!document.querySelector('dialog[open] input')"), "nome inválido fechou o diálogo sem explicação"
        assert p.js("return !document.querySelector('dialog[open] input').validity.valid")
        p.js("const i=document.querySelector('dialog[open] input');i.value='  Novo nome  ';i.dispatchEvent(new Event('input'));document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Novo nome'")
        assert all(f.is_file() for _,f in registros)


def test_colar_texto_extenso_no_seletor_de_arquivos(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        org, grupo, registros = preparar(app, tmp_path)
        abrir(p, base)
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return !document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        menu(p, "Adicionar arquivos")
        p.esperar("return !!document.querySelector('dialog[open] input[aria-label=\"Buscar arquivos\"]')")
        p.js("document.querySelector('dialog[open] input[aria-label=\"Buscar arquivos\"]').focus()")
        p.cdp("Input.insertText", {"text": "x"*500})
        assert p.js("return document.activeElement.value.length<=200"), "campo aceitou texto acima do limite da API"
        p.js("return new Promise(r=>setTimeout(r,500))")
        assert not p.js("return document.querySelector('dialog[open]').innerText.includes('422')")
        p.js("const i=document.activeElement;i.value='';i.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelectorAll('.biblioteca-escolher-arquivos input').length===1")
        p.js("document.querySelector('.biblioteca-escolher-arquivos input').click();document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===2")
        assert all(f.is_file() for _,f in registros)


def test_renomear_em_outra_aba_atualiza_cabecalho(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        org, grupo, registros = preparar(app, tmp_path)
        abrir(p, base)
        p.cdp("Runtime.evaluate", {"expression":"window.segunda=window.open(location.href,'segunda-teste')","userGesture":True})
        p.esperar("return !!segunda?.document.querySelector('[data-acao=abrir-grupo]')")
        p.js("document.querySelector('[data-acao=abrir-grupo]').click();segunda.document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return [document,segunda.document].every(d=>d.querySelector('#biblioteca-grupo-titulo').textContent==='Original' && d.querySelector('#biblioteca').getAttribute('aria-busy')==='false')")
        menu(p,"Renomear","segunda.document")
        p.js("const i=segunda.document.querySelector('dialog[open] input');i.value='Renomeado';i.dispatchEvent(new segunda.Event('input'));segunda.document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return segunda.document.querySelector('#biblioteca-grupo-titulo').textContent==='Renomeado'")
        # Força nova consulta por uma ação comum, sem esperar o polling periódico.
        p.js("const b=document.querySelector('#buscar-biblioteca');b.value='x';b.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        assert p.js("return document.querySelector('#biblioteca-grupo-titulo').textContent==='Renomeado'"), "cabeçalho permaneceu desatualizado"
        assert all(f.is_file() for _,f in registros)
        p.js("segunda.close()")


def test_busca_no_seletor_invalida_resultados_anteriores(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        org, grupo, registros = preparar(app, tmp_path)
        abrir(p, base)
        p.js("document.querySelector('[data-acao=abrir-grupo]').click()")
        p.esperar("return !document.querySelector('#biblioteca-caminho').hidden && document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'")
        menu(p, "Adicionar arquivos")
        p.esperar("return document.querySelectorAll('.biblioteca-escolher-arquivos input').length===1")
        p.js("""window.fetchOriginal=window.fetch; window.soltarBusca=null;
            window.fetch=async (url,opcoes)=>{
                const r=await fetchOriginal(url,opcoes);
                if(String(url).startsWith('/api/biblioteca?') &&
                   new URL(url,location.origin).searchParams.get('busca')==='inexistente')
                    await new Promise(resolve=>window.soltarBusca=resolve);
                return r;
            };
            const b=document.querySelector('dialog[open] input[aria-label="Buscar arquivos"]');
            b.focus();""")
        p.cdp("Input.insertText", {"text":"inexistente"})
        # A lista anterior não recebe clique enquanto a nova não chega.
        assert p.js("return document.querySelector('.escolha-lista').inert && document.querySelector('.escolha-topo input').disabled")
        p.esperar("return typeof soltarBusca==='function'")
        p.js("const b=document.activeElement;b.value='';b.dispatchEvent(new Event('input'))")
        p.esperar("return !document.querySelector('.escolha-lista').inert && document.querySelectorAll('.biblioteca-escolher-arquivos input').length===1")
        p.js("soltarBusca();window.fetch=fetchOriginal")
        p.js("return new Promise(r=>setTimeout(r,300))")
        assert p.js("return document.querySelectorAll('.biblioteca-escolher-arquivos input').length===1")
        p.js("document.querySelector('.biblioteca-escolher-arquivos input').click();document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===2")
        assert all(f.is_file() for _,f in registros)
        assert p.js("return window.errosExecucao") == []


def test_duas_exclusoes_e_ctrl_z_contextual(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        registros = [concluir(repo, repo.criar(TarefaDownload.criar(
            "https://www.youtube.com/watch?v=abcdefghijk", "mp3-320")), tmp_path) for _ in range(3)]
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3")
        for restante in (2,1):
            p.js("document.querySelector('.biblioteca-lista .item-marcar').click();document.querySelector('#selecao-excluir').click()")
            p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
            p.js("document.querySelector('dialog[open] button[type=submit]').click()")
            p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===arguments[0]", restante)
        assert p.js("return document.querySelector('#aviso-desfazer-acao').textContent.includes('Desfazer todas')")
        p.cdp("Page.bringToFront")
        p.js("document.querySelector('#buscar-biblioteca').focus()")
        assert p.js("return document.activeElement.id==='buscar-biblioteca'")
        def ctrl_z():
            p.cdp("Input.dispatchKeyEvent", {"type":"rawKeyDown","key":"z","code":"KeyZ","windowsVirtualKeyCode":90,"modifiers":2})
            p.cdp("Input.dispatchKeyEvent", {"type":"keyUp","key":"z","code":"KeyZ","windowsVirtualKeyCode":90,"modifiers":2})
        ctrl_z()
        assert p.js("return document.querySelectorAll('.biblioteca-lista > li').length===1")
        estado = p.js("""const b=document.querySelector('#aviso-desfazer-acao'), c=b.parentElement;
            const antes={visibilidade:getComputedStyle(b).visibility, opacidade:getComputedStyle(c).opacity,
                inert:!!b.closest('[inert]'), hidden:b.hidden, modal:!!document.querySelector('dialog[open]'),
                foco:document.activeElement.id, visivel:c.hasAttribute('data-visivel'),
                animacoes:c.getAnimations().map(a=>({tempo:a.currentTime,estado:a.playState}))};
            b.focus(); return {antes,foco:document.activeElement.id,
                visibilidade:getComputedStyle(b).visibility};""")
        assert estado["foco"] == "aviso-desfazer-acao", estado
        ctrl_z()
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3")
        assert all(f.read_bytes()==b"1234" for _,f in registros)
        assert p.js("return window.errosExecucao") == []


def test_aviso_desfazer_aceita_foco_antes_da_animacao(origem, tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        abrir(p, base)
        for movimento in ("no-preference", "reduce"):
            p.cdp("Emulation.setEmulatedMedia", {
                "features": [{"name": "prefers-reduced-motion", "value": movimento}],
            })
            p.esperar("return getComputedStyle(document.querySelector('#aviso-desfazer')).visibility==='hidden'")
            estado = p.js("""return (async()=>{
                const {avisarComDesfazer}=await import('/static/js/avisos.js');
                const caixa=document.querySelector('#aviso-desfazer');
                const botao=document.querySelector('#aviso-desfazer-acao');
                const anterior=getComputedStyle(caixa).visibility;
                avisarComDesfazer('Teste de foco',{aoDesfazer:()=>{}});
                const visibilidade=getComputedStyle(botao).visibility;
                botao.focus();
                const foco=document.activeElement.id;
                botao.click();
                return {anterior,visibilidade,foco,inert:caixa.inert};
            })()""")
            assert estado == {
                "anterior": "hidden", "visibilidade": "visible",
                "foco": "aviso-desfazer-acao", "inert": True,
            }, (movimento, estado)


def test_rolar_uma_biblioteca_grande_pede_so_o_que_falta(tmp_path):
    """Cada leva é um pedido, o fim chega sozinho e um arquivo novo no meio do caminho não some nem se repete."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        nova = lambda n: concluir(repo, repo.criar(TarefaDownload.criar("https://www.youtube.com/watch?v=abcdefghijk", "mp3-320"), titulo=f"Faixa {n:03}"), tmp_path)
        for n in range(150):
            nova(n)
        abrir(p, base)
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        quantas = "return new Set([...document.querySelectorAll('#biblioteca-lista > li')].map(l => l.dataset.id)).size"
        p.esperar(quantas + " >= 24")
        p.js("""window.pedidos = []; const original = window.fetch;
            window.fetch = (url, opcoes) => { if (String(url).startsWith('/api/biblioteca?')) pedidos.push(new URL(url, location.origin).searchParams.get('pagina')); return original(url, opcoes); };
            window.rolando = setInterval(() => { document.querySelector('#conteudo').scrollTop = 1e7; }, 50)""")
        p.esperar(quantas + " >= 72")
        nova(150)
        p.esperar(quantas + " === 151", timeout=30)
        p.esperar("return document.querySelector('#biblioteca-mais').hidden")
        assert p.js("clearInterval(rolando); return document.querySelectorAll('#biblioteca-lista > li').length") == 151
        assert p.js("return pedidos.length") <= 16, p.js("return pedidos.join()")
        assert p.js("return window.errosExecucao") == []
