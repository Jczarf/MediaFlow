// Quem rola: ao lado da mesa, só a biblioteca, dentro do painel dela; em janela estreita, a página inteira.

const larga = globalThis.matchMedia?.("(min-width: 1000px)");
const painel = () => document.getElementById("conteudo");
const noPainel = () => Boolean(larga?.matches);
/** Fração da altura percorrida por Page Up, Page Down e espaço: sobra um pedaço do que se via. */
const PAGINA = .88;
const suave = () => (globalThis.matchMedia?.("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth");

export const lerRolagem = () => (noPainel() ? painel().scrollTop : scrollY);

export function rolarPara(altura) {
    (noPainel() ? painel() : globalThis).scrollTo({top: altura, behavior: "instant"});
}

/** Onde a biblioteca começa: no topo do painel ou, com a mesa em cima, abaixo dela. */
export function inicioDaBiblioteca() {
    return noPainel() ? 0 : Math.max(0, painel().getBoundingClientRect().top + scrollY);
}

/**
 * Folga para carregar antes de aparecer. `scrollMargin` vale para quem rola por dentro; sem
 * suporte, a carga acontece quando o elemento aparece.
 */
export const folga = margem => ({rootMargin: margem, scrollMargin: margem});

/** Sem nada em foco, as teclas de rolagem procuram a janela, que não rola mais: vão para a biblioteca. */
export function inicializarRolagem() {
    addEventListener("keydown", evento => {
        if (evento.defaultPrevented || evento.target !== document.body || !noPainel() || evento.ctrlKey || evento.metaKey || evento.altKey) return;
        const caixa = painel();
        const pagina = caixa.clientHeight * PAGINA;
        const destino = {
            PageDown: caixa.scrollTop + pagina, PageUp: caixa.scrollTop - pagina, Home: 0, End: caixa.scrollHeight,
            ArrowDown: caixa.scrollTop + 60, ArrowUp: caixa.scrollTop - 60, " ": caixa.scrollTop + (evento.shiftKey ? -pagina : pagina),
        }[evento.key];
        if (destino === undefined) return;
        evento.preventDefault();
        caixa.scrollTo({top: destino, behavior: evento.key.startsWith("Arrow") ? "instant" : suave()});
    });
}
