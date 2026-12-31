import { obterInfo, obterRelatorio } from "./api.js";


export function inicializarInfo() {
    const botao = document.getElementById("consultar-info");
    const resultado = document.getElementById("resultado-api");

    async function consultarInfo() {
        botao.disabled = true;
        resultado.textContent = "Consultando API…";

        try {
            const dados = await obterInfo();

            resultado.textContent =
                `${dados.nome} | Versão: ${dados.versao} | Ambiente: ${dados.ambiente}`;

        } catch (erro) {
            resultado.textContent =
                `Falha ao consultar a API: ${erro.message}`;

        } finally {
            botao.disabled = false;
        }
    }

    botao.addEventListener("click", consultarInfo);

    // Relatório de problema: baixado como arquivo de texto para anexar a uma mensagem ao suporte.
    const gerar = document.getElementById("gerar-relatorio");
    const estado = document.getElementById("relatorio-estado");
    if (!gerar || !estado) return;
    gerar.addEventListener("click", async () => {
        gerar.disabled = true;
        estado.textContent = "Gerando o relatório…";
        try {
            const texto = await obterRelatorio();
            const data = new Date().toISOString().slice(0, 10);
            const url = URL.createObjectURL(new Blob([texto], {type: "text/plain;charset=utf-8"}));
            const a = document.createElement("a");
            a.href = url; a.download = `MediaFlow-relatorio-${data}.txt`; a.hidden = true;
            document.body.append(a);
            a.click();
            a.remove();
            setTimeout(() => URL.revokeObjectURL(url), 10_000);
            estado.textContent = "Relatório salvo na pasta de downloads do navegador. Leia e anexe a um relato no GitHub.";
        } catch (erro) {
            estado.textContent = `Não foi possível gerar o relatório: ${erro.message}. No terminal: mediaflow --relatorio`;
        } finally {
            gerar.disabled = false;
            // A resposta fica no fim da Ajuda, em geral abaixo do que aparece na tela.
            estado.scrollIntoView({block: "nearest"});
        }
    });
}
