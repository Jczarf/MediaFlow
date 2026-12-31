"""A mesa e a biblioteca mostram coisas diferentes: as ações da mesa, a fila e a tela cheia não dependem da lista aberta."""

from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest

from conftest import TOKEN, gerar
from navegador import chromium, esperar, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_historico import PRONTA, abrir, abrir_grupo, amostra

from mediaflow.app import criar_app
from mediaflow.domain.tarefas import EstadoTarefa as E, TarefaDownload
from mediaflow.repositories.biblioteca import RepositorioBiblioteca
from mediaflow.repositories.tarefas import ItemGrupo, RegistroGrupo

YT = "https://www.youtube.com/watch?v=abcdefghijk"
CLICAR = "[...document.querySelectorAll('dialog[open] button')].find(b => b.textContent === arguments[0]).click()"
# A fila mostra também o que já passou; daqui para a frente é o que vem depois da que toca.
SEGUINTES = """const linhas = [...document.querySelectorAll('#player-seguir li')];
    return linhas.slice(linhas.findIndex(l => l.querySelector('[aria-current]')) + 1).map(l => l.querySelector('strong').textContent)"""
PROXIMA = "document.querySelector('#player-seguir li:has([aria-current]) + li button').click()"


def teclar(p, tecla, codigo=0, texto=""):
    for tipo in ("keyDown", "keyUp"):
        p.cdp("Input.dispatchKeyEvent", {"type": tipo, "key": tecla, "windowsVirtualKeyCode": codigo,
                                         **({"text": texto} if texto and tipo == "keyDown" else {})})


def clicar(p, x, y):
    # Os comandos da peça só aparecem com o ponteiro em cima dela.
    p.cdp("Input.dispatchMouseEvent", {"type": "mouseMoved", "x": x, "y": y})
    for tipo in ("mousePressed", "mouseReleased"):
        p.cdp("Input.dispatchMouseEvent", {"type": tipo, "x": x, "y": y, "button": "left", "clickCount": 1})


MEIO = "const r = document.querySelector(arguments[0]).getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]"
# Uma lista redesenhada tira a peça da página por um instante: aí também ainda não é hora de clicar.
# E uma peça que espera a vez de deslizar parece parada: vale o fim da animação dela.
PARADA = f"""const meio = seletor => (function() {{ if (!document.querySelector(seletor)) return null; {MEIO} }})(seletor), antes = meio(arguments[0]);
return Boolean(antes) && new Promise(pronto => setTimeout(() => pronto(String(antes) === String(meio(arguments[0])) && antes[1] < innerHeight
    && !document.querySelector('.fila .item.saindo')
    && !document.getAnimations().some(a => !a.effect?.pseudoElement && a.effect?.getComputedTiming().endTime !== Infinity && a.effect?.target?.contains(document.querySelector(arguments[0])))), 150))"""


def clicar_em(p, seletor):
    """
    Clica onde a peça parou: a proporção do vídeo e um download que entra ou sai da fila ainda empurram a tela.
    Se ela andou entre medir e clicar, o clique caiu em outro lugar: mede de novo.
    Num item da biblioteca, o botão de tocar cobre a capa: vale o item inteiro.
    O círculo de marcar só recebe o clique com o ponteiro já em cima: nele, a capa não vale.
    """
    for _ in range(3):
        p.esperar(PARADA, seletor)
        p.js("""const alvo = document.querySelector(arguments[0]); window.acertou = false;
            addEventListener('click', e => { const r = alvo.getBoundingClientRect();
                window.acertou = e.clientX >= r.left && e.clientX <= r.right && e.clientY >= r.top && e.clientY <= r.bottom && (alvo.matches('.item-marcar') ? alvo : alvo.closest('.item') ?? alvo).contains(e.target); }, {capture: true, once: true});""", seletor)
        clicar(p, *p.js(MEIO, seletor))
        if p.js("return window.acertou"):
            return
    ponteiro = p.js("return ['hover: hover', 'hover: none', 'pointer: fine', 'pointer: coarse', 'pointer: none'].filter(m => matchMedia(`(${m})`).matches)")
    pytest.fail(f"O clique não chega a {seletor}. O navegador informa {ponteiro}.")


# O centro de cada controle visível tem de ser dele: área ampliada de um vizinho não pode ficar por cima.
COBERTOS = """
const raiz = document.querySelector('dialog[open], .tela:popover-open, .painel-flutuante:popover-open') ?? document.body, cobertos = [];
let vistos = 0;
for (const e of raiz.querySelectorAll('button, a[href], input, select, summary')) {
    const r = e.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
    if (e.disabled || !e.checkVisibility({visibilityProperty: true}) || getComputedStyle(e).pointerEvents === 'none' || e.closest('[inert], .sr-only')) continue;
    if (r.width < 4 || r.height < 4 || x < 0 || y < 0 || x >= innerWidth || y >= innerHeight) continue;
    const alvo = document.elementFromPoint(x, y);
    vistos++;
    if (!e.contains(alvo) && ![...(e.labels ?? [])].some(rotulo => rotulo.contains(alvo))) cobertos.push(`${e.id || e.className} sob ${alvo?.id || alvo?.className}`);
}
return [vistos, cobertos];"""


@pytest.mark.parametrize("largura,altura", [(1760, 980), (390, 844)])
def test_todo_controle_visivel_recebe_o_clique(tmp_path, largura, altura):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=largura, altura=altura) as (p, base):
        repo = app.state.runtime.repositorio
        for formato, titulo in (("mp3-320", "Faixa"), ("mp4-1080", "Filme")):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, formato), titulo=titulo), tmp_path)
        abrir(p, base)
        p.esperar(PRONTA)
        assert p.js(COBERTOS)[1] == []
        for tela, minimo in (("configuracoes", 6), ("ajuda", 1), ("notificacoes", 1)):
            p.js("const b = document.querySelector(arguments[0]); b.scrollIntoView({block: 'center', behavior: 'instant'}); b.click()", f"#abrir-{tela}")
            p.esperar("const t = document.querySelector(arguments[0]); return t.matches(':popover-open') && getComputedStyle(t).opacity === '1'", f"#{tela}")
            vistos, cobertos = p.js(COBERTOS)
            assert (vistos >= minimo, cobertos) == (True, []), tela
            p.js("document.querySelector(arguments[0]).hidePopover()", f"#{tela}")
            p.esperar("return !document.querySelector(arguments[0]).checkVisibility()", f"#{tela}")


def test_abre_no_inicio_e_a_marca_volta_a_ele_sem_parar_a_musica(tmp_path):
    """Nada se escolhe sozinho ao abrir; minimizar não repete a música na mesa; a marca não recarrega a página."""
    chromium()
    amostra = tmp_path / "amostra.mp3"
    gerar("-f", "lavfi", "-i", "sine=frequency=440:duration=60", "-c:a", "libmp3lame", str(amostra))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        org = RepositorioBiblioteca(repo)
        for n in range(3):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}"), tmp_path, amostra.read_bytes())
        filmes = [concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo=f"Filme {n}"), tmp_path)[0] for n in range(3)]
        org.organizar([UUID(i) for i in filmes[:2]], titulo="Curtas")
        abrir(p, base)
        foco = "return document.querySelector('#mesa').dataset.foco === arguments[0]"
        p.esperar("return document.querySelectorAll('.item').length === 6 && " + PRONTA[7:])
        assert p.js("return [document.querySelector('#mesa').dataset.foco, document.querySelector('#detalhes').hidden, document.querySelectorAll('[aria-current=true]').length]") == ["vazia", True, 0]
        assert p.js("return ['#origens', '#mesa-formato', '#mesa-destino'].every(s => document.querySelector(s).checkVisibility())")

        clicar_em(p, "#biblioteca-lista-audio .item:nth-child(2) .botao-tocar")
        p.esperar(foco, "player")
        p.esperar("return !document.querySelector('#player-midia audio').paused")
        p.js("window.mesmaPagina = true")
        # Minimizada, a música fica só na barra.
        clicar_em(p, "#player-minimizar")
        p.esperar(foco, "vazia")
        assert p.js("return document.querySelector('#detalhes').hidden && !document.querySelector('#player').hidden")
        clicar_em(p, "#player-minimizar")
        p.esperar(foco, "player")

        # Coleção de vídeos: o botão da peça toca o primeiro, com os outros dela ao lado.
        clicar_em(p, ".biblioteca-grupo-tocar")
        p.esperar("return Boolean(document.querySelector('#player-midia video'))")
        assert p.js("return document.querySelectorAll('#player-seguir li').length") == 2
        clicar_em(p, "#biblioteca-lista-audio .item:nth-child(2) .botao-tocar")
        p.esperar("return document.querySelector('#player-midia audio')?.paused === false")

        clicar_em(p, "#biblioteca-tipos [data-tipo=audio]")
        p.esperar("return document.querySelectorAll('.item').length === 3 && " + PRONTA[7:])
        clicar_em(p, "#biblioteca-lista .item:not([data-no-player]) .item-titulo")
        p.esperar(foco, "detalhes")
        clicar_em(p, ".marca")
        p.esperar(foco, "vazia")
        p.esperar("return document.querySelectorAll('.item').length === 6 && document.querySelector('#biblioteca-tipos [aria-pressed=true]').dataset.tipo === ''")
        assert p.js("return window.mesmaPagina && !document.querySelector('#player-midia audio').paused && document.activeElement.id === 'url-media'")

        # De dentro de uma coleção, também: e o Voltar do navegador não a reabre.
        clicar_em(p, ".biblioteca-grupo-abrir")
        p.esperar(PRONTA + " && !document.querySelector('#biblioteca-caminho').hidden")
        p.esperar(foco, "vazia")
        clicar_em(p, ".marca")
        p.esperar(foco, "vazia")
        p.esperar("return document.querySelectorAll('.item').length === 6 && document.querySelector('#biblioteca-caminho').hidden && history.state === null")
        assert p.js("return window.errosExecucao") == []


def test_menu_do_arquivo_tem_as_acoes_da_mesa(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme"), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca .item').length === 1 && " + PRONTA[7:])
        abertos = "return [...document.querySelectorAll('.menu:popover-open .menu-item:not([hidden])')].map(i => i.textContent.trim())"
        p.js("document.querySelector('#biblioteca .item .item-acoes > .botao-icone').click()")
        assert p.js(abertos) == ["Reproduzir", "Pôr em coleção", "Editar nome e artista", "Abrir pasta de downloads", "Selecionar", "Excluir"]
        # Sem nenhuma coleção, o caminho é criar a primeira.
        clicar_em(p, ".menu:popover-open [data-acao=colecao]")
        p.esperar("return document.querySelector('#organizar-biblioteca-titulo')?.textContent === 'Criar coleção'")
        p.js("const c = document.querySelector('dialog[open] input'); c.value = 'Curtas'; c.dispatchEvent(new Event('input', {bubbles: true}))")
        p.js(CLICAR, "Criar coleção")
        p.esperar("return document.querySelectorAll('.biblioteca-grupo').length === 1 && " + PRONTA[7:])
        p.js("document.querySelector('#biblioteca .item .item-acoes > .botao-icone').click()")
        clicar_em(p, ".menu:popover-open [data-acao=tocar]")
        p.esperar("return Boolean(document.querySelector('#player-midia video'))")
        assert p.js("return window.errosExecucao") == []


def test_editar_nome_e_artista(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for titulo in ("Komiku - Opening", "Segunda"):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=titulo), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.item').length === 2 && " + PRONTA[7:])
        nomes = "return [...document.querySelectorAll('#biblioteca .item[data-id]')].map(i => [i.querySelector('.item-titulo').textContent, i.querySelector('.item-autoria')?.textContent].join('/')).sort()"
        campos = "return [...document.querySelectorAll('dialog[open] .campo')].map(c => c.value)"
        escrever = "const c = document.querySelectorAll('dialog[open] .campo')[arguments[0]]; c.value = arguments[1]; c.dispatchEvent(new Event('input', {bubbles: true}))"
        p.js("[...document.querySelectorAll('.item')].find(i => i.textContent.includes('Opening')).id = 'alvo'")
        clicar_em(p, "#alvo .item-titulo")
        p.esperar("return document.querySelector('#detalhes-titulo').textContent === 'Opening'")
        # Pelo lápis da mesa: o nome já vem dividido, e a mudança aparece nos dois lados.
        clicar_em(p, "#detalhes-editar")
        p.esperar("return Boolean(document.querySelector('dialog[open]'))")
        assert p.js(campos) == ["Opening", "Komiku"]
        assert p.js("return [...document.querySelectorAll('dialog[open] button')].filter(b => b.checkVisibility()).map(b => b.textContent)") == ["Voltar", "Salvar"]
        p.js(escrever, 0, "Abertura")
        p.js(CLICAR, "Salvar")
        p.esperar("return document.querySelector('#detalhes-titulo').textContent === 'Abertura' && " + PRONTA[7:])
        # A consulta periódica pode tomar o lugar da que veio com a edição: a lista muda quando ela responder.
        esperar(lambda: p.js(nomes) == ["Abertura/Komiku", "Segunda/YouTube"], descricao="A lista não mostrou o nome novo.")
        # F2 na peça, e a volta ao nome da origem.
        p.js("document.querySelector('#alvo').focus()")
        teclar(p, "F2", 113)
        p.esperar("return Boolean(document.querySelector('dialog[open]'))")
        p.js(CLICAR, "Usar o nome original")
        assert p.js(campos) == ["Opening", "Komiku"]
        p.js(CLICAR, "Salvar")
        p.esperar("return document.querySelector('#detalhes-titulo').textContent === 'Opening' && " + PRONTA[7:])
        assert all(r.nome is None for r in repo.listar())
        # O mesmo artista para os dois; cada um fica com o seu nome.
        p.js("document.querySelectorAll('.item .item-marcar').forEach(m => m.click())")
        clicar_em(p, "#selecao-artista")
        p.esperar("return Boolean(document.querySelector('dialog[open]'))")
        p.js(escrever, 0, "Trilha")
        p.js(CLICAR, "Salvar")
        p.esperar("return document.querySelector('#detalhes-autoria').textContent === 'Trilha' && " + PRONTA[7:])
        esperar(lambda: p.js(nomes) == ["Opening/Trilha", "Segunda/Trilha"], descricao="A lista não mostrou o artista novo.")
        assert p.js("return window.errosExecucao") == []


def test_listas_de_escolha_no_desenho_do_programa(tmp_path):
    """A lista do seletor abre pelo mouse e pelo teclado, e a de sugestões não tira o foco do campo nem fecha o diálogo."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    aberta = "return Boolean(document.querySelector('.lista-opcoes:popover-open'))"
    ordem = "return [document.querySelector('#biblioteca-ordem').value, document.activeElement.id, document.querySelector('.lista-opcoes:popover-open') === null]"
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for titulo in ("Komiku - Opening", "Josh Woodward - Show Me", "Sem autor"):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=titulo), tmp_path)
        abrir(p, base)
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelectorAll('.item').length === 3 && " + PRONTA[7:])
        clicar_em(p, "#biblioteca-ordem")
        p.esperar(aberta)
        # A ordem da coleção não aparece fora de uma; a escolhida vem marcada e com o foco.
        assert p.js("return [...document.querySelectorAll('.lista-opcoes [role=option]')].map(o => [o.textContent, o.ariaSelected])") == [
            ["Mais recentes", "true"], ["Nome (A–Z)", "false"], ["Maior tamanho", "false"]]
        assert p.js("return document.activeElement.textContent") == "Mais recentes"
        clicar_em(p, ".lista-opcoes [role=option]:nth-child(2)")
        p.esperar("return document.querySelector('.item .item-titulo').textContent === 'Show Me' && " + PRONTA[7:])
        assert p.js(ordem) == ["nome", "biblioteca-ordem", True]
        # O segundo clique no seletor fecha a lista, sem abrir outra.
        clicar_em(p, "#biblioteca-ordem")
        p.esperar(aberta)
        clicar_em(p, "#biblioteca-ordem")
        assert p.js(ordem) == ["nome", "biblioteca-ordem", True]
        # Pelo teclado: abre, a letra leva à opção, Esc desiste e Enter escolhe.
        teclar(p, "ArrowDown", 40)
        p.esperar(aberta)
        teclar(p, "m", 77, "m")
        assert p.js("return document.activeElement.textContent") == "Mais recentes"
        teclar(p, "Escape", 27)
        assert p.js(ordem) == ["nome", "biblioteca-ordem", True]
        teclar(p, "Enter", 13, "\r")
        p.esperar(aberta)
        teclar(p, "End", 35)
        teclar(p, "Enter", 13, "\r")
        assert p.js(ordem) == ["tamanho", "biblioteca-ordem", True]
        p.js("return new Promise(r => setTimeout(r, 300))")
        p.esperar(PRONTA)

        # Sugestões de artista: sem acento nem maiúscula, escolhidas pela seta.
        p.js("[...document.querySelectorAll('.item')].find(i => i.textContent.includes('Sem autor')).id = 'alvo'; document.querySelector('#alvo').focus()")
        teclar(p, "F2", 113)
        p.esperar("return Boolean(document.querySelector('dialog[open]'))")
        clicar_em(p, "dialog[open] label:nth-of-type(2) .campo")
        p.esperar(aberta)
        assert p.js("return [...document.querySelectorAll('.lista-opcoes:popover-open [role=option]')].map(o => o.textContent).sort()") == ["Josh Woodward", "Komiku"]
        teclar(p, "Escape", 27)
        assert p.js("return [document.querySelector('.lista-opcoes:popover-open') === null, Boolean(document.querySelector('dialog[open]'))]") == [True, True]
        for letra in "JO":
            teclar(p, letra, ord(letra), letra)
        p.esperar(aberta)
        teclar(p, "ArrowDown", 40)
        teclar(p, "Enter", 13, "\r")
        assert p.js("return [document.activeElement.value, document.querySelector('.lista-opcoes:popover-open') === null, Boolean(document.querySelector('dialog[open]'))]") == [
            "Josh Woodward", True, True]
        assert p.js("return window.errosExecucao") == []


def test_ctrl_z_desfaz_a_exclusao_logo_depois_de_confirmar(tmp_path):
    """O aviso promete Ctrl+Z: o foco não pode parar na busca, onde a tecla é do campo."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(3):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo=f"Filme {n}"), tmp_path)
        abrir(p, base)
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=video]').click()")
        quantos = "return document.querySelectorAll('.biblioteca-lista .item').length === arguments[0] && " + PRONTA[7:]
        p.esperar(quantos, 3)
        # Pelo botão, o círculo aparece também onde não há mouse, e continua à vista depois de excluir.
        clicar_em(p, "#biblioteca-selecionar")
        for pelo_teclado in (True, False):
            clicar_em(p, ".biblioteca-lista .item-marcar")
            p.esperar("return Boolean(document.querySelector('#selecao-excluir').closest('[data-visivel]'))")
            if pelo_teclado:
                teclar(p, "Delete", 46)
            else:
                clicar_em(p, "#selecao-excluir")
            p.esperar("return Boolean(document.querySelector('dialog[open] button[type=submit]'))")
            clicar_em(p, "dialog[open] button[type=submit]")
            p.esperar(quantos, 2)
            assert p.js("return document.activeElement.id") != "buscar-biblioteca"
            p.cdp("Input.dispatchKeyEvent", {"type": "rawKeyDown", "key": "z", "windowsVirtualKeyCode": 90, "modifiers": 2})
            p.cdp("Input.dispatchKeyEvent", {"type": "keyUp", "key": "z", "windowsVirtualKeyCode": 90, "modifiers": 2})
            p.esperar(quantos, 3)


def test_texto_que_nao_e_link_recebe_a_mensagem_do_programa(tmp_path):
    """Sem o balão do navegador, que vem no idioma dele e por cima das plataformas."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        abrir(p, base)
        p.js("const c = document.querySelector('#url-media'); c.focus(); c.value = 'isto não é link'; c.dispatchEvent(new Event('input'))")
        teclar(p, "Enter", 13, "\r")
        p.esperar("return document.querySelector('#mensagens').textContent.includes('Isto não é um link')")
        assert p.js("return [document.activeElement.id, document.querySelector('#mesa').dataset.foco, document.querySelector('#url-media').value]") == ["url-media", "vazia", "isto não é link"]
        # Biblioteca vazia: o alto da folha é o mesmo de quando há mídia, com a busca.
        assert p.js("return document.querySelector('.campo-busca').offsetWidth > 120")


def test_dialogo_das_configuracoes_abre_no_clique_e_devolve_o_foco(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        abrir(p, base)
        for botao in ("#transferir-biblioteca", "#procurar-movidos"):
            clicar_em(p, "#abrir-configuracoes")
            p.esperar("return document.querySelector('#configuracoes').matches(':popover-open')")
            clicar_em(p, botao)
            p.esperar("return Boolean(document.querySelector('dialog[open]')) && !document.querySelector('#configuracoes').matches(':popover-open')")
            teclar(p, "Escape", 27)
            p.esperar("return !document.querySelector('dialog[open]') && document.activeElement.id === 'abrir-configuracoes'")


def test_escolha_entre_janela_e_aba(tmp_path, monkeypatch):
    from mediaflow.services.infraestrutura import janela
    chromium()
    navegador = ["chromium"]
    monkeypatch.setattr(janela, "comando_do_navegador", lambda: navegador)
    dados = tmp_path / "dados"
    app = criar_app(dados, token=TOKEN, fabrica=SupervisorBiblioteca)
    abertas = "return document.querySelector('#configuracoes').matches(':popover-open')"
    chave = "const c = document.querySelector('#abrir-em-janela'); return "
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        abrir(p, base)
        clicar_em(p, "#abrir-configuracoes")
        p.esperar(abertas)
        p.esperar(chave + "c.checked && !c.disabled")
        clicar_em(p, "#abrir-em-janela")
        p.esperar("return document.querySelector('#abertura-estado').textContent.includes('aba do navegador')")
        assert not janela.janela_preferida(dados)
        clicar_em(p, "#abrir-em-janela")
        p.esperar("return document.querySelector('#abertura-estado').textContent.includes('janela própria')")
        assert janela.janela_preferida(dados)
        # Com outro navegador padrão, a chave explica por que não funciona.
        teclar(p, "Escape", 27)
        p.esperar("return !document.querySelector('#configuracoes').matches(':popover-open')")
        navegador = None
        clicar_em(p, "#abrir-configuracoes")
        p.esperar(chave + "!c.checked && c.disabled")
        assert "navegador padrão" in p.js("return document.querySelector('#abertura-estado').textContent")


def test_acoes_da_mesa_fora_do_filtro_aberto(tmp_path):
    """O vídeo escolhido continua na mesa com a aba Áudios aberta: excluir e pôr em coleção valem para ele."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo="Faixa"), tmp_path)
        _, arquivo = concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme"), tmp_path)
        abrir(p, base)
        p.esperar("return Boolean(document.querySelector('.item[data-tipo=video]')) && " + PRONTA[7:])
        p.js("document.querySelector('.item[data-tipo=video]').click()")
        p.esperar("return document.querySelector('#detalhes-titulo').textContent === 'Filme'")
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista .item').length === 1 && " + PRONTA[7:])

        p.js("document.querySelector('#detalhes-colecao').click()")
        p.js("[...document.querySelectorAll('.menu:popover-open [data-acao=criar]')][0].click()")
        p.esperar("return !!document.querySelector('dialog[open] input')")
        p.js("const c = document.querySelector('dialog[open] input'); c.value = 'Da mesa'; c.dispatchEvent(new Event('input', {bubbles: true}))")
        p.js(CLICAR, "Criar coleção")
        # As coleções não estão na tela: um aviso diz que deu certo.
        p.esperar("return document.querySelector('#mensagens').textContent.includes('Coleção criada')")
        assert p.js("return fetch('/api/biblioteca/grupos').then(r => r.json()).then(d => d.itens.map(g => [g.titulo, g.videos, g.audios]))") == [["Da mesa", 1, 0]]

        # Enquanto a coleção termina de ser criada, o clique não vale.
        p.esperar("""if (!document.querySelector('dialog[open]')) document.querySelector('#detalhes-excluir').click();
            return document.querySelector('#confirmar-exclusao-titulo')?.textContent === 'Excluir arquivo?'""")
        assert "Filme" in p.js("return document.querySelector('dialog[open]').textContent")
        p.js(CLICAR, "Excluir")
        p.esperar("return document.querySelector('#detalhes').hidden")
        p.esperar("return fetch('/api/biblioteca').then(r => r.json()).then(d => d.total === 1)", timeout=20)
        assert not arquivo.exists()
        assert p.js("return window.errosExecucao") == []


def test_consulta_igual_nao_deixa_o_aviso_preso(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo="Faixa"), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelector('#biblioteca-status').textContent === '1 arquivo'")
        # Um espaço não muda a busca: a resposta é a mesma que já está na tela.
        p.js("const b = document.querySelector('#buscar-biblioteca'); b.value = ' '; b.dispatchEvent(new Event('input'))")
        assert p.js("return document.querySelector('#biblioteca-status').textContent") == "Consultando biblioteca…"
        p.esperar(PRONTA + " && document.querySelector('#biblioteca-status').textContent === '1 arquivo'")


def test_fila_sobrevive_a_pausa_e_a_exclusao(tmp_path):
    """Retomar pela biblioteca não desfaz a fila, e "A seguir" abre a faixa escrita na linha mesmo depois de a fila encolher."""
    chromium()
    som = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        ids = {}
        for n in range(5):
            ids[n] = concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n}", duracao=30), tmp_path, som)[0]
        abrir(p, base)
        p.js("document.querySelector('#biblioteca-tipos [data-tipo=audio]').click()")
        p.esperar("return document.querySelectorAll('#biblioteca-lista > li').length === 5 && " + PRONTA[7:])
        # Da mais recente (4) à mais antiga (0): começa pela segunda.
        tocar = f"#biblioteca-lista [data-id='{ids[3]}'] .botao-tocar"
        p.js("document.querySelector(arguments[0]).click()", tocar)
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'player' && document.querySelector('#titulo-player').textContent === 'Faixa 3'")
        assert p.js(SEGUINTES) == ["Faixa 2", "Faixa 1", "Faixa 0"]

        # Pausar e retomar pela própria música na biblioteca, com cliques de verdade.
        if p.js("return document.querySelector('#player-midia audio').paused"):
            clicar_em(p, "#player-alternar")
        p.esperar("return !document.querySelector('#player-midia audio').paused")
        for parada in (True, False):
            p.esperar("return document.querySelector(arguments[0]).title === arguments[1]", tocar, "Pausar" if parada else "Reproduzir")
            clicar_em(p, tocar)
            p.esperar("return document.querySelector('#player-midia audio').paused === arguments[0]", parada)
        assert p.js(SEGUINTES) == ["Faixa 2", "Faixa 1", "Faixa 0"]
        assert p.js("return !document.querySelector('#player-proxima').hidden")

        # Esc não tira da mesa os dados e as ações da música que toca.
        p.js("document.activeElement.blur()")
        teclar(p, "Escape", 27)
        assert p.js("return document.querySelector('#detalhes-excluir').checkVisibility()")

        # A primeira da fila sai: as posições mudam, as linhas de "A seguir" continuam as mesmas.
        p.js("document.querySelector(arguments[0]).click(); document.querySelector('#selecao-excluir').click()", f"#biblioteca-lista [data-id='{ids[4]}'] .item-marcar")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js(CLICAR, "Excluir")
        p.esperar("return document.querySelector('#player-estado').textContent === 'Faixa 1 de 4'", timeout=20)
        assert p.js(SEGUINTES) == ["Faixa 2", "Faixa 1", "Faixa 0"]
        p.js(PROXIMA)
        p.esperar("return document.querySelector('#titulo-player').textContent === 'Faixa 2'")
        assert p.js(SEGUINTES) == ["Faixa 1", "Faixa 0"]
        # Os controles do sistema recebem o nome e a capa da faixa.
        assert p.js("const m = navigator.mediaSession.metadata; return [m.title, m.artwork[0].src.endsWith(arguments[0] + '/capa')]", ids[2]) == ["Faixa 2", True]
        # A próxima está saindo: já não é a próxima. Com "Desfazer", volta ao lugar.
        p.js("document.querySelector(arguments[0]).click(); document.querySelector('#selecao-excluir').click()", f"#biblioteca-lista [data-id='{ids[1]}'] .item-marcar")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js(CLICAR, "Excluir")
        esperar(lambda: p.js(SEGUINTES) == ["Faixa 0"], descricao="A excluída continuou na fila.")
        p.js("[...document.querySelectorAll('.aviso-desfazer button')].find(b => b.textContent.includes('Desfazer')).click()")
        esperar(lambda: p.js(SEGUINTES) == ["Faixa 1", "Faixa 0"], descricao="A faixa não voltou para a fila.")
        assert p.js("return window.errosExecucao") == []


def test_teclado_e_clique_em_tela_cheia(tmp_path):
    chromium()
    filme = tmp_path / "amostra.mp4"
    gerar("-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=30", "-c:v", "libx264", "-pix_fmt", "yuv420p", str(filme))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(2):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-804"), titulo=f"Filme {n}", duracao=30), tmp_path, filme.read_bytes())
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca .item').length === 2 && " + PRONTA[7:])
        p.js("document.querySelector('#biblioteca .item').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes'")
        clicar_em(p, "#detalhes-tocar")
        pausado = "return document.querySelector('#player-midia video')?.paused === arguments[0]"
        cheia = "return Boolean(document.fullscreenElement) === arguments[0]"
        p.esperar(pausado, False)
        clicar_em(p, "#player-tela-cheia")
        p.esperar(cheia, True)
        p.esperar("return document.activeElement.tagName === 'VIDEO'")
        teclar(p, " ", 32, " ")
        p.esperar(pausado, True)
        # Caps Lock ligado não desliga o atalho.
        teclar(p, "K", 75, "K")
        p.esperar(pausado, False)
        # Um clique vale uma vez: ou do navegador, ou do MediaFlow.
        clicar(p, 800, 400)
        p.esperar(pausado, True)
        teclar(p, "f", 70, "f")
        p.esperar(cheia, False)
        # O foco volta para onde estava antes da tela cheia.
        p.esperar("return document.activeElement.id === 'player-tela-cheia'")
        # O outro vídeo sai da biblioteca: não fica em "Mais vídeos".
        assert p.js(SEGUINTES) == ["Filme 0"]
        p.js("document.querySelector('.biblioteca-lista .item:not([data-no-player]) .item-marcar').click(); document.querySelector('#selecao-excluir').click()")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js(CLICAR, "Excluir")
        p.esperar("return document.querySelector('#player-seguir').hidden", timeout=20)
        assert p.js("return window.errosExecucao") == []


@pytest.mark.parametrize("resposta", ["new Promise(() => {})", "Promise.reject(new TypeError('recusado'))"])
def test_sem_tela_cheia_o_video_ocupa_a_janela(tmp_path, resposta):
    """Dentro de outro programa, o pedido de tela cheia pode ser recusado ou nunca ter resposta."""
    chromium()
    filme = tmp_path / "amostra.mp4"
    gerar("-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=30", "-c:v", "libx264", "-pix_fmt", "yuv420p", str(filme))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-804"), titulo="Filme", duracao=30), tmp_path, filme.read_bytes())
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca .item').length === 1 && " + PRONTA[7:])
        p.js(f"Element.prototype.requestFullscreen = () => {resposta}")
        p.js("document.querySelector('#biblioteca .item').click()")
        p.esperar("return document.querySelector('#mesa').dataset.foco === 'detalhes'")
        clicar_em(p, "#detalhes-tocar")
        p.esperar("return document.querySelector('#player-midia video')?.paused === false")
        ocupa = """const v = document.querySelector('#player-midia video'), r = v.getBoundingClientRect();
            return (r.width === innerWidth && r.height === innerHeight && v.controls && document.querySelector('#sair-da-janela').checkVisibility()) === arguments[0]"""
        clicar_em(p, "#player-tela-cheia")
        p.esperar(ocupa, True)
        assert p.js("return document.activeElement.tagName") == "VIDEO"
        clicar_em(p, "#sair-da-janela")
        p.esperar(ocupa, False)
        assert p.js("const v = document.querySelector('#player-midia video'); return [v.controls, v.hasAttribute('popover'), document.activeElement.id]") == [
            False, False, "player-tela-cheia"]
        # O atalho entra e sai, e Esc também sai.
        for sair in (("f", 70, "f"), ("Escape", 27, "")):
            teclar(p, "f", 70, "f")
            p.esperar(ocupa, True)
            teclar(p, *sair)
            p.esperar(ocupa, False)
        # O próximo da sequência herda o elemento, sem devolver o botão de tela cheia que não responde.
        teclar(p, "f", 70, "f")
        p.esperar(ocupa, True)
        assert "nofullscreen" in p.js("return document.querySelector('#player-midia video').getAttribute('controlslist')")
        assert p.js("return window.errosExecucao") == []


def test_qualidade_e_pasta_se_escolhem_no_proprio_rodape(tmp_path):
    """Cada um abre a escolha dele, sem passar pelas Configurações."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        concluir(app.state.runtime.repositorio, app.state.runtime.repositorio.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Sem autor"), tmp_path)
        abrir(p, base)
        # Sem autor no nome, o cartão diz a plataforma.
        p.esperar("return document.querySelector('#biblioteca .item-autoria')?.textContent === 'YouTube'")
        salvo = "return JSON.parse(localStorage.getItem('mediaflow.formatoPadrao'))"
        assert p.js("return document.querySelector('#mesa-formato').value") == "mp4-1080" and p.js(salvo) is None
        clicar_em(p, "#mesa-formato")
        p.esperar("return document.querySelectorAll('.lista-opcoes:popover-open [role=option]').length === 8")
        assert not p.js("return document.querySelector('#configuracoes').matches(':popover-open')")
        p.js("[...document.querySelectorAll('.lista-opcoes:popover-open [role=option]')].find(o => o.textContent.includes('720p')).click()")
        assert p.js(salvo) == {"tipo": "mp4", "altura": 720}
        # Uma medida que não está na lista, salva numa consulta, também aparece.
        p.js("localStorage.setItem('mediaflow.formatoPadrao', JSON.stringify({tipo: 'mp4', altura: 1152})); location.reload()")
        p.esperar("return document.querySelector('#mesa-formato')?.value === 'mp4-1152' && " + PRONTA[7:])

        nova = tmp_path / "Outra pasta"
        nova.mkdir()
        p.esperar("return document.querySelector('#mesa-destino').textContent !== ''")
        campo = "const c = document.querySelector('dialog[open] input'); c.value = arguments[0]; document.querySelector('dialog[open] [type=submit]').click()"
        clicar_em(p, "#mesa-pasta")
        p.esperar("return Boolean(document.querySelector('dialog[open] input'))")
        # Caminho que não serve: a janela volta com o que foi escrito.
        p.js(campo, "relativo")
        p.esperar("return document.querySelector('dialog[open] input')?.value === 'relativo'")
        p.js(campo, str(nova))
        p.esperar("return document.querySelector('#mesa-destino').title === arguments[0] && !document.querySelector('dialog[open]')", str(nova))
        assert p.js("return document.activeElement.id") == "mesa-pasta" and p.js("return window.errosExecucao") == []


def test_item_de_playlist_cancelado_nao_vira_concluido(tmp_path):
    """Com a playlist recolhida, o item que parou não vem na fila: o m só fica aceso com o que chegou."""
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        abrir(p, base)
        p.js("window.chegadas = 0; const m = document.querySelector('#mesa-traco'); new MutationObserver(() => { if (m.matches('[data-chegou]')) chegadas += 1; }).observe(m, {attributes: true})")
        grupo = RegistroGrupo(uuid4(), "youtube", "PLteste", "https://www.youtube.com/playlist?list=PLteste", "Lista", None, None, 1, "mp3-320", datetime.now(UTC))
        _, (registro,) = repo.criar_grupo(grupo, [ItemGrupo(TarefaDownload.criar(YT, "mp3-320"), 1, "Parada")])
        registro = repo.transicionar(registro.tarefa.id, registro.versao, E.PREPARANDO)
        p.esperar("return document.querySelector('#mesa-traco').matches('[data-baixando]') && document.querySelector('#fila-lista-andamento .item-titulo')?.textContent === 'Parada'")
        repo.transicionar(registro.tarefa.id, registro.versao, E.FALHOU, erro="Sem conexão")
        p.esperar("return !document.querySelector('#mesa-traco').matches('[data-baixando], [data-chegou]')")
        assert p.js("return window.chegadas") == 0


def test_musica_escolhida_segue_ate_o_fim_da_lista(tmp_path):
    """A tela carrega de 24 em 24; a fila não pode acabar na última carregada."""
    chromium()
    som = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(30):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n:02}", duracao=30), tmp_path, som)
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme"), tmp_path)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('#biblioteca-lista-audio > li').length === 6 && " + PRONTA[7:])
        clicar_em(p, "#biblioteca-lista-audio .item:nth-child(2) .botao-tocar")
        titulo = "return document.querySelector('#titulo-player').textContent === arguments[0]"
        p.esperar(titulo, "Faixa 28")
        p.esperar("return document.querySelector('#player-estado').textContent === 'Faixa 2 de 30'")
        fila = "return [document.querySelector('.fila-posicao').textContent, document.querySelector('#player-seguir strong').textContent, document.querySelector('.rolo').scrollTop]"
        assert p.js(fila) == ["2 de 30", "Faixa 29", 52]
        # Só as linhas à vista e algumas de folga existem; rolando, dá para chegar à última.
        assert p.js("return document.querySelectorAll('#player-seguir li').length") < 25
        p.js("document.querySelector('.rolo').scrollTop = 1e6")
        p.esperar("return [...document.querySelectorAll('#player-seguir strong')].at(-1).textContent === 'Faixa 00'")
        # Quem está olhando outra parte da fila não é puxado de volta quando a música muda.
        x, y = p.js("const r = document.querySelector('.rolo').getBoundingClientRect(); return [r.x + 80, r.y + 20]")
        p.cdp("Input.dispatchMouseEvent", {"type": "mouseMoved", "x": x, "y": y})
        p.js("document.querySelector('#player-proxima').click()")
        p.esperar(titulo, "Faixa 27")
        assert p.js("return document.querySelector('.rolo').scrollTop") > 1000
        clicar_em(p, ".fila-posicao")
        p.esperar("return document.querySelector('.rolo').scrollTop === 104")
        p.js("document.querySelector('#player-anterior').click()")
        p.esperar(titulo, "Faixa 28")
        # Pelo teclado: as setas andam, End vai à última e Enter toca.
        p.js("document.querySelector('#player-seguir [aria-current]').focus()")
        teclar(p, "End", 35)
        assert p.js("return document.activeElement.querySelector('strong').textContent") == "Faixa 00"
        teclar(p, "Home", 36)
        teclar(p, "ArrowDown", 40)
        assert p.js("return document.activeElement.querySelector('strong').textContent") == "Faixa 28"
        # Ampliada, a lista fica com o lugar da capa.
        antes = p.js("return document.querySelector('.rolo').clientHeight")
        clicar_em(p, "#player-ampliar-fila")
        assert p.js("return document.querySelector('.rolo').clientHeight") > antes + 200
        clicar_em(p, "#player-ampliar-fila")
        for n in range(27, -1, -1):
            assert p.js("return document.querySelector('#player-proxima').disabled") is False
            assert len(p.js(SEGUINTES)) >= min(n + 1, 3)
            p.js("document.querySelector('#player-proxima').click()")
            p.esperar(titulo, f"Faixa {n:02}")
        assert p.js("return document.querySelector('#player-proxima').disabled")
        p.esperar("return document.querySelector('#player-estado').textContent === 'Faixa 30 de 30'")
        assert p.js("return window.errosExecucao") == []


def test_aleatorio_e_repeticao(tmp_path):
    """O sorteio leva a lista inteira, não só o que a tela carregou; desligado, volta a ordem dela."""
    chromium()
    som = amostra(tmp_path)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1366, altura=768) as (p, base):
        repo = app.state.runtime.repositorio
        for n in range(30):
            concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp3-320"), titulo=f"Faixa {n:02}", duracao=30), tmp_path, som)
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme"), tmp_path)
        da_lista = [f"Faixa {n:02}" for n in range(29, -1, -1)]
        abrir(p, base)
        titulo = "return document.querySelector('#titulo-player').textContent"
        estado = "return document.querySelector('#player-estado').textContent"
        ligados = "return ['aleatorio', 'repeticao'].map(n => document.querySelector('#player-' + n).hasAttribute('data-ligado'))"
        tocando = "const a = document.querySelector('#player-midia audio'); return a?.readyState >= 2 && !a.paused"
        # Uma mensagem só: a nova fica no lugar da anterior.
        mensagem = "const m = [...document.querySelectorAll('#mensagens > :not([data-saindo])')]; return m.length === 1 && m[0].textContent.includes(arguments[0])"

        clicar_em(p, "#biblioteca-aleatorio")
        esperar(lambda: p.js(estado) == "Faixa 1 de 30", descricao="A lista inteira não entrou no sorteio.")
        assert p.js(ligados) == [True, False]
        # Mesmo num notebook, dá para ver a próxima.
        assert p.js("return document.querySelector('#player-seguir li').checkVisibility()")
        sorteadas = [p.js(titulo)]
        while not p.js("return document.querySelector('#player-proxima').disabled"):
            seguinte = p.js(SEGUINTES)[0]
            p.js("document.querySelector('#player-proxima').click()")
            assert p.js(titulo) == seguinte
            sorteadas.append(seguinte)
        assert sorted(sorteadas, reverse=True) == da_lista and sorteadas != da_lista

        # Repetindo todas, depois da última vem a primeira: nenhuma linha fica apagada, como as que já passaram.
        teclar(p, "r", 82, "r")
        assert p.js("return document.querySelector('#player-repeticao').ariaLabel") == "Repetindo todas"
        assert p.js(SEGUINTES) == [] and p.js("return document.querySelectorAll('#player-seguir [data-passou]').length") == 0
        p.esperar(tocando)
        p.js("const a = document.querySelector('#player-midia audio'); a.currentTime = a.duration - .3")
        esperar(lambda: p.js(titulo) == sorteadas[0], descricao="Acabou a última e a primeira não veio.")
        p.js("document.querySelector('#player-anterior').click()")
        assert p.js(titulo) == sorteadas[-1]
        # Sem o aleatório, a que toca volta ao lugar dela na lista.
        p.esperar(tocando)
        teclar(p, "s", 83, "s")
        lugar = da_lista.index(sorteadas[-1])
        assert p.js(titulo) == sorteadas[-1] and p.js(tocando)
        # A lista só desenha o que está à vista: as próximas aparecem quando ela rola até a que toca.
        def no_lugar():
            depois = p.js(SEGUINTES)
            return depois == da_lista[lugar + 1:][:len(depois)] and bool(depois) == (lugar < 29)
        esperar(no_lugar, descricao="As próximas não seguiram a ordem da lista.")
        esperar(lambda: p.js(estado) == f"Faixa {lugar + 1} de 30", descricao="A posição na lista não voltou.")

        # Só esta faixa: chega ao fim e recomeça.
        clicar_em(p, "#player-repeticao")
        assert p.js("return document.querySelector('#player-repeticao').ariaLabel") == "Repetindo esta faixa"
        p.js("const a = document.querySelector('#player-midia audio'); a.currentTime = a.duration - .3")
        p.esperar("const a = document.querySelector('#player-midia audio'); return a.currentTime > .1 && a.currentTime < 5 && !a.paused")
        assert p.js(titulo) == sorteadas[-1]
        # Passar para outra mantém a repetição nela. Depois da última da lista não há próxima.
        outra = "anterior" if lugar == len(da_lista) - 1 else "proxima"
        p.js(f"document.querySelector('#player-{outra}').click()")
        assert p.js("return document.querySelector('#player-midia audio').loop") and p.js(titulo) != sorteadas[-1]
        # Na barra os botões não cabem, e o atalho avisa.
        p.js("document.querySelector('#player-minimizar').click()")
        assert p.js("return document.querySelectorAll('.player-modo:not([hidden])').length") == 0
        teclar(p, "s", 83, "s")
        p.esperar(mensagem, "Ordem aleatória ligada")
        teclar(p, "s", 83, "s")
        p.esperar(mensagem, "Ordem aleatória desligada")
        p.js("document.querySelector('#player-minimizar').click()")

        # Uma música escolhida com o aleatório ligado toca primeiro; "Tocar tudo" segue a ordem da tela.
        p.js("document.querySelector('#player-aleatorio').click()")
        p.js("document.querySelector('#biblioteca-lista-audio .item:not([data-no-player]) .botao-tocar').click()")
        assert p.js(ligados) == [True, True]
        esperar(lambda: p.js(estado) == "Faixa 1 de 30", descricao="A escolhida não abriu a fila sorteada.")
        p.js("document.querySelector('#biblioteca-tocar-tudo').click()")
        esperar(lambda: p.js(ligados) == [False, True], descricao="Tocar tudo não desligou o aleatório.")
        assert p.js(titulo) == da_lista[0] and p.js(SEGUINTES)[:6] == da_lista[1:7]
        # Num vídeo, os dois botões saem.
        p.js("document.querySelector('#biblioteca-lista-video .botao-tocar').click()")
        p.esperar("return document.querySelector('#player').dataset.tipo === 'video'")
        assert p.js("return document.querySelectorAll('.player-modo:not([hidden])').length") == 0
        assert p.js("return window.errosExecucao") == []


def test_video_continua_de_onde_parou(tmp_path):
    chromium()
    filme = tmp_path / "filme.mp4"
    gerar("-f", "lavfi", "-i", "color=c=navy:s=160x90:r=2", "-t", "90", "-c:v", "libx264", "-preset", "ultrafast", "-g", "2", "-movflags", "+faststart", str(filme))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(YT, "mp4-1080"), titulo="Filme", duracao=90), tmp_path, filme.read_bytes())
        abrir(p, base)
        p.esperar(PRONTA)
        video = "document.querySelector('#player-midia video')"
        tocar = "#biblioteca .item .botao-tocar"
        clicar_em(p, tocar)
        p.esperar(f"return {video}?.readyState >= 2 && !{video}.paused")
        assert p.js("return document.querySelector('#player-retomada').hidden")
        p.js(f"{video}.currentTime = 45")
        p.esperar(f"return {video}.currentTime > 45.2")
        p.js("document.querySelector('#player .fechar-dialogo').click()")
        # A capa mostra até onde foi, o botão e os detalhes dizem o ponto.
        assert p.js("return [document.querySelector('#biblioteca .item').hasAttribute('data-visto'), document.querySelector('#biblioteca .item .botao-tocar').title, document.querySelector('#detalhes-retomada p').innerText.replace(/\\s+/g, ' ')]") == [True, "Continuar de 0:45", "Parou em 0:45"]

        p.js("location.reload()")
        p.esperar("return document.querySelectorAll('#biblioteca .item[data-visto]').length === 1 && " + PRONTA[7:])
        clicar_em(p, tocar)
        p.esperar(f"return {video}?.currentTime >= 45")
        assert p.js("return document.querySelector('#player-retomada').innerText.startsWith('Continuando de 0:45')")
        clicar_em(p, "#player-retomada button")
        p.esperar(f"return {video}.currentTime < 5 && document.querySelector('#player-retomada').hidden")
        # Visto até o fim: da próxima vez, começa do início.
        p.js(f"{video}.currentTime = 89")
        p.esperar(f"return {video}.ended")
        p.js("document.querySelector('#player .fechar-dialogo').click()")
        assert p.js("return document.querySelector('#biblioteca .item').hasAttribute('data-visto')") is False
        assert p.js("return window.errosExecucao") == []


def test_legendas_do_video(tmp_path):
    """O botão só existe com legenda; a escolha passa para o próximo vídeo, mesmo em outra variante do idioma."""
    chromium()
    filme = tmp_path / "filme.mp4"
    gerar("-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=30", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(filme))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1366, altura=768) as (p, base):
        repo = app.state.runtime.repositorio
        grupo = RegistroGrupo(uuid4(), "youtube", "PLcurso", "https://www.youtube.com/playlist?list=PLcurso", "Curso", None, None, 3, "mp4-720", datetime.now(UTC))
        _, aulas = repo.criar_grupo(grupo, [ItemGrupo(TarefaDownload.criar(f"https://www.youtube.com/watch?v=aula{n:07}", "mp4-720"), n, f"Aula {n}", duracao=30) for n in range(1, 4)])
        for r, idiomas in zip(aulas, (("pt-BR", "en"), ("pt",), ())):
            concluir(repo, r, tmp_path, filme.read_bytes())
            origem = tmp_path / f"legendas-{r.tarefa.id.hex}"
            origem.mkdir()
            for idioma in idiomas:
                (origem / f"legenda.{idioma}.vtt").write_text(f"WEBVTT\n\n00:00.000 --> 00:30.000\nTexto em {idioma}\n")
            app.state.legendas.guardar(r.tarefa.id, origem)
        abrir(p, base)
        abrir_grupo(p, "Curso")
        p.esperar("return document.querySelectorAll('.biblioteca-lista .item').length === 3 && " + PRONTA[7:])
        na_tela = "const v = document.querySelector('#player-midia video'); return [...v.textTracks].filter(t => t.mode === 'showing').flatMap(t => [...t.activeCues ?? []].map(c => c.text))"
        botao = "return document.querySelector('#player-legendas')?.title ?? null"

        def ate(script, valor, descricao):
            esperar(lambda: p.js(script) == valor, descricao=descricao)

        clicar_em(p, "#biblioteca-tocar-grupo")
        ate(botao, "Legendas: desligadas (C)", "O botão não apareceu.")
        assert p.js(na_tela) == []
        # Os comandos continuam numa linha só, dentro da mesa.
        assert p.js("""const m = document.querySelector('#mesa').getBoundingClientRect(), r = [...document.querySelectorAll('.player-comandos button')].filter(b => b.offsetWidth).map(b => b.getBoundingClientRect());
            return new Set(r.map(x => Math.round(x.top + x.height / 2))).size === 1 && r.every((x, i) => x.left >= m.left && x.right <= m.right && (!i || x.left >= r[i - 1].right - 1))""")
        clicar_em(p, "#player-legendas")
        aberto = "return [...document.querySelectorAll('.menu:popover-open [role=menuitemradio]')].map(e => [e.textContent, e.ariaChecked])"
        assert p.js(aberto) == [["Sem legenda", "true"], ["Português (Brasil)", "false"], ["Inglês", "false"]]
        clicar_em(p, ".menu:popover-open [data-acao='legenda-pt-BR']")
        ate(na_tela, ["Texto em pt-BR"], "A legenda escolhida não apareceu.")
        teclar(p, "c", 67, "c")
        ate(na_tela, [], "A tecla C não desligou a legenda.")
        teclar(p, "c", 67, "c")
        ate(na_tela, ["Texto em pt-BR"], "A tecla C não voltou à legenda escolhida.")
        # Os controles do navegador, em tela cheia, também mudam a escolha.
        p.js("for (const t of document.querySelector('#player-midia video').textTracks) t.mode = t.language === 'en' ? 'showing' : 'disabled'")
        ate(botao, "Legendas: Inglês (C)", "A escolha feita nos controles do navegador não chegou ao botão.")
        clicar_em(p, "#player-legendas")
        clicar_em(p, ".menu:popover-open [data-acao='legenda-pt-BR']")

        p.js("document.querySelector('#player-proxima').click()")
        ate(na_tela, ["Texto em pt"], "A escolha não passou para o próximo vídeo.")
        assert p.js(botao) == "Legendas: Português (C)"
        p.js("document.querySelector('#player-proxima').click()")
        p.esperar("return document.querySelector('#titulo-player').textContent === 'Aula 3' && document.querySelector('#player-midia video').readyState >= 1")
        assert p.js(botao) is None and p.js("return document.querySelectorAll('#player-midia track').length") == 0
        # Um vídeo sem legenda no meio não apaga a escolha.
        p.js("document.querySelector('#player-anterior').click()")
        ate(na_tela, ["Texto em pt"], "A escolha se perdeu depois de um vídeo sem legenda.")
        p.js("location.reload()")
        p.esperar("return document.querySelectorAll('.biblioteca-lista .item').length > 0 && " + PRONTA[7:])
        assert p.js("return localStorage.getItem('mediaflow:legenda')") == "pt-BR"
        assert p.js("return window.errosExecucao") == []


def test_videos_da_colecao_tocam_em_sequencia(tmp_path):
    """Na ordem da playlist, com a escolha de parar; a tela cheia atravessa a troca. Fora da coleção, um vídeo por vez."""
    chromium()
    filme = tmp_path / "filme.mp4"
    gerar("-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=30", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "10", "-movflags", "+faststart", str(filme))
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1760, altura=980) as (p, base):
        repo = app.state.runtime.repositorio
        grupo = RegistroGrupo(uuid4(), "youtube", "PLcurso", "https://www.youtube.com/playlist?list=PLcurso", "Curso", None, None, 5, "mp4-720", datetime.now(UTC))
        _, aulas = repo.criar_grupo(grupo, [ItemGrupo(TarefaDownload.criar(f"https://www.youtube.com/watch?v=aula{n:07}", "mp4-720"), n, f"Aula {n}", duracao=30) for n in range(1, 6)])
        # Os downloads terminam fora de ordem.
        for r in (aulas[1], aulas[0], aulas[4], aulas[2], aulas[3]):
            concluir(repo, r, tmp_path, filme.read_bytes())
        abrir(p, base)
        abrir_grupo(p, "Curso")
        p.esperar("return document.querySelectorAll('.biblioteca-lista .item').length === 5 && " + PRONTA[7:])
        assert p.js("return [document.querySelector('#biblioteca-ordem').value, ...[...document.querySelectorAll('.biblioteca-lista .item-titulo')].map(e => e.textContent)]") == [
            "colecao", "Aula 1", "Aula 2", "Aula 3", "Aula 4", "Aula 5"]
        tocando = """const v = document.querySelector('#player-midia video');
            return document.querySelector('#titulo-player').textContent === arguments[0] && v.readyState >= 2 && !v.paused && !v.ended"""
        acabar = "const v = document.querySelector('#player-midia video'); v.currentTime = v.duration - .2"
        cartao = "const c = document.querySelector('#player-contagem'); return c.checkVisibility() && c.querySelector('strong').textContent === arguments[0]"

        clicar_em(p, "#biblioteca-tocar-grupo")
        p.esperar(tocando, "Aula 1")
        assert p.js(SEGUINTES) == ["Aula 2", "Aula 3", "Aula 4", "Aula 5"]
        assert p.js("return [document.querySelector('#player-estado').textContent, document.querySelector('#player-proxima').title, document.querySelector('#player-recuar').checkVisibility()]") == ["Vídeo 1 de 5", "Próximo vídeo", True]
        # Cancelar para ali; tocar de novo e deixar acabar oferece outra vez.
        p.js(acabar)
        p.esperar(cartao, "Aula 2")
        clicar_em(p, "#player-contagem .botao-texto")
        assert p.js("return [document.querySelector('#player-contagem').hidden, document.querySelector('#player-estado').textContent, document.activeElement.id]") == [True, "Reprodução concluída", "player-alternar"]
        p.js(acabar)
        clicar_em(p, "#player-alternar")
        p.esperar(cartao, "Aula 2")
        # A oferecida sai da biblioteca: a vez passa para a outra, mesmo enquanto dá para desfazer.
        p.js("document.querySelector(arguments[0]).click(); document.querySelector('#selecao-excluir').click()", f"[data-id='{aulas[1].tarefa.id}'] .item-marcar")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        p.js(CLICAR, "Excluir")
        p.esperar(cartao, "Aula 3")
        # Sem ninguém cancelar, ela começa sozinha.
        p.esperar(tocando, "Aula 3", timeout=20)
        # Em tela cheia, o cartão aparece por cima do vídeo e ela não fecha na troca.
        clicar_em(p, "#player-tela-cheia")
        p.esperar("return Boolean(document.fullscreenElement)")
        p.js(acabar)
        p.esperar(cartao, "Aula 4")
        assert p.js("return document.querySelector('#contagem-cheia').contains(document.activeElement)")
        clicar_em(p, "#player-contagem .botao")
        p.esperar(tocando, "Aula 4")
        assert p.js("return document.fullscreenElement === document.querySelector('#player-midia video')")
        p.js("document.exitFullscreen()")
        p.esperar("return !document.fullscreenElement && !document.querySelector('#player-midia video').controls")
        # Na barra não cabe o cartão: a próxima começa logo. A última não puxa nada.
        p.js("document.querySelector('#player-minimizar').click()")
        p.js(acabar)
        p.esperar(tocando, "Aula 5")
        p.js(acabar)
        p.esperar("return document.querySelector('#player-midia video').ended")
        assert p.js("return document.querySelector('#player-contagem').hidden && document.querySelector('#player-proxima').disabled")

        # Fora da coleção, os outros ficam à mão, e nenhum começa sozinho.
        p.js("document.querySelector('#player .fechar-dialogo').click(); document.querySelector('#biblioteca-voltar').click()")
        p.esperar(PRONTA + " && document.querySelector('#biblioteca-caminho').hidden")
        assert p.js("return [document.querySelector('#biblioteca-ordem').value, document.querySelector('#biblioteca-ordem [value=colecao]').hidden]") == ["recentes", True]
        clicar_em(p, "#biblioteca .item .botao-tocar")
        p.esperar("return document.querySelector('#player-midia video')?.readyState >= 2")
        assert p.js("return document.querySelector('#player-seguir-titulo').textContent") == "Mais vídeos"
        p.js(acabar)
        p.esperar("return document.querySelector('#player-midia video').ended")
        assert p.js("return document.querySelector('#player-contagem').hidden && document.querySelector('#player-proxima').hidden")
        assert p.js("return window.errosExecucao") == []


# A origem responde na página: cada vídeo com o próprio nome, e um deles fora do ar.
ORIGEM = """
const midia = arguments[0], original = window.fetch;
window.pedidos = [];
window.fetch = (url, opcoes) => {
    const json = (corpo, status = 200) => Promise.resolve(new Response(JSON.stringify(corpo), {status, headers: {'Content-Type': 'application/json'}}));
    if (String(url).startsWith('/api/media/previa')) return json(null);
    if (String(url) !== '/api/media/info') return original(url, opcoes);
    const id = /[\\w-]{11}$/.exec(JSON.parse(opcoes.body).url)[0];
    pedidos.push(id);
    if (id === 'foradoarrrr') return json({detail: 'Este vídeo foi removido ou está indisponível.'}, 502);
    return json({...midia, id, url: `https://www.youtube.com/watch?v=${id}`, titulo: `Vídeo ${id}`, miniatura: null});
};"""
COLAR = """
const dados = new DataTransfer(); dados.setData('text', arguments[0]);
const alvo = arguments[1] ? document.querySelector(arguments[1]) : document.body;
if (arguments[1]) alvo.focus(); else document.activeElement.blur();
alvo.dispatchEvent(new ClipboardEvent('paste', {clipboardData: dados, bubbles: true, cancelable: true}));"""
FOCO = "return document.querySelector('#mesa').dataset.foco === arguments[0]"


def link(video):
    return f"https://www.youtube.com/watch?v={video}"


def test_link_repetido_avisa_e_abre_o_arquivo(tmp_path):
    from test_navegador_qualidades import MIDIA
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1280, altura=680) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(link("tenhoestevd"), "mp3-320"), titulo="Já tenho", duracao=30), tmp_path)
        concluir(repo, repo.criar(TarefaDownload.criar(link("outrovideo1"), "mp3-320"), titulo="Outra faixa", duracao=30), tmp_path)
        abrir(p, base)
        p.js(ORIGEM, MIDIA)
        p.js(COLAR, "https://youtu.be/tenhoestevd")
        p.esperar("return !document.querySelector('#media-ja-tem').hidden && !document.querySelector('#adicionar-fila').disabled")
        assert p.js("return document.querySelector('#media-ja-tem span').textContent").replace("\xa0", " ") == "Já está na biblioteca em MP3 320 kbps"
        # Janela baixa: o aviso não cobre as escolhas, e o botão de baixar não cobre a fita.
        p.esperar("const c = document.querySelector('.mesa-corpo'); return c.scrollHeight <= c.clientHeight")
        assert p.js(COBERTOS)[1] == []

        # Escolher um cartão mostra o cartão; Esc devolve a consulta.
        clicar_em(p, "#biblioteca-lista-audio .item:nth-child(1) .item-titulo")
        p.esperar(FOCO, "detalhes")
        assert p.js("return document.querySelector('#detalhes-titulo').textContent") == "Outra faixa"
        teclar(p, "Escape", 27)
        p.esperar(FOCO, "consulta")
        assert p.js("return document.querySelector('#url-media').value") == "https://youtu.be/tenhoestevd"

        clicar_em(p, "#media-ja-tem button")
        p.esperar(FOCO, "detalhes")
        p.esperar("return document.activeElement.id === 'detalhes-tocar'")
        assert p.js("return [document.querySelector('#detalhes-titulo').textContent, document.querySelector('#url-media').value]") == ["Já tenho", ""]
        # Link novo: sem aviso, e a consulta volta à frente do que estava escolhido.
        p.js(COLAR, link("videonovo01"))
        p.esperar("return !document.querySelector('#adicionar-fila').disabled")
        assert p.js(FOCO, "consulta")
        assert p.js("return document.querySelector('#media-ja-tem').hidden")
        p.js("document.querySelector('#adicionar-fila').click()")
        p.esperar("return document.querySelectorAll('.fila .item').length === 1")
        # Nada baixava: o cartão do andamento é a resposta, sem outro aviso por cima.
        assert p.js("return document.querySelector('#mensagens').innerText.includes('Adicionado à fila')") is False
        assert p.js("return window.errosExecucao") == []


def test_varios_links_colados_vao_para_a_fila_em_ordem(tmp_path):
    from test_navegador_qualidades import MIDIA
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path) as (p, base):
        repo = app.state.runtime.repositorio
        concluir(repo, repo.criar(TarefaDownload.criar(link("tenhoestevd"), "mp4-1080"), titulo="Já tenho", duracao=30), tmp_path)
        abrir(p, base)
        p.js(ORIGEM, MIDIA)
        linhas = "[...document.querySelectorAll('.varios-links li')]"
        consultados = "return !document.querySelector('.varios-links [role=status]').textContent.startsWith('Consultando')"
        texto = "\n".join(["Para baixar:", link("primeiro001"), link("tenhoestevd") + ",", "https://youtu.be/primeiro001",
                           link("foradoarrrr"), "https://www.youtube.com/playlist?list=PLteste1234567890", link("ultimo00001")])

        # O campo juntaria as linhas: colado nele, também abre a lista, e o campo fica vazio.
        p.js(COLAR, texto, "#url-media")
        p.esperar(consultados)
        assert p.js("return document.querySelector('#url-media').value") == ""
        assert p.js(f"return {linhas}.map(l => l.querySelector('input').checked)") == [True, False, False, False, False, True]
        motivos = p.js(f"return {linhas}.map(l => l.querySelector('small').textContent)")
        assert motivos[1].startswith("Já está na biblioteca em MP4 1080p")
        assert motivos[2:5] == ["O mesmo link apareceu duas vezes", "Este vídeo foi removido ou está indisponível.",
                                "É uma playlist: cole este link sozinho para escolher os vídeos"]
        assert p.js(COBERTOS)[1] == []
        # Esc desiste de todos.
        teclar(p, "Escape", 27)
        p.esperar("return !document.querySelector('.varios-links')")
        assert p.js("return fetch('/api/downloads').then(r => r.json()).then(d => d.filter(t => t.estado === 'pendente').length)") == 0

        p.js(COLAR, texto)
        p.esperar(consultados)
        p.js("[...document.querySelectorAll('.varios-links [role=group] button')].find(b => b.textContent === 'Áudio').click()")
        # Em áudio, aquele vídeo ainda não está na biblioteca.
        assert p.js(f"return {linhas}[1].querySelector('input').checked")
        p.js(f"{linhas}[1].querySelector('input').click()")
        assert p.js("return document.querySelector('.varios-links .botao').textContent") == "Baixar 2"
        p.js("document.querySelector('.varios-links .botao').click()")
        p.esperar("return !document.querySelector('.varios-links') && document.querySelectorAll('.fila .item').length === 2")
        fila = p.js("return fetch('/api/downloads').then(r => r.json()).then(d => d.filter(t => t.estado === 'pendente').map(t => [t.criado_em, t.titulo, t.formato_id, t.duracao]))")
        fila = [t[1:] for t in sorted(fila)]
        assert [t[0] for t in fila] == ["Vídeo primeiro001", "Vídeo ultimo00001"]
        assert all(t[1].startswith(("mp3-", "m4a-")) and t[2] == 60 for t in fila)

        # Baixar antes de a consulta terminar: espera cada uma, e o que já se tem fica de fora, com aviso.
        p.js(COLAR, "\n".join([link("tenhoestevd"), *(link(f"lote{n:07}") for n in range(31))]))
        assert p.js("return document.querySelector('.varios-links').innerText.includes('Cabem 30 por vez. Cole os outros 2 depois.')")
        p.js("document.querySelector('.varios-links .botao').click()")
        # São 31 envios, um depois do outro: num computador ocupado, passam dos 15 segundos de costume.
        p.esperar("return !document.querySelector('.varios-links')", timeout=60)
        assert p.js("return fetch('/api/downloads').then(r => r.json()).then(d => d.filter(t => t.estado === 'pendente').length)") == 31
        assert p.js("return document.querySelector('#mensagens').innerText.includes('Um dos links já estava na biblioteca')")

        # Um link só no meio de um recado: consulta direto, sem lista.
        p.js(COLAR, f"Olha este: {link('sozinho0001')} muito bom", "#url-media")
        assert p.js("return [document.querySelector('#url-media').value, !!document.querySelector('.varios-links')]") == [link("sozinho0001"), False]
        assert p.js("return window.errosExecucao") == []
