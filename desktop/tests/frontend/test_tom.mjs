import test from "node:test";
import assert from "node:assert/strict";
import { tomDominante } from "../../src/mediaflow/static/js/tom.js";
import { classeDeQualidade, descreverFormatoId, nomeDaMidia, partesDoNome, formatarDiaHora, formatarDuracaoTotal, qualidadeCurta } from "../../src/mediaflow/static/js/formatacao.js";

const pintar = (...cores) => Uint8ClampedArray.from(cores.flatMap(([r, g, b]) => Array.from({length: 40}, () => [r, g, b, 255]).flat()));

test("o tom vem da cor que mais aparece e mantém o contraste com o texto branco", () => {
    const verde = tomDominante(pintar([40, 160, 90], [40, 160, 90], [200, 30, 30]));
    assert.match(verde, /^hsl\(1[3-6]\d \d+% 22%\)$/);
    // Preto e branco não tinge nada; amarelo escuro iria para o oliva e vai para o marrom, mais fechado para não virar barro.
    assert.equal(tomDominante(pintar([10, 10, 10], [240, 240, 240])), "hsl(345 10% 17%)");
    assert.match(tomDominante(pintar([220, 180, 40])), /^hsl\(34 40% 18%\)$/);
    // Uma chama pequena numa cena azul: vale a área, e não a cor mais viva.
    assert.match(tomDominante(pintar([30, 60, 90], [35, 66, 96], [28, 58, 88], [32, 62, 92], [255, 120, 0])), /^hsl\(2[01]\d /);
});

test("rótulos curtos sobre a capa e duração somada", () => {
    assert.equal(qualidadeCurta("mp4-1080"), "1080p");
    assert.equal(qualidadeCurta("mp4-2160-vp9"), "4K");
    assert.equal(qualidadeCurta("mp4-ate-1080", "mp4-720"), "720p");
    assert.equal(qualidadeCurta("m4a-original"), "M4A");
    assert.equal(formatarDuracaoTotal(1020), "17\u00A0min");
    assert.equal(formatarDuracaoTotal(3900), "1\u00A0h 5\u00A0min");
    assert.equal(formatarDuracaoTotal(0), "");
});

test("o dia aparece como se fala, sem contar 24 horas", () => {
    const agora = new Date(2026, 11, 22, 0, 30);
    const em = (...partes) => formatarDiaHora(new Date(...partes).toISOString(), agora);
    assert.equal(em(2026, 11, 22, 0, 10), "hoje, 00:10");
    // Vinte minutos antes, mas do outro lado da meia-noite.
    assert.equal(em(2026, 11, 21, 23, 50), "ontem, 23:50");
    assert.match(em(2026, 11, 19, 12, 0), /^19 de dez/);
    assert.match(em(2025, 11, 19, 12, 0), /2025$/);
    assert.equal(formatarDiaHora(null), "");
    assert.equal(formatarDiaHora("inválida"), "");
});

test("filme em tela larga leva o nome da qualidade que se conhece; vídeo em pé fica como é", () => {
    for (const [altura, classe] of [[804, 1080], [818, 1080], [800, 1080], [1038, 1080], [534, 720], [858, 1152], [1071, 1440], [1606, 2160], [1080, 1080], [360, 360]]) {
        assert.equal(classeDeQualidade(altura), classe, `${altura}`);
    }
    for (const altura of [576, 540, 608, 640, 1024]) assert.equal(classeDeQualidade(altura), altura);
    assert.equal(qualidadeCurta("mp4-804"), "1080p");
    assert.equal(descreverFormatoId("mp4-1606-vp9"), "MP4 · 2160p (Ultra HD) · VP9");
});

test("o nome se divide em título e artista sem perder nada", () => {
    const musica = nome => Object.values(partesDoNome(nome, {audio: true}));
    assert.deepEqual(musica("Komiku - Opening [Creative Commons Music] 🔴"), ["Opening", "Komiku"]);
    assert.deepEqual(musica("Scott Buckley - 'Legionnaire' [Epic Orchestral CC-BY]"), ["Legionnaire", "Scott Buckley"]);
    assert.deepEqual(musica("'Artemis' [Inspirational Epic Orchestra CC-BY] - Scott Buckley"), ["Artemis", "Scott Buckley"]);
    assert.deepEqual(musica('Josh Woodward: "Show Me" (Official Lyric Video)'), ["Show Me", "Josh Woodward"]);
    assert.deepEqual(musica("Faixa sem artista"), ["Faixa sem artista", ""]);
    // No vídeo o título vem antes; dois-pontos sem aspas fazem parte do nome.
    assert.deepEqual(Object.values(partesDoNome("Coffee Run - Blender Open Movie")), ["Coffee Run", "Blender Open Movie"]);
    assert.deepEqual(Object.values(partesDoNome("Caminandes 3: Llamigos")), ["Caminandes 3: Llamigos", ""]);
});

test("o nome editado vale como foi escrito; sem ele, vale o da origem dividido", () => {
    const musica = {formato_id: "mp3-320", titulo: "Komiku - Opening", nome: null, artista: null};
    assert.deepEqual(nomeDaMidia(musica), {principal: "Opening", secundario: "Komiku", completo: "Komiku - Opening"});
    assert.deepEqual(nomeDaMidia({...musica, nome: "A - B", artista: ""}), {principal: "A - B", secundario: "", completo: "A - B"});
    assert.equal(nomeDaMidia({...musica, nome: "Abertura", artista: "Komiku"}).completo, "Komiku - Abertura");
    assert.equal(nomeDaMidia({formato_id: "mp4-1080", nome: "Spring", artista: "Blender"}).completo, "Spring - Blender");
    assert.equal(nomeDaMidia({formato_id: "mp4-1080", titulo: null, nome_arquivo: "media.mp4"}).principal, "media.mp4");
});
