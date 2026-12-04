// Consulta de mídia: origem escolhida, campo do cabeçalho, estados
// (início, carregando, escolha, resultado, playlist) e envio à fila.
import { acaoAtualizar } from "./atualizacao.js";
import { obterMetadados, obterOrigens, criarDownload, LIMITE_CONSULTA_MS, LIMITE_PLAYLIST_MS } from "./api.js";
import { criarSeletorFormatos } from "./formatos.js";
import { formatarCompacto, formatarContagem, formatarDataCurta, formatarRelogio, iniciais } from "./formatacao.js";
import { criarSeletorOrigens, noNome } from "./origens.js";
import { criarPainelPlaylist } from "./playlist.js";
import { criarSeletorTrecho } from "./trecho.js";

export function formatarVisualizacoes(valor) {
    if (!Number.isSafeInteger(valor) || valor < 0) {
        return "Visualizações não informadas";
    }
    return `${formatarCompacto(valor)} ${valor === 1 ? "visualização" : "visualizações"}`;
}

export function formatarInscritos(valor) {
    if (!Number.isSafeInteger(valor) || valor < 0) return null;
    return valor === 1 ? "1 inscrito" : `${formatarCompacto(valor)} de inscritos`;
}

/**
 * O backend só devolve miniaturas dos domínios de imagem de cada origem (a lista
 * fica lá). Aqui fica uma segunda barreira, sem lista: HTTPS, sem credenciais,
 * porta, IP literal ou host local.
 */
export function obterUrlMiniatura(valor) {
    if (typeof valor !== "string") {
        return null;
    }
    try {
        const url = new URL(valor);
        const ip = /^\[|^\d+(\.\d+){3}$/.test(url.hostname);
        if (url.protocol !== "https:" || url.username || url.password || url.port
            || ip || !url.hostname.includes(".")) {
            return null;
        }
        return url.href;
    } catch {
        return null;
    }
}

/** Link para abrir o original: o endereço canônico devolvido pelo backend, em HTTPS. */
function obterUrlOriginal(valor) {
    return obterUrlMiniatura(valor);
}

/** `avisarErro(titulo, erro, acoes)` mostra a falha num cartão; sem ele, ela fica na linha de status. */
export function inicializarMedia({aoAdicionar = () => {}, motorPronto = () => true, avisarErro = null} = {}) {
    const $ = id => document.getElementById(id);
    const formulario = $("form-media");
    const campoUrl = $("url-media");
    const botaoLimpar = $("limpar-url");
    const botao = $("consultar-media");
    const cancelar = $("cancelar-consulta");
    const status = $("status-media");
    const resultado = $("resultado-media");
    const inicio = $("media-inicio");
    const carregando = $("media-carregando");

    const titulo = $("media-titulo");
    const autor = $("media-autor");
    const inscritos = $("media-inscritos");
    const avatar = $("media-avatar");
    const duracao = $("media-duracao");
    const plataforma = $("media-plataforma");
    const publicacao = $("media-publicacao");
    const visualizacoes = $("media-visualizacoes");
    const miniatura = $("media-miniatura");
    const tempo = $("media-tempo");
    const link = $("media-link");
    const adicionar = $("adicionar-fila");
    const aviso = $("formatos-aviso");
    const divergencia = $("divergencia");
    const escolha = $("escolha-playlist");
    let dadosAtuais = null;
    let ultimoPedido = null;
    let adicionando = false;
    // Cada consulta recebe um número; respostas de consultas anteriores são descartadas.
    let sequencia = 0;
    let controlador = null;
    // Invalida o aviso da consulta anterior quando o endereço ou a consulta muda.
    let fecharErro = null;
    let seletor = null;
    // A seleção permanece disponível para adicionar outro formato.
    const playlist = criarPainelPlaylist({
        aoAdicionar: (resultado, mensagem) => {
            aoAdicionar();
            if (resultado?.criadas > 0 && mensagem) atualizarStatus(mensagem, "sucesso");
        },
        motorPronto,
        avisarErro,
    });

    function atualizarAdicionar() {
        if (!adicionar) return;
        adicionar.disabled = adicionando || !dadosAtuais ||
            formatos.obterSelecionado() === null || !motorPronto();
    }
    const trecho = criarSeletorTrecho({aoMudar: () => {
        if (aviso?.textContent.startsWith("Corrija o trecho") && trecho?.valido()) aviso.textContent = "";
        atualizarAdicionar();
    }});
    /** Formato e tamanho da qualidade escolhida, para o resumo do trecho. */
    function informarFormato() {
        const id = formatos.obterSelecionado();
        const opcao = Array.isArray(dadosAtuais?.formatos) ? dadosAtuais.formatos.find(o => o?.id === id) : null;
        trecho.definirFormato(id?.split("-")[0], opcao?.tamanho_estimado_bytes ?? null);
    }
    const formatos = criarSeletorFormatos({aoMudar: () => {
        if (aviso?.textContent.startsWith("Adicionado à fila:")) aviso.textContent = "";
        informarFormato(); atualizarAdicionar();
    }});

    async function adicionarFila() {
        if (!adicionar || adicionar.disabled || adicionando) return;
        const dados = dadosAtuais;
        const formato_id = formatos.obterSelecionado();
        const pedido = trecho.obter();
        if (!pedido.valido) {
            aviso.textContent = `Corrija o trecho: ${pedido.erro}`;
            return;
        }
        const identidade = JSON.stringify([formato_id, pedido.trecho]);
        if (ultimoPedido === identidade) {
            aviso.textContent = "Este formato e trecho já foram adicionados. Escolha outro ou consulte novamente para repetir.";
            return;
        }
        adicionando = true;
        adicionar.ariaBusy = "true";
        atualizarAdicionar();
        aviso.textContent = "Adicionando…";
        try {
            await criarDownload({
                url: dados.url || campoUrl.value.trim(), formato_id,
                titulo: typeof dados.titulo === "string" ? dados.titulo.slice(0, 512) : null,
                miniatura: obterUrlMiniatura(dados.miniatura),
                duracao: Number.isFinite(dados.duracao) && dados.duracao >= 0 ? dados.duracao : null,
                ...(pedido.trecho ? {trecho_inicio: pedido.trecho.inicio, trecho_fim: pedido.trecho.fim} : {}),
            });
            aoAdicionar();
            if (dadosAtuais === dados) {
                ultimoPedido = identidade;
                const titulo = typeof dados.titulo === "string" ? dados.titulo : "Mídia";
                aviso.textContent = `Adicionado à fila: ${titulo}`;
            }
        } catch (erro) {
            if (dadosAtuais === dados) {
                aviso.textContent = avisarErro ? "" : `Falha: ${erro.message}`;
                avisarErro?.("Não foi possível adicionar à fila", erro, [
                    // Só vale para a mídia que falhou: outra consulta pode ter tomado o lugar dela.
                    {rotulo: "Tentar novamente", aoEscolher: () => { if (dadosAtuais === dados) adicionarFila(); }},
                ]);
            }
        } finally {
            adicionando = false;
            adicionar.ariaBusy = "false";
            atualizarAdicionar();
        }
    }
    adicionar?.addEventListener("click", adicionarFila);

    function limparMiniatura() {
        miniatura.hidden = true;
        miniatura.removeAttribute("src");
        tempo.hidden = true;
        tempo.textContent = "";
        if (link) { link.hidden = true; link.removeAttribute("href"); }
    }

    function apresentarMiniatura(dados) {
        limparMiniatura();
        // Shorts, Reels e TikTok: a área acompanha a proporção real, sem esticar a imagem.
        miniatura.parentElement?.classList.toggle("vertical",
            Number.isSafeInteger(dados.altura) && Number.isSafeInteger(dados.largura) && dados.altura > dados.largura);
        const url = obterUrlMiniatura(dados.miniatura);
        if (url !== null) {
            miniatura.setAttribute("src", url);
        }
        const relogio = formatarRelogio(dados.duracao);
        if (relogio !== null) {
            tempo.textContent = relogio;
            tempo.hidden = false;
        }
        const original = obterUrlOriginal(dados.url);
        if (link && original) {
            link.href = original;
            link.setAttribute("aria-label", `Abrir ${noNome(dados.plataforma ?? "site de origem")} (abre em nova aba)`);
            link.hidden = false;
        }
    }

    function apresentarMetadados(dados) {
        titulo.textContent = dados.titulo;
        // FSI/PDI isolam a direção do nome (ex.: árabe) sem afetar o texto ao redor.
        autor.textContent = dados.autor == null ? "Canal não informado" : `⁨${dados.autor}⁩`;
        if (avatar) avatar.textContent = iniciais(dados.autor);
        const textoInscritos = formatarInscritos(dados.inscritos);
        if (inscritos) {
            inscritos.textContent = textoInscritos ?? "";
            inscritos.hidden = textoInscritos === null;
        }
        duracao.textContent = formatarRelogio(dados.duracao) ?? "Duração não informada";
        plataforma.textContent = dados.plataforma ?? "Plataforma não informada";
        const icone = plataforma.parentElement?.querySelector("svg use");
        if (icone) {
            icone.setAttribute("href", dados.origem ? `#o-${dados.origem}` : "#i-plataforma");
            icone.parentElement.setAttribute("class", dados.origem ? "icone-origem" : "icone icone-plataforma");
        }
        publicacao.textContent = formatarDataCurta(dados.data_publicacao) ?? "Data não informada";
        visualizacoes.textContent = formatarVisualizacoes(dados.visualizacoes);
        // Número exato disponível ao passar o mouse; o compacto serve à leitura rápida.
        if (Number.isSafeInteger(dados.visualizacoes)) visualizacoes.title = `${formatarContagem(dados.visualizacoes)} visualizações`;
    }

    function atualizarBotaoLimpar() {
        botaoLimpar.hidden = campoUrl.value === "";
    }

    function atualizarStatus(mensagem, estado = "") {
        status.textContent = mensagem;
        status.dataset.estado = estado;
    }

    /** Um único estado visível na coluna principal. */
    function mostrar(estado) {
        resultado.hidden = estado !== "resultado";
        if (inicio) inicio.hidden = estado !== "inicio";
        if (carregando) carregando.hidden = estado !== "carregando";
        if (escolha) escolha.hidden = estado !== "escolha";
        playlist.mostrar(estado === "playlist");
    }

    function esconderDivergencia() {
        if (divergencia) divergencia.hidden = true;
    }

    /** Abandona a consulta em andamento: a resposta dela não muda mais a tela. */
    function abandonarConsulta() {
        fecharErro?.();
        fecharErro = null;
        sequencia += 1;
        controlador?.abort();
        controlador = null;
        liberarConsulta();
    }

    function liberarConsulta() {
        botao.disabled = false;
        botao.ariaBusy = "false";
        botaoLimpar.disabled = false;
        campoUrl.readOnly = false;
        if (cancelar) cancelar.hidden = true;
        atualizarBotaoLimpar();
    }

    function invalidarResultado() {
        abandonarConsulta();
        esconderDivergencia();
        playlist.limpar();
        dadosAtuais = null;
        ultimoPedido = null;
        if (aviso) aviso.textContent = "";
        atualizarAdicionar();
        mostrar("inicio");
        atualizarStatus("");
        limparMiniatura();
        formatos.limpar();
        trecho.limpar();
    }

    function alterarUrl() {
        invalidarResultado();
        atualizarBotaoLimpar();
    }

    function limparUrl() {
        if (botao.disabled) {
            return;
        }
        campoUrl.value = "";
        alterarUrl();
        campoUrl.focus();
    }

    function aplicarOrigem(origem) {
        if (!origem) return;
        campoUrl.placeholder = origem.exemplo;
        const instrucao = $("origem-instrucao");
        if (instrucao) instrucao.textContent = origem.instrucao;
    }

    obterOrigens().then(origens => {
        seletor = criarSeletorOrigens($("origens"), origens, {
            // Outra origem: o resultado anterior não vale para o novo contexto.
            aoMudar: origem => { aplicarOrigem(origem); invalidarResultado(); },
        });
        aplicarOrigem(seletor.atual());
    }).catch(() => {
        // Sem a lista, a consulta segue sem origem e o backend identifica pelo endereço.
    });

    function mostrarDivergencia(erro) {
        const destino = seletor?.origem(erro.origem);
        if (!divergencia || !destino) return false;
        $("divergencia-texto").textContent = erro.message;
        const trocar = $("divergencia-trocar");
        trocar.textContent = `Consultar ${noNome(destino.nome)}`;
        trocar.onclick = () => {
            seletor.selecionar(destino.id, {avisar: false});
            aplicarOrigem(destino);
            esconderDivergencia();
            consultar();
        };
        divergencia.hidden = false;
        return true;
    }

    async function consultarMedia(evento) {
        evento.preventDefault();
        await consultar();
    }

    async function consultar({modo = null} = {}) {
        if (botao.disabled) {
            return;
        }
        const url = campoUrl.value.trim();
        abandonarConsulta();
        esconderDivergencia();
        const minha = sequencia;
        controlador = new AbortController();
        const playlistPedida = modo === "playlist" || (modo === null && /[?&]list=/.test(url));

        dadosAtuais = null;
        ultimoPedido = null;
        if (aviso) aviso.textContent = "";
        atualizarAdicionar();
        botao.disabled = true;
        botao.ariaBusy = "true";
        botaoLimpar.disabled = true;
        campoUrl.readOnly = true;
        if (cancelar) cancelar.hidden = false;
        mostrar("carregando");
        limparMiniatura();
        playlist.limpar();
        formatos.limpar();
        trecho.limpar();
        atualizarStatus("Analisando mídia…", "carregando");

        try {
            const dados = await obterMetadados(url, {
                modo, sinal: controlador.signal,
                limiteMs: playlistPedida ? LIMITE_PLAYLIST_MS : LIMITE_CONSULTA_MS,
            });
            if (minha !== sequencia) return;
            if (dados.origem && seletor?.origem(dados.origem)) {
                seletor.selecionar(dados.origem, {avisar: false});
                aplicarOrigem(seletor.atual());
            }
            if (dados.tipo === "escolha") {
                mostrar("escolha");
                atualizarStatus("O link tem um vídeo e uma playlist. Escolha o que consultar.", "leitor");
                $("escolher-video").onclick = () => consultar({modo: "video"});
                $("escolher-playlist").onclick = () => consultar({modo: "playlist"});
                $("escolher-video").focus();
                return;
            }
            if (dados.tipo === "playlist") {
                playlist.apresentar(dados);
                mostrar("playlist");
                atualizarStatus("Playlist consultada. Escolha os vídeos e o formato.", "sucesso");
                return;
            }
            apresentarMetadados(dados);
            apresentarMiniatura(dados);
            formatos.apresentar(dados.formatos);
            dadosAtuais = dados;
            trecho.apresentar(dados.duracao);
            informarFormato();
            atualizarAdicionar();
            mostrar("resultado");
            atualizarStatus("Metadados obtidos com sucesso.", "sucesso");
        } catch (erro) {
            if (minha !== sequencia) return;
            mostrar("inicio");
            if (erro.status === 409 && mostrarDivergencia(erro)) {
                atualizarStatus("", "");
            } else {
                // Com a central de mensagens, o motivo e o próximo passo vêm num cartão só.
                atualizarStatus(avisarErro ? "" : `Falha na consulta: ${erro.message}`, avisarErro ? "" : "erro");
                fecharErro = avisarErro?.("Não foi possível consultar", erro, [...[acaoAtualizar(erro.message)].filter(Boolean), {rotulo: "Tentar novamente", aoEscolher: () => consultar({modo})}]) ?? null;
            }
        } finally {
            if (minha === sequencia) {
                controlador = null;
                liberarConsulta();
            }
        }
    }

    cancelar?.addEventListener("click", () => {
        invalidarResultado();
        atualizarStatus("Consulta cancelada. Você pode tentar novamente.");
        campoUrl.focus();
    });
    formulario.addEventListener("submit", consultarMedia);
    campoUrl.addEventListener("input", alterarUrl);
    botaoLimpar.addEventListener("click", limparUrl);

    miniatura.addEventListener("load", () => {
        if (miniatura.hasAttribute("src")) {
            miniatura.hidden = false;
        }
    });
    miniatura.addEventListener("error", () => {
        miniatura.hidden = true;
    });

    $("formatos-corpo").addEventListener("change", atualizarAdicionar);
    atualizarBotaoLimpar();
    atualizarAdicionar();
    // Campo principal único: foco inicial em desktop; em toque, o teclado não abre sozinho.
    if (globalThis.matchMedia?.("(pointer: fine)").matches && document.activeElement === document.body) {
        campoUrl.focus();
    }
    return { atualizarAdicionar };
}
