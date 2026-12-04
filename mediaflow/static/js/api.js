// Acima do limite do servidor (45 s): cobre o caso de o próprio servidor não responder.
export const LIMITE_CONSULTA_MS = 60_000;

export async function requisitar(caminho, opcoes = {}) {
    let resposta;
    try {
        resposta = await fetch(caminho, opcoes);
    } catch (erro) {
        // Mensagens do fetch são técnicas e em inglês; traduzir a causa.
        if (erro?.name === "TimeoutError" || erro?.name === "AbortError") {
            throw new Error("A consulta demorou demais. Tente novamente.");
        }
        throw new Error("Não foi possível conectar ao MediaFlow. Verifique se ele está em execução.");
    }

    const tipoConteudo = resposta.headers.get("content-type") ?? "";

    const dados = tipoConteudo.includes("application/json")
        ? await resposta.json()
        : null;

    if (!resposta.ok) {
        // 409 da consulta traz {mensagem, origem}: o link é de outra origem suportada.
        const detalhe = dados?.detail;
        const mensagem = typeof detalhe === "string" ? detalhe
            : typeof detalhe?.mensagem === "string" ? detalhe.mensagem
            : `Erro HTTP: ${resposta.status}`;
        const erro = new Error(mensagem);
        erro.status = resposta.status;
        if (typeof detalhe?.origem === "string") erro.origem = detalhe.origem;
        throw erro;
    }

    // 204, ou 202 sem corpo: operação aceita sem conteúdo (ex.: abrir a pasta, encerrar).
    if (resposta.status === 204 || (resposta.status === 202 && dados === null)) {
        return null;
    }
    if (dados === null) {
        throw new Error("Resposta inválida do servidor.");
    }
    return dados;
}

export function obterInfo() {
    return requisitar("/api/info");
}

// Playlists longas: acima do limite do servidor para elas (120 s).
export const LIMITE_PLAYLIST_MS = 135_000;

export function obterOrigens() {
    return requisitar("/api/origens");
}

/** `sinal` permite abandonar a consulta quando a origem ou o endereço mudam. */
export function obterMetadados(url, {origem = null, modo = null, sinal = null, limiteMs = LIMITE_CONSULTA_MS} = {}) {
    const limite = AbortSignal.timeout(limiteMs);
    return requisitar("/api/media/info", {
        signal: sinal ? AbortSignal.any([limite, sinal]) : limite,
        method: "POST",
        headers: {
            "Content-Type": "application/json",
            "X-MediaFlow": "1"
        },
        body: JSON.stringify({ url, ...(origem ? {origem} : {}), ...(modo ? {modo} : {}) })
    });
}

export function enviar(caminho, corpo = {}) {
    return requisitar(caminho, {
        method: "POST",
        headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify(corpo),
    });
}

// Uma resposta perdida não confirma nem desfaz uma criação. A mesma carga
// retém a chave nesta aba até receber uma resposta definitiva.
function criarEnvio(caminho, confirmar) {
    const pendentes = new Map();
    return async dados => {
        const corpo = JSON.stringify(dados);
        let tentativa = pendentes.get(corpo);
        if (!tentativa) {
            if (pendentes.size >= 100) {
                throw new Error("Há muitas solicitações sem confirmação. Confira a fila antes de tentar novamente.");
            }
            tentativa = {chave: crypto.randomUUID(), enviando: null};
            pendentes.set(corpo, tentativa);
        }
        if (!tentativa.enviando) {
            tentativa.enviando = (async () => {
                try {
                    const resultado = await requisitar(caminho, {
                        method: "POST",
                        headers: {"Content-Type": "application/json", "X-MediaFlow": "1", "Idempotency-Key": tentativa.chave},
                        body: corpo,
                        signal: AbortSignal.timeout(60_000),
                    });
                    if (!confirmar(resultado)) throw new Error("Não foi possível confirmar a criação. Tente novamente.");
                    pendentes.delete(corpo);
                    return resultado;
                } catch (erro) {
                    // Rejeições explícitas antes da criação permitem uma nova tentativa.
                    if ([400, 401, 403, 404, 422].includes(erro.status)) pendentes.delete(corpo);
                    throw erro;
                } finally {
                    tentativa.enviando = null;
                }
            })();
        }
        return tentativa.enviando;
    };
}

export const criarPlaylist = criarEnvio("/api/playlists", r =>
    Number.isSafeInteger(r?.criadas) && Number.isSafeInteger(r?.ignoradas) && (r.criadas === 0 || typeof r.grupo?.id === "string"));
export const verificarExistentes = (ids, formato_id) => enviar("/api/playlists/existentes", {ids, formato_id});
export const obterGrupo = id => requisitar(`/api/grupos/${encodeURIComponent(id)}`);
export const cancelarGrupo = id => enviar(`/api/grupos/${encodeURIComponent(id)}/cancelar`);
export const repetirGrupo = id => enviar(`/api/grupos/${encodeURIComponent(id)}/repetir`);


export const criarDownload = criarEnvio("/api/downloads", r => typeof r?.id === "string");

export function listarDownloads() {
    return requisitar("/api/downloads");
}

/** A fila em seções. `abertas`: playlists cujos itens devem vir; `problemasApos`: esconde os encerrados até então. */
export function obterSecoesDaFila({fila = 20, problemas = 20, playlist = 50, abertas = [], problemasApos = null} = {}) {
    const parametros = new URLSearchParams({fila: String(fila), problemas: String(problemas), playlist: String(playlist)});
    for (const id of abertas) parametros.append("abertas", id);
    if (problemasApos) parametros.set("problemas_apos", problemasApos);
    return requisitar(`/api/fila/secoes?${parametros}`);
}

/** Limpa a seção "Com problema" até o instante dado; `keepalive` deixa o pedido seguir se a página fechar. */
export function removerProblemas(ate, {keepalive = false} = {}) {
    return requisitar("/api/fila/problemas/remover", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({ate}), keepalive,
    });
}

export function repetirProblemas() {
    return requisitar("/api/fila/problemas/repetir", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"}, body: "{}",
    });
}

export function obterBiblioteca({busca = "", pagina = 0, limite = 20, origem = "", tipo = "", ordem = "recentes"} = {}) {
    const parametros = new URLSearchParams({busca, pagina: String(pagina), limite: String(limite)});
    if (origem) parametros.set("origem", origem);
    if (tipo) parametros.set("tipo", tipo);
    if (ordem !== "recentes") parametros.set("ordem", ordem);
    return requisitar(`/api/biblioteca?${parametros}`, {signal: AbortSignal.timeout(15_000)});
}

/** Relatório de problema (texto), sem dados pessoais. */
export async function obterRelatorio() {
    let resposta;
    try {
        resposta = await fetch("/api/diagnostico");
    } catch {
        throw new Error("Não foi possível conectar ao MediaFlow. Verifique se ele está em execução.");
    }
    if (!resposta.ok) throw new Error(`Erro HTTP: ${resposta.status}`);
    return resposta.text();
}

export function obterMotor() {
    return requisitar("/api/motor");
}

export function obterDownload(id) {
    return requisitar(`/api/downloads/${encodeURIComponent(id)}`);
}

export function cancelarDownload(id) {
    return requisitar(`/api/downloads/${encodeURIComponent(id)}/cancelar`, {
        method: "POST",
        headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: "{}",
    });
}

export function repetirDownload(id) {
    return requisitar(`/api/downloads/${encodeURIComponent(id)}/repetir`, {
        method: "POST",
        headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: "{}",
    });
}

export function obterConfiguracoes() {
    return requisitar("/api/configuracoes");
}
export function salvarConfiguracoes(destino) {
    return requisitar("/api/configuracoes", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({destino}),
    });
}

/** Exclui da biblioteca (registro e arquivo). `keepalive` deixa o pedido seguir se a página fechar. */
export function excluirDaBiblioteca(ids, {keepalive = false} = {}) {
    return requisitar("/api/biblioteca/excluir", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({ids}), keepalive,
    });
}

/** Tira da fila tarefas sem sucesso. `keepalive` deixa o pedido seguir se a página fechar. */
export function removerDaFila(ids, {keepalive = false} = {}) {
    return requisitar("/api/downloads/remover", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({ids}), keepalive,
    });
}

export function obterAtividade(limite = 10) {
    return requisitar(`/api/atividade?${new URLSearchParams({limite: String(limite)})}`);
}

/** Encerra o programa (não só a página). O servidor responde antes de sair. */
export function encerrarMediaFlow() {
    return requisitar("/api/encerrar", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: "{}",
    });
}

export function abrirDestino() {
    return requisitar("/api/destino/abrir", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: "{}",
    });
}

/** Arquivo entregue inline (com Range) para o player do navegador. */
export function urlReproducao(id) {
    return `/api/downloads/${encodeURIComponent(id)}/arquivo?reproduzir=true`;
}
