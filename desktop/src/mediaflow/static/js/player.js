// Reprodução local de arquivos publicados. Uma sessão por aba.
import { codecRestrito, ehAudio } from "./formatacao.js";
import { urlReproducao } from "./api.js";
import { mostrarErro } from "./mensagens.js";

export function inicializarPlayer() {
    const painel = document.getElementById("player");
    const titulo = document.getElementById("titulo-player");
    const area = document.getElementById("player-midia");
    const estado = document.getElementById("player-estado");
    const minimizar = document.getElementById("player-minimizar");
    const alternar = document.getElementById("player-alternar");
    const repetir = document.getElementById("player-repetir");
    const detalheErro = document.getElementById("player-erro");
    const anterior = document.getElementById("player-anterior");
    const proxima = document.getElementById("player-proxima");
    let fila = null;
    let atual = null;
    let gatilho = null;
    let sessaoReproducao = 0;

    function ajustarEspaco() {
        document.documentElement.style.setProperty("--altura-player",
            painel.hidden ? "0px" : Math.ceil(innerHeight - painel.getBoundingClientRect().top) + "px");
    }
    const observador = new ResizeObserver(ajustarEspaco);
    observador.observe(painel);

    function liberar() {
        if (!atual) return;
        const anterior = atual;
        atual = null;
        anterior.eventos.abort();
        encerrarSessaoDeMidia();
        anterior.midia.pause();
        anterior.midia.removeAttribute("src");
        anterior.midia.load();
        area.replaceChildren();
    }

    function limparFila() {
        fila?.cancelar?.();
        fila = null;
        atualizarNavegacao();
    }

    function atualizarNavegacao() {
        anterior.hidden = proxima.hidden = !fila;
        anterior.disabled = !fila || fila.indice <= 0;
        proxima.disabled = !fila || fila.buscando || (fila.indice >= fila.faixas.length - 1 && !fila.carregarMais);
    }

    function encerrar({devolverFoco = false} = {}) {
        limparFila();
        liberar();
        painel.hidden = true;
        delete painel.dataset.minimizado;
        ajustarEspaco();
        if (devolverFoco && gatilho?.isConnected) gatilho.focus({preventScroll: true});
        gatilho = null;
    }

    function mostrarEstado(texto, falhou = false) {
        estado.textContent = texto;
        const focoAlternar = document.activeElement === alternar;
        const focoRepetir = document.activeElement === repetir;
        repetir.hidden = !falhou;
        alternar.hidden = falhou;
        alternar.disabled = falhou;
        detalheErro.hidden = !falhou;
        area.hidden = falhou;
        if (falhou && focoAlternar) repetir.focus({preventScroll: true});
        else if (!falhou && focoRepetir) alternar.focus({preventScroll: true});
    }

    function rotular(botao, rotulo, icone) {
        botao.querySelector("span").textContent = rotulo;
        botao.querySelector("use").setAttribute("href", icone);
        botao.setAttribute("aria-label", rotulo);
        botao.title = rotulo;
    }

    function atualizarAlternar() {
        const pausado = atual?.midia.paused;
        rotular(alternar, pausado ? "Reproduzir" : "Pausar", pausado ? "#i-tocar" : "#i-pausar");
    }

    function recolher(valor) {
        if (valor) painel.dataset.minimizado = "";
        else delete painel.dataset.minimizado;
        rotular(minimizar, valor ? "Expandir" : "Minimizar", valor ? "#i-expandir" : "#i-recolher");
        minimizar.setAttribute("aria-expanded", String(!valor));
        ajustarEspaco();
    }

    function reproduzir() {
        const sessao = atual;
        if (!sessao) return;
        sessao.midia.play().catch(() => {
            if (atual !== sessao || sessao.midia.error) return;
            mostrarEstado("Reprodução pausada. Use Reproduzir para continuar.");
            atualizarAlternar();
        });
    }

    function abrirArquivo(tarefa, {novaTentativa = false, manterMinimizado = false} = {}) {
        if (!tarefa || tarefa.estado !== "concluido") return;
        if (atual?.tarefa.id === tarefa.id && !novaTentativa && !atual.midia.error) {
            recolher(false);
            if (atual.midia.ended) atual.midia.currentTime = 0;
            if (atual.midia.paused) reproduzir();
            return;
        }
        if (!manterMinimizado && !painel.contains(document.activeElement)) gatilho = document.activeElement;
        liberar();
        const video = tarefa.formato_id.startsWith("mp4-");
        const midia = document.createElement(video ? "video" : "audio");
        const nome = tarefa.titulo || tarefa.nome_arquivo || "Arquivo";
        const eventos = new AbortController();
        const sessao = {tarefa, midia, eventos};
        atual = sessao;
        const ouvir = (evento, fn) => midia.addEventListener(evento, () => {
            if (atual === sessao) fn();
        }, {signal: eventos.signal});
        midia.controls = true;
        midia.setAttribute("controlslist", "nodownload");
        midia.playsInline = true;
        midia.preload = "metadata";
        midia.setAttribute("aria-label", nome);
        titulo.textContent = nome;
        titulo.title = nome;
        painel.dataset.tipo = video ? "video" : "audio";
        painel.hidden = false;
        recolher(manterMinimizado && "minimizado" in painel.dataset);
        mostrarEstado("Carregando mídia…");
        atualizarAlternar();
        ouvir("playing", () => { mostrarEstado("Reproduzindo"); atualizarAlternar(); });
        ouvir("pause", () => {
            if (!midia.error && !midia.ended && repetir.hidden) mostrarEstado("Pausado");
            atualizarAlternar();
        });
        ouvir("waiting", () => { if (repetir.hidden) mostrarEstado("Carregando mídia…"); });
        ouvir("ended", () => {
            mostrarEstado("Reprodução concluída");
            atualizarAlternar();
            avancar();
        });
        ouvir("error", () => {
            const codec = codecRestrito(tarefa.formato_efetivo ?? tarefa.formato_id);
            mostrarEstado(codec ? `Não foi possível reproduzir. Se este navegador não abre ${codec}, use outro player.`
                : "Não foi possível reproduzir.", true);
            atualizarAlternar();
        });
        area.replaceChildren(midia);
        abrirSessaoDeMidia(midia, nome, eventos.signal, reproduzir, encerrar);
        // Evita reaproveitar uma resposta de mídia inválida na nova sessão.
        midia.src = `${urlReproducao(tarefa.id)}&sessao=${++sessaoReproducao}`;
        reproduzir();
    }

    function tocar(tarefa) {
        limparFila();
        abrirArquivo(tarefa);
    }

    function faixasValidas(itens, ignorados = new Set()) {
        return itens.filter(tarefa => tarefa.estado === "concluido" && ehAudio(tarefa.formato_id)
            && tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`
            && !ignorados.has(tarefa.id) && ignorados.add(tarefa.id));
    }

    function tocarFila(itens, carregarMais = null, cancelar = null) {
        const faixas = faixasValidas(itens);
        if (!faixas.length) return;
        limparFila();
        fila = {faixas, carregarMais, cancelar, buscando: false, removidos: new Set(), indice: 0};
        abrirArquivo(faixas[0], {novaTentativa: true});
        atualizarNavegacao();
    }

    function abrirFaixa(indice) {
        const faixa = fila?.faixas[indice];
        if (!faixa) return;
        fila.indice = indice;
        abrirArquivo(faixa, {manterMinimizado: true});
        atualizarNavegacao();
    }

    async function avancar() {
        const atualFila = fila;
        if (!atualFila || atualFila.buscando) return;
        if (atualFila.indice < atualFila.faixas.length - 1) {
            abrirFaixa(atualFila.indice + 1);
            return;
        }
        if (!atualFila.carregarMais) return;
        const faixaAnterior = atual?.tarefa.id;
        atualFila.buscando = true;
        atualizarNavegacao();
        try {
            do {
                const {itens, temMais} = await atualFila.carregarMais();
                if (fila !== atualFila) return;
                const ignorados = new Set([...fila.removidos, ...fila.faixas.map(faixa => faixa.id)]);
                fila.faixas.push(...faixasValidas(itens, ignorados));
                if (!temMais) fila.carregarMais = null;
            } while (fila.carregarMais && fila.indice >= fila.faixas.length - 1);
            if (atual?.tarefa.id === faixaAnterior) abrirFaixa(fila.indice + 1);
        } catch (erro) {
            if (fila === atualFila) mostrarErro("Não foi possível carregar as próximas faixas", erro);
        } finally {
            if (fila === atualFila) {
                atualFila.buscando = false;
                atualizarNavegacao();
            }
        }
    }

    function removerDaFila(ids) {
        const removidos = new Set(ids);
        if (atual && removidos.has(atual.tarefa.id)) {
            encerrar();
            return;
        }
        if (!fila) return;
        for (const id of ids) fila.removidos.add(id);
        fila.faixas = fila.faixas.filter(faixa => !removidos.has(faixa.id));
        fila.indice = fila.faixas.findIndex(faixa => faixa.id === atual?.tarefa.id);
        atualizarNavegacao();
    }

    anterior.addEventListener("click", () => abrirFaixa(fila.indice - 1));
    proxima.addEventListener("click", avancar);
    painel.querySelector(".fechar-dialogo").addEventListener("click", () => encerrar({devolverFoco: true}));
    minimizar.addEventListener("click", () => recolher(!("minimizado" in painel.dataset)));
    alternar.addEventListener("click", () => {
        if (!atual) return;
        if (atual.midia.paused) reproduzir(); else atual.midia.pause();
    });
    repetir.addEventListener("click", () => {
        if (atual) abrirArquivo(atual.tarefa, {novaTentativa: true, manterMinimizado: true});
    });
    addEventListener("pagehide", () => encerrar());
    new MutationObserver(() => {
        if ("encerrado" in document.documentElement.dataset) encerrar();
    }).observe(document.documentElement, {attributes: true, attributeFilter: ["data-encerrado"]});

    return {
        tocar, tocarFila, removerDaFila,
        emUso: ids => !!atual && ids.includes(atual.tarefa.id),
    };
}

/** Controles de mídia do sistema, vinculados somente à sessão atual. */
function abrirSessaoDeMidia(midia, nome, sinal, reproduzir, encerrar) {
    if (!("mediaSession" in navigator)) return;
    const sessao = navigator.mediaSession;
    try {
        sessao.metadata = new MediaMetadata({
            title: nome, artist: "MediaFlow",
            artwork: [{src: "/static/favicon.svg", sizes: "any", type: "image/svg+xml"}],
        });
        const mover = destino => {
            if (Number.isFinite(midia.duration) && Number.isFinite(destino)) {
                midia.currentTime = Math.max(0, Math.min(midia.duration, destino));
            }
        };
        const acoes = {
            play: reproduzir,
            pause: () => midia.pause(),
            seekbackward: d => mover(midia.currentTime - (d.seekOffset || 10)),
            seekforward: d => mover(midia.currentTime + (d.seekOffset || 10)),
            seekto: d => mover(d.seekTime),
            stop: () => encerrar(),
        };
        for (const [acao, funcao] of Object.entries(acoes)) {
            try { sessao.setActionHandler(acao, dados => { if (!sinal.aborted) funcao(dados); }); } catch { /* ação sem suporte */ }
        }
        const posicao = () => {
            if (!Number.isFinite(midia.duration) || midia.duration <= 0) return;
            try { sessao.setPositionState({duration: midia.duration, position: Math.min(midia.currentTime, midia.duration), playbackRate: midia.playbackRate}); } catch { /* valores inválidos */ }
        };
        const ouvir = (evento, fn) => midia.addEventListener(evento, fn, {signal: sinal});
        ouvir("loadedmetadata", posicao);
        ouvir("seeked", posicao);
        ouvir("ratechange", posicao);
        ouvir("playing", () => { sessao.playbackState = "playing"; posicao(); });
        ouvir("pause", () => { sessao.playbackState = "paused"; });
        ouvir("ended", () => { sessao.playbackState = "paused"; });
        ouvir("error", () => { sessao.playbackState = "none"; });
    } catch { /* MediaMetadata indisponível */ }
}

function encerrarSessaoDeMidia() {
    if (!("mediaSession" in navigator)) return;
    navigator.mediaSession.metadata = null;
    navigator.mediaSession.playbackState = "none";
    try { navigator.mediaSession.setPositionState(); } catch { /* sem suporte */ }
    for (const acao of ["play", "pause", "seekbackward", "seekforward", "seekto", "stop"]) {
        try { navigator.mediaSession.setActionHandler(acao, null); } catch { /* sem suporte */ }
    }
}
