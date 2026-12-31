// Reprodução local de arquivos publicados. Uma sessão por aba: na mesa, no lugar da capa, ou
// minimizada numa barra quando outra mídia toma a mesa.
import { codecRestrito, ehAudio, formatarRelogio, nomeDaMidia } from "./formatacao.js";
import { urlReproducao } from "./api.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";
import { RECUO_S, RECUOS, criarFita, criarFonteDoArquivo } from "./fita.js";
import { capaGuardada } from "./miniatura.js";
import { preencherNome } from "./detalhes.js";
import { surgir, trocarIcone } from "./movimento.js";
import { desenharOnda, limparOnda } from "./onda.js";
import { lembrarPonto, ondeParou } from "./retomada.js";
import { criarContagem } from "./contagem.js";
import { criarLegendas } from "./legendas.js";
import { criarSeguintes } from "./seguintes.js";
import { sortearDepois, sortearNovas } from "./sorteio.js";
import { acompanharTom } from "./tom.js";

const VELOCIDADES = [1, 1.25, 1.5, 1.75, 2, 0.5, 0.75];
const VOLUME = "mediaflow:volume";
const SALTO_S = 5;
/** Repetição, na ordem em que o botão passa por elas. */
const REPETICOES = [
    ["nenhuma", "Repetição desligada", "#i-repeticao"], ["todas", "Repetindo todas", "#i-repeticao"], ["uma", "Repetindo esta faixa", "#i-repeticao-uma"],
];
/** De quanto em quanto tempo o ponto da mídia é guardado, e quanto fica o aviso de onde ela continuou. */
const PASSO_DO_PONTO_S = 5;
const AVISO_RETOMADA_MS = 8000;
const ESPERA_TELA_MS = 800;

function lerVolume() {
    try {
        const {volume, mudo} = JSON.parse(localStorage.getItem(VOLUME) ?? "{}");
        return {volume: volume >= 0 && volume <= 1 ? volume : 1, mudo: mudo === true};
    } catch { return {volume: 1, mudo: false}; }
}

function digitando(alvo) {
    return alvo instanceof HTMLElement && (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
}

export function inicializarPlayer() {
    const painel = document.getElementById("player");
    const titulo = document.getElementById("titulo-player");
    const area = document.getElementById("player-midia");
    const estado = document.getElementById("player-estado");
    const autoria = document.getElementById("player-autoria");
    const recuar = document.getElementById("player-recuar");
    const adiantar = document.getElementById("player-adiantar");
    const minimizar = document.getElementById("player-minimizar");
    const alternar = document.getElementById("player-alternar");
    const repetir = document.getElementById("player-repetir");
    const detalheErro = document.getElementById("player-erro");
    const anterior = document.getElementById("player-anterior");
    const proxima = document.getElementById("player-proxima");
    const botaoAleatorio = document.getElementById("player-aleatorio");
    const legendas = criarLegendas(document.getElementById("player-ajustes"));
    const botaoRepeticao = document.getElementById("player-repeticao");
    const capa = document.getElementById("player-capa");
    const posicao = document.getElementById("player-posicao");
    const tempoAtual = document.getElementById("player-atual");
    const tempoTotal = document.getElementById("player-total");
    const botaoVelocidade = document.getElementById("player-velocidade");
    const botaoMudo = document.getElementById("player-mudo");
    const controleVolume = document.getElementById("player-volume");
    const telaCheia = document.getElementById("player-tela-cheia");
    const sairDaJanela = document.getElementById("sair-da-janela");
    const janela = document.getElementById("player-janela");
    const caixaFita = document.getElementById("player-fita");
    const onda = caixaFita.querySelector(".onda");
    const retomada = document.getElementById("player-retomada");
    const fita = criarFita(caixaFita);
    // Numa coluna só, a barra acompanha a rolagem; a mesa ficaria fora da tela.
    const estreita = matchMedia("(max-width: 999px)");
    let {volume, mudo} = lerVolume();
    let velocidade = 1;
    // Só para músicas, e só enquanto a página está aberta.
    let aleatorio = false;
    let repeticao = "nenhuma";
    // A sessão cujo tempo está sendo arrastado.
    let arrastando = null;
    let fila = null;
    let atual = null;
    let gatilho = null;
    let sessaoReproducao = 0;
    // Onde estava o foco ao abrir a tela cheia: ele volta para lá.
    let focoAntes = null;
    let semTelaCheia = false;
    // Excluídas que ainda podem voltar pelo "Desfazer": a fila passa por cima delas.
    const suspensas = new Set();
    let esperaRetomada = null;

    /** Só depois de tocar: uma mídia que nem abriu não apaga o ponto de antes. */
    function guardarPonto({noFim = false} = {}) {
        if (!atual?.tocou) return;
        atual.guardado = atual.midia.currentTime;
        lembrarPonto(atual.tarefa, noFim ? 0 : atual.guardado, atual.midia.duration);
    }

    function esconderRetomada() {
        clearTimeout(esperaRetomada);
        retomada.hidden = true;
    }

    function avisarRetomada(segundos) {
        esconderRetomada();
        retomada.querySelector("span").textContent = `Continuando de ${formatarRelogio(segundos)}`;
        retomada.hidden = false;
        esperaRetomada = setTimeout(esconderRetomada, AVISO_RETOMADA_MS);
    }

    function ajustarEspaco() {
        document.documentElement.style.setProperty("--altura-player",
            painel.hidden || !("minimizado" in painel.dataset) ? "0px" : Math.ceil(innerHeight - painel.getBoundingClientRect().top) + "px");
    }
    const observador = new ResizeObserver(ajustarEspaco);
    observador.observe(painel);

    /** `manter`: em tela cheia ou na janela flutuante, o próximo vídeo usa o mesmo elemento, e ela continua aberta. */
    function liberar({manter = false} = {}) {
        contagem.esconder();
        if (!atual) return;
        if (!atual.midia.ended) guardarPonto();
        esconderRetomada();
        const anterior = atual;
        atual = null;
        legendas.limpar();
        anterior.eventos.abort();
        encerrarSessaoDeMidia();
        anterior.midia.pause();
        if (!manter) {
            if (sairDaJanela.matches(":popover-open")) sairDaJanela.hidePopover();
            anterior.midia.removeAttribute("src");
            anterior.midia.load();
            area.replaceChildren();
        }
        fita.limpar();
        limparOnda(onda);
    }

    const duracaoAtual = () => Number.isFinite(atual?.midia.duration) ? atual.midia.duration : 0;

    function atualizarTempo() {
        const total = duracaoAtual();
        const noArrasto = arrastando !== null && arrastando === atual;
        const agora = noArrasto ? posicao.value / posicao.max * total : Math.min(atual?.midia.currentTime ?? 0, total);
        const parte = total ? agora / total : 0;
        if (!noArrasto) posicao.value = Math.round(parte * posicao.max);
        // Na raiz: a música que toca também mostra o andamento na biblioteca.
        document.documentElement.style.setProperty("--tocado", `${(parte * 100).toFixed(2)}%`);
        posicao.disabled = !total;
        tempoAtual.textContent = formatarRelogio(Math.floor(agora)) ?? "0:00";
        tempoTotal.textContent = formatarRelogio(Math.floor(total)) ?? "0:00";
        posicao.setAttribute("aria-valuetext", `${tempoAtual.textContent} de ${tempoTotal.textContent}`);
    }

    function irPara(segundos) {
        const total = duracaoAtual();
        if (!total) return;
        esconderRetomada();
        atual.midia.currentTime = Math.max(0, Math.min(total, segundos));
        atualizarTempo();
    }

    function aplicarSom() {
        if (atual) { atual.midia.volume = volume; atual.midia.muted = mudo; atual.midia.playbackRate = velocidade; }
        const audivel = mudo ? 0 : volume;
        controleVolume.value = Math.round(audivel * 100);
        controleVolume.style.setProperty("--valor", `${audivel * 100}%`);
        trocarIcone(botaoMudo, audivel ? "#i-volume" : "#i-mudo");
        botaoMudo.setAttribute("aria-pressed", String(mudo));
        const rotulo = `${velocidade.toLocaleString("pt-BR")}×`;
        botaoVelocidade.textContent = rotulo;
        botaoVelocidade.setAttribute("aria-label", `Velocidade: ${rotulo}`);
    }

    function mudarVolume(valor) {
        volume = Math.max(0, Math.min(1, valor));
        mudo = volume === 0;
        guardarVolume();
    }

    function guardarVolume() {
        aplicarSom();
        try { localStorage.setItem(VOLUME, JSON.stringify({volume, mudo})); } catch { /* armazenamento indisponível */ }
    }

    function alternarSom() {
        mudo = !mudo;
        if (!mudo && volume === 0) volume = .5;
        guardarVolume();
    }

    function alternarReproducao() {
        if (!atual || !repetir.hidden) return;
        if (atual.midia.paused) reproduzir(); else atual.midia.pause();
    }

    async function alternarTelaCheia() {
        if (atual?.midia.tagName !== "VIDEO") return;
        try {
            if (document.fullscreenElement) { await document.exitFullscreen(); return; }
        } catch { return; }
        if (ampliado()) { desocuparJanela(); return; }
        const {midia} = atual;
        // O navegador tira o foco do botão antes de avisar que a tela abriu.
        focoAntes = document.activeElement;
        if (!semTelaCheia) {
            // Página dentro de outro programa: o pedido pode ser recusado ou nunca ter resposta.
            semTelaCheia = !await Promise.race([
                Promise.resolve(midia.requestFullscreen?.()).then(() => true, () => false),
                new Promise(pronto => setTimeout(() => pronto(false), ESPERA_TELA_MS)),
            ]) && !document.fullscreenElement;
            if (!semTelaCheia) return;
        }
        if (atual?.midia !== midia || !midia.isConnected || ampliado()) return;
        midia.popover = "manual";
        midia.setAttribute("controlslist", "nodownload nofullscreen");
        midia.showPopover();
        sairDaJanela.showPopover();
        refletirTela();
    }

    /** O vídeo que cobre tudo: em tela cheia ou, sem ela, ocupando a janela. */
    function ampliado() {
        return document.fullscreenElement ?? (atual?.midia.matches(":popover-open") ? atual.midia : null);
    }

    function encolher() {
        if (sairDaJanela.matches(":popover-open")) sairDaJanela.hidePopover();
        atual?.midia.removeAttribute("popover");
        atual?.midia.setAttribute("controlslist", "nodownload");
    }

    function desocuparJanela() {
        if (!atual?.midia.hasAttribute("popover")) return;
        encolher();
        refletirTela();
    }

    /** Ampliado, a barra fica de fora: valem os controles do navegador, com o foco neles para as teclas. */
    function refletirTela() {
        contagem.posicionar();
        if (atual?.midia.tagName !== "VIDEO") return;
        const {midia} = atual;
        midia.controls = ampliado() === midia;
        if (midia.controls) { midia.focus({preventScroll: true}); return; }
        if (document.activeElement === midia) midia.blur();
        if (focoAntes?.isConnected && focoAntes !== document.body) focoAntes.focus({preventScroll: true});
        focoAntes = null;
    }

    async function alternarJanela() {
        if (atual?.midia.tagName !== "VIDEO") return;
        try {
            if (document.pictureInPictureElement) await document.exitPictureInPicture();
            else await atual.midia.requestPictureInPicture();
        } catch { /* sem suporte ou recusado pelo navegador */ }
    }

    function mostrarCapa(tarefa) {
        painel.style.removeProperty("--tom");
        capa.hidden = false;
        capa.src = capaGuardada(tarefa.id);
    }

    function limparFila() {
        fila?.cancelar?.();
        fila = null;
        atualizarNavegacao();
    }

    const musica = () => painel.dataset.tipo === "audio";
    const outrasNaFila = () => Boolean(fila) && (fila.faixas.length > 1 || Boolean(fila.carregarMais));
    /** Depois da última vem a primeira; antes de a lista chegar inteira, ainda não se sabe qual é a última. */
    const daAVolta = () => musica() && repeticao === "todas" && Boolean(fila) && !fila.carregarMais;

    /** A posição da faixa antes (-1) ou depois (1) da atual, sem as que estão saindo; -1 quando não há. */
    function vizinha(passo) {
        const total = fila.faixas.length;
        const volta = daAVolta();
        for (let n = 1; n <= total; n++) {
            const corrido = fila.indice + n * passo;
            const lugar = volta ? (corrido + total) % total : corrido;
            if (!fila.faixas[lugar]) return -1;
            if (!suspensas.has(fila.faixas[lugar].id)) return lugar;
        }
        return -1;
    }

    /** Aleatório e repetição: só na mesa e só na música. Na barra, valem os atalhos. */
    function atualizarModos() {
        botaoAleatorio.hidden = botaoRepeticao.hidden = !musica() || "minimizado" in painel.dataset;
        botaoAleatorio.disabled = !musica() || !outrasNaFila();
        botaoAleatorio.setAttribute("aria-pressed", String(aleatorio));
        botaoAleatorio.toggleAttribute("data-ligado", aleatorio);
        const [, rotulo, icone] = REPETICOES.find(([nome]) => nome === repeticao);
        botaoRepeticao.setAttribute("aria-label", rotulo);
        botaoRepeticao.title = `${rotulo} (R)`;
        botaoRepeticao.toggleAttribute("data-ligado", repeticao !== "nenhuma");
        trocarIcone(botaoRepeticao, icone);
        // Uma faixa só recomeça no próprio arquivo, sem silêncio no meio.
        if (atual) atual.midia.loop = musica() && (repeticao === "uma" || repeticao === "todas" && !outrasNaFila());
    }

    function alternarAleatorio() {
        aleatorio = !aleatorio;
        if (musica() && fila) {
            const contava = estado.textContent === descreverFila();
            if (aleatorio) {
                fila.original = fila.faixas;
                fila.faixas = sortearDepois(fila.faixas, fila.indice);
                fila.indice = 0;
            } else if (fila.original) {
                fila.faixas = fila.original;
                fila.original = null;
                fila.indice = fila.faixas.findIndex(faixa => faixa.id === atual?.tarefa.id);
            }
            if (contava) mostrarEstado(descreverFila() || "Reproduzindo");
            adiantarFila();
        }
        atualizarNavegacao();
    }

    function alternarRepeticao() {
        repeticao = REPETICOES[(REPETICOES.findIndex(([nome]) => nome === repeticao) + 1) % REPETICOES.length][0];
        atualizarNavegacao();
    }

    function atualizarNavegacao() {
        const video = painel.dataset.tipo === "video";
        anterior.hidden = proxima.hidden = !fila;
        // Na música em sequência, os lugares de voltar e avançar alguns segundos são das faixas. No vídeo cabem os dois.
        recuar.hidden = adiantar.hidden = Boolean(fila) && !video || "minimizado" in painel.dataset;
        for (const [botao, rotulo] of [[anterior, video ? "Vídeo anterior" : "Faixa anterior"], [proxima, video ? "Próximo vídeo" : "Próxima faixa"]]) {
            botao.title = rotulo;
            botao.setAttribute("aria-label", rotulo);
        }
        atualizarModos();
        mostrarSeguintes();
        anterior.disabled = !fila?.faixas[vizinha(-1)];
        proxima.disabled = !fila || fila.buscando || (!fila.faixas[vizinha(1)] && !fila.carregarMais);
        ligarFaixasDoSistema(anterior.disabled ? null : () => anterior.click(), proxima.disabled ? null : () => proxima.click());
    }

    /** A fila inteira, embaixo dos comandos: o que tocou, o que toca e o que vem. */
    let outros = [];
    const ampliarFila = document.getElementById("player-ampliar-fila");
    ampliarFila.addEventListener("click", () => {
        const ampla = painel.toggleAttribute("data-fila-ampla");
        ampliarFila.title = ampla ? "Mostrar a capa" : "Ampliar a fila";
        ampliarFila.setAttribute("aria-label", ampliarFila.title);
        trocarIcone(ampliarFila, ampla ? "#i-recolher" : "#i-expandir");
        ampliarFila.setAttribute("aria-expanded", String(ampla));
    });
    const listarSeguintes = criarSeguintes(document.getElementById("player-seguir"));
    function mostrarSeguintes() {
        if ("minimizado" in painel.dataset) return listarSeguintes("", [], null);
        if (painel.dataset.tipo === "video" && !fila) return listarSeguintes("Mais vídeos", outros.filter(t => t.id !== atual?.tarefa.id && !suspensas.has(t.id)), faixa => tocar(faixa, {outros}));
        const faixas = fila?.faixas.filter(t => !suspensas.has(t.id)) ?? [];
        if (faixas.length < 2) return listarSeguintes("", [], null);
        return listarSeguintes("Fila", faixas, faixa => (faixa.id === atual?.tarefa.id ? alternarReproducao() : abrirFaixa(fila.faixas.findIndex(f => f.id === faixa.id))),
            {atual: faixas.findIndex(f => f.id === atual?.tarefa.id), volta: Boolean(daAVolta())});
    }

    function encerrar({devolverFoco = false} = {}) {
        limparFila();
        liberar();
        painel.hidden = true;
        delete painel.dataset.minimizado;
        ajustarEspaco();
        atualizarAlternar();
        if (devolverFoco && gatilho?.isConnected) gatilho.focus({preventScroll: true});
        gatilho = null;
    }

    function mostrarEstado(texto, falhou = false) {
        estado.textContent = texto;
        estado.toggleAttribute("data-discreto", texto === "Reproduzindo" || texto === "Pausado" || texto === descreverFila() || contagem.ativa());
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
        trocarIcone(botao, icone);
        botao.setAttribute("aria-label", rotulo);
        botao.title = rotulo;
    }

    function descreverFila() {
        if (!fila || fila.faixas.length < 2 && !fila.carregarMais) return "";
        return `${painel.dataset.tipo === "video" ? "Vídeo" : "Faixa"} ${fila.indice + 1} de ${fila.faixas.length}${fila.carregarMais ? "+" : ""}`;
    }

    function atualizarAlternar() {
        const pausado = atual?.midia.paused;
        rotular(alternar, pausado ? "Reproduzir" : "Pausar", pausado ? "#i-tocar" : "#i-pausar");
        document.documentElement.toggleAttribute("data-tocando", Boolean(atual) && !pausado);
        avisarMudanca();
    }

    function avisarMudanca() {
        document.dispatchEvent(new CustomEvent("player", {detail: {
            id: atual?.tarefa.id ?? null, tarefa: atual?.tarefa ?? null,
            tocando: Boolean(atual) && !atual.midia.paused, naMesa: !painel.hidden && !("minimizado" in painel.dataset),
        }}));
    }

    function recolher(valor) {
        if (valor) painel.dataset.minimizado = "";
        else delete painel.dataset.minimizado;
        rotular(minimizar, valor ? "Expandir" : "Minimizar", valor ? "#i-expandir" : "#i-recolher");
        minimizar.setAttribute("aria-expanded", String(!valor));
        atualizarNavegacao();
        ajustarEspaco();
        avisarMudanca();
    }

    /** A mesa vai receber outra mídia: a reprodução segue na barra. */
    function ceder() {
        if (atual && !("minimizado" in painel.dataset)) recolher(true);
    }

    function reproduzir() {
        const sessao = atual;
        if (!sessao) return;
        sessao.tocando = true;
        sessao.midia.play().catch(() => {
            // Já tocando: o pedido recusado era o de antes de reabrir o arquivo.
            if (atual !== sessao || sessao.midia.error || !sessao.midia.paused) return;
            sessao.tocando = false;
            mostrarEstado("Reprodução pausada. Use Reproduzir para continuar.");
            atualizarAlternar();
        });
    }

    /** Faixa de baixo: quadros do vídeo ou a onda da música. Depois de começar, para não disputar a leitura. */
    function desenharFaixa(sessao) {
        if (sessao.faixa) return;
        sessao.faixa = true;
        if (sessao.midia.tagName === "VIDEO") fita.mostrar(criarFonteDoArquivo(urlReproducao(sessao.tarefa.id)), duracaoAtual());
        else desenharOnda(onda, sessao.tarefa.id);
    }

    /** `instante`: o ponto pedido, em segundos; sem ele, a mídia continua de onde parou. */
    function abrirArquivo(tarefa, {novaTentativa = false, manterMinimizado = false, instante = null} = {}) {
        if (!tarefa || tarefa.estado !== "concluido") return;
        if (atual?.tarefa.id === tarefa.id && !novaTentativa && !atual.midia.error) {
            if (!estreita.matches) recolher(false);
            if (instante !== null) irPara(instante);
            else if (atual.midia.ended) atual.midia.currentTime = 0;
            if (atual.midia.paused) reproduzir();
            return;
        }
        if (!manterMinimizado && !painel.contains(document.activeElement)) gatilho = document.activeElement;
        const video = tarefa.formato_id.startsWith("mp4-");
        const naTela = ampliado() ?? document.pictureInPictureElement;
        const manter = video && Boolean(naTela) && naTela === atual?.midia;
        const midia = manter ? naTela : document.createElement(video ? "video" : "audio");
        liberar({manter});
        const nome = nomeDaMidia(tarefa).completo;
        const eventos = new AbortController();
        const sessao = {tarefa, midia, eventos, tocou: false, guardado: 0};
        atual = sessao;
        const ouvir = (evento, fn) => midia.addEventListener(evento, () => {
            if (atual === sessao) fn();
        }, {signal: eventos.signal});
        // Ocupando a janela, o próximo da sequência herda o elemento: a tela cheia continua sem resposta.
        midia.setAttribute("controlslist", midia.hasAttribute("popover") ? "nodownload nofullscreen" : "nodownload");
        midia.playsInline = true;
        midia.preload = "metadata";
        midia.setAttribute("aria-label", nome);
        preencherNome(titulo, autoria, tarefa);
        painel.dataset.tipo = video ? "video" : "audio";
        atualizarNavegacao();
        mostrarCapa(tarefa);
        aplicarSom();
        painel.hidden = false;
        recolher(manterMinimizado ? "minimizado" in painel.dataset : estreita.matches && !video);
        mostrarEstado("Carregando mídia…");
        atualizarAlternar();
        atualizarTempo();
        for (const evento of ["loadedmetadata", "durationchange", "timeupdate", "seeked"]) ouvir(evento, atualizarTempo);
        painel.style.removeProperty("--proporcao");
        if (video) {
            legendas.mostrar(midia, tarefa.id, eventos.signal);
            // Filme em tela larga ganha a moldura dele, sem tarja; vídeo em pé continua na de sempre.
            ouvir("loadedmetadata", () => {
                const proporcao = midia.videoWidth / midia.videoHeight;
                if (proporcao > 1.3) painel.style.setProperty("--proporcao", proporcao.toFixed(4));
            });
            // Em tela cheia, o clique já é dos controles do navegador.
            midia.addEventListener("click", () => { if (!midia.controls) alternarReproducao(); }, {signal: eventos.signal});
            midia.addEventListener("dblclick", () => { if (!midia.controls) alternarTelaCheia(); }, {signal: eventos.signal});
            // Rever um trecho ou tocar de novo desiste do próximo.
            for (const evento of ["play", "seeking"]) ouvir(evento, contagem.esconder);
        }
        const parou = instante === null ? ondeParou(tarefa.id)?.segundos ?? null : null;
        if (instante ?? parou) midia.addEventListener("loadedmetadata", () => {
            irPara(instante ?? parou);
            if (parou) avisarRetomada(parou);
        }, {once: true, signal: eventos.signal});
        ouvir("timeupdate", () => { if (Math.abs(midia.currentTime - sessao.guardado) >= PASSO_DO_PONTO_S) guardarPonto(); });
        ouvir("playing", () => { sessao.tocou = true; desenharFaixa(sessao); mostrarEstado(descreverFila() || "Reproduzindo"); atualizarAlternar(); });
        ouvir("play", () => { sessao.tocando = true; });
        ouvir("pause", () => {
            if (!midia.error) sessao.tocando = false;
            if (!midia.error && !midia.ended) guardarPonto();
            if (!midia.error && !midia.ended && repetir.hidden) mostrarEstado("Pausado");
            atualizarAlternar();
        });
        ouvir("waiting", () => { if (repetir.hidden) mostrarEstado("Carregando mídia…"); });
        ouvir("ended", () => {
            guardarPonto({noFim: true});
            mostrarEstado("Reprodução concluída");
            atualizarAlternar();
            seguirAdiante();
        });
        // Evita reaproveitar uma resposta de mídia inválida na nova sessão.
        const carregar = () => { midia.src = `${urlReproducao(tarefa.id)}&sessao=${++sessaoReproducao}`; };
        /** O navegador recusou um ponto do arquivo: retoma um pouco antes, e mais antes se recusar de novo. */
        function retomar() {
            const onde = midia.currentTime;
            if (midia.error?.code !== MediaError.MEDIA_ERR_DECODE) return false;
            const mesmoPonto = Math.abs(onde - sessao.falha) < RECUO_S * (RECUOS + 1);
            sessao.recuos = mesmoPonto ? sessao.recuos + 1 : 1;
            if (!mesmoPonto) sessao.falha = onde;
            if (sessao.recuos > RECUOS) return false;
            const destino = sessao.falha - RECUO_S * sessao.recuos;
            const tocando = sessao.tocando;
            mostrarEstado("Carregando mídia…");
            midia.addEventListener("loadedmetadata", () => irPara(destino), {once: true, signal: eventos.signal});
            carregar();
            aplicarSom();
            if (tocando) reproduzir();
            return true;
        }
        ouvir("error", () => {
            if (retomar()) return;
            const codec = codecRestrito(tarefa.formato_efetivo ?? tarefa.formato_id);
            mostrarEstado(codec ? `Não foi possível reproduzir. Se este navegador não abre ${codec}, use outro player.`
                : "Não foi possível reproduzir.", true);
            atualizarAlternar();
        });
        if (!manter) area.replaceChildren(midia);
        abrirSessaoDeMidia(midia, {titulo: titulo.textContent, autoria: autoria.textContent, capa: capaGuardada(tarefa.id)},
            eventos.signal, reproduzir, encerrar);
        carregar();
        reproduzir();
    }

    /** `outros`: vídeos que ficam à mão embaixo dos comandos. Fora de uma coleção, um não puxa o outro. */
    function tocar(tarefa, {instante = null, outros: vizinhos = []} = {}) {
        // Retomar a que já está no player não desfaz a fila dela.
        if (atual?.tarefa.id !== tarefa.id) { outros = vizinhos; limparFila(); }
        abrirArquivo(tarefa, {instante});
    }

    function faixasValidas(itens, ignorados = new Set()) {
        return itens.filter(tarefa => tarefa.estado === "concluido"
            && tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`
            && !ignorados.has(tarefa.id) && ignorados.add(tarefa.id));
    }

    /** Só músicas ou só vídeos, um depois do outro. `inicio`: por qual começar; as anteriores ficam para o botão de voltar. `sortear`: liga ou desliga o aleatório; sem ele, vale o que estava. */
    function tocarFila(itens, carregarMais = null, cancelar = null, {inicio = null, instante = null, sortear = aleatorio} = {}) {
        const faixas = faixasValidas(itens);
        if (!faixas.length) return;
        limparFila();
        aleatorio = sortear;
        const embaralhada = aleatorio && ehAudio(faixas[0].formato_id);
        const indice = embaralhada && inicio === null ? Math.floor(Math.random() * faixas.length) : Math.max(0, faixas.findIndex(faixa => faixa.id === inicio));
        fila = {
            faixas: embaralhada ? sortearDepois(faixas, indice) : faixas, indice: embaralhada ? 0 : indice,
            // A ordem da lista, enquanto o aleatório está ligado: é a ela que a fila volta.
            original: embaralhada ? faixas : null,
            carregarMais, cancelar, buscando: false, pedido: null, removidos: new Set(),
        };
        abrirArquivo(faixas[indice], {novaTentativa: inicio === null, instante});
        atualizarNavegacao();
        adiantarFila();
    }

    // Nome editado na biblioteca: vale na hora para o que toca e para as próximas.
    document.addEventListener("nomes", ({detail: nomes}) => {
        for (const faixa of new Set([...(fila?.faixas ?? []), ...(atual ? [atual.tarefa] : [])])) Object.assign(faixa, nomes.get(faixa.id));
        if (!atual) return;
        if (nomes.has(atual.tarefa.id)) {
            preencherNome(titulo, autoria, atual.tarefa);
            atual.midia.setAttribute("aria-label", nomeDaMidia(atual.tarefa).completo);
            const dados = navigator.mediaSession?.metadata;
            if (dados) Object.assign(dados, {title: titulo.textContent, artist: autoria.textContent || "MediaFlow"});
        }
        atualizarNavegacao();
    });

    function abrirFaixa(indice) {
        const faixa = fila?.faixas[indice];
        if (!faixa) return;
        // Repetindo todas, a próxima pode ser ela mesma.
        if (faixa.id === atual?.tarefa.id && !atual.midia.error) { irPara(0); reproduzir(); return; }
        fila.indice = indice;
        abrirArquivo(faixa, {manterMinimizado: true});
        surgir([titulo, autoria]);
        atualizarNavegacao();
        adiantarFila();
    }

    /** Traz mais faixas para o fim da fila; quem pedir no meio espera o mesmo pedido. */
    function completarFila() {
        const aFila = fila;
        aFila.pedido ??= aFila.carregarMais().then(({itens, temMais}) => {
            if (fila !== aFila) return;
            const contava = estado.textContent === descreverFila();
            const novas = faixasValidas(itens, new Set([...aFila.removidos, ...aFila.faixas.map(faixa => faixa.id)]));
            if (aFila.original) { aFila.original.push(...novas); sortearNovas(aFila.faixas, aFila.indice, novas); }
            else aFila.faixas.push(...novas);
            if (!temMais) aFila.carregarMais = null;
            if (contava) mostrarEstado(descreverFila() || "Reproduzindo");
            atualizarNavegacao();
        }).finally(() => { aFila.pedido = null; });
        return aFila.pedido;
    }

    /** A fila vem inteira, aos poucos: dá para rolar até o fim e saber quantas são, e a música não espera a próxima. */
    async function adiantarFila() {
        const aFila = fila;
        try {
            while (fila === aFila && aFila.carregarMais) await completarFila();
        } catch { /* sem resposta agora: ao chegar no fim, a fila pede de novo e avisa */ }
    }

    /** No fim de um vídeo, o próximo espera alguns segundos. Sem lugar para o cartão, começa logo, como a música. */
    function seguirAdiante() {
        const seguinte = fila?.faixas[vizinha(1)];
        const semLugar = "minimizado" in painel.dataset || document.hidden || Boolean(document.pictureInPictureElement);
        if (seguinte && painel.dataset.tipo === "video" && !semLugar) oferecer(seguinte); else avancar();
    }

    function oferecer(video) {
        contagem.mostrar(video);
        mostrarEstado(`A seguir: ${nomeDaMidia(video).completo}`);
    }
    // O cartão some com o botão que tinha o foco.
    const focarComandos = () => (ampliado() ?? alternar).focus({preventScroll: true});
    const contagem = criarContagem(document.getElementById("player-contagem"), {
        aoComecar: ({peloBotao = false} = {}) => { avancar(); if (peloBotao) focarComandos(); },
        aoCancelar: () => { mostrarEstado("Reprodução concluída"); focarComandos(); },
    });

    async function avancar() {
        const atualFila = fila;
        if (!atualFila || atualFila.buscando) return;
        if (atualFila.faixas[vizinha(1)]) {
            abrirFaixa(vizinha(1));
            return;
        }
        if (!atualFila.carregarMais) return;
        const faixaAnterior = atual?.tarefa.id;
        atualFila.buscando = true;
        atualizarNavegacao();
        try {
            do {
                await completarFila();
                if (fila !== atualFila) return;
            } while (fila.carregarMais && !fila.faixas[vizinha(1)]);
            if (atual?.tarefa.id === faixaAnterior) abrirFaixa(vizinha(1));
        } catch (erro) {
            if (fila === atualFila) mostrarErro(painel.dataset.tipo === "video" ? "Não foi possível carregar os próximos vídeos" : "Não foi possível carregar as próximas faixas", erro);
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
        outros = outros.filter(video => !removidos.has(video.id));
        if (!fila) { atualizarNavegacao(); return; }
        const contava = estado.textContent === descreverFila();
        for (const id of ids) fila.removidos.add(id);
        fila.faixas = fila.faixas.filter(faixa => !removidos.has(faixa.id));
        if (fila.original) fila.original = fila.original.filter(faixa => !removidos.has(faixa.id));
        fila.indice = fila.faixas.findIndex(faixa => faixa.id === atual?.tarefa.id);
        if (contava) mostrarEstado(descreverFila() || "Reproduzindo");
        atualizarNavegacao();
    }

    /** Saindo da biblioteca (ou de volta a ela, com `voltar`): não toca, nem aparece como a próxima. */
    function suspender(ids, {voltar = false} = {}) {
        for (const id of ids) if (voltar) suspensas.delete(id); else suspensas.add(id);
        atualizarNavegacao();
        if (!contagem.ativa()) return;
        const seguinte = fila.faixas[vizinha(1)];
        if (seguinte) oferecer(seguinte);
        else { contagem.esconder(); mostrarEstado("Reprodução concluída"); }
    }

    anterior.addEventListener("click", () => abrirFaixa(vizinha(-1)));
    proxima.addEventListener("click", avancar);
    botaoAleatorio.addEventListener("click", alternarAleatorio);
    botaoRepeticao.addEventListener("click", alternarRepeticao);
    painel.querySelector(".fechar-dialogo").addEventListener("click", () => encerrar({devolverFoco: true}));
    retomada.querySelector("button").addEventListener("click", () => { irPara(0); alternar.focus({preventScroll: true}); });
    minimizar.addEventListener("click", () => recolher(!("minimizado" in painel.dataset)));
    alternar.addEventListener("click", alternarReproducao);
    recuar.addEventListener("click", () => { if (atual) irPara(atual.midia.currentTime - SALTO_S); });
    adiantar.addEventListener("click", () => { if (atual) irPara(atual.midia.currentTime + SALTO_S); });
    posicao.addEventListener("input", () => { arrastando = atual; atualizarTempo(); });
    posicao.addEventListener("change", () => {
        // A faixa pode ter trocado durante o arrasto: o ponto escolhido era da anterior.
        const mesma = arrastando === null || arrastando === atual;
        const parte = posicao.value / posicao.max;
        arrastando = null;
        if (mesma) irPara(parte * duracaoAtual()); else atualizarTempo();
    });
    controleVolume.addEventListener("input", () => mudarVolume(controleVolume.value / 100));
    botaoMudo.addEventListener("click", alternarSom);
    botaoVelocidade.addEventListener("click", () => {
        velocidade = VELOCIDADES[(VELOCIDADES.indexOf(velocidade) + 1) % VELOCIDADES.length];
        aplicarSom();
    });
    telaCheia.addEventListener("click", alternarTelaCheia);
    sairDaJanela.addEventListener("click", desocuparJanela);
    janela.hidden = !document.pictureInPictureEnabled;
    janela.addEventListener("click", alternarJanela);
    document.addEventListener("fullscreenchange", () => {
        // A resposta veio tarde: a tela cheia toma o lugar da janela ocupada.
        if (document.fullscreenElement) { semTelaCheia = false; encolher(); }
        refletirTela();
    });
    capa.addEventListener("error", () => { capa.hidden = true; });
    acompanharTom(capa, tom => { if (tom) painel.style.setProperty("--tom", tom); });
    aplicarSom();

    /** Teclado do player, fora de campos, menus e diálogos. Espaço continua acionando o botão em foco. */
    const teclas = {
        " ": alternarReproducao, k: alternarReproducao,
        ArrowLeft: () => irPara(atual.midia.currentTime - SALTO_S), ArrowRight: () => irPara(atual.midia.currentTime + SALTO_S),
        m: alternarSom, f: alternarTelaCheia, i: alternarJanela,
        s: () => { if (!botaoAleatorio.disabled) modoPeloTeclado(alternarAleatorio, () => `Ordem aleatória ${aleatorio ? "ligada" : "desligada"}`); },
        r: () => { if (musica()) modoPeloTeclado(alternarRepeticao, () => botaoRepeticao.ariaLabel); },
        c: () => { if (!("minimizado" in painel.dataset)) legendas.alternar(); },
        N: () => { if (!proxima.disabled) proxima.click(); }, P: () => { if (!anterior.disabled) anterior.click(); },
    };
    /** Minimizado, os botões de modo não aparecem: a mensagem diz como ficou. */
    function modoPeloTeclado(alternarModo, comoFicou) {
        alternarModo();
        if ("minimizado" in painel.dataset) mostrarMensagem({tipo: "ok", titulo: comoFicou(), chave: "modo-do-player"});
    }
    addEventListener("keydown", evento => {
        if (!atual || evento.ctrlKey || evento.metaKey || evento.altKey) return;
        if (digitando(evento.target) || document.querySelector("dialog[open], :popover-open:not(#mensagens, #sair-da-janela, video)")) return;
        if (evento.key === "Escape" && !document.fullscreenElement && ampliado()) { evento.preventDefault(); desocuparJanela(); return; }
        // Com o foco no vídeo em tela cheia, espaço e setas já são dos controles do navegador.
        if (ampliado() && evento.target === atual.midia && !/^[a-z]$/i.test(evento.key)) return;
        // Caps Lock não muda o atalho; Shift, sim.
        const tecla = evento.key.length === 1 ? evento.key[evento.shiftKey ? "toUpperCase" : "toLowerCase"]() : evento.key;
        const acao = teclas[tecla];
        if (!acao || (evento.key === " " && evento.target.closest?.("button, a, summary"))) return;
        evento.preventDefault();
        acao();
    });
    repetir.addEventListener("click", () => {
        if (atual) abrirArquivo(atual.tarefa, {novaTentativa: true, manterMinimizado: true});
    });
    addEventListener("pagehide", () => encerrar());
    new MutationObserver(() => {
        if ("encerrado" in document.documentElement.dataset) encerrar();
    }).observe(document.documentElement, {attributes: true, attributeFilter: ["data-encerrado"]});

    return {
        tocar, tocarFila, removerDaFila, suspender, ceder, alternar: alternarReproducao,
        mostrarNaMesa: () => { if (atual) recolher(false); },
        emAleatorio: () => aleatorio,
        emUso: ids => !!atual && ids.includes(atual.tarefa.id),
    };
}

/** Controles de mídia do sistema, vinculados somente à sessão atual. */
function abrirSessaoDeMidia(midia, {titulo, autoria, capa}, sinal, reproduzir, encerrar) {
    if (!("mediaSession" in navigator)) return;
    const sessao = navigator.mediaSession;
    try {
        sessao.metadata = new MediaMetadata({
            title: titulo, artist: autoria || "MediaFlow", artwork: [{src: capa, sizes: "512x512"}],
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

/** Faixa anterior e próxima nas teclas de mídia; sem fila, o sistema não as oferece. */
function ligarFaixasDoSistema(anterior, proxima) {
    if (!("mediaSession" in navigator)) return;
    for (const [acao, funcao] of [["previoustrack", anterior], ["nexttrack", proxima]]) {
        try { navigator.mediaSession.setActionHandler(acao, funcao); } catch { /* sem suporte */ }
    }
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
