// Componentes da organização visual da biblioteca. Dados do catálogo entram como texto.
import { obterGruposBiblioteca } from "./api.js";
import { formatarBytes, formatarContagem, formatarDuracaoTotal, nomeDaMidia } from "./formatacao.js";
import { sugerir } from "./lista.js";
import { criarMenu, icone } from "./menu.js";
import { capaGuardada } from "./miniatura.js";
import { acompanharTom } from "./tom.js";

function botao(texto, classe = "botao-secundario") {
    const elemento = document.createElement("button");
    elemento.type = "button";
    elemento.className = classe;
    elemento.textContent = texto;
    return elemento;
}

/** O que está em jogo numa confirmação: capa, nome e tamanho; com mais de um, as primeiras capas. */
export function resumirArquivos(tarefas) {
    const caixa = document.createElement("div");
    caixa.className = "arquivos-resumo";
    const capas = document.createElement("span");
    capas.className = "arquivos-capas";
    capas.append(...tarefas.slice(0, 3).map(tarefa => {
        const moldura = document.createElement("span");
        moldura.className = "capa-pequena";
        const img = document.createElement("img");
        img.alt = "";
        img.src = capaGuardada(tarefa.id);
        img.addEventListener("error", () => { img.style.visibility = "hidden"; });
        moldura.append(img);
        return moldura;
    }));
    const nomes = tarefas.map(t => nomeDaMidia(t).principal);
    const texto = document.createElement("span");
    const nome = document.createElement("strong");
    nome.dir = "auto";
    nome.textContent = nomes.length > 2 ? `${nomes.slice(0, 2).join(", ")} e mais ${formatarContagem(nomes.length - 2)}` : nomes.join(" e ");
    const tamanho = document.createElement("small");
    const bytes = tarefas.reduce((soma, t) => soma + (t.tamanho_bytes ?? 0), 0);
    tamanho.textContent = bytes ? formatarBytes(bytes) : "";
    texto.append(nome, tamanho);
    caixa.append(capas, texto);
    return caixa;
}

/** `resumo`: um elemento entre o título e o texto. `classe`: para o diálogo que pede outra medida. */
export function dialogoBiblioteca({id, titulo, texto, rotulo, perigo = false, controlar = null, resumo = null, classe = ""}) {
    return new Promise(resolver => {
        const dialogo = document.createElement("dialog");
        dialogo.className = `painel-dialogo confirmacao ${classe}`.trim();
        const cabecalho = document.createElement("h2");
        cabecalho.id = id;
        cabecalho.dir = "auto";
        cabecalho.textContent = titulo;
        dialogo.setAttribute("aria-labelledby", id);
        dialogo.append(cabecalho);
        if (resumo) dialogo.append(resumo);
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
        const validar = () => nome.setCustomValidity(nome.value.trim() ? "" : "Informe um nome para a coleção.");
        nome.addEventListener("input", validar);
        validar();
        rotulo.append("Nome da coleção", nome);
        campos.append(rotulo);
        return {foco: nome, valor: () => nome.value.trim() || null};
    };
}

function campoTexto(rotulo, valor, sugestoes = []) {
    const caixa = document.createElement("label");
    caixa.className = "biblioteca-dialogo-campo";
    const campo = document.createElement("input");
    campo.className = "campo";
    campo.maxLength = 512;
    campo.value = valor;
    campo.dir = "auto";
    campo.autocomplete = "off";
    caixa.append(rotulo, campo);
    if (sugestoes.length) {
        sugerir(campo, sugestoes);
    }
    return {caixa, campo};
}

const obrigatorio = (campo, mensagem) => {
    const validar = () => campo.setCustomValidity(campo.value.trim() ? "" : mensagem);
    campo.addEventListener("input", validar);
    validar();
};

/** O que gravar para cada mídia; igual ao da origem, ela volta a seguir a origem. */
export function edicaoDoNome(tarefa, {nome, artista}) {
    const deOrigem = nomeDaMidia({...tarefa, nome: null});
    return nome === deOrigem.principal && artista === deOrigem.secundario
        ? {id: tarefa.id, nome: null, artista: ""} : {id: tarefa.id, nome, artista};
}

/** Nome e artista de um arquivo, com a volta ao nome que veio da origem. */
export function campoNomeEArtista(tarefa, sugestoes) {
    return campos => {
        const {principal, secundario} = nomeDaMidia(tarefa);
        const deOrigem = nomeDaMidia({...tarefa, nome: null});
        const nome = campoTexto("Nome", principal);
        const artista = campoTexto("Artista", secundario, sugestoes);
        obrigatorio(nome.campo, "Informe o nome.");
        const original = botao("Usar o nome original", "botao-texto");
        original.title = deOrigem.completo;
        const conferir = () => { original.hidden = nome.campo.value === deOrigem.principal && artista.campo.value === deOrigem.secundario; };
        original.addEventListener("click", () => {
            nome.campo.value = deOrigem.principal;
            artista.campo.value = deOrigem.secundario;
            nome.campo.dispatchEvent(new Event("input"));
            nome.campo.focus();
        });
        for (const {campo} of [nome, artista]) campo.addEventListener("input", conferir);
        conferir();
        campos.append(nome.caixa, artista.caixa, original);
        nome.campo.addEventListener("focus", () => nome.campo.select(), {once: true});
        return {foco: nome.campo, valor: () => [edicaoDoNome(tarefa, {nome: nome.campo.value.trim(), artista: artista.campo.value.trim()})]};
    };
}

/** O mesmo artista para vários arquivos; o nome de cada um fica como está. */
export function campoArtista(tarefas, sugestoes) {
    return campos => {
        const atuais = new Set(tarefas.map(t => nomeDaMidia(t).secundario));
        const artista = campoTexto("Artista", atuais.size === 1 ? [...atuais][0] : "", sugestoes);
        obrigatorio(artista.campo, "Informe o artista.");
        campos.append(artista.caixa);
        return {foco: artista.campo, valor: () => tarefas.map(t => edicaoDoNome(t, {nome: nomeDaMidia(t).principal, artista: artista.campo.value.trim()}))};
    };
}

export function escolherGrupo(origem) {
    return (campos, confirmar) => {
        const rotulo = document.createElement("label");
        rotulo.className = "biblioteca-dialogo-campo";
        const seletor = document.createElement("select");
        seletor.className = "campo";
        seletor.required = true;
        seletor.append(new Option("Escolha uma coleção", ""));
        const moldura = document.createElement("span");
        moldura.className = "seletor";
        moldura.append(seletor);
        rotulo.append("Coleção de destino", moldura);
        const mais = botao("Mostrar mais coleções", "botao-texto");
        const estado = document.createElement("p");
        estado.setAttribute("role", "status");
        campos.append(rotulo, mais, estado);
        confirmar.disabled = true;
        let pagina = 0;
        let recebidos = 0;
        const vistos = new Set();
        const carregar = async () => {
            mais.disabled = true;
            estado.textContent = "Carregando coleções…";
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
                estado.textContent = mais.hidden && !vistos.size ? "Nenhuma outra coleção disponível." : "";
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
    return [grupo.tipo === "playlist" ? "Playlist" : "Coleção", ...tipos, formatarDuracaoTotal(grupo.segundos)].filter(Boolean).join(" · ");
}

/** Os totais numa cápsula: cada dado com o seu ícone, e o número mais forte que a unidade. */
export function preencherTotais(caixa, {audios = 0, videos = 0, segundos = 0, bytes = 0}) {
    const dados = [
        ["musica", audios && `${formatarContagem(audios)} ${audios === 1 ? "áudio" : "áudios"}`],
        ["filme", videos && `${formatarContagem(videos)} ${videos === 1 ? "vídeo" : "vídeos"}`],
        ["relogio", formatarDuracaoTotal(segundos)],
        ["disco", bytes && formatarBytes(bytes)],
    ].filter(([, texto]) => texto);
    caixa.replaceChildren(...dados.map(([nome, texto]) => {
        const dado = document.createElement("span");
        const valor = document.createElement("span");
        valor.append(...texto.split(/(\d[\d.,]*)/).filter(Boolean).map(parte => {
            if (!/^\d/.test(parte)) return parte;
            const forte = document.createElement("strong");
            forte.textContent = parte;
            return forte;
        }));
        dado.append(icone(nome), valor);
        return dado;
    }));
}

/** O alto da coleção aberta: o que ela é, as capas e os totais. O nome e as ações ficam com a biblioteca. */
export function preencherTopoDoGrupo(grupo, {capas, tipo, resumo}) {
    const deQue = grupo.audios && grupo.videos ? "" : grupo.audios ? " de áudios" : grupo.videos ? " de vídeos" : "";
    tipo.textContent = `${grupo.tipo === "playlist" ? "Playlist" : "Coleção"}${deQue}`;
    preencherTotais(resumo, grupo.recorte ?? grupo);
    const enderecos = (grupo.capas ?? []).slice(0, 4).map(capaGuardada);
    if (capas.dataset.enderecos === enderecos.join()) return;
    capas.dataset.enderecos = enderecos.join();
    capas.replaceChildren(...enderecos.map(url => {
        const img = document.createElement("img");
        img.alt = "";
        img.addEventListener("error", () => { img.remove(); });
        img.src = url;
        return img;
    }));
}

const rotuloTocar = grupo => (grupo.audios ? "Reproduzir áudios" : "Assistir");

function rotularTocar(menu, grupo) {
    menu.mostrar("tocar", grupo.audios + grupo.videos > 0);
    menu.item("tocar").lastChild.textContent = rotuloTocar(grupo);
}

export function menuGrupo(grupo, {abrir, tocar, renomear, desagrupar, excluir, adicionar}) {
    const menu = criarMenu({rotulo: `Ações de ${grupo.titulo}`, itens: [
        ...(abrir ? [{id: "abrir", rotulo: "Abrir coleção", icone: "colecao", aoEscolher: () => abrir(grupo)}] : []),
        {id: "tocar", rotulo: "Reproduzir áudios", icone: "tocar", aoEscolher: () => tocar(grupo)},
        {id: "renomear", rotulo: "Renomear", icone: "renomear", aoEscolher: () => renomear(grupo)},
        {id: "adicionar", rotulo: "Adicionar arquivos", icone: "mais", aoEscolher: () => adicionar(grupo)},
        {id: "desagrupar", rotulo: "Desagrupar arquivos", icone: "separar", aoEscolher: () => desagrupar(grupo)},
        {id: "excluir", rotulo: "Excluir coleção e arquivos", icone: "lixeira", perigo: true, aoEscolher: () => excluir(grupo)},
    ]});
    rotularTocar(menu, grupo);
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
    // As capas da coleção lado a lado, desfeitas no tom da primeira, onde fica o nome.
    const capas = document.createElement("span");
    capas.className = "biblioteca-grupo-capas";
    const texto = document.createElement("span");
    texto.className = "biblioteca-grupo-texto";
    texto.append(nome, detalhe);
    abrir.append(capas, texto);
    const tocar = botao("", "biblioteca-grupo-tocar");
    tocar.append(icone("tocar"));
    tocar.addEventListener("click", () => acoes.tocar(grupo));
    menu.ligarBotaoDireito(li);
    li.append(abrir, tocar, menu.botao);
    let enderecos = null;

    function mostrarCapas(novas, tipo) {
        const chave = JSON.stringify([novas, tipo]);
        if (chave === enderecos) return;
        enderecos = chave;
        if (!novas.length) { capas.replaceChildren(icone(tipo)); return; }
        capas.replaceChildren(...novas.map((url, indice) => {
            const img = document.createElement("img");
            img.alt = ""; img.loading = "lazy";
            if (indice === 0) acompanharTom(img, tom => { if (tom) li.style.setProperty("--tom", tom); });
            img.addEventListener("error", () => { img.remove(); });
            img.src = url;
            return img;
        }));
    }
    return {
        li, menu,
        atualizar(novo) {
            Object.assign(grupo, novo);
            nome.textContent = novo.titulo;
            detalhe.textContent = rotuloGrupo(novo);
            mostrarCapas((novo.capas ?? []).map(capaGuardada),
                novo.audios && novo.videos ? "pasta" : novo.audios ? "musica" : "filme");
            tocar.hidden = !novo.audios && !novo.videos;
            tocar.setAttribute("aria-label", novo.audios ? `Reproduzir áudios de ${novo.titulo}` : `Assistir a ${novo.titulo}`);
            tocar.title = rotuloTocar(novo);
            rotularTocar(menu, novo);
            menu.botao.setAttribute("aria-label", `Ações de ${novo.titulo}`);
        },
    };
}
