import {test} from "node:test";
import assert from "node:assert/strict";
import {descreverFormatoId, formatarCompacto, formatarDataCurta, formatarRelativo, formatarRelogio, iniciais, rotuloQualidade}
    from "../../src/mediaflow/static/js/formatacao.js";
import {descreverFormato, descreverPadrao, escolherInicial} from "../../src/mediaflow/static/js/formatos.js";
import {detalharEstado} from "../../src/mediaflow/static/js/fila-apresentacao.js";
import {montarNotificacoes} from "../../src/mediaflow/static/js/notificacoes.js";

const NBSP = " ";
const video = altura => descreverFormato({id: `mp4-${altura}`, formato: "mp4", tipo: "video_audio",
    largura: Math.round(altura * 16 / 9), altura, tamanho_estimado_bytes: null});
const audio = descreverFormato({id: "mp3-320", formato: "mp3", tipo: "audio", bitrate_audio_kbps: 320, tamanho_estimado_bytes: 1});

test("rótulos de qualidade com selo somente acima de 1080p", () => {
    assert.deepEqual(rotuloQualidade(2160), {texto: "2160p (Ultra HD)", selo: "4K"});
    assert.deepEqual(rotuloQualidade(1440), {texto: "1440p (QHD)", selo: "2K"});
    assert.deepEqual(rotuloQualidade(1080), {texto: "1080p (Full HD)", selo: null});
    assert.deepEqual(rotuloQualidade(480), {texto: "480p", selo: null});
    assert.equal(descreverFormatoId("mp4-720"), "MP4 · 720p (HD)");
    assert.equal(descreverFormatoId("mp3-320"), `MP3 · 320${NBSP}kbps`);
});

test("duração em relógio, números compactos e datas", () => {
    assert.equal(formatarRelogio(296), "4:56");
    assert.equal(formatarRelogio(3725), "1:02:05");
    assert.equal(formatarRelogio(0), "0:00");
    assert.equal(formatarRelogio(null), null);
    assert.equal(formatarRelogio(-1), null);
    assert.equal(formatarCompacto(3_412_345), `3,4${NBSP}mi`);
    assert.equal(formatarCompacto(980), "980");
    assert.equal(formatarDataCurta("2024-01-12"), "12 de jan. de 2024");
    assert.equal(formatarDataCurta("2024-02-30"), null);
});

test("tempo relativo até uma semana; depois, data absoluta", () => {
    const agora = Date.parse("2026-11-27T12:00:00Z");
    assert.equal(formatarRelativo("2026-11-27T11:59:40Z", agora), "agora mesmo");
    assert.equal(formatarRelativo("2026-11-27T11:57:00Z", agora), "há 3 minutos");
    assert.equal(formatarRelativo("2026-11-24T12:00:00Z", agora), "há 3 dias");
    assert.match(formatarRelativo("2026-10-01T12:00:00Z", agora), /^01\/10\/2026/);
    assert.equal(formatarRelativo("inválido", agora), "");
});

test("iniciais por grafema, ignorando símbolos", () => {
    assert.equal(iniciais("Viagem & Natureza"), "VN");
    assert.equal(iniciais("jawed"), "J");
    assert.equal(iniciais("Ólafur Darri Ólafsson"), "ÓD");
    assert.equal(iniciais("🦊 Fox"), "F");
    assert.equal(iniciais(null), "");
});

test("formato inicial: preferência salva ou melhor qualidade até 1080p", () => {
    const opcoes = [video(2160), video(1080), video(720), audio];
    assert.deepEqual(escolherInicial(opcoes, null), {tipo: "mp4", mp4: "mp4-1080", mp3: "mp3-320"});
    assert.equal(escolherInicial(opcoes, {tipo: "mp4", altura: 2160}).mp4, "mp4-2160");
    // Preferência indisponível: a maior qualidade que não passe dela.
    assert.equal(escolherInicial(opcoes, {tipo: "mp4", altura: 900}).mp4, "mp4-720");
    assert.equal(escolherInicial([video(2160)], null).mp4, "mp4-2160");
    assert.equal(escolherInicial(opcoes, {tipo: "mp3"}).tipo, "mp3");
    assert.deepEqual(escolherInicial([audio], {tipo: "mp4", altura: 1080}), {tipo: "mp3", mp4: null, mp3: "mp3-320"});
    assert.equal(descreverPadrao({tipo: "mp4", altura: 1080}), "MP4 1080p (Full HD)");
    assert.equal(descreverPadrao(null), null);
});

test("linha de estado da fila", () => {
    assert.equal(detalharEstado({estado: "baixando", progresso: {bytes_transferidos: 870e6, bytes_totais: 1.2e9,
        total_estimado: false, velocidade_bytes_s: 18.4e6, eta_transferencia_s: 18}}),
        `870${NBSP}MB de 1,2${NBSP}GB · 18,4${NBSP}MB/s · 0:18 restantes`);
    assert.equal(detalharEstado({estado: "baixando", progresso: {bytes_transferidos: 5e6, bytes_totais: null}}), `5${NBSP}MB`);
    assert.equal(detalharEstado({estado: "concluido", tamanho_bytes: 23.8e6}), `23,8${NBSP}MB`);
    assert.equal(detalharEstado({estado: "falhou", erro: "Este vídeo é privado."}), "Este vídeo é privado.");
    assert.equal(detalharEstado({estado: "pendente"}), "");
});

test("central operacional: falhas, recuperações, avisos e dependências; concluídos não", () => {
    const agora = Date.parse("2026-11-27T12:00:00Z");
    const lista = montarNotificacoes({
        problemas: ["ffmpeg não encontrado no PATH."],
        avisos: [{codigo: "espaco_baixo", mensagem: "Restam 850 MB livres."},
                 {codigo: "ytdlp_desatualizado", mensagem: "Antigo.", comando: "pip install -U yt-dlp"}],
        atividade: [
            {id: "a", estado: "falhou", titulo: "Vídeo", erro: "Este vídeo é privado.", finalizado_em: "2026-11-27T11:57:00Z"},
            {id: "b", estado: "interrompido", titulo: null, url: "https://www.youtube.com/watch?v=x", finalizado_em: "2026-11-27T11:00:00Z"},
            {id: "c", estado: "concluido", titulo: "Pronto"},
        ],
    }, agora);
    assert.deepEqual(lista.map(n => [n.tipo, n.titulo]), [
        ["problema", "Dependência indisponível"],
        ["aviso", "Espaço em disco baixo"],
        ["aviso", "Atualização do yt-dlp disponível"],
        ["falhou", "Falha no download"],
        ["interrompido", "Download interrompido"],
    ]);
    assert.equal(lista[3].detalhe, "Vídeo: Este vídeo é privado.");
    assert.equal(lista[3].quando, "há 3 minutos");
    assert.equal(lista[2].comando, "pip install -U yt-dlp");
    // Chaves estáveis: a mesma falha não volta a acender o indicador após lida.
    assert.equal(new Set(lista.map(n => n.chave)).size, lista.length);
    assert.equal(lista[3].chave, "tarefa:a:falhou");
});
