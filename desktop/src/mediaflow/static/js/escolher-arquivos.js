// A janela de escolher arquivos de uma coleção: filtros, busca e uma lista que aguenta a biblioteca inteira.
import { obterBiblioteca, obterComposicaoBiblioteca, obterOrigens } from "./api.js";
import { ehAudio, formatarContagem, formatarRelogio, nomeDaMidia } from "./formatacao.js";
import { criarListaLonga } from "./lista-longa.js";
import { icone } from "./menu.js";
import { capaGuardada } from "./miniatura.js";
import { acompanharEscolha } from "./movimento.js";
import { criarIconeOrigem, marcarPlataforma, preencherPlataformas } from "./origens.js";

const POR_PAGINA = 100;
/** Altura de cada linha, a mesma de downloads.css. */
const LINHA = 56;
const ESPERA_DA_BUSCA_MS = 200;

const criar = (nome, classe = "", texto = "") => {
    const elemento = document.createElement(nome);
    if (classe) elemento.className = classe;
    if (texto) elemento.textContent = texto;
    return elemento;
};

function criarOpcoes(rotulo, opcoes) {
    const caixa = criar("span", "seletor");
    const seletor = criar("select");
    seletor.setAttribute("aria-label", rotulo);
    seletor.append(...opcoes.map(([valor, texto]) => new Option(texto, valor)));
    caixa.append(seletor);
    return {caixa, seletor};
}

function criarLinha(tarefa, aoMarcar) {
    const li = criar("li");
    if (!tarefa) { li.className = "escolha-espera"; return li; }
    const {principal, secundario, completo} = nomeDaMidia(tarefa);
    const rotulo = criar("label");
    rotulo.title = completo;
    const caixa = criar("input");
    caixa.type = "checkbox";
    caixa.setAttribute("aria-label", completo);
    caixa.addEventListener("click", evento => aoMarcar(evento, caixa.checked));
    const capa = criar("span", "capa-pequena");
    const imagem = criar("img");
    imagem.alt = "";
    imagem.src = capaGuardada(tarefa.id);
    imagem.addEventListener("error", () => { imagem.remove(); });
    capa.append(icone(ehAudio(tarefa.formato_id) ? "musica" : "filme"), imagem);
    const texto = criar("span", "escolha-nome");
    const titulo = criar("strong", "", principal);
    titulo.dir = "auto";
    const autor = criar("small");
    const nome = criar("span", "", secundario);
    nome.dir = "auto";
    if (tarefa.origem) autor.append(criarIconeOrigem(tarefa.origem));
    autor.append(nome);
    texto.append(titulo, autor);
    const tipo = icone(ehAudio(tarefa.formato_id) ? "musica" : "filme");
    tipo.classList.add("escolha-tipo");
    rotulo.append(caixa, capa, texto, tipo, criar("time", "", formatarRelogio(tarefa.duracao) ?? ""));
    li.append(rotulo);
    return li;
}

/** `grupo`: a coleção que vai receber os arquivos; os que já estão nela não aparecem. */
export function escolherArquivos(grupo = "") {
    return (campos, confirmar) => {
        const busca = criar("input", "campo");
        busca.type = "search";
        busca.placeholder = "Buscar por nome ou artista";
        busca.maxLength = 200;
        busca.autocomplete = "off";
        busca.setAttribute("aria-label", "Buscar arquivos");
        const campoBusca = criar("div", "campo-busca");
        campoBusca.append(icone("busca"), busca);

        const tipos = criar("div", "vistas");
        tipos.setAttribute("role", "group");
        tipos.setAttribute("aria-label", "Tipo de mídia");
        for (const [valor, texto] of [["", "Todos"], ["audio", "Áudios"], ["video", "Vídeos"]]) {
            const botao = criar("button");
            botao.type = "button";
            botao.dataset.tipo = valor;
            botao.setAttribute("aria-pressed", String(!valor));
            botao.append(criar("span", "", texto));
            tipos.append(botao);
        }
        acompanharEscolha(tipos);
        const origem = criarOpcoes("Plataforma", [["", "Todas as plataformas"]]);
        origem.caixa.classList.add("seletor-plataforma");
        origem.seletor.addEventListener("change", () => marcarPlataforma(origem.seletor));
        const onde = criarOpcoes("Organização", [["", "Em qualquer lugar"], ["avulsos", "Fora de coleções"]]);
        const ordem = criarOpcoes("Ordem", [["recentes", "Mais recentes"], ["nome", "Nome (A–Z)"], ["tamanho", "Maior tamanho"]]);
        origem.caixa.hidden = onde.caixa.hidden = true;
        const filtros = criar("div", "escolha-filtros");
        filtros.append(ordem.caixa, origem.caixa, onde.caixa);
        const alto = criar("div", "escolha-alto");
        alto.append(tipos, campoBusca);

        const topo = criar("div", "escolha-topo");
        const rotuloTodos = criar("label");
        const todos = criar("input");
        todos.type = "checkbox";
        const textoTodos = criar("span");
        rotuloTodos.append(todos, textoTodos);
        const ver = criar("button", "botao-texto");
        ver.type = "button";
        ver.setAttribute("aria-pressed", "false");
        topo.append(rotuloTodos, ver);

        const rolo = criar("div", "rolo biblioteca-escolher-arquivos");
        const lista = criar("ul");
        lista.setAttribute("aria-label", "Arquivos");
        rolo.append(lista);
        const estado = criar("p", "escolha-estado");
        estado.setAttribute("role", "status");
        const quadro = criar("div", "escolha-lista");
        quadro.append(rolo, estado);
        campos.append(alto, filtros, topo, quadro);

        /** id → tarefa, na ordem em que foram marcados. Atravessa os filtros. */
        const escolhidos = new Map();
        let itens = [];
        let total = 0;
        let paginas = new Map();
        /** Muda a cada filtro: resposta de um filtro anterior não entra na lista. */
        let sequencia = 0;
        /** Só os escolhidos na tela. Quem é desmarcado ali continua visível, para poder voltar atrás. */
        let soEscolhidos = false;
        /** O filtro mudou e a resposta não chegou: a lista anterior fica à vista, mas não recebe cliques. */
        let renovando = false;
        let ancora = null;
        let marcando = false;
        let espera;

        const longa = criarListaLonga(rolo, {
            altura: LINHA,
            chave: (tarefa, i) => (tarefa ? `${i} ${tarefa.id}` : `espera ${i}`),
            criar: (tarefa, i) => criarLinha(tarefa, (evento, marcado) => marcar(i, marcado, evento.shiftKey)),
            atualizar(li, tarefa, i) {
                if (!tarefa) { if (!soEscolhidos && !renovando) buscarPagina(Math.floor(i / POR_PAGINA)).catch(() => {}); return; }
                const caixa = li.querySelector("input");
                caixa.checked = escolhidos.has(tarefa.id);
            },
        });

        function buscarPagina(numero) {
            const pedida = paginas.get(numero);
            if (pedida) return pedida;
            const atual = sequencia;
            const pedido = obterBiblioteca({
                busca: busca.value.trim(), pagina: numero, limite: POR_PAGINA, tipo: tipos.querySelector("[aria-pressed=true]").dataset.tipo,
                origem: origem.seletor.value, ordem: ordem.seletor.value, grupo: onde.seletor.value, foraGrupo: grupo,
            }).then(r => {
                if (atual !== sequencia) return;
                if (renovando) { renovando = quadro.inert = false; itens = []; }
                total = r.total;
                itens.length = total;
                // Além do fim, o programa responde com a última página.
                r.itens.forEach((tarefa, i) => { itens[r.pagina * POR_PAGINA + i] = tarefa; });
                mostrar();
            }).catch(erro => {
                if (atual !== sequencia) return;
                paginas.delete(numero);
                if (renovando) { renovando = quadro.inert = false; itens = []; total = 0; mostrar(); }
                estado.textContent = erro.message;
                throw erro;
            });
            paginas.set(numero, pedido);
            return pedido;
        }

        /** Traz as linhas que ainda não apareceram, algumas páginas por vez. */
        async function garantir(inicio, fim) {
            const faltam = [];
            for (let n = Math.floor(inicio / POR_PAGINA); n <= Math.floor(fim / POR_PAGINA); n++) faltam.push(n);
            const atual = sequencia;
            while (faltam.length && atual === sequencia) await Promise.all(faltam.splice(0, 4).map(buscarPagina));
        }

        function mostrar() {
            longa.mostrar(total, i => itens[i]);
            const completa = itens.length === total && !itens.includes(undefined);
            const marcados = itens.reduce((n, t) => n + (t && escolhidos.has(t.id) ? 1 : 0), 0);
            todos.checked = total > 0 && completa && marcados === total;
            todos.indeterminate = marcados > 0 && !todos.checked;
            todos.disabled = !total || marcando || renovando;
            textoTodos.textContent = marcando ? "Selecionando…"
                : total ? `Selecionar ${total === 1 ? "o arquivo" : `os ${formatarContagem(total)} arquivos`}` : "Selecionar todos";
            const n = escolhidos.size;
            ver.hidden = !n && !soEscolhidos;
            ver.textContent = soEscolhidos ? "Ver todos os arquivos" : `Ver ${n === 1 ? "o selecionado" : `os ${formatarContagem(n)} selecionados`}`;
            ver.setAttribute("aria-pressed", String(soEscolhidos));
            confirmar.disabled = !n || marcando;
            if (total) estado.textContent = "";
            quadro.toggleAttribute("data-vazia", !total);
        }

        const guardar = (tarefa, marcado) => { if (marcado) escolhidos.set(tarefa.id, tarefa); else escolhidos.delete(tarefa.id); };

        async function marcarTrecho(inicio, fim, marcado) {
            const atual = sequencia;
            marcando = true;
            mostrar();
            try {
                if (!soEscolhidos) await garantir(inicio, fim);
                if (atual === sequencia) for (const tarefa of itens.slice(inicio, fim + 1)) if (tarefa) guardar(tarefa, marcado);
            } catch { /* a mensagem já está na lista, e nada foi marcado pela metade */ }
            finally { marcando = false; mostrar(); }
        }

        /** Com Shift, marca tudo entre a última linha tocada e esta. */
        function marcar(indice, marcado, comShift) {
            if (comShift && ancora !== null && ancora !== indice) marcarTrecho(Math.min(ancora, indice), Math.max(ancora, indice), marcado);
            else { if (itens[indice]) guardar(itens[indice], marcado); mostrar(); }
            ancora = indice;
        }

        /** Vale já na primeira letra: marcar uma linha da busca anterior seria marcar às cegas. */
        function invalidar() {
            clearTimeout(espera);
            sequencia += 1;
            paginas = new Map();
            renovando = quadro.inert = true;
            mostrar();
        }

        async function recomecar() {
            invalidar();
            soEscolhidos = false;
            filtros.inert = tipos.inert = busca.disabled = false;
            ancora = null;
            const atual = sequencia;
            try { await buscarPagina(0); } catch { return; }
            if (atual !== sequencia) return;
            longa.irPara(0);
            if (!total) estado.textContent = busca.value.trim() || filtrado() ? "Nenhum arquivo com esses filtros." : "Nenhum arquivo para escolher.";
        }
        const filtrado = () => Boolean(origem.seletor.value || onde.seletor.value || !tipos.querySelector("[data-tipo='']").matches("[aria-pressed=true]"));

        busca.addEventListener("input", () => { invalidar(); espera = setTimeout(recomecar, ESPERA_DA_BUSCA_MS); });
        tipos.addEventListener("click", evento => {
            const escolhido = evento.target.closest("button");
            if (!escolhido || escolhido.getAttribute("aria-pressed") === "true") return;
            for (const botao of tipos.children) botao.setAttribute("aria-pressed", String(botao === escolhido));
            recomecar();
        });
        for (const {seletor} of [origem, onde, ordem]) seletor.addEventListener("change", recomecar);
        todos.addEventListener("click", () => { marcarTrecho(0, total - 1, todos.checked); });
        ver.addEventListener("click", () => {
            if (soEscolhidos) { recomecar(); return; }
            clearTimeout(espera);
            sequencia += 1;
            renovando = quadro.inert = false;
            soEscolhidos = true;
            filtros.inert = tipos.inert = busca.disabled = true;
            itens = [...escolhidos.values()];
            total = itens.length;
            ancora = null;
            mostrar();
            longa.irPara(0);
        });
        // Enter na busca ou numa linha não cria a coleção antes da hora.
        campos.addEventListener("keydown", evento => {
            if (evento.key === "Enter" && evento.target.matches("input")) {
                evento.preventDefault();
                if (evento.target === busca) recomecar(); else evento.target.click();
            } else if (evento.key === "ArrowDown" && evento.target === busca && total) {
                evento.preventDefault();
                longa.focar(0);
            } else if ((evento.ctrlKey || evento.metaKey) && evento.key.toLowerCase() === "a" && evento.target !== busca && !todos.disabled) {
                evento.preventDefault();
                marcarTrecho(0, total - 1, true);
            }
        });

        // Só os filtros que separam alguma coisa.
        Promise.all([obterComposicaoBiblioteca(), obterBiblioteca({grupo: "avulsos", limite: 1}), obterOrigens()]).then(([tudo, avulsos, nomes]) => {
            tipos.hidden = !tudo.audios || !tudo.videos;
            preencherPlataformas(origem.seletor, nomes.filter(o => tudo.origens?.includes(o.id)));
            origem.caixa.hidden = origem.seletor.options.length < 2;
            onde.caixa.hidden = !avulsos.total || avulsos.total === tudo.total;
        }).catch(() => { /* sem os filtros, a busca e a lista continuam valendo */ });
        mostrar();
        recomecar();
        return {foco: busca, valor: () => [...escolhidos.keys()]};
    };
}
