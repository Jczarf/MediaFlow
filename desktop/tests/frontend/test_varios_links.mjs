import assert from "node:assert/strict";
import test from "node:test";

import { descreverRepetido } from "../../src/mediaflow/static/js/media.js";
import { formatoDoLink } from "../../src/mediaflow/static/js/varios-links.js";

const video = altura => ({
    id: `mp4-${altura}`, formato: "mp4", tipo: "video_audio", largura: altura * 16 / 9, altura, fps: 30,
    bitrate_audio_kbps: null, tamanho_estimado_bytes: 1000, qualidade: altura, codecs_confirmados: true,
});
const audio = (id, formato, kbps) => ({
    id, formato, tipo: "audio", largura: null, altura: null, fps: null,
    bitrate_audio_kbps: kbps, tamanho_estimado_bytes: 1000, qualidade: null, codecs_confirmados: true,
});
const TODOS = [video(2160), video(1080), video(360), audio("mp3-320", "mp3", 320), audio("m4a-original", "m4a", 128)];

test("cada link leva o formato que a consulta dele sozinho sugeriria", () => {
    assert.equal(formatoDoLink(TODOS, "video", null).id, "mp4-1080");
    assert.equal(formatoDoLink(TODOS, "video", {tipo: "mp4", altura: 720}).id, "mp4-360");
    assert.match(formatoDoLink(TODOS, "audio", null).id, /^(?:mp3|m4a)-/);
    assert.equal(formatoDoLink([], "video", null), null);
    // Uma origem que só tem o som ainda pode ser baixada.
    assert.equal(formatoDoLink([audio("mp3-320", "mp3", 320)], "video", null).id, "mp3-320");
});

test("o aviso de repetido diz em que formato o arquivo já está", () => {
    const pronto = formato_id => ({estado: "concluido", formato_id, formato_efetivo: null, trecho_inicio: null, trecho_fim: null});
    const texto = tarefas => descreverRepetido(tarefas).replaceAll("\u00a0", " ");
    assert.equal(texto([]), "");
    assert.equal(texto([pronto("mp3-320")]), "Já está na biblioteca em MP3 320 kbps");
    assert.equal(texto([pronto("mp3-320"), pronto("mp3-320"), pronto("mp4-1080")]), "Já está na biblioteca em MP3 320 kbps e MP4 1080p");
    assert.equal(texto([{...pronto("mp3-320"), estado: "pendente"}]), "Já está na fila de downloads");
});
