// Onde cada mídia parou, guardado neste navegador. Perder isto só faz os vídeos começarem do início.
import { ehAudio } from "./formatacao.js";

const CHAVE = "mediaflow:retomada";
const MAXIMO = 400;
/** Daqui para cima é programa, aula ou mixagem: vale lembrar onde parou. */
const AUDIO_LONGO_S = 15 * 60;

/** Curto demais, mal começou ou já acabou: da próxima vez, começa do início. */
export function valeLembrar(segundos, duracao) {
    return duracao >= 60 && segundos >= 10 && segundos <= duracao - Math.max(10, duracao / 20);
}

// id → [segundos, duração, quando]
let pontos = null;

function ler() {
    try {
        const lidos = JSON.parse(localStorage.getItem(CHAVE) ?? "{}");
        return new Map(Object.entries(lidos).filter(([, p]) => Array.isArray(p) && valeLembrar(p[0], p[1])));
    } catch { return new Map(); }
}
// Outra aba também guarda: a leitura seguinte pega o que ela escreveu.
globalThis.addEventListener?.("storage", evento => { if (evento.key === CHAVE) pontos = null; });

/** `{segundos, parte}` de onde a mídia parou, ou null. */
export function ondeParou(id) {
    const ponto = (pontos ??= ler()).get(id);
    return ponto ? {segundos: ponto[0], parte: ponto[0] / ponto[1]} : null;
}

export function lembrarPonto(tarefa, segundos, duracao, agora = Date.now()) {
    const vale = valeLembrar(segundos, duracao) && (!ehAudio(tarefa.formato_id) || duracao >= AUDIO_LONGO_S);
    const lidos = ler();
    if (!vale && !lidos.has(tarefa.id)) return;
    if (vale) lidos.set(tarefa.id, [Math.floor(segundos), Math.round(duracao), agora]);
    else lidos.delete(tarefa.id);
    pontos = lidos.size <= MAXIMO ? lidos : new Map([...lidos].sort((a, b) => b[1][2] - a[1][2]).slice(0, MAXIMO));
    try { localStorage.setItem(CHAVE, JSON.stringify(Object.fromEntries(pontos))); } catch { /* vale só nesta sessão */ }
}
