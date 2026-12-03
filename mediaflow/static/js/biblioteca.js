// Biblioteca: concluídos (inclusive arquivados) na coluna principal. Busca, tipo, origem e ordem no
// servidor; lista ou grade; "Carregar mais" ao rolar; seleção com Ctrl/Shift+clique e exclusão com Desfazer.
import { obterBiblioteca, obterOrigens, abrirDestino, excluirDaBiblioteca } from "./api.js";
import { criarIconeOrigem } from "./origens.js";
import { descreverFormatoId, formatarBytes, formatarContagem, formatarRelativo } from "./formatacao.js";
import { criarMiniatura } from "./downloads.js";
import { criarMenu, icone } from "./menu.js";
import { rotuloTrecho } from "./trecho.js";
import { avisarComDesfazer } from "./avisos.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";

const POR_PAGINA = 24;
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

/** Título com o trecho buscado realçado, sem HTML vindo de fora. */
export function partesRealcadas(nome, termo) {
    const indice = termo ? nome.toLocaleLowerCase("pt-BR").indexOf(termo.toLocaleLowerCase("pt-BR")) : -1;
    if (indice < 0) return [nome, "", ""];
    return [nome.slice(0, indice), nome.slice(indice, indice + termo.length), nome.slice(indice + termo.length)];
}

function preencherTitulo(elemento, nome, termo) {
    const [antes, achado, depois] = partesRealcadas(nome, termo);
    if (!achado) { elemento.textContent = nome; return; }
    const realce = document.createElement("mark");
    realce.className = "realce";
    realce.textContent = achado;
    elemento.replaceChildren(antes, realce, depois);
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

export function inicializarBiblioteca({tocar = () => {}} = {}) {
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
    // Excluídos à espera do "Desfazer": fora da tela, arquivos ainda no lugar.
    const ocultos = new Set();

    function salvarPreferencias() {
        try { localStorage.setItem(PREFERENCIAS, JSON.stringify({modo, ordem, tipo})); } catch { /* armazenamento indisponível */ }
    }

    // Controles refletem as preferências salvas.
    for (const l of listas) l.dataset.modo = modo;
    $("biblioteca-modo-lista").setAttribute("aria-pressed", String(modo === "lista"));
    $("biblioteca-modo-grade").setAttribute("aria-pressed", String(modo === "grade"));
    $("biblioteca-ordem").value = ordem;
    for (const botao of $("biblioteca-tipos").querySelectorAll("button")) {
        botao.setAttribute("aria-pressed", String(botao.dataset.tipo === tipo));
    }

    function criarItem(id) {
        const li = document.createElement("li");
        li.className = "item";
        li.dataset.id = id;
        const marcar = document.createElement("button");
        marcar.type = "button";
        marcar.className = "item-marcar";
        marcar.setAttribute("role", "checkbox");
        marcar.setAttribute("aria-checked", "false");
        marcar.append(icone("check"));
        const miniatura = criarMiniatura();
        const info = document.createElement("div");
        info.className = "item-info";
        const titulo = document.createElement("p");
        titulo.className = "item-titulo";
        titulo.dir = "auto";
        const meta = document.createElement("p");
        meta.className = "item-meta";
        const origemIcone = document.createElement("span");
        origemIcone.className = "item-origem";
        const metaTexto = document.createElement("span");
        const quando = document.createElement("span");
        quando.className = "item-quando";
        meta.append(origemIcone, metaTexto, quando);
        info.append(titulo, meta);

        const registro = {li, marcar, miniatura, titulo, meta, origem: origemIcone, metaTexto, quando, tarefa: null, termo: null, nome: null};
        const botaoTocar = document.createElement("button");
        botaoTocar.type = "button";
        botaoTocar.className = "botao-tocar";
        botaoTocar.append(icone("tocar"));
        botaoTocar.addEventListener("click", () => tocar(registro.tarefa));
        registro.botaoTocar = botaoTocar;

        registro.menu = criarMenu({rotulo: "Ações do arquivo", itens: [
            {id: "pasta", rotulo: "Abrir pasta de downloads", icone: "pasta", aoEscolher: () => { abrirPasta(); }},
            {id: "selecionar", rotulo: "Selecionar", icone: "check", aoEscolher: () => { alternar(id); }},
            {id: "excluir", rotulo: "Excluir", icone: "lixeira", perigo: true, aoEscolher: () => { excluir([id]); }},
        ]});
        const acoes = document.createElement("div");
        acoes.className = "item-acoes";
        acoes.append(botaoTocar, registro.menu.botao);
        li.append(marcar, miniatura.caixa, info, acoes);

        marcar.addEventListener("click", evento => {
            if (evento.shiftKey && ancora) selecionarFaixa(id);
            else alternar(id);
        });
        // Ctrl/⌘+clique alterna, Shift+clique marca a faixa; com uma seleção em curso, o clique simples alterna.
        li.addEventListener("click", evento => {
            if (evento.target.closest("button, a, .menu")) return;
            if (evento.shiftKey && ancora) { evento.preventDefault(); selecionarFaixa(id); }
            else if (evento.ctrlKey || evento.metaKey || selecionados.size > 0) alternar(id);
        });
        return registro;
    }

    function atualizarItem(r, tarefa, termo) {
        r.tarefa = tarefa;
        const nome = tarefa.titulo || tarefa.nome_arquivo || tarefa.url;
        if (r.nome !== nome || r.termo !== termo) {
            r.nome = nome; r.termo = termo;
            preencherTitulo(r.titulo, nome, termo);
        }
        r.titulo.title = tarefa.nome_arquivo || nome;
        const playlist = tarefa.grupo_titulo ? ` · Playlist: ${tarefa.grupo_titulo}` : "";
        r.metaTexto.textContent = `${[descreverFormatoId(tarefa.formato_id, tarefa.formato_efetivo), rotuloTrecho(tarefa)].filter(Boolean).join(" · ")} · ${formatarBytes(tarefa.tamanho_bytes)}${playlist}`.replaceAll(" · ", "\u00a0· ").replace("Full HD", "Full\u00a0HD");
        const relativo = tarefa.finalizado_em ? formatarRelativo(tarefa.finalizado_em) : "";
        r.quando.textContent = relativo;
        if (tarefa.origem && r.origem.dataset.origem !== tarefa.origem) {
            r.origem.dataset.origem = tarefa.origem;
            r.origem.replaceChildren(criarIconeOrigem(tarefa.origem));
        }
        r.miniatura.atualizar(tarefa);
        const disponivel = tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;
        r.botaoTocar.disabled = !disponivel;
        r.botaoTocar.setAttribute("aria-label", disponivel ? `Reproduzir ${nome}` : `${nome}: arquivo indisponível`);
        r.botaoTocar.title = disponivel ? "Reproduzir" : "Arquivo indisponível";
        r.menu.botao.setAttribute("aria-label", `Ações de ${nome}`);
        r.marcar.setAttribute("aria-label", `Selecionar ${nome}`);
        marcarEstado(r);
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
        $("selecao-todos").textContent = todos ? "Desmarcar todos" : "Selecionar todos";
        if (n > 0) { barra.dataset.visivel = ""; barra.inert = false; }
        else {
            if (barra.contains(document.activeElement)) busca.focus({preventScroll: true});
            delete barra.dataset.visivel; barra.inert = true;
        }
    }

    function alternar(id) {
        if (selecionados.has(id)) selecionados.delete(id); else selecionados.add(id);
        ancora = id;
        atualizarSelecao();
    }

    function selecionarFaixa(id) {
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
        assinatura = "";
        renderizar({itens: ultimos, total}, busca.value.trim());
    }

    /** Some da tela na hora; o arquivo só é apagado quando o "Desfazer" sai sem ser usado. */
    function excluir(ids) {
        const alvo = ids.filter(id => itens.has(id) && !ocultos.has(id));
        if (!alvo.length) return;
        for (const id of alvo) { ocultos.add(id); selecionados.delete(id); }
        redesenhar();
        avisarComDesfazer(alvo.length === 1 ? "Item excluído" : `${formatarContagem(alvo.length)} itens excluídos`, {
            aoDesfazer: () => {
                for (const id of alvo) ocultos.delete(id);
                redesenhar();
            },
            aoConfirmar: async () => {
                try {
                    const r = await excluirDaBiblioteca(alvo, {keepalive: true});
                    if (r.falhas) {
                        mostrarMensagem({
                            tipo: "aviso", titulo: r.falhas === 1 ? "Um arquivo ficou na pasta" : `${formatarContagem(r.falhas)} arquivos ficaram na pasta`,
                            texto: "Saiu da biblioteca, mas não pôde ser apagado: foi alterado, está em uso ou já tinha sido removido.",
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
            if (!r) { r = criarItem(tarefa.id); itens.set(tarefa.id, r); }
            const destino = porTipo ? secoes[tipoDe(tarefa)].lista : lista;
            const indice = indices.get(destino);
            if (destino.children[indice] !== r.li) destino.insertBefore(r.li, destino.children[indice] ?? null);
            indices.set(destino, indice + 1);
            atualizarItem(r, tarefa, termo);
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

    // Origens no seletor: uma biblioteca só; a origem é propriedade de cada mídia.
    const seletorOrigem = $("biblioteca-origem");
    obterOrigens().then(origens => {
        seletorOrigem.append(...origens.map(o => new Option(o.nome, o.id)));
    }).catch(() => {});

    // Ação do usuário sempre gera nova consulta; respostas antigas são descartadas.
    let sequencia = 0;
    let carregando = false;
    async function carregar({periodica = false, transicao = false} = {}) {
        if (periodica && carregando) return;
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
                        porTipo = {video: videos.total, audio: audios.total};
                        ultimos = [...videos.itens, ...audios.itens];
                        total = videos.total + audios.total;
                        paginas = 1;
                        renderizar({itens: ultimos, total}, termo);
                    };
                    if (transicao) comTransicao(aplicar); else aplicar();
                    return;
                }
            }
            // Tudo o que já foi carregado volta junto, para a lista não encolher numa atualização.
            const respostas = await Promise.all(Array.from({length: paginas}, (_, pagina) =>
                obterBiblioteca({busca: termo, pagina, limite: POR_PAGINA, origem, tipo, ordem})));
            if (atual !== sequencia) return;
            const vistos = new Set();
            ultimos = respostas.flatMap(r => r.itens).filter(t => !vistos.has(t.id) && vistos.add(t.id));
            total = respostas[0]?.total ?? 0;
            paginas = Math.min(paginas, Math.max(1, Math.ceil(total / POR_PAGINA)));
            porTipo = null;
            const aplicar = () => renderizar({itens: ultimos, total}, termo);
            if (transicao) comTransicao(aplicar); else aplicar();
        } catch (erro) {
            if (atual === sequencia) { assinatura = ""; status.textContent = erro.message; }
        } finally {
            if (atual === sequencia) carregando = false;
        }
    }

    function recomecar() {
        paginas = 1;
        limparSelecao();
        carregar({transicao: true});
    }

    function carregarMais() {
        if (carregando || mais.hidden) return;
        paginas += 1;
        carregar();
    }

    busca.addEventListener("input", () => { paginas = 1; carregar(); });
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
            // O botão some com a seção: o foco vai para o filtro que passou a valer, no começo da lista.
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
        const todos = naTela.every(id => selecionados.has(id));
        if (todos) selecionados.clear(); else naTela.forEach(id => selecionados.add(id));
        atualizarSelecao();
    });
    addEventListener("keydown", evento => {
        if (document.querySelector("dialog[open], :popover-open:not(#mensagens)") || digitando(evento.target)) return;
        if ((evento.ctrlKey || evento.metaKey) && evento.key.toLowerCase() === "a" && naTela.length
            && (secao.contains(evento.target) || evento.target === document.body)) {
            evento.preventDefault();
            naTela.forEach(id => selecionados.add(id));
            atualizarSelecao();
        } else if (evento.key === "Delete" && selecionados.size > 0) {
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

    carregar();
    return {atualizar: () => carregar({periodica: true})};
}
