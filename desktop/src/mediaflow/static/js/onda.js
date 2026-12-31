// Onda: o volume de uma música do começo ao fim, medido uma vez pelo servidor.
import { obterOnda } from "./api.js";
import { folga } from "./rolagem.js";

const SVG = "http://www.w3.org/2000/svg";
const PASSO = 4;
const ALTURA = 40;
const guardadas = new Map();

/** Uma barra por pedaço, centrada na altura; o silêncio ainda aparece como um ponto. */
export function tracoDaOnda(picos) {
    return picos.map((pico, i) => {
        const metade = Math.max(.5, pico / 100 * (ALTURA / 2 - 1.5));
        return `M${i * PASSO + PASSO / 2},${(ALTURA / 2 - metade).toFixed(1)}V${(ALTURA / 2 + metade).toFixed(1)}`;
    }).join("");
}

/** Menos barras, na mesma largura cada uma: o pedaço mais alto representa os vizinhos. */
export function resumirPicos(picos, barras) {
    if (!barras || barras >= picos.length) return picos;
    return Array.from({length: barras}, (_, i) => Math.max(...picos.slice(Math.floor(i * picos.length / barras), Math.max(Math.floor(i * picos.length / barras) + 1, Math.floor((i + 1) * picos.length / barras)))));
}

function pedir(id) {
    if (!guardadas.has(id)) guardadas.set(id, obterOnda(id).catch(() => null));
    return guardadas.get(id);
}

function criarTraco(picos, classe) {
    const svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", `0 0 ${picos.length * PASSO} ${ALTURA}`);
    svg.setAttribute("preserveAspectRatio", "none");
    svg.setAttribute("aria-hidden", "true");
    svg.setAttribute("class", classe);
    const traco = document.createElementNS(SVG, "path");
    traco.setAttribute("d", tracoDaOnda(picos));
    svg.append(traco);
    return svg;
}

/** Desenha a onda de `id` em `caixa`, em até `barras`; sem medida, a caixa some. Devolve se há onda. */
export async function desenharOnda(caixa, id, barras = 0) {
    const chave = barras ? `${id}/${barras}` : id;
    if (caixa.dataset.onda === chave) return !caixa.hidden;
    caixa.dataset.onda = chave;
    const picos = resumirPicos((await pedir(id))?.picos ?? [], barras);
    if (caixa.dataset.onda !== chave) return false;
    caixa.hidden = !picos.length;
    // A segunda camada é a parte já tocada; o CSS recorta pela posição do player.
    caixa.replaceChildren(...(picos.length ? [criarTraco(picos, "onda-toda"), criarTraco(picos, "onda-tocada")] : []));
    return !caixa.hidden;
}

export function limparOnda(caixa) {
    delete caixa.dataset.onda;
    caixa.hidden = true;
    caixa.replaceChildren();
}

/** Só mede as músicas perto de aparecer na tela. Vigia a linha: a onda nasce escondida, sem tamanho. */
export function criarVigiaDeOndas() {
    if (!("IntersectionObserver" in globalThis)) return {observar() {}, esquecer() {}};
    const vigia = new IntersectionObserver(entradas => {
        for (const {isIntersecting, target} of entradas) {
            if (!isIntersecting) continue;
            vigia.unobserve(target);
            desenharOnda(target.querySelector(".onda"), target.dataset.id);
        }
    }, folga("200px"));
    return {observar: linha => vigia.observe(linha), esquecer: linha => vigia.unobserve(linha)};
}
