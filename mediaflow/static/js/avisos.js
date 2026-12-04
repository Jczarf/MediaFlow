// Avisos que acompanham a fila e a biblioteca: "Desfazer" depois de uma ação, selo com
// a quantidade de downloads no ícone da aba e avisos do sistema com a página em segundo plano.

const $ = id => document.getElementById(id);
const DURACAO_DESFAZER_MS = 7000;
const pendentes = [];

function digitando(alvo) {
    return alvo instanceof HTMLElement && (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
}

function atualizarAviso() {
    const caixa = $("aviso-desfazer");
    const atual = pendentes[0];
    caixa.inert = !atual;
    if (!atual) { delete caixa.dataset.visivel; return; }
    $("aviso-desfazer-texto").textContent = pendentes.length > 1
        ? atual.texto + " · " + pendentes.length + " ações pendentes" : atual.texto;
    $("aviso-desfazer-acao").hidden = !pendentes.some(a => a.aoDesfazer);
    $("aviso-desfazer-acao").firstChild.textContent = pendentes.length > 1 ? "Desfazer todas " : "Desfazer ";
    caixa.dataset.visivel = "";
    // O prazo começa quando a operação chega à frente da fila de avisos.
    atual.temporizador ??= setTimeout(() => confirmar(atual), atual.duracaoMs);
}

function confirmar(aviso) {
    if (pendentes[0] !== aviso) return;
    pendentes.shift();
    clearTimeout(aviso.temporizador);
    atualizarAviso();
    aviso.aoConfirmar?.();
}

function desfazerTudo() {
    const avisos = pendentes.splice(0);
    for (const aviso of avisos) clearTimeout(aviso.temporizador);
    atualizarAviso();
    for (const aviso of avisos.reverse()) aviso.aoDesfazer?.();
}

/** Mantém cada operação reversível até seu próprio prazo; outro aviso não a confirma. */
export function avisarComDesfazer(texto, {aoDesfazer = null, aoConfirmar = null, duracaoMs = DURACAO_DESFAZER_MS} = {}) {
    pendentes.push({texto, aoDesfazer, aoConfirmar, duracaoMs, temporizador: null});
    atualizarAviso();
}

export function inicializarAvisos() {
    $("aviso-desfazer-acao").addEventListener("click", desfazerTudo);
    addEventListener("keydown", evento => {
        if (!(evento.ctrlKey || evento.metaKey) || evento.shiftKey || evento.key.toLowerCase() !== "z") return;
        if (digitando(evento.target) || !pendentes.some(a => a.aoDesfazer)) return;
        evento.preventDefault();
        desfazerTudo();
    });
    // Navegação ou fechamento não equivale a confirmar uma exclusão.
    addEventListener("pagehide", desfazerTudo);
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

// Notificações do sistema exigem autorização e aba oculta.
export const avisosDoSistemaDisponiveis = () => "Notification" in window;
export const avisosDoSistemaPermitidos = () => avisosDoSistemaDisponiveis() && Notification.permission === "granted";

export function avisarPeloSistema(titulo, corpo, aoClicar = null) {
    if (!avisosDoSistemaPermitidos() || !document.hidden) return;
    try {
        const aviso = new Notification(titulo, {body: corpo, icon: "/static/favicon.svg", lang: "pt-BR"});
        aviso.addEventListener("click", () => { window.focus(); aoClicar?.(); aviso.close(); });
    } catch { /* Navegador recusou (contexto sem suporte): o título da aba continua informando. */ }
}
