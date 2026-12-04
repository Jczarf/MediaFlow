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

/** "1 em andamento · 3 na fila · 2 com problema", com as playlists incluídas nas duas primeiras. */
export function resumirFila(totais) {
    const partes = [`${formatarContagem(totais.ativas)} em andamento`, `${formatarContagem(totais.pendentes)} na fila`];
    if (totais.problemas) partes.push(`${formatarContagem(totais.problemas)} com problema`);
    return partes.join(" · ");
}

/** Pergunta de remoção de um link que já falhou mais de uma vez; vazia quando não cabe. */
export function perguntaRemocao(tarefa) {
    return tarefa.estado === "falhou" && (tarefa.falhas ?? 0) >= FALHAS_PARA_PERGUNTAR
        ? `Este link já falhou ${formatarContagem(tarefa.falhas)} vezes. Remover da fila? Na próxima falha, ele sai sozinho.` : "";
}

/** Linha de estado do item: "870 MB de 1,2 GB · 18,4 MB/s · 0:26 restantes". */
export function detalharEstado(tarefa) {
    const p = tarefa.progresso;
    if (tarefa.estado === "baixando" && p) {
        const partes = [];
        if (Number.isFinite(p.bytes_transferidos)) {
            partes.push(Number.isFinite(p.bytes_totais)
                ? `${formatarBytes(p.bytes_transferidos)} de ${p.total_estimado ? "≈ " : ""}${formatarBytes(p.bytes_totais)}`
                : formatarBytes(p.bytes_transferidos));
        }
        if (Number.isFinite(p.velocidade_bytes_s)) partes.push(`${formatarBytes(p.velocidade_bytes_s)}/s`);
        if (Number.isFinite(p.eta_transferencia_s) && p.eta_transferencia_s < 100 * 3600) {
            partes.push(`${formatarRelogio(p.eta_transferencia_s)} restantes`);
        }
        return partes.join(" · ");
    }
    if (tarefa.estado === "concluido") return formatarBytes(tarefa.tamanho_bytes);
    if (tarefa.estado === "falhou") return tarefa.erro ?? "";
    return "";
}

// Aba em segundo plano mostra o andamento: "62% · MediaFlow".
export function tituloDocumento(ativa) {
    return ativa ? `${apresentarProgresso(ativa).texto} · MediaFlow` : "MediaFlow";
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
