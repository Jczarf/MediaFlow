// Tom escuro tirado da capa, para o que fica por trás do texto branco. A luminosidade é quase
// fixa: qualquer que seja a imagem, o contraste se mantém.

const LADO = 32;
const FAIXAS = 18;
const NEUTRO = "hsl(345 10% 17%)";
const tons = new Map();

/** Amarelo escuro vira oliva sujo: vai para o marrom dourado ou para o verde, o que estiver mais perto. */
function matizLimpo(matiz) {
    if (matiz > 38 && matiz < 72) return 34;
    if (matiz >= 72 && matiz < 105) return 112;
    return matiz;
}

/**
 * O matiz que ocupa mais área, e não o mais berrante: uma chama não tinge uma cena azul. Conta
 * mais o pé da imagem, que é onde ela se desfaz no tom. Cinza, preto e creme não votam.
 */
export function tomDominante(pontos) {
    const votos = Array.from({length: FAIXAS}, () => ({peso: 0, x: 0, y: 0, saturacao: 0}));
    const total = pontos.length / 4;
    const lado = Math.max(1, Math.round(Math.sqrt(total)));
    let soma = 0;
    for (let i = 0; i < pontos.length; i += 4) {
        const [r, g, b] = [pontos[i] / 255, pontos[i + 1] / 255, pontos[i + 2] / 255];
        const maior = Math.max(r, g, b);
        const amplitude = maior - Math.min(r, g, b);
        const saturacao = amplitude / maior;
        if (maior < .08 || amplitude < .045 || (maior > .82 && saturacao < .3)) continue;
        const matiz = 60 * (maior === r ? ((g - b) / amplitude + 6) % 6 : maior === g ? (b - r) / amplitude + 2 : (r - g) / amplitude + 4);
        const altura = Math.floor(i / 4 / lado) / lado;
        const peso = Math.sqrt(amplitude) * (.6 + .8 * altura) * (matiz > 42 && matiz < 80 ? .5 : 1);
        const voto = votos[Math.min(FAIXAS - 1, Math.floor(matiz / 360 * FAIXAS))];
        voto.peso += peso;
        voto.x += Math.cos(matiz * Math.PI / 180) * peso;
        voto.y += Math.sin(matiz * Math.PI / 180) * peso;
        voto.saturacao += saturacao * peso;
        soma += peso;
    }
    // Poucos pontos com cor: a imagem é cinza na prática, e um detalhe não deve tingir a tela.
    if (soma < total * .02) return NEUTRO;
    // As vizinhas ajudam: um céu dividido em dois azuis continua sendo um azul só.
    const forca = i => votos[i].peso + .5 * (votos[(i + 1) % FAIXAS].peso + votos[(i + FAIXAS - 1) % FAIXAS].peso);
    const eleito = votos[votos.reduce((melhor, _, i) => (forca(i) > forca(melhor) ? i : melhor), 0)];
    const matiz = matizLimpo((Math.atan2(eleito.y, eleito.x) * 180 / Math.PI + 360) % 360);
    // Laranja e marrom escuros parecem barro quando saturados: ficam mais fechados que os outros tons.
    const terroso = matiz > 16 && matiz < 60;
    const saturacao = Math.min(terroso ? .4 : .6, Math.max(.28, eleito.saturacao / eleito.peso * .9));
    return `hsl(${Math.round(matiz)} ${Math.round(saturacao * 100)}% ${terroso ? 18 : 22}%)`;
}

/** Tom de uma imagem já carregada. Falha com imagens de fora do MediaFlow. */
export function tomDaImagem(img) {
    const guardado = tons.get(img.src);
    if (guardado) return guardado;
    const tela = document.createElement("canvas");
    tela.width = tela.height = LADO;
    const desenho = tela.getContext("2d", {willReadFrequently: true});
    desenho.drawImage(img, 0, 0, LADO, LADO);
    const tom = tomDominante(desenho.getImageData(0, 0, LADO, LADO).data);
    tons.set(img.src, tom);
    return tom;
}

/** Chama `aoTom(cor | null)` a cada capa carregada em `img`. Só lê imagens servidas pelo próprio MediaFlow. */
export function acompanharTom(img, aoTom) {
    img.addEventListener("load", () => {
        try { aoTom(tomDaImagem(img)); } catch { aoTom(null); }
    });
}
