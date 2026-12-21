// Backup da biblioteca: exportar o arquivo e restaurar por mescla (prévia, confirmação e resultado).
// O backup guarda registros e organização; os arquivos de vídeo e áudio nunca vão nele.
import { baixarBackup, previaBackup, restaurarBackup } from "./api.js";
import { formatarContagem } from "./formatacao.js";
import { mostrarErro, mostrarMensagem } from "./mensagens.js";

// O mesmo limite do servidor.
const LIMITE_BYTES = 32 * 1024 * 1024;

function elemento(tag, classe, texto) {
    const novo = document.createElement(tag);
    if (classe) novo.className = classe;
    if (texto !== undefined) novo.textContent = texto;
    return novo;
}

function botao(rotulo, classe = "botao-secundario") {
    const b = elemento("button", classe, rotulo);
    b.type = "button";
    return b;
}

function registros(n) {
    return n === 1 ? "1 registro" : `${formatarContagem(n)} registros`;
}

function dataDoBackup(iso) {
    const data = new Date(iso);
    return Number.isNaN(data.getTime()) ? iso : data.toLocaleString("pt-BR", {dateStyle: "short", timeStyle: "short"});
}

function abrirDialogo(texto, nomeArquivo, aoConcluir) {
    return new Promise(resolver => {
        const dialogo = elemento("dialog", "painel-dialogo recuperacao restauracao");
        dialogo.setAttribute("aria-labelledby", "restauracao-titulo");
        const titulo = elemento("h2", "", "Restaurar backup");
        titulo.id = "restauracao-titulo";
        const status = elemento("p", "", "Conferindo o backup…");
        status.setAttribute("role", "status");
        const corpo = elemento("div", "recuperacao-corpo");
        const acoes = elemento("p", "acoes-linha");
        const voltar = botao("Voltar");
        const confirmar = botao("Restaurar", "botao");
        confirmar.hidden = true;
        acoes.append(voltar, confirmar);
        // Fora da área que rola: a política fica à vista antes de confirmar.
        const politica = elemento("p", "texto-auxiliar",
            "Só acrescenta o que falta: nada da biblioteca atual é alterado ou apagado. O backup não inclui os arquivos de vídeo e áudio; nenhum arquivo é copiado ou apagado.");
        politica.hidden = true;
        dialogo.append(titulo, status, corpo, politica, acoes);
        const fechar = () => { dialogo.close(); dialogo.remove(); resolver(); };
        voltar.addEventListener("click", fechar);
        dialogo.addEventListener("cancel", evento => { evento.preventDefault(); if (confirmar.ariaBusy !== "true") fechar(); });
        document.body.append(dialogo);
        dialogo.showModal();
        voltar.focus();

        let previa = null;
        previaBackup(texto).then(dados => {
            if (!dialogo.isConnected) return;
            previa = dados;
            const arquivo = elemento("code", "", nomeArquivo);
            arquivo.translate = false;
            status.replaceChildren(dados.novos
                ? `${registros(dados.novos)} podem voltar à biblioteca a partir de `
                : "Nada a acrescentar a partir de ", arquivo, ".");
            const lista = elemento("dl", "confirmacao-lista");
            const linhas = [
                ["Backup de", dataDoBackup(dados.exportado_em)],
                ["No backup", formatarContagem(dados.registros)],
                ["A acrescentar", formatarContagem(dados.novos)],
                ["Já na biblioteca", dados.divergentes
                    ? `${formatarContagem(dados.existentes)} (${formatarContagem(dados.divergentes)} com diferenças; fica a versão atual)`
                    : formatarContagem(dados.existentes)],
                ["Em conflito", formatarContagem(dados.conflitos)],
                ["Playlists e coleções novas", formatarContagem(dados.playlists_novas + dados.grupos_novos)],
            ];
            if (dados.novos) linhas.push(["Arquivos encontrados", `${formatarContagem(dados.disponiveis)} de ${formatarContagem(dados.novos)}`]);
            for (const [termo, valor] of linhas) lista.append(elemento("dt", "", termo), elemento("dd", "", valor));
            corpo.replaceChildren(lista);
            if (dados.itens_conflito.length) {
                const secao = elemento("details", "recuperacao-grupo");
                const itens = elemento("ul", "recuperacao-lista");
                for (const item of dados.itens_conflito) {
                    const li = elemento("li");
                    const nome = elemento("strong", "", item.titulo || "Sem título");
                    nome.dir = "auto";
                    li.append(nome, elemento("span", "texto-auxiliar", item.motivo));
                    itens.append(li);
                }
                secao.append(elemento("summary", "", `Em conflito · ${formatarContagem(dados.conflitos)}`), itens);
                corpo.append(secao);
            }
            politica.hidden = false;
            if (dados.indisponiveis) corpo.append(elemento("p", "texto-auxiliar",
                `${registros(dados.indisponiveis)} ficarão indisponíveis até os arquivos estarem na pasta de downloads. Depois, use “Procurar arquivos movidos”.`));
            if (dados.fila_ativa) {
                corpo.append(elemento("p", "texto-auxiliar", "Há downloads na fila. Aguarde terminarem ou cancele-os para restaurar."));
                return;
            }
            if (!dados.novos) return;
            confirmar.hidden = false;
            confirmar.textContent = `Restaurar ${registros(dados.novos)}`;
            confirmar.focus();
        }).catch(erro => {
            if (dialogo.isConnected) status.textContent = `Não foi possível ler o backup: ${erro.message}`;
        });

        confirmar.addEventListener("click", async () => {
            if (!previa || confirmar.ariaBusy === "true") return;
            confirmar.ariaBusy = "true";
            confirmar.disabled = voltar.disabled = true;
            try {
                const r = await restaurarBackup(texto, previa.assinatura);
                const partes = [`${formatarContagem(r.disponiveis)} com o arquivo encontrado`];
                if (r.indisponiveis) partes.push(`${formatarContagem(r.indisponiveis)} indisponíveis`);
                mostrarMensagem({
                    tipo: r.indisponiveis || r.conflitos ? "aviso" : "ok",
                    titulo: `${registros(r.inseridos)} ${r.inseridos === 1 ? "restaurado" : "restaurados"}`,
                    texto: `${partes.join(", ")}.${r.conflitos ? ` ${formatarContagem(r.conflitos)} em conflito ficaram de fora.` : ""}`
                        + (r.copia_anterior ? ` A lista anterior foi guardada como ${r.copia_anterior}.` : ""),
                });
                aoConcluir();
                fechar();
            } catch (erro) {
                mostrarErro("Não foi possível restaurar o backup", erro);
                confirmar.ariaBusy = "false";
                confirmar.disabled = voltar.disabled = false;
            }
        });
    });
}

export function inicializarBackup({aoConcluir = () => {}} = {}) {
    const $ = id => document.getElementById(id);
    const exportar = $("exportar-backup");
    const restaurar = $("restaurar-backup");
    const seletor = $("arquivo-backup");
    const status = $("backup-status");

    exportar.addEventListener("click", async () => {
        exportar.disabled = true;
        status.textContent = "Preparando o backup…";
        try {
            const {blob, registros: total} = await baixarBackup();
            const url = URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = `MediaFlow-biblioteca-${new Date().toISOString().slice(0, 10)}.json`;
            a.hidden = true;
            document.body.append(a);
            a.click();
            a.remove();
            setTimeout(() => URL.revokeObjectURL(url), 10_000);
            status.textContent = `Backup com ${registros(total)} salvo na pasta de downloads do navegador. Ele não inclui os arquivos de mídia.`;
        } catch (erro) {
            status.textContent = `Não foi possível exportar: ${erro.message}`;
        } finally {
            exportar.disabled = false;
        }
    });

    let aberto = false;
    restaurar.addEventListener("click", () => { if (!aberto) seletor.click(); });
    seletor.addEventListener("change", async () => {
        const arquivo = seletor.files?.[0];
        seletor.value = "";
        if (!arquivo || aberto) return;
        if (arquivo.size > LIMITE_BYTES) {
            status.textContent = "O arquivo é grande demais para um backup da biblioteca.";
            return;
        }
        aberto = true;
        status.textContent = "";
        try {
            await abrirDialogo(await arquivo.text(), arquivo.name, aoConcluir);
        } catch (erro) {
            status.textContent = `Não foi possível ler o arquivo: ${erro.message}`;
        } finally {
            aberto = false;
            restaurar.focus({preventScroll: true});
        }
    });
}
