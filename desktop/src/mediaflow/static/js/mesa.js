// Metade da mídia: quem está em foco nela, a luz que vem da capa e a largura escolhida pela pessoa.
import { obterConfiguracoes, salvarConfiguracoes } from "./api.js";
import { dialogoBiblioteca } from "./biblioteca-grupos.js";
import { descreverPadrao, gravarPadrao, lerPadrao, padraoDoValor, valorDoPadrao } from "./formatos.js";
import { apresentarConjunto } from "./fila-apresentacao.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";
import { acompanharEscolha } from "./movimento.js";
import { tomDaImagem } from "./tom.js";

const LARGURA = "mediaflow:largura-mesa";
const LARGURA_MINIMA = 360;
/** O que a biblioteca precisa para continuar útil ao lado, com as folgas da moldura. */
const RESTO_MINIMO = 596;
const PASSO = 24;
/** De quanto em quanto tempo uma luz percorre o m com a mesa vazia, quanto ela leva e quanto o aviso de concluído fica. */
const PASSEIO_MS = 9000;
const PERCURSO = {duration: 1300, easing: "cubic-bezier(.45, .05, .35, 1)"};
const CHEGADA_MS = 2600;
const CENA_MS = 420;
/** Imagem que ilumina a mesa em cada foco, na ordem de preferência. */
const FONTES = {
    player: ["player-capa"],
    consulta: ["media-miniatura", "playlist-miniatura"],
    detalhes: ["detalhes-imagem"],
    // A primeira capa da coleção, criada quando ela abre.
    colecao: [],
    vazia: [],
};

/**
 * Só um assunto por vez: o que toca, o que foi consultado, o que foi escolhido e a coleção aberta.
 * Escolher uma mídia com um link consultado mostra a mídia; fechada ela, a consulta volta.
 * `naFila`: a fila foi aberta por cima da consulta, que espera.
 */
export function focoDaMesa({tocando, consultando, detalhando, escolhida = false, naFila = false}) {
    return tocando ? "player" : escolhida && detalhando ? "detalhes" : consultando && !naFila ? "consulta" : detalhando ? "detalhes" : "vazia";
}

export function limitarLargura(largura, janela) {
    return Math.round(Math.max(LARGURA_MINIMA, Math.min(largura, janela - RESTO_MINIMO)));
}

export function inicializarMesa() {
    const $ = id => document.getElementById(id);
    const mesa = $("mesa");
    const player = $("player");
    const consulta = ["resultado-media", "resultado-playlist", "escolha-playlist"].map($);
    // A luz da capa é da janela inteira, e não só da mesa.
    const casca = $("interface-mediaflow");
    const ambiente = $("ambiente");
    const parado = matchMedia("(prefers-reduced-motion: reduce)");
    let cena = {endereco: null, vazia: true};

    /** A luz anterior fica por cima e se desfaz sobre a nova: uma cena vira a outra, sem apagar no meio. */
    function despedir() {
        if (parado.matches || document.hidden) return;
        for (const antiga of casca.querySelectorAll(".ambiente[data-saindo]")) antiga.remove();
        const saindo = ambiente.cloneNode();
        saindo.removeAttribute("id");
        saindo.dataset.saindo = cena.vazia ? "vazia" : "";
        for (const token of ["--capa", "--fundo-mesa"]) saindo.style.setProperty(token, getComputedStyle(casca).getPropertyValue(token));
        ambiente.after(saindo);
        saindo.animate([{opacity: 1}, {opacity: 0}], {duration: CENA_MS, easing: "ease-in-out", fill: "forwards"}).finished.finally(() => saindo.remove());
    }

    function iluminar(imagem, vazia) {
        const endereco = imagem?.src ?? null;
        if (endereco === cena.endereco && vazia === cena.vazia) return;
        despedir();
        cena = {endereco, vazia};
        casca.toggleAttribute("data-vazia", vazia);
        if (!imagem) { casca.style.removeProperty("--capa"); casca.style.removeProperty("--fundo-mesa"); return; }
        casca.style.setProperty("--capa", `url("${endereco}")`);
        let tom = null;
        try { tom = tomDaImagem(imagem); } catch { /* imagem de fora: fica o vinho */ }
        if (tom) casca.style.setProperty("--fundo-mesa", tom); else casca.style.removeProperty("--fundo-mesa");
    }

    let naFila = false;
    function verFila(ver) {
        naFila = ver;
        atualizar();
    }
    $("voltar-consulta").addEventListener("click", () => { verFila(false); $("url-media").focus({preventScroll: true}); });

    function atualizar() {
        const consultando = consulta.some(el => !el.hidden);
        // Sem consulta à espera, não há para onde voltar.
        if (!consultando) naFila = false;
        mesa.toggleAttribute("data-na-fila", naFila);
        if (naFila) $("voltar-consulta").querySelector("strong").textContent = $(consulta[0].hidden ? "playlist-titulo" : "media-titulo").textContent;
        const foco = focoDaMesa({
            tocando: !player.hidden && !("minimizado" in player.dataset),
            consultando, naFila,
            detalhando: !$("detalhes").hidden,
            escolhida: "escolhida" in $("detalhes").dataset,
        });
        if (mesa.dataset.foco !== foco) {
            mesa.dataset.foco = foco;
            if (foco === "vazia") percorrer();
        }
        const fontes = FONTES[foco].map($);
        const pronta = fontes.find(img => !img.hidden && img.complete && img.naturalWidth > 0);
        // A capa nova ainda está chegando: a luz de antes fica até lá.
        if (!pronta && fontes.some(img => img.src && !img.complete)) return;
        iluminar(pronta ?? null, foco === "vazia");
    }
    new MutationObserver(atualizar).observe(mesa, {subtree: true, attributes: true, attributeFilter: ["hidden", "src", "data-minimizado", "data-escolhida"]});
    for (const id of Object.values(FONTES).flat()) for (const aviso of ["load", "error"]) $(id).addEventListener(aviso, atualizar);
    atualizar();

    // ----- Sem mídia: como o próximo arquivo vai ser salvo.
    const qualidade = $("mesa-formato");
    function mostrarPadroes() {
        const padrao = lerPadrao();
        const valor = valorDoPadrao(padrao);
        // Uma medida fora da lista, salva a partir de uma consulta, também aparece.
        qualidade.querySelector("[data-avulsa]")?.remove();
        if (![...qualidade.options].some(o => o.value === valor)) {
            const avulsa = new Option(descreverPadrao(padrao), valor);
            avulsa.dataset.avulsa = "";
            qualidade.prepend(avulsa);
        }
        qualidade.value = valor;
    }
    qualidade.addEventListener("change", () => { gravarPadrao(padraoDoValor(qualidade.value)); mostrarPadroes(); });
    let destinoAtual = "";
    function campoPasta(caminho) {
        return campos => {
            const rotulo = document.createElement("label");
            rotulo.className = "biblioteca-dialogo-campo";
            const campo = document.createElement("input");
            campo.className = "campo";
            campo.value = caminho;
            Object.assign(campo, {required: true, maxLength: 4096, autocomplete: "off", spellcheck: false, translate: false});
            rotulo.append("Caminho completo", campo);
            campos.append(rotulo);
            return {foco: campo, valor: () => campo.value.trim()};
        };
    }
    /** Se a pasta não servir, o aviso diz por quê e a janela volta com o que foi escrito. */
    async function trocarPasta() {
        let caminho = destinoAtual;
        while (true) {
            caminho = await dialogoBiblioteca({
                id: "trocar-pasta-titulo", titulo: "Salvar em", rotulo: "Salvar pasta", controlar: campoPasta(caminho),
                texto: "Os próximos downloads vão para esta pasta. O que já foi baixado continua onde está.",
            });
            if (!caminho || caminho === destinoAtual) break;
            try {
                await salvarConfiguracoes(caminho);
                await mostrarDestino();
                mostrarMensagem({tipo: "ok", titulo: "Pasta salva", texto: destinoAtual, chave: "pasta"});
                break;
            } catch (erro) { mostrarErro("Não foi possível usar esta pasta", erro); }
        }
        $("mesa-pasta").focus({preventScroll: true});
    }
    $("mesa-pasta").addEventListener("click", trocarPasta);
    async function mostrarDestino() {
        try {
            const {destino} = await obterConfiguracoes();
            // O fim do caminho é o que se reconhece.
            $("mesa-destino").textContent = destino.split(/[\\/]/).filter(Boolean).slice(-2).join("/");
            $("mesa-destino").title = destinoAtual = destino;
        } catch { $("mesa-destino").textContent = ""; }
    }
    mostrarPadroes();
    mostrarDestino();
    $("configuracoes").addEventListener("toggle", evento => { if (evento.newState === "closed") { mostrarPadroes(); mostrarDestino(); } });
    $("formato-padrao").addEventListener("change", () => queueMicrotask(mostrarPadroes));
    for (const botao of document.querySelectorAll("[data-aciona]")) botao.addEventListener("click", () => $(botao.dataset.aciona).click());

    // ----- Divisória: arrasta, anda com as setas e volta ao tamanho original com dois cliques.
    const divisoria = $("divisoria");
    const raiz = document.documentElement;
    const larguraAtual = () => mesa.getBoundingClientRect().width;
    function aplicarLargura(largura) {
        if (largura === null) raiz.style.removeProperty("--largura-mesa");
        else raiz.style.setProperty("--largura-mesa", `${limitarLargura(largura, innerWidth)}px`);
        divisoria.setAttribute("aria-valuenow", String(Math.round(larguraAtual())));
    }
    function guardarLargura(largura) {
        try {
            if (largura === null) localStorage.removeItem(LARGURA); else localStorage.setItem(LARGURA, String(Math.round(largura)));
        } catch { /* vale só nesta sessão */ }
    }
    let escolhida = null;
    try { escolhida = Number.parseInt(localStorage.getItem(LARGURA), 10) || null; } catch { /* armazenamento indisponível */ }
    divisoria.setAttribute("aria-valuemin", String(LARGURA_MINIMA));
    aplicarLargura(escolhida);
    addEventListener("resize", () => aplicarLargura(escolhida));
    divisoria.addEventListener("pointerdown", evento => {
        if (evento.button) return;
        evento.preventDefault();
        divisoria.setPointerCapture(evento.pointerId);
        raiz.dataset.dividindo = "";
        const borda = mesa.getBoundingClientRect();
        const folga = evento.clientX - borda.right;
        const mover = e => { escolhida = e.clientX - folga - borda.left; aplicarLargura(escolhida); };
        const parar = () => {
            divisoria.removeEventListener("pointermove", mover);
            delete raiz.dataset.dividindo;
            if (escolhida !== null) guardarLargura(larguraAtual());
        };
        divisoria.addEventListener("pointermove", mover);
        divisoria.addEventListener("lostpointercapture", parar, {once: true});
    });
    divisoria.addEventListener("dblclick", () => { escolhida = null; aplicarLargura(null); guardarLargura(null); });
    divisoria.addEventListener("keydown", evento => {
        const passo = {ArrowLeft: -PASSO, ArrowRight: PASSO}[evento.key];
        if (!passo) return;
        evento.preventDefault();
        evento.stopPropagation();
        escolhida = larguraAtual() + passo;
        aplicarLargura(escolhida);
        guardarLargura(larguraAtual());
    });

    for (const grupo of [$("origens"), ...document.querySelectorAll(".abas-linha")]) acompanharEscolha(grupo);

    // ----- Sem mídia: o m da logo se acende com o que está baixando.
    const traco = $("mesa-traco");
    const luz = traco.querySelector(".luz");
    let baixando = null;
    const quieto = () => parado.matches || document.hidden || mesa.dataset.foco !== "vazia" || baixando;

    /** Uma luz percorre o m, do link à pasta. */
    function percorrer() {
        if (!quieto()) luz.animate([{strokeDashoffset: 18, opacity: 1}, {strokeDashoffset: -104, opacity: 1}], PERCURSO);
    }
    setInterval(percorrer, PASSEIO_MS);
    $("url-media").addEventListener("input", percorrer);
    $("origens").addEventListener("click", percorrer);

    /** Saiu do andamento. Se chegou, o m fica aceso por um instante; se parou no caminho, só volta ao repouso. */
    function terminar(chegou) {
        baixando = null;
        traco.style.removeProperty("--andamento");
        traco.toggleAttribute("data-chegou", chegou);
        if (chegou) setTimeout(() => { if (!baixando) delete traco.dataset.chegou; }, CHEGADA_MS);
    }

    /** `resposta`: a fila, a cada consulta. Com mais de um em andamento, o m mostra o conjunto. */
    function acompanhar({andamento: tarefas}) {
        const conjunto = apresentarConjunto(tarefas);
        traco.toggleAttribute("data-baixando", conjunto !== null);
        if (!conjunto) {
            traco.removeAttribute("data-sem-medida");
            // Só o recém-concluído continua na lista: o que falhou, foi cancelado ou saiu da fila não chegou.
            if (baixando) terminar(tarefas.some(t => baixando.has(t.id)));
            return;
        }
        baixando = new Set(tarefas.filter(t => t.estado !== "concluido").map(t => t.id));
        delete traco.dataset.chegou;
        const {percentual, completo} = conjunto;
        // Preparar e juntar as faixas não têm medida: a luz corre no lugar do percentual.
        traco.toggleAttribute("data-sem-medida", percentual === null);
        traco.style.setProperty("--andamento", String(percentual ?? (completo ? 100 : 0)));
    }
    return {atualizar, acompanhar, verFila};
}
