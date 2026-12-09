import assert from "node:assert/strict";
import { test } from "node:test";
import { inicializarApresentacao } from "../../src/mediaflow/static/js/apresentacao.js";
import { respostaJSON } from "./helpers.mjs";

function interfaceLocal(sessao, servidor) {
    const elementos = new Map();
    function criar(tag) {
        const acoes = new Map();
        return {
            tag, hidden: false, checked: false, disabled: false, open: false,
            addEventListener(tipo, acao) { acoes.set(tipo, acao); },
            async evento(tipo) { await acoes.get(tipo)?.({preventDefault() {}}); },
            async click() { if (!this.disabled) await this.evento("click"); },
            replaceChildren(...filhos) { this.filhos = filhos; },
            showModal() {
                assert(![...elementos.values()].some(item => item.open), "um diálogo por vez");
                this.open = true;
            },
            close() { this.open = false; },
            matches() { return false; },
            focus() {},
        };
    }
    function $(id) {
        if (!elementos.has(id)) elementos.set(id, criar("elemento"));
        return elementos.get(id);
    }
    $("interface-mediaflow").hidden = true;
    $("apoio-oficial").hidden = true;
    for (const id of ["repositorio-oficial", "desenvolvedor-oficial", "relatar-problema"]) $(id).hidden = true;
    globalThis.document = {getElementById: $, createElement: criar};
    globalThis.sessionStorage = {
        getItem: chave => sessao.get(chave),
        setItem: (chave, valor) => sessao.set(chave, valor),
    };
    globalThis.fetch = async (rota, opcoes = {}) => {
        const corpo = opcoes.body && JSON.parse(opcoes.body);
        servidor.chamadas.push(rota);
        if (rota === "/api/termos" && !corpo) return respostaJSON({
            versao: "1.0", sha256: "sha-do-texto", aceito: servidor.aceito,
            texto: "## Termos de uso\n\nDeclaração.\n\n### Privacidade\n\nTexto integral.",
        });
        if (rota === "/api/sobre" && !corpo) return respostaJSON({
            versao: "0.5.0", ocultar: servidor.oculto, desenvolvedor: "https://github.com/Jczarf",
            repositorio: "https://github.com/Jczarf/MediaFlow", apoio: null,
        });
        assert.equal(opcoes.headers?.["X-MediaFlow"], "1");
        if (rota === "/api/termos") {
            assert.deepEqual(corpo, {versao: "1.0", sha256: "sha-do-texto", confirmado: true});
            if (servidor.falha) return respostaJSON({detail: "Falha de gravação."}, 503);
            servidor.aceito = true;
            return new Response(null, {status: 204});
        }
        assert.equal(rota, "/api/sobre");
        servidor.oculto = corpo.ocultar;
        return new Response(null, {status: 204});
    };
    return $;
}

test("aceite explícito, recusa e preferência independente por sessão", async t => {
    const nomes = ["document", "sessionStorage", "fetch"];
    const originais = nomes.map(nome => [nome, Object.getOwnPropertyDescriptor(globalThis, nome)]);
    t.after(() => {
        for (const [nome, descritor] of originais) {
            if (descritor) Object.defineProperty(globalThis, nome, descritor);
            else delete globalThis[nome];
        }
    });

    const perfil = {aceito: false, oculto: false, falha: true, chamadas: []};
    const sessao = new Map();
    let $ = interfaceLocal(sessao, perfil);
    let liberacoes = 0;
    const prosseguir = () => { liberacoes++; };
    await inicializarApresentacao(prosseguir);
    assert($("termos").open);
    assert(!$("confirmar-termos").checked);
    assert($("aceitar-termos").disabled);
    assert.deepEqual($("texto-termos").filhos.map(item => [item.tag, item.textContent]), [
        ["h3", "Termos de uso"], ["p", "Declaração."], ["h4", "Privacidade"], ["p", "Texto integral."],
    ]);

    await $("recusar-termos").click();
    assert(!$("termos").open && !$("acesso-local").hidden && $("interface-mediaflow").hidden);
    assert(!perfil.aceito);
    await $("reabrir-termos").click();
    $("confirmar-termos").checked = true;
    await $("confirmar-termos").evento("change");
    await $("aceitar-termos").click();
    assert($("termos").open && !$("sobre").open && !perfil.aceito);
    assert.equal($("erro-termos").textContent, "Falha de gravação.");

    perfil.falha = false;
    await $("aceitar-termos").click();
    assert(perfil.aceito && $("sobre").open && !$("termos").open);
    assert($("apoio-oficial").hidden);
    assert.equal($("desenvolvedor-oficial").href, "https://github.com/Jczarf");
    assert.equal($("repositorio-oficial").href, "https://github.com/Jczarf/MediaFlow");
    assert.equal($("relatar-problema").href, "https://github.com/Jczarf/MediaFlow/issues");
    assert(["desenvolvedor-oficial", "repositorio-oficial", "relatar-problema"].every(id => !$(id).hidden));
    assert(!$("ocultar-sobre").checked);
    await $("ler-termos").click();
    assert(!$("sobre").open && $("termos").open && $("decisao-termos").hidden);
    await $("fechar-termos").click();
    await $("sobre").evento("cancel");
    assert.equal(liberacoes, 1);
    assert(!perfil.oculto);

    $ = interfaceLocal(sessao, perfil);
    await inicializarApresentacao(prosseguir);
    assert(!$("sobre").open);
    $ = interfaceLocal(new Map(), perfil);
    await inicializarApresentacao(prosseguir);
    assert($("sobre").open && !$("ocultar-sobre").checked);
    $("ocultar-sobre").checked = true;
    await $("continuar-sobre").click();
    assert(perfil.oculto);

    $ = interfaceLocal(new Map(), perfil);
    await inicializarApresentacao(prosseguir);
    assert(!$("sobre").open);
    await $("abrir-sobre").click();
    assert($("sobre").open && !$("reativar-sobre").hidden);
    await $("reativar-sobre").click();
    assert(!perfil.oculto && perfil.aceito);
    assert(perfil.chamadas.every(rota => rota.startsWith("/api/")));
});
