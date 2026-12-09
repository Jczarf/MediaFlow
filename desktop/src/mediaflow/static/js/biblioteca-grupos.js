// Componentes da organização visual da biblioteca. Dados do catálogo entram como texto.
import { obterGruposBiblioteca, obterBiblioteca } from "./api.js";
import { formatarContagem } from "./formatacao.js";
import { criarMenu, icone } from "./menu.js";

function botao(texto, classe = "botao-secundario") {
    const elemento = document.createElement("button");
    elemento.type = "button";
    elemento.className = classe;
    elemento.textContent = texto;
    return elemento;
}

export function dialogoBiblioteca({id, titulo, texto, rotulo, perigo = false, controlar = null}) {
    return new Promise(resolver => {
        const dialogo = document.createElement("dialog");
        dialogo.className = "painel-dialogo confirmacao";
        const cabecalho = document.createElement("h2");
        cabecalho.id = id;
        cabecalho.dir = "auto";
        cabecalho.textContent = titulo;
        dialogo.setAttribute("aria-labelledby", id);
        dialogo.append(cabecalho);
        if (texto) {
            const descricao = document.createElement("p");
            descricao.textContent = texto;
            dialogo.append(descricao);
        }
        const formulario = document.createElement("form");
        const campos = document.createElement("div");
        const acoes = document.createElement("p");
        acoes.className = "acoes-linha";
        const voltar = botao("Voltar");
        const confirmar = botao(rotulo, perigo ? "botao botao-perigo" : "botao");
        confirmar.type = "submit";
        acoes.append(voltar, confirmar);
        const controle = controlar?.(campos, confirmar);
        formulario.append(campos, acoes);
        dialogo.append(formulario);
        const fechar = valor => { dialogo.close(); dialogo.remove(); resolver(valor); };
        voltar.addEventListener("click", () => fechar(null));
        formulario.addEventListener("submit", evento => {
            evento.preventDefault();
            if (confirmar.disabled || !formulario.reportValidity()) return;
            fechar(controle ? controle.valor() : true);
        });
        dialogo.addEventListener("cancel", evento => { evento.preventDefault(); fechar(null); });
        document.body.append(dialogo);
        dialogo.showModal();
        (controle?.foco || voltar).focus();
    });
}

export function campoNome(titulo = "") {
    return campos => {
        const rotulo = document.createElement("label");
        rotulo.className = "biblioteca-dialogo-campo";
        const nome = document.createElement("input");
        nome.className = "campo";
        nome.required = true;
        nome.maxLength = 120;
        nome.value = titulo;
        nome.dir = "auto";
        const validar = () => nome.setCustomValidity(nome.value.trim() ? "" : "Informe um nome para o grupo.");
        nome.addEventListener("input", validar);
        validar();
        rotulo.append("Nome do grupo", nome);
        campos.append(rotulo);
        return {foco: nome, valor: () => nome.value.trim() || null};
    };
}

export function escolherGrupo(origem) {
    return (campos, confirmar) => {
        const rotulo = document.createElement("label");
        rotulo.className = "biblioteca-dialogo-campo";
        const seletor = document.createElement("select");
        seletor.className = "campo";
        seletor.required = true;
        seletor.append(new Option("Escolha um grupo", ""));
        rotulo.append("Grupo de destino", seletor);
        const mais = botao("Carregar mais grupos", "botao-texto");
        const estado = document.createElement("p");
        estado.setAttribute("role", "status");
        campos.append(rotulo, mais, estado);
        confirmar.disabled = true;
        let pagina = 0;
        let recebidos = 0;
        const vistos = new Set();
        const carregar = async () => {
            mais.disabled = true;
            estado.textContent = "Carregando grupos…";
            try {
                const {itens, total} = await obterGruposBiblioteca({pagina});
                for (const g of itens) {
                    if (g.id === origem || vistos.has(g.id)) continue;
                    vistos.add(g.id);
                    seletor.append(new Option(`${g.titulo} · ${rotuloGrupo(g)}`, g.id));
                }
                pagina += 1;
                recebidos += itens.length;
                mais.hidden = recebidos >= total || itens.length === 0;
                estado.textContent = mais.hidden && !vistos.size ? "Nenhum grupo de destino disponível." : "";
            } catch (erro) {
                estado.textContent = erro.message;
            } finally {
                mais.disabled = false;
            }
        };
        seletor.addEventListener("change", () => { confirmar.disabled = !seletor.value; });
        mais.addEventListener("click", carregar);
        carregar();
        return {foco: seletor, valor: () => seletor.value};
    };
}

function rotuloGrupo(grupo) {
    const tipos = [];
    if (grupo.audios) tipos.push(`${formatarContagem(grupo.audios)} ${grupo.audios === 1 ? "áudio" : "áudios"}`);
    if (grupo.videos) tipos.push(`${formatarContagem(grupo.videos)} ${grupo.videos === 1 ? "vídeo" : "vídeos"}`);
    return [grupo.tipo === "playlist" ? "Playlist" : "Coleção", ...tipos].join(" · ");
}

export function menuGrupo(grupo, {abrir, tocar, renomear, desagrupar, excluir, adicionar}) {
    const menu = criarMenu({rotulo: `Ações de ${grupo.titulo}`, itens: [
        ...(abrir ? [{id: "abrir", rotulo: "Abrir grupo", aoEscolher: () => abrir(grupo)}] : []),
        {id: "tocar", rotulo: "Reproduzir áudios", icone: "tocar", aoEscolher: () => tocar(grupo)},
        {id: "renomear", rotulo: "Renomear grupo", aoEscolher: () => renomear(grupo)},
        {id: "adicionar", rotulo: "Adicionar arquivos", aoEscolher: () => adicionar(grupo)},
        {id: "desagrupar", rotulo: "Desagrupar arquivos", aoEscolher: () => desagrupar(grupo)},
        {id: "excluir", rotulo: "Excluir grupo e arquivos", icone: "lixeira", perigo: true, aoEscolher: () => excluir(grupo)},
    ]});
    menu.mostrar("tocar", grupo.audios > 0);
    return menu;
}

export function criarCartaoGrupo(grupo, acoes) {
    const li = document.createElement("li");
    li.className = "lista-item biblioteca-grupo";
    li.dataset.grupo = grupo.id;
    const nome = document.createElement("strong");
    nome.dir = "auto";
    const abrir = botao("", "biblioteca-grupo-abrir");
    abrir.dataset.acao = "abrir-grupo";
    const detalhe = document.createElement("span");
    detalhe.className = "texto-auxiliar";
    const menu = menuGrupo(grupo, acoes);
    abrir.addEventListener("click", () => acoes.abrir(grupo));
    const simbolo = document.createElement("span");
    simbolo.className = "biblioteca-grupo-icone";
    const texto = document.createElement("span");
    texto.className = "biblioteca-grupo-texto";
    texto.append(nome, detalhe);
    abrir.append(simbolo, texto, icone("seta"));
    const tocar = botao("", "botao-secundario botao-compacto biblioteca-grupo-tocar");
    tocar.append(icone("tocar"), "Reproduzir áudios");
    tocar.addEventListener("click", () => acoes.tocar(grupo));
    li.append(abrir, tocar, menu.botao);
    return {
        li, menu,
        atualizar(novo) {
            Object.assign(grupo, novo);
            nome.textContent = novo.titulo;
            detalhe.textContent = rotuloGrupo(novo);
            const tipo = novo.audios && novo.videos ? "pasta" : novo.audios ? "musica" : "filme";
            if (simbolo.dataset.tipo !== tipo) {
                simbolo.dataset.tipo = tipo;
                simbolo.replaceChildren(icone(tipo));
            }
            tocar.hidden = !novo.audios;
            menu.mostrar("tocar", novo.audios > 0);
            menu.botao.setAttribute("aria-label", `Ações de ${novo.titulo}`);
        },
    };
}


export function escolherArquivos(grupo) {
    return (campos, confirmar) => {
        const busca = document.createElement("input");
        busca.className = "campo";
        busca.placeholder = "Buscar arquivos";
        busca.maxLength = 200;
        busca.setAttribute("aria-label", "Buscar arquivos");
        const lista = document.createElement("div");
        lista.className = "biblioteca-escolher-arquivos";
        const mais = botao("Carregar mais", "botao-texto");
        const estado = document.createElement("p");
        estado.setAttribute("role", "status");
        campos.append(busca, lista, mais, estado);
        let pagina = 0;
        let sequencia = 0;
        let espera;
        const selecionados = new Set();
        const atualizar = () => {
            estado.textContent = `${selecionados.size} selecionados`;
            confirmar.disabled = !selecionados.size;
        };
        const carregar = async (reiniciar = false) => {
            const atual = ++sequencia;
            if (reiniciar) { pagina = 0; lista.replaceChildren(); }
            mais.disabled = true;
            try {
                const r = await obterBiblioteca({busca: busca.value.trim(), pagina, limite: 30, foraGrupo: grupo});
                if (atual !== sequencia) return;
                for (const tarefa of r.itens) {
                    const rotulo = document.createElement("label");
                    const caixa = document.createElement("input");
                    caixa.type = "checkbox";
                    caixa.checked = selecionados.has(tarefa.id);
                    const texto = document.createElement("span");
                    texto.textContent = tarefa.titulo || tarefa.nome_arquivo || "Arquivo";
                    caixa.addEventListener("change", () => {
                        if (caixa.checked && selecionados.size < 1000) selecionados.add(tarefa.id);
                        else { selecionados.delete(tarefa.id); caixa.checked = false; }
                        atualizar();
                    });
                    rotulo.append(caixa, texto);
                    lista.append(rotulo);
                }
                pagina += 1;
                mais.hidden = pagina >= r.paginas;
                atualizar();
            } catch (erro) {
                if (atual === sequencia) estado.textContent = erro.message;
            } finally {
                if (atual === sequencia) mais.disabled = false;
            }
        };
        busca.addEventListener("input", () => {
            ++sequencia;
            lista.replaceChildren();
            mais.disabled = true;
            estado.textContent = "Buscando arquivos…";
            clearTimeout(espera);
            espera = setTimeout(() => carregar(true), 200);
        });
        mais.addEventListener("click", () => carregar());
        atualizar();
        carregar();
        return {foco: busca, valor: () => [...selecionados]};
    };
}
