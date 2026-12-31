// Seletor de formatos: abas Vídeo/Áudio, qualidades com rótulo e preferência salva.
import { classeDeQualidade, codecRestrito, escalarBytes, rotuloQualidade } from "./formatacao.js";

const numero = new Intl.NumberFormat("pt-BR", {maximumFractionDigits: 2});
const CHAVE_PADRAO = "mediaflow.formatoPadrao";
// Sem preferência: a melhor qualidade até 1080p evita começar por um 4K de vários GB.
const ALTURA_SUGERIDA = 1080;

export function formatarTamanho(bytes) {
    if (!Number.isSafeInteger(bytes) || bytes < 0) {
        return "Não informado";
    }
    const [valor, unidade] = escalarBytes(bytes, 2);
    return `≈ ${numero.format(valor)} ${unidade}`;
}

function inteiroPositivo(valor) {
    return Number.isSafeInteger(valor) && valor > 0;
}

export function descreverFormato(opcao) {
    if (!opcao || typeof opcao !== "object") {
        return null;
    }
    // Qualidade é o menor lado: 1080 tanto em 1920 × 1080 quanto em 1080 × 1920.
    const qualidade = inteiroPositivo(opcao.qualidade) ? opcao.qualidade : opcao.altura;
    if (typeof opcao.id !== "string") return null;
    if (opcao.formato === "mp4" && (opcao.tipo === "video_audio" || opcao.tipo === "video") &&
        inteiroPositivo(opcao.largura) && inteiroPositivo(opcao.altura) &&
        opcao.id.replace(/-(?:vp9|av1)$/, "") === `mp4-${qualidade}`) {
        const rotulo = rotuloQualidade(qualidade);
        const codec = codecRestrito(opcao.id);
        const notas = [
            opcao.tipo === "video" ? "sem áudio na origem" : null,
            opcao.codecs_confirmados === false ? "codec conferido após o download" : null,
        ].filter(Boolean);
        return {
            id: opcao.id, aba: "video", tipo: "mp4", altura: qualidade, codec,
            qualidade: rotulo.texto, selo: rotulo.selo,
            resolucao: [`${opcao.largura} × ${opcao.altura}`, ...notas].join(" · "),
            curta: `${classeDeQualidade(qualidade)}p`,
            descricao: `MP4 ${rotulo.texto}${opcao.tipo === "video" ? " sem áudio" : ""}${codec ? ` em ${codec}, menos compatível` : ""}`,
            tamanho: formatarTamanho(opcao.tamanho_estimado_bytes),
        };
    }
    if (opcao.formato === "mp3" && opcao.tipo === "audio" &&
        inteiroPositivo(opcao.bitrate_audio_kbps) && opcao.id === `mp3-${opcao.bitrate_audio_kbps}`) {
        const bitrate = `${opcao.bitrate_audio_kbps} kbps`;
        return {
            id: opcao.id, aba: "audio", tipo: "mp3", altura: null, codec: null,
            qualidade: `MP3 ${bitrate}`, selo: null, resolucao: "Somente áudio",
            curta: "MP3",
            descricao: `MP3 ${bitrate}`,
            tamanho: formatarTamanho(opcao.tamanho_estimado_bytes),
        };
    }
    if (opcao.id === "m4a-original" && opcao.formato === "m4a" && opcao.tipo === "audio") {
        return {
            id: opcao.id, aba: "audio", tipo: "m4a", altura: null, codec: null,
            qualidade: "M4A original", selo: null, resolucao: "Somente áudio, sem conversão",
            curta: "M4A",
            descricao: "M4A com o áudio original",
            tamanho: formatarTamanho(opcao.tamanho_estimado_bytes),
        };
    }
    return null;
}

/**
 * Preferência salva ou sugestão: maior qualidade que não passe do alvo. VP9 e AV1
 * só são sugeridos a quem salvou um deles ("prioridade": "qualidade") ou quando
 * não há opção em H.264; as preferências antigas não têm esse campo.
 */
export function escolherInicial(opcoes, padrao) {
    const videos = opcoes.filter(o => o.aba === "video");
    const audios = opcoes.filter(o => o.aba === "audio");
    const alvo = padrao?.tipo === "mp4" && inteiroPositivo(padrao.altura) ? padrao.altura : ALTURA_SUGERIDA;
    const compativeis = videos.filter(o => o.codec === null);
    const candidatos = padrao?.prioridade === "qualidade" || !compativeis.length ? videos : compativeis;
    const ordenados = [...candidatos].sort((a, b) => b.altura - a.altura);
    const video = ordenados.find(o => o.altura <= alvo) ?? ordenados.at(-1) ?? null;
    const audio = audios.find(o => o.tipo === padrao?.tipo) ?? audios[0] ?? null;
    const prefereAudio = padrao?.tipo === "mp3" || padrao?.tipo === "m4a";
    const aba = audio && (prefereAudio || !video) ? "audio" : video ? "video" : null;
    return {aba, video: video?.id ?? null, audio: audio?.id ?? null};
}

export function lerPadrao() {
    try {
        const valor = JSON.parse(globalThis.localStorage?.getItem(CHAVE_PADRAO) ?? "null");
        return valor && ["mp4", "mp3", "m4a"].includes(valor.tipo) ? valor : null;
    } catch { return null; }
}

export function gravarPadrao(valor) {
    try {
        if (valor) globalThis.localStorage?.setItem(CHAVE_PADRAO, JSON.stringify(valor));
        else globalThis.localStorage?.removeItem(CHAVE_PADRAO);
    } catch { /* armazenamento indisponível: a preferência vale só nesta sessão */ }
}

/** A preferência como valor de uma lista ("mp4-1080", "mp3") e de volta. Sem preferência, vale a sugerida. */
export const valorDoPadrao = padrao => (!padrao ? "mp4-1080" : padrao.tipo === "mp4" ? `mp4-${padrao.altura}` : padrao.tipo);
export function padraoDoValor(valor) {
    const [tipo, altura] = valor.split("-");
    if (tipo !== "mp4") return {tipo, altura: null};
    // Acima de 1080p quase nunca há H.264.
    return {tipo, altura: Number(altura), ...(Number(altura) > 1080 ? {prioridade: "qualidade"} : {})};
}

/** "MP4 1080p (Full HD)" ou "MP3 320 kbps" para exibir a preferência salva. */
export function descreverPadrao(padrao) {
    if (!padrao) return null;
    if (padrao.tipo === "mp3") return "MP3 320\u00A0kbps";
    if (padrao.tipo === "m4a") return "M4A com o áudio original";
    return `MP4 ${rotuloQualidade(padrao.altura).texto}${padrao.prioridade === "qualidade" ? ", em qualquer codec" : ""}`;
}

export function criarSeletorFormatos({aoMudar = () => {}} = {}) {
    const tabela = document.getElementById("formatos-tabela");
    const corpo = document.getElementById("formatos-corpo");
    const vazios = document.getElementById("formatos-vazios");
    const selecao = document.getElementById("formatos-selecao");
    const abas = document.getElementById("formatos-abas");
    const caixaPadrao = document.getElementById("formato-padrao");
    const compatibilidade = document.getElementById("formatos-compatibilidade");
    const botoesAba = {video: document.getElementById("aba-video"), audio: document.getElementById("aba-audio")};

    let opcoes = [];
    let abaAtiva = null;
    const escolha = {video: null, audio: null};

    const atual = () => opcoes.find(o => o.id === escolha[abaAtiva]) ?? null;

    /** O que "Salvar como padrão" grava para a opção. */
    const padraoDe = opcao => ({
        tipo: opcao.tipo, altura: opcao.altura, ...(opcao.codec ? {prioridade: "qualidade"} : {}),
    });

    function sincronizarPadrao() {
        if (!caixaPadrao) return;
        const padrao = lerPadrao(), opcao = atual();
        caixaPadrao.checked = Boolean(padrao && opcao && padrao.tipo === opcao.tipo &&
            (opcao.aba === "audio" || (padrao.altura === opcao.altura &&
                (padrao.prioridade === "qualidade") === (opcao.codec !== null))));
        caixaPadrao.disabled = opcao === null;
    }

    /** Antes de baixar, o que muda ao escolher VP9 ou AV1. */
    function avisarCompatibilidade(opcao) {
        if (!compatibilidade) return;
        const codec = opcao?.codec ?? null;
        const alternativa = opcoes.some(o => o.aba === "video" && o.codec === null);
        compatibilidade.hidden = codec === null;
        compatibilidade.textContent = codec === null ? ""
            : `Este vídeo vem em ${codec}. Alguns aparelhos, TVs, players e editores não abrem esse formato.`
              + (alternativa ? " Para maior compatibilidade, escolha uma opção sem essa indicação." : "");
    }

    function anunciar() {
        const opcao = atual();
        selecao.textContent = opcao ? `Selecionado: ${opcao.descricao}` : "";
        avisarCompatibilidade(opcao);
        sincronizarPadrao();
        aoMudar();
    }

    /** Pontos de 8 a 20 px, pela ordem das qualidades. */
    function tamanhoDoPonto(opcao) {
        const alturas = [...new Set(opcoes.filter(o => o.aba === opcao.aba).map(o => o.altura))].sort((a, b) => a - b);
        return alturas.length < 2 ? 18 : Math.round(8 + 12 * alturas.indexOf(opcao.altura) / (alturas.length - 1));
    }

    function criarLinha(opcao) {
        const linha = document.createElement("tr");
        linha.style?.setProperty("--ponto", `${tamanhoDoPonto(opcao)}px`);
        const celulaSelecao = document.createElement("td");
        const radio = document.createElement("input");
        radio.type = "radio";
        radio.name = "formato-media";
        radio.value = opcao.id;
        radio.checked = escolha[opcao.aba] === opcao.id;
        radio.setAttribute("aria-label", `Selecionar ${opcao.descricao}`);
        if (opcao.codec) radio.setAttribute("aria-describedby", "formatos-compatibilidade");
        radio.addEventListener("change", () => {
            if (!radio.checked) return;
            escolha[opcao.aba] = opcao.id;
            anunciar();
        });
        celulaSelecao.append(radio);

        const qualidade = document.createElement("td");
        const rotulo = document.createElement("span");
        rotulo.className = "formato-qualidade";
        if (opcao.selo) {
            const selo = document.createElement("span");
            selo.className = "selo-qualidade";
            selo.textContent = opcao.selo;
            rotulo.append(selo);
        }
        const texto = document.createElement("span");
        const [altura, nome] = opcao.qualidade.split(/ (?=\()/);
        texto.textContent = altura;
        rotulo.append(texto);
        if (nome) {
            const complemento = document.createElement("span");
            complemento.className = "formato-nome";
            complemento.textContent = nome;
            rotulo.append(complemento);
        }
        if (opcao.codec) {
            const codec = document.createElement("span");
            codec.className = "formato-codec";
            codec.textContent = opcao.codec;
            rotulo.append(codec);
        }
        qualidade.append(rotulo);

        const resolucao = document.createElement("td");
        resolucao.textContent = opcao.resolucao;
        const tamanho = document.createElement("td");
        tamanho.textContent = opcao.tamanho;
        linha.append(celulaSelecao, qualidade, resolucao, tamanho);
        // A linha inteira seleciona: alvo grande, sem zona morta.
        linha.addEventListener?.("click", evento => {
            if (evento.target !== radio) radio.click();
        });
        return linha;
    }

    function renderizar() {
        // Da menor para a maior: na escala, a direita é sempre mais qualidade.
        const daAba = opcoes.filter(o => o.aba === abaAtiva);
        if (abaAtiva === "video") daAba.sort((a, b) => a.altura - b.altura || Number(b.codec === null) - Number(a.codec === null));
        corpo.replaceChildren(...daAba.map(criarLinha));
        if (tabela.dataset) { tabela.dataset.aba = abaAtiva; tabela.dataset.muitas = String(daAba.length > 4); }
        for (const [aba, botao] of Object.entries(botoesAba)) {
            if (!botao) continue;
            const ativa = aba === abaAtiva;
            botao.setAttribute("aria-selected", String(ativa));
            botao.tabIndex = ativa ? 0 : -1;
            botao.disabled = !opcoes.some(o => o.aba === aba);
        }
        tabela.setAttribute?.("aria-labelledby", botoesAba[abaAtiva]?.id ?? "titulo-formatos");
        anunciar();
    }

    function ativarAba(aba, focar = false) {
        if (!opcoes.some(o => o.aba === aba) || aba === abaAtiva) return;
        abaAtiva = aba;
        renderizar();
        if (focar) botoesAba[aba]?.focus();
    }

    for (const [aba, botao] of Object.entries(botoesAba)) {
        botao?.addEventListener("click", () => ativarAba(aba));
    }
    abas?.addEventListener("keydown", evento => {
        // Padrão de abas: setas alternam entre Vídeo e Áudio.
        if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(evento.key)) return;
        evento.preventDefault();
        ativarAba(abaAtiva === "video" ? "audio" : "video", true);
    });
    caixaPadrao?.addEventListener("change", () => {
        const opcao = atual();
        gravarPadrao(caixaPadrao.checked && opcao ? padraoDe(opcao) : null);
    });

    function limpar() {
        corpo.replaceChildren();
        tabela.hidden = true;
        vazios.hidden = true;
        if (abas) abas.hidden = true;
        selecao.textContent = "";
        opcoes = [];
        abaAtiva = null;
        escolha.video = escolha.audio = null;
        avisarCompatibilidade(null);
        sincronizarPadrao();
    }

    function apresentar(formatos) {
        limpar();
        const ids = new Set();
        for (const bruto of Array.isArray(formatos) ? formatos : []) {
            const opcao = descreverFormato(bruto);
            if (opcao === null || ids.has(opcao.id)) continue;
            ids.add(opcao.id);
            opcoes.push(opcao);
        }
        const inicial = escolherInicial(opcoes, lerPadrao());
        escolha.video = inicial.video;
        escolha.audio = inicial.audio;
        abaAtiva = inicial.aba;
        tabela.hidden = opcoes.length === 0;
        vazios.hidden = opcoes.length !== 0;
        if (abas) abas.hidden = opcoes.length === 0;
        if (opcoes.length) renderizar();
    }

    return {
        limpar,
        apresentar,
        obterSelecionado: () => atual()?.id ?? null,
        obterOpcao: atual,
    };
}
