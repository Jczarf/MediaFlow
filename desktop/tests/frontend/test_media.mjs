import { test } from "node:test";
import assert from "node:assert/strict";
import { respostaJSON } from "./helpers.mjs";

import { inicializarMedia } from "../../src/mediaflow/static/js/media.js";


const URL = "https://youtu.be/jNQXAC9IVRw";

const METADADOS = {
    id: "jNQXAC9IVRw",
    titulo: "Video de teste",
    autor: "Autor",
    duracao: 19,
    plataforma: "YouTube",
    origem: "youtube",
    miniatura: null,
    url: URL,
    data_publicacao: "2025-01-15",
    visualizacoes: 1487320,
    formatos: [],
};


/**
 * Responde à consulta com `responder` e deixa a prévia rápida sem resposta: ela é um pedido à
 * parte, que corre junto. Devolve o simulador só dos pedidos da consulta.
 */
function simularConsulta(t, responder) {
    const consulta = t.mock.fn(responder);
    t.mock.method(globalThis, "fetch", (caminho, opcoes) => (String(caminho).startsWith("/api/media/previa")
        ? Promise.resolve(respostaJSON({detail: "Sem prévia para este endereço."}, 404)) : consulta(caminho, opcoes)));
    return consulta;
}

function prepararDOM(t) {
    const eventos = new Map();

    const formulario = {
        addEventListener(evento, funcao) {
            eventos.set(evento, funcao);
        },
    };

    const campoUrl = {
        value: URL,
        readOnly: false,
        focus: t.mock.fn(),

        addEventListener(evento, funcao){
            eventos.set(evento, funcao);
        },
    };

    const botaoLimpar = {
        hidden: true,
        disabled: false,

        addEventListener(evento, funcao){
            eventos.set(evento, funcao);
        },
    };

    const botao = { disabled: false };
    const cancelar = { hidden: true, addEventListener: (evento, fn) => eventos.set("cancelar-" + evento, fn) };
    const status = { textContent: "", dataset: {} };
    const resultado = { hidden: true };

    const titulo = { textContent: "" };
    const autor = { textContent: "" };
    const duracao = { textContent: "" };
    const plataforma = { textContent: "" };
    const publicacao = { textContent: "" };
    const visualizacoes = { textContent: "" };

    const atributosMiniatura = new Map();

    const miniatura = {
        hidden: true,

        setAttribute(nome, valor) {
            atributosMiniatura.set(nome, valor);
        },

        removeAttribute(nome) {
            atributosMiniatura.delete(nome);
        },

        hasAttribute(nome) {
            return atributosMiniatura.has(nome);
        },

        getAttribute(nome) {
            return atributosMiniatura.get(nome) ?? null;
        },

        addEventListener(evento, funcao) {
            eventos.set(evento, funcao);
        },
    };

    function criarElemento(tag) {
        return {
            tag,
            children: [],
            atributos: new Map(),
            textContent: "",
            checked: false,
            eventos: new Map(),
            append(...filhos) {
                this.children.push(...filhos);
            },
            replaceChildren(...filhos) {
                this.children = filhos;
            },
            setAttribute(nome, valor) {
                this.atributos.set(nome, valor);
            },
            addEventListener(evento, funcao) {
                this.eventos.set(evento, funcao);
            },
            focus() {},
        };
    }

    const abaVideo = criarElemento("button");
    abaVideo.id = "aba-video";
    const abaAudio = criarElemento("button");
    abaAudio.id = "aba-audio";
    const abasFormatos = criarElemento("div");
    const caixaPadrao = criarElemento("input");

    const tabelaFormatos = { hidden: true };
    const corpoFormatos = criarElemento("tbody");
    const formatosVazios = { hidden: true };
    const selecaoFormato = { textContent: "" };
    const compatibilidade = { hidden: true, textContent: "" };

    const elementos = {
        "form-media": formulario,
        "url-media": campoUrl,
        "consultar-media": botao,
        "cancelar-consulta": cancelar,
        "status-media": status,
        "resultado-media": resultado,
        "media-titulo": titulo,
        "media-autor": autor,
        "media-duracao": duracao,
        "media-plataforma": plataforma,
        "media-publicacao": publicacao,
        "media-visualizacoes": visualizacoes,
        "media-miniatura": miniatura,
        "limpar-url": botaoLimpar,
        "formatos-tabela": tabelaFormatos,
        "formatos-corpo": corpoFormatos,
        "formatos-vazios": formatosVazios,
        "formatos-selecao": selecaoFormato,
        "formatos-abas": abasFormatos,
        "formatos-compatibilidade": compatibilidade,
        "aba-video": abaVideo,
        "aba-audio": abaAudio,
        "formato-padrao": caixaPadrao,
    };

    assert.equal("document" in globalThis, false);

    globalThis.document = {
        createElement: criarElemento,
        getElementById(id) {
            return elementos[id] ?? null;
        },
    };

    t.after(() => {
        delete globalThis.document;
    });

    inicializarMedia();

    assert.equal(typeof eventos.get("submit"), "function");

    return {
        campoUrl,
        botao,
        cancelar,
        cancelarConsulta: () => eventos.get("cancelar-click")(),
        status,
        resultado,
        titulo,
        autor,
        duracao,
        plataforma,
        publicacao,
        visualizacoes,
        miniatura,
        botaoLimpar,
        tabelaFormatos,
        corpoFormatos,
        formatosVazios,
        selecaoFormato,
        compatibilidade,
        abaVideo,
        abaAudio,
        trocarAba(tipo) {
            (tipo === "audio" ? abaAudio : abaVideo).eventos.get("click")();
        },
        selecionarFormato(indice) {
            const radios = corpoFormatos.children.map(linha => linha.children[0].children[0]);
            radios.forEach((radio, i) => { radio.checked = i === indice; });
            radios[indice].eventos.get("change")();
        },
        carregarMiniatura: () => eventos.get("load")(),
        falharMiniatura: () => eventos.get("error")(),

        limpar:() => eventos.get("click")(),
        alterar:() => eventos.get("input")(),

        enviar: () => {
            const evento = {
                preventDefault: t.mock.fn(),
            };

            const consulta = eventos.get("submit")(evento);

            assert.equal(
                evento.preventDefault.mock.callCount(),
                1,
            );

            return consulta;
        },
    };
}


test("media controla carregamento e exibe metadados", async (t) => {
    const ui = prepararDOM(t);

    ui.campoUrl.value = "  " + URL + "  ";
    ui.resultado.hidden = false;

    const { promise, resolve } = Promise.withResolvers();

    const fetchMock = simularConsulta(t, () => promise,
    );

    const consulta = ui.enviar();

    assert.equal(ui.botao.disabled, true);
    // Ocupado: indicador visual e semântico, rótulo preservado.
    assert.equal(ui.botao.ariaBusy, "true");
    // O lugar do resultado já mostra a mídia que está chegando.
    assert.equal(ui.resultado.hidden, false);
    assert.equal(ui.status.textContent, "Buscando as opções…");

    assert.equal(fetchMock.mock.callCount(), 1);

    const [caminho, opcoes] =
        fetchMock.mock.calls[0].arguments;

    assert.equal(caminho, "/api/media/info");

    assert.deepEqual(
        JSON.parse(opcoes.body),
        { url: URL },
    );

    resolve(respostaJSON(METADADOS));

    await consulta;

    assert.equal(ui.titulo.textContent, "Video de teste");
    assert.equal(ui.autor.textContent, "\u2068Autor\u2069");
    assert.equal(ui.duracao.textContent, "0:19");
    // Nome de exibição da origem, como o backend envia.
    assert.equal(ui.plataforma.textContent, "YouTube");
    assert.equal(ui.resultado.hidden, false);

    assert.equal(
        ui.status.textContent,
        "Metadados obtidos com sucesso.",
    );

    assert.equal(ui.botao.disabled, false);
});


test("media trata metadados nulos", async (t) => {
    const ui = prepararDOM(t);

    simularConsulta(t, async () => respostaJSON({
            ...METADADOS,
            autor: null,
            duracao: null,
            plataforma: null,
        }),
    );

    await ui.enviar();

    assert.equal(ui.autor.textContent, "Canal não informado");
    assert.equal(ui.duracao.textContent, "Duração não informada");
    assert.equal(ui.plataforma.textContent, "Plataforma não informada");
    assert.equal(ui.resultado.hidden, false);
    assert.equal(ui.botao.disabled, false);
});


test("media preserva duração zero", async (t) => {
    const ui = prepararDOM(t);

    simularConsulta(t, async () => respostaJSON({
            ...METADADOS,
            duracao: 0,
        }),
    );

    await ui.enviar();

    assert.equal(ui.duracao.textContent, "0:00");
    assert.equal(ui.resultado.hidden, false);
});


for (const [codigo, dados, mensagem] of [
    [400, { detail: "URL inválida" }, "URL inválida"],
    [502, { detail: "Falha na extração" }, "Falha na extração"],
    [422, { detail: [{ msg: "Campo inválido" }] }, "Erro HTTP: 422"],
    [500, {}, "Erro HTTP: 500"],
]) {
    test("media trata HTTP " + codigo, async (t) => {
        const ui = prepararDOM(t);

        ui.resultado.hidden = false;

        simularConsulta(t, async () => respostaJSON(dados, codigo),
        );

        await ui.enviar();

        assert.equal(
            ui.status.textContent,
            "Falha na consulta: " + mensagem,
        );

        assert.equal(ui.resultado.hidden, true);
        assert.equal(ui.botao.disabled, false);
    });
}


test("media trata falha de rede", async (t) => {
    const ui = prepararDOM(t);

    simularConsulta(t, async () => {
            throw new TypeError("Falha de rede");
        },
    );

    await ui.enviar();

    assert.equal(
        ui.status.textContent,
        "Falha na consulta: Não foi possível conectar ao MediaFlow. Verifique se ele está em execução.",
    );

    assert.equal(ui.resultado.hidden, true);
    assert.equal(ui.botao.disabled, false);
});


test("media explica o que não é link sem consultar e completa o https:// que faltou", async (t) => {
    const ui = prepararDOM(t);
    const consultados = [];
    simularConsulta(t, async (caminho, opcoes) => {
        if (opcoes?.body) consultados.push(JSON.parse(opcoes.body).url);
        throw new TypeError("Falha de rede");
    });
    for (const texto of ["", "isto não é link", "youtube"]) {
        ui.campoUrl.value = texto;
        await ui.enviar();
    }
    assert.deepEqual(consultados, []);
    assert.equal(ui.status.textContent, "Cole o endereço completo do vídeo ou da playlist.");

    ui.campoUrl.value = " youtu.be/abcdefghijk ";
    await ui.enviar();
    assert.ok(consultados.length > 0 && consultados.every(url => url === "https://youtu.be/abcdefghijk"), String(consultados));
});


test("media rejeita resposta sem JSON", async (t) => {
    const ui = prepararDOM(t);

    simularConsulta(t, async () => new Response("Conteúdo inesperado"),
    );

    await ui.enviar();

    assert.equal(
        ui.status.textContent,
        "Falha na consulta: Resposta inválida do servidor.",
    );

    assert.equal(ui.resultado.hidden, true);
    assert.equal(ui.botao.disabled, false);
});


test("media permite nova consulta após falha", async (t) => {
    const ui = prepararDOM(t);

    let tentativas = 0;

    const fetchMock = simularConsulta(t, async () => {
            tentativas += 1;

            return tentativas === 1
                ? respostaJSON({ detail: "Falha simulada" }, 502)
                : respostaJSON(METADADOS);
        },
    );

    await ui.enviar();

    assert.equal(
        ui.status.textContent,
        "Falha na consulta: Falha simulada",
    );

    assert.equal(ui.resultado.hidden, true);
    assert.equal(ui.botao.disabled, false);

    await ui.enviar();

    assert.equal(ui.titulo.textContent, METADADOS.titulo);

    assert.equal(
        ui.status.textContent,
        "Metadados obtidos com sucesso.",
    );

    assert.equal(ui.resultado.hidden, false);
    assert.equal(ui.botao.disabled, false);
    assert.equal(fetchMock.mock.callCount(), 2);
});


test("media impede requisições simultâneas", async (t) => {
    const ui = prepararDOM(t);

    const { promise, resolve } = Promise.withResolvers();

    const fetchMock = simularConsulta(t, () => promise,
    );

    const primeira = ui.enviar();

    await ui.enviar();

    assert.equal(fetchMock.mock.callCount(), 1);
    assert.equal(ui.botao.disabled, true);
    assert.equal(ui.status.textContent, "Buscando as opções…");

    resolve(respostaJSON(METADADOS));

    await primeira;

    assert.equal(ui.resultado.hidden, false);
    assert.equal(ui.botao.disabled, false);
});

test("media controla visibilidade do botão de limpeza", (t) => {
    const ui = prepararDOM(t);

    assert.equal(ui.botaoLimpar.hidden, false);

    ui.campoUrl.value = "";
    ui.alterar();

    assert.equal(ui.botaoLimpar.hidden, true);

    ui.campoUrl.value = URL;
    ui.alterar();

    assert.equal(ui.botaoLimpar.hidden, false);
});


test("media limpa URL e invalida resultado anterior", (t) => {
    const ui = prepararDOM(t);

    ui.resultado.hidden = false;
    ui.status.textContent = "Consulta concluída";

    ui.limpar();

    assert.equal(ui.campoUrl.value, "");
    assert.equal(ui.resultado.hidden, true);
    assert.equal(ui.status.textContent, "");
    assert.equal(ui.botaoLimpar.hidden, true);
    assert.equal(ui.campoUrl.focus.mock.callCount(), 1);
});


test("media invalida resultado ao alterar URL", (t) => {
    const ui = prepararDOM(t);

    ui.resultado.hidden = false;
    ui.status.textContent = "Consulta concluída";

    ui.campoUrl.value = "https://youtu.be/outro-video";
    ui.alterar();

    assert.equal(ui.resultado.hidden, true);
    assert.equal(ui.status.textContent, "");
    assert.equal(ui.botaoLimpar.hidden, false);
});


test("media impede limpeza durante consulta", async (t) => {
    const ui = prepararDOM(t);

    const { promise, resolve } = Promise.withResolvers();

    const fetchMock = simularConsulta(t, () => promise,
    );

    const consulta = ui.enviar();

    assert.equal(ui.botaoLimpar.disabled, true);
    assert.equal(ui.campoUrl.readOnly, true);

    ui.limpar();

    assert.equal(ui.campoUrl.value, URL);
    assert.equal(fetchMock.mock.callCount(), 1);

    resolve(respostaJSON(METADADOS));

    await consulta;

    assert.equal(ui.botaoLimpar.disabled, false);
    assert.equal(ui.campoUrl.readOnly, false);
    assert.equal(ui.resultado.hidden, false);
});

for (const [segundos, esperado] of [
    [60, "1:00"],
    [867, "14:27"],
    [7384, "2:03:04"],
    [59.9, "0:59"],
]) {
    test(`media formata duração de ${segundos} segundos`, async (t) => {
        const ui = prepararDOM(t);

        simularConsulta(t, async () => respostaJSON({
                ...METADADOS,
                duracao: segundos,
            }),
        );

        await ui.enviar();

        // Formato de relógio, como no selo da miniatura.
        assert.equal(ui.duracao.textContent, esperado);
    });
}

test("media apresenta publicação e visualizações", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON(METADADOS));

    await ui.enviar();

    assert.equal(ui.publicacao.textContent, "15 de jan. de 2025");
    // Compacto para leitura rápida; o número exato fica no title.
    assert.equal(ui.visualizacoes.textContent, "1,5\u00A0mi de visualizações");
    assert.equal(ui.visualizacoes.title, "1.487.320 visualizações");
    assert.equal(ui.duracao.textContent, "0:19");
});


test("media trata publicação e visualizações ausentes", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        data_publicacao: null,
        visualizacoes: null,
        duracao: null,
    }));

    await ui.enviar();

    assert.equal(ui.publicacao.textContent, "Data não informada");
    assert.equal(ui.visualizacoes.textContent, "Visualizações não informadas");
    assert.equal(ui.duracao.textContent, "Duração não informada");
});


for (const [valor, esperado] of [
    [0, "0 visualizações"],
    [1, "1 visualização"],
    [1234, "1,2\u00A0mil visualizações"],
    [-1, "Visualizações não informadas"],
]) {
    test(`media formata visualizações: ${valor}`, async (t) => {
        const ui = prepararDOM(t);
        simularConsulta(t, async () => respostaJSON({
            ...METADADOS,
            visualizacoes: valor,
        }));

        await ui.enviar();

        assert.equal(ui.visualizacoes.textContent, esperado);
    });
}


test("media rejeita data inexistente sem invalidar consulta", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        data_publicacao: "2025-02-30",
    }));

    await ui.enviar();

    assert.equal(ui.publicacao.textContent, "Data não informada");
    assert.equal(ui.resultado.hidden, false);
});


test("media apresenta miniatura após carregamento", async (t) => {
    const ui = prepararDOM(t);
    const url = "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg";
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        miniatura: url,
    }));

    await ui.enviar();

    const [caminho, parametros] = ui.miniatura.getAttribute("src").split("?");
    assert.equal(caminho, "/api/media/capa");
    assert.deepEqual(Object.fromEntries(new URLSearchParams(parametros)), {origem: "youtube", endereco: url});
    assert.equal(ui.miniatura.hidden, true);
    ui.carregarMiniatura();
    assert.equal(ui.miniatura.hidden, false);
    ui.falharMiniatura();
    assert.equal(ui.miniatura.hidden, true);
    assert.equal(ui.resultado.hidden, false);
    ui.limpar();
    assert.equal(ui.miniatura.hasAttribute("src"), false);
    ui.carregarMiniatura();
    assert.equal(ui.miniatura.hidden, true);
});


for (const url of [
    null,
    "http://i.ytimg.com/imagem.jpg",
    // Domínios fora da CDN da origem são recusados no backend (tests/unit/test_media.py).
    "https://127.0.0.1/imagem.jpg",
    "https://[::1]/imagem.jpg",
    "https://localhost/imagem.jpg",
    "https://usuario@i.ytimg.com/imagem.jpg",
    "https://i.ytimg.com:8443/imagem.jpg",
]) {
    test(`media rejeita miniatura indisponível: ${url}`, async (t) => {
        const ui = prepararDOM(t);
        simularConsulta(t, async () => respostaJSON({
            ...METADADOS,
            miniatura: url,
        }));

        await ui.enviar();

        assert.equal(ui.miniatura.hasAttribute("src"), false);
        assert.equal(ui.miniatura.hidden, true);
        assert.equal(ui.resultado.hidden, false);
    });
}


test("media formata duração longa", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        duracao: 7384,
    }));

    await ui.enviar();

    assert.equal(ui.duracao.textContent, "2:03:04");
});


const MP4 = {
    id: "mp4-1080",
    formato: "mp4",
    tipo: "video_audio",
    largura: 1920,
    altura: 1080,
    fps: 25,
    bitrate_audio_kbps: null,
    tamanho_estimado_bytes: 84361446,
};
const MP3 = {
    id: "mp3-320",
    formato: "mp3",
    tipo: "audio",
    largura: null,
    altura: null,
    fps: null,
    bitrate_audio_kbps: 320,
    tamanho_estimado_bytes: 8520000,
};


const M4A = {
    ...MP3, id: "m4a-original", formato: "m4a", bitrate_audio_kbps: null, tamanho_estimado_bytes: 3449447,
};


/** Texto visível de uma célula, inclusive quando ela contém elementos (selo + rótulo). */
function texto(no) {
    return no.textContent || (no.children ?? []).map(texto).join(" ");
}


test("media apresenta MP4 e MP3 em abas, com seleção lembrada por aba", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        formatos: [MP4, MP3],
    }));

    await ui.enviar();

    assert.equal(ui.tabelaFormatos.hidden, false);
    assert.equal(ui.formatosVazios.hidden, true);
    assert.equal(ui.abaVideo.atributos.get("aria-selected"), "true");
    assert.equal(ui.abaAudio.atributos.get("aria-selected"), "false");
    assert.equal(ui.corpoFormatos.children.length, 1);
    const [video] = ui.corpoFormatos.children;
    assert.deepEqual(video.children.slice(1).map(texto),
        ["1080p (Full HD)", "1920\u00A0×\u00A01080", "≈\u00A084,36\u00A0MB"]);
    const radioVideo = video.children[0].children[0];
    assert.equal(radioVideo.checked, true);
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP4 1080p (Full HD)");

    ui.trocarAba("audio");
    assert.equal(ui.abaAudio.atributos.get("aria-selected"), "true");
    assert.equal(ui.abaAudio.tabIndex, 0);
    assert.equal(ui.abaVideo.tabIndex, -1);
    const [audio] = ui.corpoFormatos.children;
    assert.deepEqual(audio.children.slice(1).map(texto),
        ["MP3 320\u00A0kbps", "Somente áudio", "≈\u00A08,52\u00A0MB"]);
    const radioAudio = audio.children[0].children[0];
    assert.equal(radioVideo.name, radioAudio.name);
    assert.equal(radioAudio.atributos.get("aria-label"), "Selecionar MP3 320\u00A0kbps");
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP3 320\u00A0kbps");

    ui.trocarAba("video");
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP4 1080p (Full HD)");
});


test("media marca 4K e sugere a melhor qualidade até 1080p", async (t) => {
    const ui = prepararDOM(t);
    const video = altura => ({...MP4, id: `mp4-${altura}`, altura, largura: Math.round(altura * 16 / 9)});
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS, formatos: [video(2160), video(1080), video(720)],
    }));

    await ui.enviar();

    // Na escala, da menor para a maior.
    assert.deepEqual(ui.corpoFormatos.children.map(l => texto(l.children[1])), ["720p (HD)", "1080p (Full HD)", "4K 2160p (Ultra HD)"]);
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP4 1080p (Full HD)");
});


test("media identifica VP9 e AV1 e avisa só quando um deles é escolhido", async (t) => {
    const ui = prepararDOM(t);
    const quatroK = {...MP4, id: "mp4-2160-vp9", largura: 3840, altura: 2160, qualidade: 2160, codec_video: "vp9", compatibilidade: "restrita"};
    simularConsulta(t, async () => respostaJSON({...METADADOS, formatos: [quatroK, MP4, MP3, M4A]}));

    await ui.enviar();

    assert.equal(texto(ui.corpoFormatos.children[1].children[1]), "4K 2160p (Ultra HD) VP9");
    // A sugestão continua no formato mais aceito.
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP4 1080p (Full HD)");
    assert.equal(ui.compatibilidade.hidden, true);
    ui.selecionarFormato(1);
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP4 2160p (Ultra HD) em VP9, menos compatível");
    assert.equal(ui.compatibilidade.hidden, false);
    assert.match(ui.compatibilidade.textContent, /VP9.*não abrem.*escolha uma opção sem essa indicação/);
    ui.trocarAba("audio");
    assert.equal(ui.compatibilidade.hidden, true);
    assert.deepEqual(ui.corpoFormatos.children.map(l => texto(l.children[1])), ["MP3 320\u00A0kbps", "M4A original"]);
    ui.selecionarFormato(1);
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: M4A com o áudio original");
    ui.alterar();
    assert.equal(ui.compatibilidade.hidden, true);
});


for (const formatos of [[], null, undefined, [null, {}, { ...MP4, id: "invalido" }]]) {
    test(`media trata catálogo indisponível: ${JSON.stringify(formatos)}`, async (t) => {
        const ui = prepararDOM(t);
        simularConsulta(t, async () => respostaJSON({
            ...METADADOS, formatos,
        }));

        await ui.enviar();

        assert.equal(ui.tabelaFormatos.hidden, true);
        assert.equal(ui.formatosVazios.hidden, false);
        assert.equal(ui.corpoFormatos.children.length, 0);
        assert.equal(ui.selecaoFormato.textContent, "");
        assert.equal(ui.resultado.hidden, false);
    });
}


test("media preserva MP3 isolado e tamanho desconhecido", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        formatos: [{ ...MP3, tamanho_estimado_bytes: null }],
    }));

    await ui.enviar();

    assert.equal(ui.corpoFormatos.children.length, 1);
    const linha = ui.corpoFormatos.children[0];
    assert.equal(linha.children[3].textContent, "Não informado");
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP3 320\u00A0kbps");
});


test("media remove opções duplicadas e inválidas", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS,
        formatos: [MP4, MP4, { ...MP3, id: "<script>" }, MP3],
    }));

    await ui.enviar();
    assert.equal(ui.corpoFormatos.children.length, 1);
    ui.trocarAba("audio");
    assert.equal(ui.corpoFormatos.children.length, 1);
});


test("media limpa catálogo e seleção ao editar URL", async (t) => {
    const ui = prepararDOM(t);
    simularConsulta(t, async () => respostaJSON({
        ...METADADOS, formatos: [MP4, MP3],
    }));

    await ui.enviar();
    ui.trocarAba("audio");
    ui.selecionarFormato(0);
    ui.alterar();

    assert.equal(ui.corpoFormatos.children.length, 0);
    assert.equal(ui.tabelaFormatos.hidden, true);
    assert.equal(ui.formatosVazios.hidden, true);
    assert.equal(ui.selecaoFormato.textContent, "");
});


test("media substitui catálogo ao consultar novamente e limpa em caso de erro", async (t) => {
    const ui = prepararDOM(t);
    let chamadas = 0;
    simularConsulta(t, async () => {
        chamadas += 1;
        if (chamadas === 3) {
            return respostaJSON({ detail: "Falha simulada" }, 502);
        }
        return respostaJSON({
            ...METADADOS,
            formatos: chamadas === 1 ? [MP4, MP3] : [MP3],
        });
    });

    await ui.enviar();
    assert.equal(ui.corpoFormatos.children.length, 1);
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP4 1080p (Full HD)");
    await ui.enviar();
    assert.equal(ui.corpoFormatos.children.length, 1);
    assert.equal(ui.abaVideo.disabled, true);
    assert.equal(ui.selecaoFormato.textContent, "Selecionado: MP3 320\u00A0kbps");
    await ui.enviar();
    assert.equal(ui.corpoFormatos.children.length, 0);
    assert.equal(ui.selecaoFormato.textContent, "");
    assert.equal(ui.resultado.hidden, true);
});


test("media diferencia estados visuais e preserva anúncio de sucesso", async (t) => {
    const ui = prepararDOM(t);
    const { promise, resolve } = Promise.withResolvers();
    let chamadas = 0;
    simularConsulta(t, () => {
        chamadas += 1;
        return chamadas === 1 ? promise : Promise.resolve(respostaJSON({ detail: "Falha" }, 502));
    });

    const consulta = ui.enviar();
    assert.equal(ui.status.dataset.estado, "carregando");
    resolve(respostaJSON(METADADOS));
    await consulta;
    assert.equal(ui.status.dataset.estado, "sucesso");
    assert.equal(ui.status.textContent, "Metadados obtidos com sucesso.");
    ui.alterar();
    assert.equal(ui.status.dataset.estado, "");
    await ui.enviar();
    assert.equal(ui.status.dataset.estado, "erro");
});

for (const [fino, chamadas] of [[true, 1], [false, 0]]) {
    test(`foco inicial no campo só com ponteiro fino (${fino})`, t => {
        // O DOM simulado não tem foco ativo: equivale ao body focado no carregamento.
        globalThis.matchMedia = consulta => ({matches: consulta === "(pointer: fine)" && fino});
        t.after(() => { delete globalThis.matchMedia; });
        const ui = prepararDOM(t);
        assert.equal(ui.campoUrl.focus.mock.callCount(), chamadas);
    });
}

test("cancelamento preserva endereço e resposta antiga não libera nova consulta", async t => {
    const ui = prepararDOM(t);
    const a = Promise.withResolvers(), b = Promise.withResolvers();
    let n = 0;
    simularConsulta(t, () => (++n === 1 ? a.promise : b.promise));
    const primeira = ui.enviar();
    assert.equal(ui.cancelar.hidden, false);
    ui.cancelarConsulta();
    assert.equal(ui.campoUrl.value, URL);
    assert.equal(ui.botao.disabled, false);
    assert.equal(ui.cancelar.hidden, true);
    const segunda = ui.enviar();
    a.resolve(respostaJSON({...METADADOS, titulo: "Antiga"}));
    await primeira;
    assert.equal(ui.botao.disabled, true);
    assert.notEqual(ui.titulo.textContent, "Antiga");
    b.resolve(respostaJSON({...METADADOS, titulo: "Nova"}));
    await segunda;
    assert.equal(ui.titulo.textContent, "Nova");
    assert.equal(ui.botao.disabled, false);
    assert.equal(ui.cancelar.hidden, true);
});
