import { abrirDestino, enviar, obterBiblioteca, requisitar } from "./api.js";

const $ = id => document.getElementById(id);
const CONCLUIDO = "mediaflow.sobre-concluido";

function sobreConcluido() {
    try { return sessionStorage.getItem(CONCLUIDO) === "sim"; } catch { return false; }
}

function memorizarSobre() {
    try { sessionStorage.setItem(CONCLUIDO, "sim"); } catch { /* A preferência persistente vem do perfil local. */ }
}

function exibirTexto(texto) {
    $("texto-termos").replaceChildren(...texto.split("\n\n").map(bloco => {
        const titulo = /^(#{2,3}) /.exec(bloco);
        const elemento = document.createElement(titulo ? `h${titulo[1].length + 1}` : "p");
        elemento.textContent = titulo ? bloco.slice(titulo[0].length) : bloco;
        return elemento;
    }));
}

function prepararRecuperacao() {
    let pagina = 0;
    let carregando = false;
    async function carregar() {
        if (carregando) return;
        carregando = true;
        $("status-recuperacao").textContent = "Carregando arquivos…";
        try {
            const dados = await obterBiblioteca({pagina});
            for (const item of dados.itens) {
                const li = document.createElement("li");
                if (item.arquivo_url) {
                    const link = document.createElement("a");
                    link.href = `/api/downloads/${encodeURIComponent(item.id)}/arquivo`;
                    link.textContent = item.titulo;
                    li.append(link);
                } else {
                    li.textContent = `${item.titulo} (indisponível)`;
                }
                $("lista-recuperacao").append(li);
            }
            $("status-recuperacao").textContent = dados.total ? "" : "Nenhum arquivo disponível na biblioteca.";
            $("mais-recuperacao").hidden = ++pagina >= dados.paginas;
        } catch (erro) {
            $("status-recuperacao").textContent = erro.message;
        } finally {
            carregando = false;
        }
    }
    $("recuperar-arquivos").addEventListener("click", () => {
        $("recuperacao").hidden = false;
        if (pagina === 0) carregar();
    });
    $("mais-recuperacao").addEventListener("click", carregar);
    $("abrir-pasta-recuperacao").addEventListener("click", async () => {
        try { await abrirDestino(); }
        catch (erro) { $("status-recuperacao").textContent = erro.message; }
    });
}

export async function inicializarApresentacao(iniciarInterface) {
    const termos = $("termos");
    const sobre = $("sobre");
    const confirmar = $("confirmar-termos");
    const aceitar = $("aceitar-termos");
    let gravando = false;
    let iniciada = false;
    let automatico = false;
    const [documento, dados] = await Promise.all([requisitar("/api/termos"), requisitar("/api/sobre")]);

    exibirTexto(documento.texto);
    $("versao-termos").textContent = `Versão ${documento.versao}`;
    $("versao-sobre").textContent = `Versão ${dados.versao}`;
    for (const [id, url] of [
        ["desenvolvedor-oficial", dados.desenvolvedor], ["repositorio-oficial", dados.repositorio],
        ["guia-oficial", dados.repositorio && `${dados.repositorio}/blob/main/docs/README.md`],
        ["relatar-problema", dados.repositorio && `${dados.repositorio}/issues`], ["apoio-oficial", dados.apoio],
    ]) {
        if (url) {
            $(id).href = url;
            $(id).hidden = false;
        }
    }

    function prosseguir() {
        if (iniciada) return;
        iniciada = true;
        $("interface-mediaflow").hidden = false;
        $("interface-mediaflow").inert = false;
        $("acesso-local").hidden = true;
        iniciarInterface();
    }
    function abrirSobre(inicial = false) {
        automatico = inicial;
        $("opcao-ocultar-sobre").hidden = !automatico;
        $("reativar-sobre").hidden = automatico || !dados.ocultar;
        $("ocultar-sobre").checked = false;
        $("erro-sobre").textContent = "";
        sobre.showModal();
        sobre.scrollTop = 0;
    }
    function aposAceite() {
        if (dados.ocultar || sobreConcluido()) prosseguir();
        else {
            $("acesso-local").hidden = true;
            abrirSobre(true);
        }
    }
    function fecharSobre() {
        sobre.close();
        if (automatico) {
            memorizarSobre();
            prosseguir();
        }
    }
    function abrirTermos(leitura) {
        $("decisao-termos").hidden = leitura;
        $("introducao-termos").hidden = leitura;
        $("fechar-termos").hidden = !leitura;
        $("erro-termos").textContent = "";
        confirmar.checked = false;
        aceitar.disabled = true;
        if (!leitura) $("acesso-local").hidden = true;
        termos.showModal();
        termos.scrollTop = 0;
    }
    function recusar() {
        if (gravando) return;
        termos.close();
        $("acesso-local").hidden = false;
        $("estado-acesso").textContent = "Consultas e downloads estão bloqueados. Feche o MediaFlow ou reveja os termos. Seus arquivos existentes continuam disponíveis.";
        $("reabrir-termos").hidden = false;
        $("recuperar-arquivos").hidden = false;
        $("reabrir-termos").focus();
    }
    function voltarAoSobre() {
        termos.close();
        sobre.showModal();
        $("ler-termos").focus();
    }

    prepararRecuperacao();
    confirmar.addEventListener("change", () => { aceitar.disabled = !confirmar.checked; });
    aceitar.addEventListener("click", async () => {
        if (gravando || !confirmar.checked) return;
        gravando = true;
        confirmar.disabled = aceitar.disabled = $("recusar-termos").disabled = true;
        $("erro-termos").textContent = "";
        try {
            await enviar("/api/termos", {versao: documento.versao, sha256: documento.sha256, confirmado: true});
            termos.close();
            aposAceite();
        } catch (erro) { $("erro-termos").textContent = erro.message; }
        finally {
            gravando = false;
            confirmar.disabled = $("recusar-termos").disabled = false;
            aceitar.disabled = !confirmar.checked;
        }
    });
    $("recusar-termos").addEventListener("click", recusar);
    $("reabrir-termos").addEventListener("click", () => abrirTermos(false));
    $("fechar-termos").addEventListener("click", voltarAoSobre);
    termos.addEventListener("cancel", evento => {
        evento.preventDefault();
        if ($("decisao-termos").hidden) voltarAoSobre();
        else recusar();
    });
    $("abrir-sobre").addEventListener("click", () => {
        const ajuda = $("ajuda");
        if (ajuda.matches(":popover-open")) ajuda.hidePopover();
        abrirSobre();
    });
    $("ler-termos").addEventListener("click", () => {
        sobre.close();
        abrirTermos(true);
    });
    $("continuar-sobre").addEventListener("click", async () => {
        if (gravando) return;
        if (automatico && $("ocultar-sobre").checked) {
            gravando = true;
            $("continuar-sobre").disabled = true;
            try {
                await enviar("/api/sobre", {ocultar: true});
                dados.ocultar = true;
            } catch (erro) {
                $("erro-sobre").textContent = erro.message;
                return;
            } finally {
                gravando = false;
                $("continuar-sobre").disabled = false;
            }
        }
        fecharSobre();
    });
    $("reativar-sobre").addEventListener("click", async () => {
        if (gravando) return;
        gravando = true;
        try {
            await enviar("/api/sobre", {ocultar: false});
            dados.ocultar = false;
            $("reativar-sobre").hidden = true;
            $("continuar-sobre").focus();
        } catch (erro) { $("erro-sobre").textContent = erro.message; }
        finally { gravando = false; }
    });
    sobre.addEventListener("cancel", evento => {
        evento.preventDefault();
        if (!gravando) fecharSobre();
    });

    if (documento.aceito) aposAceite();
    else abrirTermos(false);
}
