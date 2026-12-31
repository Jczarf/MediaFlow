// Detalhes da mídia escolhida na biblioteca: capa, faixa de quadros ou de som, dados e ações.
import { urlReproducao } from "./api.js";
import { criarCenas, criarFonteDoArquivo } from "./fita.js";
import { descreverFormatoId, ehAudio, formatarBytes, formatarDiaHora, formatarRelativo, formatarRelogio, nomeDaMidia } from "./formatacao.js";
import { criarMenu } from "./menu.js";
import { capaGuardada, miniaturaSegura } from "./miniatura.js";
import { surgir } from "./movimento.js";
import { desenharOnda, limparOnda } from "./onda.js";
import { criarIconeOrigem, NOMES_ORIGEM } from "./origens.js";
import { ondeParou } from "./retomada.js";
import { criarSeguintes } from "./seguintes.js";
import { proporcaoDaCapa } from "./tarja.js";
import { rotuloTrecho, segundosBaixados as segundos } from "./trecho.js";

/** Nome grande e, embaixo, de quem é. */
export function preencherNome(titulo, autoria, tarefa) {
    const {principal, secundario, completo} = nomeDaMidia(tarefa);
    titulo.textContent = principal;
    titulo.title = completo;
    // Sem autor no nome, a linha diz ao menos de onde veio.
    autoria.replaceChildren(...[tarefa.origem ? criarIconeOrigem(tarefa.origem) : null, secundario || NOMES_ORIGEM[tarefa.origem]].filter(Boolean));
}

/** A ficha no pé da mesa: `[rótulo, valor, dica]`, sem os valores que faltam. */
export function preencherFicha(lista, dados) {
    lista.replaceChildren(...dados.filter(([, valor]) => valor).map(([rotulo, valor, dica = ""]) => {
        const celula = document.createElement("div");
        const nome = document.createElement("dt");
        nome.textContent = rotulo;
        const dado = document.createElement("dd");
        dado.textContent = valor;
        dado.dir = "auto";
        celula.title = dica || valor;
        celula.append(nome, dado);
        return celula;
    }));
}

/** Os dados do arquivo. */
function preencherDados(lista, tarefa) {
    preencherFicha(lista, [
        ["Formato", descreverFormatoId(tarefa.formato_id, tarefa.formato_efetivo).replace(/ \(.*?\)/, "").replace(" · ", ", ")],
        ["Tamanho", tarefa.tamanho_bytes ? formatarBytes(tarefa.tamanho_bytes) : ""],
        ["Trecho", rotuloTrecho(tarefa)],
        ["Baixado", formatarRelativo(tarefa.finalizado_em), [formatarDiaHora(tarefa.finalizado_em), tarefa.grupo_titulo && `da playlist ${tarefa.grupo_titulo}`].filter(Boolean).join(", ")],
    ]);
}

/** `depoisDe(tarefa)`: as músicas que tocam depois dela. */
export function criarDetalhes({tocar, abrirPasta, excluir, agrupar, editar, aoFechar, aoMudar, depoisDe}) {
    const $ = id => document.getElementById(id);
    const painel = $("detalhes");
    const imagem = $("detalhes-imagem");
    const caixaFita = $("detalhes-fita");
    const onda = caixaFita.querySelector(".onda");
    const ponteiro = caixaFita.querySelector(".fita-ponteiro");
    const listarSeguintes = criarSeguintes($("detalhes-seguir"));
    const cenas = criarCenas($("detalhes-cenas"), {
        abrir: video => criarFonteDoArquivo(urlReproducao(video.id)), aoEscolher: (_, instante) => tocar(atual, {instante}),
    });
    const retomada = $("detalhes-retomada");
    let atual = null;
    // Mídia cuja faixa já foi desenhada.
    let faixaDe = null;

    imagem.addEventListener("load", () => { imagem.hidden = false; });
    imagem.addEventListener("error", () => { imagem.hidden = true; });

    const disponivel = tarefa => tarefa.arquivo_url === `/api/downloads/${tarefa.id}/arquivo`;

    function preencher(tarefa) {
        const nome = nomeDaMidia(tarefa).completo;
        const audio = ehAudio(tarefa.formato_id);
        const acessivel = disponivel(tarefa);
        painel.dataset.tipo = audio ? "audio" : "video";
        preencherNome($("detalhes-titulo"), $("detalhes-autoria"), tarefa);
        $("detalhes-simbolo").setAttribute("href", audio ? "#i-musica" : "#i-filme");
        const ponto = acessivel ? ondeParou(tarefa.id) : null;
        $("detalhes-tempo").textContent = audio ? "" : formatarRelogio(segundos(tarefa)) ?? "";
        retomada.hidden = !ponto;
        if (ponto) {
            retomada.style.setProperty("--tocado", `${ponto.parte * 100}%`);
            const [parou, faltam] = retomada.querySelectorAll("strong");
            parou.textContent = formatarRelogio(ponto.segundos);
            faltam.textContent = formatarRelogio(ponto.segundos / ponto.parte - ponto.segundos);
        }
        $("detalhes-resumo").textContent = acessivel ? "" : "Arquivo indisponível. Se você moveu a pasta, procure em Configurações.";
        const tocarBotao = $("detalhes-tocar");
        tocarBotao.disabled = !acessivel;
        tocarBotao.setAttribute("aria-label", acessivel ? `${ponto ? "Continuar" : "Reproduzir"} ${nome}` : `${nome}: arquivo indisponível`);
        $("detalhes-linha").hidden = !audio || !acessivel || !segundos(tarefa);
        $("detalhes-cenas").hidden = audio || !acessivel || !segundos(tarefa);
        listarSeguintes("A seguir", acessivel ? depoisDe(tarefa) : [], faixa => tocar(faixa));
        $("detalhes-duracao").textContent = formatarRelogio(segundos(tarefa)) ?? "";
        preencherDados($("detalhes-dados"), tarefa);
        const origem = miniaturaSegura(tarefa.url);
        $("detalhes-origem").hidden = !origem;
        if (origem) $("detalhes-origem").href = origem;
    }

    /** Lê o arquivo só quando a faixa está à vista: com o player na mesa, quem mostra os quadros é ele. */
    function desenharFaixa() {
        const audio = atual && ehAudio(atual.formato_id);
        if (!atual || faixaDe === atual.id || !(audio ? caixaFita : $("detalhes-cenas")).checkVisibility?.()) return;
        faixaDe = atual.id;
        if (audio) { cenas.limpar(); desenharOnda(onda, atual.id); }
        else { limparOnda(onda); cenas.mostrar([{id: atual.id, segundos: segundos(atual)}]); }
    }
    document.addEventListener("player", () => {
        requestAnimationFrame(desenharFaixa);
        // O ponto em que a mídia parou muda ao fechar o player.
        if (atual) preencher(atual);
    });

    function soltarFaixa() {
        faixaDe = null;
        cenas.limpar();
        limparOnda(onda);
    }

    const instanteEm = evento => {
        const r = caixaFita.getBoundingClientRect();
        return Math.max(0, Math.min(1, (evento.clientX - r.left) / r.width));
    };
    caixaFita.addEventListener("pointermove", evento => {
        const parte = instanteEm(evento);
        ponteiro.hidden = false;
        ponteiro.style.left = `${parte * 100}%`;
        ponteiro.dataset.tempo = formatarRelogio(parte * segundos(atual)) ?? "";
    });
    caixaFita.addEventListener("pointerleave", () => { ponteiro.hidden = true; });
    caixaFita.addEventListener("click", evento => tocar(atual, {instante: instanteEm(evento) * segundos(atual)}));

    function esconder() {
        if (!atual) return;
        atual = null;
        painel.hidden = true;
        soltarFaixa();
        aoMudar(null);
    }

    $("detalhes-tocar").addEventListener("click", () => tocar(atual));
    retomada.querySelector("button").addEventListener("click", () => tocar(atual, {instante: 0}));
    $("detalhes-pasta").addEventListener("click", abrirPasta);
    $("detalhes-editar").addEventListener("click", () => editar(atual.id));
    $("detalhes-excluir").addEventListener("click", () => excluir([atual.id]));
    $("detalhes-fechar").addEventListener("click", aoFechar);
    const menu = criarMenu({rotulo: "Pôr em coleção", itens: [
        {id: "criar", rotulo: "Criar coleção", icone: "mais", aoEscolher: () => agrupar(true, [atual.id])},
        {id: "mover", rotulo: "Escolher uma coleção", icone: "colecao", aoEscolher: () => agrupar(false, [atual.id])},
    ]});
    menu.botao.className = "botao-icone";
    menu.botao.title = "Pôr em coleção";
    menu.botao.replaceChildren(...$("detalhes-colecao").childNodes);
    menu.botao.id = "detalhes-colecao";
    $("detalhes-colecao").replaceWith(menu.botao);

    return {
        atual: () => atual,
        mostrar(tarefa) {
            const outra = atual?.id !== tarefa.id;
            if (outra) {
                imagem.src = capaGuardada(tarefa.id);
                // Já vista na biblioteca, ela está pronta agora: não some para voltar em seguida.
                imagem.hidden = !(imagem.complete && imagem.naturalWidth);
                // Capa já vista na biblioteca: a moldura toma a proporção dela antes de a imagem pousar.
                imagem.closest(".moldura").style.setProperty("--proporcao", proporcaoDaCapa(imagem.src).toFixed(4));
                soltarFaixa();
            }
            atual = tarefa;
            preencher(tarefa);
            painel.hidden = false;
            aoMudar(tarefa.id);
            if (outra) {
                surgir([$("detalhes-titulo"), $("detalhes-autoria"), $("detalhes-cenas"), $("detalhes-linha"), $("detalhes-seguir")]);
                requestAnimationFrame(desenharFaixa);
            }
        },
        esconder,
    };
}
