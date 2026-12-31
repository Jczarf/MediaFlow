import { ehAudio, formatarRelogio } from "./formatacao.js";
import { icone } from "./menu.js";
import { acompanharTom } from "./tom.js";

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

/** Capa guardada pelo MediaFlow, das mídias já baixadas. */
export function capaGuardada(id) {
    return `/api/downloads/${encodeURIComponent(id)}/capa`;
}

/** Imagem de uma publicação consultada, servida pelo MediaFlow para a mesa poder tomar o tom dela. */
export function capaDaConsulta(origem, endereco) {
    return `/api/media/capa?${new URLSearchParams({origem, endereco})}`;
}

/** Capa com selo de duração, compartilhada pela fila e pela biblioteca. `aoTom` recebe o tom da imagem. */
export function criarMiniatura({aoTom = null} = {}) {
    const caixa = elemento("div", "miniatura");
    // Sem imagem, o tipo se reconhece pelo ícone (filme ou nota).
    const marcador = icone("filme");
    marcador.classList.add("miniatura-icone");
    // SVG não tem a propriedade `hidden`: só o atributo esconde.
    const mostrarMarcador = visivel => marcador.toggleAttribute("hidden", !visivel);
    const img = elemento("img");
    img.alt = ""; img.draggable = false; img.referrerPolicy = "no-referrer"; img.loading = "lazy"; img.hidden = true;
    if (aoTom) acompanharTom(img, aoTom);
    img.addEventListener("error", () => { img.hidden = true; mostrarMarcador(true); });
    img.addEventListener("load", () => mostrarMarcador(false));
    const selo = elemento("span", "selo-duracao");
    selo.hidden = true;
    caixa.append(marcador, img, selo);
    return {
        caixa, selo,
        atualizar(tarefa) {
            const audio = ehAudio(tarefa.formato_id);
            const tipo = audio ? "audio" : "video";
            if (caixa.dataset.tipo !== tipo) {
                caixa.dataset.tipo = tipo;
                marcador.querySelector("use")?.setAttribute("href", audio ? "#i-musica" : "#i-filme");
            }
            const url = tarefa.estado === "concluido" ? capaGuardada(tarefa.id) : miniaturaSegura(tarefa.miniatura);
            if (url && img.getAttribute("src") !== url) { img.src = url; img.hidden = false; }
            else if (!url) { img.hidden = true; img.removeAttribute("src"); mostrarMarcador(true); }
            const relogio = formatarRelogio(tarefa.duracao);
            selo.hidden = relogio === null;
            if (selo.textContent !== (relogio ?? "")) selo.textContent = relogio ?? "";
        },
    };
}
