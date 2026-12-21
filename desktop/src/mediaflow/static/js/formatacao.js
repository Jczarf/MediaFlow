// Formatação pura (sem DOM): números, tamanhos, tempos, datas e rótulos.
// Espaço não separável ( ) mantém número e unidade na mesma linha.

const decimal = new Intl.NumberFormat("pt-BR", {maximumFractionDigits: 1});
const inteiro = new Intl.NumberFormat("pt-BR");
const compacto = new Intl.NumberFormat("pt-BR", {notation: "compact", maximumFractionDigits: 1});
const dataCurta = new Intl.DateTimeFormat("pt-BR", {dateStyle: "medium", timeZone: "UTC"});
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

/** Data ISO (AAAA-MM-DD) para "12 de jan. de 2024"; inválida resulta em null. */
export function formatarDataCurta(valor) {
    if (typeof valor !== "string") return null;
    const data = new Date(`${valor}T00:00:00Z`);
    if (Number.isNaN(data.getTime()) || data.toISOString().slice(0, 10) !== valor) return null;
    return dataCurta.format(data);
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

const NOMES_QUALIDADE = {2160: "Ultra HD", 1440: "QHD", 1080: "Full HD", 720: "HD"};
const SELOS_QUALIDADE = {4320: "8K", 2160: "4K", 1440: "2K"};

/** Rótulo de qualidade de vídeo: {texto: "1080p (Full HD)", selo: null}. */
export function rotuloQualidade(altura) {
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
