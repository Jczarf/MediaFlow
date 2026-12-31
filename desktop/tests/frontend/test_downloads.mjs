import {test} from "node:test";
import assert from "node:assert/strict";
import {apresentarConjunto, apresentarProgresso, descreverParada, detalharEstado, perguntaRemocao, resumirFila, rotuloAviso, tituloDocumento, itensRestantesGrupo} from "../../src/mediaflow/static/js/fila-apresentacao.js";
import {criarMiniatura} from "../../src/mediaflow/static/js/miniatura.js";
import {formatarBytes, formatarETA, formatarContagem} from "../../src/mediaflow/static/js/formatacao.js";
import {formatarTamanho} from "../../src/mediaflow/static/js/formatos.js";
import {criarDownload, criarPlaylist, cancelarDownload, repetirDownload} from "../../src/mediaflow/static/js/api.js";
import {respostaJSON} from "./helpers.mjs";

test("métricas desconhecidas não inventam progresso", () => {
    assert.deepEqual(apresentarProgresso({estado:"baixando", progresso:null}),
        {texto:"Baixando", percentual:null, velocidade:"—", eta:"—", cancelavel:true, repetivel:false});
});
test("progresso estimado distingue tamanho aproximado", () => {
    const p = apresentarProgresso({estado:"baixando", progresso:{percentual:62,total_estimado:true,velocidade_bytes_s:18400000,eta_transferencia_s:26}});
    assert.equal(p.texto,"≈\u00A062%");
    assert.equal(p.velocidade,"18,4\u00A0MB/s");
    assert.equal(p.eta,"00:00:26");
});
test("processamento e conclusão distinguem transferência e tarefa", () => {
    assert.equal(apresentarProgresso({estado:"processando"}).percentual,null);
    assert.equal(apresentarProgresso({estado:"concluido"}).percentual,100);
    assert.equal(apresentarProgresso({estado:"cancelando"}).cancelavel,false);
    assert.equal(apresentarProgresso({estado:"falhou"}).cancelavel,false);
});
test("formatação estável", () => {
    assert.equal(formatarBytes(null),"—");
    assert.equal(formatarBytes(0),"0\u00A0B");
    assert.equal(formatarETA(null),"—");
    assert.equal(formatarETA(3661),"01:01:01");
});
test("criação e cancelamento usam cabeçalho de proteção", async t => {
    const f=t.mock.method(globalThis,"fetch",async()=>respostaJSON({id:"teste"}));
    await criarDownload({url:"x",formato_id:"mp3-320"});
    await cancelarDownload("a/b");
    assert.equal(f.mock.calls[0].arguments[1].headers["X-MediaFlow"],"1");
    assert.equal(f.mock.calls[1].arguments[0],"/api/downloads/a%2Fb/cancelar");
    assert.equal(f.mock.calls[1].arguments[1].headers["X-MediaFlow"],"1");
});

// Regressões de apresentação com valores extremos.
test("unidade escolhida após o arredondamento", () => {
    assert.equal(formatarBytes(999), "999\u00A0B");
    assert.equal(formatarBytes(999_999), "1\u00A0MB");
    assert.equal(formatarBytes(999_949), "999,9\u00A0KB");
    assert.equal(formatarBytes(1e15), "1\u00A0PB");
    assert.equal(formatarTamanho(999_999), "≈\u00A01\u00A0MB");
    assert.equal(formatarTamanho(999_994), "≈\u00A0999,99\u00A0KB");
});
test("ETA longo não cresce sem limite", () => {
    assert.equal(formatarETA(359_999), "99:59:59");
    assert.equal(formatarETA(360_000), "> 99 h");
    assert.equal(formatarETA(9e8), "> 99 h");
    assert.equal(formatarETA(0.4), "00:00:01");
});
test("transferência em andamento nunca exibe 100%", () => {
    const baixando = percentual => apresentarProgresso({estado:"baixando", progresso:{percentual}});
    assert.equal(baixando(99.96).texto, "99,9%");
    assert.equal(baixando(99.96).percentual, 99.9);
    assert.equal(baixando(100).texto, "100%");
    assert.equal(baixando(142).percentual, 100);
    assert.equal(baixando(-3).texto, "0%");
});
test("contagens usam separador de milhar", () => {
    assert.equal(formatarContagem(1), "1");
    assert.equal(formatarContagem(1284), "1.284");
    assert.equal(formatarContagem(1_000_000), "1.000.000");
});

test("pergunta a remoção só depois da segunda falha do link", () => {
    assert.equal(perguntaRemocao({estado: "falhou", falhas: 1}), "");
    assert.equal(perguntaRemocao({estado: "falhou"}), "");
    assert.equal(perguntaRemocao({estado: "falhou", falhas: 2}), "Este link já falhou 2 vezes. Remover da fila? Na próxima falha, ele sai sozinho.");
    assert.equal(perguntaRemocao({estado: "pendente", falhas: 3}), "");
});

test("resume a fila, com os problemas só quando há", () => {
    assert.equal(resumirFila({ativas: 1, pendentes: 1200, problemas: 0}), "1 em andamento · 1.200 na fila");
    assert.equal(resumirFila({ativas: 0, pendentes: 3, problemas: 2}), "0 em andamento · 3 na fila · 2 não concluídos");
});

test("somente terminais sem sucesso e não arquivados podem ser repetidos", () => {
    for (const estado of ["falhou", "cancelado", "interrompido"])
        assert.equal(apresentarProgresso({estado}).repetivel, true, estado);
    for (const estado of ["pendente", "preparando", "baixando", "processando", "cancelando", "concluido"])
        assert.equal(apresentarProgresso({estado}).repetivel, false, estado);
    assert.equal(apresentarProgresso({estado:"falhou", arquivado:true}).repetivel, false);
});
test("repetição usa cabeçalho de proteção e o identificador codificado", async t => {
    const f = t.mock.method(globalThis, "fetch", async () => respostaJSON({id:"nova"}));
    assert.deepEqual(await repetirDownload("a/b"), {id:"nova"});
    const [url, opcoes] = f.mock.calls[0].arguments;
    assert.equal(url, "/api/downloads/a%2Fb/repetir");
    assert.equal(opcoes.method, "POST");
    assert.equal(opcoes.headers["X-MediaFlow"], "1");
});

test("aviso do motor tem rótulo curto e acionável", () => {
    assert.equal(rotuloAviso([{codigo:"ytdlp_desatualizado", mensagem:"x"}]), "Motor ativo · atualize o yt-dlp");
    assert.equal(rotuloAviso([{codigo:"outro", mensagem:"x"}]), "Motor ativo · ver Configurações");
});

test("título da aba acompanha a tarefa ativa", () => {
    assert.equal(tituloDocumento([]), "MediaFlow");
    assert.equal(tituloDocumento([{estado:"preparando"}]), "Preparando · MediaFlow");
    assert.equal(tituloDocumento([{estado:"baixando", progresso:{percentual:62.4}}]), "62,4% · MediaFlow");
    assert.equal(tituloDocumento([{estado:"baixando", progresso:{percentual:62, total_estimado:true}}]), "≈\u00A062% · MediaFlow");
    assert.equal(tituloDocumento([{estado:"processando"}]), "Processando · MediaFlow");
});

test("vários downloads viram uma medida só", () => {
    const baixando = percentual => ({estado: "baixando", titulo: `Vídeo ${percentual}`, progresso: {percentual}});
    assert.equal(apresentarConjunto([{estado: "concluido"}]), null);
    // Um só mostra o próprio nome; o concluído ao lado não conta.
    assert.deepEqual(apresentarConjunto([baixando(40), {estado: "concluido"}]),
        {percentual: 40, texto: "40%", completo: false});
    assert.deepEqual(apresentarConjunto([baixando(80), baixando(41), {estado: "preparando"}]),
        {percentual: 40.3, texto: "40%", completo: false});
    // Sem medida nenhuma: o que todos fazem, ou só que há trabalho em andamento.
    assert.equal(apresentarConjunto([{estado: "preparando"}, {estado: "preparando"}]).texto, "Preparando");
    assert.deepEqual(apresentarConjunto([{estado: "processando"}, {estado: "processando"}]),
        {percentual: null, texto: "Processando", completo: true});
    assert.equal(apresentarConjunto([{estado: "preparando"}, {estado: "processando"}]).texto, "Em andamento");
    assert.equal(tituloDocumento([baixando(20), baixando(60)]), "40% · MediaFlow");
});

test("a origem parada diz o motivo e a hora", () => {
    const agora = new Date(2026, 11, 24, 14, 30).getTime();
    const em = s => new Date(agora + s * 1000).toISOString();
    assert.equal(descreverParada({origem: "youtube", motivo: "rede", proxima_tentativa: em(15)}, agora),
        "Sem resposta do YouTube. Nova tentativa em instantes.");
    assert.equal(descreverParada({origem: "twitter", motivo: "limite", proxima_tentativa: em(420)}, agora),
        "O X limitou a conexão. Nova tentativa às 14:37.");
    assert.equal(descreverParada({origem: "youtube", motivo: "recusa", proxima_tentativa: em(5)}, agora),
        "O YouTube recusou o pedido. Nova tentativa em instantes.");
    assert.equal(detalharEstado({estado: "pendente", tentativas: 0}), "");
    assert.equal(detalharEstado({estado: "pendente", tentativas: 1}), "1 tentativa sem resposta");
    assert.equal(detalharEstado({estado: "pendente", tentativas: 3}), "3 tentativas sem resposta");
});

test("o ícone do tipo some quando a miniatura carrega e volta se ela falhar", () => {
    // O SVG não tem `hidden` como propriedade: só o atributo conta.
    const criar = tag => {
        const ouvintes = {}, atributos = new Map();
        return {tag, filhos: [], dataset: {}, classList: {add() {}}, textContent: "",
            append(...n) { this.filhos.push(...n); }, querySelector() { return this.filhos[0]; },
            setAttribute: (n, v) => atributos.set(n, v), getAttribute: n => atributos.get(n) ?? null,
            removeAttribute: n => atributos.delete(n),
            toggleAttribute: (n, f) => f ? atributos.set(n, "") : atributos.delete(n),
            addEventListener: (n, f) => { ouvintes[n] = f; }, emitir: n => ouvintes[n]()};
    };
    const anterior = globalThis.document;
    globalThis.document = {createElement: criar, createElementNS: (_, t) => criar(t)};
    try {
        const {caixa, atualizar} = criarMiniatura();
        const [marcador, img] = caixa.filhos;
        atualizar({formato_id: "mp4-720", miniatura: "https://i.ytimg.com/vi/x/1.jpg", duracao: 10});
        img.emitir("load");
        assert.equal(marcador.getAttribute("hidden"), "");
        img.emitir("error");
        assert.equal(marcador.getAttribute("hidden"), null);
        img.emitir("load");
        atualizar({formato_id: "mp3-320", miniatura: null, duracao: 10});
        assert.equal(marcador.getAttribute("hidden"), null);
        // Na biblioteca, vale a capa guardada pelo MediaFlow, e não o endereço da origem.
        atualizar({id: "0a1b", estado: "concluido", formato_id: "mp3-320", miniatura: "https://i.ytimg.com/vi/x/1.jpg", duracao: 10});
        assert.equal(img.src, "/api/downloads/0a1b/capa");
    } finally { globalThis.document = anterior; }
});

test("paginação de playlist conta pendentes e terminais repetíveis, exclui ativos e concluídos", () => {
    const contagem = {pendente: 5, falhou: 2, cancelado: 1, interrompido: 2,
        baixando: 1, preparando: 1, processando: 1, cancelando: 1, concluido: 20};
    assert.equal(itensRestantesGrupo(contagem, 4), 6);
    assert.equal(itensRestantesGrupo(contagem, 10), 0);
    assert.equal(itensRestantesGrupo({}, 0), 0);
});

test("reenvio sem confirmação usa a mesma chave e nova ação gera outra", async t => {
    const chaves = [];
    const corpo = {url: "reenvio", formato_id: "mp3-320"};
    t.mock.method(globalThis, "fetch", async (_url, opcoes) => {
        chaves.push(opcoes.headers["Idempotency-Key"]);
        if (chaves.length === 1) throw new Error("resposta perdida");
        return respostaJSON({id: "tarefa"});
    });
    await assert.rejects(criarDownload(corpo));
    assert.equal((await criarDownload(corpo)).id, "tarefa");
    await criarDownload(corpo);
    assert.match(chaves[0], /^[a-f0-9-]{36}$/);
    assert.equal(chaves[0], chaves[1]);
    assert.notEqual(chaves[1], chaves[2]);
});

test("playlist sem resposta válida preserva chave e zero itens confirma operação", async t => {
    const chaves = [];
    t.mock.method(globalThis, "fetch", async (_url, opcoes) => {
        chaves.push(opcoes.headers["Idempotency-Key"]);
        return chaves.length === 1 ? respostaJSON({}) : respostaJSON({grupo: null, criadas: 0, ignoradas: 1});
    });
    const pedido = {url: "playlist-teste"};
    await assert.rejects(criarPlaylist(pedido));
    assert.equal((await criarPlaylist(pedido)).criadas, 0);
    await criarPlaylist(pedido);
    assert.equal(chaves[0], chaves[1]);
    assert.notEqual(chaves[1], chaves[2]);
});

test("requisições simultâneas do mesmo pedido compartilham tentativa", async t => {
    const resposta = Promise.withResolvers();
    const f = t.mock.method(globalThis, "fetch", () => resposta.promise);
    const pedido = {url: "concorrente", formato_id: "mp3-320"};
    const a = criarDownload(pedido), b = criarDownload(pedido);
    assert.equal(f.mock.callCount(), 1);
    resposta.resolve(respostaJSON({id: "mesmo"}));
    assert.deepEqual(await a, await b);
});
