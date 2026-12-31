import { NOMES_ORIGEM } from "./origens.js";
import { formatarBytes, formatarContagem, formatarETA, formatarRelogio } from "./formatacao.js";

const estados = {
    pendente: "Aguardando", preparando: "Preparando", baixando: "Baixando",
    processando: "Processando", concluido: "Concluído", falhou: "Falhou",
    cancelando: "Cancelando", cancelado: "Cancelado", interrompido: "Interrompido",
};
// Reticências indicam estados ativos.
export const rotulosDaFila = {
    pendente: "Na fila", preparando: "Preparando…", baixando: "Baixando…",
    processando: "Processando…", concluido: "Concluído", falhou: "Falhou",
    cancelando: "Cancelando…", cancelado: "Cancelado", interrompido: "Interrompido",
};
const CANCELAVEIS = new Set(["pendente", "preparando", "baixando", "processando"]);
const REPETIVEIS = new Set(["falhou", "cancelado", "interrompido"]);
export const ATIVOS = new Set(["preparando", "baixando", "processando"]);
// A partir desta falha do mesmo link, a fila pergunta se ele deve sair.
const FALHAS_PARA_PERGUNTAR = 2;
const numero = new Intl.NumberFormat("pt-BR", {maximumFractionDigits: 1});

// Não arredonda valores abaixo de 100% para 100%.
function limitarPercentual(valor) {
    const limitado = Math.max(0, Math.min(100, valor));
    return limitado < 100 ? Math.min(Math.floor(limitado * 10) / 10, 99.9) : 100;
}

export function apresentarProgresso(tarefa) {
    const p = tarefa.progresso;
    const percentual = tarefa.estado === "baixando" && Number.isFinite(p?.percentual)
        ? limitarPercentual(p.percentual) : null;
    return {
        texto: percentual === null ? (estados[tarefa.estado] ?? "Estado desconhecido")
            : `${p.total_estimado ? "≈ " : ""}${numero.format(percentual)}%`,
        percentual: tarefa.estado === "concluido" ? 100 : percentual,
        velocidade: tarefa.estado === "baixando" && Number.isFinite(p?.velocidade_bytes_s)
            ? `${formatarBytes(p.velocidade_bytes_s)}/s` : "—",
        eta: tarefa.estado === "baixando" ? formatarETA(p?.eta_transferencia_s) : "—",
        cancelavel: CANCELAVEIS.has(tarefa.estado),
        repetivel: REPETIVEIS.has(tarefa.estado) && !tarefa.arquivado,
    };
}

/** "1 em andamento · 3 na fila · 2 não concluídos", com as playlists incluídas nas duas primeiras. */
export function resumirFila(totais) {
    const partes = [`${formatarContagem(totais.ativas)} em andamento`, `${formatarContagem(totais.pendentes)} na fila`];
    if (totais.problemas) partes.push(`${formatarContagem(totais.problemas)} ${totais.problemas === 1 ? "não concluído" : "não concluídos"}`);
    return partes.join(" · ");
}

/** Pergunta de remoção de um link que já falhou mais de uma vez; vazia quando não cabe. */
export function perguntaRemocao(tarefa) {
    return tarefa.estado === "falhou" && (tarefa.falhas ?? 0) >= FALHAS_PARA_PERGUNTAR
        ? `Este link já falhou ${formatarContagem(tarefa.falhas)} vezes. Remover da fila? Na próxima falha, ele sai sozinho.` : "";
}

/** Embaixo da barra: "43% · 0:26 restantes", a velocidade e "870 MB de 1,2 GB"; só o que a transferência informou. */
export function medirTransferencia(tarefa) {
    if (tarefa.estado === "concluido") return {andamento: "Salvo na biblioteca", velocidade: formatarBytes(tarefa.tamanho_bytes), recebido: ""};
    const p = tarefa.progresso;
    if (tarefa.estado !== "baixando" || !p) return {andamento: "", velocidade: "", recebido: ""};
    const {percentual} = apresentarProgresso(tarefa);
    const falta = Number.isFinite(p.eta_transferencia_s) && p.eta_transferencia_s < 100 * 3600 ? `${formatarRelogio(p.eta_transferencia_s)} restantes` : "";
    const recebido = Number.isFinite(p.bytes_transferidos) ? formatarBytes(p.bytes_transferidos) : "";
    return {
        andamento: [percentual === null ? "" : `${p.total_estimado ? "≈ " : ""}${Math.floor(percentual)}%`, falta].filter(Boolean).join(" · "),
        velocidade: Number.isFinite(p.velocidade_bytes_s) ? `${formatarBytes(p.velocidade_bytes_s)}/s` : "",
        recebido: recebido && Number.isFinite(p.bytes_totais) ? `${recebido} de ${p.total_estimado ? "≈ " : ""}${formatarBytes(p.bytes_totais)}` : recebido,
    };
}

/** Ao lado do estado: por que falhou ou quantas vezes já tentou. */
export function detalharEstado(tarefa) {
    if (tarefa.estado === "falhou") return tarefa.erro ?? "";
    if (tarefa.estado === "pendente" && tarefa.tentativas) {
        return tarefa.tentativas === 1 ? "1 tentativa sem resposta" : `${formatarContagem(tarefa.tentativas)} tentativas sem resposta`;
    }
    return "";
}

/**
 * Tudo o que está em andamento numa medida só: a média do que já chegou de cada download.
 * Sozinho, um download mostra a própria medida. Nula quando nada está em andamento.
 */
export function apresentarConjunto(tarefas) {
    const ativas = tarefas.filter(t => ANDAMENTO.has(t.estado));
    if (!ativas.length) return null;
    if (ativas.length === 1) {
        const [unica] = ativas;
        const {percentual, texto} = apresentarProgresso(unica);
        return {percentual, texto, completo: unica.estado === "processando"};
    }
    const medidas = ativas.map(t => t.estado === "processando" ? 100 : apresentarProgresso(t).percentual);
    const transferindo = ativas.some((t, i) => t.estado === "baixando" && medidas[i] !== null);
    const percentual = transferindo ? limitarPercentual(medidas.reduce((soma, m) => soma + (m ?? 0), 0) / ativas.length) : null;
    const [primeira] = ativas;
    return {
        percentual,
        texto: percentual !== null ? `${numero.format(Math.floor(percentual))}%`
            : ativas.every(t => t.estado === primeira.estado) ? estados[primeira.estado] : "Em andamento",
        completo: ativas.every(t => t.estado === "processando"),
    };
}

// Aba em segundo plano mostra o andamento: "62% · MediaFlow".
export function tituloDocumento(tarefas) {
    const conjunto = apresentarConjunto(tarefas);
    return conjunto ? `${conjunto.texto} · MediaFlow` : "MediaFlow";
}

/** "Sem resposta do YouTube. Nova tentativa às 14:32.": por que a fila de uma origem está esperando. */
export function descreverParada({origem, motivo, proxima_tentativa: proxima}, agora = Date.now()) {
    const nome = NOMES_ORIGEM[origem] ?? "site";
    const hora = new Date(proxima);
    const quando = hora.getTime() - agora < 60_000 ? "em instantes"
        : `às ${hora.toLocaleTimeString("pt-BR", {hour: "2-digit", minute: "2-digit"})}`;
    return `${{limite: `O ${nome} limitou a conexão`, recusa: `O ${nome} recusou o pedido`}[motivo] ?? `Sem resposta do ${nome}`}. Nova tentativa ${quando}.`;
}

export function rotuloAviso(avisos) {
    return avisos.some(a => a.codigo?.startsWith("ytdlp_"))
        ? "Motor ativo · atualize o yt-dlp" : "Motor ativo · ver Configurações";
}

export const ANDAMENTO = new Set(["preparando", "baixando", "processando", "cancelando"]);

/** "8 de 24 concluídos · 1 em andamento · 2 com falha · 13 aguardando": contagem de itens, não de bytes. */
export function resumirGrupo(grupo) {
    const c = grupo.contagem ?? {};
    const soma = estados => estados.reduce((total, e) => total + (c[e] ?? 0), 0);
    const partes = [`${formatarContagem(c.concluido ?? 0)} de ${formatarContagem(grupo.selecionados)} concluídos`];
    const andamento = soma([...ANDAMENTO]);
    const falhas = soma(["falhou", "interrompido"]);
    if (andamento) partes.push(`${formatarContagem(andamento)} em andamento`);
    if (falhas) partes.push(`${formatarContagem(falhas)} com falha`);
    if (c.cancelado) partes.push(`${formatarContagem(c.cancelado)} ${c.cancelado === 1 ? "cancelado" : "cancelados"}`);
    if (c.pendente) partes.push(`${formatarContagem(c.pendente)} aguardando`);
    return partes.join(" · ");
}

// Itens ainda exibíveis sob o cabeçalho do grupo; ativos ficam em outra seção.
export function itensRestantesGrupo(contagem, recebidos) {
    return ["pendente", ...REPETIVEIS].reduce((n, estado) => n + (contagem[estado] ?? 0), 0) - recebidos;
}
