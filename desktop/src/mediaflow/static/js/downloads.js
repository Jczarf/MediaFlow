// Fila de downloads: itens com miniatura, progresso e menu de ações; polling sem concorrência.
import {
    obterSecoesDaFila, obterMotor, obterDownload, cancelarDownload, repetirDownload, abrirDestino, cancelarGrupo, repetirGrupo,
    removerDaFila, removerProblemas, repetirProblemas, removerGrupoDaFila,
} from "./api.js";
import {
    avisarComDesfazer, avisarPeloSistema, avisosDoSistemaDisponiveis, avisosDoSistemaPermitidos, marcarIconeDaAba,
} from "./avisos.js";
import { acaoAtualizar } from "./atualizacao.js";
import { fecharMensagem, mensagemAberta, mostrarErro, mostrarMensagem } from "./mensagens.js";
import { criarIconeOrigem } from "./origens.js";
import { descreverFormatoId, formatarBytes, formatarContagem } from "./formatacao.js";
import { criarMenu, icone } from "./menu.js";
import { dialogoBiblioteca } from "./biblioteca-grupos.js";
import { rotuloTrecho } from "./trecho.js";
import { criarMiniatura } from "./miniatura.js";
import { ATIVOS, ANDAMENTO, rotulosDaFila, apresentarProgresso, resumirFila,
    perguntaRemocao, detalharEstado, tituloDocumento, rotuloAviso, resumirGrupo, itensRestantesGrupo } from "./fila-apresentacao.js";

// Limites iniciais e incrementos da paginação.
const POR_SECAO = {fila: 20, problemas: 20, playlist: 50};
const LIMITE_SECAO = 1000;
const LIMITE_ABERTAS = 50;
// A terceira falha remove o link automaticamente (falhas.py).
const FALHAS_PARA_REMOVER = 3;
const CONFIRMACAO_MS = 4000;
// O concluído fica verde por este tempo e sai da fila: continua na biblioteca.
export const PERMANENCIA_MS = 5000;
// Os últimos instantes são a saída suave (a transição fica no CSS).
const SAIDA_MS = 250;
// Com a aba oculta e downloads em andamento, uma consulta leve para o aviso do sistema.
const INTERVALO_OCULTA_MS = 5000;

function elemento(tag, classe) {
    const el = document.createElement(tag);
    if (classe) el.className = classe;
    return el;
}

export function inicializarDownloads({aoMotor = () => {}, aoTarefas = () => {}, tocar = () => {}} = {}) {
    const $ = id => document.getElementById(id);
    const secoes = Object.fromEntries(["andamento", "fila", "playlists", "problemas"].map(nome => [nome, {
        caixa: $(`fila-secao-${nome}`), titulo: $(`fila-titulo-${nome}`), lista: $(`fila-lista-${nome}`),
        contagem: $(`fila-contagem-${nome}`), mais: $(`fila-mais-${nome}`),
    }]));
    const repetirTodos = $("fila-repetir-todos");
    const limparTodos = $("fila-limpar");
    const contagem = $("fila-contagem");
    const status = $("fila-status");
    const motor = $("estado-motor");
    const linhas = new Map();
    const lista = $("fila-tabela");
    const vazia = $("fila-vazia");
    const limites = {...POR_SECAO};
    // "Limpar" à espera do "Desfazer": problemas encerrados até este instante ficam fora da tela.
    let limpoAte = null;
    let problemaMaisRecente = null;
    let repetindoTodos = false;
    let pronto = false;
    let ativo = false;
    let ocupada = false;
    let novamente = false;
    let focoPendente = null;
    let haAndamento = false;
    // Detecta a transição para concluído entre consultas.
    const estadosAnteriores = new Map();
    // Concluídos que já cumpriram o tempo na tela; o servidor deixa de enviá-los logo depois.
    const dispensados = new Set();
    // Removidos pela pessoa (o servidor recebe depois do "Desfazer") e falhas que ela preferiu manter.
    const removidos = new Set();
    // Falhas à espera de leitura: várias seguidas viram um cartão só.
    let falhasAvisadas = [];
    let removidosAvisados = 0;
    // Falhas já conhecidas; null até a primeira resposta, que não avisa o que aconteceu antes de abrir.
    let falhasConhecidas = null;
    let tentativasSemResposta = 0;
    let filaDesatualizada = false;
    const gruposEmOperacao = new Set();
    const mantidos = new Set();
    const conviteAvisos = $("fila-avisos-sistema");
    const DISPENSOU_AVISOS = "mediaflow:avisos-sistema-dispensados";

    let dispensouAvisos = false;
    try { dispensouAvisos = localStorage.getItem(DISPENSOU_AVISOS) === "1"; } catch { /* Preferência da aba. */ }

    function atualizarConvite() {
        conviteAvisos.hidden = !(haAndamento && avisosDoSistemaDisponiveis() && Notification.permission === "default"
            && !dispensouAvisos);
    }
    $("ativar-avisos-sistema").addEventListener("click", async () => {
        try { await Notification.requestPermission(); } catch { /* recusado pelo navegador */ }
        atualizarConvite();
    });
    $("dispensar-avisos-sistema").addEventListener("click", () => {
        dispensouAvisos = true;
        try { localStorage.setItem(DISPENSOU_AVISOS, "1"); } catch { /* Preferência da aba. */ }
        atualizarConvite();
    });

    function confirmarConclusao(linha, tarefa) {
        // Classe antes do ícone novo: a transição de entrada do visto parte do estado inicial.
        programarSaida(linha, tarefa.id);
        avisarConclusao(tarefa);
    }

    function programarSaida(linha, id) {
        linha.li.classList.add("recem-concluido");
        linha.saida = setTimeout(() => {
            linha.li.classList.add("saindo");
            linha.saida = setTimeout(() => { dispensados.add(id); atualizar(); }, SAIDA_MS);
        }, PERMANENCIA_MS - SAIDA_MS);
    }

    /** Terminou e saiu da fila entre duas consultas (aba oculta): o aviso do sistema ainda é devido. */
    async function conferirConclusao(id) {
        try {
            const tarefa = await obterDownload(id);
            if (tarefa.estado === "concluido") avisarConclusao(tarefa);
        } catch { /* excluída ou servidor indisponível */ }
    }

    function avisarRemocao(tarefa) {
        if (!mensagemAberta("removidos")) removidosAvisados = 0;
        removidosAvisados += 1;
        // Invalida a confirmação associada à falha anterior.
        if (falhasAvisadas.length <= 1) fecharMensagem("falha");
        mostrarMensagem({
            chave: "removidos", tipo: "aviso",
            titulo: removidosAvisados > 1 ? `${formatarContagem(removidosAvisados)} links removidos da fila` : "Link removido da fila",
            texto: `${removidosAvisados > 1 ? "O último: " : ""}${tarefa.titulo || tarefa.url}. Falhou ${formatarContagem(tarefa.falhas)} vezes. ${tarefa.erro ?? ""}`.trim(),
        });
    }

    function avisarFalha(tarefa) {
        // Fora da fila: ou saiu por insistência, ou já foi repetida ou removida por quem viu.
        if (tarefa.arquivado) {
            if ((tarefa.falhas ?? 0) >= FALHAS_PARA_REMOVER) avisarRemocao(tarefa);
            return;
        }
        if (!mensagemAberta("falha")) falhasAvisadas = [];
        falhasAvisadas = [...falhasAvisadas.filter(id => id !== tarefa.id), tarefa.id];
        const varias = falhasAvisadas.length > 1;
        const nome = tarefa.titulo || tarefa.url;
        mostrarMensagem({
            chave: "falha", titulo: varias ? `${formatarContagem(falhasAvisadas.length)} downloads falharam` : "Falha no download",
            texto: [`${varias ? "O último: " : ""}${nome}.`, tarefa.erro ?? "",
                !varias && perguntaRemocao(tarefa) ? "Na próxima falha, ele sai da fila sozinho." : ""].filter(Boolean).join(" "),
            acoes: varias ? [{rotulo: "Ver na fila", aoEscolher: verNaFila}] : [
                ...[acaoAtualizar(tarefa.erro)].filter(Boolean),
                {rotulo: "Tentar novamente", aoEscolher: () => repetirTarefa(tarefa.id)},
                ...(perguntaRemocao(tarefa) ? [{rotulo: "Remover da fila", aoEscolher: () => removerItem(tarefa)}] : []),
            ],
        });
    }

    function verNaFila() {
        const destino = [secoes.problemas, secoes.playlists].find(s => !s.caixa.hidden)?.caixa ?? $("fila-downloads");
        destino.scrollIntoView({block: "start", behavior: "instant"});
        destino.querySelector("button")?.focus({preventScroll: true});
    }

    async function repetirTarefa(id) {
        if (filaDesatualizada || !pronto) {
            mostrarMensagem({tipo: "aviso", titulo: "Fila indisponível", texto: "Aguarde a reconexão antes de tentar novamente."});
            return;
        }
        try {
            // A original é arquivada; o foco segue para a nova tentativa.
            const nova = await repetirDownload(id);
            focoPendente = nova.id;
        } catch (erro) { mostrarErro("Não foi possível tentar de novo", erro); }
        finally { await atualizar(); }
    }

    function avisarConclusao(tarefa) {
        avisarPeloSistema(tarefa.titulo || "Download concluído",
            ["Download concluído", tarefa.tamanho_bytes ? formatarBytes(tarefa.tamanho_bytes) : ""].filter(Boolean).join(" · "));
    }

    $("fila-comecar").addEventListener("click", () => {
        const campo = $("url-media");
        campo.focus();
        campo.scrollIntoView({block: "center", behavior: "instant"});
    });

    const menuFila = criarMenu({rotulo: "Ações da fila", itens: [
        {id: "pasta", rotulo: "Abrir pasta de downloads", icone: "pasta", aoEscolher: () => { abrirPasta(); }},
    ]});
    $("fila-acoes").append(menuFila.botao);

    async function abrirPasta() {
        try { await abrirDestino(); }
        catch (erro) { mostrarErro("Não foi possível abrir a pasta", erro); }
    }

    /** Adia a operação no servidor até expirar o prazo de desfazer. */
    function removerItem(tarefa) {
        if (filaDesatualizada || removidos.has(tarefa.id)) return;
        removidos.add(tarefa.id);
        avisarComDesfazer("Item removido da fila", {
            aoDesfazer: () => { removidos.delete(tarefa.id); atualizar(); },
            aoConfirmar: async () => {
                try { await removerDaFila([tarefa.id], {keepalive: true}); }
                catch (erro) { mostrarErro("Não foi possível remover da fila", erro); }
                // Se o pedido falhou, o item volta; se deu certo, o servidor já não o envia.
                removidos.delete(tarefa.id);
                await atualizar();
            },
        });
        atualizar();
    }

    function limparProblemas() {
        if (filaDesatualizada || limpoAte !== null) return;
        const ate = problemaMaisRecente;
        if (!ate) return;
        const desfazer = () => { if (limpoAte === ate) limpoAte = null; };
        avisarComDesfazer("Itens com problema removidos da fila", {
            aoDesfazer: () => { desfazer(); atualizar(); },
            aoConfirmar: async () => {
                try { await removerProblemas(ate, {keepalive: true}); }
                catch (erro) { mostrarErro("Não foi possível limpar a lista", erro); }
                desfazer();
                await atualizar();
            },
        });
        limpoAte = ate;
        atualizar();
    }

    async function tentarTodos() {
        if (filaDesatualizada || repetindoTodos || !pronto) return;
        repetindoTodos = true;
        repetirTodos.disabled = true;
        try { await repetirProblemas(); }
        catch (erro) { mostrarErro("Não foi possível tentar de novo", erro); }
        finally { repetindoTodos = false; await atualizar(); }
    }

    function criarLinha(id) {
        const li = elemento("li", "item");
        const miniatura = criarMiniatura();
        const info = elemento("div", "item-info");
        const titulo = elemento("p", "item-titulo");
        titulo.dir = "auto";
        const meta = elemento("p", "item-meta");
        const origem = elemento("span", "item-origem");
        const metaTexto = elemento("span");
        meta.append(origem, metaTexto);
        const progresso = elemento("div", "item-progresso");
        const barra = elemento("span", "progresso");
        barra.setAttribute("role", "progressbar");
        barra.setAttribute("aria-valuemin", "0");
        barra.setAttribute("aria-valuemax", "100");
        const valor = elemento("span", "progresso-valor");
        barra.append(valor);
        const percentual = elemento("span", "item-percentual");
        progresso.append(barra, percentual);
        const linhaEstado = elemento("p", "item-estado");
        const iconeEstado = elemento("span");
        const estado = elemento("span", "fila-estado");
        const detalhe = elemento("span", "item-detalhe");
        linhaEstado.append(iconeEstado, estado, detalhe);
        const pergunta = elemento("div", "item-pergunta");
        pergunta.hidden = true;
        const perguntaTexto = elemento("p");
        const remover = elemento("button", "botao-secundario botao-compacto");
        remover.type = "button";
        remover.textContent = "Remover";
        remover.addEventListener("click", () => { removerItem(linha.tarefa); });
        const manter = elemento("button", "botao-texto");
        manter.type = "button";
        manter.textContent = "Manter";
        manter.addEventListener("click", () => {
            mantidos.add(id);
            pergunta.hidden = true;
            linha.menu.botao.focus();
        });
        pergunta.append(perguntaTexto, remover, manter);
        info.append(titulo, meta, progresso, linhaEstado, pergunta);

        const linha = {li, miniatura, titulo, meta, metaTexto, origem, progresso, barra, valor, percentual, iconeEstado, estado, detalhe, pergunta, perguntaTexto,
            tarefa: null, enviando: false, confirmacao: null, saida: null};

        function desarmar() {
            clearTimeout(linha.confirmacao);
            linha.confirmacao = null;
            const item = linha.menu.item("cancelar");
            delete item.dataset.confirmar;
            item.lastChild.textContent = "Cancelar download";
        }

        linha.menu = criarMenu({rotulo: "Ações do download", itens: [
            {id: "tocar", rotulo: "Reproduzir", icone: "tocar", aoEscolher: () => { tocar(linha.tarefa); }},
            {id: "repetir", rotulo: "Tentar novamente", icone: "repetir", aoEscolher: () => { repetir(); }},
            {id: "remover", rotulo: "Remover da fila", icone: "lixeira", perigo: true, aoEscolher: () => { removerItem(linha.tarefa); }},
            {id: "cancelar", rotulo: "Cancelar download", icone: "x", perigo: true, aoEscolher: item => {
                if (linha.enviando || filaDesatualizada) return;
                // Em execução, cancelar descarta o progresso: a primeira escolha só pede confirmação.
                if (ATIVOS.has(linha.tarefa.estado) && !linha.confirmacao) {
                    item.dataset.confirmar = "";
                    item.lastChild.textContent = "Confirmar cancelamento";
                    linha.confirmacao = setTimeout(desarmar, CONFIRMACAO_MS);
                    return false;
                }
                desarmar();
                cancelar();
            }},
        ]});
        linha.menu.menu.addEventListener("menu-fechado", () => { if (linha.confirmacao) desarmar(); });
        const acoes = elemento("div", "item-acoes");
        acoes.append(linha.menu.botao);
        li.append(miniatura.caixa, info, acoes);

        async function cancelar() {
            linha.enviando = true;
            try { await cancelarDownload(id); }
            catch (erro) { mostrarErro("Não foi possível cancelar", erro); }
            finally { linha.enviando = false; await atualizar(); }
        }
        async function repetir() {
            if (linha.enviando || filaDesatualizada || !pronto) return;
            linha.enviando = true;
            try { await repetirTarefa(id); }
            finally { linha.enviando = false; }
        }
        return linha;
    }

    function texto(el, valor) {
        if (el.textContent !== valor) el.textContent = valor;
    }

    function atualizarLinha(l, tarefa) {
        l.tarefa = tarefa;
        const p = apresentarProgresso(tarefa);
        const titulo = tarefa.titulo || tarefa.url;
        l.li.dataset.estado = tarefa.estado;
        texto(l.titulo, titulo);
        l.titulo.title = titulo;
        texto(l.metaTexto, [descreverFormatoId(tarefa.formato_id, tarefa.formato_efetivo), rotuloTrecho(tarefa),
            // Em andamento, o item da playlist sai de baixo do cabeçalho dela: diz de onde veio.
            tarefa.grupo_titulo && ANDAMENTO.has(tarefa.estado) ? `Playlist: ${tarefa.grupo_titulo}` : "",
        ].filter(Boolean).join(" · "));
        if (tarefa.origem && l.origem.dataset.origem !== tarefa.origem) {
            l.origem.dataset.origem = tarefa.origem;
            l.origem.replaceChildren(criarIconeOrigem(tarefa.origem));
        }
        l.miniatura.atualizar(tarefa);

        // Barra: concluído cheio e verde; baixando com percentual; preparo/processamento indeterminados.
        l.progresso.hidden = !["preparando", "baixando", "processando", "concluido"].includes(tarefa.estado);
        l.barra.dataset.estado = tarefa.estado;
        if (p.percentual === null) {
            l.barra.dataset.indeterminado = "";
            l.barra.removeAttribute("aria-valuenow");
            l.valor.style.transform = "scaleX(1)";
            texto(l.percentual, "");
        } else {
            delete l.barra.dataset.indeterminado;
            l.barra.setAttribute("aria-valuenow", String(p.percentual));
            l.valor.style.transform = `scaleX(${p.percentual / 100})`;
            // Concluído já diz "Concluído"; o percentual só informa durante a transferência.
            texto(l.percentual, tarefa.estado === "baixando" ? p.texto : "");
        }
        l.barra.setAttribute("aria-label", `Progresso de ${titulo}`);

        const nomeIcone = tarefa.estado === "concluido" ? "ok" : tarefa.estado === "falhou" ? "erro" : "";
        if (l.iconeEstado.dataset.nome !== nomeIcone) {
            l.iconeEstado.dataset.nome = nomeIcone;
            l.iconeEstado.replaceChildren(...(nomeIcone ? [icone(nomeIcone)] : []));
        }
        texto(l.estado, rotulosDaFila[tarefa.estado] ?? "Estado desconhecido");
        const detalhe = detalharEstado(tarefa);
        texto(l.detalhe, detalhe ? ` · ${detalhe}` : "");

        const concluido = tarefa.estado === "concluido" && tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;
        l.menu.mostrar("tocar", concluido);
        l.menu.mostrar("repetir", p.repetivel);
        l.menu.mostrar("remover", p.repetivel);
        l.menu.mostrar("cancelar", p.cancelavel);
        const pergunta = mantidos.has(tarefa.id) ? "" : perguntaRemocao(tarefa);
        l.pergunta.hidden = !pergunta;
        texto(l.perguntaTexto, pergunta);
        l.menu.item("repetir").disabled = l.enviando || !pronto || filaDesatualizada;
        l.menu.item("cancelar").disabled = l.enviando || !ativo || filaDesatualizada;
        l.menu.item("remover").disabled = filaDesatualizada;
        l.pergunta.querySelectorAll("button").forEach(b => { b.disabled = filaDesatualizada; });
        l.menu.botao.setAttribute("aria-label", `Ações de ${titulo}`);
    }

    // Playlists: um cabeçalho por grupo, recolhido por padrão. O item em andamento fica na
    // primeira seção, então abrir a playlist só é preciso para ver o que falta nela.
    const cabecalhos = new Map();
    const expandidos = new Set();

    function criarCabecalho(grupo) {
        const li = elemento("li", "grupo-fila");
        const alternar = elemento("button", "grupo-alternar");
        alternar.type = "button";
        alternar.append(icone("seta"));
        const textoGrupo = elemento("div");
        const titulo = elemento("p", "grupo-titulo");
        titulo.dir = "auto";
        const resumo = elemento("p", "grupo-resumo");
        const progresso = elemento("progress", "grupo-progresso");
        progresso.max = Math.max(1, grupo.selecionados);
        textoGrupo.append(titulo, resumo, progresso);
        const acoes = elemento("div", "grupo-acoes");
        const cancelar = elemento("button", "botao-secundario botao-compacto");
        cancelar.type = "button";
        cancelar.textContent = "Cancelar restantes";
        const repetir = elemento("button", "botao-secundario botao-compacto");
        repetir.type = "button";
        repetir.textContent = "Repetir itens";
        const remover = elemento("button", "botao-secundario botao-compacto");
        remover.type = "button";
        remover.textContent = "Retirar da fila";
        remover.dataset.acao = "remover-grupo-fila";
        acoes.append(cancelar, repetir, remover);
        li.append(alternar, textoGrupo, acoes);
        const maisItens = elemento("li", "grupo-mais");
        const botaoMais = elemento("button", "botao-texto");
        botaoMais.type = "button";
        botaoMais.addEventListener("click", () => mostrarMais("playlist"));
        maisItens.append(botaoMais);
        const cab = {li, alternar, titulo, resumo, progresso, cancelar, repetir, remover, maisItens, botaoMais, grupo};
        alternar.addEventListener("click", () => {
            if (expandidos.has(cab.grupo.id)) expandidos.delete(cab.grupo.id); else expandidos.add(cab.grupo.id);
            atualizar();
        });
        async function operar(acao) {
            const id = cab.grupo.id;
            if (gruposEmOperacao.has(id) || filaDesatualizada || (acao === "repetir" ? !pronto : !ativo)) return;
            gruposEmOperacao.add(id);
            atualizarCabecalho(cab, cab.grupo, expandidos.has(id));
            try {
                const r = await (acao === "cancelar" ? cancelarGrupo(id) : repetirGrupo(id));
                if (acao === "repetir") expandidos.add(id);
                const n = acao === "cancelar" ? r.canceladas : r.repetidas;
                mostrarMensagem({
                    chave: `grupo-${id}`, tipo: "ok",
                    titulo: acao === "cancelar" ? "Cancelamento da playlist" : "Nova tentativa da playlist",
                    texto: n === 0 ? "Nenhum item precisou de alteração."
                        : `${formatarContagem(n)} ${n === 1 ? "item" : "itens"} ${acao === "cancelar" ? "com cancelamento solicitado" : n === 1 ? "enfileirado novamente" : "enfileirados novamente"}.`,
                });
            } catch (erro) {
                mostrarErro(acao === "cancelar" ? "Não foi possível cancelar a playlist" : "Não foi possível tentar de novo", erro);
            } finally {
                gruposEmOperacao.delete(id);
                await atualizar();
            }
        }
        cancelar.addEventListener("click", () => operar("cancelar"));
        repetir.addEventListener("click", () => operar("repetir"));
        remover.addEventListener("click", async () => {
            const id = cab.grupo.id;
            if (remover.disabled || gruposEmOperacao.has(id)) return;
            const confirmar = await dialogoBiblioteca({
                id: "retirar-playlist-titulo", titulo: "Retirar playlist da fila?",
                texto: "Os itens cancelados, interrompidos ou com falha sairão da fila. Os arquivos concluídos permanecem na biblioteca.",
                rotulo: "Retirar da fila",
            });
            if (!confirmar || gruposEmOperacao.has(id) || filaDesatualizada) return;
            gruposEmOperacao.add(id);
            atualizarCabecalho(cab, cab.grupo, expandidos.has(id));
            try {
                const r = await removerGrupoDaFila(id);
                expandidos.delete(id);
                mostrarMensagem({tipo: "ok", titulo: "Playlist retirada da fila",
                    texto: `${formatarContagem(r.removidos)} itens encerrados retirados. Os arquivos concluídos foram preservados.`});
            } catch (erro) {
                mostrarErro("Não foi possível retirar a playlist da fila", erro);
            } finally {
                gruposEmOperacao.delete(id);
                await atualizar();
            }
        });
        return cab;
    }

    function atualizarCabecalho(cab, grupo, aberto) {
        cab.grupo = grupo;
        texto(cab.titulo, grupo.titulo);
        texto(cab.resumo, resumirGrupo(grupo));
        cab.alternar.setAttribute("aria-expanded", String(aberto));
        cab.alternar.setAttribute("aria-label", `${aberto ? "Recolher" : "Expandir"} a playlist ${grupo.titulo}`);
        const c = grupo.contagem ?? {};
        cab.progresso.max = Math.max(1, grupo.selecionados);
        cab.progresso.value = c.concluido ?? 0;
        cab.progresso.setAttribute("aria-label", `Itens concluídos da playlist ${grupo.titulo}`);
        cab.cancelar.hidden = !((c.pendente ?? 0) + [...ATIVOS].reduce((t, e) => t + (c[e] ?? 0), 0));
        cab.cancelar.disabled = gruposEmOperacao.has(grupo.id) || filaDesatualizada || !ativo;
        cab.repetir.hidden = !((c.falhou ?? 0) + (c.cancelado ?? 0) + (c.interrompido ?? 0));
        cab.repetir.disabled = gruposEmOperacao.has(grupo.id) || filaDesatualizada || !pronto;
        cab.remover.hidden = !cab.cancelar.hidden || cab.repetir.hidden;
        cab.remover.disabled = gruposEmOperacao.has(grupo.id) || filaDesatualizada;
    }

    function mostrarMais(nome) {
        limites[nome] = Math.min(LIMITE_SECAO, limites[nome] + POR_SECAO[nome]);
        atualizar();
    }

    function rotularMais(botao, caixa, faltam, limite) {
        caixa.hidden = faltam <= 0 || limite >= LIMITE_SECAO;
        texto(botao, `Mostrar mais (${formatarContagem(Math.max(0, faltam))})`);
    }

    function renderizar(resposta) {
        filaDesatualizada = false;
        status.removeAttribute("data-desatualizada");
        const {totais} = resposta;
        const visivel = t => !removidos.has(t.id) && (t.estado !== "concluido" || !dispensados.has(t.id));
        const andamento = resposta.andamento.filter(visivel);
        const problemas = resposta.problemas.filter(visivel);
        const emAndamento = new Set(andamento.map(t => t.grupo_id));
        // Retira o grupo concluído junto com seu último item, antes da próxima consulta.
        const grupos = resposta.grupos.filter(g => emAndamento.has(g.id)
            || Object.entries(g.contagem).some(([estado, n]) => estado !== "concluido" && n > 0));
        const recebidas = [...resposta.andamento, ...resposta.fila, ...resposta.problemas, ...Object.values(resposta.itens_grupos).flat()];
        const total = Math.max(0, totais.total - recebidas.filter(t => !visivel(t)).length);
        const totalProblemas = totais.problemas - (resposta.problemas.length - problemas.length);
        const ativa = andamento.find(t => ANDAMENTO.has(t.estado)) ?? null;
        problemaMaisRecente = resposta.problemas[0]?.finalizado_em ?? null;
        document.title = tituloDocumento(ativa);
        // Vazia: mensagem com o próximo passo, em vez de uma lista sem itens.
        vazia.hidden = total > 0;
        lista.hidden = total === 0;
        contagem.hidden = total === 0;
        texto($("fila-resumo"), total > 0 ? resumirFila({...totais, problemas: totalProblemas}) : "O que está baixando e o que falta.");
        const foco = document.activeElement;
        const ids = new Set();
        const gruposVistos = new Set();

        function preencher(secao, montar) {
            let indice = 0;
            // Mesma ordem do servidor sem recriar itens existentes; um item que muda de seção só muda de lugar.
            const colocar = no => {
                if (secao.lista.children[indice] !== no) secao.lista.insertBefore(no, secao.lista.children[indice] ?? null);
                indice += 1;
            };
            montar(colocar);
            secao.caixa.hidden = indice === 0;
        }

        function colocarTarefa(colocar, tarefa, noGrupo = false) {
            ids.add(tarefa.id);
            let l = linhas.get(tarefa.id);
            if (!l) { l = criarLinha(tarefa.id); linhas.set(tarefa.id, l); }
            const anterior = estadosAnteriores.get(tarefa.id);
            estadosAnteriores.set(tarefa.id, tarefa.estado);
            if (anterior && anterior !== "concluido" && tarefa.estado === "concluido") confirmarConclusao(l, tarefa);
            // Já estava concluída quando a página abriu: mesma permanência, sem aviso.
            else if (tarefa.estado === "concluido" && l.saida === null) programarSaida(l, tarefa.id);
            colocar(l.li);
            l.li.classList.toggle("item-grupo", noGrupo);
            atualizarLinha(l, tarefa);
        }

        preencher(secoes.andamento, colocar => { for (const t of andamento) colocarTarefa(colocar, t); });
        texto(secoes.andamento.titulo, ativa ? "Em andamento" : "Concluído");
        preencher(secoes.fila, colocar => { for (const t of resposta.fila) colocarTarefa(colocar, t); });
        preencher(secoes.playlists, colocar => {
            for (const grupo of grupos) {
                const aberto = expandidos.has(grupo.id);
                let cab = cabecalhos.get(grupo.id);
                if (!cab) { cab = criarCabecalho(grupo); cabecalhos.set(grupo.id, cab); }
                gruposVistos.add(grupo.id);
                atualizarCabecalho(cab, grupo, aberto);
                colocar(cab.li);
                const itens = aberto ? resposta.itens_grupos[grupo.id] ?? [] : [];
                for (const t of itens.filter(visivel)) colocarTarefa(colocar, t, true);
                const c = grupo.contagem;
                const faltam = itensRestantesGrupo(c, itens.length);
                rotularMais(cab.botaoMais, cab.maisItens, aberto && itens.length ? faltam : 0, limites.playlist);
                colocar(cab.maisItens);
            }
        });
        preencher(secoes.problemas, colocar => { for (const t of problemas) colocarTarefa(colocar, t); });
        texto(secoes.fila.contagem, formatarContagem(totais.fila));
        texto(secoes.playlists.contagem, formatarContagem(grupos.length));
        texto(secoes.problemas.contagem, formatarContagem(totalProblemas));
        rotularMais(secoes.fila.mais, secoes.fila.mais, totais.fila - resposta.fila.length, limites.fila);
        rotularMais(secoes.problemas.mais, secoes.problemas.mais, totais.problemas - resposta.problemas.length, limites.problemas);
        // Os cancelados ficam: foi uma escolha, e não uma falha a repetir.
        repetirTodos.hidden = totais.repetiveis === 0;
        repetirTodos.disabled = repetindoTodos || !pronto;
        limparTodos.disabled = limpoAte !== null;

        for (const [id, cab] of cabecalhos) {
            if (!gruposVistos.has(id)) { cab.li.remove(); cab.maisItens.remove(); cabecalhos.delete(id); expandidos.delete(id); }
        }
        for (const [id, l] of linhas) {
            if (ids.has(id)) continue;
            const atual = document.activeElement;
            if (l.li.contains(atual) || l.menu.menu.contains(atual)) menuFila.botao.focus();
            clearTimeout(l.saida);
            l.menu.remover();
            l.li.remove();
            linhas.delete(id);
        }
        if (focoPendente) {
            // Nova tentativa além do que a seção mostra: sem pendência futura.
            const l = linhas.get(focoPendente);
            if (l) l.menu.botao.focus();
            focoPendente = null;
        } else if (foco instanceof HTMLElement && lista.contains(foco) && foco !== document.activeElement) {
            // Mudar de seção move o elemento, e o navegador tira o foco dele.
            foco.focus({preventScroll: true});
        }
        // Restaura o foco quando a seção é ocultada.
        if (foco instanceof HTMLElement && foco.closest(".fila-secao[hidden]")) menuFila.botao.focus({preventScroll: true});
        for (const [id, estado] of estadosAnteriores) {
            if (ids.has(id)) continue;
            estadosAnteriores.delete(id);
            // Uma pendente some também ao recolher a playlist; só com a aba oculta ela pode ter terminado entre consultas.
            if (ANDAMENTO.has(estado) || (estado === "pendente" && document.hidden)) conferirConclusao(id);
        }
        const recebidos = new Set(resposta.andamento.map(t => t.id));
        for (const id of dispensados) if (!recebidos.has(id)) dispensados.delete(id);
        const recentes = resposta.falhas_recentes;
        if (falhasConhecidas) for (const t of recentes) if (!falhasConhecidas.has(t.id)) avisarFalha(t);
        falhasConhecidas = new Set(recentes.map(t => t.id));
        texto(contagem, formatarContagem(total));
        texto(status, "");
        tentativasSemResposta = 0;
        fecharMensagem("conexao");
        // Atualiza o indicador da aba e o polling em segundo plano.
        const emCurso = totais.ativas + totais.pendentes;
        haAndamento = emCurso > 0;
        marcarIconeDaAba(emCurso);
        atualizarConvite();
        if (document.hidden) ajustarConsultaOculta();
        aoTarefas(resposta);
    }

    function atualizarMotor(emExecucao, disponivel, reiniciando = false, avisos = [], problemas = []) {
        ativo = emExecucao;
        pronto = disponivel;
        const aviso = pronto && avisos.length > 0;
        motor.dataset.estado = aviso ? "aviso" : pronto ? "pronto" : "indisponivel";
        // Texto explícito: o estado não depende só da cor.
        texto(motor, aviso ? rotuloAviso(avisos) : pronto ? "Motor local ativo" : reiniciando ? "Motor reiniciando…"
            : ativo ? "Motor sem dependências. Veja Configurações." : "Motor indisponível. Reinicie o MediaFlow.");
        aoMotor({pronto, avisos, problemas});
    }

    async function atualizar() {
        if (ocupada) { novamente = true; return; }
        ocupada = true;
        try {
            const [saude, resposta] = await Promise.all([obterMotor(), obterSecoesDaFila({
                ...limites, abertas: [...expandidos].slice(-LIMITE_ABERTAS), problemasApos: limpoAte,
            })]);
            atualizarMotor(saude.ativo === true, saude.pronto === true, saude.reiniciando === true,
                Array.isArray(saude.avisos) ? saude.avisos : [],
                Array.isArray(saude.problemas) ? saude.problemas : []);
            renderizar(resposta);
        } catch {
            filaDesatualizada = true;
            status.dataset.desatualizada = "";
            atualizarMotor(false, false);
            // Exibe o aviso após duas falhas consecutivas de consulta; limpa ao reconectar.
            if (++tentativasSemResposta === 2) {
                mostrarMensagem({
                    chave: "conexao", fixa: true, titulo: "Sem resposta do MediaFlow",
                    texto: "A conexão com o motor local caiu. Tentando de novo; se não voltar, abra o MediaFlow outra vez.",
                });
            }
            texto(status, "Fila desatualizada. Tentando reconectar ao motor…");
            for (const l of linhas.values()) {
                l.menu.item("cancelar").disabled = true;
                l.menu.item("repetir").disabled = true;
                l.menu.item("remover").disabled = true;
                l.pergunta.querySelectorAll("button").forEach(b => { b.disabled = true; });
            }
            for (const cab of cabecalhos.values()) {
                cab.cancelar.disabled = true;
                cab.repetir.disabled = true;
                cab.remover.disabled = true;
            }
            repetirTodos.disabled = true;
            limparTodos.disabled = true;
        } finally {
            ocupada = false;
            if (novamente) { novamente = false; await atualizar(); }
        }
    }

    secoes.fila.mais.addEventListener("click", () => mostrarMais("fila"));
    secoes.problemas.mais.addEventListener("click", () => mostrarMais("problemas"));
    repetirTodos.addEventListener("click", tentarTodos);
    limparTodos.addEventListener("click", limparProblemas);

    // Polling serializado. Ao voltar à aba, atualiza imediatamente.
    let intervaloAbaVisivel = null;
    let intervaloAbaOculta = null;
    // Em segundo plano, consulta a cada 5 s apenas durante downloads com notificações autorizadas.
    function ajustarConsultaOculta() {
        const precisa = document.hidden && haAndamento && avisosDoSistemaPermitidos();
        if (precisa && intervaloAbaOculta === null) intervaloAbaOculta = setInterval(atualizar, INTERVALO_OCULTA_MS);
        if (!precisa && intervaloAbaOculta !== null) { clearInterval(intervaloAbaOculta); intervaloAbaOculta = null; }
    }
    function pausar() {
        clearInterval(intervaloAbaVisivel);
        intervaloAbaVisivel = null;
        ajustarConsultaOculta();
    }
    function retomar() {
        ajustarConsultaOculta();
        if (intervaloAbaVisivel !== null || document.hidden) return;
        atualizar();
        intervaloAbaVisivel = setInterval(atualizar, 1000);
    }
    const aoMudarVisibilidade = () => (document.hidden ? pausar() : retomar());
    document.addEventListener("visibilitychange", aoMudarVisibilidade);
    if (document.hidden) atualizar();
    retomar();
    return {
        atualizar, pronto: () => pronto,
        encerrar: () => {
            for (const l of linhas.values()) clearTimeout(l.saida);
            clearInterval(intervaloAbaVisivel); clearInterval(intervaloAbaOculta); intervaloAbaVisivel = intervaloAbaOculta = null;
            document.removeEventListener("visibilitychange", aoMudarVisibilidade);
        },
    };
}
