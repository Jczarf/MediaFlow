// Painéis flutuantes ancorados nos ícones do cabeçalho (popover nativo).
// O usuário permanece na página: Esc e clique fora fecham; o foco volta ao ícone.

export function criarPainel(botao, painel, {aoAbrir = () => {}, aoFechar = () => {}} = {}) {
    function posicionar() {
        const r = botao.getBoundingClientRect();
        const largura = painel.offsetWidth;
        const esquerda = Math.max(12, Math.min(r.right - largura, innerWidth - largura - 12));
        painel.style.left = `${esquerda}px`;
        // Com o cabeçalho fora da tela (rolado, em janelas estreitas), o painel não vai junto.
        const topo = Math.max(12, r.bottom + 8);
        painel.style.top = `${topo}px`;
        painel.style.maxHeight = `${Math.max(240, innerHeight - topo - 12)}px`;
    }

    function abrir() {
        if (painel.matches(":popover-open")) return;
        painel.showPopover();
        posicionar();
        aoAbrir();
        // Foco no primeiro controle; sem controles, no próprio painel (leitor de tela anuncia o título).
        // Desabilitados não recebem foco (ex.: campo ainda carregando): o foco ficaria fora do painel.
        const alvo = painel.querySelector(
            ":is(summary, input:not([type=hidden]), button:not(.fechar-painel), a[href]):not(:disabled):not([hidden])");
        // Sempre do começo: sem rolar até o controle nem guardar a rolagem da última vez.
        (alvo ?? painel).focus({preventScroll: true});
        painel.scrollTop = 0;
    }

    function fechar() {
        if (painel.matches(":popover-open")) painel.hidePopover();
    }

    painel.tabIndex = -1;
    botao.addEventListener("click", () => (painel.matches(":popover-open") ? fechar() : abrir()));
    painel.querySelector(".fechar-painel")?.addEventListener("click", fechar);
    painel.addEventListener("toggle", evento => {
        const aberto = evento.newState === "open";
        botao.setAttribute("aria-expanded", String(aberto));
        if (!aberto) {
            if (painel.contains(document.activeElement) || document.activeElement === document.body) botao.focus();
            aoFechar();
        }
    });
    addEventListener("resize", () => { if (painel.matches(":popover-open")) posicionar(); });
    return {abrir, fechar, aberto: () => painel.matches(":popover-open")};
}
