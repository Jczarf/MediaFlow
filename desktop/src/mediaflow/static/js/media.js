// Consulta de mídia: origem escolhida, campo do cabeçalho, estados
// (início, carregando, escolha, resultado, playlist) e envio à fila.
import { mostrarMensagem } from "./mensagens.js";
import { acaoAtualizar } from "./atualizacao.js";
import { obterDoLink, obterMetadados, obterOrigens, obterPrevia, criarDownload, LIMITE_CONSULTA_MS, LIMITE_PLAYLIST_MS } from "./api.js";
import { criarFonteDaOrigem } from "./fita.js";
import { criarSeletorFormatos, formatarTamanho } from "./formatos.js";
import { descreverFormatoId, formatarCompacto, formatarContagem, formatarDataCurta, formatarRelogio, iniciais } from "./formatacao.js";
import { ACEITA, ICONE_TIPO, NOMES_ORIGEM, criarPlataformas, extrairLinks, noNome, reconhecerOrigem } from "./origens.js";
import { icone } from "./menu.js";
import { capaDaConsulta } from "./miniatura.js";
import { criarPainelPlaylist } from "./playlist.js";
import { criarSeletorTrecho, relogio, rotuloTrecho } from "./trecho.js";

export function formatarVisualizacoes(valor) {
    if (!Number.isSafeInteger(valor) || valor < 0) {
        return "Visualizações não informadas";
    }
    const numero = formatarCompacto(valor);
    // "11 mi de visualizações", mas "12 mil visualizações".
    return `${numero}${/\b(?:mi|bi|tri)$/.test(numero) ? " de" : ""} ${valor === 1 ? "visualização" : "visualizações"}`;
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

/** A capa de um vídeo do YouTube sai do próprio endereço, sem esperar resposta nenhuma. */
export function capaPeloEndereco(endereco) {
    const id = /(?:[?&]v=|youtu\.be\/|\/shorts\/)([\w-]{11})(?:[?&#/]|$)/.exec(endereco)?.[1];
    return reconhecerOrigem(endereco) === "youtube" && id ? `https://i.ytimg.com/vi/${id}/maxresdefault.jpg` : null;
}

/** Link para abrir o original: o endereço canônico devolvido pelo backend, em HTTPS. */
function obterUrlOriginal(valor) {
    return obterUrlMiniatura(valor);
}

/** O que já se tem de um link, numa frase; vazia se não há nada. */
export function descreverRepetido(tarefas) {
    const prontos = tarefas.filter(t => t.estado === "concluido");
    if (!prontos.length) return tarefas.length ? "Já está na fila de downloads" : "";
    const formatos = new Set(prontos.map(t => [
        descreverFormatoId(t.formato_id, t.formato_efetivo).replace(/ \(.*?\)/, "").replace(" · ", " "), rotuloTrecho(t),
    ].filter(Boolean).join(", ")));
    return `Já está na biblioteca em ${new Intl.ListFormat("pt-BR", {type: "conjunction"}).format([...formatos].slice(0, 3))}`;
}

/** `avisarErro(titulo, erro, acoes)` mostra a falha num cartão; sem ele, ela fica na linha de status. */
export function inicializarMedia({aoAdicionar = () => {}, aoConsultar = () => {}, motorPronto = () => true, avisarErro = null, aoAbrir = () => {}, aoVarios = null, filaOcupada = () => false} = {}) {
    const $ = id => document.getElementById(id);
    const formulario = $("form-media");
    const campoUrl = $("url-media");
    const botaoLimpar = $("limpar-url");
    const botao = $("consultar-media");
    const cancelar = $("cancelar-consulta");
    const status = $("status-media");
    const resultado = $("resultado-media");

    const titulo = $("media-titulo");
    const autor = $("media-autor");
    const inscritos = $("media-inscritos");
    const avatar = $("media-avatar");
    const duracao = $("media-duracao");
    const plataforma = $("media-plataforma");
    const publicacao = $("media-publicacao");
    const visualizacoes = $("media-visualizacoes");
    const miniatura = $("media-miniatura");
    const link = $("media-link");
    const adicionar = $("adicionar-fila");
    const aviso = $("formatos-aviso");
    const escolha = $("escolha-playlist");
    let dadosAtuais = null;
    let adicionando = false;
    // Cada consulta recebe um número; respostas de consultas anteriores são descartadas.
    let sequencia = 0;
    let controlador = null;
    // Invalida o aviso da consulta anterior quando o endereço ou a consulta muda.
    let fecharErro = null;
    let plataformas = null;
    const playlist = criarPainelPlaylist({
        aoAdicionar: (resultado, mensagem) => {
            aoAdicionar();
            if (resultado?.criadas > 0 && mensagem) {
                limparUrl();
                atualizarStatus(mensagem, "sucesso");
            }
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
        descreverPedido();
        atualizarAdicionar();
    }, aoPonta: mostrarQuadro});

    /** O botão diz o que vai ser baixado: "Baixar trecho" e, no fim, "804p, ≈ 26 MB". */
    function descreverPedido() {
        const rotulo = $("adicionar-rotulo");
        const opcao = formatos?.obterOpcao();
        if (!rotulo) return;
        const bytes = trecho?.estimar();
        const emTrecho = Boolean(trecho?.obterModo() === "trecho");
        rotulo.textContent = emTrecho ? "Baixar trecho" : opcao?.aba === "audio" ? "Baixar áudio" : "Baixar vídeo";
        const tamanho = bytes ? formatarTamanho(bytes) : emTrecho ? null : opcao?.tamanho;
        $("adicionar-resumo").textContent = opcao ? [opcao.curta, tamanho === "Não informado" ? null : tamanho].filter(Boolean).join(", ") : "";
    }

    // ----- O quadro onde o trecho começa ou termina, no lugar da capa.
    const quadro = $("media-quadro");
    const legenda = $("media-quadro-legenda");
    let fonteQuadros = null;
    let quadroPedido = 0;
    async function mostrarQuadro(segundos, ponta) {
        if (!quadro) return;
        const pedido = ++quadroPedido;
        if (segundos === null || !fonteQuadros) { quadro.hidden = legenda.hidden = true; return; }
        legenda.querySelector("span").textContent = ponta === "inicio" ? "Começa aqui" : "Termina aqui";
        legenda.querySelector("strong").textContent = relogio(segundos);
        const {largura, altura} = dadosAtuais.quadros;
        try {
            const nova = document.createElement("canvas");
            nova.width = largura; nova.height = altura;
            await fonteQuadros.desenhar(nova.getContext("2d"), 0, 0, largura, altura, segundos);
            if (pedido !== quadroPedido) return;
            quadro.width = largura; quadro.height = altura;
            quadro.getContext("2d").drawImage(nova, 0, 0);
            quadro.hidden = legenda.hidden = false;
        } catch { if (pedido === quadroPedido) quadro.hidden = legenda.hidden = true; }
    }
    function limparQuadro() {
        quadroPedido += 1;
        fonteQuadros = null;
        if (quadro) quadro.hidden = legenda.hidden = true;
    }
    /** Formato e tamanho da qualidade escolhida, para o resumo do trecho. */
    function informarFormato() {
        const id = formatos.obterSelecionado();
        const opcao = Array.isArray(dadosAtuais?.formatos) ? dadosAtuais.formatos.find(o => o?.id === id) : null;
        trecho.definirFormato(id?.split("-")[0], opcao?.tamanho_estimado_bytes ?? null);
    }
    const formatos = criarSeletorFormatos({aoMudar: () => {
        informarFormato(); descreverPedido(); atualizarAdicionar();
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
        adicionando = true;
        adicionar.ariaBusy = "true";
        atualizarAdicionar();
        aviso.textContent = "Adicionando…";
        const ocupada = filaOcupada();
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
                const titulo = typeof dados.titulo === "string" ? dados.titulo : "Mídia";
                limparUrl();
                // Quando começa na hora, o cartão do andamento já é a resposta. O aviso é para quem fica esperando a vez.
                if (ocupada) mostrarMensagem({tipo: "ok", titulo: "Adicionado à fila", texto: titulo});
                else atualizarStatus(`Adicionado à fila: ${titulo}`, "leitor");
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
        if (link) { link.hidden = true; link.removeAttribute("href"); }
    }

    function apresentarMiniatura(dados) {
        // A capa da prévia já é a da publicação: trocar por ela mesma só faria piscar.
        const jaNaTela = !miniatura.hidden && miniatura.hasAttribute?.("src");
        if (!jaNaTela) limparMiniatura();
        // Shorts, Reels e TikTok: a área acompanha a proporção real, sem esticar a imagem.
        miniatura.parentElement?.classList.toggle("vertical",
            Number.isSafeInteger(dados.altura) && Number.isSafeInteger(dados.largura) && dados.altura > dados.largura);
        const url = obterUrlMiniatura(dados.miniatura);
        if (url !== null && !jaNaTela) {
            miniatura.setAttribute("src", dados.origem ? capaDaConsulta(dados.origem, url) : url);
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
            icone.setAttribute("href", dados.origem ? `#o-${dados.origem}` : "#i-link");
            icone.parentElement.setAttribute("class", dados.origem ? "icone-origem" : "icone icone-plataforma");
        }
        publicacao.textContent = formatarDataCurta(dados.data_publicacao) ?? "Data não informada";
        visualizacoes.textContent = formatarVisualizacoes(dados.visualizacoes);
        // Número exato disponível ao passar o mouse; o compacto serve à leitura rápida.
        visualizacoes.title = Number.isSafeInteger(dados.visualizacoes) ? `${formatarContagem(dados.visualizacoes)} visualizações` : "";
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
        // Durante a consulta, o lugar do resultado já mostra a mídia; as opções entram quando chegam.
        resultado.hidden = estado !== "resultado" && estado !== "carregando";
        if (resultado.dataset) {
            if (estado === "carregando") resultado.dataset.fase = "consultando"; else delete resultado.dataset.fase;
        }
        if (escolha) escolha.hidden = estado !== "escolha";
        playlist.mostrar(estado === "playlist");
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
        playlist.limpar();
        dadosAtuais = null;
        if (aviso) aviso.textContent = "";
        atualizarAdicionar();
        mostrar("inicio");
        atualizarStatus("");
        limparMiniatura();
        formatos.limpar();
        trecho.limpar();
        limparQuadro();
        limparRepetido();
    }

    function alterarUrl() {
        const reconhecida = reconhecerOrigem(campoUrl.value);
        if (reconhecida) plataformas?.marcar(reconhecida);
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
        const instrucao = $("origem-instrucao");
        if (instrucao) instrucao.textContent = origem.instrucao;
        if (ACEITA[origem.id]) campoUrl.placeholder = ACEITA[origem.id].convite;
    }

    obterOrigens().then(origens => {
        plataformas = criarPlataformas($("origens"), origens, {
            aoMarcar: origem => {
                aplicarOrigem(origem);
                // O campo leva a marca da plataforma do link colado ou da última aberta.
                for (const tipo of ["app", "simbolo"]) formulario.querySelector?.(`.origem-${tipo} use`)?.setAttribute("href", `#${tipo === "app" ? "a" : "o"}-${origem.id}`);
            },
            livre: () => !campoUrl.value,
            aoMostrar: id => {
                $("origens-aceita")?.replaceChildren(...(ACEITA[id]?.tipos ?? []).map(tipo => {
                    const item = document.createElement("li");
                    item.append(icone(ICONE_TIPO[tipo]), tipo);
                    return item;
                }));
                const abrir = $("origens-abrir");
                if (!abrir || !ACEITA[id]) return;
                abrir.hidden = false;
                abrir.href = ACEITA[id].site;
                abrir.setAttribute("aria-label", `Abrir o ${NOMES_ORIGEM[id]} em outra aba`);
                abrir.querySelector(".origens-abrir-nome").textContent = ` o ${NOMES_ORIGEM[id]}`;
            },
        });
    }).catch(() => {
        // Sem a lista, a consulta segue sem origem e o backend identifica pelo endereço.
    });

    // ----- Link repetido: a biblioteca responde na hora, antes de a origem responder.
    const jaTem = $("media-ja-tem");
    let repetido = null;
    function limparRepetido() {
        repetido = null;
        if (jaTem) jaTem.hidden = true;
    }
    async function procurarRepetido(url, minha, sinal) {
        const tarefas = jaTem ? await obterDoLink(url, sinal) : [];
        const texto = descreverRepetido(tarefas);
        if (!texto || minha !== sequencia) return;
        // O arquivo inteiro vem antes de um trecho dele.
        const prontos = tarefas.filter(t => t.estado === "concluido");
        repetido = prontos.find(t => t.trecho_fim == null) ?? prontos[0] ?? null;
        jaTem.querySelector("span").textContent = texto;
        jaTem.querySelector("button").hidden = !repetido;
        jaTem.hidden = false;
    }
    jaTem?.querySelector("button").addEventListener("click", () => { if (repetido) aoAbrir(repetido); });

    /** Enquanto a consulta corre: a capa em menos de meio segundo, título e autor logo depois. */
    function anteciparMedia(url, minha, sinal) {
        const nome = plataformas?.origem(reconhecerOrigem(url))?.nome;
        titulo.textContent = nome ? `Consultando ${noNome(nome)}…` : "Consultando…";
        autor.textContent = "";
        if (inscritos) inscritos.hidden = true;
        if (/[?&]list=/.test(url)) return;
        procurarRepetido(url, minha, sinal);
        const capa = capaPeloEndereco(url);
        if (capa) miniatura.setAttribute("src", capaDaConsulta("youtube", capa));
        obterPrevia(url, sinal).then(previa => {
            if (!previa || minha !== sequencia || resultado.dataset?.fase !== "consultando") return;
            titulo.textContent = previa.titulo;
            autor.textContent = previa.autor ?? "";
            if (!capa && previa.miniatura) miniatura.setAttribute("src", capaDaConsulta(previa.origem, previa.miniatura));
        });
    }

    async function consultarMedia(evento) {
        evento.preventDefault();
        const digitado = campoUrl.value.trim();
        if (!digitado) { campoUrl.focus(); return; }
        const varios = aoVarios ? extrairLinks(digitado) : [];
        if (varios.length > 1) { limparUrl(); aoVarios(varios); return; }
        // Quem digita costuma pular o https://.
        if (/^[\w-]+(\.[\w-]+)+\/\S+$/.test(digitado)) campoUrl.value = `https://${digitado}`;
        else if (!/^[a-z][\w+.-]*:\S+$/i.test(digitado)) {
            fecharErro?.();
            const erro = new Error("Cole o endereço completo do vídeo ou da playlist.");
            atualizarStatus(avisarErro ? "" : erro.message, avisarErro ? "" : "erro");
            fecharErro = avisarErro?.("Isto não é um link", erro) ?? null;
            campoUrl.focus();
            return;
        }
        await consultar();
    }

    async function consultar({modo = null} = {}) {
        if (botao.disabled) {
            return;
        }
        const url = campoUrl.value.trim();
        abandonarConsulta();
        const minha = sequencia;
        controlador = new AbortController();
        const playlistPedida = modo === "playlist" || (modo === null && /[?&]list=/.test(url));

        dadosAtuais = null;
        if (aviso) aviso.textContent = "";
        atualizarAdicionar();
        botao.disabled = true;
        botao.ariaBusy = "true";
        botaoLimpar.disabled = true;
        campoUrl.readOnly = true;
        if (cancelar) cancelar.hidden = false;
        aoConsultar();
        mostrar("carregando");
        limparMiniatura();
        playlist.limpar();
        formatos.limpar();
        trecho.limpar();
        limparQuadro();
        limparRepetido();
        atualizarStatus("Buscando as opções…", "carregando");
        anteciparMedia(url, minha, controlador.signal);

        try {
            const dados = await obterMetadados(url, {
                modo, sinal: controlador.signal,
                limiteMs: playlistPedida ? LIMITE_PLAYLIST_MS : LIMITE_CONSULTA_MS,
            });
            if (minha !== sequencia) return;
            if (dados.origem) plataformas?.marcar(dados.origem);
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
            // O link curto só mostra o endereço de verdade agora.
            if (!repetido && dados.url !== url) procurarRepetido(dados.url, minha, controlador.signal);
            trecho.apresentar(dados.duracao);
            if (dados.quadros && dados.duracao > 0) {
                fonteQuadros = criarFonteDaOrigem(dados.origem, dados.quadros, dados.duracao);
                trecho.mostrarQuadros(fonteQuadros);
            }
            informarFormato();
            atualizarAdicionar();
            mostrar("resultado");
            atualizarStatus("Metadados obtidos com sucesso.", "sucesso");
        } catch (erro) {
            if (minha !== sequencia) return;
            mostrar("inicio");
            // Com a central de mensagens, o motivo e o próximo passo vêm num cartão só.
            atualizarStatus(avisarErro ? "" : `Falha na consulta: ${erro.message}`, avisarErro ? "" : "erro");
            fecharErro = avisarErro?.("Não foi possível consultar", erro, [...[acaoAtualizar(erro.message)].filter(Boolean), {rotulo: "Tentar novamente", aoEscolher: () => consultar({modo})}]) ?? null;
        } finally {
            if (minha === sequencia) {
                controlador = null;
                liberarConsulta();
            }
        }
    }

    cancelar?.addEventListener("click", () => {
        invalidarResultado();
        atualizarStatus("Consulta cancelada. Você pode tentar novamente.", "leitor");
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
    // O foco pode ter ficado no botão de um diálogo que acabou de fechar.
    const foco = document.activeElement;
    if (globalThis.matchMedia?.("(pointer: fine)").matches && (foco === document.body || foco?.closest?.("dialog:not([open])"))) {
        campoUrl.focus();
    }
    return {
        atualizarAdicionar,
        /** Deixa o campo vazio e pronto para outro link, mesmo no meio de uma consulta. */
        recomecar() { invalidarResultado(); limparUrl(); },
    };
}
