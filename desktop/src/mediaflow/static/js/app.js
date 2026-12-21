// Composição da interface: módulos, painéis do cabeçalho e atalhos de teclado.
import { obterInfo } from "./api.js";
import { inicializarInfo } from "./info.js";
import { inicializarMedia } from "./media.js";
import { inicializarDownloads } from "./downloads.js";
import { inicializarBiblioteca } from "./biblioteca.js";
import { inicializarNotificacoes } from "./notificacoes.js";
import { aplicarTema, lerTema, inicializarConfiguracoes } from "./configuracoes.js";
import { inicializarPlayer } from "./player.js";
import { criarPainel } from "./paineis.js";
import { inicializarApresentacao } from "./apresentacao.js";
import { inicializarAtualizacao } from "./atualizacao.js";
import { inicializarAvisos } from "./avisos.js";
import { inicializarRecuperacao } from "./recuperacao.js";
import { inicializarTransferencia } from "./transferencia.js";
import { inicializarBackup } from "./backup.js";
import { inicializarMensagens, mostrarErro } from "./mensagens.js";

/** Assinatura da fila: muda quando uma tarefa termina, começa ou sai da fila. */
function assinaturaFila(resposta) {
    return JSON.stringify([resposta.totais, resposta.andamento.map(t => [t.id, t.estado]),
        resposta.grupos.map(g => [g.id, g.contagem])]);
}

function inicializarAjuda() {
    const versoes = document.getElementById("ajuda-versoes");
    return criarPainel(document.getElementById("abrir-ajuda"), document.getElementById("ajuda"), {
        aoAbrir: async () => {
            try {
                const info = await obterInfo();
                versoes.textContent = `MediaFlow ${info.versao}`;
            } catch { versoes.textContent = "Indisponível"; }
        },
    });
}

/** Atalhos globais, ignorados enquanto se digita em um campo. */
function inicializarAtalhos(ajuda) {
    addEventListener("keydown", evento => {
        if (document.querySelector("dialog[open]")) return;
        const alvo = evento.target;
        const digitando = alvo instanceof HTMLElement &&
            (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
        const campo = document.getElementById("url-media");
        if ((evento.ctrlKey || evento.metaKey) && evento.key.toLowerCase() === "k") {
            evento.preventDefault();
            campo.focus();
            campo.select();
            return;
        }
        if (digitando || evento.ctrlKey || evento.metaKey || evento.altKey) return;
        if (evento.key === "/") {
            evento.preventDefault();
            campo.focus();
            campo.select();
        } else if (evento.key === "?") {
            evento.preventDefault();
            ajuda.abrir();
        }
    });
}

function digitando(alvo) {
    return alvo instanceof HTMLElement && (alvo.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(alvo.tagName));
}

const pareceLink = texto => /^https?:\/\/\S+$/i.test(texto.trim());

/**
 * Colar (Ctrl+V) fora de um campo ou soltar um link na janela: o link vai para a
 * consulta e é consultado. A origem escolhida não muda sozinha; um link de outra
 * origem mostra o aviso de sempre, com a ação de trocar.
 */
function inicializarColarEArrastar() {
    const campo = document.getElementById("url-media");
    const formulario = document.getElementById("form-media");
    const soltar = document.getElementById("soltar-link");
    const bloqueado = () => document.querySelector("dialog[open], .dialogo-apresentacao[open]");
    function consultarLink(texto) {
        const endereco = texto.trim();
        if (endereco.length > campo.maxLength) {
            mostrarErro("Endereço muito longo", new Error(`O link deve ter no máximo ${campo.maxLength} caracteres.`));
            return;
        }
        campo.value = endereco;
        campo.dispatchEvent(new Event("input", {bubbles: true}));
        campo.focus();
        formulario.requestSubmit();
    }
    document.addEventListener("paste", evento => {
        if (bloqueado()) return;
        const texto = evento.clipboardData?.getData("text") ?? "";
        if (evento.target === campo) {
            if (campo.value.length - (campo.selectionEnd - campo.selectionStart) + texto.trim().length > campo.maxLength) {
                evento.preventDefault();
                mostrarErro("Endereço muito longo", new Error(`O link deve ter no máximo ${campo.maxLength} caracteres.`));
            }
            return;
        }
        if (digitando(evento.target)) return;
        if (!pareceLink(texto)) return;
        evento.preventDefault();
        consultarLink(texto);
    });
    // Só arrastos com link (de outra aba, da barra de endereço) mostram a área de soltar.
    const temLink = evento => [...(evento.dataTransfer?.types ?? [])].includes("text/uri-list");
    let profundidade = 0;
    const esconder = () => { profundidade = 0; delete soltar.dataset.ativo; };
    addEventListener("dragenter", evento => {
        if (!temLink(evento) || bloqueado()) return;
        profundidade += 1;
        soltar.dataset.ativo = "";
    });
    addEventListener("dragover", evento => {
        if (!temLink(evento)) return;
        evento.preventDefault();
        evento.dataTransfer.dropEffect = "copy";
    });
    addEventListener("dragleave", () => { if (--profundidade <= 0) esconder(); });
    addEventListener("drop", evento => {
        const ativo = "ativo" in soltar.dataset;
        esconder();
        if (!ativo || !temLink(evento)) return;
        evento.preventDefault();
        const linhas = evento.dataTransfer.getData("text/uri-list").split(/\r?\n/);
        const link = linhas.find(l => l && !l.startsWith("#")) || evento.dataTransfer.getData("text/plain");
        if (pareceLink(link)) consultarLink(link);
    });
}

function inicializarInterface() {
    inicializarMensagens();
    inicializarAvisos();
    inicializarColarEArrastar();
    inicializarConfiguracoes();
    inicializarInfo();
    const player = inicializarPlayer();
    const notificacoes = inicializarNotificacoes();
    const biblioteca = inicializarBiblioteca(player);
    inicializarRecuperacao({aoConcluir: () => biblioteca.atualizar()});
    inicializarTransferencia({aoConcluir: () => biblioteca.atualizar()});
    inicializarBackup({aoConcluir: () => biblioteca.atualizar()});
    inicializarAtalhos(inicializarAjuda());
    let fila;
    let assinatura = "";
    const media = inicializarMedia({
        motorPronto: () => fila?.pronto() ?? false,
        aoAdicionar: () => fila?.atualizar(),
        avisarErro: mostrarErro,
    });
    fila = inicializarDownloads({
        tocar: biblioteca.tocar,
        aoMotor: estado => { media.atualizarAdicionar(); notificacoes.atualizarMotor(estado); },
        aoTarefas: resposta => {
            const nova = assinaturaFila(resposta);
            if (nova === assinatura) { biblioteca.atualizar({revalidar: true}); return; }
            assinatura = nova;
            biblioteca.atualizar();
            notificacoes.atualizarAtividade();
        },
    });
    new MutationObserver((_, observador) => {
        if (!("encerrado" in document.documentElement.dataset)) return;
        fila.encerrar();
        observador.disconnect();
    }).observe(document.documentElement, {attributes: true, attributeFilter: ["data-encerrado"]});
    inicializarAtualizacao({aoMudar: notificacoes.atualizarVersao});
}

aplicarTema(lerTema());
inicializarApresentacao(inicializarInterface).catch(erro => {
    console.error("Falha na inicialização do MediaFlow", erro);
    document.getElementById("estado-acesso").textContent =
        "Não foi possível carregar a interface. Recarregue a página.";
});
