// Trecho de uma mídia: máscara de tempo, validação e o controle com a fita e os dois tempos.
// As regras são as mesmas do servidor (schemas/downloads.py e services/motor/recorte.py):
// segundos inteiros, início antes do fim, fim dentro da duração informada.
import { criarFita, criarPontas } from "./fita.js";

export const DIGITOS_MAXIMOS = 6; // até 99:59:59

/**
 * Só os dígitos, sem zeros à esquerda: aceita colar "2:30" ou digitar 230.
 * Apagar volta a "0:00" e digitar sobre "0:00" continua da direita.
 */
export function digitosDeTempo(texto) {
    const todos = String(texto ?? "").replace(/[^0-9]/g, "");
    const significativos = todos.replace(/^0+/, "");
    return significativos === "" && todos !== "" ? "0" : significativos.slice(0, DIGITOS_MAXIMOS);
}

/** Máscara preenchida da direita: "5" → "0:05", "230" → "2:30", "13000" → "1:30:00". */
export function mascararTempo(digitos) {
    if (!digitos) return "";
    const d = digitos.padStart(3, "0");
    const segundos = d.slice(-2);
    const resto = d.slice(0, -2);
    if (resto.length <= 2) return `${resto.replace(/^0+/, "") || "0"}:${segundos}`;
    return `${resto.slice(0, -2).replace(/^0+/, "") || "0"}:${resto.slice(-2)}:${segundos}`;
}

export function relogio(segundos) {
    const total = Math.round(segundos);
    const h = Math.floor(total / 3600);
    const m = Math.floor(total / 60) % 60;
    const s = String(total % 60).padStart(2, "0");
    return h ? `${h}:${String(m).padStart(2, "0")}:${s}` : `${Math.floor(total / 60)}:${s}`;
}

/** Dígitos que reproduzem [segundos] na máscara (atalhos). */
export function digitosDe(segundos) {
    const h = Math.floor(segundos / 3600);
    const m = Math.floor(segundos / 60) % 60;
    const s = segundos % 60;
    if (h) return `${h}${String(m).padStart(2, "0")}${String(s).padStart(2, "0")}`;
    if (m) return `${m}${String(s).padStart(2, "0")}`;
    return String(s);
}

/** {segundos} ou {erro}; null quando vazio. */
export function lerTempo(digitos) {
    if (!digitos) return null;
    if (!/^[0-9]{1,6}$/.test(digitos)) return {erro: "Use só números, como 2:30."};
    const d = digitos.padStart(DIGITOS_MAXIMOS, "0");
    const h = Number(d.slice(0, 2)), m = Number(d.slice(2, 4)), s = Number(d.slice(4, 6));
    if (s > 59) return {erro: "Os segundos vão de 00 a 59."};
    if (m > 59) return {erro: h ? "Os minutos vão de 00 a 59." : "Os minutos vão de 00 a 59. Para 1 hora ou mais, use H:MM:SS."};
    return {segundos: h * 3600 + m * 60 + s};
}

/**
 * Avalia os dois campos contra a duração da consulta (segundos, pode ter fração).
 * Devolve {trecho, erroInicio, erroFim, inteiro}.
 */
export function avaliarTrecho(inicio, fim, duracao) {
    if (!(Number.isFinite(duracao) && duracao > 0)) {
        return {trecho: null, erroInicio: null, erroFim: "A origem não informou a duração; baixe a mídia inteira."};
    }
    const limite = Math.ceil(duracao);
    const total = relogio(limite);
    const a = lerTempo(inicio);
    const b = lerTempo(fim);
    let erroInicio = a === null ? "Informe o início." : a.erro ?? (a.segundos >= limite ? `Começa depois do fim da mídia (${total}).` : null);
    let erroFim = b === null ? "Informe o fim." : b.erro ?? (b.segundos > limite ? `Passa da duração da mídia (${total}).` : null);
    if (!erroInicio && !erroFim) {
        if (b.segundos <= a.segundos) erroFim = "O fim precisa ser depois do início.";
        else return {trecho: {inicio: a.segundos, fim: b.segundos}, erroInicio: null, erroFim: null,
            inteiro: a.segundos === 0 && b.segundos >= limite};
    }
    return {trecho: null, erroInicio, erroFim};
}

/** Segundos do arquivo: num trecho, só a parte baixada. */
export const segundosBaixados = tarefa => (tarefa.trecho_fim != null ? tarefa.trecho_fim - (tarefa.trecho_inicio ?? 0) : tarefa.duracao);

/** "trecho 2:30–9:00" para a fila e a biblioteca; vazio para a mídia inteira. */
export function rotuloTrecho(tarefa) {
    const {trecho_inicio: inicio, trecho_fim: fim} = tarefa ?? {};
    return Number.isSafeInteger(inicio) && Number.isSafeInteger(fim) ? `trecho ${relogio(inicio)}–${relogio(fim)}` : "";
}

/**
 * Controle "O que baixar": mídia inteira ou trecho, marcado nas pontas da fita ou digitado.
 * `obter()` devolve {valido, trecho}; trecho null é a mídia inteira. `aoPonta(segundos, ponta)`
 * acompanha a ponta que anda, e recebe null quando não há trecho.
 */
export function criarSeletorTrecho({aoMudar = () => {}, aoPonta = () => {}} = {}) {
    const $ = id => document.getElementById(id);
    const grupo = $("trecho");
    // Página sem o cartão de trecho: tudo vira mídia inteira.
    if (!grupo) return {apresentar() {}, mostrarQuadros() {}, estimar: () => null, obterModo: () => "inteiro", definirFormato() {}, limpar() {}, valido: () => true, obter: () => ({valido: true, trecho: null})};
    const campos = $("trecho-campos");
    const indisponivel = $("trecho-indisponivel");
    const inicio = $("trecho-inicio");
    const fim = $("trecho-fim");
    const erroInicio = $("trecho-inicio-erro");
    const erroFim = $("trecho-fim-erro");
    const resumo = $("trecho-resumo");
    const nota = $("trecho-nota");
    const modos = [...grupo.querySelectorAll('input[name="trecho-modo"]')];
    let duracao = null;
    let video = true;
    let tamanho = null;
    let tocados = {inicio: false, fim: false};
    const caixaFita = $("trecho-fita");
    const fita = criarFita(caixaFita);
    const pontas = criarPontas(caixaFita, {aoMover: ({inicio: de, fim: ate, ponta}) => {
        inicio.value = mascararTempo(digitosDe(de));
        fim.value = mascararTempo(digitosDe(ate));
        tocados = {inicio: true, fim: true};
        // As duas pontas de volta aos extremos: é a mídia inteira outra vez.
        const inteiro = de === 0 && ate >= Math.ceil(duracao);
        modos.forEach(m => { m.checked = m.value === (inteiro ? "inteiro" : "trecho"); });
        atualizar();
        aoPonta(inteiro ? null : ponta === "inicio" ? de : ate, ponta);
    }});

    const ativo = () => modos.find(m => m.checked)?.value === "trecho" && duracao !== null;

    function avaliacao() {
        return avaliarTrecho(digitosDeTempo(inicio.value), digitosDeTempo(fim.value), duracao ?? 0);
    }

    function mostrarErro(campo, elemento, mensagem, tocado) {
        const visivel = tocado ? mensagem : null;
        elemento.textContent = visivel ?? "";
        campo.setAttribute("aria-invalid", visivel ? "true" : "false");
    }

    function atualizar() {
        campos.hidden = !ativo();
        $("trecho-dica").hidden = ativo() || duracao === null;
        $("trecho-inteiro").textContent = video ? "Vídeo inteiro" : "Áudio inteiro";
        nota.hidden = !ativo();
        const a = avaliacao();
        if (!ativo()) pontas.definir(0, duracao ?? 0, duracao ?? 0);
        else if (a.trecho) pontas.definir(a.trecho.inicio, a.trecho.fim, duracao);
        mostrarErro(inicio, erroInicio, a.erroInicio, tocados.inicio);
        mostrarErro(fim, erroFim, a.erroFim, tocados.fim);
        if (a.trecho && !a.inteiro) {
            const parte = (a.trecho.fim - a.trecho.inicio) / duracao;
            const estimado = Number.isSafeInteger(tamanho) && tamanho > 0 ? ` · ≈ ${formatarMB(tamanho * parte)}` : "";
            resumo.textContent = `Trecho de ${relogio(a.trecho.fim - a.trecho.inicio)}, de ${relogio(a.trecho.inicio)} a ${relogio(a.trecho.fim)}${estimado}`;
        } else {
            resumo.textContent = a.inteiro ? "É a mídia inteira; ela será baixada sem recorte." : "";
        }
        nota.textContent = video ? "O vídeo é baixado inteiro e cortado. O início pode sair um pouco antes."
            : "O áudio é baixado inteiro e cortado no ponto marcado.";
        aoMudar();
    }

    function editar(campo, chave) {
        const digitos = digitosDeTempo(campo.value);
        campo.value = mascararTempo(digitos);
        tocados[chave] = true;
        atualizar();
    }

    /** O tempo digitado também mostra o quadro correspondente. */
    function mostrarPonta(chave) {
        const {trecho} = avaliacao();
        aoPonta(ativo() && trecho ? trecho[chave] : null, chave);
    }
    inicio.addEventListener("input", () => { editar(inicio, "inicio"); mostrarPonta("inicio"); });
    fim.addEventListener("input", () => { editar(fim, "fim"); mostrarPonta("fim"); });
    modos.forEach(m => m.addEventListener("change", () => { atualizar(); mostrarPonta("inicio"); if (ativo()) inicio.select(); }));

    return {
        /** Nova consulta: volta para a mídia inteira, com o fim na duração informada. */
        apresentar(segundos) {
            duracao = Number.isFinite(segundos) && segundos > 0 ? segundos : null;
            tocados = {inicio: false, fim: false};
            modos.forEach(m => { m.checked = m.value === "inteiro"; });
            const trecho = modos.find(m => m.value === "trecho");
            if (trecho) trecho.disabled = duracao === null;
            indisponivel.hidden = duracao !== null;
            inicio.value = "0:00";
            fim.value = duracao === null ? "" : mascararTempo(digitosDe(Math.ceil(duracao)));
            caixaFita.hidden = duracao === null;
            grupo.hidden = false;
            atualizar();
        },
        /** Formato e tamanho estimado da qualidade escolhida, para o resumo e a nota. */
        definirFormato(novoTipo, bytes) {
            video = novoTipo !== "mp3" && novoTipo !== "m4a";
            tamanho = bytes;
            atualizar();
        },
        /** Quadros da origem na fita; sem eles, ela é só a barra de tempo. */
        mostrarQuadros(fonte) { if (duracao !== null) fita.mostrar(fonte, duracao); },
        /** Bytes esperados do trecho; null sem trecho ou sem estimativa. */
        estimar() {
            const {trecho, inteiro} = ativo() ? avaliacao() : {};
            return trecho && !inteiro && tamanho > 0 ? Math.round(tamanho * (trecho.fim - trecho.inicio) / duracao) : null;
        },
        limpar() {
            grupo.hidden = true;
            duracao = null;
            fita.limpar();
        },
        obterModo: () => (ativo() ? "trecho" : "inteiro"),
        /** Sem efeitos na tela: só diz se o pedido atual pode ir para a fila. */
        valido: () => !ativo() || avaliacao().trecho !== null,
        obter() {
            if (!ativo()) return {valido: true, trecho: null};
            const a = avaliacao();
            if (!a.trecho) {
                tocados = {inicio: true, fim: true};
                atualizar();
                return {valido: false, trecho: null, erro: a.erroInicio ?? a.erroFim};
            }
            return {valido: true, trecho: a.inteiro ? null : a.trecho};
        },
    };
}

function formatarMB(bytes) {
    const mb = bytes / (1024 * 1024);
    return mb >= 1 ? `${mb.toLocaleString("pt-BR", {maximumFractionDigits: 1})} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`;
}
