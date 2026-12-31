// Fita: quadros do vídeo, do começo ao fim, numa faixa só. Serve para marcar o trecho antes de
// baixar e para andar pelo vídeo depois. Os quadros vêm da origem (YouTube) ou do próprio arquivo.
import { formatarRelogio } from "./formatacao.js";
import { capaDaConsulta } from "./miniatura.js";

const QUADROS = 8;
/** Cenas por fileira, o máximo de fileiras e quantas ficam numa janela que rola por inteiro. */
const CENAS_POR_FILEIRA = 3;
const FILEIRAS = 4;
const FILEIRAS_SEM_DIVISAO = 2;
const VAO = 8;
const ESPERA_MS = 180;
/** Brilho a partir do qual um ponto mostra algo, e a parte do quadro que precisa mostrar. */
const PRETO = 40;
const CLAROS_MINIMO = .02;
/** Cerca de 30 MB: uma dezena de vídeos. */
const QUADROS_GUARDADOS = 120;
const PRAZO_DO_QUADRO_MS = 6000;
/** Quando o navegador não decodifica um ponto do arquivo: quanto voltar a cada tentativa, e quantas fazer. */
export const RECUO_S = 3;
export const RECUOS = 3;

/** Instante do meio de cada pedaço: o quadro representa o trecho que ocupa na fita. */
export function instantesDaFita(duracao, quantos = QUADROS) {
    return Array.from({length: quantos}, (_, i) => (i + .5) * duracao / quantos);
}

/** Folha, coluna e linha do quadro mais próximo de um instante. */
export function localizarQuadro({folhas, colunas, linhas, intervalo}, segundos, duracao) {
    const total = Math.min(folhas.length * colunas * linhas, Math.max(1, Math.ceil(duracao / intervalo)));
    const indice = Math.max(0, Math.min(total - 1, Math.floor(segundos / intervalo)));
    const porFolha = colunas * linhas;
    const naFolha = indice % porFolha;
    return {folha: Math.floor(indice / porFolha), coluna: naFolha % colunas, linha: Math.floor(naFolha / colunas)};
}

/** Recorte central que enche o destino sem deformar a imagem. */
export function recorteCentral(largura, altura, alvo) {
    const proporcao = largura / altura;
    if (proporcao > alvo) { const l = altura * alvo; return {x: (largura - l) / 2, y: 0, l, a: altura}; }
    const a = largura / alvo;
    return {x: 0, y: (altura - a) / 2, l: largura, a};
}

function carregarImagem(endereco) {
    return new Promise((pronta, falhou) => {
        const img = new Image();
        img.onload = () => pronta(img);
        img.onerror = () => falhou(new Error("Quadro indisponível."));
        img.src = endereco;
    });
}

/** Quadros da publicação consultada; cada folha é buscada uma vez, só quando faz falta. */
export function criarFonteDaOrigem(origem, quadros, duracao) {
    const folhas = new Map();
    return {
        async desenhar(tela, x, y, largura, altura, segundos) {
            const {folha, coluna, linha} = localizarQuadro(quadros, segundos, duracao);
            if (!folhas.has(folha)) folhas.set(folha, carregarImagem(capaDaConsulta(origem, quadros.folhas[folha])));
            const imagem = await folhas.get(folha);
            const r = recorteCentral(quadros.largura, quadros.altura, largura / altura);
            tela.drawImage(imagem, coluna * quadros.largura + r.x, linha * quadros.altura + r.y, r.l, r.a, x, y, largura, altura);
        },
        encerrar() { folhas.clear(); },
    };
}

/** Quadros de um arquivo já baixado, lidos por um vídeo mudo fora da tela. */
export function criarFonteDoArquivo(endereco) {
    const video = document.createElement("video");
    Object.assign(video, {muted: true, preload: "auto", playsInline: true});
    let vez = Promise.resolve();
    let pronto = null;
    let encerrada = false;
    const esperar = evento => new Promise((chegou, falhou) => {
        const controle = new AbortController();
        const terminar = acao => () => { clearTimeout(prazo); controle.abort(); acao(); };
        const prazo = setTimeout(terminar(() => falhou(new Error("Tempo esgotado."))), PRAZO_DO_QUADRO_MS);
        video.addEventListener(evento, terminar(chegou), {signal: controle.signal});
        video.addEventListener("error", terminar(() => falhou(new Error("Vídeo ilegível."))), {signal: controle.signal});
    });

    function abrir() {
        video.src = endereco;
        pronto = esperar("loadeddata");
        pronto.catch(() => {});
    }

    async function buscar(segundos) {
        if (encerrada) throw new Error("Fonte encerrada.");
        // Depois de um erro o vídeo não busca mais nada: só reaberto.
        if (video.error) abrir();
        await pronto;
        const chegou = esperar("seeked");
        video.currentTime = Math.min(segundos, Math.max(0, video.duration - .1));
        await chegou;
    }

    abrir();
    return {
        desenhar(tela, x, y, largura, altura, segundos) {
            // Um vídeo só: os pedidos esperam a vez.
            vez = vez.catch(() => {}).then(async () => {
                for (let recuos = 0; ; recuos += 1) {
                    try { await buscar(Math.max(0, segundos - recuos * RECUO_S)); break; } catch (erro) {
                        if (encerrada || recuos === RECUOS || video.error?.code !== MediaError.MEDIA_ERR_DECODE) throw erro;
                    }
                }
                const r = recorteCentral(video.videoWidth, video.videoHeight, largura / altura);
                tela.drawImage(video, r.x, r.y, r.l, r.a, x, y, largura, altura);
            });
            return vez;
        },
        encerrar() { encerrada = true; video.removeAttribute("src"); video.load(); },
    };
}

/** Faixa de quadros num <canvas>. Sem imagem para um pedaço, ele fica liso. */
export function criarFita(caixa) {
    const quadro = caixa.querySelector(".fita-quadros");
    const tela = quadro.getContext("2d");
    let fonte = null;

    /** Pontos de verdade da tela: cada pedaço ocupa na fita o mesmo que ocupa no tempo. */
    function medir() {
        const {clientWidth: l, clientHeight: a} = caixa;
        const densidade = Math.min(2, globalThis.devicePixelRatio || 1);
        if (l && a) { quadro.width = Math.round(l * densidade); quadro.height = Math.round(a * densidade); }
    }

    let vez = 0;

    function limpar() {
        vez += 1;
        fonte?.encerrar();
        fonte = null;
        tela.clearRect(0, 0, quadro.width, quadro.height);
        delete caixa.dataset.quadros;
    }

    return {
        limpar,
        async mostrar(nova, duracao) {
            limpar();
            medir();
            fonte = nova;
            const minha = vez;
            const largura = quadro.width / QUADROS;
            for (const [i, segundos] of instantesDaFita(duracao).entries()) {
                try { await nova.desenhar(tela, i * largura, 0, largura, quadro.height, segundos); } catch { /* fica liso */ }
                if (minha !== vez) return;
                caixa.dataset.quadros = "";
            }
        },
        fonte: () => fonte,
    };
}

/** Só fileiras inteiras: quantas cenas 16:9 cabem no espaço livre. */
export function cenasQueCabem(largura, altura) {
    const fileira = (largura - VAO * (CENAS_POR_FILEIRA - 1)) / CENAS_POR_FILEIRA * 9 / 16;
    if (!(fileira > 0)) return 0;
    return Math.max(0, Math.min(FILEIRAS, Math.floor((altura + VAO) / (fileira + VAO)))) * CENAS_POR_FILEIRA;
}

/** Reparte as cenas entre os vídeos, na ordem deles: cada um aparece do começo ao fim. */
export function repartirCenas(videos, quantas) {
    const cabem = videos.slice(0, quantas);
    return cabem.flatMap((video, i) => {
        const suas = Math.floor((i + 1) * quantas / cabem.length) - Math.floor(i * quantas / cabem.length);
        return instantesDaFita(video.segundos, suas).map(instante => ({video, instante}));
    });
}

/** Entre uma cena e outra, ou nos créditos, o vídeo fica preto: aquele quadro não mostra nada. */
export function quadroEscuro(pontos) {
    let claros = 0;
    for (let i = 0; i < pontos.length; i += 4) if (Math.max(pontos[i], pontos[i + 1], pontos[i + 2]) > PRETO) claros += 1;
    return claros < pontos.length / 4 * CLAROS_MINIMO;
}

// Quadros já lidos, do mais antigo ao mais recente: voltar a um vídeo não lê o arquivo outra vez.
const lidos = new Map();

/** `instante`: de onde o quadro saiu mesmo, que pode ser ao lado do pedido. */
function guardarQuadro(chave, quadro, instante) {
    const copia = document.createElement("canvas");
    copia.width = quadro.width;
    copia.height = quadro.height;
    copia.getContext("2d").drawImage(quadro, 0, 0);
    lidos.set(chave, {quadro: copia, instante});
    if (lidos.size > QUADROS_GUARDADOS) lidos.delete(lidos.keys().next().value);
}

/**
 * Cenas em grade, em quantas fileiras couberem: cada uma é um botão que toca dali.
 * `abrir(video)` devolve a fonte dos quadros; `aoEscolher(video, instante)`.
 */
export function criarCenas(caixa, {abrir, aoEscolher}) {
    let fonte = null;
    let vez = 0;
    let videos = [];
    let cenas = [];
    let espera = null;
    const dividida = matchMedia("(min-width: 1000px)");
    const pecas = Array.from({length: CENAS_POR_FILEIRA * FILEIRAS}, (_, i) => {
        const linha = document.createElement("li");
        const botao = document.createElement("button");
        botao.type = "button";
        const quadro = document.createElement("canvas");
        quadro.width = 320;
        quadro.height = 180;
        quadro.setAttribute("aria-hidden", "true");
        const legenda = document.createElement("span");
        botao.append(quadro, legenda);
        botao.addEventListener("click", () => aoEscolher(cenas[i].video, cenas[i].instante));
        linha.append(botao);
        return {linha, botao, quadro, legenda, tela: quadro.getContext("2d", {willReadFrequently: true})};
    });
    caixa.append(...pecas.map(p => p.linha));

    function soltar() {
        vez += 1;
        fonte?.encerrar();
        fonte = null;
    }

    /** Escondida, nenhuma: a leitura começa quando a grade aparece. */
    const quantas = () => (!caixa.clientWidth ? 0 : dividida.matches ? cenasQueCabem(caixa.clientWidth, caixa.clientHeight) : FILEIRAS_SEM_DIVISAO * CENAS_POR_FILEIRA);
    const chaveDe = ({video, instante}) => `${video.id}@${instante.toFixed(1)}`;

    function legendar({botao, legenda}, {video, instante}) {
        const relogio = formatarRelogio(instante) ?? "";
        legenda.textContent = video.nome ? `${video.nome}, ${relogio}` : relogio;
        botao.setAttribute("aria-label", `Tocar ${video.nome ? `${video.nome} ` : ""}a partir de ${relogio}`);
    }

    /** Quadro preto não serve: procura outro um pouco antes (na abertura, depois), sem chegar à cena vizinha. */
    async function desenharCena(p, cena, valida) {
        const passo = cena.video.segundos / cenas.filter(c => c.video === cena.video).length;
        const rumo = cena.instante < passo ? 1 : -1;
        let instante;
        for (const parte of [0, .2, .4]) {
            instante = cena.instante + rumo * parte * passo;
            await fonte.desenhar(p.tela, 0, 0, p.quadro.width, p.quadro.height, instante);
            if (!valida() || !quadroEscuro(p.tela.getImageData(0, 0, p.quadro.width, p.quadro.height).data)) break;
        }
        return instante;
    }

    /** Com menos lugares, os instantes se espaçam mais: a grade sempre cobre o vídeo inteiro. */
    async function desenhar() {
        soltar();
        const minha = vez;
        cenas = repartirCenas(videos, quantas());
        for (const [i, p] of pecas.entries()) {
            const cena = cenas[i];
            const lido = cena && lidos.get(chaveDe(cena));
            p.linha.hidden = !cena;
            p.botao.toggleAttribute("data-pronta", Boolean(lido));
            if (!cena) continue;
            p.tela.clearRect(0, 0, p.quadro.width, p.quadro.height);
            if (lido) {
                p.tela.drawImage(lido.quadro, 0, 0);
                cena.instante = lido.instante;
            }
            legendar(p, cena);
        }
        let aberto = null;
        for (const [i, cena] of cenas.entries()) {
            const p = pecas[i];
            if ("pronta" in p.botao.dataset) continue;
            if (aberto !== cena.video) {
                fonte?.encerrar();
                fonte = abrir(cena.video);
                aberto = cena.video;
            }
            try {
                const instante = await desenharCena(p, cena, () => minha === vez);
                if (minha !== vez) return;
                guardarQuadro(chaveDe(cena), p.quadro, instante);
                cena.instante = instante;
                legendar(p, cena);
            } catch { /* fica lisa */ }
            if (minha !== vez) return;
            p.botao.dataset.pronta = "";
        }
        soltar();
    }

    // Apareceu ou mudou de tamanho: refaz só se couberem mais ou menos fileiras.
    if ("ResizeObserver" in globalThis) new ResizeObserver(() => {
        clearTimeout(espera);
        if (videos.length && caixa.clientWidth && quantas() !== cenas.length) espera = setTimeout(desenhar, cenas.length ? ESPERA_MS : 0);
    }).observe(caixa);

    return {
        limpar() {
            clearTimeout(espera);
            soltar();
            videos = [];
            cenas = [];
        },
        /** `novos`: {id, segundos, nome?} de cada vídeo. */
        mostrar(novos) {
            clearTimeout(espera);
            videos = novos;
            return desenhar();
        },
    };
}

/**
 * As duas pontas da fita. `aoMover({inicio, fim, ponta})` a cada passo, em segundos inteiros;
 * com o ponteiro ou com as setas (Shift anda de 10 em 10).
 */
export function criarPontas(caixa, {aoMover, aoSoltar = () => {}}) {
    const pontas = {inicio: caixa.querySelector(".fita-alca"), fim: caixa.querySelectorAll(".fita-alca")[1]};
    let limites = {inicio: 0, fim: 0, duracao: 0};
    const relogioFalado = s => `${Math.floor(s / 60)} min ${s % 60} s`;

    function desenhar() {
        const {inicio, fim, duracao} = limites;
        const parte = s => (duracao ? s / duracao * 100 : 0);
        caixa.style.setProperty("--inicio", `${parte(inicio)}%`);
        caixa.style.setProperty("--fim", `${duracao ? parte(fim) : 100}%`);
        for (const [nome, ponta] of Object.entries(pontas)) {
            ponta.setAttribute("aria-valuemin", String(nome === "fim" ? inicio + 1 : 0));
            ponta.setAttribute("aria-valuemax", String(nome === "inicio" ? Math.max(0, fim - 1) : duracao));
            ponta.setAttribute("aria-valuenow", String(limites[nome]));
            ponta.setAttribute("aria-valuetext", relogioFalado(limites[nome]));
        }
    }

    function levar(ponta, segundos) {
        const {inicio, fim, duracao} = limites;
        const alvo = Math.round(ponta === "inicio" ? Math.max(0, Math.min(segundos, fim - 1)) : Math.min(duracao, Math.max(segundos, inicio + 1)));
        if (alvo === limites[ponta]) return;
        limites = {...limites, [ponta]: alvo};
        desenhar();
        aoMover({inicio: limites.inicio, fim: limites.fim, ponta});
    }

    for (const [nome, ponta] of Object.entries(pontas)) {
        ponta.addEventListener("pointerdown", evento => {
            if (evento.button || !limites.duracao) return;
            evento.preventDefault();
            ponta.focus({preventScroll: true});
            ponta.setPointerCapture(evento.pointerId);
            const r = caixa.getBoundingClientRect();
            const mover = e => levar(nome, (e.clientX - r.left) / r.width * limites.duracao);
            ponta.addEventListener("pointermove", mover);
            ponta.addEventListener("lostpointercapture", () => { ponta.removeEventListener("pointermove", mover); aoSoltar(); }, {once: true});
        });
        ponta.addEventListener("keydown", evento => {
            const passo = {ArrowLeft: -1, ArrowDown: -1, ArrowRight: 1, ArrowUp: 1, PageDown: -10, PageUp: 10}[evento.key];
            if (!passo && !["Home", "End"].includes(evento.key)) return;
            evento.preventDefault();
            evento.stopPropagation();
            if (evento.key === "Home") levar(nome, 0);
            else if (evento.key === "End") levar(nome, limites.duracao);
            else levar(nome, limites[nome] + passo * (evento.shiftKey ? 10 : 1));
        });
        ponta.addEventListener("blur", aoSoltar);
    }
    return {
        definir(inicio, fim, duracao) { limites = {inicio, fim, duracao: Math.ceil(duracao)}; desenhar(); },
    };
}
