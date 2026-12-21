// Playlist do YouTube consultada: seleção dos vídeos, formato, confirmação e envio em lote.
import { criarPlaylist, verificarExistentes } from "./api.js";
import { formatarContagem, formatarRelogio } from "./formatacao.js";

// Itens desenhados por vez: listas longas crescem sob demanda.
const LOTE = 100;
const QUALIDADES = {
    "mp4-max-2160": "MP4, maior qualidade até 2160p (pode vir em VP9 ou AV1)",
    "mp4-max-1440": "MP4, maior qualidade até 1440p (pode vir em VP9 ou AV1)",
    "mp4-max-1080": "MP4, maior qualidade até 1080p (pode vir em VP9)",
    "mp4-ate-1080": "MP4, melhor qualidade até 1080p",
    "mp4-ate-720": "MP4, melhor qualidade até 720p",
    "mp4-ate-480": "MP4, melhor qualidade até 480p",
    "mp4-ate-360": "MP4, melhor qualidade até 360p",
    "mp3-320": "MP3, 320 kbps",
    "m4a-original": "M4A, áudio original sem conversão",
};
const NOTAS = {
    ate: "Cada vídeo sai em H.264, na maior qualidade até o limite escolhido; um vídeo sem essa qualidade não é ampliado.",
    max: "Cada vídeo sai na maior qualidade até o limite, sem ampliar. Se o H.264 não chegar lá, vem em VP9 ou AV1, que alguns aparelhos, TVs, players e editores não abrem.",
    audio: "O MP3 é convertido a 320 kbps. O M4A guarda a faixa AAC da origem, sem conversão; um vídeo sem ela falha e não vira outro formato.",
};

function plural(n, singular, plural) {
    return `${formatarContagem(n)} ${n === 1 ? singular : plural}`;
}

/** Primeira ocorrência de cada vídeo; as repetições apontam para ela. */
export function marcarRepetidos(itens) {
    const primeira = new Map();
    return itens.map(item => {
        const anterior = primeira.get(item.id);
        if (anterior === undefined) primeira.set(item.id, item.posicao);
        return {...item, repetidoDe: anterior ?? null};
    });
}

export function resumirPlaylist(dados, selecionados) {
    const indisponiveis = dados.itens.filter(i => !i.disponivel).length;
    const partes = [];
    if (Number.isSafeInteger(dados.total)) partes.push(plural(dados.total, "vídeo", "vídeos"));
    if (dados.parcial) partes.push(`${formatarContagem(dados.itens.length)} carregados`);
    if (indisponiveis) partes.push(plural(indisponiveis, "indisponível", "indisponíveis"));
    return {
        cabecalho: [dados.autor, ...partes].filter(Boolean).join(" · "),
        selecao: `${plural(selecionados, "vídeo selecionado", "vídeos selecionados")}`,
        indisponiveis,
    };
}

export function criarPainelPlaylist({aoAdicionar = () => {}, motorPronto = () => true, avisarErro = null} = {}) {
    const $ = id => document.getElementById(id);
    const painel = $("resultado-playlist");
    const lista = $("playlist-itens");
    const todos = $("playlist-todos");
    const mais = $("playlist-mais");
    const adicionar = $("playlist-adicionar");
    const aviso = $("playlist-aviso");
    const qualidade = $("playlist-qualidade");
    const formatoAudio = $("playlist-formato-audio");
    const nota = $("playlist-nota");
    const abaVideo = $("playlist-video");
    const abaAudio = $("playlist-audio");
    let dados = null;
    let itens = [];
    let desenhados = 0;
    let audio = false;
    let enviando = false;
    const selecionados = new Set();

    if (!painel) {
        return {apresentar() {}, mostrar() {}, limpar() {}};
    }

    function formatoEscolhido() {
        return audio ? formatoAudio.value : qualidade.value;
    }

    function disponiveisPrincipais() {
        return itens.filter(i => i.disponivel && i.repetidoDe === null);
    }

    function atualizarSelecao() {
        const n = selecionados.size;
        const resumo = resumirPlaylist(dados, n);
        $("playlist-selecao").textContent = resumo.selecao;
        const principais = disponiveisPrincipais();
        todos.checked = principais.length > 0 && principais.every(i => selecionados.has(i.posicao));
        todos.indeterminate = n > 0 && !todos.checked;
        adicionar.textContent = n === 1 ? "Adicionar 1 vídeo à fila" : `Adicionar ${formatarContagem(n)} vídeos à fila`;
        adicionar.disabled = n === 0 || enviando || !motorPronto();
        adicionar.setAttribute("aria-busy", String(enviando));
    }

    function desenharItem(item) {
        const li = document.createElement("li");
        li.className = "playlist-item";
        li.dataset.disponivel = String(item.disponivel);
        const rotulo = document.createElement("label");
        const caixa = document.createElement("input");
        caixa.type = "checkbox";
        caixa.disabled = !item.disponivel;
        caixa.checked = selecionados.has(item.posicao);
        caixa.addEventListener("change", () => {
            if (caixa.checked) selecionados.add(item.posicao); else selecionados.delete(item.posicao);
            atualizarSelecao();
        });
        const posicao = document.createElement("span");
        posicao.className = "playlist-posicao";
        posicao.textContent = String(item.posicao);
        const titulo = document.createElement("span");
        titulo.className = "playlist-item-titulo";
        titulo.dir = "auto";
        titulo.textContent = item.titulo;
        titulo.title = item.titulo;
        const meta = document.createElement("span");
        meta.className = "playlist-item-meta";
        meta.textContent = !item.disponivel ? "Indisponível"
            : item.repetidoDe !== null ? `Repetido (posição ${item.repetidoDe})`
            : formatarRelogio(item.duracao) ?? "";
        rotulo.append(caixa, posicao, titulo, meta);
        li.append(rotulo);
        return li;
    }

    function desenharMais() {
        const fim = Math.min(itens.length, desenhados + LOTE);
        const fragmento = document.createDocumentFragment();
        for (const item of itens.slice(desenhados, fim)) fragmento.append(desenharItem(item));
        lista.append(fragmento);
        desenhados = fim;
        mais.hidden = desenhados >= itens.length;
        if (!mais.hidden) mais.textContent = `Mostrar mais vídeos (${formatarContagem(itens.length - desenhados)} restantes)`;
    }

    function redesenhar() {
        lista.replaceChildren();
        desenhados = 0;
        desenharMais();
    }

    function escolherTipo(eAudio) {
        audio = eAudio;
        abaVideo.setAttribute("aria-selected", String(!audio));
        abaAudio.setAttribute("aria-selected", String(audio));
        qualidade.parentElement.hidden = audio;
        formatoAudio.parentElement.hidden = !audio;
        explicar();
    }

    function explicar() {
        nota.textContent = NOTAS[audio ? "audio" : qualidade.value.startsWith("mp4-max-") ? "max" : "ate"];
    }

    function apresentar(novos) {
        dados = novos;
        itens = marcarRepetidos(novos.itens);
        selecionados.clear();
        // Por padrão: todos os disponíveis, uma vez cada. Repetições ficam desmarcadas.
        for (const item of disponiveisPrincipais()) selecionados.add(item.posicao);
        $("playlist-titulo").textContent = novos.titulo;
        $("playlist-resumo").textContent = resumirPlaylist(novos, 0).cabecalho
            + (novos.parcial ? ". A consulta não trouxe todos os itens da playlist." : "");
        const img = $("playlist-miniatura");
        if (novos.miniatura) { img.src = novos.miniatura; img.hidden = false; } else { img.hidden = true; img.removeAttribute("src"); }
        aviso.textContent = "";
        escolherTipo(false);
        redesenhar();
        atualizarSelecao();
    }

    function limpar() {
        dados = null;
        itens = [];
        selecionados.clear();
        lista.replaceChildren();
        aviso.textContent = "";
    }

    function confirmar(ids, existentes, formato) {
        // Confirmação explícita antes de enfileirar vários downloads de uma vez.
        return new Promise(resolver => {
            const dialogo = document.createElement("dialog");
            dialogo.className = "painel-dialogo confirmacao";
            dialogo.setAttribute("aria-labelledby", "confirmar-playlist-titulo");
            const resumo = resumirPlaylist(dados, ids.length);
            const linhas = [
                ["Playlist", dados.titulo],
                ["Vídeos na playlist", Number.isSafeInteger(dados.total) ? formatarContagem(dados.total) : "Não informado"],
                ["Selecionados", formatarContagem(ids.length)],
                ["Indisponíveis", formatarContagem(resumo.indisponiveis)],
                ["Formato", QUALIDADES[formato]],
                ["Tamanho estimado", "Só se sabe durante o download, vídeo por vídeo"],
            ];
            const titulo = document.createElement("h2");
            titulo.id = "confirmar-playlist-titulo";
            titulo.textContent = "Adicionar playlist à fila?";
            const tabela = document.createElement("dl");
            tabela.className = "confirmacao-lista";
            for (const [rotulo, valor] of linhas) {
                const dt = document.createElement("dt"); dt.textContent = rotulo;
                const dd = document.createElement("dd"); dd.textContent = valor;
                tabela.append(dt, dd);
            }
            const repetir = document.createElement(existentes === null ? "div" : "label");
            repetir.className = "opcao-apresentacao";
            const caixa = document.createElement("input");
            caixa.type = "checkbox";
            if (existentes === null) {
                const nota = document.createElement("p");
                nota.textContent = "Não foi possível verificar os arquivos existentes. Os já baixados serão conferidos novamente ao adicionar.";
                nota.className = "opcoes-aviso";
                repetir.append(nota);
            } else if (existentes > 0) {
                repetir.append(caixa, ` ${plural(existentes, "vídeo já está", "vídeos já estão")} na biblioteca neste formato. Baixar de novo.`);
            }
            const acoes = document.createElement("p");
            acoes.className = "acoes-linha";
            const voltar = document.createElement("button");
            voltar.type = "button"; voltar.className = "botao-secundario"; voltar.textContent = "Voltar";
            const ok = document.createElement("button");
            ok.type = "button"; ok.className = "botao"; ok.textContent = "Adicionar à fila";
            acoes.append(voltar, ok);
            dialogo.append(titulo, tabela, ...(existentes === null || existentes > 0 ? [repetir] : []), acoes);
            document.body.append(dialogo);
            const fechar = valor => { dialogo.close(); dialogo.remove(); resolver(valor); };
            voltar.addEventListener("click", () => fechar(null));
            ok.addEventListener("click", () => fechar({ignorarExistentes: !caixa.checked}));
            dialogo.addEventListener("cancel", evento => { evento.preventDefault(); fechar(null); });
            dialogo.showModal();
            ok.focus();
        });
    }

    async function enviar() {
        if (!dados || selecionados.size === 0 || enviando) return;
        const escolhidos = itens.filter(i => selecionados.has(i.posicao));
        const formato = formatoEscolhido();
        const consultados = dados;
        const mesmaSelecao = () => consultados === dados && formatoEscolhido() === formato &&
            selecionados.size === escolhidos.length && escolhidos.every(i => selecionados.has(i.posicao));
        enviando = true;
        aviso.textContent = "Conferindo arquivos existentes…";
        atualizarSelecao();
        try {
            let existentes = null;
            try {
                const ids = new Set((await verificarExistentes([...new Set(escolhidos.map(i => i.id))], formato)).ids);
                existentes = escolhidos.filter(i => ids.has(i.id)).length;
            } catch { /* A criação reconfirma os arquivos existentes; a interface informa a incerteza. */ }
            if (!mesmaSelecao()) return;
            aviso.textContent = "";
            const resposta = await confirmar(escolhidos, existentes, formato);
            if (resposta === null || !mesmaSelecao()) return;
            aviso.textContent = "Adicionando…";
            const r = await criarPlaylist({
                url: dados.url, titulo: dados.titulo.slice(0, 512), autor: dados.autor?.slice(0, 512) ?? null,
                miniatura: dados.miniatura ?? null, total: dados.total ?? null, formato_id: formato,
                ignorar_existentes: resposta.ignorarExistentes,
                itens: escolhidos.map(i => ({
                    posicao: i.posicao, id: i.id, titulo: i.titulo.slice(0, 512),
                    miniatura: i.miniatura ?? null, duracao: Number.isFinite(i.duracao) ? i.duracao : null,
                })),
            });
            if (consultados !== dados) { aoAdicionar(r, ""); return; }
            aviso.textContent = r.criadas === 0
                ? "Todos os vídeos selecionados já estavam na biblioteca. Nada foi adicionado."
                : `${plural(r.criadas, "vídeo adicionado", "vídeos adicionados")} à fila.`
                  + (r.ignoradas ? ` ${plural(r.ignoradas, "já baixado foi pulado", "já baixados foram pulados")}.` : "");
            aoAdicionar(r, aviso.textContent);
        } catch (erro) {
            if (consultados === dados) {
                aviso.textContent = avisarErro ? "" : `Falha: ${erro.message}`;
                avisarErro?.("Não foi possível adicionar a playlist", erro, [
                    {rotulo: "Tentar novamente", aoEscolher: () => { if (consultados === dados) enviar(); }},
                ]);
            }
        } finally {
            enviando = false;
            if (dados) {
                if (aviso.textContent === "Conferindo arquivos existentes…") aviso.textContent = "";
                atualizarSelecao();
            }
        }
    }

    todos.addEventListener("change", () => {
        for (const item of disponiveisPrincipais()) {
            if (todos.checked) selecionados.add(item.posicao); else selecionados.delete(item.posicao);
        }
        if (!todos.checked) selecionados.clear();
        for (const caixa of lista.querySelectorAll("input[type=checkbox]")) {
            const posicao = Number(caixa.closest("li").querySelector(".playlist-posicao").textContent);
            caixa.checked = selecionados.has(posicao);
        }
        atualizarSelecao();
    });
    mais.addEventListener("click", desenharMais);
    qualidade.addEventListener("change", explicar);
    abaVideo.addEventListener("click", () => escolherTipo(false));
    abaAudio.addEventListener("click", () => escolherTipo(true));
    adicionar.addEventListener("click", enviar);

    return {
        apresentar,
        limpar,
        mostrar(visivel) { painel.hidden = !visivel; },
    };
}
