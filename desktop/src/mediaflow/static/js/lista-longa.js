// Listas longas: só as linhas à vista existem na página, sejam cinco ou dez mil.

/** Linhas prontas acima e abaixo do que se vê. */
const FOLGA = 6;
const semMovimento = () => globalThis.matchMedia?.("(prefers-reduced-motion: reduce)").matches;

/** Primeira linha a desenhar e a seguinte à última. */
export function linhasAVista(topo, janela, altura, total, folga = FOLGA) {
    const inicio = Math.min(total, Math.max(0, Math.floor(topo / altura) - folga));
    return [inicio, Math.max(inicio, Math.min(total, Math.ceil((topo + janela) / altura) + folga))];
}

/**
 * `rolo`: a caixa que rola, com um `ol` ou `ul` dentro. `altura`: a de cada linha, sempre a mesma.
 * `criar(item, i)`: a linha nova. `atualizar(li, item, i)`: o que muda numa linha que já existe.
 * `chave(item, i)`: enquanto for a mesma, a linha é aproveitada.
 */
export function criarListaLonga(rolo, {altura, criar, chave, atualizar = () => {}}) {
    const lista = rolo.querySelector("ol, ul");
    let total = 0;
    let ler = () => undefined;
    let linhas = new Map();
    /** A linha que recebe o Tab: uma só, para mil linhas não serem mil paradas. */
    let parada = 0;
    const controle = li => li.querySelector("button, input");

    function desenhar() {
        const [inicio, fim] = linhasAVista(rolo.scrollTop, rolo.clientHeight, altura, total);
        const indices = Array.from({length: fim - inicio}, (_, n) => inicio + n);
        // A linha com o foco do teclado fica, mesmo depois de rolar para longe dela.
        const focada = [...linhas.values()].find(l => l.li.contains(document.activeElement));
        if (focada && focada.indice < total && !indices.includes(focada.indice)) indices[focada.indice < inicio ? "unshift" : "push"](focada.indice);
        const novas = new Map();
        for (const i of indices) {
            const item = ler(i);
            const nome = chave(item, i);
            const linha = linhas.get(nome) ?? {li: criar(item, i)};
            linha.indice = i;
            novas.set(nome, linha);
        }
        for (const [nome, {li}] of linhas) if (!novas.has(nome)) li.remove();
        linhas = novas;
        let lugar = lista.firstElementChild;
        for (const {li, indice} of linhas.values()) {
            if (li === lugar) lugar = lugar.nextElementSibling;
            else lista.insertBefore(li, lugar);
            li.style.top = `${indice * altura}px`;
            li.ariaSetSize = total;
            li.ariaPosInSet = indice + 1;
            const alvo = controle(li);
            if (alvo) alvo.tabIndex = indice === parada ? 0 : -1;
            atualizar(li, ler(indice), indice);
        }
        // Rolando para longe da parada do Tab, ela passa para a primeira linha à vista.
        if (!focada && total && !indices.includes(parada)) {
            parada = Math.min(total - 1, Math.ceil(rolo.scrollTop / altura));
            const primeira = [...linhas.values()].find(l => l.indice === parada);
            if (primeira && controle(primeira.li)) controle(primeira.li).tabIndex = 0;
        }
        rolo.toggleAttribute("data-continua", rolo.scrollTop + rolo.clientHeight < total * altura - 2);
    }

    /** Pedido feito com a lista escondida, que não tem como rolar: vale quando ela aparecer. */
    let pendente = null;
    /** Rolagem suave em curso: outra por cima vai direto, para a lista não ficar para trás. */
    let andando = false;
    function irPara(indice, {suave = false} = {}) {
        pendente = rolo.clientHeight ? null : indice;
        const topo = Math.max(0, Math.min(indice * altura, total * altura - rolo.clientHeight));
        // De longe, o caminho inteiro seria um borrão.
        const perto = Math.abs(topo - rolo.scrollTop) <= altura * 12;
        const devagar = suave && perto && !andando && !semMovimento() && Math.abs(topo - rolo.scrollTop) >= 1;
        andando = devagar;
        rolo.scrollTo({top: topo, behavior: devagar ? "smooth" : "instant"});
        desenhar();
    }

    function focar(indice) {
        if (!total) return;
        parada = Math.max(0, Math.min(total - 1, indice));
        const topo = parada * altura;
        if (topo < rolo.scrollTop) rolo.scrollTop = topo;
        else if (topo + altura > rolo.scrollTop + rolo.clientHeight) rolo.scrollTop = topo + altura - rolo.clientHeight;
        desenhar();
        const linha = [...linhas.values()].find(l => l.indice === parada);
        if (linha) controle(linha.li)?.focus({preventScroll: true});
    }

    rolo.addEventListener("scroll", desenhar, {passive: true});
    for (const nome of ["scrollend", "wheel", "pointerdown", "touchstart"]) rolo.addEventListener(nome, () => { andando = false; }, {passive: true});
    rolo.addEventListener("focusin", evento => {
        const linha = [...linhas.values()].find(l => l.li.contains(evento.target));
        if (!linha || linha.indice === parada) return;
        parada = linha.indice;
        for (const {li, indice} of linhas.values()) if (controle(li)) controle(li).tabIndex = indice === parada ? 0 : -1;
    });
    rolo.addEventListener("keydown", evento => {
        if (evento.ctrlKey || evento.metaKey || evento.altKey) return;
        const pagina = Math.max(1, Math.floor(rolo.clientHeight / altura) - 1);
        const destino = {
            ArrowDown: parada + 1, ArrowUp: parada - 1, PageDown: parada + pagina, PageUp: parada - pagina, Home: 0, End: total - 1,
        }[evento.key];
        if (destino === undefined) return;
        evento.preventDefault();
        evento.stopPropagation();
        focar(destino);
    });
    if ("ResizeObserver" in globalThis) new ResizeObserver(() => { if (pendente !== null && rolo.clientHeight) irPara(pendente); else desenhar(); }).observe(rolo);

    return {
        /** `item(i)` pode devolver `undefined` enquanto a linha não chega. */
        mostrar(quantos, item) {
            total = quantos;
            ler = item;
            lista.style.height = `${total * altura}px`;
            desenhar();
        },
        desenhar, irPara, focar,
        andando: () => andando,
        aVista: indice => indice * altura >= rolo.scrollTop - 1 && (indice + 1) * altura <= rolo.scrollTop + rolo.clientHeight + 1,
    };
}
