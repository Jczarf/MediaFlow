// Central operacional: falhas, recuperações, avisos (yt-dlp, espaço) e dependências.
// O indicador vermelho aparece somente com notificações ainda não vistas.
import { obterAtividade } from "./api.js";
import { formatarRelativo, nomeDaMidia } from "./formatacao.js";
import { icone } from "./menu.js";
import { criarPainel } from "./paineis.js";

const CHAVE_LIDAS = "mediaflow.notificacoesLidas";
const MAXIMO_LIDAS = 300;
const TITULOS_AVISO = {
    ytdlp_desatualizado: "Atualização do yt-dlp disponível",
    ytdlp_versao_desconhecida: "Versão do yt-dlp desconhecida",
    espaco_baixo: "Espaço em disco baixo",
};

/** Monta as notificações a partir do estado do motor e da atividade recente. `consultar(url)`: tentar outra vez o que falhou. */
export function montarNotificacoes({problemas = [], avisos = [], atividade = [], versao = null, consultar = null}, agora = Date.now()) {
    const lista = [];
    if (versao) {
        lista.push({chave: `atualizacao:${versao.versao}`, tipo: "atualizacao", titulo: `MediaFlow ${versao.versao} disponível`,
                    detalhe: `Você usa a ${versao.atual}.`, acao: {rotulo: "Ver novidades", aoEscolher: versao.abrir}});
    }
    for (const texto of problemas) {
        lista.push({chave: `problema:${texto}`, tipo: "problema", titulo: "Dependência indisponível", detalhe: texto});
    }
    for (const aviso of avisos) {
        lista.push({chave: `aviso:${aviso.codigo}`, tipo: "aviso", titulo: TITULOS_AVISO[aviso.codigo] ?? "Aviso do motor",
                    detalhe: aviso.mensagem, comando: aviso.comando ?? null});
    }
    // Concluídos não são notificados: o arquivo já aparece na biblioteca.
    for (const tarefa of atividade) {
        if (tarefa.estado !== "falhou" && tarefa.estado !== "interrompido") continue;
        const nome = nomeDaMidia(tarefa).completo;
        lista.push({
            chave: `tarefa:${tarefa.id}:${tarefa.estado}`, tipo: tarefa.estado,
            titulo: tarefa.estado === "falhou" ? "Falha no download" : "Download interrompido",
            detalhe: tarefa.estado === "falhou" ? `${nome}: ${tarefa.erro}`
                : `${nome}. O MediaFlow foi encerrado durante o download; use “Tentar novamente” na fila.`,
            quando: tarefa.finalizado_em ? formatarRelativo(tarefa.finalizado_em, agora) : "",
            ...(consultar && tarefa.estado === "falhou" && tarefa.url ? {acao: {rotulo: "Consultar de novo", aoEscolher: () => consultar(tarefa.url)}} : {}),
        });
    }
    return lista;
}

function lerLidas() {
    try { return new Set(JSON.parse(globalThis.localStorage?.getItem(CHAVE_LIDAS) ?? "[]")); }
    catch { return new Set(); }
}

function gravarLidas(chaves) {
    try { globalThis.localStorage?.setItem(CHAVE_LIDAS, JSON.stringify([...chaves].slice(-MAXIMO_LIDAS))); }
    catch { /* sem armazenamento: o indicador volta a cada recarga */ }
}

export function inicializarNotificacoes({consultar = null} = {}) {
    const $ = id => document.getElementById(id);
    const lista = $("notificacoes-lista");
    const vazio = $("notificacoes-vazio");
    const indicador = $("notificacoes-indicador");
    const botao = $("abrir-notificacoes");
    let estadoMotor = {problemas: [], avisos: []};
    let atividade = [];
    let versao = null;
    let atuais = [];
    let novasNaAbertura = new Set();

    function renderizar() {
        atuais = montarNotificacoes({...estadoMotor, atividade, versao, consultar});
        const lidas = lerLidas();
        const naoLidas = atuais.filter(n => !lidas.has(n.chave));
        indicador.hidden = naoLidas.length === 0;
        botao.setAttribute("aria-label", naoLidas.length
            ? `Notificações, ${naoLidas.length} ${naoLidas.length === 1 ? "não lida" : "não lidas"}` : "Notificações");
        vazio.hidden = atuais.length > 0;
        lista.replaceChildren(...atuais.map(n => {
            const li = document.createElement("li");
            li.className = "notificacao";
            li.dataset.tipo = n.tipo;
            if (novasNaAbertura.has(n.chave)) li.dataset.nova = "";
            li.append(icone(n.tipo === "atualizacao" ? "baixar" : n.tipo === "aviso" ? "erro" : n.tipo === "problema" ? "config" : "erro"));
            const corpo = document.createElement("div");
            const titulo = document.createElement("p");
            titulo.className = "notificacao-titulo";
            titulo.textContent = n.titulo;
            const detalhe = document.createElement("p");
            detalhe.className = "notificacao-detalhe";
            detalhe.dir = "auto";
            detalhe.textContent = n.detalhe;
            corpo.append(titulo, detalhe);
            if (n.comando) {
                const code = document.createElement("code");
                code.translate = false;
                code.textContent = n.comando;
                corpo.append(code);
            }
            if (n.quando) {
                const quando = document.createElement("time");
                quando.textContent = n.quando;
                titulo.append(quando);
            }
            if (n.acao) {
                const botao = document.createElement("button");
                botao.type = "button";
                botao.className = "botao-texto";
                botao.textContent = n.acao.rotulo;
                botao.addEventListener("click", () => { $("notificacoes").hidePopover?.(); n.acao.aoEscolher(); });
                corpo.append(botao);
            }
            li.append(corpo);
            return li;
        }));
    }

    const painel = criarPainel(botao, $("notificacoes"), {
        aoAbrir: () => {
            // Destaca as novas desta abertura e marca todas como lidas.
            const lidas = lerLidas();
            novasNaAbertura = new Set(atuais.filter(n => !lidas.has(n.chave)).map(n => n.chave));
            gravarLidas(new Set([...lidas, ...atuais.map(n => n.chave)]));
            renderizar();
            carregarAtividade();
        },
        aoFechar: () => { novasNaAbertura = new Set(); },
    });

    async function carregarAtividade() {
        try {
            const dados = await obterAtividade(10);
            atividade = dados.itens;
            if (painel.aberto()) {
                // Aberto: o que chegar agora já está sendo visto.
                const lidas = lerLidas();
                const novas = montarNotificacoes({...estadoMotor, atividade, versao}).filter(n => !lidas.has(n.chave));
                novas.forEach(n => novasNaAbertura.add(n.chave));
                gravarLidas(new Set([...lidas, ...novas.map(n => n.chave)]));
            }
            renderizar();
        } catch { /* mantém a última lista; a fila mostra o erro de conexão */ }
    }

    carregarAtividade();
    return {
        atualizarMotor({problemas = [], avisos = []}) {
            const antes = JSON.stringify(estadoMotor);
            estadoMotor = {problemas, avisos};
            if (JSON.stringify(estadoMotor) !== antes) renderizar();
        },
        atualizarAtividade: carregarAtividade,
        atualizarVersao(nova) {
            versao = nova;
            renderizar();
        },
    };
}
