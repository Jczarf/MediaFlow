import {test} from "node:test";
import assert from "node:assert/strict";

const guardado = new Map();
globalThis.localStorage = {getItem: c => guardado.get(c) ?? null, setItem: (c, v) => guardado.set(c, v)};
const {lembrarPonto, ondeParou, valeLembrar} = await import("../../src/mediaflow/static/js/retomada.js");
const video = id => ({id, formato_id: "mp4-1080"});

test("só vale lembrar o meio de uma mídia que não seja curta", () => {
    assert.equal(valeLembrar(30, 59), false);
    assert.equal(valeLembrar(9, 600), false);
    assert.equal(valeLembrar(10, 600), true);
    // Os últimos 5% (ou 10 s) contam como visto.
    assert.equal(valeLembrar(571, 600), false);
    assert.equal(valeLembrar(51, 60), false);
    assert.equal(valeLembrar(5, Number.NaN), false);
});

test("guarda o ponto, esquece quando recomeça ou termina", () => {
    lembrarPonto(video("a"), 150.7, 300);
    assert.deepEqual(ondeParou("a"), {segundos: 150, parte: .5});
    lembrarPonto(video("a"), 2, 300);
    assert.equal(ondeParou("a"), null);
    lembrarPonto(video("a"), 150, 300);
    lembrarPonto(video("a"), 299, 300);
    assert.equal(ondeParou("a"), null);
    assert.equal(ondeParou("nunca"), null);
});

test("de áudio, só o que é longo", () => {
    lembrarPonto({id: "m", formato_id: "mp3-320"}, 100, 240);
    assert.equal(ondeParou("m"), null);
    lembrarPonto({id: "m", formato_id: "m4a-original"}, 1000, 3600);
    assert.equal(ondeParou("m").segundos, 1000);
});

test("com muitas mídias, saem as mais antigas", () => {
    for (let n = 0; n < 405; n += 1) lembrarPonto(video(`v${n}`), 100, 300, 5_000_000_000_000 + n);
    assert.equal(ondeParou("v404").segundos, 100);
    assert.equal(ondeParou("v3"), null);
    assert.equal(Object.keys(JSON.parse(guardado.get("mediaflow:retomada"))).length, 400);
});

test("o que outra aba guardou não se perde, e conteúdo estranho é ignorado", () => {
    guardado.set("mediaflow:retomada", JSON.stringify({outra: [120, 300, 1], ruim: "x", curta: [5, 20, 1]}));
    lembrarPonto(video("minha"), 60, 300);
    assert.equal(ondeParou("outra").segundos, 120);
    assert.equal(ondeParou("ruim"), null);
    assert.deepEqual(Object.keys(JSON.parse(guardado.get("mediaflow:retomada"))).sort(), ["minha", "outra"]);
    guardado.set("mediaflow:retomada", "{");
    lembrarPonto(video("minha"), 90, 300);
    assert.equal(ondeParou("minha").segundos, 90);
});
