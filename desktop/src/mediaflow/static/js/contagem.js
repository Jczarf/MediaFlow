// Fim de um vídeo da coleção: a capa do próximo ocupa o quadro, e ele começa depois de alguns segundos.
import { nomeDaMidia } from "./formatacao.js";
import { capaGuardada } from "./miniatura.js";

const SEGUNDOS = 5;

/** `aoComecar`: o tempo acabou ou o botão foi usado. `aoCancelar`: a sequência para ali. */
export function criarContagem(cartao, {aoComecar, aoCancelar}) {
    const lugar = cartao.parentElement;
    const camada = document.getElementById("contagem-cheia");
    const imagem = cartao.querySelector("img");
    const tempo = cartao.querySelector("p");
    const [agora, cancelar] = cartao.querySelectorAll("button");
    let relogio = null;
    let restam = SEGUNDOS;
    let id = null;

    /** Com o vídeo ampliado, só ele e um diálogo modal aceitam cliques: o cartão vai para dentro de um. */
    function posicionar() {
        const cheia = !cartao.hidden && Boolean(document.fullscreenElement ?? document.querySelector("video:popover-open"));
        if (cheia === camada.open) return;
        cartao.style.setProperty("--passados", `${SEGUNDOS - restam}s`);
        if (cheia) { camada.append(cartao); camada.showModal(); }
        else { camada.close(); lugar.append(cartao); }
    }

    function esconder() {
        clearInterval(relogio);
        id = null;
        cartao.hidden = true;
        posicionar();
    }

    function cancelarContagem() {
        esconder();
        aoCancelar();
    }

    function mostrar(tarefa) {
        if (tarefa.id === id) return;
        esconder();
        id = tarefa.id;
        imagem.hidden = false;
        imagem.src = capaGuardada(tarefa.id);
        cartao.querySelector("strong").textContent = nomeDaMidia(tarefa).principal;
        restam = SEGUNDOS;
        cartao.style.removeProperty("--passados");
        tempo.textContent = `Começa em ${restam} s`;
        relogio = setInterval(() => {
            restam -= 1;
            if (restam > 0) tempo.textContent = `Começa em ${restam} s`;
            else { esconder(); aoComecar(); }
        }, 1000);
        cartao.hidden = false;
        posicionar();
    }

    imagem.addEventListener("error", () => { imagem.hidden = true; });
    agora.addEventListener("click", () => { esconder(); aoComecar({peloBotao: true}); });
    cancelar.addEventListener("click", cancelarContagem);
    camada.addEventListener("cancel", evento => { evento.preventDefault(); cancelarContagem(); });
    return {mostrar, esconder, posicionar, ativa: () => id !== null};
}
