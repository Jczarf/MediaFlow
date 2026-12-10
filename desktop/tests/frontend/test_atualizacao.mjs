import {test} from "node:test";
import assert from "node:assert/strict";
import {respostaJSON} from "./helpers.mjs";

function no(tag) {
    const ouvintes = {};
    return {
        tag, filhos: [], dataset: {}, atributos: {}, className: "", textContent: "", value: "", hidden: false, checked: false, open: false, isConnected: true,
        get childElementCount() { return this.filhos.length; },
        setAttribute(n, v) { this.atributos[n] = v; }, removeAttribute(n) { delete this[n]; },
        append(...n) { this.filhos.push(...n); }, replaceChildren(...n) { this.filhos = n; }, remove() {},
        addEventListener(n, f) { (ouvintes[n] ??= []).push(f); },
        async emitir(n) { for (const f of ouvintes[n] ?? []) await f({preventDefault() {}, stopPropagation() {}}); },
        showModal() { assert.equal(this.open, false); this.open = true; }, close() { this.open = false; },
        focus() {}, matches() { return false; }, hidePopover() {}, showPopover() {}, contains() { return false; },
    };
}

const BASE = "https://github.com/Jczarf/MediaFlow/releases";
const novidade = extra => ({versao: "0.9.0", publicada: "2027-01-09T10:00:00Z", destaques: ["Um", "Dois"], bytes: 1000,
    arquivo: `${BASE}/download/computador-v0.9.0/a.rpm`, pagina: `${BASE}/tag/computador-v0.9.0`, baixada: false, ignorada: false, ...extra});
const estadoCom = (n, extra) => ({ativada: true, atual: "0.8.0", formato: "rpm", verificado_em: null, novidade: n, mostrar: Boolean(n), ...extra});

async function montar({inicial, verificar = async () => respostaJSON(inicial)}) {
    const elementos = new Map();
    const $ = id => { if (!elementos.has(id)) elementos.set(id, no("div")); return elementos.get(id); };
    const chamadas = [];
    globalThis.document = {getElementById: $, createElement: no, createElementNS: (_, t) => no(t), hidden: false, activeElement: null,
        querySelector: () => null};
    globalThis.fetch = async (rota, opcoes = {}) => {
        const corpo = opcoes.body && JSON.parse(opcoes.body);
        chamadas.push([rota, corpo]);
        if (rota === "/api/atualizacao/verificar") return verificar(corpo);
        if (corpo?.acao) return respostaJSON({...inicial, mostrar: false});
        return respostaJSON(inicial);
    };
    const espera = globalThis.setTimeout;
    globalThis.setTimeout = f => { queueMicrotask(f); return 0; };
    const intervalo = globalThis.setInterval;
    let repeticoes = 0;
    globalThis.setInterval = () => { repeticoes += 1; return 0; };
    const modulo = await import(`../../src/mediaflow/static/js/atualizacao.js?${Math.random()}`);
    let versao;
    try {
        await modulo.inicializarAtualizacao({aoMudar: v => { versao = v; }});
    } finally {
        globalThis.setTimeout = espera;
        globalThis.setInterval = intervalo;
    }
    assert.equal(repeticoes, 0);
    return {$, chamadas, modulo, versao: () => versao};
}

test("consulta silenciosa abre a tela elegível e explica a instalação", async () => {
    const {$, chamadas, versao} = await montar({
        inicial: estadoCom(novidade()),
        verificar: async () => respostaJSON(estadoCom(novidade(), {abrir_automaticamente: true})),
    });
    assert.equal(chamadas.filter(([rota]) => rota.endsWith("/verificar")).length, 1);
    assert.equal($("atualizacao").open, true);
    assert.equal($("titulo-atualizacao").textContent, "MediaFlow 0.9.0");
    assert.equal($("lista-novidades").filhos.length, 2);
    assert.equal($("baixar-atualizacao").href, `${BASE}/download/computador-v0.9.0/a.rpm`);
    assert.equal(versao().versao, "0.9.0");
    await $("baixar-atualizacao").emitir("click");
    await new Promise(r => setTimeout(r, 5));
    assert.deepEqual(chamadas.at(-1), ["/api/atualizacao", {acao: "baixar", versao: "0.9.0"}]);
    assert.equal($("selo-atualizacao").textContent, "Instalação não confirmada");
    assert.equal($("instalar-atualizacao").hidden, false);
    assert.equal($("ignorar-atualizacao").hidden, true);
    await $("adiar-atualizacao").emitir("click");
    assert.equal($("atualizacao").open, false);
    assert.equal(chamadas.filter(c => c[1]?.acao === "adiar").length, 0);
});

for (const [botao, acao] of [["fechar-atualizacao", "adiar"], ["adiar-atualizacao", "adiar"], ["ignorar-atualizacao", "ignorar"]]) {
    test(`${botao} fecha a tela e guarda a decisão`, async () => {
        const {$, chamadas} = await montar({inicial: estadoCom(novidade())});
        await $("ver-novidades-atualizacao").emitir("click");
        await $(botao).emitir("click");
        assert.equal($("atualizacao").open, false);
        assert.deepEqual(chamadas.at(-1), ["/api/atualizacao", {acao, versao: "0.9.0"}]);
    });
}

test("outra aba, em dia ou calada, a tela não se abre", async () => {
    for (const caso of [{inicial: estadoCom(novidade())}, {inicial: estadoCom(null)},
        {inicial: estadoCom(novidade(), {mostrar: false})}]) {
        assert.equal((await montar(caso)).$("atualizacao").open, false);
    }
});

test("sem rede, a consulta automática não mostra nada e a pedida explica e deixa tentar de novo", async () => {
    let falhar = true;
    const {$} = await montar({inicial: estadoCom(null),
        verificar: async () => falhar ? respostaJSON({detail: "Não foi possível conectar ao GitHub."}, 503) : respostaJSON(estadoCom(novidade()))});
    assert.equal($("atualizacao").open, false);
    await $("verificar-atualizacao").emitir("click");
    await new Promise(r => setTimeout(r, 5));
    assert.equal($("titulo-atualizacao").textContent, "Não foi possível verificar");
    assert.match($("texto-atualizacao").textContent, /conectar ao GitHub.*continuar usando a versão 0\.8\.0/);
    assert.equal($("tentar-atualizacao").hidden, false);
    falhar = false;
    await $("tentar-atualizacao").emitir("click");
    assert.equal($("titulo-atualizacao").textContent, "MediaFlow 0.9.0");
});

test("fechar durante a consulta não reabre a tela", async () => {
    let liberar;
    const {$} = await montar({inicial: estadoCom(null), verificar: corpo => corpo.manual
        ? new Promise(r => { liberar = () => r(respostaJSON(estadoCom(novidade()))); }) : Promise.resolve(respostaJSON(estadoCom(null)))});
    const clique = $("verificar-atualizacao").emitir("click");
    await $("fechar-atualizacao").emitir("click");
    liberar();
    await clique;
    await new Promise(r => setTimeout(r, 5));
    assert.equal($("atualizacao").open, false);
});

test("preferência que não grava volta ao que era", async () => {
    const {$} = await montar({inicial: estadoCom(null)});
    globalThis.fetch = async () => respostaJSON({detail: "Não foi possível salvar."}, 503);
    $("avisar-atualizacao").checked = false;
    await $("avisar-atualizacao").emitir("change");
    assert.equal($("avisar-atualizacao").checked, true);
    assert.equal($("avisar-atualizacao").disabled, false);
});

test("só a falha de extrator sugere atualizar, e só quando há versão", async () => {
    const falha = "O YouTube recusou a solicitação. Uma versão mais nova do MediaFlow, com o yt-dlp atualizado, costuma resolver.";
    const comVersao = (await montar({inicial: estadoCom(novidade({ignorada: true}), {mostrar: false})})).modulo;
    assert.equal(comVersao.acaoAtualizar(falha).rotulo, "Atualizar para a 0.9.0");
    assert.equal(comVersao.acaoAtualizar("Este vídeo é privado."), null);
    assert.equal((await montar({inicial: estadoCom(null)})).modulo.acaoAtualizar(falha), null);
});

test("situações da tela: em dia, sem arquivo para o sistema, baixada e endereço estranho", async () => {
    const {descrever, enderecoOficial} = await import("../../src/mediaflow/static/js/atualizacao.js");
    assert.equal(descrever(estadoCom(null), "nova").titulo, "Você está em dia");
    const semArquivo = descrever(estadoCom(novidade({arquivo: null}), {formato: "fonte"}), "nova");
    assert.equal(semArquivo.rotuloBaixar, "Abrir a página da versão");
    assert.equal(semArquivo.baixar, `${BASE}/tag/computador-v0.9.0`);
    const baixada = descrever(estadoCom(novidade({baixada: true})), "nova");
    assert.equal(baixada.selo, "Instalação não confirmada");
    assert.match(baixada.texto, /ainda está usando a 0\.8\.0/);
    assert.equal(baixada.rotuloBaixar, "Abrir link novamente");
    assert.ok(baixada.passos.length);
    for (const url of ["javascript:alert(1)", "https://exemplo.invalid/releases/", "http://github.com/a/b/releases/", null]) assert.equal(enderecoOficial(url), null);
});


test("página sem pacote não é marcada como download e a consulta manual continua disponível", async () => {
    const {$, chamadas} = await montar({inicial: estadoCom(novidade({arquivo: null}), {formato: "fonte"})});
    await $("ver-novidades-atualizacao").emitir("click");
    await $("baixar-atualizacao").emitir("click");
    assert.equal(chamadas.at(-1)[1].acao, "adiar");
    assert.notEqual($("selo-atualizacao").textContent, "Instalação não confirmada");
    await $("verificar-atualizacao").emitir("click");
    await new Promise(r => setTimeout(r, 5));
    assert.deepEqual(chamadas.at(-1), ["/api/atualizacao/verificar", {manual: true}]);
});
