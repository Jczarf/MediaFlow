// Faixas pretas que já vêm na capa: filme em tela larga traz tarja em cima e embaixo, e miniatura 4:3
// também. Aqui elas são só medidas; o CSS decide o que fazer em cada lugar: na mesa, a moldura assume a
// proporção do filme; no cartão, a imagem encosta no alto e se desfaz na própria cor; na miniatura, amplia.

const LARGURA = 48;
const ALTURA = 180;
/** A borda da tarja é borrada: tira um pouco além dela. */
const FOLGA = .008;
/** Acima disto o ponto já tem imagem. */
const PRETO = 30;
/** Na tarja quase nada aparece; logo depois dela, a imagem começa de lado a lado. Capa preta com letras não é isso. */
const RUIDO = .05;
const IMAGEM = .4;
/** Uma tarja maior que isto é uma cena escura, e não uma tarja. */
const MAXIMA = .26;
const medidas = new Map();
const PADRAO = 16 / 9;

/** Parte da altura coberta por tarja no lado em que há menos dela (0 a MAXIMA). */
export function parteEmPreto(pontos, largura, altura) {
    const cheia = y => {
        let claros = 0;
        for (let x = 0; x < largura; x++) {
            const i = (y * largura + x) * 4;
            if (pontos[i] > PRETO || pontos[i + 1] > PRETO || pontos[i + 2] > PRETO) claros++;
        }
        return claros / largura;
    };
    /** Linhas pretas seguidas a partir de uma borda; a de transição, meio a meio, conta como tarja. */
    const contar = linha => {
        let n = 0;
        while (n < altura && cheia(linha(n)) <= RUIDO) n++;
        return n && n < altura && Math.max(cheia(linha(n)), cheia(linha(Math.min(altura - 1, n + 1)))) >= IMAGEM ? n : 0;
    };
    const parte = Math.min(contar(n => n), contar(n => altura - 1 - n)) / altura;
    return parte > MAXIMA ? 0 : parte;
}

function medir(img) {
    const guardada = medidas.get(img.src);
    if (guardada !== undefined) return guardada;
    const tela = document.createElement("canvas");
    tela.width = LARGURA;
    tela.height = ALTURA;
    const desenho = tela.getContext("2d", {willReadFrequently: true});
    desenho.drawImage(img, 0, 0, LARGURA, ALTURA);
    const parte = parteEmPreto(desenho.getImageData(0, 0, LARGURA, ALTURA).data, LARGURA, ALTURA);
    const sobra = sobraNaMoldura(parte, img.naturalWidth / img.naturalHeight);
    medidas.set(img.src, sobra);
    return sobra;
}

/** Tarja que continua à vista de cada lado numa moldura 16:9: o corte dela já tira parte numa miniatura 4:3. */
export function sobraNaMoldura(parte, proporcao) {
    const visivel = Math.min(1, proporcao / PADRAO);
    const sobra = (parte - (1 - visivel) / 2) / visivel;
    return sobra > .01 ? sobra + FOLGA : 0;
}

/** Largura por altura da capa sem as tarjas, se ela já foi medida. */
export function proporcaoDaCapa(endereco) {
    return PADRAO / (1 - 2 * (medidas.get(new URL(endereco, location.href).href) ?? 0));
}

/** Vale para toda capa da página, inclusive as criadas depois: o aviso de carregamento é ouvido na descida. */
export function acompanharTarjas() {
    document.addEventListener("load", evento => {
        const img = evento.target;
        if (!(img instanceof HTMLImageElement)) return;
        let sobra = 0;
        try { sobra = medir(img); } catch { /* imagem de fora: fica como veio */ }
        img.toggleAttribute("data-tarja", sobra > 0);
        if (sobra) img.style.setProperty("--tarja", sobra.toFixed(4)); else img.style.removeProperty("--tarja");
        if (img.matches(".moldura :is(.media-miniatura, .detalhes-capa img)")) img.closest(".moldura").style.setProperty("--proporcao", proporcaoDaCapa(img.src).toFixed(4));
    }, {capture: true});
}
