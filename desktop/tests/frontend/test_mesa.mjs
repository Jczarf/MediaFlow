import test from "node:test";
import assert from "node:assert/strict";
import { cenasQueCabem, criarFonteDoArquivo, instantesDaFita, localizarQuadro, quadroEscuro, recorteCentral, repartirCenas } from "../../src/mediaflow/static/js/fita.js";
import { focoDaMesa, limitarLargura } from "../../src/mediaflow/static/js/mesa.js";
import { resumirPicos, tracoDaOnda } from "../../src/mediaflow/static/js/onda.js";
import { parteEmPreto, sobraNaMoldura } from "../../src/mediaflow/static/js/tarja.js";

test("a mesa mostra um assunto por vez: o que toca, o que foi consultado, o que foi escolhido", () => {
    const foco = (tocando, consultando, detalhando) => focoDaMesa({tocando, consultando, detalhando});
    assert.equal(foco(true, true, true), "player");
    assert.equal(foco(false, true, true), "consulta");
    assert.equal(foco(false, false, true), "detalhes");
    // Escolher uma mídia depois de consultar um link mostra a mídia; fechada ela, a consulta volta.
    assert.equal(focoDaMesa({tocando: false, consultando: true, detalhando: true, escolhida: true}), "detalhes");
    assert.equal(focoDaMesa({tocando: false, consultando: true, detalhando: false, escolhida: true}), "consulta");
    assert.equal(foco(false, false, false), "vazia");
    // A fila aberta por cima da consulta: ela espera, sem se perder.
    assert.equal(focoDaMesa({tocando: false, consultando: true, detalhando: false, naFila: true}), "vazia");
});

test("a divisória deixa espaço para as duas metades", () => {
    assert.equal(limitarLargura(600, 1760), 600);
    assert.equal(limitarLargura(100, 1760), 360);
    assert.equal(limitarLargura(1700, 1760), 1164);
    // Janela apertada: a mesa mantém o mínimo dela.
    assert.equal(limitarLargura(700, 900), 360);
});

test("cada pedaço da fita mostra o instante do meio dele", () => {
    assert.deepEqual(instantesDaFita(80, 4), [10, 30, 50, 70]);
    assert.equal(instantesDaFita(464).length, 8);
});

test("só entram fileiras inteiras de cenas", () => {
    // Três por fileira, 160 por 90, com 8 de vão.
    assert.equal(cenasQueCabem(496, 89), 0);
    assert.equal(cenasQueCabem(496, 90), 3);
    assert.equal(cenasQueCabem(496, 285), 6);
    assert.equal(cenasQueCabem(496, 286), 9);
    // Sobrando altura, quatro fileiras bastam; escondida, nenhuma.
    assert.equal(cenasQueCabem(496, 2000), 12);
    assert.equal(cenasQueCabem(0, 0), 0);
});

test("o quadro é achado na folha, na coluna e na linha certas", () => {
    // Medidas reais do YouTube: folhas de 3 por 3, um quadro a cada 4,94 s, 464 s de vídeo.
    const quadros = {folhas: new Array(11).fill("x"), colunas: 3, linhas: 3, intervalo: 464 / 94};
    assert.deepEqual(localizarQuadro(quadros, 0, 464), {folha: 0, coluna: 0, linha: 0});
    assert.deepEqual(localizarQuadro(quadros, 226, 464), {folha: 5, coluna: 0, linha: 0});
    // Depois do fim, o último quadro que existe, e não um espaço vazio da folha.
    assert.deepEqual(localizarQuadro(quadros, 9999, 464), {folha: 10, coluna: 0, linha: 1});
    assert.deepEqual(localizarQuadro(quadros, -5, 464), {folha: 0, coluna: 0, linha: 0});
});

test("o recorte enche o destino sem deformar", () => {
    assert.deepEqual(recorteCentral(400, 200, 1), {x: 100, y: 0, l: 200, a: 200});
    assert.deepEqual(recorteCentral(200, 400, 1), {x: 0, y: 100, l: 200, a: 200});
    assert.deepEqual(recorteCentral(160, 90, 16 / 9), {x: 0, y: 0, l: 160, a: 90});
});

test("a onda tem uma barra por pedaço, e o silêncio ainda aparece", () => {
    const traco = tracoDaOnda([100, 0]);
    assert.equal(traco, "M2,1.5V38.5M6,19.5V20.5");
});

test("a tarja preta do filme é medida; capa preta com letras fica como é", () => {
    const [largura, altura] = [20, 20];
    const imagem = linha => Uint8ClampedArray.from(Array.from({length: altura}, (_, y) => Array.from({length: largura}, (_, x) => [...Array(3).fill(linha(y, x)), 255])).flat(2));
    // Três linhas pretas em cima e quatro embaixo: vale o lado menor, para não cortar imagem.
    assert.equal(parteEmPreto(imagem(y => (y < 3 || y > 15 ? 0 : 200)), largura, altura), .15);
    assert.equal(parteEmPreto(imagem(() => 200), largura, altura), 0);
    // Letras no meio do preto: a imagem não começa de lado a lado.
    assert.equal(parteEmPreto(imagem((y, x) => (y > 4 && y < 15 && x > 7 && x < 12 ? 255 : 0)), largura, altura), 0);
    // Cena escura quase inteira.
    assert.equal(parteEmPreto(imagem(y => (y < 7 || y > 12 ? 0 : 200)), largura, altura), 0);
});

test("numa miniatura 4:3, a moldura já tira parte da tarja", () => {
    assert.equal(sobraNaMoldura(0, 16 / 9), 0);
    assert.ok(Math.abs(sobraNaMoldura(.13, 16 / 9) - .138) < 1e-9);
    // 4:3 com tarja só até a borda da moldura: nada sobra à vista.
    assert.equal(sobraNaMoldura(.125, 4 / 3), 0);
    assert.ok(Math.abs(sobraNaMoldura(.215, 4 / 3) - .128) < 1e-9);
});

test("um ponto que o navegador não decodifica não apaga o resto da fita", async t => {
    class VideoFalso extends EventTarget {
        videoWidth = 160; videoHeight = 90; duration = 100; error = null; aberturas = 0; buscas = [];
        set src(_) { this.aberturas += 1; this.error = null; queueMicrotask(() => this.dispatchEvent(new Event("loadeddata"))); }
        set currentTime(s) {
            this.buscas.push(s);
            queueMicrotask(() => {
                if (s === 50) this.error = {code: 3};
                this.dispatchEvent(new Event(this.error ? "error" : "seeked"));
            });
        }
        removeAttribute() {}
        load() {}
    }
    const video = new VideoFalso();
    const antes = [globalThis.document, globalThis.MediaError];
    globalThis.document = {createElement: () => video};
    globalThis.MediaError = {MEDIA_ERR_DECODE: 3};
    t.after(() => { [globalThis.document, globalThis.MediaError] = antes; });
    const fonte = criarFonteDoArquivo("/arquivo");
    let desenhados = 0;
    const tela = {drawImage: () => { desenhados += 1; }};
    for (const segundos of [10, 50, 90]) await fonte.desenhar(tela, 0, 0, 160, 90, segundos);
    assert.equal(desenhados, 3);
    assert.deepEqual(video.buscas, [10, 50, 47, 90]);
    assert.equal(video.aberturas, 2);
    fonte.encerrar();
    await assert.rejects(fonte.desenhar(tela, 0, 0, 160, 90, 20));
});

test("as cenas de uma coleção se repartem entre os vídeos, do começo ao fim de cada um", () => {
    const videos = [{id: "a", segundos: 100}, {id: "b", segundos: 400}];
    const cenas = repartirCenas(videos, 6);
    assert.deepEqual(cenas.map(c => c.video.id), ["a", "a", "a", "b", "b", "b"]);
    assert.ok(cenas[2].instante > 50 && cenas[2].instante < 100 && cenas[5].instante > 200 && cenas[5].instante < 400);
    // Vídeos demais para os lugares: um quadro dos primeiros. Sem lugar, nada.
    assert.deepEqual(repartirCenas([..."abcd"].map(id => ({id, segundos: 10})), 3).map(c => c.video.id), ["a", "b", "c"]);
    assert.deepEqual(repartirCenas(videos, 0), []);
    assert.equal(repartirCenas([..."abcd"].map(id => ({id, segundos: 10})), 9).length, 9);
});

test("quadro preto não vira cena; noite com alguma luz, sim", () => {
    const quadro = claros => Uint8ClampedArray.from({length: 400}, (_, i) => (i % 4 < 3 && i / 4 < claros ? 200 : 8));
    assert.equal(quadroEscuro(quadro(0)), true);
    assert.equal(quadroEscuro(quadro(1)), true);
    assert.equal(quadroEscuro(quadro(5)), false);
});

test("a onda cabe em menos barras sem perder os picos", () => {
    assert.deepEqual(resumirPicos([1, 9, 2, 3, 4, 8], 3), [9, 3, 8]);
    assert.deepEqual(resumirPicos([1, 2], 5), [1, 2]);
    assert.deepEqual(resumirPicos([1, 2], 0), [1, 2]);
});

test("o ponto que falha de novo faz a fita voltar mais, até desistir", async t => {
    class VideoFalso extends EventTarget {
        videoWidth = 160;
        videoHeight = 90;
        duration = 100;
        error = null;
        buscas = [];
        set src(_) { this.error = null; queueMicrotask(() => { this.dispatchEvent(new Event("loadedmetadata")); this.dispatchEvent(new Event("loadeddata")); }); }
        set currentTime(valor) {
            this.buscas.push(valor);
            const falha = valor > 44 && valor <= 50;
            if (falha) this.error = {code: 3};
            queueMicrotask(() => this.dispatchEvent(new Event(falha ? "error" : "seeked")));
        }
        removeAttribute() {}
        load() {}
    }
    const video = new VideoFalso();
    const antes = [globalThis.document, globalThis.MediaError];
    globalThis.document = {createElement: () => video};
    globalThis.MediaError = {MEDIA_ERR_DECODE: 3};
    t.after(() => { [globalThis.document, globalThis.MediaError] = antes; });
    const fonte = criarFonteDoArquivo("/arquivo");
    await fonte.desenhar({drawImage: () => {}}, 0, 0, 160, 90, 50);
    assert.deepEqual(video.buscas, [50, 47, 44]);
});
