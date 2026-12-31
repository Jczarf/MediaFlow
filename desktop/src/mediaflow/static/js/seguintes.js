// A fila que toca, ou o que vem depois de uma música escolhida: linhas com capa, nome e tempo.
import { formatarContagem, formatarRelogio, nomeDaMidia } from "./formatacao.js";
import { criarListaLonga } from "./lista-longa.js";
import { capaGuardada } from "./miniatura.js";

/** Altura de cada linha, a mesma de player.css. */
const LINHA = 52;

function criarLinha(tarefa, aoEscolher) {
    const {principal, secundario, completo} = nomeDaMidia(tarefa);
    const linha = document.createElement("li");
    const botao = document.createElement("button");
    botao.type = "button";
    botao.title = completo;
    const imagem = document.createElement("img");
    imagem.alt = "";
    imagem.src = capaGuardada(tarefa.id);
    imagem.addEventListener("error", () => { imagem.style.visibility = "hidden"; });
    const capa = document.createElement("span");
    capa.className = "capa-pequena";
    // As barras em movimento da biblioteca marcam aqui também a que toca.
    const barras = document.createElement("span");
    barras.className = "barras";
    barras.append(...Array.from({length: 4}, () => document.createElement("i")));
    capa.append(imagem, barras);
    const texto = document.createElement("span");
    const titulo = document.createElement("strong");
    titulo.textContent = principal;
    const autor = document.createElement("small");
    autor.textContent = secundario;
    texto.append(titulo, autor);
    const tempo = document.createElement("time");
    tempo.textContent = formatarRelogio(tarefa.duracao) ?? "";
    botao.append(capa, texto, tempo);
    botao.addEventListener("click", aoEscolher);
    linha.append(botao);
    return linha;
}

/** `caixa`: um `.player-seguir`, com título e lista. Só a do player tem o botão da posição. */
export function criarSeguintes(caixa) {
    const rolo = caixa.querySelector(".rolo");
    const posicao = caixa.querySelector(".fila-posicao");
    let escolher = null;
    let atual = -1;
    let voltaAoInicio = false;
    let idAtual = null;
    /** Quem rola a lista para olhar outra parte não é puxado de volta a cada música. */
    let acompanhando = true;

    const longa = criarListaLonga(rolo, {
        altura: LINHA,
        chave: t => `${t.id} ${t.nome ?? ""} ${t.artista ?? ""}`,
        criar: tarefa => criarLinha(tarefa, () => escolher(tarefa)),
        atualizar(li, tarefa, i) {
            const botao = li.querySelector("button");
            if (i === atual) botao.setAttribute("aria-current", "true"); else botao.removeAttribute("aria-current");
            li.toggleAttribute("data-passou", i < atual && !voltaAoInicio);
        },
    });
    /** A que toca no alto da lista. Sem lugar para duas, vale mais mostrar a próxima. */
    let ultima = 0;
    const lugarDaAtual = () => Math.min(ultima, Math.max(0, atual) + (atual >= 0 && rolo.clientHeight > 0 && rolo.clientHeight < 2 * LINHA ? 1 : 0));
    rolo.addEventListener("scroll", () => { acompanhando = longa.andando() || atual < 0 || longa.aVista(atual) || longa.aVista(lugarDaAtual()); }, {passive: true});
    posicao?.addEventListener("click", () => longa.irPara(lugarDaAtual(), {suave: true}));

    /** `atual`: o lugar da que toca. `volta`: depois da última, recomeça da primeira. */
    return function mostrar(titulo, tarefas, aoEscolher, {atual: lugar = -1, volta = false} = {}) {
        caixa.hidden = !tarefas.length;
        escolher = aoEscolher;
        voltaAoInicio = volta;
        const mudouDeLugar = atual !== lugar;
        atual = lugar;
        ultima = Math.max(0, tarefas.length - 1);
        const id = tarefas[lugar]?.id ?? tarefas[0]?.id ?? null;
        const mudou = id !== idAtual || mudouDeLugar;
        const primeira = idAtual === null;
        idAtual = id;
        caixa.querySelector("h3").textContent = titulo;
        if (posicao) {
            posicao.hidden = lugar < 0;
            posicao.textContent = `${formatarContagem(lugar + 1)} de ${formatarContagem(tarefas.length)}`;
        }
        const seguir = acompanhando || !caixa.matches(":hover, :focus-within");
        longa.mostrar(tarefas.length, i => tarefas[i]);
        // Escolhida com o clique, a linha fica debaixo do ponteiro.
        if (mudou && seguir && !(rolo.matches(":hover") && longa.aVista(lugar))) longa.irPara(lugarDaAtual(), {suave: !primeira});
    };
}
