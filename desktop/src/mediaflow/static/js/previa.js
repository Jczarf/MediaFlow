// Prévia viva: o vídeo da peça aberta roda mudo, do próprio arquivo no disco, enquanto o ponteiro está nela.
import { urlReproducao } from "./api.js";

/** Começa depois da abertura, onde costuma haver o que ver. */
const PARTE_INICIAL = .18;

export function criarPrevia() {
    const reduzido = matchMedia("(prefers-reduced-motion: reduce)");
    let video = null;

    function esconder() {
        if (!video) return;
        const saindo = video;
        video = null;
        saindo.classList.remove("viva");
        saindo.pause();
        saindo.removeAttribute("src");
        saindo.load();
        saindo.remove();
    }

    return {
        mostrar(peca, tarefa) {
            if (video && peca.contains(video)) return;
            esconder();
            // Com algo tocando, uma segunda imagem em movimento só disputaria a atenção.
            if (reduzido.matches || document.hidden || !document.getElementById("player").hidden) return;
            const novo = document.createElement("video");
            Object.assign(novo, {muted: true, loop: true, playsInline: true, preload: "auto", disablePictureInPicture: true});
            novo.className = "previa";
            novo.setAttribute("aria-hidden", "true");
            novo.tabIndex = -1;
            const inicio = Math.floor((tarefa.duracao ?? 0) * PARTE_INICIAL);
            novo.src = `${urlReproducao(tarefa.id)}#t=${inicio}`;
            novo.addEventListener("playing", () => { if (video === novo) novo.classList.add("viva"); }, {once: true});
            video = novo;
            peca.querySelector(".miniatura").append(novo);
            novo.play().catch(() => { if (video === novo) esconder(); });
        },
        esconder,
    };
}
