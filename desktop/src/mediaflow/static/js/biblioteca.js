// Biblioteca: concluídos (inclusive arquivados) na coluna principal. Busca, tipo, origem e ordem no
// servidor; lista ou grade; "Carregar mais" ao rolar; seleção com Ctrl/Shift+clique e exclusão com Desfazer.
import {
    obterBiblioteca, obterOrigens, abrirDestino, excluirDaBiblioteca, obterGruposBiblioteca,
    obterDownload, obterMembrosBiblioteca, obterReproducaoBiblioteca, obterComposicaoBiblioteca, criarColecaoBiblioteca, alterarGrupoBiblioteca,
    editarNomes,
} from "./api.js";
import { ehAudio, formatarContagem, formatarRelogio, nomeDaMidia } from "./formatacao.js";
import { criarItem, atualizarItem, marcarProgresso } from "./biblioteca-item.js";
import { campoArtista, campoNome, campoNomeEArtista, criarCartaoGrupo, dialogoBiblioteca, resumirArquivos, escolherGrupo, menuGrupo, preencherTopoDoGrupo, preencherTotais } from "./biblioteca-grupos.js";
import { criarDetalhes } from "./detalhes.js";
import { escolherArquivos } from "./escolher-arquivos.js";
import { criarMenu } from "./menu.js";
import { acompanharEscolha, deslizar, trocarIcone, voar } from "./movimento.js";
import { criarVigiaDeOndas } from "./onda.js";
import { marcarPlataforma, NOMES_ORIGEM, preencherPlataformas } from "./origens.js";
import { criarPrevia } from "./previa.js";
import { folga, inicioDaBiblioteca, lerRolagem, rolarPara } from "./rolagem.js";
import { avisarComDesfazer } from "./avisos.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";

const POR_PAGINA = 24;
/** Para atualizar uma lista já comprida, as levas vêm juntas; o programa responde com até cem por pedido. */
const POR_CONSULTA = 4 * POR_PAGINA;
const INTERVALO_REVALIDACAO_MS = 15_000;
export const LIMITE_EXCLUSAO = 100;
const LIMITE_ORGANIZACAO = 1000;
/** Em Todos, até duas fileiras de cada: três coleções ou músicas por fileira, quatro vídeos. O resto fica em "Ver todos". */
const NA_AMOSTRA = {grupos: 6, audio: 6, video: 8};
/** Com tantos arquivos, "Todos" já não precisa dos cartões de exemplo. */
const FIM_DOS_EXEMPLOS = 10;
const PREFERENCIAS = "mediaflow:biblioteca";
const ORDENS = new Set(["recentes", "nome", "tamanho"]);
const ORDENS_DA_COLECAO = new Set(["colecao", ...ORDENS]);
const TIPOS = new Set(["", "video", "audio", "colecoes"]);
// Marca da entrada de histórico criada ao abrir um grupo (mesma URL).
const HISTORICO = "mediaflowGrupo";

/** Grupo da entrada de histórico atual, se ela foi criada pela biblioteca. */
function grupoDoHistorico() {
    const grupo = history.state?.[HISTORICO];
    return typeof grupo?.id === "string" && typeof grupo.titulo === "string" ? grupo : null;
}

function lerPreferencias() {
    try {
        const salvas = JSON.parse(localStorage.getItem(PREFERENCIAS) ?? "{}");
        return {
            // Em Todos são sempre peças. Vídeos começa em grade; coleção e busca, em lista. Cada escolha fica guardada.
            modo: salvas.exibicao === "grade" ? "grade" : "lista",
            modoVideos: salvas.exibicaoVideos === "lista" ? "lista" : "grade",
            ordem: ORDENS.has(salvas.ordem) ? salvas.ordem : "recentes",
            ordemColecao: ORDENS_DA_COLECAO.has(salvas.ordemColecao) ? salvas.ordemColecao : "colecao",
            tipo: TIPOS.has(salvas.tipo) ? salvas.tipo : "",
        };
    } catch { return {modo: "lista", modoVideos: "grade", ordem: "recentes", ordemColecao: "colecao", tipo: ""}; }
}

function digitando(alvo) {
    return alvo instanceof HTMLElement && (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
}

export function tipoDe(tarefa) {
    return ehAudio(tarefa.formato_id) ? "audio" : "video";
}

export function inicializarBiblioteca({tocar, tocarFila, emAleatorio, emUso, removerDaFila, suspender, ceder, alternar: alternarPlayer, mostrarNaMesa}) {
    const $ = id => document.getElementById(id);
    const secao = $("biblioteca");
    // As vistas, a busca e o nome da coleção ficam no topo da página, fora da seção.
    const topo = document.querySelector(".topo");
    const naBiblioteca = elemento => secao.contains(elemento) || topo.contains(elemento);
    const lista = $("biblioteca-lista");
    const secoes = Object.fromEntries(["audio", "video"].map(nome => [nome, {
        caixa: $(`biblioteca-secao-${nome}`), lista: $(`biblioteca-lista-${nome}`),
        contagem: $(`biblioteca-contagem-${nome}`), todos: $(`biblioteca-todos-${nome}`),
    }]));
    const listas = [lista, secoes.video.lista, secoes.audio.lista];
    // Totais por tipo quando a tela está em seções; null na lista única.
    let porTipo = null;
    const status = $("biblioteca-status");
    const busca = $("buscar-biblioteca");
    const mais = $("biblioteca-mais");
    const barra = $("barra-selecao");
    let {modo, modoVideos, ordem, ordemColecao, tipo} = lerPreferencias();
    let origem = "";
    let paginas = 1;
    let total = 0;
    let ultimos = [];
    let assinatura = "";
    const itens = new Map();
    // Ordem na tela (ids), para Shift+clique e "Selecionar todos".
    let naTela = [];
    const selecionados = new Set();
    // "Selecionar" ligado: o clique marca, mesmo antes do primeiro arquivo.
    let escolhendo = false;
    let ancora = null;
    let contextoPendente = true;
    // Excluídos à espera do "Desfazer": fora da tela, arquivos ainda no lugar.
    const ocultos = new Set();
    const gruposOcultos = new Set();
    const cartoes = new Map();
    let grupos = [];
    let totalGrupos = 0;
    // Todas as coleções, sem busca nem filtro.
    let totalColecoes = 0;
    // As da plataforma escolhida, para o número ao lado da vista.
    let colecoesDaOrigem = 0;
    let paginasGrupos = 1;
    let grupoAtual = null;
    let composicaoAtual = null;
    let menuAtual = null;
    // Busca, páginas e rolagem da biblioteca no momento em que o grupo foi aberto.
    let retorno = null;
    let rolagemPendente = null;
    // Voltar ou Avançar com um diálogo aberto: o grupo muda quando ele fecha.
    let sincronizarAoFechar = false;
    let preparandoExclusao = false;
    let organizando = false;
    let pedidoReproducao = null;

    // Fora de uma coleção, a biblioteca inteira: o que está numa coleção também conta e aparece.
    const escopo = () => grupoAtual?.id ?? "";
    // Cada coleção abre na ordem dela; a escolha feita na biblioteca não vale lá dentro, nem o contrário.
    const ordemAtual = () => (grupoAtual ? ordemColecao : ordem);
    const contexto = () => JSON.stringify([escopo(), busca.value.trim(), origem, tipo, ordemAtual()]);
    const acoesGrupo = {
        abrir: grupo => entrarNoGrupo(grupo), tocar: g => reproduzir(g.id), renomear,
        desagrupar, excluir: excluirGrupo, adicionar: adicionarAoGrupo,
    };

    const detalhes = criarDetalhes({
        tocar: (tarefa, opcoes) => tocarArquivo(tarefa, opcoes), abrirPasta, excluir, agrupar, editar, aoFechar: () => detalhes.esconder(),
        aoMudar: () => { for (const r of itens.values()) marcarEstado(r); },
        // O que toca depois da escolhida aparece embaixo dela.
        depoisDe: tarefa => {
            // No aleatório, a ordem só existe depois de tocar.
            const sorteada = emAleatorio() && tipoDe(tarefa) === "audio";
            const lista = emSequencia(tarefa) && !sorteada ? daLista(tipoDe(tarefa)) : [];
            return lista.slice(lista.findIndex(t => t.id === tarefa.id) + 1 || lista.length);
        },
    });
    /** A mídia da lista ou a que está na mesa, que pode ter ficado fora do filtro aberto. */
    const conhecida = id => itens.get(id)?.tarefa ?? (detalhes.atual()?.id === id ? detalhes.atual() : null);
    // Quem está no player, para marcar a peça com as barras em movimento.
    let noPlayer = null;
    let tocando = false;
    let estavaNaMesa = false;
    document.addEventListener("player", evento => {
        const {id, tarefa, naMesa} = evento.detail;
        noPlayer = id;
        tocando = evento.detail.tocando;
        // Os dados e as ações embaixo do player são sempre os da mídia que toca nele.
        if (naMesa && tarefa && detalhes.atual()?.id !== id) mostrarDaFila(tarefa);
        // Na barra, a mesma mídia não fica também na mesa, parada e com outro botão de tocar.
        else if (!naMesa && id && lado.matches && detalhes.atual()?.id === id) {
            if (estavaNaMesa) detalhes.esconder();
            else if ($("mesa").dataset.foco === "detalhes") queueMicrotask(mostrarNaMesa);
        }
        estavaNaMesa = naMesa;
        for (const r of itens.values()) marcarEstado(r);
    });
    /** A fila de reprodução traz só o necessário para tocar; o resto vem da lista ou do servidor. */
    async function mostrarDaFila(tarefa) {
        const daLista = itens.get(tarefa.id)?.tarefa;
        detalhes.mostrar(daLista ?? tarefa);
        if (daLista || tarefa.finalizado_em) return;
        try {
            const completa = await obterDownload(tarefa.id);
            if (detalhes.atual()?.id === tarefa.id) detalhes.mostrar(completa);
        } catch { /* ficam os dados que já estavam */ }
    }
    const lado = matchMedia("(min-width: 1000px)");
    const ondas = criarVigiaDeOndas();
    const pecas = () => [...secao.querySelectorAll(".biblioteca-lista:not([hidden]) > .item, .biblioteca-grupo")];

    /** Clique numa mídia: ela vai para a mesa, e a capa voa até lá. A que já toca volta a ocupar a mesa. */
    function detalhar(tarefa) {
        if (tarefa.id === noPlayer) { mostrarNaMesa(); return; }
        ceder();
        const li = itens.get(tarefa.id)?.li;
        const capa = li?.querySelector(".miniatura");
        const de = capa?.getBoundingClientRect();
        const outra = detalhes.atual()?.id !== tarefa.id;
        detalhes.mostrar(tarefa);
        $("detalhes").dataset.escolhida = "";
        if (outra && de) voar({getBoundingClientRect: () => de}, document.querySelector(".detalhes-capa"), capa.querySelector("img:not([hidden])")?.src);
    }

    // ----- Capas vivas: a peça sob o ponteiro roda o próprio vídeo. Nada se mexe sozinho.
    const previa = criarPrevia();
    let sobre = null;
    let esperaPrevia = null;
    function animarPeca(li) {
        const tarefa = itens.get(li?.dataset.id)?.tarefa;
        if (tarefa && li.parentElement?.dataset.modo === "grade" && tipoDe(tarefa) === "video" && disponivel(tarefa)) previa.mostrar(li, tarefa);
        else previa.esconder();
    }
    function agendarPrevia(li, espera) {
        clearTimeout(esperaPrevia);
        esperaPrevia = setTimeout(() => animarPeca(li), espera);
    }
    secao.addEventListener("pointerover", evento => {
        const li = evento.target.closest(".item[data-tipo=video]");
        if (evento.pointerType !== "mouse" || !li || li === sobre) return;
        sobre = li;
        agendarPrevia(li, 110);
    });
    secao.addEventListener("pointerout", evento => {
        if (!sobre || sobre.contains(evento.relatedTarget)) return;
        sobre = null;
        agendarPrevia(null, 60);
    });
    document.addEventListener("visibilitychange", () => agendarPrevia(document.hidden ? null : sobre, 200));
    document.addEventListener("player", () => agendarPrevia(sobre, 300));
    acompanharEscolha($("biblioteca-tipos"));

    function salvarPreferencias() {
        try { localStorage.setItem(PREFERENCIAS, JSON.stringify({exibicao: modo, exibicaoVideos: modoVideos, ordem, ordemColecao, tipo})); } catch { /* armazenamento indisponível */ }
    }

    /** Em Todos os vídeos são sempre peças, mesmo sem outro tipo na biblioteca; o resto segue a escolha. */
    const modoAtual = () => (secao.dataset.vista === "video" ? modoVideos : modo);
    function marcarModo() {
        const atual = modoAtual();
        const emTodos = secao.dataset.vista === "todos";
        for (const l of [...listas, $("biblioteca-lista-grupos")]) l.dataset.modo = emTodos ? "grade" : atual;
        $("biblioteca-modo-lista").setAttribute("aria-pressed", String(atual === "lista"));
        $("biblioteca-modo-grade").setAttribute("aria-pressed", String(atual === "grade"));
    }
    marcarModo();

    function marcarTipo() {
        for (const botao of $("biblioteca-tipos").querySelectorAll("button")) {
            botao.setAttribute("aria-pressed", String(botao.dataset.tipo === tipo));
        }
    }
    marcarTipo();

    function marcarEstado(r) {
        const marcado = selecionados.has(r.li.dataset.id);
        r.li.setAttribute("aria-selected", String(marcado));
        const aqui = r.li.dataset.id === noPlayer;
        r.li.toggleAttribute("data-no-player", aqui);
        trocarIcone(r.botaoTocar, aqui && tocando ? "#i-pausar" : "#i-tocar");
        const ponto = marcarProgresso(r, aqui);
        if (!r.botaoTocar.disabled) {
            r.botaoTocar.title = aqui && tocando ? "Pausar" : ponto ? `Continuar de ${formatarRelogio(ponto.segundos)}` : "Reproduzir";
            r.botaoTocar.setAttribute("aria-label", `${r.botaoTocar.title} ${r.nomeFalado}`);
        }
        if (detalhes.atual()?.id === r.li.dataset.id) r.li.setAttribute("aria-current", "true");
        else r.li.removeAttribute("aria-current");
        r.marcar.setAttribute("aria-checked", String(marcado));
        r.menu.item("tocar").lastChild.textContent = aqui && tocando ? "Pausar" : "Reproduzir";
        r.menu.item("selecionar").lastChild.textContent = marcado ? "Desmarcar" : "Selecionar";
    }

    function atualizarSelecao() {
        for (const id of [...selecionados]) if (!itens.has(id)) selecionados.delete(id);
        for (const r of itens.values()) marcarEstado(r);
        const n = selecionados.size;
        if (n > 0 || escolhendo) secao.dataset.selecionando = ""; else delete secao.dataset.selecionando;
        $("biblioteca-selecionar").setAttribute("aria-pressed", String(escolhendo || n > 0));
        $("biblioteca-selecionar").textContent = escolhendo || n > 0 ? "Cancelar seleção" : "Selecionar";
        $("selecao-contagem").textContent = n === 1 ? "1 selecionado" : `${formatarContagem(n)} selecionados`;
        const todos = naTela.length > 0 && naTela.every(id => selecionados.has(id));
        $("selecao-todos").hidden = !grupoAtual;
        $("selecao-todos").textContent = todos ? "Desmarcar todos" : "Selecionar exibidos";
        const indisponivel = contextoPendente || organizando || !n;
        $("selecao-excluir").disabled = indisponivel || preparandoExclusao;
        $("selecao-tocar").disabled = indisponivel || !naTela.some(id =>
            selecionados.has(id) && disponivel(itens.get(id).tarefa));
        for (const id of ["selecao-agrupar", "selecao-artista", "selecao-retirar"]) {
            $(id).disabled = indisponivel || n > LIMITE_ORGANIZACAO;
            $(id).title = n > LIMITE_ORGANIZACAO ? "Escolha até 1000 arquivos por vez" : "";
        }
        $("selecao-retirar").hidden = !grupoAtual;
        if (n > 0) { barra.dataset.visivel = ""; barra.inert = false; }
        else {
            if (barra.contains(document.activeElement)) recolherFoco();
            delete barra.dataset.visivel; barra.inert = true;
        }
    }

    /** Quem perdeu o lugar fica na vista aberta. Na busca, o Ctrl+Z seria do campo e não desfaria a exclusão. */
    function recolherFoco() {
        const lugar = grupoAtual ? $("biblioteca-grupo-titulo") : document.querySelector("#biblioteca-tipos [aria-pressed='true']");
        lugar?.focus({preventScroll: true});
    }

    function vizinhoQueFica(li, ids) {
        for (const passo of ["nextElementSibling", "previousElementSibling"]) {
            for (let outro = li[passo]; outro; outro = outro[passo]) if (ids.has(outro.dataset.id)) return outro;
        }
        return null;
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
        escolhendo = false;
        selecionados.clear();
        ancora = null;
        atualizarSelecao();
    }

    function redesenhar() {
        if (contextoPendente) return;
        assinatura = "";
        renderizar({itens: ultimos, total}, busca.value.trim());
    }

    function disponivel(tarefa) {
        return Boolean(tarefa) && tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;
    }

    function cancelarReproducaoPendente() {
        pedidoReproducao?.abort();
        pedidoReproducao = null;
        travarTocar(contextoPendente);
    }

    function travarTocar(travado) {
        for (const id of ["biblioteca-tocar-tudo", "biblioteca-tocar-grupo", "biblioteca-aleatorio"]) $(id).disabled = travado;
    }

    /** Lê os áudios ou os vídeos do escopo aos poucos, na ordem da lista: cada chamada traz os seguintes. */
    function paginasDeMidia(grupo, filtros, sinal) {
        let apos = null;
        return async () => {
            let faixas;
            // Uma página pode conter só arquivos indisponíveis ou à espera do "Desfazer".
            do {
                const pagina = await obterReproducaoBiblioteca(grupo, apos, sinal, filtros);
                apos = pagina.proximo;
                faixas = pagina.itens.filter(t => !ocultos.has(t.id));
            } while (!faixas.length && apos && !sinal.aborted);
            return {itens: faixas, temMais: Boolean(apos)};
        };
    }

    /** O botão do cabeçalho toca o recorte exibido; o cartão toca o grupo inteiro. Os dois na ordem da tela, ou sorteados. */
    async function reproduzir(grupo, {recorte = false, sortear = false} = {}) {
        if (contextoPendente) return;
        cancelarReproducaoPendente();
        const pedido = new AbortController();
        pedidoReproducao = pedido;
        const filtros = {busca: recorte ? busca.value.trim() : "", origem: recorte ? origem : "", ordem: grupo ? ordemColecao : ordem};
        const filtrado = Boolean(filtros.busca || filtros.origem);
        travarTocar(true);
        try {
            const composicao = await obterComposicaoBiblioteca(grupo, pedido.signal);
            if (pedido.signal.aborted) return;
            const video = Boolean(grupo) && queToca(composicao, recorte) === "video";
            filtros.tipo = video ? "video" : "audio";
            if (!composicao[video ? "videos" : "audios"]) {
                mostrarMensagem({tipo: "aviso", titulo: "Nenhum áudio na biblioteca", texto: composicao.videos
                    ? "Os vídeos tocam em sequência dentro das coleções." : "Adicione arquivos de áudio para usar esta função."});
                return;
            }
            if (grupo && !video && composicao.videos && !filtrado) {
                const confirmar = await dialogoBiblioteca({
                    id: "reproduzir-audios-titulo", titulo: "Reproduzir somente os áudios?",
                    texto: `Esta coleção tem ${formatarContagem(composicao.audios)} áudio(s) e ${formatarContagem(composicao.videos)} vídeo(s). Para assistir aos vídeos, abra a coleção e escolha um deles.`,
                    rotulo: "Reproduzir áudios",
                });
                if (!confirmar || pedido.signal.aborted) return;
            }
            const proximas = paginasDeMidia(grupo, filtros, pedido.signal);
            const primeiras = [];
            let temMais = true;
            // No aleatório, a primeira pode ser qualquer uma: a lista vem inteira antes.
            do {
                const pagina = await proximas();
                if (pedido.signal.aborted) return;
                primeiras.push(...pagina.itens);
                temMais = pagina.temMais;
            } while (sortear && temMais);
            if (!primeiras.length) {
                const [um, varios] = video ? ["vídeo", "vídeos"] : ["áudio", "áudios"];
                mostrarMensagem(filtrado
                    ? {tipo: "aviso", titulo: `Nenhum ${um} disponível nesta busca`, texto: `Nenhum ${um} acessível no disco corresponde à busca ou à plataforma escolhida.`}
                    : {tipo: "aviso", titulo: `Os ${varios} estão indisponíveis`, texto: `Os arquivos de ${um} cadastrados não estão acessíveis no disco. Verifique a pasta da biblioteca.`});
                return;
            }
            // O player busca a próxima página quando chega ao fim do lote local.
            pedidoReproducao = null;
            tocarFila(primeiras, temMais ? proximas : null, () => pedido.abort(), {sortear});
        } catch (erro) {
            if (!pedido.signal.aborted) mostrarErro("Não foi possível abrir a sequência", erro);
        } finally {
            if (pedidoReproducao === pedido || !pedidoReproducao) {
                pedidoReproducao = null;
                travarTocar(contextoPendente);
            }
        }
    }

    const daLista = qual => ultimos.filter(t => tipoDe(t) === qual && disponivel(t) && !ocultos.has(t.id));
    /** Uma música puxa as outras da lista. Um vídeo, só dentro de uma coleção. */
    const emSequencia = tarefa => tipoDe(tarefa) === "audio" || Boolean(grupoAtual);
    /** Músicas e vídeos não se misturam: a coleção toca as músicas, ou os vídeos quando só há eles ou só eles estão na tela. */
    const queToca = (composicao, recorte = true) => (!composicao.audios || recorte && tipo === "video" ? "video" : "audio");

    function tocarArquivo(tarefa, opcoes = {}) {
        cancelarReproducaoPendente();
        const qual = tipoDe(tarefa);
        const lista = daLista(qual);
        // A lista na tela pode ser só o começo: o player busca o resto quando chegar perto do fim.
        const faltam = !contextoPendente && (porTipo ? lista.length < porTipo[qual] : ultimos.length < total);
        if (emSequencia(tarefa) && (lista.length > 1 || faltam) && lista.some(t => t.id === tarefa.id) && tarefa.id !== noPlayer) {
            const pedido = new AbortController();
            const filtros = {busca: busca.value.trim(), origem, ordem: ordemAtual(), tipo: qual};
            tocarFila(lista, faltam ? paginasDeMidia(grupoAtual?.id ?? null, filtros, pedido.signal) : null, () => pedido.abort(), {...opcoes, inicio: tarefa.id});
        }
        else tocar(tarefa, {outros: qual === "video" ? lista : [], ...opcoes});
    }

    /** Os marcados, na ordem da tela. Com músicas e vídeos juntos, só as músicas. */
    function tocarSelecao() {
        const marcados = naTela.filter(id => selecionados.has(id)).map(id => itens.get(id).tarefa).filter(disponivel);
        const audios = marcados.filter(t => tipoDe(t) === "audio");
        if (!marcados.length) return;
        cancelarReproducaoPendente();
        tocarFila(audios.length ? audios : marcados, null, null, {sortear: false});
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

    function agrupar(criar, ids = [...selecionados]) {
        return executarOrganizacao(async () => {
            const anterior = contexto();
            if (!ids.length || ids.length > LIMITE_ORGANIZACAO) return;
            const valor = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo",
                titulo: criar ? "Criar coleção" : "Escolher uma coleção",
                rotulo: criar ? "Criar coleção" : "Mover arquivos",
                controlar: criar ? campoNome() : escolherGrupo(grupoAtual?.id),
            });
            if (!valor || contexto() !== anterior || ids.some(id => !conhecida(id) || ocultos.has(id))) return;
            if (criar) await criarColecaoBiblioteca(valor, ids);
            else await alterarGrupoBiblioteca(valor, "mover", {ids});
            limparSelecao();
            // Com as coleções fora da tela, nada mais diria que deu certo.
            if (tipo || grupoAtual) mostrarMensagem({tipo: "ok", titulo: criar ? "Coleção criada" : ids.length === 1 ? "Arquivo movido" : "Arquivos movidos",
                texto: criar ? valor : `${ids.length === 1 ? "Está" : "Estão"} na coleção escolhida.`});
            await carregar();
        });
    }

    /** Artistas que já estão na tela, para escrever sempre do mesmo jeito. */
    const artistasConhecidos = () => [...new Set([...itens.values()].map(r => nomeDaMidia(r.tarefa).secundario).filter(Boolean))]
        .sort((a, b) => a.localeCompare(b, "pt-BR"));

    async function gravarNomes(nomes) {
        await editarNomes(nomes);
        const novos = new Map(nomes.map(({id, nome, artista}) => [id, {nome, artista: nome === null ? null : artista}]));
        document.dispatchEvent(new CustomEvent("nomes", {detail: novos}));
        // A mídia da mesa pode estar fora do filtro aberto e não vir na lista.
        const naMesa = detalhes.atual();
        if (novos.has(naMesa?.id)) detalhes.mostrar({...naMesa, ...novos.get(naMesa.id)});
        await carregar();
    }

    function editar(id) {
        const tarefa = conhecida(id);
        return tarefa && executarOrganizacao(async () => {
            const nomes = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: "Editar nome e artista", rotulo: "Salvar",
                texto: "O arquivo na pasta continua com o nome antigo.", controlar: campoNomeEArtista(tarefa, artistasConhecidos()),
            });
            if (nomes) await gravarNomes(nomes);
        });
    }

    function mudarArtista() {
        return executarOrganizacao(async () => {
            const tarefas = [...selecionados].map(conhecida).filter(Boolean);
            if (!tarefas.length || tarefas.length > LIMITE_ORGANIZACAO) return;
            const nomes = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: "Mudar o artista", rotulo: "Salvar",
                resumo: resumirArquivos(tarefas), controlar: campoArtista(tarefas, artistasConhecidos()),
            });
            if (!nomes) return;
            limparSelecao();
            await gravarNomes(nomes);
        });
    }

    /** O programa recebe até mil arquivos por pedido. */
    async function moverEmLotes(grupo, ids) {
        for (let i = 0; i < ids.length; i += LIMITE_ORGANIZACAO) await alterarGrupoBiblioteca(grupo, "mover", {ids: ids.slice(i, i + LIMITE_ORGANIZACAO)});
    }

    async function criarColecaoCom(titulo, ids) {
        const {id} = await criarColecaoBiblioteca(titulo, ids.slice(0, LIMITE_ORGANIZACAO));
        await moverEmLotes(id, ids.slice(LIMITE_ORGANIZACAO));
    }

    function novaColecao() {
        return executarOrganizacao(async () => {
            const titulo = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: "Nova coleção", rotulo: "Escolher arquivos", controlar: campoNome(),
            });
            if (!titulo) return;
            const ids = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: `Arquivos para ${titulo}`, rotulo: "Criar coleção", classe: "escolher-arquivos", controlar: escolherArquivos(),
            });
            if (!ids?.length) return;
            await criarColecaoCom(titulo, ids);
            await carregar();
        });
    }

    function adicionarAoGrupo(grupo) {
        return executarOrganizacao(async () => {
            const ids = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo",
                titulo: `Adicionar arquivos a ${grupo.titulo}`,
                rotulo: "Mover arquivos",
                classe: "escolher-arquivos", controlar: escolherArquivos(grupo.id),
            });
            if (!ids?.length) return;
            await moverEmLotes(grupo.id, ids);
            await carregar();
        });
    }

    function renomear(grupo) {
        return executarOrganizacao(async () => {
            const titulo = await dialogoBiblioteca({
                id: "organizar-biblioteca-titulo", titulo: "Renomear coleção", rotulo: "Salvar nome",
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
                texto: "A coleção deixa de existir. Os arquivos continuam na biblioteca e na pasta de downloads.",
            });
            if (!confirmado) return;
            await alterarGrupoBiblioteca(grupo.id, "desagrupar");
            mostrarMensagem({tipo: "ok", titulo: "Arquivos desagrupados", texto: "Os arquivos continuam na biblioteca e na pasta de downloads."});
            if (grupoAtual?.id === grupo.id) sairDoGrupo();
            else await carregar();
        });
    }

    function confirmarExclusao(alvo, reproduzindo, grupo, indisponiveis = 0) {
        const n = alvo.length;
        const conhecidos = alvo.map(conhecida).filter(Boolean);
        return dialogoBiblioteca({
            id: "confirmar-exclusao-titulo",
            titulo: grupo ? `Excluir ${grupo.titulo} e seus arquivos?`
                : n === 1 ? "Excluir arquivo?" : `Excluir ${formatarContagem(n)} arquivos?`,
            resumo: !grupo && conhecidos.length === n ? resumirArquivos(conhecidos) : null,
            texto: (grupo ? `${formatarContagem(n)} arquivos desta coleção serão excluídos. ` : "") +
                (n === 1 ? "O arquivo sai da biblioteca e da pasta de downloads." : "Os arquivos saem da biblioteca e da pasta de downloads.") +
                " Dá para desfazer nos segundos seguintes." +
                // Remover o registro de um arquivo indisponível não apaga nada no disco.
                (indisponiveis ? ` ${indisponiveis === n ? (n === 1 ? "Este item está indisponível" : "Estes itens estão indisponíveis")
                    : `${formatarContagem(indisponiveis)} item(ns) indisponível(is)`}: só o registro sai da biblioteca; nenhum arquivo é apagado. Se você moveu a pasta, procure os arquivos em Configurações antes.` : "") +
                (reproduzindo ? " A reprodução deste arquivo será encerrada se a exclusão for efetivada." : ""),
            rotulo: "Excluir", perigo: true,
        });
    }

    function excluir(ids) {
        const alvo = ids.filter(id => conhecida(id) && !ocultos.has(id));
        // O servidor só apaga o que ainda é da coleção; a mídia da mesa pode não ser dela.
        return prepararExclusao(async () => alvo, alvo.every(id => itens.has(id)) ? grupoAtual?.id ?? null : null);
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
            const indisponiveis = grupo ? 0 : alvo.filter(id => !disponivel(conhecida(id))).length;
            if (!await confirmarExclusao(alvo, emUso(alvo), grupo, indisponiveis)) return;
            if (contexto() !== anterior || (!grupo && alvo.some(id => !conhecida(id)))) return;
            adiarExclusao(alvo, grupoId, grupo, indisponiveis);
        } catch (erro) {
            mostrarErro("Não foi possível preparar a exclusão", erro);
        } finally {
            preparandoExclusao = false;
            atualizarSelecao();
        }
    }

    function adiarExclusao(alvo, grupoId, grupo, indisponiveis = 0) {
        for (const id of alvo) { ocultos.add(id); selecionados.delete(id); }
        suspender(alvo);
        if (grupo) gruposOcultos.add(grupo.id);
        deslizar(pecas, redesenhar);
        const restaurar = () => {
            for (const id of alvo) ocultos.delete(id);
            suspender(alvo, {voltar: true});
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
                    // Itens já indisponíveis não tinham arquivo a apagar: não entram no aviso.
                    falhas = Math.max(0, falhas - indisponiveis);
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
        const totais = {total: c?.total, videos: c?.videos, audios: c?.audios, colecoes: grupoAtual ? 0 : colecoesDaOrigem};
        // Numa coleção só de vídeos ou só de áudios não há o que filtrar.
        $("biblioteca-tipos").hidden = Boolean(grupoAtual) && !(c.videos && c.audios);
        for (const el of $("biblioteca-tipos").querySelectorAll("[data-total]")) {
            if (el.dataset.total === "colecoes") el.parentElement.hidden = Boolean(grupoAtual);
            el.textContent = totais[el.dataset.total] ? formatarContagem(totais[el.dataset.total]) : "";
        }
        if (grupoAtual) preencherTopoDoGrupo(grupoAtual, {capas: $("biblioteca-grupo-capas"), tipo: $("biblioteca-grupo-tipo"), resumo: $("biblioteca-grupo-resumo")});
        // A mesma cápsula em toda parte: no título de cada seção e, na vista de um tipo só, nas ferramentas.
        const porTipoDeMidia = {
            audio: {audios: c?.audios, segundos: c?.segundos_audio},
            video: {videos: c?.videos, segundos: (c?.segundos ?? 0) - (c?.segundos_audio ?? 0)},
        };
        const totaisDe = nome => (!grupoAtual && c?.[`${nome}s`] ? porTipoDeMidia[nome] : {});
        for (const nome of ["audio", "video"]) preencherTotais($(`biblioteca-resumo-${nome}`), totaisDe(nome));
        preencherTotais($("biblioteca-resumo-vista"), busca.value.trim() ? {} : totaisDe(tipo));
        const contagem = $("biblioteca-contagem");
        contagem.hidden = !c?.total;
        contagem.textContent = formatarContagem(c?.total ?? 0);
        // Fora de uma coleção, os totais já são os da plataforma escolhida.
        const filtrado = Boolean(busca.value.trim() || (origem && grupoAtual));
        const video = Boolean(grupoAtual) && queToca(c) === "video";
        const quantos = (video ? c.videos : c?.audios) ?? 0;
        // A busca pode não achar nada do que o botão toca.
        const achados = filtrado && ultimos.length >= total ? ultimos.filter(t => tipoDe(t) === (video ? "video" : "audio")).length : quantos;
        const nada = !achados;
        $("biblioteca-tocar-grupo").hidden = !grupoAtual || nada;
        $("biblioteca-tocar-tudo").hidden = !!grupoAtual || tipo === "video" || tipo === "colecoes" || nada;
        $("biblioteca-aleatorio").hidden = video || achados < 2 || $("biblioteca-tocar-grupo").hidden && $("biblioteca-tocar-tudo").hidden;
        for (const [id, rotulo] of [["biblioteca-tocar-tudo", "Tocar tudo"], ["biblioteca-tocar-grupo", c?.videos && c.audios ? "Tocar áudios" : "Tocar coleção"]]) {
            $(id).querySelector("strong").textContent = filtrado ? "Tocar o que foi encontrado" : rotulo;
        }
        const dica = $("biblioteca-reproducao-dica");
        dica.hidden = !c?.videos || video;
        dica.textContent = grupoAtual ? "Este botão toca só os áudios. Para assistir, escolha um vídeo." : "Este botão toca só os áudios.";
        menuAtual?.mostrar("tocar", Boolean(grupoAtual?.audios || grupoAtual?.videos));
    }

    function renderizarContexto() {
        const titulo = $("biblioteca-grupo-titulo");
        titulo.textContent = grupoAtual?.titulo ?? "";
        titulo.hidden = !grupoAtual;
        $("biblioteca-grupo-topo").hidden = !grupoAtual;
        $("biblioteca-voltar").hidden = !grupoAtual;
        $("biblioteca-caminho").hidden = !grupoAtual;
        marcarVista();
        marcarTipo();
        marcarOrdem();
        atualizarReproducaoContexto();
        const recipiente = $("biblioteca-grupo-menu");
        menuAtual?.remover();
        menuAtual = grupoAtual ? menuGrupo(grupoAtual, {...acoesGrupo, abrir: null}) : null;
        recipiente.replaceChildren(...(menuAtual ? [menuAtual.botao] : []));
        recipiente.hidden = !menuAtual || gruposOcultos.has(grupoAtual.id);
    }

    /** O foco só acompanha a troca de vista se estava na biblioteca (não no player, por exemplo). */
    function focoNaBiblioteca() {
        const foco = document.activeElement;
        return !foco || foco === document.body || naBiblioteca(foco);
    }

    /**
     * Abrir um grupo cria uma entrada de histórico com a mesma URL; Voltar do navegador
     * a consome e fecha o grupo. `historico`: a abertura veio de Avançar (a entrada já existe).
     */
    function entrarNoGrupo(grupo, {historico = false} = {}) {
        if ((contextoPendente && !historico) || gruposOcultos.has(grupo.id) || grupoAtual) return;
        cancelarReproducaoPendente();
        retorno = {busca: busca.value, tipo, paginas, paginasGrupos, rolagem: lerRolagem()};
        if (!historico) {
            // A biblioteca devolve a rolagem depois de recarregar as páginas.
            history.scrollRestoration = "manual";
            history.pushState({[HISTORICO]: {id: grupo.id, titulo: grupo.titulo}}, "");
        }
        const focar = focoNaBiblioteca();
        busca.value = "";
        // A mídia escolhida antes não é desta coleção: a mesa volta ao início. O que toca continua nela.
        detalhes.esconder();
        // A coleção abre inteira; o filtro volta com a biblioteca.
        tipo = "";
        grupoAtual = {...grupo};
        renderizarContexto();
        if (focar) $("biblioteca-grupo-titulo").focus({preventScroll: true});
        // A coleção abre no começo da página, com o nome dela em cima.
        recomecar({rolagem: inicioDaBiblioteca()});
    }

    /**
     * Fecha o grupo e devolve a busca, as páginas e a rolagem de antes. Saídas forçadas
     * (grupo desfeito, excluído ou vazio) trocam a entrada do grupo por uma da biblioteca,
     * para Avançar não reabrir um grupo que já não existe.
     */
    function sairDoGrupo({manterHistorico = false} = {}) {
        if (!grupoAtual) return;
        cancelarReproducaoPendente();
        if (!manterHistorico && grupoDoHistorico()?.id === grupoAtual.id) history.replaceState(null, "");
        const anterior = retorno;
        retorno = null;
        const focar = focoNaBiblioteca();
        grupoAtual = null;
        tipo = anterior?.tipo ?? tipo;
        busca.value = anterior?.busca ?? "";
        renderizarContexto();
        if (focar) busca.focus({preventScroll: true});
        recomecar({paginas: anterior?.paginas, paginasGrupos: anterior?.paginasGrupos, rolagem: anterior?.rolagem});
    }

    /** Botão "Biblioteca": fecha na hora e consome a entrada do grupo, como o Voltar do navegador. */
    function voltarDoGrupo() {
        const daEntrada = Boolean(grupoAtual) && grupoDoHistorico()?.id === grupoAtual.id;
        sairDoGrupo({manterHistorico: daEntrada});
        if (daEntrada) history.back();
    }

    /** A marca: nada escolhido, a biblioteca inteira e do começo. O que toca segue na barra. */
    function irAoInicio() {
        ceder();
        detalhes.esconder();
        const mudou = Boolean(grupoAtual || tipo || busca.value || origem);
        // Sem o que devolver, sair da coleção já deixa a biblioteca inteira.
        if (grupoAtual) { retorno = null; voltarDoGrupo(); }
        busca.value = "";
        escolherOrigem("");
        if (mudou) escolherTipo(""); else limparSelecao();
        $("conteudo").scrollTo({top: 0});
        scrollTo({top: 0});
    }

    /** Ajusta a vista à entrada de histórico atual (Voltar ou Avançar). */
    function sincronizarHistorico() {
        if (document.querySelector("dialog[open]")) {
            sincronizarAoFechar = true;
            fimDosDialogos.observe(document.body, {subtree: true, childList: true, attributes: true, attributeFilter: ["open"]});
            return;
        }
        sincronizarAoFechar = false;
        const alvo = grupoDoHistorico();
        if (!alvo) history.scrollRestoration = "auto";
        if (alvo?.id === grupoAtual?.id) return;
        if (grupoAtual) sairDoGrupo({manterHistorico: true});
        if (alvo) entrarNoGrupo(alvo, {historico: true});
    }

    function renderizarGrupos() {
        const conhecidos = grupoAtual ? [] : grupos.filter(g => !gruposOcultos.has(g.id));
        const amostra = tipo !== "colecoes";
        const visiveis = amostra ? conhecidos.slice(0, NA_AMOSTRA.grupos) : conhecidos;
        const ids = new Set(visiveis.map(g => g.id));
        const recipiente = $("biblioteca-lista-grupos");
        for (const [id, cartao] of cartoes) {
            if (ids.has(id)) continue;
            if (cartao.li.contains(document.activeElement) || cartao.menu.menu.contains(document.activeElement)) {
                recolherFoco();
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
        $("biblioteca-grupos").hidden = !visiveis.length && (grupoAtual || tipo !== "colecoes");
        $("biblioteca-mais-grupos").hidden = amostra || grupos.length >= totalGrupos;
        const quantos = totalGrupos - (grupos.length - conhecidos.length);
        $("biblioteca-todos-grupos").hidden = !amostra || quantos <= visiveis.length;
        $("biblioteca-todos-grupos").setAttribute("aria-label", `Ver todas as ${formatarContagem(quantos)} coleções`);
        $("biblioteca-grupo-menu").hidden = !menuAtual || gruposOcultos.has(grupoAtual.id);
        return visiveis.length;
    }

    /** Um aviso só, no alto, em vez de a mesma explicação em cada arquivo. */
    function avisarAusentes(tarefas) {
        const ausentes = tarefas.filter(t => !disponivel(t)).length;
        $("biblioteca-ausentes").hidden = !ausentes;
        $("biblioteca-ausentes").querySelector("strong").textContent = ausentes === 1 ? "Um arquivo não está mais na pasta de downloads"
            : ausentes === tarefas.length ? "Nenhum destes arquivos está na pasta de downloads"
            : `${formatarContagem(ausentes)} arquivos não estão mais na pasta de downloads`;
    }

    function renderizar({itens: recebidas, total: totalServidor}, termo) {
        const gruposVisiveis = renderizarGrupos();
        const presentes = recebidas.filter(t => !ocultos.has(t.id));
        const totalVisivel = Math.max(0, totalServidor - (recebidas.length - presentes.length));
        // Vídeos e áudios juntos ficam em blocos separados, na ordem em que aparecem na tela.
        const porGrupo = {audio: presentes.filter(t => tipoDe(t) === "audio"), video: presentes.filter(t => tipoDe(t) === "video")};
        // Embaixo das coleções, mesmo um tipo só leva o título dele.
        const emTodos = !grupoAtual && !tipo && !termo;
        const dividir = Boolean(presentes.length && (emTodos || gruposVisiveis || (porGrupo.video.length && porGrupo.audio.length)));
        // Cada parte ainda sem nada mostra os cartões dela. Busca, filtro e coleção aberta, nunca.
        const exemplos = grupoAtual || termo || origem ? []
            : tipo ? (totalVisivel || gruposVisiveis ? [] : [tipo])
            : totalVisivel >= FIM_DOS_EXEMPLOS ? []
            : [!gruposVisiveis && "colecoes", !porGrupo.audio.length && "audio", !porGrupo.video.length && "video"].filter(Boolean);
        const amostra = (porTipo || (!tipo && exemplos.length)) && dividir;
        const tarefas = Object.entries(porGrupo).flatMap(([nome, itensDoTipo]) => (amostra ? itensDoTipo.slice(0, NA_AMOSTRA[nome]) : itensDoTipo));
        const nova = JSON.stringify([escopo(), termo, origem, tipo, ordemAtual(), paginas, porTipo, totalVisivel, gruposVisiveis, tarefas.map(t => [t.id, t.titulo, t.nome, t.artista, t.arquivo_url, t.tamanho_bytes, t.duracao, t.grupo_titulo, t.finalizado_em])]);
        if (nova === assinatura) return;
        assinatura = nova;
        status.textContent = totalVisivel > 0
            ? `${formatarContagem(totalVisivel)} ${totalVisivel === 1 ? "arquivo" : "arquivos"}` +
                (termo && gruposVisiveis ? ` e ${formatarContagem(totalGrupos)} ${totalGrupos === 1 ? "coleção" : "coleções"}` : "")
            : termo ? "Nenhum arquivo corresponde à busca."
            : origem ? (tipo === "colecoes" ? (gruposVisiveis ? "" : `Nenhuma coleção com arquivos do ${NOMES_ORIGEM[origem]}.`)
                : `${tipo === "audio" ? "Nenhum áudio" : tipo === "video" ? "Nenhum vídeo" : "Nenhum arquivo"} do ${NOMES_ORIGEM[origem]}.`)
            : tipo === "colecoes" ? (gruposVisiveis ? "" : !termo ? "Nenhuma coleção ainda. Junte vídeos e áudios do seu jeito." : "Nenhuma coleção com esse nome.")
            : tipo ? `Nenhum ${tipo === "audio" ? "áudio" : "vídeo"} na biblioteca.`
            : grupoAtual ? "Nenhum arquivo nesta coleção."
            : "Nenhum download concluído ainda.";
        status.toggleAttribute("data-discreto", (totalVisivel > 0 && !termo) || exemplos.length > 0);
        if (totalVisivel > tarefas.length && tarefas.length > 0) status.textContent += ` · ${formatarContagem(tarefas.length)} exibidos`;
        // Em Coleções, Áudios ou Vídeos, a lista vazia só quer dizer biblioteca vazia quando os totais também são zero.
        const semNada = !tipo || !(composicaoAtual?.audios || composicaoAtual?.videos || totalColecoes);
        if (!grupoAtual && !gruposVisiveis && totalVisivel === 0 && !termo && !origem && semNada) secao.dataset.vazia = ""; else delete secao.dataset.vazia;
        for (const nome of ["colecoes", "audio", "video"]) $(`inicio-${nome}`).hidden = !exemplos.includes(nome);
        if (exemplos.includes("colecoes")) $("biblioteca-grupos").hidden = true;
        // Sem arquivos, recuperar o que já existia; com eles, montar a primeira coleção.
        const semArquivos = "vazia" in secao.dataset;
        for (const id of ["inicio-restaurar", "inicio-procurar"]) $(id).hidden = !semArquivos;
        $("inicio-nova-colecao").hidden = semArquivos;
        secao.toggleAttribute("data-so-exemplos", exemplos.length > 0 && !totalVisivel && !gruposVisiveis);
        avisarAusentes(presentes);
        const nada = totalVisivel === 0 && !gruposVisiveis && Boolean(termo || origem);
        secao.toggleAttribute("data-nada", nada);
        $("biblioteca-limpar-busca").hidden = !nada;
        $("biblioteca-limpar-busca").textContent = termo ? "Limpar a busca" : "Mostrar todas as plataformas";
        mais.hidden = porTipo !== null || recebidas.length >= totalServidor;
        const ids = new Set(tarefas.map(t => t.id));
        for (const [id, r] of itens) {
            if (ids.has(id)) continue;
            const foco = document.activeElement;
            if (r.li.contains(foco) || r.menu.menu.contains(foco)) {
                const vizinho = vizinhoQueFica(r.li, ids);
                if (vizinho) vizinho.focus({preventScroll: true}); else recolherFoco();
            }
            ondas.esquecer(r.li);
            r.menu.remover(); r.li.remove(); itens.delete(id);
        }
        const foco = document.activeElement;
        const indices = new Map(listas.map(l => [l, 0]));
        for (const tarefa of tarefas) {
            let r = itens.get(tarefa.id);
            if (!r) {
                r = criarItem(tarefa.id, {
                    tocar: (tarefa, opcoes) => { if (!contextoPendente) tocarArquivo(tarefa, opcoes); }, pausar: alternarPlayer,
                    emReproducao: id => id === noPlayer && tocando, detalhar, editar, abrirPasta, alternar, excluir, selecionarFaixa,
                    retirar: () => retirar([tarefa.id]), colecionar: () => agrupar(!totalColecoes, [tarefa.id]),
                    temAncora: () => Boolean(ancora),
                    emSelecao: () => escolhendo || selecionados.size > 0,
                });
                itens.set(tarefa.id, r);
                if (tipoDe(tarefa) === "audio" && disponivel(tarefa)) ondas.observar(r.li);
            }
            const destino = dividir ? secoes[tipoDe(tarefa)].lista : lista;
            const indice = indices.get(destino);
            r.numero.textContent = String(indice + 1).padStart(2, "0");
            if (destino.children[indice] !== r.li) destino.insertBefore(r.li, destino.children[indice] ?? null);
            indices.set(destino, indice + 1);
            atualizarItem(r, tarefa, termo);
            r.menu.mostrar("retirar", Boolean(grupoAtual));
            r.menu.mostrar("colecao", !grupoAtual || totalColecoes > 1);
            r.menu.item("colecao").lastChild.textContent = grupoAtual ? "Pôr em outra coleção" : "Pôr em coleção";
            marcarEstado(r);
        }
        // A mesa acompanha: título novo, arquivo que voltou ou que saiu da biblioteca.
        const naMesa = detalhes.atual();
        if (naMesa) {
            const recente = tarefas.find(t => t.id === naMesa.id);
            if (recente) detalhes.mostrar(recente);
            else if (ocultos.has(naMesa.id)) detalhes.esconder();
        }
        // Passar da lista única para as seções (ou voltar) move o item, e o navegador tira o foco dele.
        if (foco instanceof HTMLElement && secao.contains(foco) && foco !== document.activeElement) foco.focus({preventScroll: true});
        $("biblioteca-secoes").hidden = !dividir && !exemplos.some(nome => nome !== "colecoes");
        $("biblioteca-secoes").toggleAttribute("data-amostra", Boolean(amostra));
        lista.hidden = dividir || !tarefas.length;
        lista.dataset.tipo = porGrupo.video.length ? "video" : "audio";
        // "Tocar tudo" fica no alto da coleção aberta, à direita do título dos áudios ou, na lista deles, nas ferramentas.
        const tocar = $("biblioteca-tocar");
        const cabecalho = secoes.audio.caixa.querySelector(".secao-cabecalho");
        if (grupoAtual) { if (tocar.parentElement !== $("biblioteca-grupo-acoes")) $("biblioteca-grupo-acoes").prepend(tocar); }
        else if (dividir && tocar.parentElement !== cabecalho) $("biblioteca-resumo-audio").before(tocar);
        else if (!dividir && tocar.parentElement !== $("biblioteca-ferramentas")) $("biblioteca-resumo-vista").before(tocar);
        marcarVista();
        marcarModo();
        for (const [nome, s] of Object.entries(secoes)) {
            const escondidos = recebidas.filter(t => ocultos.has(t.id) && tipoDe(t) === nome).length;
            const n = Math.max(0, (porTipo?.[nome] ?? porGrupo[nome].length) - (porTipo ? escondidos : 0));
            s.contagem.textContent = formatarContagem(n);
            s.caixa.hidden = !porGrupo[nome].length;
            s.todos.hidden = !amostra || n <= NA_AMOSTRA[nome];
            s.todos.setAttribute("aria-label", `Ver todos os ${formatarContagem(n)} ${nome === "audio" ? "áudios" : "vídeos"}`);
        }
        naTela = tarefas.map(t => t.id);
        atualizarSelecao();
    }

    /** O CSS decide pelas vistas o que aparece: em "Todos", ordem e exibição não fazem falta. */
    function marcarVista() {
        // Numa coleção só de músicas não há grade: elas são sempre uma lista.
        secao.toggleAttribute("data-so-audio", Boolean(grupoAtual?.audios) && !grupoAtual.videos);
        secao.dataset.vista = grupoAtual ? "grupo" : tipo || (busca.value.trim() ? "busca" : "todos");
    }

    secoes.video.lista.dataset.tipo = "video";
    secoes.audio.lista.dataset.tipo = "audio";

    function marcarOrdem() {
        const seletor = $("biblioteca-ordem");
        seletor.querySelector("[value=colecao]").hidden = !grupoAtual;
        seletor.value = ordemAtual();
    }
    marcarOrdem();

    function escolherOrdem(nova) {
        if (nova === ordemAtual()) return;
        if (grupoAtual) ordemColecao = nova; else ordem = nova;
        marcarOrdem();
        salvarPreferencias();
        recomecar();
    }

    async function abrirPasta() {
        try { await abrirDestino(); }
        catch (erro) { mostrarErro("Não foi possível abrir a pasta", erro); }
    }

    // O filtro de plataforma vale em Coleções, Áudios, Vídeos, na busca e dentro de uma coleção.
    const seletorOrigem = $("biblioteca-origem");
    function escolherOrigem(nova) {
        origem = nova;
        seletorOrigem.value = nova;
        marcarPlataforma(seletorOrigem);
        secao.toggleAttribute("data-filtrando", Boolean(nova));
    }
    $("biblioteca-limpar-busca").addEventListener("click", () => {
        busca.value = "";
        escolherOrigem("");
        busca.focus();
        recomecar();
    });
    let nomesOrigem = [];
    obterOrigens().then(origens => { nomesOrigem = origens; atualizarOrigens(); }).catch(() => {});
    /** Só as plataformas que têm arquivo. */
    function atualizarOrigens() {
        const presentes = nomesOrigem.filter(o => composicaoAtual?.origens?.includes(o.id) || o.id === origem);
        const atuais = [...seletorOrigem.options].slice(1).map(o => o.value);
        if (presentes.map(o => o.id).join() !== atuais.join()) preencherPlataformas(seletorOrigem, presentes);
        seletorOrigem.parentElement.hidden = !presentes.length;
        // A marca da origem só diz algo quando há mais de uma.
        secao.toggleAttribute("data-uma-origem", (composicaoAtual?.origens?.length ?? 0) < 2);
    }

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
        travarTocar(pendente || Boolean(pedidoReproducao));
        mais.disabled = pendente;
        atualizarSelecao();
    }

    /** A resposta pode ser igual à que já está na tela: ainda assim, o aviso de consulta precisa sair. */
    function anunciarConsulta() {
        estadoContexto(true);
        assinatura = "";
        status.textContent = "Consultando biblioteca…";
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

    /** As levas já abertas, em poucos pedidos: o primeiro diz quantos arquivos há, e os outros vêm ao mesmo tempo. */
    async function consultarAbertas(consultar) {
        const quantos = paginas * POR_PAGINA;
        const limite = Math.min(quantos, POR_CONSULTA);
        const primeira = await consultar(0, limite);
        const pedidos = Math.ceil(Math.min(quantos, primeira.total) / limite);
        const outras = await Promise.all(Array.from({length: Math.max(0, pedidos - 1)}, (_, i) => consultar(i + 1, limite)));
        return {itens: semDuplicatas([primeira, ...outras].flatMap(p => p.itens)).slice(0, quantos), total: primeira.total, secoes: null};
    }

    /** Só a leva seguinte. `null` quando a biblioteca mudou nesse meio-tempo: aí a lista inteira é lida de novo. */
    async function consultarSeguinte(consultar) {
        const antes = ultimos;
        if (porTipo || antes.length !== (paginas - 1) * POR_PAGINA) return null;
        const seguinte = await consultar(paginas - 1, POR_PAGINA);
        const itensJuntos = semDuplicatas([...antes, ...seguinte.itens]);
        return seguinte.total === total && itensJuntos.length === Math.min(total, paginas * POR_PAGINA) ? {itens: itensJuntos, total, secoes: null} : null;
    }

    /** Todos é a visão geral e não mostra o filtro: voltar para lá o desliga. */
    function soltarFiltroEmTodos() {
        if (origem && !grupoAtual && !tipo && !busca.value.trim()) escolherOrigem("");
    }

    async function carregar({periodica = false, revalidar = false, continuar = false} = {}) {
        if (periodica && carregando) return;
        if (revalidar && Date.now() - ultimaConsulta < INTERVALO_REVALIDACAO_MS) return;
        ultimaConsulta = Date.now();
        soltarFiltroEmTodos();
        const atual = ++sequencia;
        const termo = busca.value.trim();
        // A rolagem a devolver vale só para esta consulta; uma ação posterior a descarta.
        const rolagem = rolagemPendente;
        rolagemPendente = null;
        carregando = true;
        consultaPeriodica = periodica;
        try {
            const parametros = {busca: termo, origem, tipo, ordem: ordemAtual(), grupo: escopo()};
            // As coleções aparecem em Todos, no filtro próprio e na busca; em Vídeos e Áudios, os arquivos delas já estão na lista.
            const mostrarGrupos = !grupoAtual && (!tipo || tipo === "colecoes" || termo);
            const filtroGrupos = {...parametros, tipo: tipo === "colecoes" ? "" : tipo};
            const consultaGrupos = mostrarGrupos ? consultarPaginas(paginasGrupos, pagina =>
                obterGruposBiblioteca({...filtroGrupos, pagina, limite: POR_PAGINA})) : Promise.resolve([]);
            const consultaColecoes = grupoAtual ? Promise.resolve(null) : obterGruposBiblioteca({limite: 1});
            const consultaColecoesDaOrigem = grupoAtual || !origem ? consultaColecoes : obterGruposBiblioteca({origem, limite: 1});
            const consultaArquivos = async () => {
                if (tipo === "colecoes") return {itens: [], total: 0, secoes: null};
                if (!grupoAtual && !tipo && !termo) {
                    const [videos, audios] = await Promise.all(["video", "audio"].map(t =>
                        obterBiblioteca({...parametros, limite: POR_PAGINA, tipo: t})));
                    if (videos.total && audios.total) return {
                        itens: [...videos.itens, ...audios.itens], total: videos.total + audios.total,
                        secoes: {video: videos.total, audio: audios.total},
                    };
                }
                const consultar = (pagina, limite) => obterBiblioteca({...parametros, pagina, limite});
                return continuar && await consultarSeguinte(consultar) || consultarAbertas(consultar);
            };
            const [resultado, resultadoGrupos, composicao, colecoes, daOrigem, recorte] = await Promise.all([
                consultaArquivos(), consultaGrupos, obterComposicaoBiblioteca(grupoAtual?.id ?? null, undefined, grupoAtual ? "" : origem), consultaColecoes, consultaColecoesDaOrigem,
                grupoAtual && origem ? obterComposicaoBiblioteca(grupoAtual.id, undefined, origem) : null,
            ]);
            if (atual !== sequencia) return;
            if (colecoes) { totalColecoes = colecoes.total; colecoesDaOrigem = daOrigem.total; }
            if (grupoAtual && !resultado.total) {
                const temFiltro = termo || origem || tipo;
                const restante = temFiltro ? await obterBiblioteca({grupo: parametros.grupo, limite: 1}) : resultado;
                if (atual !== sequencia) return;
                if (!restante.total) { sairDoGrupo(); return; }
            }
            if (grupoAtual) {
                const renomeado = typeof composicao.titulo === "string" && composicao.titulo !== grupoAtual.titulo;
                // Com a plataforma escolhida, os totais do alto são os do que está na lista.
                Object.assign(grupoAtual, composicao, {recorte});
                if (renomeado) renderizarContexto();
            } else { composicaoAtual = composicao; atualizarOrigens(); }
            grupos = semDuplicatas(resultadoGrupos.flatMap(r => r.itens));
            totalGrupos = resultadoGrupos[0]?.total ?? 0;
            paginasGrupos = Math.min(paginasGrupos, Math.max(1, Math.ceil(totalGrupos / POR_PAGINA)));
            ultimos = resultado.itens;
            total = resultado.total;
            porTipo = resultado.secoes;
            atualizarReproducaoContexto();
            paginas = porTipo ? 1 : Math.min(paginas, Math.max(1, Math.ceil(total / POR_PAGINA)));
            delete secao.dataset.desatualizada;
            $("biblioteca-recarregar").hidden = true;
            estadoContexto(false);
            // Mais uma leva no fim não tira ninguém do lugar: medir e animar centenas de peças seria só atraso.
            const desenhar = () => renderizar({itens: ultimos, total}, termo);
            if (continuar) desenhar(); else deslizar(pecas, desenhar);
            if (!sobre?.isConnected) { sobre = null; agendarPrevia(null, 0); }
            if (rolagem !== null) rolarPara(rolagem);
        } catch (erro) {
            if (atual === sequencia) {
                assinatura = "";
                cancelarReproducaoPendente();
                limparSelecao();
                estadoContexto(true);
                secao.dataset.desatualizada = "";
                $("biblioteca-recarregar").hidden = false;
                status.removeAttribute("data-discreto");
                status.textContent = "Biblioteca desatualizada. " + erro.message;
            }
        } finally {
            if (atual === sequencia) {
                carregando = false;
                consultaPeriodica = false;
                // Quem rola depressa continua no fim: o vigia só avisa quando algo muda, então recomeça a olhar.
                if (!contextoPendente) { vigiaDoFim?.unobserve(mais); vigiaDoFim?.observe(mais); }
            }
        }
    }

    function recomecar({paginas: abertas = 1, paginasGrupos: abertasGrupos = 1, rolagem = null} = {}) {
        clearTimeout(esperaBusca);
        esperaBusca = null;
        paginas = abertas ?? 1;
        paginasGrupos = abertasGrupos ?? 1;
        rolagemPendente = rolagem;
        soltarFiltroEmTodos();
        limparSelecao();
        anunciarConsulta();
        carregar();
    }

    // Uma paginação explícita prevalece sobre a revalidação em segundo plano.
    function podePaginar(botao, manual) {
        return !contextoPendente && !botao.hidden && (!carregando || (manual && consultaPeriodica));
    }

    function carregarMais(manual = false) {
        if (!podePaginar(mais, manual)) return;
        paginas += 1;
        carregar({continuar: true});
    }

    let esperaBusca = null;
    busca.addEventListener("input", () => {
        ++sequencia;
        carregando = true;
        paginas = 1;
        paginasGrupos = 1;
        limparSelecao();
        anunciarConsulta();
        clearTimeout(esperaBusca);
        esperaBusca = setTimeout(() => { esperaBusca = null; carregar(); }, 180);
    });
    seletorOrigem.addEventListener("change", () => { escolherOrigem(seletorOrigem.value); recomecar(); });
    $("biblioteca-ordem").addEventListener("change", evento => escolherOrdem(evento.target.value));
    function escolherTipo(novo) {
        tipo = novo;
        marcarTipo();
        // O filtro dentro de uma coleção vale só enquanto ela está aberta.
        if (!grupoAtual) salvarPreferencias();
        recomecar();
    }
    $("biblioteca-tipos").addEventListener("click", evento => {
        const botao = evento.target.closest("button[data-tipo]");
        if (botao && botao.dataset.tipo !== tipo) escolherTipo(botao.dataset.tipo);
    });
    for (const [nome, todos] of [["colecoes", $("biblioteca-todos-grupos")], ...Object.entries(secoes).map(([nome, s]) => [nome, s.todos])]) {
        todos.addEventListener("click", () => {
            escolherTipo(nome);
            // Transfere o foco ao filtro ativo quando a seção é removida.
            $("biblioteca-tipos").querySelector(`[data-tipo="${nome}"]`).focus({preventScroll: true});
            rolarPara(inicioDaBiblioteca());
        });
    }
    for (const [id, valor] of [["biblioteca-modo-lista", "lista"], ["biblioteca-modo-grade", "grade"]]) {
        $(id).addEventListener("click", () => {
            if (modoAtual() === valor) return;
            if (secao.dataset.vista === "video") modoVideos = valor; else modo = valor;
            salvarPreferencias();
            previa.esconder();
            deslizar(pecas, () => {
                marcarModo();
                redesenhar();
            });
        });
    }
    mais.addEventListener("click", () => carregarMais(true));
    $("biblioteca-recarregar").addEventListener("click", () => {
        if (!carregando) recomecar();
    });
    // Ao chegar perto do fim da lista, a próxima página vem sozinha.
    const vigiaDoFim = "IntersectionObserver" in window ? new IntersectionObserver(entradas => {
        if (entradas.at(-1).isIntersecting) carregarMais();
    }, folga("0px 0px 900px 0px")) : null;
    vigiaDoFim?.observe(mais);
    $("abrir-pasta").addEventListener("click", abrirPasta);
    $("biblioteca-nova-colecao").addEventListener("click", novaColecao);
    $("biblioteca-grupo-adicionar").addEventListener("click", () => { if (grupoAtual && !contextoPendente) adicionarAoGrupo(grupoAtual); });
    $("biblioteca-voltar").addEventListener("click", voltarDoGrupo);
    $("biblioteca-tocar-tudo").addEventListener("click", () => reproduzir(null, {recorte: true}));
    $("biblioteca-aleatorio").addEventListener("click", () => reproduzir(grupoAtual?.id ?? null, {recorte: true, sortear: true}));
    $("biblioteca-tocar-grupo").addEventListener("click", () => { if (grupoAtual) reproduzir(grupoAtual.id, {recorte: true}); });
    $("biblioteca-mais-grupos").addEventListener("click", () => {
        if (podePaginar($("biblioteca-mais-grupos"), true)) { paginasGrupos += 1; carregar(); }
    });
    const menuSelecao = criarMenu({rotulo: "Agrupar seleção", itens: [
        {id: "criar", rotulo: "Criar coleção", icone: "mais", aoEscolher: () => agrupar(true)},
        {id: "mover", rotulo: "Escolher uma coleção", icone: "colecao", aoEscolher: () => agrupar(false)},
    ]});
    const botaoAgrupar = $("selecao-agrupar");
    menuSelecao.botao.id = botaoAgrupar.id;
    menuSelecao.botao.className = botaoAgrupar.className;
    menuSelecao.botao.textContent = botaoAgrupar.textContent;
    menuSelecao.botao.disabled = botaoAgrupar.disabled;
    botaoAgrupar.replaceWith(menuSelecao.botao);
    $("selecao-artista").addEventListener("click", mudarArtista);
    $("selecao-retirar").addEventListener("click", () => retirar([...selecionados]));
    $("selecao-tocar").addEventListener("click", tocarSelecao);

    /** Setas entre as peças: pela posição na tela, para valer no mosaico e na tabela. */
    secao.addEventListener("keydown", evento => {
        if (!evento.key.startsWith("Arrow") || !evento.target.matches(".item[data-id]") || evento.ctrlKey || evento.altKey || evento.metaKey) return;
        const de = evento.target.getBoundingClientRect();
        const horizontal = evento.key === "ArrowRight" || evento.key === "ArrowLeft";
        const sentido = evento.key === "ArrowRight" || evento.key === "ArrowDown" ? 1 : -1;
        const centro = r => ({x: r.left + r.width / 2, y: r.top + r.height / 2});
        const origem = centro(de);
        const candidatos = naTela.map(id => itens.get(id)?.li).filter(li => li && li !== evento.target).map(li => {
            const c = centro(li.getBoundingClientRect());
            const [avanco, desvio] = horizontal ? [(c.x - origem.x) * sentido, Math.abs(c.y - origem.y)] : [(c.y - origem.y) * sentido, Math.abs(c.x - origem.x)];
            return {li, avanco, custo: avanco + desvio * 2};
        }).filter(({avanco}) => avanco > 4).sort((a, b) => a.custo - b.custo);
        if (!candidatos.length) return;
        evento.preventDefault();
        // O player também usa as setas: aqui elas andam pela biblioteca.
        evento.stopPropagation();
        candidatos[0].li.focus();
    });

    $("biblioteca-selecionar").addEventListener("click", () => {
        if (escolhendo || selecionados.size) limparSelecao();
        else { escolhendo = true; atualizarSelecao(); }
    });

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
            && (naBiblioteca(evento.target) || evento.target === document.body)) {
            evento.preventDefault();
            naTela.forEach(id => selecionados.add(id));
            atualizarSelecao();
        } else if (evento.key === "Delete" && selecionados.size > 0
            && (naBiblioteca(evento.target) || barra.contains(evento.target) || evento.target === document.body)) {
            evento.preventDefault();
            excluir([...selecionados]);
        } else if (evento.key === "Delete" && detalhes.atual() && (naBiblioteca(evento.target) || $("mesa").contains(evento.target) || evento.target === document.body)) {
            evento.preventDefault();
            excluir([detalhes.atual().id]);
        } else if (evento.key === "F2") {
            const id = evento.target.closest?.(".item[data-id]")?.dataset.id ?? detalhes.atual()?.id;
            if (!id) return;
            evento.preventDefault();
            editar(id);
        } else if (evento.key === "Escape") {
            if (selecionados.size > 0 || escolhendo) limparSelecao();
            // Com o player ou uma consulta na mesa, os dados embaixo não são o assunto do Esc.
            else if ($("mesa").dataset.foco === "detalhes") detalhes.esconder();
        }
    });

    // Recarregar dentro de um grupo abre a biblioteca; a entrada deixa de apontar para ele.
    if (grupoDoHistorico()) {
        history.replaceState(null, "");
        history.scrollRestoration = "auto";
    }
    // Diálogos e Esc seguem como estão: com um diálogo aberto, a vista muda quando ele fecha
    // (ou sai da página), depois de quem o abriu tratar a resposta.
    const fimDosDialogos = new MutationObserver(() => {
        if (document.querySelector("dialog[open]")) return;
        fimDosDialogos.disconnect();
        setTimeout(() => { if (sincronizarAoFechar) sincronizarHistorico(); });
    });
    addEventListener("popstate", sincronizarHistorico);

    estadoContexto(true);
    carregar();
    addEventListener("pagehide", cancelarReproducaoPendente);
    $("player").querySelector(".fechar-dialogo").addEventListener("click", cancelarReproducaoPendente);
    return {atualizar: ({revalidar = false} = {}) => carregar({periodica: true, revalidar}), tocar: tocarArquivo, irAoInicio,
        /** Nada na mesa, para a fila aparecer; a biblioteca fica como está e o que toca segue na barra. */
        liberarMesa() { ceder(); detalhes.esconder(); },
        /** Mostra o arquivo na mesa, esteja ou não na lista aberta. */
        abrir(tarefa) {
            detalhar(tarefa);
            // A mesa troca de assunto logo em seguida; antes disso, o botão ainda não aparece.
            requestAnimationFrame(() => $("detalhes-tocar").focus({preventScroll: true}));
        }};
}
