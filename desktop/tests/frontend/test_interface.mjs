import {test} from "node:test";
import assert from "node:assert/strict";
import {codecRestrito, descreverFormatoId, ehAudio, formatarCompacto, formatarDataCurta, formatarRelativo, formatarRelogio, iniciais, rotuloQualidade}
    from "../../src/mediaflow/static/js/formatacao.js";
import {descreverFormato, descreverPadrao, escolherInicial} from "../../src/mediaflow/static/js/formatos.js";
import {detalharEstado, medirTransferencia} from "../../src/mediaflow/static/js/fila-apresentacao.js";
import {partesRealcadas} from "../../src/mediaflow/static/js/biblioteca-item.js";
import {montarNotificacoes} from "../../src/mediaflow/static/js/notificacoes.js";

const NBSP = " ";
const video = (altura, codec) => descreverFormato({id: `mp4-${altura}${codec ? `-${codec}` : ""}`, formato: "mp4", tipo: "video_audio",
    largura: Math.round(altura * 16 / 9), altura, tamanho_estimado_bytes: null});
const audio = descreverFormato({id: "mp3-320", formato: "mp3", tipo: "audio", bitrate_audio_kbps: 320, tamanho_estimado_bytes: 1});
const m4a = descreverFormato({id: "m4a-original", formato: "m4a", tipo: "audio", bitrate_audio_kbps: null, tamanho_estimado_bytes: 1});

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

test("o realce acompanha a busca: sem acento e em qualquer ordem", () => {
    const achados = (nome, termo) => partesRealcadas(nome, termo).filter(([, achado]) => achado).map(([texto]) => texto);
    assert.deepEqual(partesRealcadas("Jóga ao vivo", "joga"), [["Jóga", true], [" ao vivo", false]]);
    assert.deepEqual(partesRealcadas("Jóga", ""), [["Jóga", false]]);
    assert.deepEqual(partesRealcadas("", "joga"), []);
    assert.deepEqual(achados("Cálculo: Integrais por partes", "integrais calculo"), ["Cálculo", "Integrais"]);
    assert.deepEqual(achados("Aula 12: Integrais", "aula 12"), ["Aula 12"]);
    assert.deepEqual(achados("Mariana canta Ária", "ar"), ["Ár"]);
    // Acento escrito à parte e emoji não deslocam o destaque.
    assert.deepEqual(partesRealcadas("🎵 Jo\u0301ga", "joga"), [["🎵 ", false], ["Jo\u0301ga", true]]);
    assert.deepEqual(achados("Oceano", "djavan"), []);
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
    assert.deepEqual(escolherInicial(opcoes, null), {aba: "video", video: "mp4-1080", audio: "mp3-320"});
    assert.equal(escolherInicial(opcoes, {tipo: "mp4", altura: 2160}).video, "mp4-2160");
    // Preferência indisponível: a maior qualidade que não passe dela.
    assert.equal(escolherInicial(opcoes, {tipo: "mp4", altura: 900}).video, "mp4-720");
    assert.equal(escolherInicial([video(2160)], null).video, "mp4-2160");
    assert.equal(escolherInicial(opcoes, {tipo: "mp3"}).aba, "audio");
    assert.deepEqual(escolherInicial([audio], {tipo: "mp4", altura: 1080}), {aba: "audio", video: null, audio: "mp3-320"});
    assert.equal(descreverPadrao({tipo: "mp4", altura: 1080}), "MP4 1080p (Full HD)");
    assert.equal(descreverPadrao(null), null);
});

test("VP9 e AV1 só são sugeridos a quem os escolheu ou sem H.264", () => {
    const opcoes = [video(2160, "vp9"), video(1440, "av1"), video(1080, "vp9"), video(720), audio, m4a];
    // Padrões gravados pela 1.1.0 não têm "prioridade": continuam em H.264.
    for (const antigo of [null, {tipo: "mp4", altura: 1080}, {tipo: "mp4", altura: 2160}]) {
        assert.equal(escolherInicial(opcoes, antigo).video, "mp4-720");
    }
    assert.equal(escolherInicial(opcoes, {tipo: "mp4", altura: 2160, prioridade: "qualidade"}).video, "mp4-2160-vp9");
    assert.equal(escolherInicial(opcoes, {tipo: "mp4", altura: 1440, prioridade: "qualidade"}).video, "mp4-1440-av1");
    assert.equal(escolherInicial(opcoes.slice(0, 3), null).video, "mp4-1080-vp9");
    assert.equal(descreverPadrao({tipo: "mp4", altura: 2160, prioridade: "qualidade"}), "MP4 2160p (Ultra HD), em qualquer codec");
});

test("M4A é sugerido só a quem o salvou, e a falta dele não muda de aba", () => {
    assert.deepEqual(escolherInicial([video(720), audio, m4a], {tipo: "m4a"}), {aba: "audio", video: "mp4-720", audio: "m4a-original"});
    assert.equal(escolherInicial([video(720), audio, m4a], {tipo: "mp3"}).audio, "mp3-320");
    assert.deepEqual(escolherInicial([video(720), audio], {tipo: "m4a"}), {aba: "audio", video: "mp4-720", audio: "mp3-320"});
    assert.equal(descreverPadrao({tipo: "m4a"}), "M4A com o áudio original");
});

test("rótulos e tipo dos identificadores de formato", () => {
    assert.equal(descreverFormatoId("mp4-2160-vp9"), "MP4 · 2160p (Ultra HD) · VP9");
    assert.equal(descreverFormatoId("mp4-ate-1080"), "MP4 · até 1080p");
    assert.equal(descreverFormatoId("mp4-max-2160"), "MP4 · até 2160p, maior qualidade");
    assert.equal(descreverFormatoId("mp4-max-2160", "mp4-1440-av1"), "MP4 · 1440p (QHD) · AV1");
    assert.equal(descreverFormatoId("m4a-original"), "M4A · áudio original");
    assert.deepEqual(["mp3-320", "m4a-original", "mp4-720", "mp4-max-2160", null].map(ehAudio), [true, true, false, false, false]);
    assert.deepEqual(["mp4-2160-vp9", "mp4-1440-av1", "mp4-1080", "mp4-max-2160", undefined].map(codecRestrito),
        ["VP9", "AV1", null, null, null]);
});

test("linha de estado da fila", () => {
    // Só os números que a transferência informou, com a porcentagem inteira.
    const progresso = {percentual: 72.9, bytes_transferidos: 870e6, bytes_totais: 1.2e9, velocidade_bytes_s: 18.4e6, eta_transferencia_s: 26};
    assert.deepEqual(medirTransferencia({estado: "baixando", progresso}),
        {andamento: `72% · 0:26${NBSP}restantes`, velocidade: `18,4${NBSP}MB/s`, recebido: `870${NBSP}MB de 1,2${NBSP}GB`});
    assert.deepEqual(medirTransferencia({estado: "baixando", progresso: {bytes_transferidos: 5e6, bytes_totais: null}}),
        {andamento: "", velocidade: "", recebido: `5${NBSP}MB`});
    assert.deepEqual(medirTransferencia({estado: "concluido", tamanho_bytes: 23.8e6}),
        {andamento: "Salvo na biblioteca", velocidade: `23,8${NBSP}MB`, recebido: ""});
    assert.deepEqual(medirTransferencia({estado: "preparando", progresso: null}), {andamento: "", velocidade: "", recebido: ""});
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

test("a falha leva de volta à consulta do link; a interrupção, não", () => {
    const consultadas = [];
    const url = "https://www.youtube.com/watch?v=x";
    const lista = montarNotificacoes({consultar: endereco => consultadas.push(endereco), atividade: [
        {id: "a", estado: "falhou", titulo: "Vídeo", url}, {id: "b", estado: "interrompido", titulo: "Outro", url},
    ]});
    assert.equal(lista[0].acao.rotulo, "Consultar de novo");
    lista[0].acao.aoEscolher();
    assert.deepEqual(consultadas, [url]);
    assert.equal(lista[1].acao, undefined);
});
