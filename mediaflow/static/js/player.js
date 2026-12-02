// Player: reproduz arquivos concluídos no próprio navegador (arquivo inline com Range).
import { urlReproducao } from "./api.js";

export function inicializarPlayer() {
    const dialogo = document.getElementById("player");
    const titulo = document.getElementById("titulo-player");
    const area = document.getElementById("player-midia");
    let gatilho = null;

    dialogo.querySelector(".fechar-dialogo").addEventListener("click", () => dialogo.close());
    dialogo.addEventListener("close", () => {
        // Fechar interrompe a reprodução e libera o arquivo.
        area.replaceChildren();
        encerrarSessaoDeMidia();
        gatilho?.focus();
        gatilho = null;
    });

    return function tocar(tarefa) {
        if (!tarefa || tarefa.estado !== "concluido") return;
        gatilho = document.activeElement;
        const video = tarefa.formato_id.startsWith("mp4-");
        const midia = document.createElement(video ? "video" : "audio");
        midia.controls = true;
        // O arquivo já está na pasta de downloads: sem o "Baixar" do navegador.
        midia.setAttribute("controlslist", "nodownload");
        midia.autoplay = true;
        midia.preload = "metadata";
        midia.src = urlReproducao(tarefa.id);
        const nome = tarefa.titulo || tarefa.nome_arquivo || "Arquivo";
        midia.setAttribute("aria-label", nome);
        titulo.textContent = nome;
        area.replaceChildren(midia);
        dialogo.showModal();
        midia.focus();
        abrirSessaoDeMidia(midia, nome, tarefa);
    };
}

/**
 * Controles de mídia do sistema (teclas de mídia do teclado, controles do Windows,
 * GNOME e macOS) enquanto o player está aberto. Fechar o player encerra a sessão.
 */
function abrirSessaoDeMidia(midia, nome, tarefa) {
    if (!("mediaSession" in navigator)) return;
    const sessao = navigator.mediaSession;
    try {
        sessao.metadata = new MediaMetadata({
            title: nome, artist: "MediaFlow",
            artwork: [{src: "/static/favicon.svg", sizes: "any", type: "image/svg+xml"}],
        });
        const acoes = {
            play: () => midia.play(),
            pause: () => midia.pause(),
            seekbackward: d => { midia.currentTime = Math.max(0, midia.currentTime - (d.seekOffset || 10)); },
            seekforward: d => { midia.currentTime = Math.min(midia.duration || Infinity, midia.currentTime + (d.seekOffset || 10)); },
            seekto: d => { if (Number.isFinite(d.seekTime)) midia.currentTime = d.seekTime; },
            stop: () => midia.closest("dialog")?.close(),
        };
        for (const [acao, funcao] of Object.entries(acoes)) {
            try { sessao.setActionHandler(acao, funcao); } catch { /* ação sem suporte neste navegador */ }
        }
        const posicao = () => {
            if (!Number.isFinite(midia.duration)) return;
            try { sessao.setPositionState({duration: midia.duration, position: Math.min(midia.currentTime, midia.duration), playbackRate: midia.playbackRate}); } catch { /* valores inválidos */ }
        };
        midia.addEventListener("loadedmetadata", posicao);
        midia.addEventListener("seeked", posicao);
        midia.addEventListener("play", () => { sessao.playbackState = "playing"; posicao(); });
        midia.addEventListener("pause", () => { sessao.playbackState = "paused"; });
    } catch { /* MediaMetadata indisponível */ }
}

function encerrarSessaoDeMidia() {
    if (!("mediaSession" in navigator)) return;
    navigator.mediaSession.metadata = null;
    navigator.mediaSession.playbackState = "none";
    for (const acao of ["play", "pause", "seekbackward", "seekforward", "seekto", "stop"]) {
        try { navigator.mediaSession.setActionHandler(acao, null); } catch { /* sem suporte */ }
    }
}
