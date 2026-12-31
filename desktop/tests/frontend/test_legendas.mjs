import assert from "node:assert/strict";
import { test } from "node:test";
import { idiomaParecido, nomeDoIdioma } from "../../src/mediaflow/static/js/legendas.js";

test("a escolha vale para outra variante do mesmo idioma", () => {
    assert.equal(idiomaParecido(["pt", "en"], "pt-BR"), "pt");
    assert.equal(idiomaParecido(["pt-PT", "pt-BR"], "pt-BR"), "pt-BR");
    assert.equal(idiomaParecido(["en"], "pt-BR"), null);
    assert.equal(idiomaParecido(["en"], null), null);
});

test("o idioma aparece em português", () => {
    assert.equal(nomeDoIdioma("pt-BR"), "Português (Brasil)");
    assert.equal(nomeDoIdioma("en"), "Inglês");
    assert.equal(nomeDoIdioma("código ruim"), "Código ruim");
});
