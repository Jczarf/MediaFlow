import { test } from "node:test";
import assert from "node:assert/strict";
import { avisarComDesfazer, inicializarAvisos } from "../../src/mediaflow/static/js/avisos.js";

test("avisos sucessivos preservam a janela de recuperação e sair desfaz pendentes", t => {
    const eventos = [], handlers = new Map(), timers = new Map();
    let proximo = 0;
    const caixa = {dataset: {}, inert: true};
    const texto = {textContent: ""};
    const acao = {firstChild: {textContent: ""}, addEventListener: (e, f) => handlers.set(e, f)};
    const elementos = {"aviso-desfazer": caixa, "aviso-desfazer-texto": texto, "aviso-desfazer-acao": acao};
    t.mock.method(globalThis, "setTimeout", (f, ms) => { const id = ++proximo; timers.set(id, {f, ms}); return id; });
    t.mock.method(globalThis, "clearTimeout", id => timers.delete(id));
    globalThis.document = {getElementById: id => elementos[id]};
    globalThis.addEventListener = (e, f) => handlers.set(e, f);
    t.after(() => { delete globalThis.document; delete globalThis.addEventListener; });
    inicializarAvisos();
    const incluir = nome => avisarComDesfazer(nome, {
        aoDesfazer: () => eventos.push("desfez " + nome), aoConfirmar: () => eventos.push("confirmou " + nome),
    });
    incluir("A"); incluir("B");
    assert.deepEqual(eventos, []);
    assert.equal(timers.size, 1);
    assert.match(texto.textContent, /2 ações pendentes/);
    assert.match(acao.firstChild.textContent, /Desfazer todas/);
    handlers.get("click")();
    assert.deepEqual(eventos, ["desfez B", "desfez A"]);
    assert.equal(timers.size, 0);
    incluir("C"); incluir("D");
    const primeiro = [...timers.values()][0];
    assert.equal(primeiro.ms, 7000);
    primeiro.f();
    assert.deepEqual(eventos, ["desfez B", "desfez A", "confirmou C"]);
    assert.equal(timers.size, 1);
    assert.equal([...timers.values()][0].ms, 7000);
    handlers.get("pagehide")();
    assert.equal(eventos.at(-1), "desfez D");
    assert.equal(caixa.inert, true);
    assert.equal(timers.size, 0);
});
