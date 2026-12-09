// Biblioteca: concluídos (inclusive arquivados) na coluna principal. Busca, tipo, origem e ordem no
// servidor; lista ou grade; "Carregar mais" ao rolar; seleção com Ctrl/Shift+clique e exclusão com Desfazer.
import {
    obterBiblioteca, obterOrigens, abrirDestino, excluirDaBiblioteca, obterGruposBiblioteca,
    obterMembrosBiblioteca, obterReproducaoBiblioteca, obterComposicaoBiblioteca, criarColecaoBiblioteca, alterarGrupoBiblioteca,
} from "./api.js";
import { formatarContagem } from "./formatacao.js";
import { criarItem, atualizarItem } from "./biblioteca-item.js";
import { campoNome, criarCartaoGrupo, dialogoBiblioteca, escolherGrupo, escolherArquivos, menuGrupo } from "./biblioteca-grupos.js";
import { criarMenu } from "./menu.js";
import { avisarComDesfazer } from "./avisos.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";

const POR_PAGINA = 24;
const AVULSOS = "avulsos";
const INTERVALO_REVALIDACAO_MS = 15_000;
export const LIMITE_EXCLUSAO = 100;
const LIMITE_ORGANIZACAO = 1000;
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

export function inicializarBiblioteca({tocar, tocarFila, emUso, removerDaFila}) {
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
    const gruposOcultos = new Set();
    const cartoes = new Map();
    let grupos = [];
    let totalGrupos = 0;
    let paginasGrupos = 1;
    let grupoAtual = null;
    let composicaoAtual = null;
    let menuAtual = null;
    let buscaPrincipal = "";
    let preparandoExclusao = false;
    let organizando = false;
    let pedidoReproducao = null;

    const escopo = () => grupoAtual?.id ?? AVULSOS;
    const contexto = () => JSON.stringify([escopo(), busca.value.trim(), origem, tipo, ordem]);
    const acoesGrupo = {
        abrir: entrarNoGrupo, tocar: g => reproduzir(g.id), renomear,
        desagrupar, excluir: excluirGrupo, adicionar: adicionarAoGrupo,
    };

    function salvarPreferencias() {
        try { localStorage.setItem(PREFERENCIAS, JSON.stringify({modo, ordem, tipo})); } catch { /* armazenamento indisponível */ }
    }

    for (const l of [...listas, $("biblioteca-lista-grupos")]) l.dataset.modo = modo;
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
        $("selecao-todos").hidden = !grupoAtual;
        $("selecao-todos").textContent = todos ? "Desmarcar todos" : "Selecionar exibidos";
        const indisponivel = contextoPendente || organizando || !n;
        $("selecao-excluir").disabled = indisponivel || preparandoExclusao;
        $("selecao-tocar").disabled = indisponivel || !naTela.some(id =>
            selecionados.has(id) && audioDisponivel(itens.get(id).tarefa));
        for (const id of ["selecao-agrupar", "selecao-retirar"]) {
            $(id).disabled = indisponivel || n > LIMITE_ORGANIZACAO;
            $(id).title = n > LIMITE_ORGANIZACAO ? "Selecione até 1000 arquivos por alteração de grupo" : "";
        }
        $("selecao-retirar").hidden = !grupoAtual;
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

    function audioDisponivel(tarefa) {
        return tipoDe(tarefa) === "audio" && tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;
    }

    function cancelarReproducaoPendente() {
        pedidoReproducao?.abort();
        pedidoReproducao = null;
        $("biblioteca-tocar-tudo").disabled = contextoPendente;
        $("biblioteca-tocar-grupo").disabled = contextoPendente;
    }

    async function reproduzir(grupo) {
        if (contextoPendente) return;
        cancelarReproducaoPendente();
        const pedido = new AbortController();
        pedidoReproducao = pedido;
        const botao = $(grupo ? "biblioteca-tocar-grupo" : "biblioteca-tocar-tudo");
        botao.disabled = true;
        try {
            const composicao = await obterComposicaoBiblioteca(grupo, pedido.signal);
            if (pedido.signal.aborted) return;
            if (!composicao.audios) {
                mostrarMensagem({tipo: "aviso", titulo: composicao.videos ? "A reprodução contínua é exclusiva de áudios" : "Nenhum áudio na biblioteca",
                    texto: composicao.videos ? "Para assistir aos vídeos, abra o agrupamento ou a biblioteca e escolha um vídeo individualmente." : "Adicione arquivos de áudio para usar esta função."});
                return;
            }
            if (grupo && composicao.videos) {
                const confirmar = await dialogoBiblioteca({
                    id: "reproduzir-audios-titulo", titulo: "Reproduzir somente os áudios?",
                    texto: `Este grupo contém ${formatarContagem(composicao.audios)} áudio(s) e ${formatarContagem(composicao.videos)} vídeo(s). A reprodução contínua inclui apenas os áudios. Abra os vídeos individualmente.`,
                    rotulo: "Reproduzir áudios",
                });
                if (!confirmar || pedido.signal.aborted) return;
            }
            const ler = apos => obterReproducaoBiblioteca(grupo, apos, pedido.signal);
            let apos = null;
            let pagina;
            // Uma página pode conter só arquivos indisponíveis.
            do {
                pagina = await ler(apos);
                apos = pagina.proximo;
                if (pedido.signal.aborted) return;
            } while (!pagina.itens.length && apos);
            if (!pagina.itens.length) {
                mostrarMensagem({tipo: "aviso", titulo: "Os áudios estão indisponíveis", texto: "Os arquivos de áudio cadastrados não estão acessíveis no disco. Verifique a pasta da biblioteca."});
                return;
            }
            // O player busca a próxima página quando chega ao fim do lote local.
            pedidoReproducao = null;
            tocarFila(pagina.itens, apos ? async () => {
                let proximos;
                do {
                    proximos = await ler(apos);
                    apos = proximos.proximo;
                } while (!proximos.itens.length && apos && !pedido.signal.aborted);
                return {itens: proximos.itens, temMais: Boolean(apos)};
            } : null, () => pedido.abort());
        } catch (erro) {
            if (!pedido.signal.aborted) mostrarErro("Não foi possível carregar os áudios", erro);
        } finally {
            if (pedidoReproducao === pedido || !pedidoReproducao) {
                pedidoReproducao = null;
                $("biblioteca-tocar-tudo").disabled = contextoPendente;
                $("biblioteca-tocar-grupo").disabled = contextoPendente;
            }
        }
    }

    function tocarArquivo(tarefa) {
        cancelarReproducaoPendente();
        tocar(tarefa);
    }

    function tocarSelecao() {
        const audios = naTela.filter(id => selecionados.has(id)).map(id => itens.get(id).tarefa).filter(audioDisponivel);
        if (!audios.length) return;
        cancelarReproducaoPendente();
        tocarFila(audios);
    }

    async function executarOrganizacao(acao) {
        if (contextoPendente || organizando || preparandoExclusao || document.querySelector("dialog[open]")) return;
        organizando = true;
        atualizarSelecao();
        try { await acao(); }
        catch (erro) {
            if (!erro.status || erro.status >= 500) {
                mostrarErro("Não foi possível confirmar a alteração", new Error(erro.message + " Confira a biblioteca antes de tentar novamente."));
            } else {
                mostrarErro("Não foi possível organizar a biblioteca", erro);
            }
            await carregar();
        }
        finally { organizando = false; atualizarSelecao(); }
    }

    function agrupar(criar) {
        return executarOrganizacao(async () => {
            const ids = [...selecionados];
            const anterior = contexto();
            if (!ids.length || ids.length > LIMITE_ORGANIZACAO) return;
            const valor = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo",
                titulo: criar ? "Criar coleção" : "Adicionar ao grupo",
                rotulo: criar ? "Criar coleção" : "Mover arquivos",
                controlar: criar ? campoNome() : escolherGrupo(grupoAtual?.id),
            });
            if (!valor || contexto() !== anterior || ids.some(id => !itens.has(id) || ocultos.has(id))) return;
            if (criar) await criarColecaoBiblioteca(valor, ids);
            else await alterarGrupoBiblioteca(valor, "mover", {ids});
            limparSelecao();
            await carregar();
        });
    }

    function adicionarAoGrupo(grupo) {
        return executarOrganizacao(async () => {
            const ids = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo",
                titulo: `Adicionar arquivos a ${grupo.titulo}`,
                rotulo: "Mover arquivos",
                controlar: escolherArquivos(grupo.id),
            });
            if (!ids?.length) return;
            await alterarGrupoBiblioteca(grupo.id, "mover", {ids});
            await carregar();
        });
    }

    function renomear(grupo) {
        return executarOrganizacao(async () => {
            const titulo = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: "Renomear grupo", rotulo: "Salvar nome",
                controlar: campoNome(grupo.titulo),
            });
            if (!titulo) return;
            await alterarGrupoBiblioteca(grupo.id, "renomear", {titulo});
            if (grupoAtual?.id === grupo.id) {
                grupoAtual = {...grupoAtual, titulo};
                renderizarContexto();
            }
            await carregar();
        });
    }

    function retirar(ids) {
        return executarOrganizacao(async () => {
            if (!grupoAtual || !ids.length || ids.length > LIMITE_ORGANIZACAO) return;
            await alterarGrupoBiblioteca(grupoAtual.id, "retirar", {ids});
            limparSelecao();
            await carregar();
        });
    }

    function desagrupar(grupo) {
        return executarOrganizacao(async () => {
            const confirmado = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: `Desagrupar ${grupo.titulo}?`, rotulo: "Desagrupar",
                texto: "Os arquivos aparecerão em Avulsos. Eles continuarão na pasta de downloads.",
            });
            if (!confirmado) return;
            await alterarGrupoBiblioteca(grupo.id, "desagrupar");
            mostrarMensagem({tipo: "ok", titulo: "Arquivos desagrupados", texto: "Os arquivos continuam na biblioteca e na pasta de downloads."});
            if (grupoAtual?.id === grupo.id) sairDoGrupo();
            else await carregar();
        });
    }

    function confirmarExclusao(n, reproduzindo, grupo) {
        return dialogoBiblioteca({
            id: "confirmar-exclusao-titulo",
            titulo: grupo ? `Excluir ${grupo.titulo} e seus arquivos?`
                : n === 1 ? "Excluir arquivo?" : `Excluir ${formatarContagem(n)} arquivos?`,
            texto: (grupo ? `${formatarContagem(n)} arquivos deste grupo serão excluídos. ` : "") +
                "Os arquivos serão removidos da biblioteca e da pasta de downloads. Você poderá desfazer antes da exclusão." +
                (reproduzindo ? " A reprodução deste arquivo será encerrada se a exclusão for efetivada." : ""),
            rotulo: "Excluir", perigo: true,
        });
    }

    function excluir(ids) {
        const alvo = ids.filter(id => itens.has(id) && !ocultos.has(id));
        return prepararExclusao(async () => alvo, escopo());
    }

    function excluirGrupo(grupo) {
        return prepararExclusao(async () => {
            const ids = [];
            let apos = null;
            do {
                const pagina = await obterMembrosBiblioteca(grupo.id, apos);
                ids.push(...pagina.ids);
                apos = pagina.proximo;
            } while (apos);
            return ids;
        }, grupo.id, grupo);
    }

    async function prepararExclusao(listarIds, grupoId, grupo = null) {
        if (contextoPendente || preparandoExclusao || organizando || document.querySelector("dialog[open]")) return;
        preparandoExclusao = true;
        atualizarSelecao();
        const anterior = contexto();
        try {
            const alvo = [...new Set(await listarIds())].filter(id => !ocultos.has(id));
            if (!alvo.length || contexto() !== anterior) return;
            if (!await confirmarExclusao(alvo.length, emUso(alvo), grupo)) return;
            if (contexto() !== anterior || (!grupo && alvo.some(id => !itens.has(id)))) return;
            adiarExclusao(alvo, grupoId, grupo);
        } catch (erro) {
            mostrarErro("Não foi possível preparar a exclusão", erro);
        } finally {
            preparandoExclusao = false;
            atualizarSelecao();
        }
    }

    function adiarExclusao(alvo, grupoId, grupo) {
        for (const id of alvo) { ocultos.add(id); selecionados.delete(id); }
        if (grupo) gruposOcultos.add(grupo.id);
        redesenhar();
        const restaurar = () => {
            for (const id of alvo) ocultos.delete(id);
            if (grupo) gruposOcultos.delete(grupo.id);
        };
        avisarComDesfazer(alvo.length === 1 ? "Exclusão pendente" : `Exclusão pendente de ${formatarContagem(alvo.length)} itens`, {
            aoDesfazer: () => { restaurar(); redesenhar(); },
            aoConfirmar: async () => {
                let excluidos = 0;
                let falhas = 0;
                try {
                    removerDaFila(alvo);
                    for (let i = 0; i < alvo.length; i += LIMITE_EXCLUSAO) {
                        const lote = alvo.slice(i, i + LIMITE_EXCLUSAO);
                        const resultado = await excluirDaBiblioteca(lote, {keepalive: true, grupo: grupoId});
                        excluidos += resultado.excluidos;
                        falhas += resultado.falhas;
                    }
                    if (excluidos < alvo.length) {
                        mostrarMensagem({tipo: "aviso", titulo: "A seleção mudou durante a exclusão",
                            texto: `${formatarContagem(excluidos)} de ${formatarContagem(alvo.length)} registros excluídos.`});
                    }
                } catch (erro) {
                    mostrarErro(`Exclusão interrompida após ${formatarContagem(excluidos)} registros confirmados`, erro);
                } finally {
                    if (falhas) {
                        mostrarMensagem({tipo: "aviso", titulo: `Arquivos não apagados: ${formatarContagem(falhas)}`,
                            texto: "Os registros saíram da biblioteca. Os arquivos podem ter sido alterados, estar em uso ou já não existir.",
                            acoes: [{rotulo: "Abrir pasta", aoEscolher: abrirPasta}]});
                    }
                    restaurar();
                    if (grupoAtual?.id === grupo?.id && grupo && excluidos === alvo.length) sairDoGrupo();
                    else carregar();
                }
            },
        });
    }

    function atualizarReproducaoContexto() {
        const c = grupoAtual ?? composicaoAtual;
        const contagem = $("biblioteca-contagem");
        contagem.hidden = !c?.total;
        contagem.textContent = formatarContagem(c?.total ?? 0);
        $("biblioteca-tocar-grupo").hidden = !grupoAtual || !grupoAtual.audios;
        $("biblioteca-tocar-tudo").hidden = !!grupoAtual || !c?.audios;
        const dica = $("biblioteca-reproducao-dica");
        dica.hidden = !c?.videos;
        dica.textContent = c?.audios
            ? "A reprodução contínua inclui somente os áudios."
            : "Para assistir, escolha um vídeo individualmente.";
        menuAtual?.mostrar("tocar", !!grupoAtual?.audios);
    }

    function renderizarContexto() {
        const titulo = $("biblioteca-grupo-titulo");
        titulo.textContent = grupoAtual?.titulo ?? "";
        titulo.hidden = !grupoAtual;
        $("biblioteca-voltar").hidden = !grupoAtual;
        $("biblioteca-caminho").hidden = !grupoAtual;
        atualizarReproducaoContexto();
        const recipiente = $("biblioteca-grupo-menu");
        menuAtual?.remover();
        menuAtual = grupoAtual ? menuGrupo(grupoAtual, {...acoesGrupo, abrir: null}) : null;
        recipiente.replaceChildren(...(menuAtual ? [menuAtual.botao] : []));
        recipiente.hidden = !menuAtual || gruposOcultos.has(grupoAtual.id);
    }

    function entrarNoGrupo(grupo) {
        if (contextoPendente || gruposOcultos.has(grupo.id)) return;
        cancelarReproducaoPendente();
        buscaPrincipal = busca.value;
        busca.value = "";
        grupoAtual = {...grupo};
        renderizarContexto();
        $("biblioteca-grupo-titulo").focus();
        recomecar();
    }

    function sairDoGrupo() {
        cancelarReproducaoPendente();
        grupoAtual = null;
        busca.value = buscaPrincipal;
        renderizarContexto();
        busca.focus();
        recomecar();
    }

    function renderizarGrupos() {
        const visiveis = grupoAtual ? [] : grupos.filter(g => !gruposOcultos.has(g.id));
        const ids = new Set(visiveis.map(g => g.id));
        const recipiente = $("biblioteca-lista-grupos");
        for (const [id, cartao] of cartoes) {
            if (ids.has(id)) continue;
            if (cartao.li.contains(document.activeElement) || cartao.menu.menu.contains(document.activeElement)) {
                if (grupoAtual) $("biblioteca-grupo-titulo").focus({preventScroll: true});
                else busca.focus({preventScroll: true});
            }
            cartao.menu.remover();
            cartao.li.remove();
            cartoes.delete(id);
        }
        visiveis.forEach((g, indice) => {
            if (!cartoes.has(g.id)) cartoes.set(g.id, criarCartaoGrupo({...g}, acoesGrupo));
            const cartao = cartoes.get(g.id);
            cartao.atualizar(g);
            if (recipiente.children[indice] !== cartao.li) recipiente.insertBefore(cartao.li, recipiente.children[indice] ?? null);
        });
        $("biblioteca-grupos").hidden = !visiveis.length;
        $("biblioteca-titulo-grupos").textContent = `Agrupamentos · ${formatarContagem(totalGrupos)}`;
        $("biblioteca-mais-grupos").hidden = grupos.length >= totalGrupos;
        $("biblioteca-grupo-menu").hidden = !menuAtual || gruposOcultos.has(grupoAtual.id);
        return visiveis.length;
    }

    function renderizar({itens: recebidas, total: totalServidor}, termo) {
        const gruposVisiveis = renderizarGrupos();
        const tarefas = recebidas.filter(t => !ocultos.has(t.id));
        const totalVisivel = Math.max(0, totalServidor - (recebidas.length - tarefas.length));
        const nova = JSON.stringify([escopo(), termo, origem, tipo, ordem, paginas, porTipo, totalVisivel, gruposVisiveis, tarefas.map(t => [t.id, t.titulo, t.arquivo_url, t.tamanho_bytes, t.duracao, t.grupo_titulo, t.finalizado_em])]);
        if (nova === assinatura) return;
        assinatura = nova;
        status.textContent = totalVisivel > 0
            ? `${formatarContagem(totalVisivel)} ${totalVisivel === 1 ? "arquivo" : "arquivos"}`
            : termo ? "Nenhum arquivo corresponde à busca."
            : origem ? "Nenhum arquivo desta origem."
            : tipo ? `Nenhum ${tipo === "audio" ? "áudio" : "vídeo"} na biblioteca.`
            : grupoAtual ? "Nenhum arquivo neste grupo."
            : gruposVisiveis ? "Nenhum arquivo avulso."
            : "Nenhum download concluído ainda.";
        if (totalVisivel > tarefas.length && tarefas.length > 0) status.textContent += ` · ${formatarContagem(tarefas.length)} exibidos`;
        $("biblioteca-titulo-avulsos").hidden = Boolean(grupoAtual || !gruposVisiveis || !totalVisivel);
        if (!grupoAtual && !gruposVisiveis && totalVisivel === 0 && !termo && !origem && !tipo) secao.dataset.vazia = ""; else delete secao.dataset.vazia;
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
                    tocar: tarefa => { if (!contextoPendente) tocarArquivo(tarefa); }, abrirPasta, alternar, excluir, selecionarFaixa,
                    retirar: () => retirar([tarefa.id]),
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
            r.menu.mostrar("retirar", Boolean(grupoAtual));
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
    let consultaPeriodica = false;
    let ultimaConsulta = 0;
    function estadoContexto(pendente) {
        contextoPendente = pendente;
        for (const l of listas) l.inert = pendente;
        $("biblioteca-lista-grupos").inert = pendente;
        $("biblioteca-mais-grupos").disabled = pendente;
        if (pendente) for (const r of itens.values()) { if (r.menu.menu.matches(":popover-open")) r.menu.menu.hidePopover(); }
        secao.setAttribute("aria-busy", String(pendente));
        $("biblioteca-tocar-tudo").disabled = pendente || Boolean(pedidoReproducao);
        $("biblioteca-tocar-grupo").disabled = pendente || Boolean(pedidoReproducao);
        mais.disabled = pendente;
        atualizarSelecao();
    }

    async function consultarPaginas(quantidade, consultar) {
        const resultados = [];
        for (let pagina = 0; pagina < quantidade; pagina += 1) {
            const resposta = await consultar(pagina);
            resultados.push(resposta);
            if ((pagina + 1) * POR_PAGINA >= resposta.total) break;
        }
        return resultados;
    }

    function semDuplicatas(registros) {
        return [...new Map(registros.map(registro => [registro.id, registro])).values()];
    }

    async function carregar({periodica = false, revalidar = false} = {}) {
        if (periodica && carregando) return;
        if (revalidar && Date.now() - ultimaConsulta < INTERVALO_REVALIDACAO_MS) return;
        ultimaConsulta = Date.now();
        const atual = ++sequencia;
        const termo = busca.value.trim();
        carregando = true;
        consultaPeriodica = periodica;
        try {
            const parametros = {busca: termo, origem, tipo, ordem, grupo: escopo()};
            const consultaGrupos = grupoAtual ? Promise.resolve([]) : consultarPaginas(paginasGrupos, pagina =>
                obterGruposBiblioteca({...parametros, pagina, limite: POR_PAGINA}));
            const consultaAvulsos = async () => {
                if (!grupoAtual && !tipo && !termo && !origem) {
                    const [videos, audios] = await Promise.all(["video", "audio"].map(t =>
                        obterBiblioteca({...parametros, limite: POR_SECAO, tipo: t})));
                    if (videos.total && audios.total) return {
                        itens: [...videos.itens, ...audios.itens], total: videos.total + audios.total,
                        secoes: {video: videos.total, audio: audios.total},
                    };
                }
                const respostas = await consultarPaginas(paginas, pagina =>
                    obterBiblioteca({...parametros, pagina, limite: POR_PAGINA}));
                return {itens: semDuplicatas(respostas.flatMap(r => r.itens)), total: respostas[0].total, secoes: null};
            };
            const [resultado, resultadoGrupos, composicao] = await Promise.all([
                consultaAvulsos(), consultaGrupos, obterComposicaoBiblioteca(grupoAtual?.id ?? null),
            ]);
            if (atual !== sequencia) return;
            if (grupoAtual && !resultado.total) {
                const temFiltro = termo || origem || tipo;
                const restante = temFiltro ? await obterBiblioteca({grupo: parametros.grupo, limite: 1}) : resultado;
                if (atual !== sequencia) return;
                if (!restante.total) { sairDoGrupo(); return; }
            }
            if (grupoAtual) {
                const renomeado = typeof composicao.titulo === "string" && composicao.titulo !== grupoAtual.titulo;
                Object.assign(grupoAtual, composicao);
                if (renomeado) renderizarContexto();
            } else composicaoAtual = composicao;
            atualizarReproducaoContexto();
            grupos = semDuplicatas(resultadoGrupos.flatMap(r => r.itens));
            totalGrupos = resultadoGrupos[0]?.total ?? 0;
            paginasGrupos = Math.min(paginasGrupos, Math.max(1, Math.ceil(totalGrupos / POR_PAGINA)));
            ultimos = resultado.itens;
            total = resultado.total;
            porTipo = resultado.secoes;
            paginas = porTipo ? 1 : Math.min(paginas, Math.max(1, Math.ceil(total / POR_PAGINA)));
            delete secao.dataset.desatualizada;
            $("biblioteca-recarregar").hidden = true;
            estadoContexto(false);
            renderizar({itens: ultimos, total}, termo);
        } catch (erro) {
            if (atual === sequencia) {
                assinatura = "";
                cancelarReproducaoPendente();
                limparSelecao();
                estadoContexto(true);
                secao.dataset.desatualizada = "";
                $("biblioteca-recarregar").hidden = false;
                status.textContent = "Biblioteca desatualizada. " + erro.message;
            }
        } finally {
            if (atual === sequencia) { carregando = false; consultaPeriodica = false; }
        }
    }

    function recomecar() {
        clearTimeout(esperaBusca);
        esperaBusca = null;
        paginas = 1;
        paginasGrupos = 1;
        limparSelecao();
        estadoContexto(true);
        status.textContent = "Consultando biblioteca…";
        carregar();
    }

    // Uma paginação explícita prevalece sobre a revalidação em segundo plano.
    function podePaginar(botao, manual) {
        return !contextoPendente && !botao.hidden && (!carregando || (manual && consultaPeriodica));
    }

    function carregarMais(manual = false) {
        if (!podePaginar(mais, manual)) return;
        paginas += 1;
        carregar();
    }

    let esperaBusca = null;
    busca.addEventListener("input", () => {
        ++sequencia;
        carregando = true;
        paginas = 1;
        paginasGrupos = 1;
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
            comTransicao(() => { for (const l of [...listas, $("biblioteca-lista-grupos")]) l.dataset.modo = modo; });
        });
    }
    mais.addEventListener("click", () => carregarMais(true));
    $("biblioteca-recarregar").addEventListener("click", () => {
        if (!carregando) recomecar();
    });
    // Ao chegar perto do fim da lista, a próxima página vem sozinha.
    if ("IntersectionObserver" in window) {
        new IntersectionObserver(entradas => {
            if (entradas.some(e => e.isIntersecting)) carregarMais();
        }, {rootMargin: "0px 0px 320px 0px"}).observe(mais);
    }
    $("abrir-pasta").addEventListener("click", abrirPasta);
    $("biblioteca-voltar").addEventListener("click", sairDoGrupo);
    $("biblioteca-tocar-tudo").addEventListener("click", () => reproduzir(null));
    $("biblioteca-tocar-grupo").addEventListener("click", () => { if (grupoAtual) reproduzir(grupoAtual.id); });
    $("biblioteca-mais-grupos").addEventListener("click", () => {
        if (podePaginar($("biblioteca-mais-grupos"), true)) { paginasGrupos += 1; carregar(); }
    });
    const menuSelecao = criarMenu({rotulo: "Agrupar seleção", itens: [
        {id: "criar", rotulo: "Criar coleção", aoEscolher: () => agrupar(true)},
        {id: "mover", rotulo: "Adicionar a grupo existente", aoEscolher: () => agrupar(false)},
    ]});
    const botaoAgrupar = $("selecao-agrupar");
    menuSelecao.botao.id = botaoAgrupar.id;
    menuSelecao.botao.className = botaoAgrupar.className;
    menuSelecao.botao.textContent = botaoAgrupar.textContent;
    menuSelecao.botao.disabled = botaoAgrupar.disabled;
    botaoAgrupar.replaceWith(menuSelecao.botao);
    $("selecao-retirar").addEventListener("click", () => retirar([...selecionados]));
    $("selecao-tocar").addEventListener("click", tocarSelecao);

    // Barra de seleção e atalhos (fora de campos de texto e com nenhum diálogo ou menu aberto).
    $("selecao-fechar").addEventListener("click", limparSelecao);
    $("selecao-excluir").addEventListener("click", () => excluir([...selecionados]));
    $("selecao-todos").addEventListener("click", () => {
        if (contextoPendente || !grupoAtual) return;
        const todos = naTela.every(id => selecionados.has(id));
        if (todos) selecionados.clear(); else naTela.forEach(id => selecionados.add(id));
        atualizarSelecao();
    });
    addEventListener("keydown", evento => {
        if (contextoPendente || document.querySelector("dialog[open], :popover-open:not(#mensagens)") || digitando(evento.target)) return;
        if (grupoAtual && (evento.ctrlKey || evento.metaKey) && evento.key.toLowerCase() === "a" && naTela.length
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
    addEventListener("pagehide", cancelarReproducaoPendente);
    $("player").querySelector(".fechar-dialogo").addEventListener("click", cancelarReproducaoPendente);
    return {atualizar: ({revalidar = false} = {}) => carregar({periodica: true, revalidar}), tocar: tocarArquivo};
}
