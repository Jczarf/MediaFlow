// Recuperar arquivos movidos para dentro da pasta de downloads: prévia por categoria e
// confirmação só dos vínculos inequívocos. Nada é movido, copiado ou apagado.
import { aplicarRecuperacao, obterRecuperacao } from "./api.js";
import { formatarContagem } from "./formatacao.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";

const GRUPOS = [
    ["recuperavel", "Podem voltar à biblioteca"],
    ["ambiguo", "Mais de uma cópia encontrada"],
    ["conflito", "Em conflito com outro registro"],
    ["invalido", "Encontrados, mas diferentes do registrado"],
    ["ausente", "Não encontrados"],
];
const MOTIVOS_IGNORADOS = {
    mudou: "mudou desde a busca", ja_disponivel: "já estava disponível", inexistente: "não está mais na biblioteca",
    ambiguo: "agora há mais de uma cópia", conflito: "outro registro aponta para ele", invalido: "o arquivo mudou",
    ausente: "o arquivo não está mais lá",
};

function elemento(tag, classe, texto) {
    const novo = document.createElement(tag);
    if (classe) novo.className = classe;
    if (texto !== undefined) novo.textContent = texto;
    return novo;
}

function botao(rotulo, classe = "botao-secundario") {
    const b = elemento("button", classe, rotulo);
    b.type = "button";
    return b;
}

function listar(itens, comCaminho) {
    const lista = elemento("ul", "recuperacao-lista");
    for (const item of itens) {
        const li = elemento("li");
        const titulo = elemento("strong", "", item.titulo || "Sem título");
        titulo.dir = "auto";
        li.append(titulo);
        const detalhe = comCaminho ? item.caminho : item.motivo;
        if (detalhe) {
            const linha = elemento("span", "texto-auxiliar", detalhe);
            if (comCaminho) linha.translate = false;
            li.append(linha);
        }
        lista.append(li);
    }
    return lista;
}

/** Monta o diálogo; devolve uma promessa resolvida quando ele fecha. */
function abrirDialogo(aoConcluir) {
    return new Promise(resolver => {
        const dialogo = elemento("dialog", "painel-dialogo recuperacao");
        dialogo.setAttribute("aria-labelledby", "recuperacao-titulo");
        const titulo = elemento("h2", "", "Recuperar arquivos movidos");
        titulo.id = "recuperacao-titulo";
        const status = elemento("p", "", "Procurando na pasta de downloads…");
        status.setAttribute("role", "status");
        const corpo = elemento("div", "recuperacao-corpo");
        const acoes = elemento("p", "acoes-linha");
        const voltar = botao("Voltar");
        const confirmar = botao("Restaurar vínculos", "botao");
        confirmar.hidden = true;
        acoes.append(voltar, confirmar);
        dialogo.append(titulo, status, corpo, acoes);
        const pedido = new AbortController();
        const fechar = () => { pedido.abort(); dialogo.close(); dialogo.remove(); resolver(); };
        voltar.addEventListener("click", fechar);
        dialogo.addEventListener("cancel", evento => { evento.preventDefault(); if (confirmar.ariaBusy !== "true") fechar(); });
        document.body.append(dialogo);
        dialogo.showModal();
        voltar.focus();

        let previa = null;
        obterRecuperacao(pedido.signal).then(dados => {
            if (pedido.signal.aborted) return;
            previa = dados;
            const pendentes = Object.values(dados.totais).reduce((a, b) => a + b, 0);
            const pasta = elemento("code", "", dados.destino);
            pasta.translate = false;
            status.replaceChildren(pendentes
                ? `${formatarContagem(pendentes)} arquivo(s) indisponível(is). Busca feita em `
                : "Nenhum arquivo indisponível na biblioteca. Busca feita em ", pasta, ".");
            for (const [categoria, rotulo] of GRUPOS) {
                const itens = dados.itens.filter(i => i.categoria === categoria);
                if (!dados.totais[categoria]) continue;
                const secao = elemento("details", "recuperacao-grupo");
                secao.open = categoria === "recuperavel";
                secao.append(elemento("summary", "", `${rotulo} · ${formatarContagem(dados.totais[categoria])}`),
                    listar(itens, categoria === "recuperavel"));
                corpo.append(secao);
            }
            if (dados.truncado) corpo.append(elemento("p", "texto-auxiliar", "A lista foi resumida. Depois de restaurar, procure de novo para ver o restante."));
            corpo.append(elemento("p", "texto-auxiliar",
                "Só voltam os arquivos encontrados na pasta da própria tarefa, com o nome e o tamanho registrados. Arquivos renomeados ou soltos não são ligados. Nada é movido, copiado ou apagado."));
            const recuperaveis = dados.itens.filter(i => i.categoria === "recuperavel");
            confirmar.hidden = !recuperaveis.length;
            confirmar.textContent = recuperaveis.length === 1 ? "Restaurar 1 vínculo" : `Restaurar ${formatarContagem(recuperaveis.length)} vínculos`;
            if (recuperaveis.length) confirmar.focus();
        }).catch(erro => {
            if (pedido.signal.aborted) return;
            status.textContent = `Não foi possível procurar: ${erro.message}`;
        });

        confirmar.addEventListener("click", async () => {
            if (!previa || confirmar.ariaBusy === "true") return;
            confirmar.ariaBusy = "true";
            confirmar.disabled = voltar.disabled = true;
            const vinculos = previa.itens.filter(i => i.categoria === "recuperavel").map(i => ({id: i.id, caminho: i.caminho}));
            try {
                const resultado = await aplicarRecuperacao(previa.destino, vinculos);
                const nomes = new Map(previa.itens.map(i => [i.id, i.titulo || "Sem título"]));
                const ignorados = resultado.ignorados.map(i => `${nomes.get(i.id) ?? i.id}: ${MOTIVOS_IGNORADOS[i.motivo] ?? i.motivo}`);
                mostrarMensagem({
                    tipo: ignorados.length ? "aviso" : "ok",
                    titulo: resultado.vinculados === 1 ? "1 vínculo restaurado" : `${formatarContagem(resultado.vinculados)} vínculos restaurados`,
                    texto: ignorados.length ? `Não restaurados (${formatarContagem(ignorados.length)}): ${ignorados.slice(0, 5).join("; ")}${ignorados.length > 5 ? "…" : ""}. Procure de novo para conferir.`
                        : "Os arquivos voltaram a abrir pela biblioteca.",
                });
                aoConcluir();
                fechar();
            } catch (erro) {
                mostrarErro("Não foi possível restaurar os vínculos", erro);
                confirmar.ariaBusy = "false";
                voltar.disabled = false;
                confirmar.disabled = false;
            }
        });
    });
}

export function inicializarRecuperacao({aoConcluir = () => {}} = {}) {
    const abrir = document.getElementById("procurar-movidos");
    let aberto = false;
    abrir.addEventListener("click", async () => {
        if (aberto) return;
        aberto = true;
        try { await abrirDialogo(aoConcluir); } finally { aberto = false; abrir.focus({preventScroll: true}); }
    });
}
