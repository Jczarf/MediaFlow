import assert from "node:assert/strict";
import { test } from "node:test";
import { sortearDepois, sortearNovas } from "../../src/mediaflow/static/js/sorteio.js";

test("o sorteio começa pela atual e não perde nem repete faixas", () => {
    const faixas = ["a", "b", "c", "d", "e"];
    for (let n = 0; n < 200; n++) {
        const sorteadas = sortearDepois(faixas, 2);
        assert.equal(sorteadas[0], "c");
        assert.deepEqual(sorteadas.toSorted(), faixas);
    }
    assert.deepEqual(faixas, ["a", "b", "c", "d", "e"]);
});

test("as novas entram só depois da atual, em qualquer lugar até o fim", () => {
    const lugares = new Set();
    for (const acaso of [0, .34, .67, .999]) {
        const faixas = ["tocou", "atual", "x", "y"];
        sortearNovas(faixas, 1, ["nova"], () => acaso);
        assert.deepEqual(faixas.slice(0, 2), ["tocou", "atual"]);
        lugares.add(faixas.indexOf("nova"));
    }
    assert.deepEqual([...lugares], [2, 3, 4]);
});

test("todas as posições saem com a mesma frequência", () => {
    const vezes = Array(4).fill(0);
    for (let n = 0; n < 8000; n++) vezes[sortearDepois(["a", "b", "c", "d", "e"], 0).indexOf("e") - 1]++;
    for (const v of vezes) assert.ok(Math.abs(v - 2000) < 250, String(vezes));
});
