// Painel de configurações: armazenamento, aparência, comportamento e dependências.
import { mostrarErro } from "./mensagens.js";
import { obterConfiguracoes, salvarConfiguracoes, obterAbertura, salvarAbertura, abrirDestino, encerrarMediaFlow, obterSecoesDaFila } from "./api.js";
import { formatarBytes } from "./formatacao.js";
import { descreverPadrao, gravarPadrao, lerPadrao, padraoDoValor } from "./formatos.js";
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

    function armazenamento({espaco}) {
        const caixa = $("armazenamento-espaco");
        caixa.hidden = !espaco;
        if (!espaco) return;
        const {biblioteca, livre} = espaco;
        caixa.querySelector("i").style.width = `${Math.max(1, biblioteca / Math.max(1, biblioteca + livre) * 100)}%`;
        caixa.querySelector("strong").textContent = `${formatarBytes(biblioteca)} em mídias`;
        caixa.querySelector("p > span").textContent = `${formatarBytes(livre)} livres no disco`;
    }

    // Só há o que salvar quando o caminho muda.
    let destinoSalvo = "";
    function mostrarDestino(destino) {
        destinoSalvo = campo.value = destino;
        salvar.hidden = true;
    }
    campo.addEventListener("input", () => { salvar.hidden = campo.value.trim() === destinoSalvo; });

    function mostrarPadrao({audio = null} = {}) {
        const padrao = lerPadrao();
        const emAudio = audio ?? (padrao?.tipo === "mp3" || padrao?.tipo === "m4a");
        $("padrao-video").setAttribute("aria-pressed", String(!emAudio));
        $("padrao-audio").setAttribute("aria-pressed", String(emAudio));
        $("padrao-escala").hidden = emAudio;
        $("padrao-audios").hidden = !emAudio;
        for (const ponto of document.querySelectorAll('input[name="padrao-altura"]')) ponto.checked = !emAudio && Number(ponto.value) === (padrao?.altura ?? 1080);
        for (const ponto of document.querySelectorAll('input[name="padrao-audio"]')) ponto.checked = ponto.value === padrao?.tipo;
        $("formato-padrao-atual").textContent = descreverPadrao(padrao) ?? "Sugerido: a melhor até 1080p, em H.264";
        $("limpar-formato-padrao").hidden = padrao === null;
    }
    $("padrao-video").addEventListener("click", () => mostrarPadrao({audio: false}));
    $("padrao-audio").addEventListener("click", () => mostrarPadrao({audio: true}));
    $("padrao-escala").addEventListener("change", evento => {
        gravarPadrao(padraoDoValor(`mp4-${evento.target.value}`));
        mostrarPadrao();
    });
    $("padrao-audios").addEventListener("change", evento => { gravarPadrao(padraoDoValor(evento.target.value)); mostrarPadrao(); });

    async function carregar() {
        if (salvando) return;
        const atual = ++consulta;
        salvar.disabled = true; campo.disabled = true; status.textContent = "Consultando…";
        try {
            const dados = await obterConfiguracoes();
            if (atual !== consulta) return;
            mostrarDestino(dados.destino);
            armazenamento(dados);
            diagnostico(dados.problemas, dados.avisos);
            detalhes(dados);
            status.textContent = "";
            salvar.disabled = false; campo.disabled = false;
        } catch (erro) { if (atual === consulta) status.textContent = erro.message; }
    }

    // Quem abre a interface é o programa, antes de a página existir: a escolha fica com ele.
    const emJanela = $("abrir-em-janela");
    const estadoAbertura = $("abertura-estado");
    async function mostrarAbertura() {
        try {
            const {janela, disponivel} = await obterAbertura();
            emJanela.checked = janela && disponivel;
            emJanela.disabled = !disponivel;
            estadoAbertura.textContent = disponivel ? "" : "Só quando o navegador padrão é o Chrome, o Edge, o Brave ou outro da mesma família";
        } catch (erro) { emJanela.disabled = true; estadoAbertura.textContent = erro.message; }
    }
    emJanela.addEventListener("change", async () => {
        const janela = emJanela.checked;
        emJanela.disabled = true;
        try {
            await salvarAbertura(janela);
            estadoAbertura.textContent = janela ? "Na próxima vez, abre em janela própria" : "Na próxima vez, abre numa aba do navegador";
        } catch (erro) { emJanela.checked = !janela; estadoAbertura.textContent = erro.message; }
        finally { emJanela.disabled = false; }
    });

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
                    estadoEncerrar.textContent = "O que está baixando agora será interrompido. Depois, use “Tentar novamente” na fila.";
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

    criarPainel($("abrir-configuracoes"), $("configuracoes"), {aoAbrir: () => { carregar(); mostrarPadrao(); mostrarAbertura(); reiniciarEncerrar(); }});

    $("form-configuracoes").addEventListener("submit", async evento => {
        evento.preventDefault();
        if (salvando || salvar.disabled) return;
        salvando = true; ++consulta; salvar.disabled = true; campo.disabled = true; salvar.ariaBusy = "true"; status.textContent = "Salvando…";
        try {
            const dados = await salvarConfiguracoes(campo.value);
            mostrarDestino(dados.destino);
            armazenamento(dados);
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
