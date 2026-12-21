import { criarIconeOrigem } from "./origens.js";
import { descreverFormatoId, formatarBytes, formatarRelativo } from "./formatacao.js";
import { criarMiniatura } from "./miniatura.js";
import { criarMenu, icone } from "./menu.js";
import { rotuloTrecho } from "./trecho.js";

/** Título com o trecho buscado realçado, sem HTML vindo de fora. */
export function partesRealcadas(nome, termo) {
    const indice = termo ? nome.toLocaleLowerCase("pt-BR").indexOf(termo.toLocaleLowerCase("pt-BR")) : -1;
    if (indice < 0) return [nome, "", ""];
    return [nome.slice(0, indice), nome.slice(indice, indice + termo.length), nome.slice(indice + termo.length)];
}

function preencherTitulo(elemento, nome, termo) {
    const [antes, achado, depois] = partesRealcadas(nome, termo);
    if (!achado) { elemento.textContent = nome; return; }
    const realce = document.createElement("mark");
    realce.className = "realce";
    realce.textContent = achado;
    elemento.replaceChildren(antes, realce, depois);
}

export function criarItem(id, {tocar, abrirPasta, alternar, excluir, retirar, selecionarFaixa, temAncora, emSelecao}) {
    const li = document.createElement("li");
    li.className = "item";
    li.dataset.id = id;
    const marcar = document.createElement("button");
    marcar.type = "button";
    marcar.className = "item-marcar";
    marcar.setAttribute("role", "checkbox");
    marcar.setAttribute("aria-checked", "false");
    marcar.append(icone("check"));
    const miniatura = criarMiniatura();
    const info = document.createElement("div");
    info.className = "item-info";
    const titulo = document.createElement("p");
    titulo.className = "item-titulo";
    titulo.dir = "auto";
    const meta = document.createElement("p");
    meta.className = "item-meta";
    const origemIcone = document.createElement("span");
    origemIcone.className = "item-origem";
    const metaTexto = document.createElement("span");
    const quando = document.createElement("span");
    quando.className = "item-quando";
    meta.append(origemIcone, metaTexto, quando);
    const disponibilidade = document.createElement("p");
    disponibilidade.className = "item-disponibilidade";
    disponibilidade.hidden = true;
    info.append(titulo, meta, disponibilidade);

    const registro = {li, marcar, miniatura, titulo, meta, disponibilidade, origem: origemIcone, metaTexto, quando, tarefa: null, termo: null, nome: null};
    const botaoTocar = document.createElement("button");
    botaoTocar.type = "button";
    botaoTocar.className = "botao-tocar";
    botaoTocar.append(icone("tocar"));
    botaoTocar.addEventListener("click", () => tocar(registro.tarefa));
    registro.botaoTocar = botaoTocar;

    registro.menu = criarMenu({rotulo: "Ações do arquivo", itens: [
        {id: "pasta", rotulo: "Abrir pasta de downloads", icone: "pasta", aoEscolher: () => { abrirPasta(); }},
        {id: "selecionar", rotulo: "Selecionar", icone: "check", aoEscolher: () => { alternar(id); }},
        {id: "retirar", rotulo: "Retirar do grupo", aoEscolher: retirar},
        {id: "excluir", rotulo: "Excluir", icone: "lixeira", perigo: true, aoEscolher: () => { excluir([id]); }},
    ]});
    const acoes = document.createElement("div");
    acoes.className = "item-acoes";
    acoes.append(botaoTocar, registro.menu.botao);
    li.append(marcar, miniatura.caixa, info, acoes);

    marcar.addEventListener("click", evento => {
        if (evento.shiftKey && temAncora()) selecionarFaixa(id);
        else alternar(id);
    });
    // Ctrl/⌘+clique alterna, Shift+clique marca a faixa; com uma seleção em curso, o clique simples alterna.
    li.addEventListener("click", evento => {
        if (evento.target.closest("button, a, .menu")) return;
        if (evento.shiftKey && temAncora()) { evento.preventDefault(); selecionarFaixa(id); }
        else if (evento.ctrlKey || evento.metaKey || emSelecao()) alternar(id);
    });
    return registro;
}

export function atualizarItem(r, tarefa, termo) {
    r.tarefa = tarefa;
    const nome = tarefa.titulo || tarefa.nome_arquivo || tarefa.url;
    if (r.nome !== nome || r.termo !== termo) {
        r.nome = nome; r.termo = termo;
        preencherTitulo(r.titulo, nome, termo);
    }
    r.titulo.title = tarefa.nome_arquivo || nome;
    const playlist = tarefa.grupo_titulo ? ` · Playlist: ${tarefa.grupo_titulo}` : "";
    r.metaTexto.textContent = `${[descreverFormatoId(tarefa.formato_id, tarefa.formato_efetivo), rotuloTrecho(tarefa)].filter(Boolean).join(" · ")} · ${formatarBytes(tarefa.tamanho_bytes)}${playlist}`.replaceAll(" · ", "\u00a0· ").replace("Full HD", "Full\u00a0HD");
    const relativo = tarefa.finalizado_em ? formatarRelativo(tarefa.finalizado_em) : "";
    r.quando.textContent = relativo;
    if (tarefa.origem && r.origem.dataset.origem !== tarefa.origem) {
        r.origem.dataset.origem = tarefa.origem;
        r.origem.replaceChildren(criarIconeOrigem(tarefa.origem));
    }
    r.miniatura.atualizar(tarefa);
    const disponivel = tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;
    r.botaoTocar.disabled = !disponivel;
    r.disponibilidade.hidden = disponivel;
    r.disponibilidade.textContent = disponivel ? "" : "Arquivo indisponível · se você moveu a pasta, use Configurações › Procurar arquivos movidos";
    r.botaoTocar.setAttribute("aria-label", disponivel ? `Reproduzir ${nome}` : `${nome}: arquivo indisponível`);
    r.botaoTocar.title = disponivel ? "Reproduzir" : "Arquivo indisponível";
    r.menu.botao.setAttribute("aria-label", `Ações de ${nome}`);
    r.marcar.setAttribute("aria-label", `Selecionar ${nome}`);
}
