// Plataformas aceitas. A lista vem do servidor (/api/origens); aqui ficam os ícones do
// sprite (#o-<id>), o site de cada uma e o que o campo do link convida a colar.

const CHAVE = "mediaflow.origem";

export const NOMES_ORIGEM = {youtube: "YouTube", instagram: "Instagram", tiktok: "TikTok", facebook: "Facebook", twitter: "X"};

/** Nome com artigo para mensagens: "no YouTube", "no X". */
export function noNome(nome) {
    return `no ${nome}`;
}

/** `app`: o ícone do aplicativo, com o fundo da marca; sem ele, só o símbolo. */
export function criarIconeOrigem(id, app = false) {
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("class", "icone-origem");
    svg.setAttribute("aria-hidden", "true");
    const uso = document.createElementNS("http://www.w3.org/2000/svg", "use");
    uso.setAttribute("href", `#${app ? "a" : "o"}-${id}`);
    svg.append(uso);
    return svg;
}

/** O ícone do aplicativo, para a mesa vazia, e o símbolo de uma cor, para não disputar com a capa: o CSS mostra um deles. */
export function paresDeIcones(id) {
    return [true, false].map(app => {
        const icone = criarIconeOrigem(id, app);
        icone.classList.add(app ? "origem-app" : "origem-simbolo");
        return icone;
    });
}

/** As plataformas em `origens` viram opções do seletor, cada uma com o ícone dela; a primeira opção, "todas", fica. */
export function preencherPlataformas(seletor, origens) {
    const {value} = seletor;
    seletor.replaceChildren(seletor.options[0], ...origens.map(({id, nome}) => {
        const opcao = new Option(nome, id);
        opcao.dataset.origem = id;
        return opcao;
    }));
    seletor.value = value;
    marcarPlataforma(seletor);
}

/** No seletor fechado, o ícone da escolhida; sem escolha, o de filtro. */
export function marcarPlataforma(seletor) {
    const caixa = seletor.parentElement;
    const icone = seletor.value ? criarIconeOrigem(seletor.value, true) : criarIconeOrigem("");
    if (seletor.value) icone.classList.add("origem-app");
    else { icone.setAttribute("class", "icone"); icone.firstChild.setAttribute("href", "#i-filtro"); }
    caixa.querySelector("svg")?.remove();
    caixa.append(icone);
    caixa.toggleAttribute("data-filtrando", Boolean(seletor.value));
}

/** O que cada plataforma aceita, o convite do campo quando ela está marcada e o site dela. */
export const ACEITA = {
    youtube: {tipos: ["Vídeos", "Shorts", "Playlists"], convite: "Link de vídeo ou playlist", site: "https://www.youtube.com/"},
    instagram: {tipos: ["Reels", "Publicações com vídeo"], convite: "Link de Reel ou publicação", site: "https://www.instagram.com/"},
    tiktok: {tipos: ["Vídeos"], convite: "Link de vídeo do TikTok", site: "https://www.tiktok.com/"},
    facebook: {tipos: ["Vídeos públicos", "Reels"], convite: "Link de vídeo ou Reel", site: "https://www.facebook.com/"},
    twitter: {tipos: ["Publicações com vídeo"], convite: "Link de publicação com vídeo", site: "https://x.com/"},
};

/** O desenho de cada tipo aceito, na linha embaixo das plataformas. */
export const ICONE_TIPO = {
    "Vídeos": "filme", "Vídeos públicos": "filme", "Shorts": "curto", "Reels": "curto",
    "Playlists": "lista", "Publicações com vídeo": "publicacao",
};

const DOMINIOS = {
    youtube: /(?:^|\.)(?:youtube\.com|youtu\.be)$/, instagram: /(?:^|\.)instagram\.com$/, tiktok: /(?:^|\.)tiktok\.com$/,
    facebook: /(?:^|\.)(?:facebook\.com|fb\.watch)$/, twitter: /(?:^|\.)(?:x\.com|twitter\.com)$/,
};

/** Os endereços que há num texto, sem repetir e sem a pontuação que veio atrás deles. */
export function extrairLinks(texto) {
    const achados = String(texto ?? "").match(/https?:\/\/[^\s<>"']+/gi) ?? [];
    return [...new Set(achados.map(link => link.replace(/[),.;!?\]]+$/, "")))];
}

/** Origem de um endereço digitado, só para marcar o ícone na hora; quem valida é o servidor. */
export function reconhecerOrigem(endereco) {
    try {
        const {hostname} = new URL(endereco.trim());
        return Object.keys(DOMINIOS).find(id => DOMINIOS[id].test(hostname)) ?? null;
    } catch { return null; }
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
 * Monta em `container` um link para o site de cada plataforma. A marcada é a do link em uso ou,
 * com o campo vazio (`livre()`), a última aberta: é de lá que deve vir o próximo link.
 * `aoMostrar(id)`: a marcada ou a que está sob o ponteiro, para a legenda acompanhar.
 */
export function criarPlataformas(container, origens, {aoMarcar = () => {}, aoMostrar = () => {}, livre = () => true} = {}) {
    const ids = origens.map(o => o.id);
    let atual = lerPreferencia(ids) ?? ids[0];
    const links = new Map();

    for (const origem of origens) {
        const link = document.createElement("a");
        link.className = "origem";
        link.dataset.origem = origem.id;
        link.href = ACEITA[origem.id].site;
        link.target = "_blank";
        link.rel = "noopener noreferrer";
        link.title = `Abrir o ${origem.nome}`;
        link.setAttribute("aria-label", `Abrir o ${origem.nome} em outra aba`);
        const nome = document.createElement("span");
        nome.textContent = origem.nome;
        link.append(...paresDeIcones(origem.id), nome);
        link.addEventListener("click", () => { if (livre()) marcar(origem.id); });
        link.addEventListener("pointerenter", evento => { if (evento.pointerType === "mouse") realcar(origem.id); });
        link.addEventListener("focus", () => realcar(origem.id));
        link.addEventListener("blur", () => realcar(null));
        links.set(origem.id, link);
        container.append(link);
    }
    container.addEventListener("pointerleave", () => realcar(null));

    /** O bloco vai até a plataforma sob o ponteiro e volta para a marcada. */
    function realcar(id) {
        for (const [outra, link] of links) link.toggleAttribute("data-realce", outra === id);
        aoMostrar(id ?? atual);
    }

    function marcar(id) {
        if (!links.has(id)) return;
        atual = id;
        for (const [outra, link] of links) link.toggleAttribute("data-atual", outra === id);
        try { localStorage.setItem(CHAVE, id); } catch { /* armazenamento indisponível: só não lembra */ }
        aoMostrar(id);
        aoMarcar(origens.find(o => o.id === id));
    }

    marcar(atual);
    return {marcar, origem: id => origens.find(o => o.id === id)};
}
