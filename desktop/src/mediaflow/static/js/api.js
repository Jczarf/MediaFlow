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

    if (resposta.status === 204) return null;

    const tipoConteudo = resposta.headers.get("content-type") ?? "";

    let dados = null;
    if (tipoConteudo.includes("application/json")) {
        try { dados = await resposta.json(); }
        catch {
            if (resposta.ok) throw new Error("Resposta inválida do servidor. Tente novamente.");
        }
    }

    if (!resposta.ok) {
        // Alguns erros trazem {mensagem, …} no lugar do texto.
        const detalhe = dados?.detail;
        const mensagem = typeof detalhe === "string" ? detalhe
            : typeof detalhe?.mensagem === "string" ? detalhe.mensagem
            : `Erro HTTP: ${resposta.status}`;
        const erro = new Error(mensagem);
        erro.status = resposta.status;
        throw erro;
    }

    // 202 sem corpo: operação aceita sem conteúdo (ex.: abrir a pasta, encerrar).
    if (resposta.status === 202 && dados === null) {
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

/** Título e autor em cerca de um segundo; null quando a origem não oferece. */
export function obterPrevia(url, sinal) {
    return requisitar(`/api/media/previa?${new URLSearchParams({url})}`, {signal: sinal}).catch(() => null);
}

export function enviar(caminho, corpo = {}, {limiteMs = null} = {}) {
    return requisitar(caminho, {
        method: "POST",
        headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify(corpo),
        ...(limiteMs === null ? {} : {signal: AbortSignal.timeout(limiteMs)}),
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
export const cancelarGrupo = id => enviar(`/api/grupos/${encodeURIComponent(id)}/cancelar`);
export const repetirGrupo = id => enviar(`/api/grupos/${encodeURIComponent(id)}/repetir`);
export const removerGrupoDaFila = id => enviar(`/api/grupos/${encodeURIComponent(id)}/remover`);


export const criarDownload = criarEnvio("/api/downloads", r => typeof r?.id === "string");

/** A fila em seções. `abertas`: playlists cujos itens devem vir; `problemasApos`: esconde os encerrados até então. */
export function obterSecoesDaFila({fila = 20, problemas = 20, playlist = 50, abertas = [], problemasApos = null} = {}) {
    const parametros = new URLSearchParams({fila: String(fila), problemas: String(problemas), playlist: String(playlist)});
    for (const id of abertas) parametros.append("abertas", id);
    if (problemasApos) parametros.set("problemas_apos", problemasApos);
    return requisitar(`/api/fila/secoes?${parametros}`);
}

/** Limpa a seção "Não concluídos" até o instante dado; `keepalive` deixa o pedido seguir se a página fechar. */
export function removerProblemas(ate, {keepalive = false} = {}) {
    return requisitar("/api/fila/problemas/remover", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({ate}), keepalive,
    });
}

/** Dispensa a espera de quem ficou sem conexão. */
export function tentarAgora() {
    return requisitar("/api/fila/tentar-agora", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"}, body: "{}",
    });
}

export function repetirProblemas() {
    return requisitar("/api/fila/problemas/repetir", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"}, body: "{}",
    });
}

export function obterBiblioteca({busca = "", pagina = 0, limite = 20, origem = "", tipo = "", ordem = "recentes", grupo = "", foraGrupo = ""} = {}) {
    const parametros = new URLSearchParams({busca, pagina: String(pagina), limite: String(limite)});
    if (origem) parametros.set("origem", origem);
    if (tipo) parametros.set("tipo", tipo);
    if (ordem !== "recentes") parametros.set("ordem", ordem);
    if (grupo) parametros.set("grupo", grupo);
    if (foraGrupo) parametros.set("fora_grupo", foraGrupo);
    return requisitar(`/api/biblioteca?${parametros}`, {signal: AbortSignal.timeout(15_000)});
}

const GRUPOS_BIBLIOTECA = "/api/biblioteca/grupos";

export function obterGruposBiblioteca({busca = "", origem = "", tipo = "", ordem = "recentes", pagina = 0, limite = 24} = {}) {
    const parametros = new URLSearchParams({busca, origem, tipo, ordem, pagina, limite});
    return requisitar(`${GRUPOS_BIBLIOTECA}?${parametros}`, {signal: AbortSignal.timeout(15_000)});
}

export function criarColecaoBiblioteca(titulo, ids) {
    return enviar(GRUPOS_BIBLIOTECA, {titulo, ids}, {limiteMs: 15_000});
}

/** `itens`: {id, nome, artista}; sem nome, o arquivo volta ao da origem. */
export function editarNomes(itens) {
    return enviar("/api/biblioteca/nomes", {itens}, {limiteMs: 15_000});
}

export function alterarGrupoBiblioteca(grupo, acao, dados = {}) {
    return enviar(`${GRUPOS_BIBLIOTECA}/${encodeURIComponent(grupo)}/${acao}`, dados, {limiteMs: 15_000});
}

export function obterMembrosBiblioteca(grupo, apos) {
    const parametros = new URLSearchParams(apos ? {apos} : {});
    return requisitar(`${GRUPOS_BIBLIOTECA}/${encodeURIComponent(grupo)}/membros?${parametros}`,
        {signal: AbortSignal.timeout(15_000)});
}

export function obterComposicaoBiblioteca(grupo = null, sinal, origem = "") {
    const parametros = new URLSearchParams({...(grupo ? {grupo} : {}), ...(origem ? {origem} : {})});
    return requisitar(`/api/biblioteca/composicao?${parametros}`,
        {signal: sinal ? AbortSignal.any([sinal, AbortSignal.timeout(15_000)]) : AbortSignal.timeout(15_000)});
}

/** Áudios do escopo. Com `ordem` (e busca ou origem), segue o recorte e a ordem da listagem. */
export function obterReproducaoBiblioteca(grupo, apos, sinal, {busca = "", origem = "", ordem = "", tipo = ""} = {}) {
    const parametros = new URLSearchParams();
    if (grupo) parametros.set("grupo", grupo);
    if (tipo) parametros.set("tipo", tipo);
    if (apos) parametros.set("apos", apos);
    if (busca) parametros.set("busca", busca);
    if (origem) parametros.set("origem", origem);
    if (ordem) parametros.set("ordem", ordem);
    return requisitar(`/api/biblioteca/reproducao?${parametros}`,
        {signal: AbortSignal.any([AbortSignal.timeout(15_000), sinal])});
}

/** Prévia da recuperação de arquivos movidos para dentro da pasta de downloads. */
export function obterRecuperacao(sinal) {
    return requisitar("/api/biblioteca/recuperacao", {signal: AbortSignal.any([sinal, AbortSignal.timeout(120_000)])});
}

export function aplicarRecuperacao(destino, vinculos) {
    return enviar("/api/biblioteca/recuperacao", {destino, vinculos}, {limiteMs: 120_000});
}

/** Prévia da transferência dos arquivos da biblioteca para a pasta de downloads atual. */
export function obterTransferencia(sinal) {
    return requisitar("/api/biblioteca/transferencia", {signal: AbortSignal.any([sinal, AbortSignal.timeout(120_000)])});
}

export function iniciarTransferencia(destino, assinatura, removerOriginais) {
    return enviar("/api/biblioteca/transferencia", {destino, assinatura, remover_originais: removerOriginais}, {limiteMs: 120_000});
}

export function obterAndamentoTransferencia(sinal) {
    return requisitar("/api/biblioteca/transferencia/andamento", {signal: AbortSignal.any([sinal, AbortSignal.timeout(15_000)])});
}

export function cancelarTransferencia() {
    return enviar("/api/biblioteca/transferencia/cancelar", {}, {limiteMs: 15_000});
}

/** Backup da biblioteca: o documento e o total de registros, para salvar como arquivo. */
export async function baixarBackup() {
    let resposta;
    try {
        resposta = await fetch("/api/biblioteca/backup", {signal: AbortSignal.timeout(120_000)});
    } catch {
        throw new Error("Não foi possível conectar ao MediaFlow. Verifique se ele está em execução.");
    }
    if (!resposta.ok) {
        let detalhe = null;
        try { detalhe = (await resposta.json())?.detail; } catch { /* sem JSON */ }
        throw new Error(typeof detalhe === "string" ? detalhe : `Erro HTTP: ${resposta.status}`);
    }
    return {blob: await resposta.blob(), registros: Number(resposta.headers.get("X-MediaFlow-Registros") ?? 0)};
}

function enviarBackup(caminho, texto) {
    return requisitar(caminho, {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"}, body: texto,
        signal: AbortSignal.timeout(120_000),
    });
}

export function previaBackup(texto) {
    return enviarBackup("/api/biblioteca/backup/previa", texto);
}

export function restaurarBackup(texto, assinatura) {
    return enviarBackup(`/api/biblioteca/backup/restaurar?assinatura=${encodeURIComponent(assinatura)}`, texto);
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

/** O que já se tem deste endereço, na biblioteca ou na fila; vazio se não der para saber. */
export function obterDoLink(url, sinal) {
    return requisitar(`/api/biblioteca/do-link?${new URLSearchParams({url})}`, {signal: sinal}).catch(() => []);
}

/** Idiomas das legendas de um vídeo, português primeiro. */
export function obterLegendas(id) {
    return requisitar(`/api/downloads/${encodeURIComponent(id)}/legendas`);
}

export function urlLegenda(id, idioma) {
    return `/api/downloads/${encodeURIComponent(id)}/legendas/${encodeURIComponent(idioma)}`;
}

/** Volume de cada pedaço de um áudio, de 0 a 100. */
export function obterOnda(id) {
    return requisitar(`/api/downloads/${encodeURIComponent(id)}/onda`);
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
export function obterAbertura() {
    return requisitar("/api/janela");
}
export function salvarAbertura(janela) {
    return requisitar("/api/janela", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({janela}),
    });
}
export function salvarConfiguracoes(destino) {
    return requisitar("/api/configuracoes", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify({destino}),
    });
}

/** Exclui da biblioteca (registro e arquivo). `keepalive` deixa o pedido seguir se a página fechar. */
export function excluirDaBiblioteca(ids, {keepalive = false, grupo = null} = {}) {
    return requisitar("/api/biblioteca/excluir", {
        method: "POST", headers: {"Content-Type": "application/json", "X-MediaFlow": "1"},
        body: JSON.stringify(grupo ? {ids, grupo} : {ids}), keepalive,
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
