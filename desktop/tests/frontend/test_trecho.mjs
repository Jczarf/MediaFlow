import { test } from "node:test";
import assert from "node:assert/strict";

import {
    avaliarTrecho, digitosDe, digitosDeTempo, lerTempo, mascararTempo, relogio, rotuloTrecho,
} from "../../src/mediaflow/static/js/trecho.js";

test("máscara preenchida da direita, como um cronômetro", () => {
    assert.equal(mascararTempo(""), "");
    assert.equal(mascararTempo("5"), "0:05");
    assert.equal(mascararTempo("230"), "2:30");
    assert.equal(mascararTempo("1000"), "10:00");
    assert.equal(mascararTempo("13000"), "1:30:00");
    assert.equal(digitosDeTempo("2:30"), "230");
    assert.equal(digitosDeTempo("12a34:56789"), "123456");
    // Apagar volta a 0:00; digitar sobre 0:00 continua da direita.
    assert.equal(digitosDeTempo("0:0"), "0");
    assert.equal(digitosDeTempo("0:00200"), "200");
});

test("leitura valida segundos e minutos e volta pelos atalhos", () => {
    assert.equal(lerTempo(""), null);
    assert.deepEqual(lerTempo("230"), {segundos: 150});
    assert.deepEqual(lerTempo("260"), {erro: "Os segundos vão de 00 a 59."});
    assert.match(lerTempo("9000").erro, /H:MM:SS/);
    for (const s of [0, 5, 59, 60, 150, 3599, 3600, 3723]) assert.deepEqual(lerTempo(digitosDe(s)), {segundos: s});
    assert.equal(relogio(521), "8:41");
    assert.equal(relogio(3723), "1:02:03");
});

test("avaliação explica cada problema no campo certo", () => {
    assert.deepEqual(avaliarTrecho("230", "900", 600).trecho, {inicio: 150, fim: 540});
    assert.equal(avaliarTrecho("", "900", 600).erroInicio, "Informe o início.");
    assert.equal(avaliarTrecho("0", "1001", 600).erroFim, "Passa da duração da mídia (10:00).");
    assert.equal(avaliarTrecho("1000", "1000", 600).erroInicio, "Começa depois do fim da mídia (10:00).");
    assert.equal(avaliarTrecho("500", "430", 600).erroFim, "O fim precisa ser depois do início.");
    assert.equal(avaliarTrecho("0", "100", null).trecho, null);
    // Duração fracionária: o fim pode ir até o segundo inteiro seguinte.
    assert.equal(avaliarTrecho("0", "1001", 600.4).erroFim, null);
    assert.equal(avaliarTrecho("0", "1000", 600).inteiro, true);
    assert.equal(avaliarTrecho("1", "1000", 600).inteiro, false);
});

test("rótulo do trecho na fila e na biblioteca", () => {
    assert.equal(rotuloTrecho({trecho_inicio: 150, trecho_fim: 540}), "trecho 2:30–9:00");
    assert.equal(rotuloTrecho({trecho_inicio: null, trecho_fim: null}), "");
    assert.equal(rotuloTrecho(undefined), "");
});
