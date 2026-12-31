"""As duas metades da janela: a mesa parada, a biblioteca rolando no painel dela, colar o link e o traço da logo."""

from uuid import UUID, uuid4

from conftest import TOKEN, gerar
from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_fluxos import clicar_em
from test_navegador_historico import PRONTA, abrir, abrir_grupo

from mediaflow.app import criar_app
from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca
from mediaflow.services.motor.falhas import CodigoFalha

YT = "https://www.youtube.com/watch?v=abcdefghijk"
MEDIDAS = """const topo = s => Math.round(document.querySelector(s).getBoundingClientRect().top);
    return {mesa: topo('#mesa'), campo: topo('#url-media'), vistas: topo('#biblioteca-tipos'), janela: scrollY,
        biblioteca: document.querySelector('#conteudo').scrollTop, itens: document.querySelectorAll('#biblioteca-lista > li').length}"""


def rodar(p, x, y, distancia):
    p.cdp("Input.dispatchMouseEvent", {"type": "mouseWheel", "x": x, "y": y, "deltaX": 0, "deltaY": distancia})


def test_so_a_biblioteca_rola(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(60):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n:02}"), tmp_path)
        abrir(p, base)
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista > li').length===24 && " + PRONTA[7:])
        antes = p.js(MEDIDAS)

        # Com a roda sobre a biblioteca, só ela anda; a mesa e a barra das vistas ficam onde estavam.
        rodar(p, 1200, 600, 700)
        p.esperar("return document.querySelector('#conteudo').scrollTop > 600")
        depois = p.js(MEDIDAS)
        assert {k: depois[k] for k in ("mesa", "campo", "vistas", "janela")} == {**{k: antes[k] for k in ("mesa", "campo", "vistas")}, "janela": 0}
        # Perto do fim, a próxima página chega sozinha.
        rodar(p, 1200, 600, 4000)
        p.esperar("return document.querySelectorAll('#biblioteca-lista > li').length > 24")

        # Com a roda sobre a mesa, nada anda. A rolagem de antes ainda desliza por um instante.
        # Conta quadros desenhados, e não só tempo: numa máquina lenta, uma pausa passa por fim.
        p.esperar("""const c = document.querySelector('#conteudo'); let antes = c.scrollTop, quadros = 0, desde = performance.now();
            return new Promise(r => requestAnimationFrame(function olhar() {
                if (c.scrollTop !== antes) { antes = c.scrollTop; quadros = 0; desde = performance.now(); }
                if (++quadros > 30 && performance.now() - desde > 500) r(true); else requestAnimationFrame(olhar);
            }))""")
        parada = p.js(MEDIDAS)["biblioteca"]
        rodar(p, 300, 600, -900)
        p.js("return new Promise(r => setTimeout(r, 250))")
        fim = p.js(MEDIDAS)
        assert (fim["biblioteca"], fim["mesa"], fim["janela"]) == (parada, antes["mesa"], 0)

        # Sem nada em foco, as teclas de rolagem vão para a biblioteca.
        p.js("document.activeElement.blur(); document.body.dispatchEvent(new KeyboardEvent('keydown', {key: 'Home', bubbles: true, cancelable: true}))")
        p.esperar("return document.querySelector('#conteudo').scrollTop === 0")

        # Em janela estreita a mesa vem em cima, e a página inteira rola.
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 820, "height": 900, "deviceScaleFactor": 1, "mobile": False})
        p.js("scrollTo({top: 500, behavior: 'instant'})")
        p.esperar("return scrollY === 500 && document.querySelector('#mesa').getBoundingClientRect().top < 0")
        assert p.js("return document.documentElement.scrollWidth <= innerWidth + 1 && window.errosExecucao.length === 0")


def test_colar_pelo_botao(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        abrir(p, base)
        p.js("""window.consultadas = []; const original = window.fetch;
            window.fetch = (url, opcoes) => {
                if (url !== '/api/media/info') return original(url, opcoes);
                consultadas.push(JSON.parse(opcoes.body).url);
                return Promise.resolve(new Response(JSON.stringify({detail: 'Link de teste'}), {status: 400, headers: {'Content-Type': 'application/json'}}));
            };
            window.copiado = () => Promise.reject(new DOMException('negado', 'NotAllowedError'));
            Object.defineProperty(navigator.clipboard, 'readText', {value: () => window.copiado()});""")
        visivel = "return ['colar-url', 'consultar-media'].map(id => document.getElementById(id).offsetWidth > 0)"
        assert p.js(visivel) == [True, False]
        # O navegador negou, ou o que foi copiado não é um link: explica e leva ao campo.
        p.js("document.querySelector('#colar-url').click()")
        p.esperar("return document.querySelector('#mensagens').textContent.includes('Cole com Ctrl+V') && document.activeElement.id === 'url-media'")
        p.js("window.copiado = () => Promise.resolve('lista do mercado'); document.querySelector('#colar-url').click()")
        p.esperar("return document.querySelector('#mensagens').textContent.includes('Nenhum link copiado')")
        assert p.js("return consultadas") == []
        # Com um link copiado, um clique consulta.
        p.js("window.copiado = () => Promise.resolve(arguments[0]); document.querySelector('#colar-url').click()", f" {YT}\n")
        p.esperar("return consultadas.length === 1")
        assert p.js("return consultadas[0]") == YT
        p.esperar("return document.querySelector('#url-media').value === arguments[0]", YT)
        assert p.js("return document.getElementById('colar-url').offsetWidth") == 0
        assert p.js("return window.errosExecucao") == []


def test_plataformas_abrem_o_site_e_traco_do_download(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#origens .origem').length === 5")
        sites = p.js("return [...document.querySelectorAll('#origens .origem')].map(a => [a.dataset.origem, a.href, a.target, a.rel])")
        assert [s[:2] for s in sites] == [
            ["youtube", "https://www.youtube.com/"], ["instagram", "https://www.instagram.com/"], ["tiktok", "https://www.tiktok.com/"],
            ["facebook", "https://www.facebook.com/"], ["twitter", "https://x.com/"]]
        assert all(s[2:] == ["_blank", "noopener noreferrer"] for s in sites)
        # O clique abre o site em outra aba (aqui, impedida) e o campo passa a convidar o link de lá.
        p.js("document.addEventListener('click', e => { if (e.target.closest('.origem')) e.preventDefault(); }, true)")
        p.js("document.querySelector('#origens [data-origem=tiktok]').click()")
        assert p.js("return [document.querySelector('#origens-aceita').textContent, document.querySelector('#url-media').placeholder]") == [
            "Vídeos", "Link de vídeo do TikTok"]
        # Embaixo, cada tipo com o desenho dele e o caminho para o site da plataforma marcada.
        abrir_site = "const a = document.querySelector('#origens-abrir'); return [a.href, a.target, a.rel, a.textContent.trim(), a.offsetHeight >= 40]"
        assert p.js(abrir_site) == ["https://www.tiktok.com/", "_blank", "noopener noreferrer", "Abrir o TikTok", True]
        assert p.js("return document.querySelectorAll('#origens-aceita li > svg').length") == 1
        # O bloco branco fica embaixo da última plataforma aberta.
        p.esperar("""const g = document.querySelector('#origens'), b = g.querySelector('[data-atual]');
            return b.dataset.origem === 'tiktok' && g.style.getPropertyValue('--realce-x') === b.offsetLeft + 'px'""")
        # Com um link no campo, quem manda é ele: abrir outra plataforma não o descarta.
        p.js("const c = document.querySelector('#url-media'); c.value = arguments[0]; c.dispatchEvent(new Event('input', {bubbles: true}))", YT)
        p.js("document.querySelector('#origens [data-origem=twitter]').click()")
        assert p.js("return [document.querySelector('#url-media').value, document.querySelector('#origens [data-atual]').dataset.origem]") == [YT, "youtube"]
        p.js("const c = document.querySelector('#url-media'); c.value = ''; c.dispatchEvent(new Event('input', {bubbles: true}))")

        # O download aparece no painel vermelho, embaixo das plataformas, e a biblioteca não sai do lugar.
        folha = "return Math.round(document.querySelector('#biblioteca').getBoundingClientRect().top)"
        parada = p.js(folha)
        registro = repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Curta")
        for estado in (E.PREPARANDO, E.BAIXANDO):
            registro = repo.transicionar(registro.tarefa.id, registro.versao, estado)
        p.esperar("return document.querySelector('#mesa-traco').matches('[data-baixando][data-sem-medida]') && document.querySelector('#fila-lista-andamento .item-titulo')?.textContent === 'Curta'")
        assert p.js(folha) == parada
        assert p.js("""const r = s => document.querySelector(s).getBoundingClientRect(), item = r('#fila-lista-andamento .item'), mesa = r('#mesa');
            return item.top >= r('.plataformas').bottom && item.left >= mesa.left && item.right <= mesa.right && item.bottom <= r('.padroes').top""")
        registro = repo.transicionar(registro.tarefa.id, registro.versao, E.PROCESSANDO)
        arquivo = tmp_path / "curta.mp4"
        arquivo.write_bytes(b"1234")
        repo.transicionar(registro.tarefa.id, registro.versao, E.CONCLUIDO, arquivo=arquivo, tamanho_bytes=4)
        p.esperar("return document.querySelector('#mesa-traco').matches('[data-chegou]:not([data-baixando])') && document.querySelector('#fila-titulo-andamento').textContent === 'Concluído'")
        assert p.js("return [...document.querySelectorAll('.item-medidas > span')].map(e => e.textContent)")[0] == "Salvo na biblioteca"
        assert p.js("return document.querySelector('.item-rapida').title") == "Reproduzir"
        p.esperar("return !document.querySelector('#mesa-traco').matches('[data-chegou]')")
        assert p.js("return document.querySelector('#mesa-traco').style.getPropertyValue('--andamento')") == ""
        # Um download que falha no caminho não é dado como concluído.
        p.js("window.chegadas = 0; const m = document.querySelector('#mesa-traco'); new MutationObserver(() => { if (m.matches('[data-chegou]')) chegadas += 1; }).observe(m, {attributes: true})")
        registro = repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Interrompida")
        registro = repo.transicionar(registro.tarefa.id, registro.versao, E.PREPARANDO)
        p.esperar("return document.querySelector('#mesa-traco').matches('[data-baixando]') && [...document.querySelectorAll('#fila-lista-andamento .item-titulo')].some(e => e.textContent === 'Interrompida')")
        repo.transicionar(registro.tarefa.id, registro.versao, E.FALHOU, erro="Sem conexão")
        p.esperar("return !document.querySelector('#mesa-traco').matches('[data-baixando], [data-chegou]')")
        assert p.js("return window.chegadas") == 0
        assert p.js("return window.errosExecucao") == []


def test_icones_e_ficha_da_midia_na_mesa(tmp_path):
    """Ícone de aplicativo só na mesa vazia; o campo fica parado quando uma mídia chega, com a ficha dela no pé."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    visiveis = """return [...document.querySelectorAll('#origens svg, .campo-url-icone')].filter(s => s.checkVisibility())
        .map(s => s.firstElementChild.getAttribute('href').slice(0, 3))"""
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme"), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#origens .origem').length === 5 && document.querySelectorAll('#biblioteca .item').length === 1")
        assert p.js(visiveis) == ["#i-"] + ["#a-"] * 5
        assert p.js("return [...document.querySelectorAll('#origens-aceita li')].map(l => l.textContent)") == ["Vídeos", "Shorts", "Playlists"]
        campo = p.js("return document.querySelector('#form-media').getBoundingClientRect().top")
        p.js("document.querySelector('#biblioteca .item').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes'")
        assert p.js("return document.querySelector('#form-media').getBoundingClientRect().top") == campo
        assert p.js(visiveis) == ["#i-"] + ["#o-"] * 5
        # Com um link, o campo troca o ícone de link pelo da plataforma dele.
        p.js("const c = document.querySelector('#url-media'); c.value = arguments[0]; c.dispatchEvent(new Event('input', {bubbles: true}))", YT)
        assert p.js(visiveis) == ["#o-"] * 6
        # Sem autor no nome, a linha diz de onde veio; a ficha leva rótulo e valor.
        assert p.js("return document.querySelector('#detalhes-autoria').textContent") == "YouTube"
        assert p.js("return [...document.querySelectorAll('#detalhes-dados dt')].map(d => d.textContent)") == ["Formato", "Tamanho", "Baixado"]
        assert p.js("return window.errosExecucao") == []


def test_botao_do_alto_traz_a_fila_de_volta(tmp_path):
    """A fila fica na mesa sem mídia: com um arquivo aberto nela, o alto da biblioteca diz quantos faltam."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme"), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca .item').length === 1")
        botao = "const b = document.querySelector('#abrir-fila'); return [b.checkVisibility(), b.textContent.trim()]"
        p.js("document.querySelector('#biblioteca .item').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes'")
        assert p.js(botao) == [False, ""]
        for n in range(2):
            repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}")
        p.esperar("return document.querySelector('#abrir-fila').checkVisibility()")
        assert p.js(botao) == [True, "2"]
        p.js("document.querySelector('#abrir-fila').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'vazia'")
        assert p.js("return document.querySelector('.fila').checkVisibility() && document.querySelectorAll('#fila-lista-fila .item').length === 2")
        assert p.js(botao) == [False, "2"]

        # Só restou o que não deu certo, com um arquivo na mesa: o caminho até ele continua.
        for r in repo.listar(estado=E.PENDENTE):
            repo.transicionar(r.tarefa.id, r.versao, E.CANCELADO)
        p.js("document.querySelector('#biblioteca .item').click()")
        p.esperar("return document.querySelector('#abrir-fila').matches('[data-problema]') && document.querySelector('#abrir-fila').checkVisibility()")
        assert p.js("return document.querySelector('#abrir-fila').ariaLabel") == "Ver downloads: 2 não concluídos"
        p.js("document.querySelector('#abrir-fila').click()")
        p.esperar("return document.querySelector('#fila-secao-problemas').checkVisibility()")
        assert p.js("return document.querySelector('#fila-titulo-problemas').textContent") == "Não concluídos"

        # Aberta por cima de uma consulta, a fila não a apaga.
        p.js("""document.querySelector('#url-media').value = arguments[0]; document.querySelector('#media-titulo').textContent = 'Curta';
            document.querySelector('#resultado-media').hidden = false""", YT)
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'consulta'")
        p.js("document.querySelector('#abrir-fila').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'vazia'")
        assert p.js("return [document.querySelector('#url-media').value, document.querySelector('#resultado-media').hidden, document.querySelector('#voltar-consulta strong').textContent]") == [YT, False, "Curta"]
        p.js("document.querySelector('#voltar-consulta').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'consulta' && !document.querySelector('#voltar-consulta').checkVisibility()")
        assert p.js("return window.errosExecucao") == []


def test_varios_em_andamento_e_origem_sem_resposta(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        runtime = app.state.runtime
        repo, supervisor = runtime.repositorio, runtime.supervisor
        abrir(p, base)
        ativas = []
        for nome in ("Primeiro", "Segundo"):
            r = repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo=nome)
            for estado in (E.PREPARANDO, E.BAIXANDO):
                r = repo.transicionar(r.tarefa.id, r.versao, estado)
            ativas.append(r)
        p.esperar("return document.querySelectorAll('#fila-lista-andamento > li').length === 2")
        assert p.js("return [document.querySelector('#fila-resumo').textContent, document.title]") == ["2 em andamento · 0 na fila", "Baixando · MediaFlow"]
        assert p.js("return document.querySelector('#fila-paradas').hidden")

        # Embaixo deles, a fila inteira, com rolagem dentro do painel.
        for nome in ("Próximo", "Depois dele", "Último"):
            repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=nome)
        p.esperar("return document.querySelectorAll('#fila-lista-fila > li').length === 3")
        assert p.js("return [...document.querySelectorAll('#fila-lista-fila > li')].filter(li => li.checkVisibility()).map(li => li.querySelector('.item-titulo').textContent)") == [
            "Próximo", "Depois dele", "Último"]
        assert p.js("return [...document.querySelectorAll('#fila-lista-fila .fila-estado')].map(e => e.textContent)") == ["1º da fila", "2º da fila", "3º da fila"]
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 1536, "height": 700, "deviceScaleFactor": 1, "mobile": False})
        assert p.js("const f = document.querySelector('.fila'); f.scrollTop = 1e6; return f.scrollTop > 0 && f.clientWidth === document.querySelector('.plataformas').offsetWidth && f.getBoundingClientRect().bottom <= document.querySelector('.padroes').getBoundingClientRect().top")

        # A conexão cai: um volta para a fila, e o aviso diz de quem é a espera.
        r = ativas[1]
        r = repo.transicionar(r.tarefa.id, r.versao, E.PENDENTE)
        assert supervisor.esperas.falhou(r.tarefa.id, "youtube", CodigoFalha.REDE, avancou=False)
        assert supervisor.esperas.falhou(uuid4(), "tiktok", CodigoFalha.LIMITE, avancou=False)
        AVISO = "return document.querySelector('#fila-paradas').hidden ? '' : document.querySelector('#fila-paradas p').textContent"
        p.esperar("return document.querySelectorAll('#fila-lista-andamento > li').length === 1 && !document.querySelector('#fila-paradas').hidden")
        assert p.js(AVISO) == "Sem resposta do YouTube. Nova tentativa em instantes."
        # Quem voltou fica para depois dos outros, e por isso não leva um lugar.
        assert p.js("return [...document.querySelectorAll('#fila-lista-fila > li')].map(li => li.querySelector('.fila-estado').textContent)") == ["Na fila", "1º da fila", "2º da fila", "3º da fila"]
        assert "1 tentativa sem resposta" in p.js("return document.querySelector('#fila-lista-fila > li').textContent")

        # Tentar agora encerra a espera, e o foco não se perde com o botão que saiu.
        p.js("document.querySelector('#fila-tentar-agora').focus(); document.querySelector('#fila-tentar-agora').click()")
        p.esperar("return document.querySelector('#fila-paradas').hidden && document.activeElement.id === 'titulo-fila'")
        assert [e.origem for e, _ in supervisor.paradas()] == ["tiktok"]

        # O limite é da plataforma: sem botão, porque não adianta insistir.
        repo.criar(TarefaDownload.criar("https://www.tiktok.com/@a/video/7234567890123456789", "mp4-1080"), titulo="Terceiro")
        p.esperar("return !document.querySelector('#fila-paradas').hidden")
        assert p.js(AVISO).startswith("O TikTok limitou a conexão. Nova tentativa ")
        assert p.js("return document.querySelector('#fila-tentar-agora').hidden && window.errosExecucao.length === 0")


def test_player_na_mesa_e_na_barra(tmp_path):
    """Na mesa, os comandos numa linha; minimizado, tudo dentro da barra, e a mesa livre para outra mídia."""
    chromium()
    amostra = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=20", "-c:a", "libmp3lame", str(amostra))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(2):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}"), tmp_path, amostra.read_bytes())
        abrir(p, base)
        p.esperar("return Boolean(document.querySelector('.biblioteca-lista .item .botao-tocar'))")
        p.js("document.querySelector('.biblioteca-lista .item .botao-tocar').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'player'")
        linha = p.js("""const m = document.querySelector('#mesa').getBoundingClientRect();
            return [...document.querySelectorAll('.player-comandos button')].filter(b => b.offsetWidth).map(b => {
                const r = b.getBoundingClientRect();
                return {id: b.id, meio: Math.round(r.top + r.height / 2), dentro: r.left >= m.left && r.right <= m.right};
            })""")
        # Uma música puxa as outras da lista: a próxima aparece embaixo dos comandos.
        assert [b["id"] for b in linha] == ["player-velocidade", "player-aleatorio", "player-anterior", "player-alternar", "player-proxima", "player-repeticao", "player-mudo"]
        primeira, seguinte = p.js("return [document.querySelector('#titulo-player'), document.querySelector('#player-seguir li:has([aria-current]) + li strong')].map(e => e.textContent)")
        assert {primeira, seguinte} == {"Faixa 0", "Faixa 1"}
        assert len({b["meio"] for b in linha}) == 1 and all(b["dentro"] for b in linha)
        p.esperar("return document.querySelector('#player-midia audio')?.readyState >= 1 && !document.querySelector('#player-posicao').disabled")
        p.js("document.querySelector('#player-posicao').value = 500; document.querySelector('#player-posicao').dispatchEvent(new Event('change'))")
        p.esperar("return document.querySelector('#player-midia audio').currentTime > 8")
        # O navegador recusa um ponto do arquivo: a música volta um pouco e segue, até três vezes no mesmo ponto; depois, avisa.
        # Só um clique de verdade deixa o navegador tocar com som.
        if p.js("return document.querySelector('#player-midia audio').paused"):
            x, y = p.js("const r = document.querySelector('#player-alternar').getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]")
            for tipo in ("mousePressed", "mouseReleased"):
                p.cdp("Input.dispatchMouseEvent", {"type": tipo, "x": x, "y": y, "button": "left", "clickCount": 1})
        p.esperar("return !document.querySelector('#player-midia audio').paused")
        falhar = """const m = document.querySelector('#player-midia audio');
            Object.defineProperty(m, 'error', {value: {code: MediaError.MEDIA_ERR_DECODE}, configurable: true});
            m.dispatchEvent(new Event('error')); delete m.error"""
        for minimo in (5, 2, 0):
            p.js(falhar)
            p.esperar("const m = document.querySelector('#player-midia audio'); return m.readyState > 2 && !m.paused && m.currentTime > arguments[0] && document.querySelector('#player-repetir').hidden", minimo)
        p.js(falhar)
        p.esperar("return !document.querySelector('#player-repetir').hidden")
        p.js("document.querySelector('#player-seguir li:has([aria-current]) + li button').click()")
        p.esperar("return document.querySelector('#titulo-player').textContent === arguments[0]", seguinte)
        # A última da fila: as que passaram continuam ali, apagadas.
        assert p.js("return document.querySelector('#player-seguir li:last-child').matches(':has([aria-current])') && document.querySelectorAll('#player-seguir [data-passou]').length > 0")

        p.js("document.querySelector('#player-minimizar').click()")
        p.esperar("return document.querySelector('#player').hasAttribute('data-minimizado')")
        # Outra música escolhida toma a mesa; a capa da barra continua pequena, dentro dela.
        p.js("document.querySelector('.biblioteca-lista .item:not([data-no-player])').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes'")
        for largura, altura in ((1760, 980), (1366, 700), (900, 900)):
            p.cdp("Emulation.setDeviceMetricsOverride", {"width": largura, "height": altura, "deviceScaleFactor": 1, "mobile": False})
            fora = p.js("""const b = document.querySelector('#player').getBoundingClientRect();
                return [...document.querySelectorAll('#player .player-visual, #player .player-capa, #player .foco-titulo, #player button, #player .player-fita')].filter(e => {
                    const r = e.getBoundingClientRect();
                    return r.width && (r.top < b.top || r.bottom > b.bottom || r.left < b.left || r.right > b.right);
                }).map(e => e.id || e.className)""")
            assert fora == [], largura
        assert p.js("return window.errosExecucao") == []


def test_previa_so_com_o_ponteiro(tmp_path):
    """Vídeo que toca sozinho esconde a capa e não tem como ser parado: a prévia depende do ponteiro."""
    chromium()
    amostra = tmp_path / "amostra.mp4"
    gerar("-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=12", "-c:v", "libx264", "-pix_fmt", "yuv420p", str(amostra))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(5):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-804"), titulo=f"Filme {n}", duracao=12), tmp_path, amostra.read_bytes())
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista .item').length === 5")
        p.js("return new Promise(r => setTimeout(r, 1500))")
        assert p.js("return document.querySelectorAll('.biblioteca-lista video').length") == 0
        # Só com vídeos, Todos também mostra as capas, e não a lista.
        assert p.js("return document.querySelector('.biblioteca-lista .item').parentElement.dataset.modo") == "grade"
        # O programa abre no início; o vídeo escolhido leva as cenas dele, e a janela fica na cor da capa.
        assert p.js("return document.querySelector('#mesa').dataset.foco") == "vazia"
        p.js("document.querySelector('.biblioteca-lista .item').click()")
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 1760, "height": 940, "deviceScaleFactor": 1, "mobile": False})
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes' && document.querySelectorAll('#detalhes-cenas [data-pronta]').length === 9")
        assert p.js("return document.querySelector('#detalhes-dados').textContent.includes('1080p')")
        # Janela mais baixa: menos fileiras, todas inteiras, e ainda do começo ao fim do vídeo.
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 1760, "height": 850, "deviceScaleFactor": 1, "mobile": False})
        p.esperar("return document.querySelectorAll('#detalhes-cenas [data-pronta]').length === 6")
        assert p.js("""const pe = document.querySelector('.mesa-rodape').getBoundingClientRect().top;
            const cenas = [...document.querySelectorAll('#detalhes-cenas li:not([hidden])')];
            return cenas.length === 6 && cenas.every(c => c.getBoundingClientRect().bottom <= pe) && cenas.at(-1).textContent === '0:11'""")
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 1760, "height": 940, "deviceScaleFactor": 1, "mobile": False})
        p.esperar("return document.querySelectorAll('#detalhes-cenas [data-pronta]').length === 9")
        p.js("document.querySelector('#detalhes-cenas li:nth-child(6) button').click()")
        p.esperar("return document.querySelector('#player-midia video')?.currentTime > 6")
        p.js("document.querySelector('#player .fechar-dialogo').click()")
        x, y = p.js("const r = document.querySelector('.biblioteca-lista .item').getBoundingClientRect(); return [r.left + 60, r.top + 60]")
        p.cdp("Input.dispatchMouseEvent", {"type": "mouseMoved", "x": x, "y": y})
        p.esperar("return document.querySelectorAll('.biblioteca-lista .item:first-child video').length === 1")
        p.cdp("Input.dispatchMouseEvent", {"type": "mouseMoved", "x": 200, "y": 700})
        p.esperar("return document.querySelectorAll('.biblioteca-lista video').length === 0")
        assert p.js("return window.errosExecucao") == []


def test_clique_na_capa_toca_e_nao_seleciona(tmp_path):
    """A caixa de marcar escondida não recebe o clique, a música escolhida mostra as próximas, e o alvo tem 40 px."""
    chromium()
    amostra = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=5", "-c:a", "libmp3lame", str(amostra))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(3):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}"), tmp_path, amostra.read_bytes())
        abrir(p, base)
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista > li').length === 3 && " + PRONTA[7:])
        # A primeira, escolhida, fica na mesa com as duas que vêm depois dela.
        p.js("document.querySelector('#biblioteca-lista > li').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes'")
        assert p.js("return [...document.querySelectorAll('#detalhes-seguir li strong')].map(e => e.textContent)") == p.js(
            "return [...document.querySelectorAll('#biblioteca-lista .item-titulo')].slice(1).map(e => e.textContent)")
        # O X de fechar fica no canto direito da capa, dentro dela.
        assert p.js("""const [x, m] = ['#detalhes-fechar', '.detalhes .moldura'].map(s => document.querySelector(s).getBoundingClientRect());
            return m.right - x.right === 8 && x.top - m.top === 8""")
        clicar_em(p, "#biblioteca-lista > li:nth-child(2) .miniatura")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'player'")
        assert p.js("return document.querySelectorAll('#biblioteca-lista [aria-selected=true]').length") == 0
        pequenos = p.js("""return [...document.querySelectorAll('.botao-icone, .vistas button')].filter(b => b.offsetWidth && b.checkVisibility({visibilityProperty: true})).filter(b => {
            const r = b.getBoundingClientRect();
            const [x, y] = [r.left + r.width / 2, r.top + r.height / 2];
            const meu = (a, o) => b.contains(document.elementFromPoint(x + a, y + o));
            return meu(0, 0) && !(meu(-19, 0) && meu(19, 0) && meu(0, -19) && meu(0, 19));
        }).map(b => b.id || b.className)""")
        assert pequenos == []
        assert p.js("return window.errosExecucao") == []


def test_colecao_aberta_nao_mexe_na_mesa(tmp_path):
    """A coleção tem o próprio cabeçalho na biblioteca; a mesa fica no início ou com o que toca. A busca sem resultado oferece a saída."""
    chromium()
    amostra = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=20", "-c:a", "libmp3lame", str(amostra))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        ids = [concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}", duracao=d), tmp_path, amostra.read_bytes())[0]
               for n, d in enumerate((60, 20))]
        RepositorioBiblioteca(repo).organizar([UUID(i) for i in ids], titulo="Disco")
        abrir(p, base)
        assert p.js("return document.querySelector('.biblioteca-grupo-texto .texto-auxiliar').textContent") == "Coleção · 2 áudios · 1\u00a0min"
        abrir_grupo(p, "Disco")
        cabecalho = """return {foco: document.querySelector('#mesa').dataset.foco, tipo: document.querySelector('#biblioteca-grupo-tipo').textContent,
            nome: document.querySelector('#biblioteca-grupo-titulo').textContent, totais: [...document.querySelectorAll('#biblioteca-grupo-resumo > span')].map(s => s.textContent).slice(0, 2),
            numeros: [...document.querySelectorAll('#biblioteca-lista .item-numero')].map(n => n.textContent), grade: document.querySelector('.alternador').offsetWidth}"""
        esperado = {"foco": "vazia", "tipo": "Coleção de áudios", "nome": "Disco", "totais": ["2 áudios", "1\u00a0min"], "numeros": ["01", "02"], "grade": 0}
        p.esperar("return document.querySelectorAll('#biblioteca-lista .item').length === 2")
        assert p.js(cabecalho) == esperado
        # Tocando, sair e abrir de novo não tira o player da mesa.
        p.js("document.querySelector('#biblioteca-tocar-grupo').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'player'")
        p.js("document.querySelector('#biblioteca-voltar').click()")
        p.esperar(PRONTA + " && document.querySelector('#biblioteca-caminho').hidden")
        abrir_grupo(p, "Disco")
        p.esperar("return document.querySelectorAll('#biblioteca-lista .item').length === 2")
        assert p.js(cabecalho) == {**esperado, "foco": "player"}
        p.js("document.querySelector('#player .fechar-dialogo').click(); document.querySelector('#biblioteca-voltar').click()")
        p.esperar(PRONTA + " && document.querySelector('#biblioteca-caminho').hidden")

        p.js("const b = document.querySelector('#buscar-biblioteca'); b.value = 'zzzz'; b.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelector('#biblioteca').matches('[data-nada]') && " + PRONTA[7:])
        assert p.js("return document.querySelector('#biblioteca-status').getBoundingClientRect().height > 10"), "aviso de busca vazia escondido"
        assert p.js("return [document.querySelector('#biblioteca-status').textContent, document.querySelector('#biblioteca-tocar-tudo').hidden]") == ["Nenhum arquivo corresponde à busca.", True]
        p.js("document.querySelector('#biblioteca-limpar-busca').click()")
        p.esperar("return document.querySelectorAll('#biblioteca .biblioteca-lista .item').length === 2 && !document.querySelector('#biblioteca').matches('[data-nada]')")
        assert p.js("return [document.querySelector('#buscar-biblioteca').value, document.querySelector('#biblioteca-limpar-busca').hidden]") == ["", True]
        assert p.js("return window.errosExecucao") == []


def test_ordem_e_tamanhos_em_todos(tmp_path):
    """Coleções grandes, depois áudios com o que toca e os totais à direita do título, e os vídeos menores por último."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        org = RepositorioBiblioteca(repo)
        audios = [concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}", duracao=60), tmp_path)[0] for n in range(5)]
        for n in range(9):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-804"), titulo=f"Filme {n}", duracao=60), tmp_path)
        org.organizar([UUID(audios[0])], titulo="Disco")
        abrir(p, base)
        medidas = """const caixa = s => { const r = document.querySelector(s).getBoundingClientRect(); return {x: r.left, y: r.top, w: Math.round(r.width), fim: r.right}; };
            const titulo = caixa('#biblioteca-titulo-audio'), tocar = caixa('#biblioteca-tocar-tudo'), acaso = caixa('#biblioteca-aleatorio'), totais = ['audio', 'video'].map(n => caixa('#biblioteca-resumo-' + n)), painel = caixa('#biblioteca');
            return {ordem: ['grupos', 'audio', 'video'].map(n => caixa('#biblioteca-titulo-' + n).y).every((y, i, t) => !i || y > t[i - 1]),
                naLinha: Math.abs((titulo.y + 15) - (tocar.y + document.querySelector('#biblioteca-tocar-tudo').offsetHeight / 2)) <= 2 && tocar.fim < acaso.x && acaso.fim < totais[0].x,
                totaisNaPonta: totais.every(t => Math.abs(t.fim - painel.fim) <= 1),
                colecoesMaiores: caixa('.biblioteca-grupo').w > caixa('#biblioteca-lista-video .item').w * 1.25,
                nova: Math.abs(caixa('#biblioteca-nova-colecao').fim - painel.fim) <= 1 && Math.abs(caixa('#biblioteca-nova-colecao').y - caixa('#biblioteca-titulo-grupos').y) <= 6,
                quantos: ['audio', 'video'].map(n => document.querySelectorAll('#biblioteca-lista-' + n + ' .item').length),
                todos: ['grupos', 'audio', 'video'].map(n => !document.querySelector('#biblioteca-todos-' + n).hidden)}"""
        assert p.js(medidas) == {"ordem": True, "naLinha": True, "totaisNaPonta": True, "colecoesMaiores": True, "nova": True, "quantos": [5, 8], "todos": [False, False, True]}
        # As abas seguem a mesma ordem das seções.
        assert p.js("return [...document.querySelectorAll('#biblioteca-tipos button')].map(b => b.dataset.tipo)") == ["", "colecoes", "audio", "video"]
        # Só a biblioteca rola: nada dentro dela, nem o que é invisível, estica a janela.
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 1366, "height": 480, "deviceScaleFactor": 1, "mobile": False})
        p.esperar("const c = document.querySelector('#conteudo'); return c.scrollHeight > c.clientHeight + 200 && document.documentElement.scrollHeight === innerHeight")
        p.cdp("Emulation.setDeviceMetricsOverride", {"width": 1760, "height": 980, "deviceScaleFactor": 1, "mobile": False})
        # Nenhum arquivo se escolhe sozinho.
        assert p.js("return [document.querySelector('#detalhes').hidden, document.querySelector('#mesa').dataset.foco, document.querySelectorAll('[aria-current=true]').length]") == [True, "vazia", 0]
        # Na busca, a mesma ordem, e um tipo só também leva o título dele.
        org.organizar([UUID(audios[1])], titulo="Faixa preferida")
        p.js("const b = document.querySelector('#buscar-biblioteca'); b.value = 'Faixa'; b.dispatchEvent(new Event('input'))")
        p.esperar("return document.querySelector('#biblioteca-status').textContent === '5 arquivos e 2 coleções' && " + PRONTA[7:])
        assert p.js("""const y = id => document.querySelector(id).getBoundingClientRect().top;
            return y('#biblioteca-titulo-grupos') < y('#biblioteca-titulo-audio') && document.querySelector('#biblioteca-secao-video').hidden""")
        assert p.js("return window.errosExecucao") == []
