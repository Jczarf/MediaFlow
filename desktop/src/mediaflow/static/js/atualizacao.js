// Versão nova: a tela, o aviso e a escolha em Configurações. O servidor local consulta e lembra; aqui só se mostra.
import { enviar, requisitar } from "./api.js";
import { formatarBytes } from "./formatacao.js";
import { icone } from "./menu.js";
import { fecharMensagem, mostrarErro, mostrarMensagem } from "./mensagens.js";

const CHAVE = "atualizacao";
const ESPERA_ABERTURA_MS = 1_200;
const REVER_MS = 6 * 3_600_000;

const ESPERE = "Conclua as tarefas ativas e encerre o MediaFlow antes de instalar.";
const PASSOS = {
    windows: [`${ESPERE} Feche o MediaFlow pelo ícone da bandeja.`, "Abra o instalador do MediaFlow (.exe) que você baixou. O Windows pode avisar que não conhece o editor.", "Siga o instalador e abra o MediaFlow de novo."],
    rpm: [ESPERE, "Abra o arquivo .rpm baixado com a loja de aplicativos, ou use “sudo dnf install” com o caminho dele.", "Abra o MediaFlow de novo."],
    deb: [ESPERE, "Abra o arquivo .deb baixado com a loja de aplicativos, ou use “sudo apt install” com o caminho dele.", "Abra o MediaFlow de novo."],
    appimage: [ESPERE, "Troque o AppImage antigo pelo baixado e permita a execução nas propriedades do arquivo.", "Abra o AppImage novo."],
    fonte: [ESPERE, "Baixe a versão nova do código ou o pacote do seu sistema na página do GitHub.", "Abra o MediaFlow de novo."],
};

/** A falha que uma versão mais nova costuma resolver (a origem mudou e o extrator ficou para trás). */
export const pedeVersaoNova = texto => /versão mais nova do MediaFlow/.test(texto ?? "");

function formatarData(iso) {
    const data = new Date(iso ?? NaN);
    return Number.isNaN(data.getTime()) ? "" : data.toLocaleDateString("pt-BR", {day: "numeric", month: "short", year: "numeric"});
}

/** Só endereços do GitHub viram link, mesmo que a resposta local venha errada. */
export function enderecoOficial(valor) {
    return typeof valor === "string" && /^https:\/\/github\.com\/[\w.-]+\/[\w.-]+\/releases\//.test(valor) ? valor : null;
}

/** O que a tela mostra em cada situação; sem DOM, para ser testado diretamente. */
export function descrever(estado, situacao, motivo = "") {
    if (situacao === "verificando") return {selo: "Atualizações", titulo: "Verificando…", texto: "Consultando a versão mais recente no GitHub."};
    if (situacao === "erro") {
        return {selo: "Atualizações", titulo: "Não foi possível verificar", tentar: true, concluir: true, rotuloConcluir: "Fechar",
                texto: `${motivo} Você pode continuar usando a versão ${estado.atual}.`.trim()};
    }
    const n = estado.novidade;
    if (!n) {
        return {selo: "Atualizações", titulo: "Você está em dia", concluir: true, rotuloConcluir: "Continuar",
                pilulas: [`Versão ${estado.atual}`], texto: "Esta é a versão mais recente do MediaFlow."};
    }
    // Campo legado: registra a tentativa de abrir o pacote, não o download concluído.
    const baixada = situacao === "baixada" || (situacao === "nova" && n.baixada && !!n.arquivo);
    return {
        selo: baixada ? "Instalação não confirmada" : "Versão nova disponível",
        titulo: `MediaFlow ${n.versao}`,
        pilulas: [`Você usa a ${estado.atual}`, n.bytes ? formatarBytes(n.bytes) : "", formatarData(n.publicada)].filter(Boolean),
        texto: situacao === "baixada" ? "O link do pacote foi acionado. Confirme no navegador se o arquivo foi baixado antes de instalar."
            : baixada ? `O link do pacote foi acionado anteriormente. Você ainda está usando a ${estado.atual}. Confira o download ou abra o link novamente.`
            : "Baixe e instale quando quiser. Até lá, o MediaFlow continua funcionando.",
        novidades: n.destaques,
        passos: PASSOS[estado.formato] ?? PASSOS.fonte,
        tentar: true,
        garantia: true,
        baixar: enderecoOficial(n.arquivo) ?? enderecoOficial(n.pagina),
        rotuloBaixar: !n.arquivo ? "Abrir a página da versão" : baixada ? "Abrir link novamente" : "Baixar atualização",
        pagina: enderecoOficial(n.arquivo) ? enderecoOficial(n.pagina) : null,
        adiar: true, rotuloAdiar: baixada ? "Fechar" : "Agora não", ignorar: !baixada && !n.ignorada,
    };
}

let sugerir = () => false;

/** Depois de uma falha que a versão nova costuma resolver: devolve a ação para o cartão de erro, se houver versão. */
export function acaoAtualizar(texto) {
    return pedeVersaoNova(texto) ? sugerir() : null;
}

export function inicializarAtualizacao({aoMudar = () => {}} = {}) {
    const $ = id => document.getElementById(id);
    const tela = $("atualizacao");
    let estado = null;
    let situacao = "nova";
    let avisada = null;
    let verificacao = 0;

    function itens(lista, textos, marcar) {
        lista.replaceChildren(...textos.map((texto, i) => {
            const li = document.createElement("li");
            const disco = document.createElement("span");
            disco.className = "destaque-disco";
            disco.setAttribute("aria-hidden", "true");
            disco.append(marcar(i));
            const span = document.createElement("span");
            span.dir = "auto";
            span.textContent = texto;
            li.append(disco, span);
            return li;
        }));
    }

    function renderizar(motivo) {
        const d = descrever(estado, situacao, motivo);
        $("selo-atualizacao").textContent = d.selo;
        $("titulo-atualizacao").textContent = d.titulo;
        $("texto-atualizacao").textContent = d.texto;
        $("pilulas-atualizacao").replaceChildren(...(d.pilulas ?? []).map(texto => {
            const li = document.createElement("li");
            li.textContent = texto;
            return li;
        }));
        itens($("lista-novidades"), d.novidades ?? [], () => icone("check"));
        $("novidades-atualizacao").hidden = !d.novidades?.length;
        itens($("lista-instalar"), d.passos ?? [], i => String(i + 1));
        $("instalar-atualizacao").hidden = !d.passos?.length;
        $("garantia-atualizacao").hidden = !d.garantia;
        for (const [id, url] of [["baixar-atualizacao", d.baixar], ["pagina-atualizacao", d.pagina]]) {
            $(id).hidden = !url;
            if (url) $(id).href = url;
            else $(id).removeAttribute("href");
        }
        $("baixar-atualizacao").textContent = d.rotuloBaixar ?? "";
        $("tentar-atualizacao").hidden = !d.tentar;
        $("tentar-atualizacao").textContent = situacao === "erro" ? "Tentar novamente" : "Verificar agora";
        $("tentar-atualizacao").className = situacao === "erro" ? "botao botao-primario" : "botao-secundario";
        $("concluir-atualizacao").hidden = !d.concluir;
        $("concluir-atualizacao").textContent = d.rotuloConcluir ?? "";
        $("concluir-atualizacao").className = d.tentar ? "botao-secundario" : "botao botao-primario";
        $("adiar-atualizacao").hidden = !d.adiar;
        $("adiar-atualizacao").textContent = d.rotuloAdiar ?? "";
        $("ignorar-atualizacao").hidden = !d.ignorar;
    }

    function receber(novo) {
        estado = novo;
        $("avisar-atualizacao").checked = estado.ativada;
        const n = estado.novidade;
        const quando = estado.verificado_em ? `Última consulta: ${formatarData(estado.verificado_em)}.` : "";
        $("estado-atualizacao").textContent = [n ? `MediaFlow ${n.versao} disponível. Você usa a ${estado.atual}.`
            : estado.verificado_em ? `A ${estado.atual} é a versão mais recente conhecida.` : `Você usa a ${estado.atual}.`, quando].filter(Boolean).join(" ");
        $("ver-novidades-atualizacao").hidden = !n;
        $("verificar-atualizacao").disabled = false;
        aoMudar(n ? {versao: n.versao, atual: estado.atual, abrir} : null);
    }

    function abrir(nova = "nova", motivo) {
        situacao = typeof nova === "string" ? nova : "nova";
        fecharMensagem(CHAVE);
        renderizar(motivo);
        if (!tela.open) tela.showModal();
        tela.scrollTop = 0;
        $("titulo-atualizacao").focus?.({preventScroll: true});
    }

    function fechar() {
        verificacao += 1;
        tela.close();
    }

    /** Guarda a decisão; se a gravação falhar, nada trava: o aviso só volta antes. */
    async function decidir(acao) {
        const versao = estado?.novidade?.versao;
        if (!versao) return;
        try { receber(await enviar("/api/atualizacao", {acao, versao})); } catch { /* o aviso volta na próxima abertura */ }
    }

    /** Fechar de qualquer jeito (X, Esc, "Agora não") é adiar: ninguém fica preso na tela. */
    function adiar() {
        const decide = situacao === "nova" && estado?.novidade && !estado.novidade.ignorada;
        fechar();
        if (decide) decidir("adiar");
    }

    async function verificarAgora() {
        const esta = ++verificacao;
        abrir("verificando");
        try {
            const novo = await enviar("/api/atualizacao/verificar", {manual: true});
            receber(novo);
            if (esta === verificacao && tela.open) abrir("nova");
        } catch (erro) {
            if (esta === verificacao && tela.open) abrir("erro", erro.message);
        }
    }

    /** A verificação automática nunca abre um diálogo nem rouba o foco. */
    function anunciar() {
        const n = estado?.novidade;
        if (!estado?.mostrar || !n || avisada === n.versao) return;
        avisada = n.versao;
        mostrarMensagem({
            chave: CHAVE, tipo: "aviso", titulo: `MediaFlow ${n.versao} disponível`,
            texto: n.baixada && n.arquivo ? "O link foi acionado anteriormente; a instalação ainda não foi confirmada." : `Você usa a ${estado.atual}.`,
            acoes: [{rotulo: "Ver novidades", aoEscolher: () => abrir("nova")}, {rotulo: "Agora não", aoEscolher: () => decidir("adiar")}],
        });
    }

    async function verificarEmSilencio() {
        try {
            receber(await enviar("/api/atualizacao/verificar", {}));
            anunciar();
        } catch { /* sem resposta, segue o que já se sabia */ }
    }

    sugerir = () => estado?.novidade
        ? {rotulo: `Atualizar para a ${estado.novidade.versao}`, aoEscolher: () => abrir("nova")} : null;

    tela.addEventListener("cancel", evento => { evento.preventDefault(); adiar(); });
    $("fechar-atualizacao").addEventListener("click", adiar);
    $("adiar-atualizacao").addEventListener("click", adiar);
    $("concluir-atualizacao").addEventListener("click", fechar);
    $("tentar-atualizacao").addEventListener("click", verificarAgora);
    $("ignorar-atualizacao").addEventListener("click", () => { fechar(); decidir("ignorar"); });
    // Abrir a página de uma release não equivale a acionar um pacote.
    $("baixar-atualizacao").addEventListener("click", () => {
        if (!estado?.novidade) return;
        if (!enderecoOficial(estado.novidade.arquivo)) { decidir("adiar"); return; }
        const versao = estado.novidade.versao;
        decidir("baixar");
        setTimeout(() => { if (tela.open && estado?.novidade?.versao === versao) abrir("baixada"); }, 0);
    });
    $("verificar-atualizacao").addEventListener("click", () => {
        $("configuracoes").hidePopover?.();
        if (estado) verificarAgora();
        else requisitar("/api/atualizacao").then(novo => { receber(novo); return verificarAgora(); })
            .catch(erro => mostrarErro("Não foi possível consultar atualizações", erro));
    });
    $("ver-novidades-atualizacao").addEventListener("click", () => {
        $("configuracoes").hidePopover?.();
        if (estado?.novidade) abrir("nova");
    });
    $("avisar-atualizacao").addEventListener("change", async () => {
        const caixa = $("avisar-atualizacao");
        caixa.disabled = true;
        try { receber(await enviar("/api/atualizacao", {acao: caixa.checked ? "ativar" : "desativar"})); }
        catch (erro) {
            caixa.checked = !caixa.checked;
            mostrarErro("Não foi possível salvar a preferência", erro);
        } finally { caixa.disabled = false; }
    });

    async function iniciar() {
        try { receber(await requisitar("/api/atualizacao")); }
        catch { $("verificar-atualizacao").disabled = false; return; }
        await new Promise(pronto => setTimeout(pronto, ESPERA_ABERTURA_MS));
        anunciar();
        await verificarEmSilencio();
        // A aba pode ficar aberta por dias; o servidor limita a uma consulta por dia.
        setInterval(verificarEmSilencio, REVER_MS);
    }
    return iniciar();
}
