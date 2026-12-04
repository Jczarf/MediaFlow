// Biblioteca: concluídos (inclusive arquivados) na coluna principal. Busca, tipo, origem e ordem no
// servidor; lista ou grade; "Carregar mais" ao rolar; seleção com Ctrl/Shift+clique e exclusão com Desfazer.
import { obterBiblioteca, obterOrigens, abrirDestino, excluirDaBiblioteca } from "./api.js";
import { formatarContagem } from "./formatacao.js";
import { criarItem, atualizarItem } from "./biblioteca-item.js";
import { avisarComDesfazer } from "./avisos.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";

const POR_PAGINA = 24;
const INTERVALO_REVALIDACAO_MS = 15_000;
export const LIMITE_EXCLUSAO = 100;
// Em "Todos", sem busca nem origem: amostra de cada tipo, com "Ver todos".
const POR_SECAO = 6;
const PREFERENCIAS = "mediaflow:biblioteca";
const ORDENS = new Set(["recentes", "nome", "tamanho"]);
const TIPOS = new Set(["", "video", "audio"]);

function lerPreferencias() {
    try {
        const salvas = JSON.parse(localStorage.getItem(PREFERENCIAS) ?? "{}");
        return {
            modo: salvas.modo === "grade" ? "grade" : "lista",
            ordem: ORDENS.has(salvas.ordem) ? salvas.ordem : "recentes",
            tipo: TIPOS.has(salvas.tipo) ? salvas.tipo : "",
        };
    } catch { return {modo: "lista", ordem: "recentes", tipo: ""}; }
}

function digitando(alvo) {
    return alvo instanceof HTMLElement && (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
}

export function tipoDe(tarefa) {
    return tarefa.formato_id?.startsWith("mp3-") ? "audio" : "video";
}

/** Troca de filtro ou de exibição com transição de vista, quando o navegador tem e o movimento é permitido. */
function comTransicao(mudar) {
    const reduzido = matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (!document.startViewTransition || reduzido || document.hidden) { mudar(); return; }
    document.startViewTransition(mudar);
}

export function inicializarBiblioteca({tocar = () => {}, emReproducao = () => false, encerrarReproducao = () => {}} = {}) {
    const $ = id => document.getElementById(id);
    const secao = $("biblioteca");
    const lista = $("biblioteca-lista");
    const secoes = Object.fromEntries(["video", "audio"].map(nome => [nome, {
        caixa: $(`biblioteca-secao-${nome}`), lista: $(`biblioteca-lista-${nome}`),
        contagem: $(`biblioteca-contagem-${nome}`), todos: $(`biblioteca-todos-${nome}`),
    }]));
    const listas = [lista, secoes.video.lista, secoes.audio.lista];
    // Totais por tipo quando a tela está em seções; null na lista única.
    let porTipo = null;
    const status = $("biblioteca-status");
    const busca = $("buscar-biblioteca");
    const mais = $("biblioteca-mais");
    const ferramentas = $("biblioteca-ferramentas");
    const barra = $("barra-selecao");
    let {modo, ordem, tipo} = lerPreferencias();
    let origem = "";
    let paginas = 1;
    let total = 0;
    let ultimos = [];
    let assinatura = "";
    const itens = new Map();
    // Ordem na tela (ids), para Shift+clique e "Selecionar todos".
    let naTela = [];
    const selecionados = new Set();
    let ancora = null;
    let contextoPendente = true;
    // Excluídos à espera do "Desfazer": fora da tela, arquivos ainda no lugar.
    const ocultos = new Set();

    function salvarPreferencias() {
        try { localStorage.setItem(PREFERENCIAS, JSON.stringify({modo, ordem, tipo})); } catch { /* armazenamento indisponível */ }
    }

    for (const l of listas) l.dataset.modo = modo;
    $("biblioteca-modo-lista").setAttribute("aria-pressed", String(modo === "lista"));
    $("biblioteca-modo-grade").setAttribute("aria-pressed", String(modo === "grade"));
    $("biblioteca-ordem").value = ordem;
    for (const botao of $("biblioteca-tipos").querySelectorAll("button")) {
        botao.setAttribute("aria-pressed", String(botao.dataset.tipo === tipo));
    }

    function marcarEstado(r) {
        const marcado = selecionados.has(r.li.dataset.id);
        r.li.setAttribute("aria-selected", String(marcado));
        r.marcar.setAttribute("aria-checked", String(marcado));
        r.menu.item("selecionar").lastChild.textContent = marcado ? "Desmarcar" : "Selecionar";
    }

    function atualizarSelecao() {
        for (const id of [...selecionados]) if (!itens.has(id)) selecionados.delete(id);
        for (const r of itens.values()) marcarEstado(r);
        const n = selecionados.size;
        if (n > 0) secao.dataset.selecionando = ""; else delete secao.dataset.selecionando;
        $("selecao-contagem").textContent = n === 1 ? "1 selecionado" : `${formatarContagem(n)} selecionados`;
        const todos = naTela.length > 0 && naTela.every(id => selecionados.has(id));
        $("selecao-todos").textContent = todos ? "Desmarcar todos" : "Selecionar exibidos";
        const excluirBotao = $("selecao-excluir");
        excluirBotao.disabled = contextoPendente || n > LIMITE_EXCLUSAO;
        excluirBotao.title = n > LIMITE_EXCLUSAO ? "Selecione até 100 arquivos por exclusão" : "Excluir (Delete)";
        if (n > LIMITE_EXCLUSAO) $("selecao-contagem").textContent += " · máximo 100 por exclusão";
        if (n > 0) { barra.dataset.visivel = ""; barra.inert = false; }
        else {
            if (barra.contains(document.activeElement)) busca.focus({preventScroll: true});
            delete barra.dataset.visivel; barra.inert = true;
        }
    }

    function alternar(id) {
        if (contextoPendente || !itens.has(id)) return;
        if (selecionados.has(id)) selecionados.delete(id); else selecionados.add(id);
        ancora = id;
        atualizarSelecao();
    }

    function selecionarFaixa(id) {
        if (contextoPendente) return;
        const inicio = naTela.indexOf(ancora);
        const fim = naTela.indexOf(id);
        if (inicio < 0 || fim < 0) { alternar(id); return; }
        for (const atual of naTela.slice(Math.min(inicio, fim), Math.max(inicio, fim) + 1)) selecionados.add(atual);
        atualizarSelecao();
    }

    function limparSelecao() {
        selecionados.clear();
        ancora = null;
        atualizarSelecao();
    }

    function redesenhar() {
        if (contextoPendente) return;
        assinatura = "";
        renderizar({itens: ultimos, total}, busca.value.trim());
    }

    function confirmarExclusao(n, reproduzindo) {
        return new Promise(resolver => {
            const dialogo = document.createElement("dialog");
            dialogo.className = "painel-dialogo confirmacao";
            const titulo = document.createElement("h2");
            titulo.id = "confirmar-exclusao-titulo";
            titulo.textContent = n === 1 ? "Excluir arquivo?" : `Excluir ${formatarContagem(n)} arquivos?`;
            dialogo.setAttribute("aria-labelledby", titulo.id);
            const texto = document.createElement("p");
            texto.textContent = "Os itens selecionados serão removidos da biblioteca e do armazenamento do MediaFlow. Você poderá desfazer antes da confirmação automática." +
                (reproduzindo ? " A reprodução deste arquivo será encerrada se a exclusão for efetivada." : "");
            const acoes = document.createElement("p");
            acoes.className = "acoes-linha";
            const voltar = document.createElement("button");
            voltar.type = "button"; voltar.className = "botao-secundario"; voltar.textContent = "Voltar";
            const confirmar = document.createElement("button");
            confirmar.type = "button"; confirmar.className = "botao botao-perigo"; confirmar.textContent = "Excluir";
            acoes.append(voltar, confirmar);
            dialogo.append(titulo, texto, acoes);
            document.body.append(dialogo);
            const fechar = resposta => { dialogo.close(); dialogo.remove(); resolver(resposta); };
            voltar.addEventListener("click", () => fechar(false));
            confirmar.addEventListener("click", () => fechar(true));
            dialogo.addEventListener("cancel", e => { e.preventDefault(); fechar(false); });
            dialogo.showModal(); voltar.focus();
        });
    }

    /** Oculta o item imediatamente e adia a exclusão até expirar o prazo de desfazer. */
    async function excluir(ids) {
        if (contextoPendente || document.querySelector("#confirmar-exclusao-titulo")) return;
        const alvo = ids.filter(id => itens.has(id) && !ocultos.has(id));
        if (!alvo.length) return;
        if (alvo.length > LIMITE_EXCLUSAO) {
            mostrarMensagem({tipo: "aviso", titulo: "Seleção muito grande", texto: "Selecione até 100 arquivos por exclusão."});
            return;
        }
        const contexto = JSON.stringify([busca.value.trim(), origem, tipo, ordem]);
        const reproduzindo = emReproducao(alvo);
        if (alvo.length > 1 || reproduzindo) {
            if (!await confirmarExclusao(alvo.length, reproduzindo)) return;
            if (contextoPendente || contexto !== JSON.stringify([busca.value.trim(), origem, tipo, ordem])
                || alvo.some(id => !itens.has(id) || ocultos.has(id))) return;
        }
        for (const id of alvo) { ocultos.add(id); selecionados.delete(id); }
        redesenhar();
        avisarComDesfazer(alvo.length === 1 ? "Exclusão pendente" : `Exclusão pendente de ${formatarContagem(alvo.length)} itens`, {
            aoDesfazer: () => {
                for (const id of alvo) ocultos.delete(id);
                redesenhar();
            },
            aoConfirmar: async () => {
                try {
                    encerrarReproducao(alvo);
                    const r = await excluirDaBiblioteca(alvo, {keepalive: true});
                    if (r.falhas) {
                        mostrarMensagem({
                            tipo: "aviso", titulo: r.falhas === 1 ? "Não foi possível apagar um arquivo" : `Não foi possível apagar ${formatarContagem(r.falhas)} arquivos`,
                            texto: "O registro saiu da biblioteca. O arquivo pode ter sido alterado, estar em uso ou já não existir.",
                            acoes: [{rotulo: "Abrir pasta", aoEscolher: () => { abrirPasta(); }}],
                        });
                    }
                } catch (erro) {
                    mostrarErro("Não foi possível excluir", erro);
                } finally {
                    for (const id of alvo) ocultos.delete(id);
                    carregar();
                }
            },
        });
    }

    function renderizar({itens: recebidas, total: totalServidor}, termo) {
        const tarefas = recebidas.filter(t => !ocultos.has(t.id));
        const totalVisivel = Math.max(0, totalServidor - (recebidas.length - tarefas.length));
        const nova = JSON.stringify([termo, origem, tipo, ordem, paginas, porTipo, totalVisivel, tarefas.map(t => [t.id, t.titulo, t.arquivo_url, t.tamanho_bytes, t.duracao, t.grupo_titulo, t.finalizado_em])]);
        if (nova === assinatura) return;
        assinatura = nova;
        status.textContent = totalVisivel > 0
            ? `${formatarContagem(totalVisivel)} ${totalVisivel === 1 ? "arquivo" : "arquivos"}`
            : termo ? "Nenhum arquivo corresponde à busca."
            : origem ? "Nenhum arquivo desta origem."
            : tipo ? `Nenhum ${tipo === "audio" ? "áudio" : "vídeo"} na biblioteca.`
            : "Nenhum download concluído ainda.";
        if (totalVisivel > tarefas.length && tarefas.length > 0) status.textContent += ` · ${formatarContagem(tarefas.length)} exibidos`;
        if (totalVisivel === 0 && !termo && !origem && !tipo) secao.dataset.vazia = ""; else delete secao.dataset.vazia;
        const contagem = $("biblioteca-contagem");
        contagem.hidden = totalVisivel === 0;
        contagem.textContent = formatarContagem(totalVisivel);
        mais.hidden = porTipo !== null || recebidas.length >= totalServidor;
        const ids = new Set(tarefas.map(t => t.id));
        for (const [id, r] of itens) {
            if (ids.has(id)) continue;
            const foco = document.activeElement;
            if (r.li.contains(foco) || r.menu.menu.contains(foco)) busca.focus({preventScroll: true});
            r.menu.remover(); r.li.remove(); itens.delete(id);
        }
        const foco = document.activeElement;
        const indices = new Map(listas.map(l => [l, 0]));
        for (const tarefa of tarefas) {
            let r = itens.get(tarefa.id);
            if (!r) {
                r = criarItem(tarefa.id, {
                    tocar: tarefa => { if (!contextoPendente) tocar(tarefa); }, abrirPasta, alternar, excluir, selecionarFaixa,
                    temAncora: () => Boolean(ancora),
                    emSelecao: () => selecionados.size > 0,
                });
                itens.set(tarefa.id, r);
            }
            const destino = porTipo ? secoes[tipoDe(tarefa)].lista : lista;
            const indice = indices.get(destino);
            if (destino.children[indice] !== r.li) destino.insertBefore(r.li, destino.children[indice] ?? null);
            indices.set(destino, indice + 1);
            atualizarItem(r, tarefa, termo);
            marcarEstado(r);
        }
        // Passar da lista única para as seções (ou voltar) move o item, e o navegador tira o foco dele.
        if (foco instanceof HTMLElement && secao.contains(foco) && foco !== document.activeElement) foco.focus({preventScroll: true});
        $("biblioteca-secoes").hidden = porTipo === null;
        lista.hidden = porTipo !== null;
        for (const [nome, s] of Object.entries(secoes)) {
            const escondidos = recebidas.filter(t => ocultos.has(t.id) && tipoDe(t) === nome).length;
            const n = Math.max(0, (porTipo?.[nome] ?? 0) - escondidos);
            s.caixa.hidden = n === 0;
            s.contagem.textContent = formatarContagem(n);
            s.todos.hidden = n <= POR_SECAO;
            s.todos.textContent = `Ver todos os ${formatarContagem(n)} ${nome === "audio" ? "áudios" : "vídeos"}`;
        }
        naTela = tarefas.map(t => t.id);
        atualizarSelecao();
    }

    async function abrirPasta() {
        try { await abrirDestino(); }
        catch (erro) { mostrarErro("Não foi possível abrir a pasta", erro); }
    }

    // O filtro de origem opera sobre a mesma biblioteca.
    const seletorOrigem = $("biblioteca-origem");
    obterOrigens().then(origens => {
        seletorOrigem.append(...origens.map(o => new Option(o.nome, o.id)));
    }).catch(() => {});

    // Ação do usuário sempre gera nova consulta; respostas antigas são descartadas.
    let sequencia = 0;
    let carregando = false;
    let ultimaConsulta = 0;
    function estadoContexto(pendente) {
        contextoPendente = pendente;
        for (const l of listas) l.inert = pendente;
        if (pendente) for (const r of itens.values()) { if (r.menu.menu.matches(":popover-open")) r.menu.menu.hidePopover(); }
        secao.setAttribute("aria-busy", String(pendente));
        mais.disabled = pendente;
        atualizarSelecao();
    }

    async function carregar({periodica = false, revalidar = false} = {}) {
        if (periodica && carregando) return;
        if (revalidar && Date.now() - ultimaConsulta < INTERVALO_REVALIDACAO_MS) return;
        ultimaConsulta = Date.now();
        const atual = ++sequencia;
        const termo = busca.value.trim();
        carregando = true;
        try {
            // Em seções só se houver os dois tipos; com um só, a lista única já basta.
            if (!tipo && !termo && !origem) {
                const [videos, audios] = await Promise.all(["video", "audio"].map(t =>
                    obterBiblioteca({pagina: 0, limite: POR_SECAO, tipo: t, ordem})));
                if (atual !== sequencia) return;
                if (videos.total && audios.total) {
                    const aplicar = () => {
                        if (atual !== sequencia) return;
                        estadoContexto(false);
                        porTipo = {video: videos.total, audio: audios.total};
                        ultimos = [...videos.itens, ...audios.itens];
                        total = videos.total + audios.total;
                        paginas = 1;
                        renderizar({itens: ultimos, total}, termo);
                    };
                    aplicar();
                    return;
                }
            }
            // Tudo o que já foi carregado volta junto, para a lista não encolher numa atualização.
            const respostas = await Promise.all(Array.from({length: paginas}, (_, pagina) =>
                obterBiblioteca({busca: termo, pagina, limite: POR_PAGINA, origem, tipo, ordem})));
            if (atual !== sequencia) return;
            const vistos = new Set();
            const novos = respostas.flatMap(r => r.itens).filter(t => !vistos.has(t.id) && vistos.add(t.id));
            const novoTotal = respostas[0]?.total ?? 0;
            const aplicar = () => {
                if (atual !== sequencia) return;
                ultimos = novos;
                total = novoTotal;
                paginas = Math.min(paginas, Math.max(1, Math.ceil(total / POR_PAGINA)));
                porTipo = null;
                estadoContexto(false);
                renderizar({itens: ultimos, total}, termo);
            };
            aplicar();
        } catch (erro) {
            if (atual === sequencia) { assinatura = ""; limparSelecao(); estadoContexto(true); status.textContent = "Biblioteca desatualizada. " + erro.message; }
        } finally {
            if (atual === sequencia) carregando = false;
        }
    }

    function recomecar() {
        clearTimeout(esperaBusca);
        esperaBusca = null;
        paginas = 1;
        limparSelecao();
        estadoContexto(true);
        status.textContent = "Consultando biblioteca…";
        carregar();
    }

    function carregarMais() {
        if (carregando || contextoPendente || mais.hidden) return;
        paginas += 1;
        carregar();
    }

    let esperaBusca = null;
    busca.addEventListener("input", () => {
        ++sequencia;
        carregando = true;
        paginas = 1;
        limparSelecao();
        estadoContexto(true);
        status.textContent = "Consultando biblioteca…";
        clearTimeout(esperaBusca);
        esperaBusca = setTimeout(() => { esperaBusca = null; carregar(); }, 180);
    });
    seletorOrigem.addEventListener("change", () => { origem = seletorOrigem.value; recomecar(); });
    $("biblioteca-ordem").addEventListener("change", evento => { ordem = evento.target.value; salvarPreferencias(); recomecar(); });
    function escolherTipo(novo) {
        tipo = novo;
        for (const b of $("biblioteca-tipos").querySelectorAll("button")) b.setAttribute("aria-pressed", String(b.dataset.tipo === tipo));
        salvarPreferencias();
        recomecar();
    }
    $("biblioteca-tipos").addEventListener("click", evento => {
        const botao = evento.target.closest("button[data-tipo]");
        if (botao && botao.dataset.tipo !== tipo) escolherTipo(botao.dataset.tipo);
    });
    for (const [nome, s] of Object.entries(secoes)) {
        s.todos.addEventListener("click", () => {
            escolherTipo(nome);
            // Transfere o foco ao filtro ativo quando a seção é removida.
            $("biblioteca-tipos").querySelector(`[data-tipo="${nome}"]`).focus({preventScroll: true});
            secao.scrollIntoView({block: "start", behavior: "instant"});
        });
    }
    for (const [id, valor] of [["biblioteca-modo-lista", "lista"], ["biblioteca-modo-grade", "grade"]]) {
        $(id).addEventListener("click", () => {
            if (modo === valor) return;
            modo = valor;
            $("biblioteca-modo-lista").setAttribute("aria-pressed", String(modo === "lista"));
            $("biblioteca-modo-grade").setAttribute("aria-pressed", String(modo === "grade"));
            salvarPreferencias();
            comTransicao(() => { for (const l of listas) l.dataset.modo = modo; });
        });
    }
    mais.addEventListener("click", carregarMais);
    // Ao chegar perto do fim da lista, a próxima página vem sozinha.
    if ("IntersectionObserver" in window) {
        new IntersectionObserver(entradas => {
            if (entradas.some(e => e.isIntersecting)) carregarMais();
        }, {rootMargin: "0px 0px 320px 0px"}).observe(mais);
    }
    $("abrir-pasta").addEventListener("click", abrirPasta);

    // Barra de seleção e atalhos (fora de campos de texto e com nenhum diálogo ou menu aberto).
    $("selecao-fechar").addEventListener("click", limparSelecao);
    $("selecao-excluir").addEventListener("click", () => excluir([...selecionados]));
    $("selecao-todos").addEventListener("click", () => {
        if (contextoPendente) return;
        const todos = naTela.every(id => selecionados.has(id));
        if (todos) selecionados.clear(); else naTela.forEach(id => selecionados.add(id));
        atualizarSelecao();
    });
    addEventListener("keydown", evento => {
        if (contextoPendente || document.querySelector("dialog[open], :popover-open:not(#mensagens)") || digitando(evento.target)) return;
        if ((evento.ctrlKey || evento.metaKey) && evento.key.toLowerCase() === "a" && naTela.length
            && (secao.contains(evento.target) || evento.target === document.body)) {
            evento.preventDefault();
            naTela.forEach(id => selecionados.add(id));
            atualizarSelecao();
        } else if (evento.key === "Delete" && selecionados.size > 0
            && (secao.contains(evento.target) || barra.contains(evento.target) || evento.target === document.body)) {
            evento.preventDefault();
            excluir([...selecionados]);
        } else if (evento.key === "Escape" && selecionados.size > 0) {
            limparSelecao();
        }
    });

    // Ferramentas presas ao topo ganham sombra quando a lista passa por baixo delas.
    let quadro = 0;
    addEventListener("scroll", () => {
        if (quadro) return;
        quadro = requestAnimationFrame(() => {
            quadro = 0;
            const estilo = getComputedStyle(ferramentas);
            const topo = parseFloat(estilo.top) || 0;
            const solta = estilo.position === "sticky"
                && ferramentas.getBoundingClientRect().top <= topo + 1 && secao.getBoundingClientRect().top < topo;
            if (solta) ferramentas.dataset.solta = ""; else delete ferramentas.dataset.solta;
        });
    }, {passive: true});

    estadoContexto(true);
    carregar();
    return {atualizar: ({revalidar = false} = {}) => carregar({periodica: true, revalidar})};
}
