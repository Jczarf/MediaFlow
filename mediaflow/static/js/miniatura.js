import { formatarRelogio } from "./formatacao.js";
import { icone } from "./menu.js";

function elemento(tag, classe) {
    const el = document.createElement(tag);
    if (classe) el.className = classe;
    return el;
}

/** O backend só entrega miniaturas dos domínios de imagem da origem; aqui, HTTPS sem credenciais. */
export function miniaturaSegura(valor) {
    try {
        const u = new URL(valor);
        return u.protocol === "https:" && !u.username && !u.password && !u.port ? u.href : null;
    } catch { return null; }
}

/** Miniatura 16:9 com selo de duração, compartilhada pela fila e pela biblioteca. */
export function criarMiniatura() {
    const caixa = elemento("div", "miniatura");
    // Sem imagem, o tipo se reconhece pelo ícone (filme ou nota); o áudio usa a capa da marca.
    const marcador = icone("filme");
    marcador.classList.add("miniatura-icone");
    // SVG não tem a propriedade `hidden`: só o atributo esconde.
    const mostrarMarcador = visivel => marcador.toggleAttribute("hidden", !visivel);
    const img = elemento("img");
    img.alt = ""; img.referrerPolicy = "no-referrer"; img.loading = "lazy"; img.hidden = true;
    img.addEventListener("error", () => { img.hidden = true; mostrarMarcador(true); });
    img.addEventListener("load", () => mostrarMarcador(false));
    const selo = elemento("span", "selo-duracao");
    selo.hidden = true;
    caixa.append(marcador, img, selo);
    return {
        caixa,
        atualizar(tarefa) {
            const audio = tarefa.formato_id?.startsWith("mp3-") ?? false;
            const tipo = audio ? "audio" : "video";
            if (caixa.dataset.tipo !== tipo) {
                caixa.dataset.tipo = tipo;
                marcador.querySelector("use")?.setAttribute("href", audio ? "#i-musica" : "#i-filme");
            }
            // Áudio: sempre a capa da marca, mesmo que a origem tenha miniatura de vídeo.
            const url = audio ? null : miniaturaSegura(tarefa.miniatura);
            if (url && img.getAttribute("src") !== url) { img.src = url; img.hidden = false; }
            else if (!url) { img.hidden = true; img.removeAttribute("src"); mostrarMarcador(true); }
            const relogio = formatarRelogio(tarefa.duracao);
            selo.hidden = relogio === null;
            if (selo.textContent !== (relogio ?? "")) selo.textContent = relogio ?? "";
        },
    };
}
