import { test } from "node:test";
import assert from "node:assert/strict";
import { respostaJSON } from "./helpers.mjs";

import {
    requisitar,
    obterInfo,
    obterMetadados,
    obterReproducaoBiblioteca,
    iniciarTransferencia,
    cancelarTransferencia,
    restaurarBackup,
    baixarBackup,
} from "../../src/mediaflow/static/js/api.js";


test("obterInfo envia uma consulta GET", async (t) => {
    const dados = {
        nome: "MediaFlow",
        versao: "0.1.0",
        ambiente: "desenvolvimento",
    };

    const fetchMock = t.mock.method(
        globalThis,
        "fetch",
        async () => respostaJSON(dados),
    );

    assert.deepEqual(await obterInfo(), dados);

    assert.equal(fetchMock.mock.callCount(), 1);

    assert.deepEqual(fetchMock.mock.calls[0].arguments, [
        "/api/info",
        {},
    ]);
});


test("obterMetadados envia POST com JSON", async (t) => {
    const url = "https://youtu.be/jNQXAC9IVRw";
    const dados = { titulo: "Video de teste" };

    const fetchMock = t.mock.method(
        globalThis,
        "fetch",
        async () => respostaJSON(dados),
    );

    assert.deepEqual(await obterMetadados(url), dados);

    assert.equal(fetchMock.mock.callCount(), 1);

    const [caminho, {signal, ...opcoes}] = fetchMock.mock.calls[0].arguments;
    assert.equal(caminho, "/api/media/info");
    assert.deepEqual(opcoes, {
        method: "POST",
        headers: {
            "Content-Type": "application/json",
            "X-MediaFlow": "1",
        },
        body: JSON.stringify({ url }),
    });
    // Consulta com tempo-limite próprio, independente do servidor.
    assert.ok(signal instanceof AbortSignal);
    assert.equal(signal.aborted, false);
});


for (const status of [400, 502]) {
    test(`requisitar preserva a mensagem HTTP ${status}`, async (t) => {
        const mensagem = "Falha simulada";

        t.mock.method(
            globalThis,
            "fetch",
            async () => respostaJSON(
                { detail: mensagem },
                status,
            ),
        );

        await assert.rejects(
            requisitar("/api/teste"),
            { message: mensagem },
        );
    });
}


test("requisitar trata o erro de validação HTTP 422", async (t) => {
    t.mock.method(
        globalThis,
        "fetch",
        async () => respostaJSON({
            detail: [{ msg: "Campo inválido" }],
        }, 422),
    );

    await assert.rejects(
        requisitar("/api/teste"),
        { message: "Erro HTTP: 422" },
    );
});


test("requisitar trata uma falha HTTP sem JSON", async (t) => {
    t.mock.method(
        globalThis,
        "fetch",
        async () => new Response("Erro interno", {
            status: 500,
        }),
    );

    await assert.rejects(
        requisitar("/api/teste"),
        { message: "Erro HTTP: 500" },
    );
});


test("requisitar rejeita sucesso sem JSON", async (t) => {
    t.mock.method(
        globalThis,
        "fetch",
        async () => new Response("Conteúdo inesperado", {
            status: 200,
        }),
    );

    await assert.rejects(
        requisitar("/api/teste"),
        { message: "Resposta inválida do servidor." },
    );
});


test("requisitar traduz falhas de rede", async (t) => {
    const erro = new TypeError("Falha de rede");

    t.mock.method(
        globalThis,
        "fetch",
        async () => {
            throw erro;
        },
    );

    await assert.rejects(
        requisitar("/api/teste"),
        {message: "Não foi possível conectar ao MediaFlow. Verifique se ele está em execução."},
    );
});


test("consulta sem resposta expira com mensagem em português", async (t) => {
    // O temporizador de AbortSignal.timeout não mantém o Node aberto; no navegador isso não existe.
    const vivo = setInterval(() => {}, 1000);
    t.after(() => clearInterval(vivo));
    t.mock.method(globalThis, "fetch", (caminho, opcoes) => new Promise((_, rejeitar) => {
        opcoes.signal.addEventListener("abort", () => rejeitar(opcoes.signal.reason));
    }));
    await assert.rejects(obterMetadados("https://youtu.be/jNQXAC9IVRw", {limiteMs: 20}),
        {message: "A consulta demorou demais. Tente novamente."});
});

test("falha de conexão não expõe a mensagem técnica do navegador", async (t) => {
    t.mock.method(globalThis, "fetch", async () => { throw new TypeError("Failed to fetch"); });
    await assert.rejects(obterMetadados("https://youtu.be/jNQXAC9IVRw"),
        {message: "Não foi possível conectar ao MediaFlow. Verifique se ele está em execução."});
});

test("requisitar aceita 204 vazio mesmo com cabeçalho JSON", async (t) => {
    t.mock.method(globalThis, "fetch", async () =>
        new Response(null, {status: 204, headers: {"Content-Type": "application/json"}}));
    assert.equal(await requisitar("/api/biblioteca/grupos/teste/desagrupar"), null);
});

test("JSON truncado em sucesso apresenta erro compreensível", async (t) => {
    t.mock.method(globalThis, "fetch", async () =>
        new Response("{", {status: 200, headers: {"Content-Type":"application/json"}}));
    await assert.rejects(requisitar("/api/teste"), {message: "Resposta inválida do servidor. Tente novamente."});
});

test("JSON truncado em erro mantém status HTTP", async (t) => {
    t.mock.method(globalThis, "fetch", async () =>
        new Response("{", {status: 503, headers: {"Content-Type":"application/json"}}));
    await assert.rejects(requisitar("/api/teste"), {message: "Erro HTTP: 503", status: 503});
});


test("reprodução da biblioteca leva o recorte só quando pedido", async (t) => {
    const fetchMock = t.mock.method(globalThis, "fetch", async () => respostaJSON({itens: [], proximo: null}));
    const sinal = new AbortController().signal;
    await obterReproducaoBiblioteca(null, null, sinal);
    await obterReproducaoBiblioteca("colecao:" + "a".repeat(32), "pos", sinal, {busca: "ária", origem: "tiktok", ordem: "nome"});
    await obterReproducaoBiblioteca(null, null, sinal, {busca: "", origem: "", ordem: "recentes"});
    await obterReproducaoBiblioteca("playlist:1", null, sinal, {ordem: "colecao", tipo: "video"});
    assert.deepEqual(fetchMock.mock.calls.map(c => c.arguments[0]), [
        "/api/biblioteca/reproducao?",
        `/api/biblioteca/reproducao?grupo=colecao%3A${"a".repeat(32)}&apos=pos&busca=%C3%A1ria&origem=tiktok&ordem=nome`,
        "/api/biblioteca/reproducao?ordem=recentes",
        "/api/biblioteca/reproducao?grupo=playlist%3A1&tipo=video&ordem=colecao",
    ]);
});


test("transferência envia a confirmação explícita e o cancelamento com a proteção local", async (t) => {
    const fetchMock = t.mock.method(globalThis, "fetch", async () => respostaJSON({fase: "transferindo"}, 202));
    await iniciarTransferencia("/pasta", "a".repeat(64), true);
    const [caminho, opcoes] = fetchMock.mock.calls[0].arguments;
    assert.equal(caminho, "/api/biblioteca/transferencia");
    assert.equal(opcoes.method, "POST");
    assert.equal(opcoes.headers["X-MediaFlow"], "1");
    assert.deepEqual(JSON.parse(opcoes.body), {destino: "/pasta", assinatura: "a".repeat(64), remover_originais: true});
    fetchMock.mock.mockImplementation(async () => new Response(null, {status: 204}));
    assert.equal(await cancelarTransferencia(), null);
    assert.equal(fetchMock.mock.calls[1].arguments[0], "/api/biblioteca/transferencia/cancelar");
});


test("backup: restauração envia o arquivo como está, com a assinatura e a proteção local", async (t) => {
    const fetchMock = t.mock.method(globalThis, "fetch", async () => respostaJSON({inseridos: 1}));
    const texto = '{"tipo": "mediaflow-biblioteca-computador"}';
    await restaurarBackup(texto, "b".repeat(64));
    const [caminho, opcoes] = fetchMock.mock.calls[0].arguments;
    assert.equal(caminho, `/api/biblioteca/backup/restaurar?assinatura=${"b".repeat(64)}`);
    assert.equal(opcoes.body, texto);
    assert.equal(opcoes.headers["X-MediaFlow"], "1");
    assert.equal(opcoes.headers["Content-Type"], "application/json");
});

test("backup: exportação devolve o arquivo e o total, e traduz a falha", async (t) => {
    const fetchMock = t.mock.method(globalThis, "fetch", async () => new Response("{}", {
        status: 200, headers: {"Content-Type": "application/json", "X-MediaFlow-Registros": "7"},
    }));
    const {blob, registros} = await baixarBackup();
    assert.equal(registros, 7);
    assert.equal(await blob.text(), "{}");
    fetchMock.mock.mockImplementation(async () => respostaJSON({detail: "A biblioteca é grande demais para um backup."}, 422));
    await assert.rejects(baixarBackup(), /grande demais/);
});
