// Composição da interface: módulos, painéis do cabeçalho e atalhos de teclado.
import { obterInfo } from "./api.js";
import { inicializarInfo } from "./info.js";
import { inicializarSeletores } from "./lista.js";
import { inicializarMedia } from "./media.js";
import { inicializarDownloads } from "./downloads.js";
import { inicializarBiblioteca } from "./biblioteca.js";
import { inicializarNotificacoes } from "./notificacoes.js";
import { aplicarTema, lerTema, inicializarConfiguracoes } from "./configuracoes.js";
import { inicializarMesa } from "./mesa.js";
import { inicializarPlayer } from "./player.js";
import { inicializarRolagem } from "./rolagem.js";
import { acompanharTarjas } from "./tarja.js";
import { criarPainel } from "./paineis.js";
import { inicializarApresentacao } from "./apresentacao.js";
import { inicializarAtualizacao } from "./atualizacao.js";
import { inicializarAvisos } from "./avisos.js";
import { inicializarRecuperacao } from "./recuperacao.js";
import { inicializarTransferencia } from "./transferencia.js";
import { inicializarBackup } from "./backup.js";
import { inicializarMensagens, mostrarErro, mostrarMensagem } from "./mensagens.js";
import { extrairLinks } from "./origens.js";
import { abrirVariosLinks } from "./varios-links.js";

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
 * Colar (Ctrl+V) fora de um campo ou soltar um link na janela: o link vai para o
 * campo e é consultado; mais de um abre a lista. Devolve a função que consulta,
 * para quem já tem o endereço.
 */
function inicializarColarEArrastar({abrirVarios}) {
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
    /** Devolve se havia link no texto. */
    function receber(texto) {
        if (pareceLink(texto)) { consultarLink(texto); return true; }
        const links = extrairLinks(texto);
        if (links.length > 1) abrirVarios(links); else if (links.length) consultarLink(links[0]);
        return links.length > 0;
    }
    document.getElementById("colar-url").addEventListener("click", async () => {
        let texto;
        try { texto = await navigator.clipboard.readText(); } catch { texto = null; }
        if (texto !== null && receber(texto)) return;
        campo.focus();
        mostrarMensagem(texto === null
            ? {chave: "colar", tipo: "aviso", titulo: "Cole com Ctrl+V", texto: "O navegador não deixou o MediaFlow ler o que você copiou."}
            : {chave: "colar", tipo: "aviso", titulo: "Nenhum link copiado", texto: "Copie o endereço do vídeo e clique em Colar de novo."});
    });
    document.addEventListener("paste", evento => {
        if (bloqueado()) return;
        const texto = evento.clipboardData?.getData("text") ?? "";
        if (evento.target === campo) {
            // O campo junta as linhas: vários links, ou um link no meio de um recado, não caberiam nele.
            const links = pareceLink(texto) ? [] : extrairLinks(texto);
            if (links.length > 1 || links[0]?.length <= campo.maxLength) {
                evento.preventDefault();
                if (links.length > 1) { abrirVarios(links); return; }
                campo.value = links[0];
                campo.dispatchEvent(new Event("input", {bubbles: true}));
                return;
            }
            if (campo.value.length - (campo.selectionEnd - campo.selectionStart) + texto.trim().length > campo.maxLength) {
                evento.preventDefault();
                mostrarErro("Endereço muito longo", new Error(`O link deve ter no máximo ${campo.maxLength} caracteres.`));
            }
            return;
        }
        if (digitando(evento.target)) return;
        if (receber(texto)) evento.preventDefault();
    });
    // Uma capa arrastada daqui leva o endereço dela: não é um link para consultar.
    let daPropriaPagina = false;
    addEventListener("dragstart", () => { daPropriaPagina = true; });
    addEventListener("dragend", () => { daPropriaPagina = false; });
    // Só arrastos com link (de outra aba, da barra de endereço) mostram a área de soltar.
    const temLink = evento => !daPropriaPagina && [...(evento.dataTransfer?.types ?? [])].includes("text/uri-list");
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
        const linhas = evento.dataTransfer.getData("text/uri-list").split(/\r?\n/).filter(l => l && !l.startsWith("#"));
        receber(linhas.join("\n") || evento.dataTransfer.getData("text/plain"));
    });
    return consultarLink;
}

function inicializarInterface() {
    inicializarMensagens();
    inicializarAvisos();
    let fila;
    const abrirVarios = links => abrirVariosLinks(links, {aoAdicionar: () => fila?.atualizar(), motorPronto: () => fila?.pronto() ?? false});
    const consultarLink = inicializarColarEArrastar({abrirVarios});
    inicializarConfiguracoes();
    inicializarInfo();
    const player = inicializarPlayer();
    inicializarRolagem();
    inicializarSeletores();
    acompanharTarjas();
    const mesa = inicializarMesa();
    const notificacoes = inicializarNotificacoes({consultar: consultarLink});
    const biblioteca = inicializarBiblioteca(player);
    inicializarRecuperacao({aoConcluir: () => biblioteca.atualizar()});
    inicializarTransferencia({aoConcluir: () => biblioteca.atualizar()});
    inicializarBackup({aoConcluir: () => biblioteca.atualizar()});
    inicializarAtalhos(inicializarAjuda());
    let assinatura = "";
    const media = inicializarMedia({
        motorPronto: () => fila?.pronto() ?? false,
        aoAdicionar: () => fila?.atualizar(),
        filaOcupada: () => fila?.ocupada() ?? false,
        aoConsultar() { mesa.verFila(false); player.ceder(); delete document.getElementById("detalhes").dataset.escolhida; },
        aoVarios: abrirVarios,
        aoAbrir: tarefa => { media.recomecar(); biblioteca.abrir(tarefa); },
        avisarErro: mostrarErro,
    });
    document.querySelector(".marca").addEventListener("click", evento => {
        // Com Ctrl, Shift ou o botão do meio continua um link comum.
        if (evento.button || evento.ctrlKey || evento.metaKey || evento.shiftKey || evento.altKey) return;
        evento.preventDefault();
        biblioteca.irAoInicio();
        media.recomecar();
    });
    fila = inicializarDownloads({
        tocar: biblioteca.tocar,
        aoMostrar() { biblioteca.liberarMesa(); mesa.verFila(true); },
        aoMotor: estado => { media.atualizarAdicionar(); notificacoes.atualizarMotor(estado); },
        aoTarefas: resposta => {
            mesa.acompanhar(resposta);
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
