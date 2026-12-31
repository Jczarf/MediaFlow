import assert from "node:assert/strict";
import test from "node:test";
import { linhasAVista } from "../../src/mediaflow/static/js/lista-longa.js";

test("desenha só as linhas à vista e a folga, em qualquer ponto da lista", () => {
    assert.deepEqual(linhasAVista(0, 160, 52, 100_000), [0, 10]);
    assert.deepEqual(linhasAVista(52_000, 160, 52, 100_000), [994, 1010]);
    assert.deepEqual(linhasAVista(52 * 99_997, 156, 52, 100_000), [99_991, 100_000]);
});

test("lista curta, vazia ou que encolheu com a rolagem adiante", () => {
    assert.deepEqual(linhasAVista(0, 500, 52, 3), [0, 3]);
    assert.deepEqual(linhasAVista(0, 500, 52, 0), [0, 0]);
    assert.deepEqual(linhasAVista(5200, 160, 52, 4), [4, 4]);
});
