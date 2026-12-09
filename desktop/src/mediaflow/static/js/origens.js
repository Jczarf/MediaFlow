// Seletor das origens. A lista vem do backend (/api/origens); aqui ficam só os
// ícones do sprite (#o-<id>) e o comportamento de grupo de rádio.

const CHAVE = "mediaflow.origem";

/** Nome com artigo para mensagens: "no YouTube", "no X". */
export function noNome(nome) {
    return `no ${nome}`;
}

export function criarIconeOrigem(id) {
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("class", "icone-origem");
    svg.setAttribute("aria-hidden", "true");
    const uso = document.createElementNS("http://www.w3.org/2000/svg", "use");
    uso.setAttribute("href", `#o-${id}`);
    svg.append(uso);
    return svg;
}

function lerPreferencia(ids) {
    try {
        const salvo = localStorage.getItem(CHAVE);
        return ids.includes(salvo) ? salvo : null;
    } catch {
        return null;
    }
}

/**
 * Monta o seletor em `container` e chama `aoMudar(origem)` a cada troca.
 * Setas e Home/End movem a seleção; só o item marcado entra na ordem do Tab.
 */
export function criarSeletorOrigens(container, origens, {aoMudar = () => {}} = {}) {
    const ids = origens.map(o => o.id);
    let atual = lerPreferencia(ids) ?? ids[0];
    const botoes = new Map();

    for (const origem of origens) {
        const botao = document.createElement("button");
        botao.type = "button";
        botao.className = "origem";
        botao.setAttribute("role", "radio");
        botao.dataset.origem = origem.id;
        const nome = document.createElement("span");
        nome.textContent = origem.nome;
        botao.append(criarIconeOrigem(origem.id), nome);
        botao.addEventListener("click", () => selecionar(origem.id, {foco: false}));
        botoes.set(origem.id, botao);
        container.append(botao);
    }

    container.addEventListener("keydown", evento => {
        const deslocamento = {ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1}[evento.key];
        let destino = null;
        if (deslocamento) destino = ids[(ids.indexOf(atual) + deslocamento + ids.length) % ids.length];
        if (evento.key === "Home") destino = ids[0];
        if (evento.key === "End") destino = ids.at(-1);
        if (destino === null) return;
        evento.preventDefault();
        selecionar(destino, {foco: true});
    });

    function marcar() {
        for (const [id, botao] of botoes) {
            const marcado = id === atual;
            botao.setAttribute("aria-checked", String(marcado));
            botao.tabIndex = marcado ? 0 : -1;
        }
    }

    function selecionar(id, {foco = false, avisar = true} = {}) {
        if (!botoes.has(id)) return;
        const mudou = id !== atual;
        atual = id;
        marcar();
        if (foco) botoes.get(id).focus();
        try { localStorage.setItem(CHAVE, id); } catch { /* armazenamento indisponível: só não lembra */ }
        if (mudou && avisar) aoMudar(origemAtual());
    }

    function origemAtual() {
        return origens.find(o => o.id === atual);
    }

    marcar();
    return {atual: origemAtual, selecionar, origem: id => origens.find(o => o.id === id)};
}
