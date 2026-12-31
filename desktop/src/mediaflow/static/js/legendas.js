// Legendas do vídeo aberto: o botão, a escolha do idioma e as faixas do <video>.
import { obterLegendas, urlLegenda } from "./api.js";
import { criarMenu, icone } from "./menu.js";

const PREFERENCIA = "mediaflow:legenda";
const nomes = new Intl.DisplayNames(["pt-BR"], {type: "language"});

/** "Português (Brasil)" */
export function nomeDoIdioma(codigo) {
    let nome = codigo;
    try { nome = nomes.of(codigo) ?? codigo; } catch { /* código que o navegador não conhece */ }
    return nome.charAt(0).toLocaleUpperCase("pt-BR") + nome.slice(1);
}

/** O idioma pedido ou outra variante dele: quem escolheu pt-BR também lê pt. */
export function idiomaParecido(idiomas, pedido) {
    const base = codigo => codigo.split("-")[0].toLowerCase();
    return idiomas.find(i => i === pedido) ?? (pedido ? idiomas.find(i => base(i) === base(pedido)) : null) ?? null;
}

function lerPreferencia() {
    try { return localStorage.getItem(PREFERENCIA); } catch { return null; }
}

/** `lugar`: onde o botão entra quando o vídeo tem legenda. */
export function criarLegendas(lugar) {
    // Nulo é sem legenda. A escolha vale para os próximos vídeos.
    let preferida = lerPreferencia();
    let ultima = preferida;
    let video = null;
    let idiomas = [];
    let menu = null;

    const ligada = () => idiomaParecido(idiomas, preferida);

    function atualizar() {
        const atual = ligada();
        for (const faixa of video.querySelectorAll("track")) {
            const modo = faixa.srclang === atual ? "showing" : "disabled";
            if (faixa.track.mode !== modo) faixa.track.mode = modo;
        }
        menu.botao.toggleAttribute("data-ligado", Boolean(atual));
        menu.botao.title = `Legendas: ${atual ? nomeDoIdioma(atual) : "desligadas"} (C)`;
        menu.botao.setAttribute("aria-label", menu.botao.title);
        for (const idioma of ["", ...idiomas]) menu.item(`legenda-${idioma}`).setAttribute("aria-checked", String(idioma === (atual ?? "")));
    }

    function escolher(idioma) {
        preferida = idioma;
        if (idioma) ultima = idioma;
        try {
            if (idioma) localStorage.setItem(PREFERENCIA, idioma); else localStorage.removeItem(PREFERENCIA);
        } catch { /* sem armazenamento, vale até fechar a página */ }
        atualizar();
    }

    function limpar() {
        for (const faixa of video?.querySelectorAll("track") ?? []) faixa.remove();
        menu?.menu.remove();
        menu?.botao.remove();
        video = menu = null;
        idiomas = [];
    }

    async function mostrar(midia, id, sinal) {
        limpar();
        const recebidos = await obterLegendas(id).catch(() => []);
        if (sinal.aborted || !recebidos.length) return;
        video = midia;
        idiomas = recebidos;
        for (const idioma of idiomas) {
            const faixa = document.createElement("track");
            Object.assign(faixa, {kind: "subtitles", srclang: idioma, label: nomeDoIdioma(idioma), src: urlLegenda(id, idioma)});
            midia.append(faixa);
        }
        menu = criarMenu({rotulo: "Legendas", itens: [
            {id: "legenda-", rotulo: "Sem legenda", icone: "check", aoEscolher: () => escolher(null)},
            ...idiomas.map(idioma => ({id: `legenda-${idioma}`, rotulo: nomeDoIdioma(idioma), icone: "check", aoEscolher: () => escolher(idioma)})),
        ]});
        for (const item of menu.menu.querySelectorAll(".menu-item")) item.setAttribute("role", "menuitemradio");
        menu.botao.id = "player-legendas";
        menu.botao.className = "botao-icone player-modo so-video";
        menu.botao.replaceChildren(icone("legendas"));
        lugar.append(menu.botao);
        // Em tela cheia, a escolha também pode vir dos controles do navegador.
        midia.textTracks.addEventListener("change", () => {
            if (video !== midia) return;
            const naTela = [...midia.querySelectorAll("track")].find(faixa => faixa.track.mode === "showing")?.srclang ?? null;
            if (naTela !== ligada()) escolher(naTela);
        }, {signal: sinal});
        atualizar();
    }

    return {
        mostrar, limpar,
        alternar: () => { if (video) escolher(ligada() ? null : idiomaParecido(idiomas, ultima) ?? idiomas[0]); },
    };
}
