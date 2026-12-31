import assert from "node:assert/strict";
import test from "node:test";

import { descreverFormato } from "../../src/mediaflow/static/js/formatos.js";
import { descreverFormatoId } from "../../src/mediaflow/static/js/formatacao.js";
import { marcarRepetidos, planoDoPadrao, resumirPlaylist, rotuloDaPlaylist } from "../../src/mediaflow/static/js/playlist.js";
import { resumirGrupo } from "../../src/mediaflow/static/js/fila-apresentacao.js";
import { ACEITA, ICONE_TIPO, extrairLinks, noNome } from "../../src/mediaflow/static/js/origens.js";

test("os links saem de um texto colado, sem repetir e sem a pontuação de volta", () => {
    const a = "https://youtu.be/aqz-KE-bpKQ", b = "https://www.instagram.com/reel/Cabc123/";
    assert.deepEqual(extrairLinks(`Olha (${a}), e este:\n${b}.\n${a}`), [a, b]);
    assert.deepEqual(extrairLinks("https://www.youtube.com/watch?v=aqz-KE-bpKQ&t=30!"), ["https://www.youtube.com/watch?v=aqz-KE-bpKQ&t=30"]);
    assert.deepEqual(extrairLinks("sem link nenhum"), []);
    assert.deepEqual(extrairLinks(null), []);
});

test("todo tipo aceito tem um desenho", () => {
    for (const {tipos} of Object.values(ACEITA)) for (const tipo of tipos) assert.ok(ICONE_TIPO[tipo], tipo);
});

const NBSP = " ";

test("formato vertical usa o menor lado como qualidade", () => {
    const opcao = descreverFormato({
        id: "mp4-576", formato: "mp4", tipo: "video_audio", largura: 576, altura: 1024, fps: 30,
        bitrate_audio_kbps: null, tamanho_estimado_bytes: 658136, qualidade: 576, codecs_confirmados: true,
    });
    assert.equal(opcao.altura, 576);
    assert.equal(opcao.resolucao, `576${NBSP}×${NBSP}1024`);
});

test("formato sem codec declarado e mudo é identificado", () => {
    const desconhecido = descreverFormato({
        id: "mp4-720", formato: "mp4", tipo: "video_audio", largura: 1280, altura: 720, fps: null,
        bitrate_audio_kbps: null, tamanho_estimado_bytes: null, qualidade: 720, codecs_confirmados: false,
    });
    assert.match(desconhecido.resolucao, /codec conferido após o download/);
    const mudo = descreverFormato({
        id: "mp4-720", formato: "mp4", tipo: "video", largura: 720, altura: 1280, fps: null,
        bitrate_audio_kbps: null, tamanho_estimado_bytes: null, qualidade: 720,
    });
    assert.match(mudo.descricao, /sem áudio/);
});

test("política de playlist mostra a qualidade produzida quando conhecida", () => {
    assert.match(descreverFormatoId("mp4-ate-1080"), /até 1080p/);
    assert.match(descreverFormatoId("mp4-ate-1080", "mp4-720"), /720p/);
    assert.match(descreverFormatoId("mp4-ate-1080", "lixo"), /até 1080p/);
});

test("repetições na playlist apontam para a primeira ocorrência", () => {
    const itens = marcarRepetidos([
        {posicao: 1, id: "a"}, {posicao: 2, id: "b"}, {posicao: 3, id: "a"},
    ]);
    assert.deepEqual(itens.map(i => i.repetidoDe), [null, null, 1]);
});

test("a qualidade padrão das configurações vira o plano da playlist", () => {
    assert.equal(planoDoPadrao(null), null);
    assert.equal(planoDoPadrao({tipo: "mp3", altura: null}), "mp3-320");
    assert.equal(planoDoPadrao({tipo: "m4a", altura: null}), "m4a-original");
    assert.equal(planoDoPadrao({tipo: "mp4", altura: 720}), "mp4-ate-720");
    // Filme em tela larga: 804 linhas são o degrau de 1080p.
    assert.equal(planoDoPadrao({tipo: "mp4", altura: 804}), "mp4-ate-1080");
    assert.equal(planoDoPadrao({tipo: "mp4", altura: 1080, prioridade: "qualidade"}), "mp4-max-1080");
    assert.equal(planoDoPadrao({tipo: "mp4", altura: 1440, prioridade: "qualidade"}), "mp4-max-1440");
    assert.equal(planoDoPadrao({tipo: "mp4", altura: 4320}), "mp4-max-2160");
});

test("botão da playlist diz quantos, do quê e em que qualidade", () => {
    assert.deepEqual(rotuloDaPlaylist("mp4-ate-1080", 7), {acao: "Baixar 7 vídeos", resumo: "até 1080p"});
    assert.deepEqual(rotuloDaPlaylist("mp4-max-2160", 1), {acao: "Baixar 1 vídeo", resumo: "até 2160p"});
    assert.deepEqual(rotuloDaPlaylist("mp3-320", 2), {acao: "Baixar 2 áudios", resumo: "MP3"});
    assert.deepEqual(rotuloDaPlaylist("m4a-original", 0), {acao: "Baixar", resumo: "M4A"});
});

test("resumo da playlist diferencia total, carregados e indisponíveis", () => {
    const dados = {
        autor: "Canal", total: 30, parcial: true,
        itens: [{disponivel: true}, {disponivel: false}, {disponivel: true}],
    };
    const resumo = resumirPlaylist(dados, 2);
    assert.match(resumo.cabecalho, /Canal/);
    assert.match(resumo.cabecalho, /30 vídeos/);
    assert.match(resumo.cabecalho, /3 carregados/);
    assert.match(resumo.cabecalho, /1 indisponível/);
    assert.match(resumo.selecao, /2 vídeos selecionados/);
});

test("resumo do grupo conta itens por estado, não bytes", () => {
    const texto = resumirGrupo({selecionados: 24, contagem: {concluido: 8, baixando: 1, falhou: 2, pendente: 13}});
    assert.equal(texto, "8 de 24 concluídos · 1 em andamento · 2 com falha · 13 aguardando");
});

test("nome da origem com preposição", () => {
    assert.equal(noNome("TikTok"), "no TikTok");
    assert.equal(noNome("X"), "no X");
});
