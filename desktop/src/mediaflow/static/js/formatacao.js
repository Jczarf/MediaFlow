// Formatação pura (sem DOM): números, tamanhos, tempos, datas e rótulos.
// Espaço não separável ( ) mantém número e unidade na mesma linha.

const decimal = new Intl.NumberFormat("pt-BR", {maximumFractionDigits: 1});
const inteiro = new Intl.NumberFormat("pt-BR");
const compacto = new Intl.NumberFormat("pt-BR", {notation: "compact", maximumFractionDigits: 1});
const dataCurta = new Intl.DateTimeFormat("pt-BR", {dateStyle: "medium", timeZone: "UTC"});
const dia = new Intl.DateTimeFormat("pt-BR", {dateStyle: "medium"});
const diaDoAno = new Intl.DateTimeFormat("pt-BR", {day: "numeric", month: "short"});
const hora = new Intl.DateTimeFormat("pt-BR", {timeStyle: "short"});
const dataHora = new Intl.DateTimeFormat("pt-BR", {dateStyle: "short", timeStyle: "short"});
const relativo = new Intl.RelativeTimeFormat("pt-BR", {numeric: "auto"});
const ETA_MAXIMO_S = 100 * 3600 - 1;

/** Escolhe a unidade após o arredondamento: 999.999 B é "1 MB", não "1.000 KB". */
export function escalarBytes(bytes, casas) {
    const unidades = ["B", "KB", "MB", "GB", "TB", "PB"];
    let valor = bytes, i = 0;
    while (i < unidades.length - 1 && Number(valor.toFixed(casas)) >= 1000) { valor /= 1000; i++; }
    return [valor, unidades[i]];
}

export function formatarBytes(bytes) {
    if (!Number.isFinite(bytes) || bytes < 0) return "—";
    const [valor, unidade] = escalarBytes(bytes, 1);
    return `${decimal.format(valor)} ${unidade}`;
}

export function formatarContagem(valor) {
    return inteiro.format(valor);
}

/** "3,4 mi", "12 mil": comparação rápida; o número exato vai no title. */
export function formatarCompacto(valor) {
    return compacto.format(valor).replace(/\s/g, " ");
}

export function formatarETA(segundos) {
    if (!Number.isFinite(segundos) || segundos < 0) return "—";
    if (segundos > ETA_MAXIMO_S) return "> 99 h";
    const n = Math.ceil(segundos);
    return [Math.floor(n / 3600), Math.floor(n / 60) % 60, n % 60]
        .map(x => String(x).padStart(2, "0")).join(":");
}

/** Duração como no player: "4:56", "1:02:05". */
export function formatarRelogio(segundos) {
    if (!Number.isFinite(segundos) || segundos < 0) return null;
    const total = Math.floor(segundos);
    const h = Math.floor(total / 3600), m = Math.floor(total / 60) % 60, s = total % 60;
    const ss = String(s).padStart(2, "0");
    return h > 0 ? `${h}:${String(m).padStart(2, "0")}:${ss}` : `${m}:${ss}`;
}

/** Duração somada de várias mídias: "17 min", "1 h 5 min". */
export function formatarDuracaoTotal(segundos) {
    if (!Number.isFinite(segundos) || segundos <= 0) return "";
    const minutos = Math.max(1, Math.round(segundos / 60));
    const horas = Math.floor(minutos / 60);
    return [horas && `${inteiro.format(horas)}\u00A0h`, minutos % 60 && `${minutos % 60}\u00A0min`].filter(Boolean).join(" ");
}

/** Data ISO (AAAA-MM-DD) para "12 de jan. de 2024"; inválida resulta em null. */
export function formatarDataCurta(valor) {
    if (typeof valor !== "string") return null;
    const data = new Date(`${valor}T00:00:00Z`);
    if (Number.isNaN(data.getTime()) || data.toISOString().slice(0, 10) !== valor) return null;
    return dataCurta.format(data);
}

/** Dia e hora como se fala: "hoje, 15:17", "ontem, 21:40", "19 de dez.". */
export function formatarDiaHora(iso, agora = new Date()) {
    const instante = new Date(iso ?? "");
    if (Number.isNaN(instante.getTime())) return "";
    const dias = Math.round((new Date(agora).setHours(0, 0, 0, 0) - new Date(instante).setHours(0, 0, 0, 0)) / 86_400_000);
    if (dias === 0 || dias === 1) return `${dias ? "ontem" : "hoje"}, ${hora.format(instante)}`;
    return (instante.getFullYear() === new Date(agora).getFullYear() ? diaDoAno : dia).format(instante);
}

/** "há 3 minutos" até uma semana; depois disso, data absoluta. */
export function formatarRelativo(iso, agora = Date.now()) {
    const instante = Date.parse(iso);
    if (Number.isNaN(instante)) return "";
    const segundos = Math.round((instante - agora) / 1000);
    const abs = Math.abs(segundos);
    if (abs < 45) return "agora mesmo";
    if (abs < 3600) return relativo.format(Math.round(segundos / 60), "minute");
    if (abs < 86400) return relativo.format(Math.round(segundos / 3600), "hour");
    if (abs < 7 * 86400) return relativo.format(Math.round(segundos / 86400), "day");
    return dataHora.format(instante);
}

/** Iniciais por grafema (emoji e acentos inteiros): "Viagem & Natureza" → "VN". */
export function iniciais(nome) {
    if (typeof nome !== "string") return "";
    const palavras = nome.trim().split(/\s+/).filter(p => /[\p{L}\p{N}]/u.test(p));
    const segmentador = new Intl.Segmenter("pt-BR", {granularity: "grapheme"});
    const primeira = p => segmentador.segment(p).containing(0)?.segment ?? "";
    return palavras.slice(0, 2).map(primeira).join("").toLocaleUpperCase("pt-BR");
}

/** Nome sem o que só interessa ao site de origem: "[Official Video]", "(Lyric Video)", emojis no fim. */
export function nomeLimpo(nome) {
    const ruido = /\s*[[(][^\])]*\b(?:official|oficial|video|vídeo|clipe|lyrics?|letra|audio|áudio|visualizer|creative commons|cc-by|music|hd|4k)\b[^\])]*[\])]/gi;
    const limpo = nome.replace(ruido, "").replace(/[\p{Extended_Pictographic}\uFE0F\u200D]+/gu, "").replace(/\s{2,}/g, " ").trim();
    return limpo.length >= 3 ? limpo : nome;
}

const DEGRAUS = [144, 240, 360, 480, 720, 1080, 1152, 1440, 2160, 4320];
/** Quanto da altura sobra num quadro de cinema dentro do 16:9: 1,85, 2,2, 2,35, 2,39, 2,4 e 2,76 para 1. */
const RECORTES = [.9609, .8081, .7565, .7438, .7407, .6441];

/**
 * A qualidade pelo nome que se conhece: um filme de 1920 × 804 é 1080p, só que sem as faixas pretas.
 * Altura que não vem de um recorte de cinema, como a dos vídeos em pé, fica como é.
 */
export function classeDeQualidade(altura) {
    if (DEGRAUS.includes(altura)) return altura;
    return DEGRAUS.find(degrau => altura < degrau && RECORTES.some(parte => Math.abs(altura / degrau - parte) <= .004)) ?? altura;
}

const SEPARADOR = /\s+[-–—|]\s+|:\s+(?=["'“‘«])/;
const entreAspas = texto => /^["'“‘«].*["'”’»]$/.test(texto);
const semAspas = texto => (entreAspas(texto) ? texto.slice(1, -1) : texto);

/**
 * O nome dividido em dois, para a parte que importa ficar maior: "Komiku - Opening" vira Opening, de Komiku.
 * Na música o artista costuma vir antes, a não ser que as aspas digam onde está o título; no vídeo, o
 * título vem antes. Nada se perde: o que sai de uma linha aparece na outra.
 */
export function partesDoNome(nome, {audio = false} = {}) {
    const limpo = nomeLimpo(nome);
    const corte = SEPARADOR.exec(limpo);
    if (!corte || corte.index > 60) return {principal: limpo, secundario: ""};
    const antes = limpo.slice(0, corte.index).trim();
    const depois = limpo.slice(corte.index + corte[0].length).trim();
    if (!antes || !depois) return {principal: limpo, secundario: ""};
    const tituloAntes = audio ? entreAspas(antes) && !entreAspas(depois) : true;
    return tituloAntes ? {principal: semAspas(antes), secundario: depois} : {principal: semAspas(depois), secundario: antes};
}

/**
 * O nome de uma mídia, como aparece em todas as telas: o editado na biblioteca ou, sem ele, o da origem
 * dividido em dois. `completo` é o nome numa linha só.
 */
export function nomeDaMidia(tarefa) {
    const audio = ehAudio(tarefa.formato_id);
    if (!tarefa.nome) {
        const completo = tarefa.titulo || tarefa.nome_arquivo || tarefa.url || "Arquivo";
        return {...partesDoNome(completo, {audio}), completo};
    }
    const {nome, artista} = tarefa;
    return {principal: nome, secundario: artista ?? "", completo: (audio ? [artista, nome] : [nome, artista]).filter(Boolean).join(" - ")};
}

/** Só a qualidade, para caber sobre a capa: "1080p", "4K", "320 kbps". */
export function qualidadeCurta(formatoId, efetivo = null) {
    const id = /^mp4-(?:ate|max)-/.test(formatoId ?? "") && /^mp4-\d+/.test(efetivo ?? "") ? efetivo : formatoId;
    const altura = classeDeQualidade(Number.parseInt(/^mp4-(?:ate-|max-)?(\d+)/.exec(id ?? "")?.[1], 10));
    if (altura) return SELOS_QUALIDADE[altura] ?? `${altura}p`;
    return id?.startsWith("m4a-") ? "M4A" : "MP3";
}

const NOMES_QUALIDADE = {2160: "Ultra HD", 1440: "QHD", 1080: "Full HD", 720: "HD"};
const SELOS_QUALIDADE = {4320: "8K", 2160: "4K", 1440: "2K"};

/** Rótulo de qualidade de vídeo: {texto: "1080p (Full HD)", selo: null}. */
export function rotuloQualidade(medida) {
    const altura = classeDeQualidade(medida);
    const nome = NOMES_QUALIDADE[altura];
    return {texto: nome ? `${altura}p (${nome})` : `${altura}p`, selo: SELOS_QUALIDADE[altura] ?? null};
}

/** MP3 e M4A, pelo identificador do formato. */
export function ehAudio(formatoId) {
    return typeof formatoId === "string" && /^(?:mp3|m4a)-/.test(formatoId);
}

/** Codec que nem todo player abre ("VP9" ou "AV1"); null em H.264 e no áudio. */
export function codecRestrito(formatoId) {
    return typeof formatoId === "string" && /^mp4-\d+-(?:vp9|av1)$/.test(formatoId) ? formatoId.slice(-3).toUpperCase() : null;
}

/** "MP4 · 1080p (Full HD)" ou "MP3 · 320 kbps" a partir do identificador do formato. */
export function descreverFormatoId(formatoId, efetivo = null) {
    // Política de playlist: mostra a qualidade produzida quando já se sabe qual foi.
    const politica = typeof formatoId === "string" ? /^mp4-(ate|max)-(\d+)$/.exec(formatoId) : null;
    if (politica) {
        if (typeof efetivo === "string" && /^mp4-\d+/.test(efetivo)) return descreverFormatoId(efetivo);
        return `MP4 · até ${politica[2]}p${politica[1] === "max" ? ", maior qualidade" : ""}`;
    }
    if (typeof formatoId === "string" && formatoId.startsWith("mp4-")) {
        return ["MP4", rotuloQualidade(Number.parseInt(formatoId.slice(4), 10)).texto, codecRestrito(formatoId)]
            .filter(Boolean).join(" · ");
    }
    if (typeof formatoId === "string" && formatoId.startsWith("m4a-")) return "M4A · áudio original";
    return "MP3 · 320 kbps";
}
