// Telas (Configurações e Ajuda) e painéis ancorados no ícone que os abre, com popover nativo.
// O usuário permanece na página: Esc e clique fora fecham; o foco volta ao ícone.

export function criarPainel(botao, painel, {aoAbrir = () => {}, aoFechar = () => {}} = {}) {
    // As telas ocupam a janela; só o painel solto acompanha o ícone.
    const ancorado = painel.classList.contains("painel-flutuante");
    function posicionar() {
        if (!ancorado) return;
        const r = botao.getBoundingClientRect();
        painel.style.left = `${Math.max(12, Math.min(r.right - painel.offsetWidth + 10, document.documentElement.clientWidth - painel.offsetWidth - 12))}px`;
        painel.style.top = `${Math.max(12, r.bottom + 8)}px`;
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
            // Um diálogo aberto daqui fechou o painel: ao sair dele, o foco não tem para onde voltar.
            document.querySelector("dialog[open]")?.addEventListener("close", () => {
                if (document.activeElement === document.body) botao.focus();
            }, {once: true});
            if (painel.contains(document.activeElement) || document.activeElement === document.body) botao.focus();
            aoFechar();
        }
    });
    addEventListener("resize", () => { if (painel.matches(":popover-open")) posicionar(); });
    return {abrir, fechar, aberto: () => painel.matches(":popover-open")};
}
