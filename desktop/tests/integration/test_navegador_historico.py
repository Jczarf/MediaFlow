"""Voltar e Avançar do navegador nos grupos da biblioteca, e reprodução do recorte exibido."""

from uuid import UUID

from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir

from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca

YT = "https://www.youtube.com/watch?v=abcdefghijk"
TK = "https://www.tiktok.com/@canal/video/7123456789012345678"
PRONTA = "return document.querySelector('#biblioteca').getAttribute('aria-busy')==='false'"
NO_GRUPO = "return document.querySelector('#biblioteca-grupo-titulo').textContent===arguments[0] && " + PRONTA[7:]
NA_RAIZ = "return document.querySelector('#biblioteca-caminho').hidden && " + PRONTA[7:]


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
    p.esperar(PRONTA)


def historico(p):
    h = p.cdp("Page.getNavigationHistory")
    return h["currentIndex"], [e["url"] for e in h["entries"]], h["entries"]


def ir(p, passo):
    """Como os botões Voltar (-1) e Avançar (+1) do navegador."""
    atual, _, entradas = historico(p)
    p.cdp("Page.navigateToHistoryEntry", {"entryId": entradas[atual + passo]["id"]})


def buscar(p, termo):
    p.js("const b=document.querySelector('#buscar-biblioteca'); b.value=arguments[0]; b.dispatchEvent(new Event('input'))", termo)
    p.esperar("return document.querySelector('#buscar-biblioteca').value===arguments[0] && " + PRONTA[7:], termo)


def abrir_grupo(p, nome):
    p.js("[...document.querySelectorAll('[data-acao=abrir-grupo]')].find(b=>b.textContent.includes(arguments[0])).click()", nome)
    p.esperar(NO_GRUPO, nome)


def amostra(tmp_path):
    caminho = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=30", "-c:a", "libmp3lame", str(caminho))
    return caminho.read_bytes()


def test_voltar_e_avancar_abrem_e_fecham_grupo_sem_perder_contexto(origem, tmp_path):
    chromium()
    conteudo = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(70):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n:02}"), tmp_path, conteudo)
        # Coleção extensa: mais de uma página dentro do grupo.
        membros = [concluir(repo, repo.criar(TarefaDownload.criar(YT, "m4a-original"), titulo=f"Faixa extensa {n:03}"),
                            tmp_path, conteudo)[0] for n in range(130)]
        RepositorioBiblioteca(repo).organizar([UUID(i) for i in membros], titulo="Extensa")
        abrir(p, base)
        inicio, urls, _ = historico(p)
        assert urls[0] == "about:blank" and urls[inicio] == base + "/"

        # Busca, filtros, páginas abertas e rolagem antes de abrir o grupo pela pesquisa.
        buscar(p, "Faixa")
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar(PRONTA)
        p.js("const o=document.querySelector('#biblioteca-origem'); o.value='youtube'; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        # Todas as páginas da busca abertas (24 por vez).
        p.esperar("""const mais=document.querySelector('#biblioteca-mais');
            if (!mais.hidden && !mais.disabled) mais.click();
            return document.querySelectorAll('.biblioteca-lista > li').length===200 && mais.hidden && """ + PRONTA[7:])
        # Quem rola é a biblioteca, dentro do painel dela.
        p.js("document.querySelector('#conteudo').scrollTo({top: 1400, behavior: 'instant'})")
        p.js("return new Promise(r=>setTimeout(r,300))")
        p.esperar(PRONTA)
        antes = p.js("""return {itens: document.querySelectorAll('.biblioteca-lista > li').length, rolagem: document.querySelector('#conteudo').scrollTop,
            tipo: document.querySelector('#biblioteca-tipos [aria-pressed=true]').dataset.tipo,
            origem: document.querySelector('#biblioteca-origem').value, ordem: document.querySelector('#biblioteca-ordem').value}""")
        assert antes["itens"] >= 70 and antes["rolagem"] > 1000

        # Reprodução em curso: deve atravessar a navegação intacta.
        p.js("document.querySelector('.biblioteca-lista .botao-tocar').click()")
        p.esperar("return document.querySelector('#player-midia audio')?.readyState >= 1")
        p.js("const a=document.querySelector('#player-midia audio'); a.dataset.marca='mesma'; window.srcAntes=a.getAttribute('src')")

        abrir_grupo(p, "Extensa")
        atual, urls, _ = historico(p)
        assert atual == inicio + 1 and urls[atual] == base + "/"
        assert p.js("return history.state.mediaflowGrupo.titulo") == "Extensa"
        assert p.js("return document.querySelector('#buscar-biblioteca').value") == ""
        assert p.js("return document.querySelectorAll('.biblioteca-lista > li').length") == 24
        p.js("document.querySelector('#biblioteca-mais').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===48 && " + PRONTA[7:])

        ir(p, -1)
        p.esperar(NA_RAIZ)
        p.esperar("return Math.abs(document.querySelector('#conteudo').scrollTop - arguments[0]) < 4", antes["rolagem"])
        depois = p.js("""return {itens: document.querySelectorAll('.biblioteca-lista > li').length, busca: document.querySelector('#buscar-biblioteca').value,
            tipo: document.querySelector('#biblioteca-tipos [aria-pressed=true]').dataset.tipo,
            origem: document.querySelector('#biblioteca-origem').value, ordem: document.querySelector('#biblioteca-ordem').value,
            url: location.href, estado: history.state}""")
        assert depois == {**{k: antes[k] for k in ("itens", "tipo", "origem", "ordem")}, "busca": "Faixa", "url": base + "/", "estado": None}
        assert p.js("const a=document.querySelector('#player-midia audio'); return a.dataset.marca==='mesma' && a.getAttribute('src')===srcAntes && !document.querySelector('#player').hidden")
        assert historico(p)[0] == inicio

        # Avançar reabre o mesmo grupo; Voltar fecha de novo.
        ir(p, +1)
        p.esperar(NO_GRUPO, "Extensa")
        assert p.js("return document.querySelector('#buscar-biblioteca').value") == ""
        ir(p, -1)
        p.esperar(NA_RAIZ)
        assert p.js("return document.querySelector('#buscar-biblioteca').value") == "Faixa"

        # Fora do grupo, Voltar sai da página como de costume.
        ir(p, -1)
        p.esperar("return location.href==='about:blank'")
        assert historico(p)[0] == inicio - 1
        assert app.state.runtime.repositorio.paginar(limite=1).total == 200


def test_botao_esc_dialogo_recarga_e_saida_forcada(origem, tmp_path):
    chromium()
    conteudo = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        org = RepositorioBiblioteca(repo)
        ids = [concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Item {n}"), tmp_path, conteudo)[0]
               for n in range(4)]
        org.organizar([UUID(ids[0]), UUID(ids[1])], titulo="Grupo A")
        org.organizar([UUID(ids[2])], titulo="Grupo B")
        abrir(p, base)
        inicio = historico(p)[0]

        # O botão "Biblioteca" consome a entrada: o Voltar seguinte sai da página.
        abrir_grupo(p, "Grupo A")
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar(NA_RAIZ)
        p.esperar("return history.state===null")
        atual, urls, _ = historico(p)
        assert atual == inicio and len(urls) == inicio + 2
        abrir_grupo(p, "Grupo B")
        assert len(historico(p)[1]) == inicio + 2, "entradas duplicadas"
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar(NA_RAIZ)

        # Esc limpa a seleção e não navega.
        abrir_grupo(p, "Grupo A")
        p.js("document.querySelector('.biblioteca-lista .item-marcar').click()")
        p.esperar("return 'selecionando' in document.querySelector('#biblioteca').dataset")
        p.js("document.body.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}))")
        p.esperar("return !('selecionando' in document.querySelector('#biblioteca').dataset)")
        assert p.js("return document.querySelector('#biblioteca-grupo-titulo').textContent") == "Grupo A"
        assert historico(p)[0] == inicio + 1

        # Com um diálogo aberto, Voltar não o fecha; o grupo fecha quando o diálogo é dispensado.
        p.js("document.querySelector('#biblioteca-grupo-menu button').click(); document.querySelector(':popover-open [data-acao=renomear]').click()")
        p.esperar("return !!document.querySelector('dialog[open] #organizar-biblioteca-titulo')")
        ir(p, -1)
        p.esperar("return history.state===null")
        p.js("return new Promise(r=>setTimeout(r,300))")
        assert p.js("return !!document.querySelector('dialog[open]') && document.querySelector('#biblioteca-grupo-titulo').textContent==='Grupo A'")
        p.js("document.querySelector('dialog[open]').dispatchEvent(new Event('cancel',{cancelable:true}))")
        p.esperar(NA_RAIZ)

        # Recarregar dentro do grupo abre a biblioteca, sem marca de grupo na entrada.
        ir(p, +1)
        p.esperar(NO_GRUPO, "Grupo A")
        p.cdp("Page.reload")
        p.esperar("return document.readyState==='complete' && !!document.querySelector('#biblioteca') && " + NA_RAIZ[7:])
        assert p.js("return history.state") is None
        assert p.js("return document.querySelectorAll('#biblioteca-lista-grupos > li').length") == 2

        # Saída forçada (desagrupar): a entrada vira da biblioteca e Avançar não reabre o grupo.
        abrir_grupo(p, "Grupo B")
        entradas = len(historico(p)[1])
        p.js("document.querySelector('#biblioteca-grupo-menu button').click(); document.querySelector(':popover-open [data-acao=desagrupar]').click()")
        p.esperar("return document.querySelector('#organizar-biblioteca-titulo')?.textContent.includes('Desagrupar')")
        p.js("document.querySelector('dialog[open] button[type=submit]').click()")
        p.esperar(NA_RAIZ)
        p.esperar("return history.state===null")
        atual, urls, _ = historico(p)
        assert atual == len(urls) - 1 and len(urls) == entradas
        assert p.js("return document.querySelectorAll('#biblioteca-lista-grupos > li').length") == 1
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []


def test_reproducao_continua_do_recorte_exibido(origem, tmp_path):
    chromium()
    conteudo = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        criar = lambda titulo, url, formato: concluir(repo, repo.criar(TarefaDownload.criar(url, formato), titulo=titulo), tmp_path, conteudo)[0]
        rock_mp3, rock_m4a = criar("Rock A", YT, "mp3-320"), criar("Rock B", TK, "m4a-original")
        criar("Samba", YT, "mp3-320")
        criar("Rock em vídeo", YT, "mp4-240")
        sumido = criar("Rock sumido", YT, "mp3-320")
        next(tmp_path.glob(f"{UUID(sumido).hex}/media.mp3")).unlink()
        rock_grupo = criar("Rock do grupo", TK, "mp3-320")
        samba_grupo = criar("Samba do grupo", YT, "m4a-original")
        RepositorioBiblioteca(repo).organizar([UUID(rock_grupo), UUID(samba_grupo)], titulo="Mistura")
        abrir(p, base)
        tocar_tudo = "document.querySelector('#biblioteca-tocar-tudo')"
        assert p.js(f"return {tocar_tudo}.querySelector('strong').textContent") == "Tocar tudo"

        def tocadas(botao):
            p.js(f"{botao}.click()")
            p.esperar("return document.querySelector('#player-midia audio')?.readyState >= 1")
            ids = []
            while True:
                ids.append(p.js("return document.querySelector('#player-midia audio').getAttribute('src').split('/').at(-2)"))
                if p.js("return document.querySelector('#player-proxima').disabled"):
                    break
                p.js("document.querySelector('#player-proxima').click()")
                p.esperar("return document.querySelector('#player-midia audio').getAttribute('src').split('/').at(-2)!==arguments[0]", ids[-1])
            p.js("document.querySelector('#player .fechar-dialogo').click()")
            return ids

        # Busca na raiz: os áudios correspondentes da biblioteca, na ordem por nome, sem o vídeo e sem o indisponível.
        p.js("const o=document.querySelector('#biblioteca-ordem'); o.value='nome'; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        buscar(p, "rock")
        assert p.js(f"return {tocar_tudo}.querySelector('strong').textContent") == "Tocar o que foi encontrado"
        assert tocadas(tocar_tudo) == [rock_mp3, rock_m4a, rock_grupo]
        # Origem e ordem também valem.
        p.js("const o=document.querySelector('#biblioteca-origem'); o.value='tiktok'; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        assert tocadas(tocar_tudo) == [rock_m4a, rock_grupo]
        p.js("const o=document.querySelector('#biblioteca-origem'); o.value=''; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        # Dentro do grupo, a busca do grupo.
        buscar(p, "")
        abrir_grupo(p, "Mistura")
        buscar(p, "samba")
        assert p.js("return document.querySelector('#biblioteca-tocar-grupo strong').textContent") == "Tocar o que foi encontrado"
        assert tocadas("document.querySelector('#biblioteca-tocar-grupo')") == [samba_grupo]
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar(NA_RAIZ)
        # Filtro "Vídeos": nada a tocar, o botão some.
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=video]').click()")
        p.esperar(PRONTA)
        assert p.js(f"return {tocar_tudo}.hidden")
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=\"\"]').click()")
        p.esperar(PRONTA)
        # Recorte vazio: aviso, nenhuma reprodução.
        buscar(p, "nada corresponde")
        p.js(f"{tocar_tudo}.click()")
        p.esperar("return document.body.textContent.includes('Nenhum áudio disponível nesta busca')")
        assert p.js("return document.querySelector('#player').hidden")
        # Sem filtro: todos os áudios disponíveis.
        buscar(p, "")
        assert sorted(tocadas(tocar_tudo)) == sorted([rock_mp3, rock_m4a, rock_grupo, samba_grupo, criar_ids(repo, "Samba")])
        assert p.js("return window.errosExecucao") == []


def criar_ids(repo, titulo):
    return next(str(r.tarefa.id) for r in repo.listar() if r.titulo == titulo)


def test_filtro_de_plataforma_e_videos_em_grade(tmp_path):
    chromium()
    conteudo = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for url, formato, titulo in ((YT, "mp3-320", "Som YT"), (YT, "mp4-720", "Filme YT"), (YT, "mp4-720", "Outro YT"),
                                     (TK, "mp3-320", "Som TK"), (TK, "mp4-720", "Filme TK")):
            id_, _ = concluir(repo, repo.criar(TarefaDownload.criar(url, formato), titulo=titulo), tmp_path, conteudo)
            if titulo == "Filme YT":
                RepositorioBiblioteca(repo).organizar([UUID(id_)], titulo="Só YT")
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca-origem option').length === 3 && " + PRONTA[7:])
        ver = """document.querySelector(`#biblioteca-tipos [data-tipo="${arguments[0]}"]`).click()"""
        tela = """return [[...document.querySelectorAll('#biblioteca .item-titulo')].filter(e => e.checkVisibility()).map(e => e.textContent).sort(),
            [...document.querySelectorAll('#biblioteca-tipos .vistas-total')].map(e => e.textContent)]"""
        assert p.js(tela)[1] == ["5", "1", "2", "3"]
        # Todos é a visão geral: sem filtro nem ordem. Os totais dos dois tipos têm o mesmo desenho.
        linha = "return document.querySelector('#biblioteca-ferramentas').checkVisibility()"
        assert p.js(linha) is False
        resumo = "return ['audio', 'video', 'vista'].map(n => document.querySelector('#biblioteca-resumo-' + n)).filter(e => e.checkVisibility()).map(e => e.innerText.replace(/\\s+/g, ' ').trim())"
        assert p.js(resumo) == ["2 áudios", "3 vídeos"]
        p.js(ver, "audio")
        p.esperar(PRONTA)
        assert p.js(linha) and p.js(resumo) == ["2 áudios"]
        # Na vista de um tipo, o filtro muda os arquivos e os totais, e continua na troca de vista.
        p.js("const o=document.querySelector('#biblioteca-origem'); o.value='tiktok'; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        assert p.js(tela) == [["Som TK"], ["2", "", "1", "1"]]
        assert p.js(resumo) == ["1 áudio"]
        assert p.js("return document.querySelector('#biblioteca-tocar-tudo strong').textContent") == "Tocar tudo"
        for tipo, esperado in (("audio", ["Som TK"]), ("video", ["Filme TK"]), ("colecoes", [])):
            p.js(ver, tipo)
            p.esperar(PRONTA)
            assert p.js(tela)[0] == esperado
        assert p.js("return document.querySelector('#biblioteca-status').textContent") == "Nenhuma coleção com arquivos do TikTok."
        p.js("document.querySelector('#biblioteca-limpar-busca').click()")
        p.esperar(PRONTA)
        assert p.js(tela)[1] == ["5", "1", "2", "3"]
        # Dentro de uma coleção, os totais do alto também são os do que o filtro mostra.
        p.js("document.querySelector('.biblioteca-grupo-abrir').click()")
        p.esperar("return document.querySelector('#biblioteca').dataset.vista === 'grupo' && " + PRONTA[7:])
        assert "1 vídeo" in p.js("return document.querySelector('#biblioteca-grupo-resumo').innerText.replace(/\\s+/g, ' ')")
        p.js("const o=document.querySelector('#biblioteca-origem'); o.value='tiktok'; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        assert "vídeo" not in p.js("return document.querySelector('#biblioteca-grupo-resumo').innerText")
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar(NA_RAIZ)
        # Voltar para Todos desliga o filtro, que ali não aparece.
        p.js(ver, "video")
        p.esperar(PRONTA)
        p.js("const o=document.querySelector('#biblioteca-origem'); o.value='tiktok'; o.dispatchEvent(new Event('change'))")
        p.esperar(PRONTA)
        p.js(ver, "")
        p.esperar(PRONTA)
        assert p.js(tela)[1] == ["5", "1", "2", "3"] and p.js("return document.querySelector('#biblioteca-origem').value") == ""
        # Vídeos começa em grade, e a troca fica guardada só para eles.
        modo = "return [document.querySelector('#biblioteca-lista').dataset.modo, document.querySelector('#biblioteca-modo-grade').ariaPressed]"
        p.js(ver, "video")
        p.esperar(PRONTA)
        assert p.js(modo) == ["grade", "true"]
        p.js("document.querySelector('#biblioteca-modo-lista').click()")
        assert p.js(modo) == ["lista", "false"]
        p.js("location.reload()")
        p.esperar("return document.querySelector('#biblioteca')?.dataset.vista === 'video' && " + PRONTA[7:])
        assert p.js(modo) == ["lista", "false"]
        assert p.js("return window.errosExecucao") == []
