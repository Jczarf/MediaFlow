// Painel de configurações: armazenamento, aparência, comportamento e dependências.
import { mostrarErro } from "./mensagens.js";
import { obterConfiguracoes, salvarConfiguracoes, abrirDestino, encerrarMediaFlow, obterSecoesDaFila } from "./api.js";
import { descreverPadrao, gravarPadrao, lerPadrao } from "./formatos.js";
import { criarPainel } from "./paineis.js";

const CHAVE_TEMA = "mediaflow.tema";
const TEMAS = new Set(["sistema", "claro", "escuro"]);

export function lerTema() {
    try {
        const tema = globalThis.localStorage?.getItem(CHAVE_TEMA);
        return TEMAS.has(tema) ? tema : "sistema";
    } catch { return "sistema"; }
}

/** "sistema" remove o atributo e deixa a preferência do sistema operacional decidir. */
export function aplicarTema(tema) {
    const raiz = document.documentElement;
    if (tema === "claro" || tema === "escuro") raiz.dataset.tema = tema;
    else delete raiz.dataset.tema;
    const fundo = getComputedStyle(raiz).getPropertyValue("--cor-fundo").trim();
    document.querySelector('meta[name="theme-color"]')?.setAttribute("content", fundo);
}

export function inicializarConfiguracoes() {
    const $ = id => document.getElementById(id);
    const campo = $("destino-downloads");
    const salvar = $("salvar-configuracoes");
    const status = $("configuracoes-status");
    const dependencias = $("dependencias-motor");
    let salvando = false;
    let consulta = 0;

    function diagnostico(problemas, avisos = []) {
        const itens = problemas.length ? problemas : ["FFmpeg, FFprobe e Node.js disponíveis; encoder MP3 verificado."];
        dependencias.replaceChildren(...itens.map(msg => {
            const li = document.createElement("li"); li.textContent = msg; return li;
        }));
        const caixa = $("avisos-motor");
        caixa.replaceChildren(...avisos.map(aviso => {
            const p = document.createElement("p"); p.textContent = aviso.mensagem;
            if (!aviso.comando) return p;
            const code = document.createElement("code"); code.textContent = aviso.comando; code.translate = false;
            const bloco = document.createElement("div"); bloco.append(p, code); return bloco;
        }));
        caixa.hidden = avisos.length === 0;
    }

    function detalhes(dados) {
        const v = dados.versoes;
        $("versoes-motor").textContent = v ? `MediaFlow ${v.mediaflow} · yt-dlp ${v.yt_dlp}` : "—";
        $("registro-motor").textContent = dados.registro || "—";
    }

    function mostrarPadrao() {
        const descricao = descreverPadrao(lerPadrao());
        $("formato-padrao-atual").textContent = descricao ?? "nenhum";
        $("limpar-formato-padrao").hidden = descricao === null;
    }

    async function carregar() {
        if (salvando) return;
        const atual = ++consulta;
        salvar.disabled = true; campo.disabled = true; status.textContent = "Consultando…";
        try {
            const dados = await obterConfiguracoes();
            if (atual !== consulta) return;
            campo.value = dados.destino;
            diagnostico(dados.problemas, dados.avisos);
            detalhes(dados);
            status.textContent = "";
            salvar.disabled = false; campo.disabled = false;
        } catch (erro) { if (atual === consulta) status.textContent = erro.message; }
    }

    // Encerrar: um clique; com download em andamento, o segundo clique confirma.
    const encerrar = $("encerrar-mediaflow");
    const estadoEncerrar = $("encerrar-estado");
    let confirmado = false;

    function fecharAba() {
        try { window.close(); } catch { /* O navegador pode exigir fechamento manual. */ }
    }
    $("fechar-aba-mediaflow").addEventListener("click", fecharAba);

    function reiniciarEncerrar() {
        confirmado = false;
        encerrar.disabled = false;
        encerrar.textContent = "Encerrar o MediaFlow";
        estadoEncerrar.textContent = "";
    }

    encerrar.addEventListener("click", async () => {
        encerrar.disabled = true;
        try {
            if (!confirmado) {
                const {andamento = []} = await obterSecoesDaFila();
                if (andamento.length) {
                    confirmado = true;
                    estadoEncerrar.textContent = "Há um download em andamento. Ele será interrompido; depois, use “Tentar novamente” na fila.";
                    encerrar.textContent = "Encerrar assim mesmo";
                    encerrar.disabled = false;
                    encerrar.focus();
                    return;
                }
            }
            await encerrarMediaFlow();
            $("configuracoes").hidePopover?.();
            const fim = $("encerrado");
            // Nada mais funciona nesta página: o aviso não fecha com Esc.
            fim.addEventListener("cancel", evento => evento.preventDefault());
            // Sem o servidor, a fila mostraria "sem resposta" atrás da mensagem: só ela fica.
            document.documentElement.dataset.encerrado = "";
            fim.showModal();
            $("titulo-encerrado").focus();
            fecharAba();
        } catch (erro) {
            reiniciarEncerrar();
            estadoEncerrar.textContent = erro.message;
        }
    });

    criarPainel($("abrir-configuracoes"), $("configuracoes"), {aoAbrir: () => { carregar(); mostrarPadrao(); reiniciarEncerrar(); }});

    $("form-configuracoes").addEventListener("submit", async evento => {
        evento.preventDefault();
        if (salvando || salvar.disabled) return;
        salvando = true; ++consulta; salvar.disabled = true; campo.disabled = true; salvar.ariaBusy = "true"; status.textContent = "Salvando…";
        try {
            const dados = await salvarConfiguracoes(campo.value);
            campo.value = dados.destino;
            diagnostico(dados.problemas, dados.avisos);
            detalhes(dados);
            status.textContent = "Pasta salva.";
        } catch (erro) { status.textContent = erro.message; }
        finally { salvando = false; salvar.disabled = false; campo.disabled = false; salvar.ariaBusy = "false"; }
    });
    $("configuracoes-abrir-pasta").addEventListener("click", async () => {
        try { await abrirDestino(); } catch (erro) { mostrarErro("Não foi possível abrir a pasta", erro); }
    });
    $("limpar-formato-padrao").addEventListener("click", () => {
        gravarPadrao(null);
        mostrarPadrao();
        $("formato-padrao").checked = false;
        $("formato-padrao-atual").focus?.();
    });

    const tema = lerTema();
    aplicarTema(tema);
    for (const opcao of document.querySelectorAll('input[name="tema"]')) {
        opcao.checked = opcao.value === tema;
        opcao.addEventListener("change", () => {
            if (!opcao.checked) return;
            try { globalThis.localStorage?.setItem(CHAVE_TEMA, opcao.value); } catch { /* vale só nesta sessão */ }
            aplicarTema(opcao.value);
        });
    }
    // Tema do sistema mudou: atualiza a cor da barra do navegador.
    globalThis.matchMedia?.("(prefers-color-scheme: dark)").addEventListener?.("change", () => aplicarTema(lerTema()));
}
