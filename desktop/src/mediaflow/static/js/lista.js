// Listas de escolha no desenho dos menus: a dos <select> e a das sugestões de um campo.
// O <select> continua sendo quem guarda o valor e recebe o foco; só a lista do navegador dá lugar a esta.
import { icone } from "./menu.js";
import { criarIconeOrigem } from "./origens.js";

const FOLGA = 4;
const BORDA = 8;
const MAXIMO_DE_SUGESTOES = 6;
let sequencia = 0;

const semAcento = texto => texto.normalize("NFD").replace(/\p{M}/gu, "").toLocaleLowerCase();

function criarCaixa(tipo) {
    const caixa = document.createElement("div");
    caixa.id = `lista-${++sequencia}`;
    caixa.className = "menu lista-opcoes";
    caixa.setAttribute("popover", tipo);
    caixa.setAttribute("role", "listbox");
    return caixa;
}

function criarOpcao(texto, escolhida = null, origem = "") {
    const opcao = document.createElement("div");
    opcao.id = `lista-${++sequencia}`;
    opcao.className = "menu-item";
    opcao.setAttribute("role", "option");
    opcao.tabIndex = -1;
    opcao.dir = "auto";
    if (escolhida !== null) {
        opcao.setAttribute("aria-selected", String(escolhida));
        opcao.append(icone("check"));
    }
    if (origem) {
        const marca = criarIconeOrigem(origem, true);
        marca.classList.add("origem-app");
        opcao.append(marca);
    }
    const nome = document.createElement("span");
    nome.textContent = texto;
    opcao.append(nome);
    return opcao;
}

/** Embaixo do controle e na largura dele; sobe quando não cabe. Dentro de um diálogo, o resto da página não recebe cliques. */
function abrirJunto(caixa, controle) {
    const pai = controle.closest("dialog") ?? document.body;
    if (caixa.parentElement !== pai) pai.append(caixa);
    if (!caixa.matches(":popover-open")) caixa.showPopover();
    const r = controle.getBoundingClientRect();
    caixa.style.minWidth = `${r.width}px`;
    caixa.style.maxHeight = "";
    const embaixo = innerHeight - r.bottom - FOLGA - BORDA;
    const emCima = r.top - FOLGA - BORDA;
    const sobe = caixa.offsetHeight > embaixo && emCima > embaixo;
    caixa.style.maxHeight = `${Math.min(caixa.offsetHeight, sobe ? emCima : embaixo)}px`;
    caixa.style.left = `${Math.max(BORDA, Math.min(r.left, innerWidth - caixa.offsetWidth - BORDA))}px`;
    caixa.style.top = `${sobe ? r.top - FOLGA - caixa.offsetHeight : r.bottom + FOLGA}px`;
    caixa.style.transformOrigin = sobe ? "bottom left" : "top left";
}

/** Vale para todos os seletores da página, inclusive os que ainda vão ser criados. No toque, fica a lista do aparelho. */
export function inicializarSeletores() {
    const caixa = criarCaixa("auto");
    let seletor = null;
    let apertado = null;
    let toque = false;
    let digitado = "";
    let ultimaTecla = 0;
    const aberta = () => caixa.matches(":popover-open");
    const doEvento = evento => {
        const alvo = evento.target instanceof HTMLSelectElement ? evento.target : null;
        return alvo && !alvo.disabled && !alvo.multiple ? alvo : null;
    };

    function abrir(novo) {
        seletor = novo;
        const opcoes = [...novo.options].filter(o => !o.hidden && !o.disabled && (o.value || !novo.required));
        if (!opcoes.length) return;
        caixa.setAttribute("aria-label", novo.labels?.[0]?.firstChild?.textContent.trim() || novo.labels?.[0]?.textContent.trim() || "Opções");
        caixa.replaceChildren(...opcoes.map(o => {
            const opcao = criarOpcao(o.text, o.selected, o.dataset.origem);
            opcao.addEventListener("click", () => escolher(o));
            // Um realce só: o do ponteiro e o do teclado são o mesmo.
            opcao.addEventListener("pointermove", () => { if (document.activeElement !== opcao) opcao.focus({preventScroll: true}); });
            return opcao;
        }));
        abrirJunto(caixa, novo);
        novo.setAttribute("aria-expanded", "true");
        (caixa.querySelector("[aria-selected=true]") ?? caixa.firstChild).focus();
    }

    function escolher(opcao) {
        const dono = seletor;
        const mudou = !opcao.selected;
        opcao.selected = true;
        caixa.hidePopover();
        dono.focus();
        if (mudou) for (const tipo of ["input", "change"]) dono.dispatchEvent(new Event(tipo, {bubbles: true}));
    }

    caixa.addEventListener("toggle", evento => { if (evento.newState === "closed") seletor?.removeAttribute("aria-expanded"); });
    addEventListener("resize", () => { if (aberta()) caixa.hidePopover(); });

    document.addEventListener("pointerdown", evento => { toque = evento.pointerType === "touch"; }, true);
    document.addEventListener("mousedown", evento => {
        const alvo = doEvento(evento);
        apertado = null;
        if (!alvo || evento.button || toque) return;
        evento.preventDefault();
        alvo.focus();
        alvo.dataset.peloMouse = "";
        // Aberta, o próprio clique fora dela já a fecha.
        apertado = aberta() && seletor === alvo ? null : alvo;
    });
    // Abrir só no fim do clique: antes disso, soltar o botão fecharia a lista.
    document.addEventListener("click", evento => {
        const alvo = apertado;
        apertado = null;
        if (alvo && evento.target === alvo) abrir(alvo);
    });
    addEventListener("keydown", () => { if (seletor) delete seletor.dataset.peloMouse; }, true);
    document.addEventListener("keydown", evento => {
        const alvo = doEvento(evento);
        if (!alvo || evento.ctrlKey || evento.metaKey || ![" ", "Enter", "ArrowDown", "ArrowUp", "F4"].includes(evento.key)) return;
        evento.preventDefault();
        abrir(alvo);
    });

    caixa.addEventListener("keydown", evento => {
        const opcoes = [...caixa.children];
        const atual = opcoes.indexOf(document.activeElement);
        const ir = i => { evento.preventDefault(); opcoes[Math.max(0, Math.min(opcoes.length - 1, i))].focus(); };
        if (evento.key === "ArrowDown") ir(atual + 1);
        else if (evento.key === "ArrowUp") ir(atual - 1);
        else if (evento.key === "Home") ir(0);
        else if (evento.key === "End") ir(opcoes.length - 1);
        else if (evento.key === "Enter" || evento.key === " ") { evento.preventDefault(); opcoes[atual]?.click(); }
        else if (evento.key === "Escape" || evento.key === "Tab") {
            if (evento.key === "Escape") evento.preventDefault();
            caixa.hidePopover();
            seletor.focus();
        } else if (evento.key.length === 1 && !evento.ctrlKey && !evento.metaKey && !evento.altKey) {
            digitado = evento.timeStamp - ultimaTecla > 700 ? evento.key : digitado + evento.key;
            ultimaTecla = evento.timeStamp;
            const achada = opcoes.findIndex(o => semAcento(o.textContent).startsWith(semAcento(digitado)));
            if (achada >= 0) ir(achada);
        }
        // Com a lista aberta, os atalhos da página esperam.
        evento.stopPropagation();
    });
}

/** Sugestões enquanto se digita em `campo`; o foco nunca sai dele. */
export function sugerir(campo, textos) {
    const caixa = criarCaixa("manual");
    caixa.setAttribute("aria-label", "Sugestões");
    let marcada = -1;
    campo.setAttribute("role", "combobox");
    campo.setAttribute("aria-autocomplete", "list");
    campo.setAttribute("aria-expanded", "false");

    function marcar(indice) {
        marcada = indice;
        for (const [i, opcao] of [...caixa.children].entries()) opcao.toggleAttribute("data-marcada", i === indice);
        if (indice >= 0) campo.setAttribute("aria-activedescendant", caixa.children[indice].id);
        else campo.removeAttribute("aria-activedescendant");
    }
    function fechar() {
        marcar(-1);
        caixa.remove();
        campo.setAttribute("aria-expanded", "false");
        campo.removeAttribute("aria-controls");
    }
    function escolher(texto) {
        campo.value = texto;
        campo.dispatchEvent(new Event("input", {bubbles: true}));
        fechar();
    }
    function mostrar() {
        const busca = semAcento(campo.value.trim());
        const achadas = textos.filter(t => t !== campo.value && semAcento(t).includes(busca)).slice(0, MAXIMO_DE_SUGESTOES);
        if (!achadas.length) { fechar(); return; }
        caixa.replaceChildren(...achadas.map(texto => {
            const opcao = criarOpcao(texto);
            opcao.addEventListener("click", () => escolher(texto));
            return opcao;
        }));
        abrirJunto(caixa, campo);
        campo.setAttribute("aria-expanded", "true");
        campo.setAttribute("aria-controls", caixa.id);
        marcar(-1);
    }
    // O clique numa sugestão não tira o foco do campo.
    caixa.addEventListener("mousedown", evento => evento.preventDefault());
    campo.addEventListener("input", mostrar);
    campo.addEventListener("click", () => { if (!caixa.isConnected) mostrar(); });
    campo.addEventListener("blur", fechar);
    campo.addEventListener("keydown", evento => {
        const quantas = caixa.isConnected ? caixa.children.length : 0;
        if (evento.key === "ArrowDown" || evento.key === "ArrowUp") {
            evento.preventDefault();
            if (!quantas) mostrar();
            const total = caixa.isConnected ? caixa.children.length : 0;
            if (total) marcar(evento.key === "ArrowDown" ? (marcada + 1) % total : (Math.max(marcada, 0) - 1 + total) % total);
        } else if (evento.key === "Enter" && marcada >= 0) {
            evento.preventDefault();
            caixa.children[marcada].click();
        } else if (evento.key === "Escape" && quantas) {
            // Fecha a lista, e não o diálogo.
            evento.preventDefault();
            evento.stopPropagation();
            fechar();
        }
    });
}
