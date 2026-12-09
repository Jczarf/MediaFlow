// Menu de ações (⋮) acessível: botão + popover nativo, padrão "menu button" da WAI-ARIA.
// O popover já fecha com Esc e clique fora; aqui ficam posição, foco e teclado.

let sequencia = 0;

export function icone(nome) {
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("class", "icone");
    svg.setAttribute("aria-hidden", "true");
    const uso = document.createElementNS("http://www.w3.org/2000/svg", "use");
    uso.setAttribute("href", `#i-${nome}`);
    svg.append(uso);
    return svg;
}

/**
 * itens: [{id, rotulo, icone, perigo, aoEscolher(item) → false mantém aberto}]
 * Devolve {botao, menu, item(id), mostrar(id, visivel), fechar()}.
 */
export function criarMenu({rotulo, itens}) {
    const id = `menu-${++sequencia}`;
    const botao = document.createElement("button");
    botao.type = "button";
    botao.className = "botao-icone botao-icone-pequeno";
    botao.setAttribute("aria-label", rotulo);
    botao.setAttribute("aria-haspopup", "menu");
    botao.setAttribute("aria-expanded", "false");
    botao.setAttribute("aria-controls", id);
    botao.append(icone("menu"));

    const menu = document.createElement("div");
    menu.id = id;
    menu.className = "menu";
    menu.setAttribute("popover", "");
    menu.setAttribute("role", "menu");
    menu.setAttribute("aria-label", rotulo);

    const porId = new Map();
    for (const definicao of itens) {
        const item = document.createElement("button");
        item.type = "button";
        item.className = "menu-item";
        item.setAttribute("role", "menuitem");
        item.tabIndex = -1;
        item.dataset.acao = definicao.id;
        if (definicao.perigo) item.dataset.perigo = "";
        if (definicao.icone) item.append(icone(definicao.icone));
        const texto = document.createElement("span");
        texto.textContent = definicao.rotulo;
        item.append(texto);
        item.addEventListener("click", () => {
            if (definicao.aoEscolher?.(item) !== false) fechar(true);
        });
        porId.set(definicao.id, item);
        menu.append(item);
    }
    document.body.append(menu);

    const visiveis = () => [...menu.querySelectorAll(".menu-item:not([hidden])")];

    function posicionar() {
        // Abaixo do botão, alinhado à direita; sobe se não couber na janela.
        const r = botao.getBoundingClientRect();
        const largura = menu.offsetWidth, altura = menu.offsetHeight;
        const esquerda = Math.max(8, Math.min(r.right - largura, innerWidth - largura - 8));
        const topo = r.bottom + 4 + altura > innerHeight - 8 ? Math.max(8, r.top - altura - 4) : r.bottom + 4;
        menu.style.left = `${esquerda}px`;
        menu.style.top = `${topo}px`;
        menu.style.transformOrigin = topo < r.top ? "bottom right" : "top right";
    }

    function abrir() {
        if (visiveis().length === 0) return;
        menu.showPopover();
        posicionar();
        visiveis()[0]?.focus();
    }

    function fechar(devolverFoco) {
        if (menu.matches(":popover-open")) menu.hidePopover();
        if (devolverFoco) botao.focus();
    }

    botao.addEventListener("click", () => (menu.matches(":popover-open") ? fechar(false) : abrir()));
    botao.addEventListener("keydown", evento => {
        if (evento.key === "ArrowDown" || evento.key === "ArrowUp") {
            evento.preventDefault();
            abrir();
            if (evento.key === "ArrowUp") visiveis().at(-1)?.focus();
        }
    });
    menu.addEventListener("toggle", evento => {
        botao.setAttribute("aria-expanded", String(evento.newState === "open"));
        if (evento.newState === "closed") menu.dispatchEvent(new CustomEvent("menu-fechado"));
    });
    menu.addEventListener("keydown", evento => {
        const lista = visiveis();
        const atual = lista.indexOf(document.activeElement);
        const ir = i => { evento.preventDefault(); lista[(i + lista.length) % lista.length]?.focus(); };
        if (evento.key === "ArrowDown") ir(atual + 1);
        else if (evento.key === "ArrowUp") ir(atual - 1);
        else if (evento.key === "Home") ir(0);
        else if (evento.key === "End") ir(lista.length - 1);
        else if (evento.key === "Escape") { evento.preventDefault(); fechar(true); }
        else if (evento.key === "Tab") fechar(false);
    });
    const aoRedimensionar = () => { if (menu.matches(":popover-open")) posicionar(); };
    addEventListener("resize", aoRedimensionar);

    return {
        botao, menu,
        item: acao => porId.get(acao),
        mostrar(acao, visivel) {
            porId.get(acao).hidden = !visivel;
            botao.hidden = visiveis().length === 0;
        },
        fechar,
        remover() {
            fechar(false);
            removeEventListener("resize", aoRedimensionar);
            menu.remove();
        },
    };
}
