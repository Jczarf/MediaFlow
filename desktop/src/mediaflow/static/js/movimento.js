// Movimento da biblioteca: peças que deslizam para o lugar novo e capa que voa até a mesa.
// Tudo sai em até 260 ms e não segura clique nenhum.

const DURACAO = 260;
const CURVA = "cubic-bezier(.22, 1, .3, 1)";
const reduzido = () => globalThis.matchMedia?.("(prefers-reduced-motion: reduce)").matches || document.hidden;

/** Faz a mudança e leva cada peça da posição antiga à nova; as que chegam surgem em sequência. */
export function deslizar(pecas, mudar) {
    if (reduzido()) { mudar(); return; }
    const antes = new Map(pecas().map(p => [p, p.getBoundingClientRect()]));
    mudar();
    let novas = 0;
    for (const peca of pecas()) {
        const para = peca.getBoundingClientRect();
        if (!para.width || para.top > innerHeight || para.bottom < 0) continue;
        const de = antes.get(peca);
        if (!de?.width) {
            peca.animate([{opacity: 0, transform: "translateY(18px) scale(.97)"}, {opacity: 1, transform: "none"}],
                {duration: DURACAO, easing: CURVA, delay: Math.min(novas++, 8) * 22, fill: "backwards"});
            continue;
        }
        const [x, y] = [de.left - para.left, de.top - para.top];
        if (Math.abs(x) + Math.abs(y) < 1 && Math.abs(de.width - para.width) < 1) continue;
        peca.animate([{transformOrigin: "0 0", transform: `translate(${x}px, ${y}px) scale(${de.width / para.width}, ${de.height / para.height})`},
            {transformOrigin: "0 0", transform: "none"}], {duration: DURACAO, easing: CURVA});
    }
}

/** A capa tocada voa até o lugar dela na mesa. */
export function voar(origem, destino, imagem) {
    if (reduzido() || !origem || !imagem) return;
    const [de, para] = [origem.getBoundingClientRect(), destino.getBoundingClientRect()];
    if (!de.width || !para.width) return;
    const copia = document.createElement("img");
    copia.src = imagem;
    copia.alt = "";
    copia.className = "capa-voando";
    Object.assign(copia.style, {left: `${para.left}px`, top: `${para.top}px`, width: `${para.width}px`, height: `${para.height}px`});
    document.body.append(copia);
    copia.animate([{transform: `translate(${de.left - para.left}px, ${de.top - para.top}px) scale(${de.width / para.width}, ${de.height / para.height})`, borderRadius: "18px"},
        {transform: "none", borderRadius: "18px"}], {duration: DURACAO, easing: CURVA}).finished.finally(() => copia.remove());
}

/** Troca o desenho de um botão: o antigo encolhe e some enquanto o novo chega, um por cima do outro. */
export function trocarIcone(botao, endereco) {
    const uso = botao.querySelector("use");
    if (uso.getAttribute("href") === endereco) return;
    const icone = uso.closest("svg");
    botao.querySelector("[data-saindo]")?.remove();
    if (reduzido() || !icone?.animate || !icone.checkVisibility?.()) { uso.setAttribute("href", endereco); return; }
    const antigo = icone.cloneNode(true);
    antigo.dataset.saindo = "";
    icone.after(antigo);
    uso.setAttribute("href", endereco);
    const [cheio, sumido] = [{opacity: 1, transform: "none", filter: "blur(0)"}, {opacity: 0, transform: "scale(.5)", filter: "blur(3px)"}];
    icone.animate([sumido, cheio], {duration: 180, easing: CURVA});
    antigo.animate([cheio, sumido], {duration: 130, easing: "ease-out", fill: "forwards"}).finished.finally(() => antigo.remove());
}

/** O texto de uma mídia nova chega em sequência, de cima para baixo. */
export function surgir(pecas) {
    if (reduzido()) return;
    for (const [i, peca] of pecas.filter(p => p.checkVisibility?.()).entries()) {
        peca.animate([{opacity: 0, transform: "translateY(8px)", filter: "blur(3px)"}, {opacity: 1, transform: "none", filter: "blur(0)"}],
            {duration: DURACAO, easing: CURVA, delay: i * 35, fill: "backwards"});
    }
}

/** O realce do filtro desliza de uma opção à outra. */
export function acompanharEscolha(grupo) {
    const medir = () => {
        const escolhido = grupo.querySelector("[data-realce]") ?? grupo.querySelector("[aria-pressed=true]:not([hidden]), [aria-selected=true], [data-atual]");
        if (!escolhido?.offsetWidth) return;
        grupo.style.setProperty("--realce-x", `${escolhido.offsetLeft}px`);
        grupo.style.setProperty("--realce-l", `${escolhido.offsetWidth}px`);
        grupo.dataset.medido = "";
    };
    new MutationObserver(medir).observe(grupo, {subtree: true, attributes: true, attributeFilter: ["aria-pressed", "aria-selected", "data-atual", "data-realce", "hidden"], characterData: true, childList: true});
    new ResizeObserver(medir).observe(grupo);
    document.fonts?.ready.then(medir);
    medir();
}
