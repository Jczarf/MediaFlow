// Mensagens: cartões de erro e aviso no canto da janela, acima de painéis e sem bloquear a tela.
// A explicação e o próximo passo ficam juntos; o que se corrige num campo continua ao lado do campo.
import { icone } from "./menu.js";

export const DURACAO_MS = 12_000;
const SAIDA_MS = 140;
const MAXIMO = 3;

/**
 * Cria a central sobre `caixa` (popover manual). `mostrar` devolve uma função que fecha a mensagem.
 * Com `chave`, uma mensagem nova substitui a anterior; `fixa` fica até ser fechada.
 */
export function criarMensagens(caixa, {agendar = setTimeout, cancelar = clearTimeout} = {}) {
    const abertas = new Map();
    let sequencia = 0;

    function elemento(tag, classe, texto) {
        const el = document.createElement(tag);
        if (classe) el.className = classe;
        if (texto !== undefined) el.textContent = texto;
        return el;
    }

    /** Reabrir põe a caixa na frente de um painel ou diálogo aberto depois dela. */
    function trazerParaFrente() {
        try {
            if (caixa.matches(":popover-open")) caixa.hidePopover();
            caixa.showPopover();
        } catch { /* sem popover: a caixa continua visível pelo CSS */ }
    }

    function fechar(chave) {
        const m = abertas.get(chave);
        if (!m) return;
        abertas.delete(chave);
        cancelar(m.temporizador);
        if (m.cartao.contains(document.activeElement) && m.origem?.isConnected) m.origem.focus({preventScroll: true});
        m.cartao.dataset.saindo = "";
        m.cartao.inert = true;
        agendar(() => {
            m.cartao.remove();
            if (abertas.size === 0 && !caixa.childElementCount) { try { caixa.hidePopover(); } catch { /* já fechada */ } }
        }, SAIDA_MS);
    }

    function contar(m, chave) {
        cancelar(m.temporizador);
        if (!m.fixa) m.temporizador = agendar(() => fechar(chave), DURACAO_MS);
    }

    function mostrar({tipo = "erro", titulo, texto = "", acoes = [], chave = `mensagem-${++sequencia}`, fixa = false}) {
        const anterior = abertas.get(chave);
        if (anterior) {
            cancelar(anterior.temporizador);
            anterior.cartao.remove();
            abertas.delete(chave);
        }
        for (const [antiga, m] of abertas) {
            if (abertas.size < MAXIMO) break;
            if (!m.fixa) fechar(antiga);
        }
        const cartao = elemento("div", "mensagem");
        cartao.dataset.tipo = tipo;
        cartao.setAttribute("role", tipo === "erro" ? "alert" : "status");
        const selo = elemento("span", "mensagem-selo");
        selo.append(icone(tipo === "ok" ? "ok" : "erro"));
        const corpo = elemento("div", "mensagem-corpo");
        corpo.append(elemento("p", "mensagem-titulo", titulo));
        if (texto) {
            const p = elemento("p", "mensagem-texto", texto);
            p.dir = "auto";
            corpo.append(p);
        }
        const linha = elemento("div", "mensagem-acoes");
        if (acoes.length) {
            for (const [indice, acao] of acoes.entries()) {
                const botao = elemento("button", indice === 0 ? "botao-secundario botao-compacto" : "botao-texto", acao.rotulo);
                botao.type = "button";
                botao.addEventListener("click", () => { fechar(chave); acao.aoEscolher(); });
                linha.append(botao);
            }
        }
        const x = elemento("button", "botao-icone botao-icone-pequeno mensagem-fechar");
        x.type = "button";
        x.setAttribute("aria-label", `Fechar: ${titulo}`);
        x.append(icone("x"));
        x.addEventListener("click", () => fechar(chave));
        cartao.append(selo, corpo, ...(acoes.length ? [linha] : []), x);

        const m = {cartao, fixa, temporizador: null, origem: document.activeElement};
        // Lendo ou prestes a agir: o tempo para; ao sair, recomeça.
        for (const evento of ["pointerenter", "focusin"]) cartao.addEventListener(evento, () => cancelar(m.temporizador));
        for (const evento of ["pointerleave", "focusout"]) {
            cartao.addEventListener(evento, () => { if (abertas.get(chave) === m) contar(m, chave); });
        }
        cartao.addEventListener("keydown", evento => {
            if (evento.key !== "Escape") return;
            evento.stopPropagation();
            fechar(chave);
        });
        abertas.set(chave, m);
        trazerParaFrente();
        // A mais nova fica junto ao canto; as anteriores sobem.
        caixa.append(cartao);
        contar(m, chave);
        return () => { if (abertas.get(chave) === m) fechar(chave); };
    }

    return {mostrar, fechar, aberta: chave => abertas.has(chave)};
}

let central = null;

export function inicializarMensagens() {
    central ??= criarMensagens(document.getElementById("mensagens"));
}

export function mostrarMensagem(opcoes) {
    return central?.mostrar(opcoes) ?? (() => {});
}

export function fecharMensagem(chave) {
    central?.fechar(chave);
}

export function mensagemAberta(chave) {
    return central?.aberta(chave) ?? false;
}

/** "Não foi possível cancelar" com o motivo; a mesma ação não empilha cartões. */
export function mostrarErro(titulo, erro, acoes = []) {
    return mostrarMensagem({titulo, texto: erro?.message ?? String(erro ?? ""), acoes, chave: `erro:${titulo}`});
}
