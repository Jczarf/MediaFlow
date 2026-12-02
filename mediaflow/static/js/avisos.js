// Avisos que acompanham a fila e a biblioteca: "Desfazer" depois de uma ação, selo com
// a quantidade de downloads no ícone da aba e avisos do sistema com a página em segundo plano.

const $ = id => document.getElementById(id);
const DURACAO_DESFAZER_MS = 7000;
let atual = null;

function digitando(alvo) {
    return alvo instanceof HTMLElement && (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
}

function finalizar(desfeito) {
    const aviso = atual;
    if (!aviso) return;
    atual = null;
    clearTimeout(aviso.temporizador);
    const caixa = $("aviso-desfazer");
    delete caixa.dataset.visivel;
    caixa.inert = true;
    if (desfeito) aviso.aoDesfazer?.();
    else aviso.aoConfirmar?.();
}

/**
 * Mostra `texto` com "Desfazer" por alguns segundos. Sem desfazer, `aoConfirmar` roda
 * quando o aviso sai (tempo esgotado, outro aviso no lugar ou a página fechando).
 * Desfazer em vez de confirmar antes: a ação é imediata e o engano custa um clique.
 */
export function avisarComDesfazer(texto, {aoDesfazer = null, aoConfirmar = null, duracaoMs = DURACAO_DESFAZER_MS} = {}) {
    finalizar(false);
    const caixa = $("aviso-desfazer");
    $("aviso-desfazer-texto").textContent = texto;
    $("aviso-desfazer-acao").hidden = !aoDesfazer;
    caixa.inert = false;
    caixa.dataset.visivel = "";
    atual = {aoDesfazer, aoConfirmar, temporizador: setTimeout(() => finalizar(false), duracaoMs)};
}

export function inicializarAvisos() {
    $("aviso-desfazer-acao").addEventListener("click", () => finalizar(true));
    addEventListener("keydown", evento => {
        if (!(evento.ctrlKey || evento.metaKey) || evento.shiftKey || evento.key.toLowerCase() !== "z") return;
        if (digitando(evento.target) || !atual?.aoDesfazer) return;
        evento.preventDefault();
        finalizar(true);
    });
    // Fechar ou recarregar a página com uma ação pendente: ela segue, como se o tempo tivesse acabado.
    addEventListener("pagehide", () => finalizar(false));
}

// Selo no ícone da aba: quantos downloads estão na fila ou em andamento.
let marcaOriginal = null;
let ultimoSelo = 0;
const links = () => [...document.querySelectorAll('link[rel="icon"]')];

async function carregarMarca() {
    if (marcaOriginal) return marcaOriginal;
    const originais = links().map(link => [link, link.getAttribute("href")]);
    const resposta = await fetch("/static/favicon.svg");
    marcaOriginal = {originais, svg: await resposta.text()};
    return marcaOriginal;
}

export async function marcarIconeDaAba(quantidade) {
    if (quantidade === ultimoSelo) return;
    ultimoSelo = quantidade;
    let marca;
    try { marca = await carregarMarca(); } catch { return; }
    if (quantidade !== ultimoSelo) return;
    if (!quantidade) {
        for (const [link, href] of marca.originais) link.setAttribute("href", href);
        return;
    }
    const documento = new DOMParser().parseFromString(marca.svg, "image/svg+xml");
    const raiz = documento.documentElement;
    const ns = "http://www.w3.org/2000/svg";
    const disco = documento.createElementNS(ns, "circle");
    Object.entries({cx: "24", cy: "8", r: "8", fill: "#ffffff", stroke: "#8e1c2a", "stroke-width": "1.5"})
        .forEach(([nome, valor]) => disco.setAttribute(nome, valor));
    const texto = documento.createElementNS(ns, "text");
    Object.entries({x: "24", y: "11.6", "text-anchor": "middle", "font-family": "system-ui, sans-serif",
        "font-size": quantidade > 9 ? "8.5" : "10.5", "font-weight": "700", fill: "#8e1c2a"})
        .forEach(([nome, valor]) => texto.setAttribute(nome, valor));
    texto.textContent = quantidade > 9 ? "9+" : String(quantidade);
    raiz.append(disco, texto);
    const url = `data:image/svg+xml,${encodeURIComponent(new XMLSerializer().serializeToString(raiz))}`;
    for (const link of links()) link.setAttribute("href", url);
}

// Avisos do sistema: só com permissão concedida pela pessoa, e só com a página fora de vista.
export const avisosDoSistemaDisponiveis = () => "Notification" in window;
export const avisosDoSistemaPermitidos = () => avisosDoSistemaDisponiveis() && Notification.permission === "granted";

export function avisarPeloSistema(titulo, corpo, aoClicar = null) {
    if (!avisosDoSistemaPermitidos() || !document.hidden) return;
    try {
        const aviso = new Notification(titulo, {body: corpo, icon: "/static/favicon.svg", lang: "pt-BR"});
        aviso.addEventListener("click", () => { window.focus(); aoClicar?.(); aviso.close(); });
    } catch { /* Navegador recusou (contexto sem suporte): o título da aba continua informando. */ }
}
