import { criarIconeOrigem, NOMES_ORIGEM } from "./origens.js";
import { descreverFormatoId, ehAudio, formatarBytes, formatarRelogio, nomeDaMidia } from "./formatacao.js";
import { criarMiniatura } from "./miniatura.js";
import { criarMenu, icone } from "./menu.js";
import { ondeParou } from "./retomada.js";
import { rotuloTrecho } from "./trecho.js";

const semAcento = texto => texto.normalize("NFKD").replace(/\p{M}/gu, "").toLowerCase();

/** O nome em pedaços `[texto, achado]`. Como na busca, acento, caixa e ordem das palavras não contam. */
export function partesRealcadas(nome, termo) {
    // Cada letra da versão sem acento lembra de onde veio no nome.
    let chave = "";
    const lugares = [];
    let lugar = 0;
    for (const letra of nome) {
        const simples = semAcento(letra);
        chave += simples;
        for (let i = 0; i < simples.length; i += 1) lugares.push(lugar);
        lugar += letra.length;
    }
    lugares.push(nome.length);
    const frase = semAcento(termo ?? "").trim();
    const palavras = chave.includes(frase) ? [frase] : frase.split(/\s+/);
    const trechos = palavras.filter(Boolean).map(palavra => {
        // De preferência no começo de uma palavra: "ar" marca Ária, e não o meio de Mariana.
        const noComeco = ` ${chave}`.indexOf(` ${palavra}`);
        const inicio = noComeco >= 0 ? noComeco : chave.indexOf(palavra);
        return inicio < 0 ? null : [lugares[inicio], lugares[inicio + palavra.length]];
    }).filter(Boolean).sort((a, b) => a[0] - b[0]);
    const partes = [];
    let ate = 0;
    for (const [inicio, fim] of trechos) {
        if (fim <= ate) continue;
        if (inicio > ate) partes.push([nome.slice(ate, inicio), false]);
        partes.push([nome.slice(Math.max(ate, inicio), fim), true]);
        ate = fim;
    }
    if (ate < nome.length) partes.push([nome.slice(ate), false]);
    return partes;
}

/** Título com o que foi buscado em destaque, sem HTML vindo de fora. */
function preencherTitulo(elemento, nome, termo) {
    elemento.replaceChildren(...partesRealcadas(nome, termo).map(([texto, achado]) => {
        if (!achado) return texto;
        const realce = document.createElement("mark");
        realce.className = "realce";
        realce.textContent = texto;
        return realce;
    }));
}

export function criarItem(id, {tocar, pausar, emReproducao, detalhar, editar, abrirPasta, alternar, excluir, retirar, colecionar, selecionarFaixa, temAncora, emSelecao}) {
    const li = document.createElement("li");
    li.className = "item";
    li.dataset.id = id;
    const marcar = document.createElement("button");
    marcar.type = "button";
    marcar.className = "item-marcar";
    marcar.setAttribute("role", "checkbox");
    marcar.setAttribute("aria-checked", "false");
    marcar.append(icone("check"));
    // O nome fica dentro da capa: o que há por trás dele é o tom da própria imagem.
    const miniatura = criarMiniatura({aoTom: tom => {
        if (tom) li.style.setProperty("--tom", tom); else li.style.removeProperty("--tom");
    }});
    const info = document.createElement("div");
    info.className = "item-info";
    const titulo = document.createElement("p");
    titulo.className = "item-titulo";
    titulo.dir = "auto";
    const meta = document.createElement("p");
    meta.className = "item-meta";
    const origemIcone = document.createElement("span");
    origemIcone.className = "item-origem";
    const parte = classe => {
        const el = document.createElement("span");
        el.className = classe;
        return el;
    };
    // Embaixo do nome: de quem é e, conforme a vista, o tempo (peça) ou o formato e o tamanho (linha).
    const autoria = parte("item-autoria");
    autoria.dir = "auto";
    const tempo = parte("item-tempo");
    const dados = parte("item-dados");
    meta.append(origemIcone, autoria, tempo, dados);
    const qualidade = parte("item-qualidade");
    // Só nas linhas: a posição na lista, à esquerda, e o tempo, à direita.
    const numero = parte("item-numero");
    numero.setAttribute("aria-hidden", "true");
    const duracao = parte("item-duracao");
    const disponibilidade = document.createElement("p");
    disponibilidade.className = "item-disponibilidade";
    disponibilidade.hidden = true;
    disponibilidade.textContent = "Indisponível";
    miniatura.caixa.append(disponibilidade);
    info.append(titulo, meta, qualidade);

    // Só nas músicas: o desenho do som, com a parte já tocada mais forte.
    const onda = document.createElement("div");
    onda.className = "onda item-onda";
    onda.hidden = true;

    const registro = {li, onda, marcar, miniatura, titulo, meta, disponibilidade, origem: origemIcone, autoria, tempo, dados, qualidade, numero, duracao, tarefa: null, termo: null, nome: null};
    const botaoTocar = document.createElement("button");
    botaoTocar.type = "button";
    botaoTocar.className = "botao-tocar";
    botaoTocar.append(icone("tocar"));
    botaoTocar.addEventListener("click", evento => {
        if (evento.shiftKey && temAncora()) selecionarFaixa(id);
        else if (evento.ctrlKey || evento.metaKey) alternar(id);
        else if (emReproducao(id)) pausar();
        else tocar(registro.tarefa);
    });
    registro.botaoTocar = botaoTocar;

    registro.menu = criarMenu({rotulo: "Ações do arquivo", itens: [
        {id: "tocar", rotulo: "Reproduzir", icone: "tocar", aoEscolher: () => { botaoTocar.click(); }},
        {id: "inicio", rotulo: "Reproduzir do início", icone: "repetir", aoEscolher: () => { tocar(registro.tarefa, {instante: 0}); }},
        {id: "colecao", rotulo: "Pôr em coleção", icone: "colecao", aoEscolher: colecionar},
        {id: "editar", rotulo: "Editar nome e artista", icone: "renomear", aoEscolher: () => { editar(id); }},
        {id: "pasta", rotulo: "Abrir pasta de downloads", icone: "pasta", aoEscolher: () => { abrirPasta(); }},
        {id: "selecionar", rotulo: "Selecionar", icone: "check", aoEscolher: () => { alternar(id); }},
        {id: "retirar", rotulo: "Retirar da coleção", icone: "separar", aoEscolher: retirar},
        {id: "excluir", rotulo: "Excluir", icone: "lixeira", perigo: true, aoEscolher: () => { excluir([id]); }},
    ]});
    registro.menu.ligarBotaoDireito(li);
    const acoes = document.createElement("div");
    acoes.className = "item-acoes";
    acoes.append(botaoTocar, registro.menu.botao);
    const barras = document.createElement("span");
    barras.className = "barras";
    barras.setAttribute("aria-hidden", "true");
    barras.append(...[0, 1, 2, 3].map(() => document.createElement("i")));
    botaoTocar.append(barras);
    li.append(marcar, numero, miniatura.caixa, info, onda, duracao, acoes);

    marcar.addEventListener("click", evento => {
        if (evento.shiftKey && temAncora()) selecionarFaixa(id);
        else alternar(id);
    });
    // Ctrl/⌘+clique alterna, Shift+clique marca a faixa; com uma seleção em curso, o clique simples alterna.
    li.addEventListener("click", evento => {
        if (evento.target.closest("button, a, .menu")) return;
        if (evento.shiftKey && temAncora()) { evento.preventDefault(); selecionarFaixa(id); }
        else if (evento.ctrlKey || evento.metaKey || emSelecao()) alternar(id);
        else detalhar(registro.tarefa);
    });
    // Um clique mostra os detalhes; dois abrem, como em qualquer pasta.
    li.addEventListener("dblclick", evento => {
        if (!evento.target.closest("button, a, .menu") && !emSelecao() && !botaoTocar.disabled) tocar(registro.tarefa);
    });
    li.tabIndex = 0;
    li.addEventListener("keydown", evento => {
        if (evento.target !== li) return;
        if (evento.key === "Enter" && !botaoTocar.disabled) { evento.preventDefault(); tocar(registro.tarefa); }
        else if (evento.key === " ") { evento.preventDefault(); evento.stopPropagation(); detalhar(registro.tarefa); }
    });
    return registro;
}

/** A linha no pé da capa: até onde o vídeo foi visto. No player, ela anda junto com ele. */
export function marcarProgresso(r, noPlayer) {
    const ponto = r.botaoTocar.disabled || noPlayer ? null : ondeParou(r.li.dataset.id);
    const aVivo = noPlayer && r.li.dataset.tipo === "video";
    r.li.toggleAttribute("data-visto", aVivo || ponto !== null);
    if (ponto) r.li.style.setProperty("--visto", `${(ponto.parte * 100).toFixed(1)}%`);
    else r.li.style.removeProperty("--visto");
    r.menu.mostrar("inicio", ponto !== null || aVivo);
    return ponto;
}

export function atualizarItem(r, tarefa, termo) {
    r.tarefa = tarefa;
    const {principal, secundario, completo: nome} = nomeDaMidia(tarefa);
    const partes = `${principal}\n${secundario}`;
    if (r.nome !== partes || r.termo !== termo) {
        r.nome = partes; r.termo = termo;
        preencherTitulo(r.titulo, principal, termo);
        // Sem autor no nome, a linha diz de onde veio, como na mesa.
        preencherTitulo(r.autoria, secundario || NOMES_ORIGEM[tarefa.origem] || "", secundario ? termo : "");
    }
    r.li.title = tarefa.nome_arquivo || nome;
    const audio = ehAudio(tarefa.formato_id);
    r.li.dataset.tipo = audio ? "audio" : "video";
    const tempo = formatarRelogio(tarefa.trecho_fim != null ? tarefa.trecho_fim - (tarefa.trecho_inicio ?? 0) : tarefa.duracao);
    r.tempo.textContent = tempo ?? "";
    const formato = descreverFormatoId(tarefa.formato_id, tarefa.formato_efetivo).replace(/ \(.*?\)/, "");
    r.duracao.textContent = tempo ?? "";
    r.dados.textContent = [formato.replace(" · ", " "), rotuloTrecho(tarefa), tarefa.tamanho_bytes ? formatarBytes(tarefa.tamanho_bytes) : ""].filter(Boolean).join(" · ");
    r.qualidade.textContent = audio ? "" : /\d+p/.exec(formato)?.[0] ?? "";
    if (tarefa.origem && r.origem.dataset.origem !== tarefa.origem) {
        r.origem.dataset.origem = tarefa.origem;
        r.origem.replaceChildren(criarIconeOrigem(tarefa.origem));
    }
    r.miniatura.atualizar(tarefa);
    // De um trecho, o tempo é o do trecho, e não o do vídeo inteiro.
    r.miniatura.selo.textContent = tempo ?? "";
    r.miniatura.selo.hidden = !tempo;
    const disponivel = tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;
    r.menu.mostrar("tocar", disponivel);
    r.botaoTocar.disabled = !disponivel;
    r.disponibilidade.hidden = disponivel;
    r.botaoTocar.setAttribute("aria-label", disponivel ? `Reproduzir ${nome}` : `${nome}: arquivo indisponível`);
    r.botaoTocar.title = disponivel ? "Reproduzir" : "Arquivo indisponível";
    r.nomeFalado = nome;
    r.menu.botao.setAttribute("aria-label", `Ações de ${nome}`);
    r.marcar.setAttribute("aria-label", `Selecionar ${nome}`);
}
