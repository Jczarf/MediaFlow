import assert from "node:assert/strict";
import test from "node:test";

import { descreverFormato } from "../../src/mediaflow/static/js/formatos.js";
import { descreverFormatoId } from "../../src/mediaflow/static/js/formatacao.js";
import { marcarRepetidos, resumirPlaylist } from "../../src/mediaflow/static/js/playlist.js";
import { resumirGrupo } from "../../src/mediaflow/static/js/fila-apresentacao.js";
import { noNome } from "../../src/mediaflow/static/js/origens.js";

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
