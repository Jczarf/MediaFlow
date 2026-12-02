// Seletor de formatos: abas Vídeo/Áudio, qualidades com rótulo e preferência salva.
import { escalarBytes, rotuloQualidade } from "./formatacao.js";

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
    if (opcao.formato === "mp4" && (opcao.tipo === "video_audio" || opcao.tipo === "video") &&
        inteiroPositivo(opcao.largura) && inteiroPositivo(opcao.altura) &&
        opcao.id === `mp4-${qualidade}`) {
        const rotulo = rotuloQualidade(qualidade);
        const notas = [
            opcao.tipo === "video" ? "sem áudio na origem" : null,
            opcao.codecs_confirmados === false ? "codec conferido após o download" : null,
        ].filter(Boolean);
        return {
            id: opcao.id, tipo: "mp4", altura: qualidade,
            qualidade: rotulo.texto, selo: rotulo.selo,
            resolucao: [`${opcao.largura} × ${opcao.altura}`, ...notas].join(" · "),
            descricao: `MP4 ${rotulo.texto}${opcao.tipo === "video" ? " sem áudio" : ""}`,
            tamanho: formatarTamanho(opcao.tamanho_estimado_bytes),
        };
    }
    if (opcao.formato === "mp3" && opcao.tipo === "audio" &&
        inteiroPositivo(opcao.bitrate_audio_kbps) && opcao.id === `mp3-${opcao.bitrate_audio_kbps}`) {
        const bitrate = `${opcao.bitrate_audio_kbps} kbps`;
        return {
            id: opcao.id, tipo: "mp3", altura: null,
            qualidade: bitrate, selo: null, resolucao: "Somente áudio",
            descricao: `MP3 ${bitrate}`,
            tamanho: formatarTamanho(opcao.tamanho_estimado_bytes),
        };
    }
    return null;
}

/** Preferência salva ou sugestão: maior qualidade que não passe do alvo. */
export function escolherInicial(opcoes, padrao) {
    const videos = opcoes.filter(o => o.tipo === "mp4");
    const audios = opcoes.filter(o => o.tipo === "mp3");
    const alvo = padrao?.tipo === "mp4" && inteiroPositivo(padrao.altura) ? padrao.altura : ALTURA_SUGERIDA;
    const ordenados = [...videos].sort((a, b) => b.altura - a.altura);
    const video = ordenados.find(o => o.altura <= alvo) ?? ordenados.at(-1) ?? null;
    const tipo = padrao?.tipo === "mp3" && audios.length ? "mp3" : videos.length ? "mp4" : audios.length ? "mp3" : null;
    return {tipo, mp4: video?.id ?? null, mp3: audios[0]?.id ?? null};
}

export function lerPadrao() {
    try {
        const valor = JSON.parse(globalThis.localStorage?.getItem(CHAVE_PADRAO) ?? "null");
        return valor && (valor.tipo === "mp4" || valor.tipo === "mp3") ? valor : null;
    } catch { return null; }
}

export function gravarPadrao(valor) {
    try {
        if (valor) globalThis.localStorage?.setItem(CHAVE_PADRAO, JSON.stringify(valor));
        else globalThis.localStorage?.removeItem(CHAVE_PADRAO);
    } catch { /* armazenamento indisponível: a preferência vale só nesta sessão */ }
}

/** "MP4 1080p (Full HD)" ou "MP3 320 kbps" para exibir a preferência salva. */
export function descreverPadrao(padrao) {
    if (!padrao) return null;
    return padrao.tipo === "mp3" ? "MP3 320\u00A0kbps" : `MP4 ${rotuloQualidade(padrao.altura).texto}`;
}

export function criarSeletorFormatos({aoMudar = () => {}} = {}) {
    const tabela = document.getElementById("formatos-tabela");
    const corpo = document.getElementById("formatos-corpo");
    const vazios = document.getElementById("formatos-vazios");
    const selecao = document.getElementById("formatos-selecao");
    const abas = document.getElementById("formatos-abas");
    const caixaPadrao = document.getElementById("formato-padrao");
    const botoesAba = {mp4: document.getElementById("aba-video"), mp3: document.getElementById("aba-audio")};

    let opcoes = [];
    let tipoAtivo = null;
    const escolha = {mp4: null, mp3: null};

    const atual = () => opcoes.find(o => o.id === escolha[tipoAtivo]) ?? null;

    function sincronizarPadrao() {
        if (!caixaPadrao) return;
        const padrao = lerPadrao(), opcao = atual();
        caixaPadrao.checked = Boolean(padrao && opcao && padrao.tipo === opcao.tipo &&
            (opcao.tipo === "mp3" || padrao.altura === opcao.altura));
        caixaPadrao.disabled = opcao === null;
    }

    function anunciar() {
        const opcao = atual();
        selecao.textContent = opcao ? `Selecionado: ${opcao.descricao}` : "";
        sincronizarPadrao();
        aoMudar();
    }

    function criarLinha(opcao) {
        const linha = document.createElement("tr");
        const celulaSelecao = document.createElement("td");
        const radio = document.createElement("input");
        radio.type = "radio";
        radio.name = "formato-media";
        radio.value = opcao.id;
        radio.checked = escolha[opcao.tipo] === opcao.id;
        radio.setAttribute("aria-label", `Selecionar ${opcao.descricao}`);
        radio.addEventListener("change", () => {
            if (!radio.checked) return;
            escolha[opcao.tipo] = opcao.id;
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
        texto.textContent = opcao.qualidade;
        rotulo.append(texto);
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
        corpo.replaceChildren(...opcoes.filter(o => o.tipo === tipoAtivo).map(criarLinha));
        for (const [tipo, botao] of Object.entries(botoesAba)) {
            if (!botao) continue;
            const ativa = tipo === tipoAtivo;
            botao.setAttribute("aria-selected", String(ativa));
            botao.tabIndex = ativa ? 0 : -1;
            botao.disabled = !opcoes.some(o => o.tipo === tipo);
        }
        tabela.setAttribute?.("aria-labelledby", botoesAba[tipoAtivo]?.id ?? "titulo-formatos");
        anunciar();
    }

    function ativarAba(tipo, focar = false) {
        if (!opcoes.some(o => o.tipo === tipo) || tipo === tipoAtivo) return;
        tipoAtivo = tipo;
        renderizar();
        if (focar) botoesAba[tipo]?.focus();
    }

    for (const [tipo, botao] of Object.entries(botoesAba)) {
        botao?.addEventListener("click", () => ativarAba(tipo));
    }
    abas?.addEventListener("keydown", evento => {
        // Padrão de abas: setas alternam entre Vídeo e Áudio.
        if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(evento.key)) return;
        evento.preventDefault();
        ativarAba(tipoAtivo === "mp4" ? "mp3" : "mp4", true);
    });
    caixaPadrao?.addEventListener("change", () => {
        const opcao = atual();
        gravarPadrao(caixaPadrao.checked && opcao ? {tipo: opcao.tipo, altura: opcao.altura} : null);
    });

    function limpar() {
        corpo.replaceChildren();
        tabela.hidden = true;
        vazios.hidden = true;
        if (abas) abas.hidden = true;
        selecao.textContent = "";
        opcoes = [];
        tipoAtivo = null;
        escolha.mp4 = escolha.mp3 = null;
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
        escolha.mp4 = inicial.mp4;
        escolha.mp3 = inicial.mp3;
        tipoAtivo = inicial.tipo;
        tabela.hidden = opcoes.length === 0;
        vazios.hidden = opcoes.length !== 0;
        if (abas) abas.hidden = opcoes.length === 0;
        if (opcoes.length) renderizar();
    }

    return {
        limpar,
        apresentar,
        obterSelecionado: () => atual()?.id ?? null,
    };
}
