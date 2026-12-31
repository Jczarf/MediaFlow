// Vários links colados de uma vez: cada um é consultado como se viesse sozinho, e os escolhidos vão para a fila em ordem.
import { criarDownload, obterDoLink, obterMetadados, obterPrevia } from "./api.js";
import { ehAudio, formatarContagem, formatarRelogio } from "./formatacao.js";
import { descreverFormato, descreverPadrao, escolherInicial, formatarTamanho, lerPadrao } from "./formatos.js";
import { capaPeloEndereco, descreverRepetido, obterUrlMiniatura } from "./media.js";
import { mostrarMensagem } from "./mensagens.js";
import { icone } from "./menu.js";
import { capaDaConsulta } from "./miniatura.js";

const MAXIMO = 30;
/** Consultas ao mesmo tempo: mais que isto faz a origem limitar os pedidos. */
const JUNTAS = 3;

/** Playlist pura, sem um vídeo escolhido: os vídeos dela se escolhem em outra tela. */
const soPlaylist = url => /[?&]list=/.test(url) && !/[?&]v=|youtu\.be\/[\w-]{11}/.test(url);

/** O formato que a consulta de um link sozinho sugeriria, preferindo vídeo ou áudio. */
export function formatoDoLink(formatos, tipo, padrao) {
    const opcoes = (formatos ?? []).map(descreverFormato).filter(Boolean);
    const inicial = escolherInicial(opcoes, padrao);
    return opcoes.find(o => o.id === (inicial[tipo] ?? inicial.video ?? inicial.audio)) ?? null;
}

function elemento(tag, classe, texto) {
    const novo = document.createElement(tag);
    if (classe) novo.className = classe;
    if (texto !== undefined) novo.textContent = texto;
    return novo;
}

function criarLinha(url) {
    const li = elemento("li", "playlist-item");
    const rotulo = elemento("label");
    const caixa = elemento("input");
    caixa.type = "checkbox";
    caixa.checked = true;
    const capa = elemento("span", "playlist-item-capa");
    capa.append(icone("filme"));
    const titulo = elemento("span", "playlist-item-titulo");
    titulo.dir = "auto";
    const nome = elemento("span", "", url.replace(/^https?:\/\/(?:www\.)?/, ""));
    const detalhe = elemento("small", "", "Na espera");
    titulo.append(nome, detalhe);
    const tempo = elemento("span", "playlist-item-meta");
    rotulo.append(caixa, capa, titulo, tempo);
    li.append(rotulo);
    const mostrarCapa = (origem, endereco) => {
        const antiga = capa.querySelector("img");
        const nova = endereco ? capaDaConsulta(origem, endereco) : null;
        if (!nova || antiga?.getAttribute("src") === nova) return;
        const imagem = elemento("img");
        imagem.alt = "";
        imagem.src = nova;
        imagem.addEventListener("load", () => antiga?.remove());
        imagem.addEventListener("error", () => imagem.remove());
        capa.append(imagem);
    };
    // A do YouTube sai do próprio endereço, antes de qualquer resposta.
    mostrarCapa("youtube", capaPeloEndereco(url));
    const linha = {url, li, caixa, mostrarCapa, nome, detalhe, tempo, dados: null, guardados: [], repetido: "", erro: "", consultada: false, mexida: false};
    linha.pronta = new Promise(resolver => { linha.avisar = resolver; });
    return linha;
}

/** Devolve uma promessa resolvida quando o diálogo fecha. */
export function abrirVariosLinks(links, {aoAdicionar = () => {}, motorPronto = () => true} = {}) {
    return new Promise(resolver => {
        const padrao = lerPadrao();
        let tipo = padrao && padrao.tipo !== "mp4" ? "audio" : "video";
        let enviando = false;
        const controlador = new AbortController();
        const linhas = links.slice(0, MAXIMO).map(criarLinha);

        const dialogo = elemento("dialog", "painel-dialogo confirmacao varios-links");
        const titulo = elemento("h2", "", `${formatarContagem(linhas.length)} links para baixar`);
        titulo.id = "varios-links-titulo";
        dialogo.setAttribute("aria-labelledby", titulo.id);
        const formulario = elemento("form");
        const topo = elemento("div", "varios-links-topo");
        const situacao = elemento("p", "texto-auxiliar");
        situacao.setAttribute("role", "status");
        const tipos = elemento("div", "alternador alternador-texto");
        tipos.setAttribute("role", "group");
        tipos.setAttribute("aria-label", "O que baixar");
        const botoesTipo = [["video", "Vídeo"], ["audio", "Áudio"]].map(([valor, texto]) => {
            const botao = elemento("button", "", texto);
            botao.type = "button";
            botao.addEventListener("click", () => { tipo = valor; linhas.forEach(marcarRepetida); atualizar(); });
            tipos.append(botao);
            return [valor, botao];
        });
        topo.append(situacao, tipos);
        const lista = elemento("ol", "playlist-itens");
        lista.append(...linhas.map(l => l.li));
        const acoes = elemento("p", "acoes-linha");
        const voltar = elemento("button", "botao-secundario", "Voltar");
        voltar.type = "button";
        const baixar = elemento("button", "botao");
        acoes.append(voltar, baixar);
        formulario.append(topo, lista, acoes);
        dialogo.append(titulo);
        const deFora = links.length - linhas.length;
        if (deFora) dialogo.append(elemento("p", "texto-auxiliar", `Cabem ${MAXIMO} por vez. Cole ${deFora === 1 ? "o outro" : `os outros ${formatarContagem(deFora)}`} depois.`));
        dialogo.append(formulario);

        const opcaoDe = linha => (linha.dados ? formatoDoLink(linha.dados.formatos, tipo, padrao) : null);
        const escolhida = linha => linha.caixa.checked && !linha.erro;

        /** O que já está na biblioteca nesse tipo começa desmarcado, a não ser que a pessoa já tenha mexido. */
        function marcarRepetida(linha) {
            linha.repetido = descreverRepetido(linha.guardados.filter(t => t.trecho_fim == null && ehAudio(t.formato_id) === (tipo === "audio")));
            if (!linha.mexida && !linha.erro) linha.caixa.checked = !linha.repetido;
        }

        function atualizar() {
            for (const [valor, botao] of botoesTipo) { botao.setAttribute("aria-pressed", String(valor === tipo)); botao.disabled = enviando; }
            for (const linha of linhas) {
                const opcao = opcaoDe(linha);
                linha.caixa.disabled = Boolean(linha.erro) || enviando;
                linha.li.dataset.disponivel = String(!linha.erro);
                linha.li.toggleAttribute("data-ja-tem", Boolean(linha.repetido));
                if (linha.erro) linha.detalhe.textContent = linha.erro;
                else if (opcao) linha.detalhe.textContent = [linha.repetido || opcao.curta, opcao.tamanho === "Não informado" ? "" : opcao.tamanho].filter(Boolean).join(" · ");
            }
            const faltam = linhas.filter(l => !l.consultada).length;
            const escolhidas = linhas.filter(escolhida);
            const bytes = escolhidas.reduce((soma, l) => soma + (l.dados?.formatos.find(f => f.id === opcaoDe(l)?.id)?.tamanho_estimado_bytes ?? 0), 0);
            if (!enviando) {
                situacao.textContent = faltam ? `Consultando ${formatarContagem(linhas.length - faltam + 1)} de ${formatarContagem(linhas.length)}…`
                    : [tipo === "video" ? descreverPadrao(padrao?.tipo === "mp4" ? padrao : {tipo: "mp4", altura: 1080}).replace("MP4 ", "MP4 até ") : descreverPadrao(padrao?.tipo === "m4a" ? padrao : {tipo: "mp3"}),
                        bytes ? `${formatarTamanho(bytes)} no total` : ""].filter(Boolean).join(" · ");
                baixar.textContent = escolhidas.length ? `Baixar ${formatarContagem(escolhidas.length)}` : "Baixar";
            }
            baixar.disabled = enviando || !escolhidas.length || !motorPronto();
        }

        function recusar(linha, motivo) {
            linha.erro = motivo;
            linha.caixa.checked = false;
        }

        async function consultar(linha) {
            linha.detalhe.textContent = "Consultando…";
            if (soPlaylist(linha.url)) { recusar(linha, "É uma playlist: cole este link sozinho para escolher os vídeos"); return; }
            obterPrevia(linha.url, controlador.signal).then(previa => { if (previa && !linha.dados && !linha.erro) linha.nome.textContent = previa.titulo; });
            try {
                const dados = await obterMetadados(linha.url, {modo: /[?&]list=/.test(linha.url) ? "video" : null, sinal: controlador.signal});
                if (dados.tipo === "playlist" || dados.tipo === "escolha") { recusar(linha, "É uma playlist: cole este link sozinho para escolher os vídeos"); return; }
                if (linhas.some(l => l !== linha && l.dados?.url === dados.url)) { recusar(linha, "O mesmo link apareceu duas vezes"); return; }
                linha.dados = dados;
                linha.nome.textContent = dados.titulo;
                linha.tempo.textContent = formatarRelogio(dados.duracao) ?? "";
                linha.mostrarCapa(dados.origem, obterUrlMiniatura(dados.miniatura));
                if (!opcaoDe(linha)) { recusar(linha, "Nenhum formato disponível"); return; }
                linha.guardados = await obterDoLink(dados.url, controlador.signal);
                marcarRepetida(linha);
            } catch (erro) {
                recusar(linha, erro.message);
            }
        }

        // As consultas seguem na ordem da lista, poucas por vez; quem baixa espera só a que falta.
        const espera = [...linhas];
        const trabalhador = async () => {
            for (let linha = espera.shift(); linha && !controlador.signal.aborted; linha = espera.shift()) {
                await consultar(linha);
                linha.consultada = true;
                linha.avisar();
                atualizar();
            }
        };

        // O motor de download pode ficar pronto só depois de a lista abrir.
        const vigia = setInterval(() => { if (!enviando && baixar.disabled && motorPronto() && linhas.some(escolhida)) atualizar(); }, 1000);

        function fechar() {
            clearInterval(vigia);
            controlador.abort();
            for (const linha of linhas) linha.avisar();
            dialogo.close();
            dialogo.remove();
            resolver();
        }

        async function enviar() {
            enviando = true;
            baixar.ariaBusy = "true";
            atualizar();
            const problemas = [];
            let adicionados = 0;
            let jaTinha = 0;
            const pedidas = linhas.filter(escolhida);
            for (const [indice, linha] of pedidas.entries()) {
                situacao.textContent = `Adicionando ${formatarContagem(indice + 1)} de ${formatarContagem(pedidas.length)}…`;
                await linha.pronta;
                if (controlador.signal.aborted) return;
                if (linha.erro) { problemas.push(linha.erro); continue; }
                // Só se soube agora, depois do clique, que ele já está na biblioteca.
                if (!linha.caixa.checked) { jaTinha += 1; continue; }
                const {dados} = linha;
                try {
                    await criarDownload({
                        url: dados.url, formato_id: opcaoDe(linha).id, titulo: dados.titulo?.slice(0, 512) || null,
                        miniatura: obterUrlMiniatura(dados.miniatura),
                        duracao: Number.isFinite(dados.duracao) && dados.duracao >= 0 ? dados.duracao : null,
                    });
                    adicionados += 1;
                    aoAdicionar();
                } catch (erro) { problemas.push(erro.message); }
            }
            fechar();
            if (problemas.length) {
                mostrarMensagem({tipo: adicionados ? "aviso" : "erro",
                    titulo: `${formatarContagem(problemas.length)} de ${formatarContagem(pedidas.length)} links não ${problemas.length === 1 ? "entrou" : "entraram"} na fila`,
                    texto: [...new Set(problemas)].slice(0, 2).join(" ")});
            } else if (jaTinha) {
                mostrarMensagem({tipo: "ok", titulo: jaTinha === 1 ? "Um dos links já estava na biblioteca" : `${formatarContagem(jaTinha)} dos links já estavam na biblioteca`,
                    texto: "Para baixar de novo, cole o link e marque a caixa dele."});
            }
        }

        for (const linha of linhas) linha.caixa.addEventListener("change", () => { linha.mexida = true; atualizar(); });
        voltar.addEventListener("click", fechar);
        dialogo.addEventListener("cancel", evento => { evento.preventDefault(); fechar(); });
        formulario.addEventListener("submit", evento => { evento.preventDefault(); if (!baixar.disabled) enviar(); });
        document.body.append(dialogo);
        dialogo.showModal();
        atualizar();
        baixar.focus();
        for (let n = 0; n < JUNTAS; n += 1) trabalhador();
    });
}
