import { test } from "node:test";
import assert from "node:assert/strict";
import { respostaJSON } from "./helpers.mjs";

import { inicializarInfo } from "../../src/mediaflow/static/js/info.js";


const INFO = {
    nome: "MediaFlow",
    versao: "0.1.0",
    ambiente: "desenvolvimento",
};

const TEXTO_SUCESSO =
    "MediaFlow | Versão: 0.1.0 | Ambiente: desenvolvimento";


function prepararDOM(t) {
    const eventos = new Map();

    const botao = {
        disabled: false,

        addEventListener(evento, funcao) {
            eventos.set(evento, funcao);
        },
    };

    const resultado = {
        textContent: "",
    };

    const elementos = {
        "consultar-info": botao,
        "resultado-api": resultado,
    };

    assert.equal("document" in globalThis, false);

    globalThis.document = {
        getElementById(id) {
            return elementos[id] ?? null;
        },
    };

    t.after(() => {
        delete globalThis.document;
    });

    inicializarInfo();

    assert.equal(typeof eventos.get("click"), "function");

    return {
        botao,
        resultado,
        clicar: () => eventos.get("click")(),
    };
}


test("info exibe carregamento e depois o resultado", async (t) => {
    const { botao, resultado, clicar } = prepararDOM(t);

    const { promise, resolve } = Promise.withResolvers();

    const fetchMock = t.mock.method(
        globalThis,
        "fetch",
        () => promise,
    );

    const consulta = clicar();

    assert.equal(botao.disabled, true);
    assert.equal(resultado.textContent, "Consultando API…");

    resolve(respostaJSON(INFO));

    await consulta;

    assert.equal(resultado.textContent, TEXTO_SUCESSO);
    assert.equal(botao.disabled, false);
    assert.equal(fetchMock.mock.callCount(), 1);
});


for (const [status, mensagem] of [
    [400, "Consulta inválida"],
    [500, "Erro interno"],
]) {
    test(`info trata HTTP ${status}`, async (t) => {
        const { botao, resultado, clicar } = prepararDOM(t);

        t.mock.method(
            globalThis,
            "fetch",
            async () => respostaJSON(
                { detail: mensagem },
                status,
            ),
        );

        await clicar();

        assert.equal(
            resultado.textContent,
            `Falha ao consultar a API: ${mensagem}`,
        );

        assert.equal(botao.disabled, false);
    });
}


test("info trata falha de rede", async (t) => {
    const { botao, resultado, clicar } = prepararDOM(t);

    t.mock.method(
        globalThis,
        "fetch",
        async () => {
            throw new TypeError("Falha de rede");
        },
    );

    await clicar();

    assert.equal(
        resultado.textContent,
        "Falha ao consultar a API: Não foi possível conectar ao MediaFlow. Verifique se ele está em execução.",
    );

    assert.equal(botao.disabled, false);
});


test("info permite nova consulta após falha", async (t) => {
    const { botao, resultado, clicar } = prepararDOM(t);

    let tentativas = 0;

    const fetchMock = t.mock.method(
        globalThis,
        "fetch",
        async () => {
            tentativas += 1;

            if (tentativas === 1) {
                return respostaJSON(
                    { detail: "Falha simulada" },
                    500,
                );
            }

            return respostaJSON(INFO);
        },
    );

    await clicar();

    assert.equal(
        resultado.textContent,
        "Falha ao consultar a API: Falha simulada",
    );

    assert.equal(botao.disabled, false);

    await clicar();

    assert.equal(resultado.textContent, TEXTO_SUCESSO);
    assert.equal(botao.disabled, false);
    assert.equal(fetchMock.mock.callCount(), 2);
});


test("relatório de problema é baixado como arquivo de texto", async t => {
    const eventos = new Map();
    const gerar = {disabled: false, addEventListener: (evento, funcao) => eventos.set(evento, funcao)};
    let mostrado = "";
    const estado = {textContent: "", scrollIntoView() { mostrado = this.textContent; }};
    const elementos = {"consultar-info": {addEventListener() {}}, "resultado-api": {}, "gerar-relatorio": gerar, "relatorio-estado": estado};
    const baixados = [];
    globalThis.document = {
        getElementById: id => elementos[id] ?? null,
        createElement: () => ({click() { baixados.push(this.download); }, remove() {}}),
        body: {append() {}},
    };
    const fetchOriginal = globalThis.fetch;
    globalThis.fetch = async caminho => {
        assert.equal(caminho, "/api/diagnostico");
        return {ok: true, text: async () => "Relatório de problema do MediaFlow\n"};
    };
    const urlOriginal = URL.createObjectURL;
    URL.createObjectURL = () => "blob:relatorio";
    t.after(() => { delete globalThis.document; globalThis.fetch = fetchOriginal; URL.createObjectURL = urlOriginal; });

    inicializarInfo();
    await eventos.get("click")();
    assert.match(baixados[0], /^MediaFlow-relatorio-\d{4}-\d{2}-\d{2}\.txt$/);
    assert.match(estado.textContent, /anexe a um relato no GitHub/);
    assert.equal(mostrado, estado.textContent, "a resposta precisa aparecer na tela");
    assert.equal(gerar.disabled, false);
});
