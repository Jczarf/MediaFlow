// Transferir para a pasta de downloads atual os arquivos já cadastrados: prévia, confirmação
// (apagar os originais só se marcado, com segunda confirmação), andamento e resultado.
import {
    cancelarTransferencia, iniciarTransferencia, obterAndamentoTransferencia, obterTransferencia,
} from "./api.js";
import { formatarBytes, formatarContagem } from "./formatacao.js";

const MOTIVOS = {
    ignorados: {mudou: "mudou desde a prévia", removido: "saiu da biblioteca", conflito: "já existe outro arquivo no destino"},
    originais_mantidos: {em_uso: "em uso por outro programa", mudou: "alterado depois da cópia", erro: "não pôde ser apagado"},
    residuais: {em_uso: "a cópia está em uso; apague-a depois", mudou: "a cópia foi alterada", anterior: "cópia anterior mantida",
        banco: "a biblioteca não pôde ser lida"},
};
const LISTAS = [
    ["ignorados", "Não transferidos"],
    ["originais_mantidos", "Originais mantidos"],
    ["residuais", "Cópias que sobraram no destino"],
];
const INTERVALO_MS = 400;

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

function arquivos(n) {
    return n === 1 ? "1 arquivo" : `${formatarContagem(n)} arquivos`;
}

function resumo(linhas) {
    const lista = elemento("dl", "confirmacao-lista");
    for (const [termo, valor] of linhas) lista.append(elemento("dt", "", termo), elemento("dd", "", valor));
    return lista;
}

function ocorrencias(andamento) {
    const blocos = [];
    for (const [chave, rotulo] of LISTAS) {
        const itens = andamento[chave] ?? [];
        if (!itens.length) continue;
        const secao = elemento("details", "recuperacao-grupo");
        const lista = elemento("ul", "recuperacao-lista");
        for (const item of itens) {
            const li = elemento("li");
            const titulo = elemento("strong", "", item.titulo || "Sem título");
            titulo.dir = "auto";
            li.append(titulo, elemento("span", "texto-auxiliar", MOTIVOS[chave][item.motivo] ?? item.motivo));
            if (item.caminho) {
                const caminho = elemento("code", "", item.caminho);
                caminho.translate = false;
                li.append(caminho);
            }
            lista.append(li);
        }
        secao.append(elemento("summary", "", `${rotulo} · ${formatarContagem(itens.length)}`), lista);
        blocos.push(secao);
    }
    return blocos;
}

/** Texto curto do resultado; os detalhes ficam nas listas recolhidas. */
function conclusao(a) {
    const partes = [`${arquivos(a.transferidos)} ${a.transferidos === 1 ? "transferido" : "transferidos"}.`];
    if (a.remover_originais) partes.push(`Originais apagados: ${formatarContagem(a.originais_removidos)}.`);
    else if (a.transferidos) partes.push("Os originais continuam na pasta anterior.");
    if (a.fase === "cancelada") partes.unshift("Transferência cancelada.");
    if (a.fase === "interrompida") partes.unshift(`Transferência interrompida: ${a.erro}`);
    if (a.fase !== "concluida" && a.total > a.feitos) partes.push("Os demais continuam onde estavam.");
    return partes.join(" ");
}

function abrirDialogo(aoConcluir) {
    return new Promise(resolver => {
        const dialogo = elemento("dialog", "painel-dialogo recuperacao transferencia");
        dialogo.setAttribute("aria-labelledby", "transferencia-titulo");
        const titulo = elemento("h2", "", "Transferir biblioteca");
        titulo.id = "transferencia-titulo";
        const status = elemento("p", "", "Conferindo a biblioteca…");
        status.setAttribute("role", "status");
        const corpo = elemento("div", "recuperacao-corpo");
        const acoes = elemento("p", "acoes-linha");
        const voltar = botao("Voltar");
        const cancelar = botao("Cancelar transferência");
        const confirmar = botao("Transferir", "botao");
        cancelar.hidden = confirmar.hidden = true;
        acoes.append(voltar, cancelar, confirmar);
        // Fora da área que rola: a opção de apagar e o aviso ficam sempre à vista.
        const opcoes = elemento("div", "transferencia-opcoes");
        dialogo.append(titulo, status, corpo, opcoes, acoes);
        const pedido = new AbortController();
        let espera = null;
        let alterou = false;
        const fechar = () => {
            pedido.abort();
            clearTimeout(espera);
            dialogo.close();
            dialogo.remove();
            if (alterou) aoConcluir();
            resolver();
        };
        voltar.addEventListener("click", fechar);
        dialogo.addEventListener("cancel", evento => { evento.preventDefault(); if (confirmar.ariaBusy !== "true") fechar(); });
        document.body.append(dialogo);
        dialogo.showModal();
        voltar.focus();

        function mostrarAndamento(a) {
            if (pedido.signal.aborted) return;
            opcoes.replaceChildren();
            if (a.fase === "transferindo") {
                confirmar.hidden = true;
                cancelar.hidden = false;
                voltar.textContent = "Fechar";
                const barra = corpo.querySelector("progress") ?? elemento("progress", "grupo-progresso");
                barra.max = Math.max(1, a.bytes_total);
                barra.value = Math.min(a.bytes_feitos, barra.max);
                barra.setAttribute("aria-label", "Andamento da transferência");
                const atual = a.atual ? elemento("p", "texto-auxiliar", a.atual) : null;
                if (atual) atual.dir = "auto";
                corpo.replaceChildren(barra, ...(atual ? [atual] : []),
                    elemento("p", "texto-auxiliar", "Pode fechar esta janela: a transferência continua e aparece aqui de novo."));
                status.textContent = `Transferindo: ${formatarContagem(a.feitos)} de ${arquivos(a.total)} · `
                    + `${formatarBytes(a.bytes_feitos)} de ${formatarBytes(a.bytes_total)}`;
                espera = setTimeout(acompanhar, INTERVALO_MS);
                return;
            }
            alterou = alterou || a.transferidos > 0;
            cancelar.hidden = confirmar.hidden = true;
            voltar.textContent = "Fechar";
            voltar.disabled = false;
            status.textContent = conclusao(a);
            corpo.replaceChildren(...ocorrencias(a));
            voltar.focus();
        }

        function acompanhar() {
            obterAndamentoTransferencia(pedido.signal).then(mostrarAndamento).catch(erro => {
                if (!pedido.signal.aborted) status.textContent = `Não foi possível acompanhar: ${erro.message}`;
            });
        }

        cancelar.addEventListener("click", async () => {
            cancelar.disabled = true;
            try { await cancelarTransferencia(); status.textContent = "Cancelando…"; }
            catch (erro) { status.textContent = `Não foi possível cancelar: ${erro.message}`; cancelar.disabled = false; }
        });

        let previa = null;
        let pedirConfirmacao = false;
        const remover = elemento("input");
        remover.type = "checkbox";
        remover.id = "transferencia-remover";
        const aviso = elemento("p", "texto-auxiliar");
        aviso.setAttribute("role", "alert");

        function rotular() {
            const n = previa.totais.transferivel;
            pedirConfirmacao = false;
            aviso.textContent = "";
            confirmar.textContent = remover.checked ? `Transferir e apagar originais (${formatarContagem(n)})` : `Transferir ${arquivos(n)}`;
        }
        remover.addEventListener("change", rotular);

        function mostrarPrevia(dados) {
            previa = dados;
            const pasta = elemento("code", "", dados.destino);
            pasta.translate = false;
            const t = dados.totais;
            status.replaceChildren(t.transferivel
                ? `${arquivos(t.transferivel)} podem vir para `
                : "Nenhum arquivo para transferir para ", pasta, ".");
            const espaco = dados.espaco_necessario === 0 ? "Sem cópia extra (mesmo disco)"
                : `${formatarBytes(dados.espaco_necessario)} necessários · ${formatarBytes(dados.espaco_livre)} livres`;
            const linhas = [
                ["Para transferir", `${formatarContagem(t.transferivel)} · ${formatarBytes(dados.bytes_transferir)}`],
                ["Já nesta pasta", formatarContagem(t.no_destino)],
                ["Em conflito", formatarContagem(t.conflito)],
                ["Indisponíveis", formatarContagem(t.indisponivel)],
            ];
            if (t.transferivel) linhas.push(["Espaço", espaco]);
            corpo.replaceChildren(resumo(linhas));
            const conflitos = dados.itens.filter(i => i.categoria === "conflito");
            if (conflitos.length) {
                const secao = elemento("details", "recuperacao-grupo");
                const lista = elemento("ul", "recuperacao-lista");
                for (const item of conflitos) {
                    const li = elemento("li");
                    const nome = elemento("strong", "", item.titulo || "Sem título");
                    nome.dir = "auto";
                    li.append(nome, elemento("span", "texto-auxiliar", item.motivo ?? ""));
                    lista.append(li);
                }
                secao.append(elemento("summary", "", `Em conflito · ${formatarContagem(t.conflito)}`), lista);
                corpo.append(secao, elemento("p", "texto-auxiliar", "Arquivos em conflito ficam onde estão; nada é sobrescrito."));
            }
            if (t.indisponivel) corpo.append(elemento("p", "texto-auxiliar", "Indisponíveis não são transferidos. Se você moveu pastas, use “Procurar arquivos movidos”."));
            if (!t.transferivel) return;
            if (!dados.espaco_suficiente) {
                corpo.append(elemento("p", "texto-auxiliar", "Não há espaço livre suficiente nesta pasta. Libere espaço e confira de novo."));
                return;
            }
            const opcao = elemento("label", "linha-config");
            opcao.append(remover, elemento("span", "", " Apagar cada original depois de conferir a cópia"));
            corpo.append(elemento("p", "texto-auxiliar",
                "Títulos, grupos e histórico não mudam. Só arquivos da biblioteca que estão disponíveis são transferidos."));
            opcoes.replaceChildren(opcao, aviso);
            confirmar.hidden = false;
            rotular();
            confirmar.focus();
        }

        confirmar.addEventListener("click", async () => {
            if (!previa || confirmar.ariaBusy === "true") return;
            if (remover.checked && !pedirConfirmacao) {
                pedirConfirmacao = true;
                aviso.textContent = `Os ${formatarContagem(previa.totais.transferivel)} originais na pasta anterior serão apagados, um a um, depois que cada cópia for conferida e passar a valer. Confirme para continuar.`;
                confirmar.textContent = "Confirmar e apagar originais";
                confirmar.focus();
                return;
            }
            confirmar.ariaBusy = "true";
            confirmar.disabled = voltar.disabled = remover.disabled = true;
            try {
                const andamento = await iniciarTransferencia(previa.destino, previa.assinatura, remover.checked);
                confirmar.ariaBusy = "false";
                confirmar.disabled = voltar.disabled = false;
                mostrarAndamento(andamento);
            } catch (erro) {
                confirmar.ariaBusy = "false";
                confirmar.disabled = voltar.disabled = remover.disabled = false;
                rotular();
                aviso.textContent = `Não foi possível começar: ${erro.message}`;
            }
        });

        // Uma transferência em andamento (iniciada antes de fechar a janela) aparece direto.
        obterAndamentoTransferencia(pedido.signal).then(a => {
            if (a.fase === "transferindo") { mostrarAndamento(a); return null; }
            return obterTransferencia(pedido.signal).then(dados => { if (!pedido.signal.aborted) mostrarPrevia(dados); });
        }).catch(erro => {
            if (!pedido.signal.aborted) status.textContent = `Não foi possível conferir: ${erro.message}`;
        });
    });
}

export function inicializarTransferencia({aoConcluir = () => {}} = {}) {
    const abrir = document.getElementById("transferir-biblioteca");
    let aberto = false;
    abrir.addEventListener("click", async () => {
        if (aberto) return;
        aberto = true;
        try { await abrirDialogo(aoConcluir); } finally { aberto = false; abrir.focus({preventScroll: true}); }
    });
}
