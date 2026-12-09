import {test} from "node:test";
import assert from "node:assert/strict";

function no(tag) {
    const ouvintes = {};
    return {
        tag, filhos: [], dataset: {}, atributos: {}, className: "", textContent: "", pai: null, isConnected: true,
        get childElementCount() { return this.filhos.length; },
        setAttribute(n, v) { this.atributos[n] = v; },
        append(...n) { for (const f of n) { f.pai = this; this.filhos.push(f); } },
        remove() { if (this.pai) this.pai.filhos = this.pai.filhos.filter(f => f !== this); },
        contains() { return false; },
        addEventListener(n, f) { (ouvintes[n] ??= []).push(f); },
        emitir(n, e = {}) { for (const f of ouvintes[n] ?? []) f({stopPropagation() {}, ...e}); },
        matches() { return this.abertaPopover === true; },
        showPopover() { this.abertaPopover = true; },
        hidePopover() { this.abertaPopover = false; },
    };
}

async function montar() {
    globalThis.document = {createElement: no, createElementNS: (_, t) => no(t), activeElement: null, getElementById: () => null};
    const {criarMensagens, DURACAO_MS} = await import("../../src/mediaflow/static/js/mensagens.js");
    const relogio = new Map();
    let n = 0;
    const caixa = no("div");
    const central = criarMensagens(caixa, {
        agendar: (f, ms) => { relogio.set(++n, {f, ms}); return n; },
        cancelar: id => relogio.delete(id),
    });
    const passar = ms => { for (const [id, t] of [...relogio]) if (t.ms <= ms) { relogio.delete(id); t.f(); } };
    return {central, caixa, passar, DURACAO_MS};
}

test("a mensagem some sozinha, mas espera quem está lendo", async () => {
    const {central, caixa, passar, DURACAO_MS} = await montar();
    central.mostrar({titulo: "Falha no download", texto: "Rede.", chave: "a"});
    assert.equal(caixa.filhos.length, 1);
    assert.equal(caixa.filhos[0].atributos.role, "alert");
    assert.equal(caixa.abertaPopover, true);
    caixa.filhos[0].emitir("pointerenter");
    passar(DURACAO_MS);
    assert.equal(central.aberta("a"), true);
    caixa.filhos[0].emitir("pointerleave");
    passar(DURACAO_MS);
    assert.equal(central.aberta("a"), false);
    passar(DURACAO_MS);
    assert.equal(caixa.filhos.length, 0);
    assert.equal(caixa.abertaPopover, false);
});

test("a mesma chave substitui, e no máximo três ficam na tela", async () => {
    const {central, caixa, passar} = await montar();
    central.mostrar({titulo: "Um", chave: "x"});
    const fecharVelha = central.mostrar({titulo: "Dois", chave: "x"});
    central.mostrar({titulo: "Três", chave: "x"});
    assert.equal(caixa.filhos.length, 1);
    // Quem abriu a versão anterior não fecha a atual.
    fecharVelha();
    assert.equal(central.aberta("x"), true);
    for (const c of ["b", "c", "d"]) central.mostrar({titulo: c, chave: c});
    passar(140);
    assert.deepEqual([..."xbcd"].map(c => central.aberta(c)), [false, true, true, true]);
});

test("a fixa não expira, Esc fecha e a ação roda depois de fechar", async () => {
    const {central, caixa, passar, DURACAO_MS} = await montar();
    central.mostrar({titulo: "Sem resposta", chave: "conexao", fixa: true});
    passar(DURACAO_MS);
    assert.equal(central.aberta("conexao"), true);
    caixa.filhos[0].emitir("keydown", {key: "Escape"});
    assert.equal(central.aberta("conexao"), false);
    let aberta = null;
    central.mostrar({titulo: "Falha", chave: "f", acoes: [{rotulo: "Tentar novamente", aoEscolher: () => { aberta = central.aberta("f"); }}]});
    const acoes = caixa.filhos.at(-1).filhos[2];
    acoes.filhos[0].emitir("click");
    assert.equal(aberta, false);
});
