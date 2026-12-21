"""Transferência da biblioteca para a pasta atual pela interface, em janela larga e estreita."""

import threading
import time
from uuid import UUID

import pytest

from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_historico import PRONTA, abrir

from conftest import TOKEN
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.services.infraestrutura import transferencia

URL = "https://www.youtube.com/watch?v=abcdefghijk"
DIALOGO = "dialog.transferencia"


def criar(repo, pasta, titulo, conteudo=b"1234"):
    return UUID(concluir(repo, repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo=titulo), pasta, conteudo)[0])


def abrir_transferencia(p, destino):
    p.js("document.querySelector('#configuracoes').matches(':popover-open') || document.querySelector('#abrir-configuracoes').click()")
    p.esperar("return document.querySelector('#configuracoes').matches(':popover-open')")
    p.js("document.querySelector('#transferir-biblioteca').click()")
    p.esperar(f"return document.querySelector('{DIALOGO} [role=status]')?.textContent.includes(arguments[0])", str(destino))


@pytest.mark.parametrize("largura", [1280, 360])
def test_previa_confirmacao_e_resultado(tmp_path, largura):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    antiga = tmp_path / "antiga"
    with servidor_e_navegador(app, tmp_path, largura=largura, altura=800) as (p, base):
        repo = app.state.runtime.repositorio
        destino = app.state.runtime.supervisor.destino
        a = criar(repo, antiga, "Faixa A")
        b = criar(repo, antiga, "Faixa B com um título bem comprido para quebrar a linha na janela estreita")
        criar(repo, destino, "Já na pasta")
        ocupado = criar(repo, antiga, "Em conflito")
        (destino / ocupado.hex).mkdir()
        (destino / ocupado.hex / "outro.mp3").write_bytes(b"alheio")
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===4")

        abrir_transferencia(p, destino)
        p.esperar(f"const b=document.querySelector('{DIALOGO} button.botao'); return !!b && !b.hidden")
        resumo = p.js(f"return [...document.querySelectorAll('{DIALOGO} dd')].map(d=>d.textContent)")
        assert resumo[1:4] == ["1", "1", "0"] and resumo[0].startswith("2 · ")
        assert resumo[4] == "Sem cópia extra (mesmo disco)"
        assert p.js(f"return document.querySelector('{DIALOGO} summary').textContent") == "Em conflito · 1"
        assert p.js("return document.activeElement.textContent") == "Transferir 2 arquivos"
        assert not p.js("return document.querySelector('#transferencia-remover').checked")
        # Cabe na janela, sem rolagem horizontal, inclusive em 360 px.
        # Medir depois da animação de entrada do diálogo.
        p.esperar(f"return document.querySelector('{DIALOGO}').getAnimations({{subtree: true}}).length===0")
        assert p.js(f"""const d=document.querySelector('{DIALOGO}').getBoundingClientRect();
            return d.left>=0 && d.right<=innerWidth && document.querySelector('{DIALOGO}').scrollWidth<=d.width+1""")
        # Esc fecha sem alterar nada.
        p.js(f"document.querySelector('{DIALOGO}').dispatchEvent(new Event('cancel',{{cancelable:true}}))")
        p.esperar(f"return !document.querySelector('{DIALOGO}')")
        assert all(repo.obter(i).tarefa.arquivo.is_relative_to(antiga) for i in (a, b, ocupado))

        # Apagar os originais pede uma segunda confirmação; o primeiro clique não começa nada.
        abrir_transferencia(p, destino)
        p.esperar(f"const b=document.querySelector('{DIALOGO} button.botao'); return !!b && !b.hidden")
        p.js("document.querySelector('#transferencia-remover').click()")
        assert p.js(f"return document.querySelector('{DIALOGO} button.botao').textContent") == "Transferir e apagar originais (2)"
        p.js(f"document.querySelector('{DIALOGO} button.botao').click()")
        assert p.js(f"return document.querySelector('{DIALOGO} [role=alert]').textContent").startswith("Os 2 originais")
        assert p.js("return document.activeElement.textContent") == "Confirmar e apagar originais"
        assert app.state.runtime.transferencias.andamento().fase == "ociosa"
        p.js(f"document.querySelector('{DIALOGO} button.botao').click()")
        p.esperar(f"return document.querySelector('{DIALOGO} [role=status]').textContent.includes('Originais apagados: 2')")
        assert p.js(f"return document.querySelector('{DIALOGO} [role=status]').textContent") == \
            "2 arquivos transferidos. Originais apagados: 2."
        assert p.js("return document.activeElement.textContent") == "Fechar"
        assert repo.obter(a).tarefa.arquivo == destino / a.hex / "media.mp3"
        assert not (antiga / a.hex).exists() and not (antiga / b.hex).exists()
        assert repo.obter(ocupado).tarefa.arquivo.is_relative_to(antiga)
        p.js(f"[...document.querySelectorAll('{DIALOGO} button')].find(b=>b.textContent==='Fechar').click()")
        p.esperar(f"return !document.querySelector('{DIALOGO}')")
        p.esperar("return document.querySelectorAll('.biblioteca-lista .botao-tocar:not(:disabled)').length===4 && " + PRONTA[7:])
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []


def test_andamento_cancelamento_e_reabertura(tmp_path, monkeypatch):
    chromium()
    monkeypatch.setattr(transferencia, "_mesmo_volume", lambda origem, destino: False)
    monkeypatch.setattr(transferencia, "BLOCO", 1024)
    liberar = threading.Event()
    resumo = transferencia._resumo

    def lento(descritor, sinal, avancar=lambda n: None, saida=None):
        def passo(n):
            avancar(n)
            if saida is not None:
                liberar.wait(0.05)
        return resumo(descritor, sinal, passo, saida)

    monkeypatch.setattr(transferencia, "_resumo", lento)
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    antiga = tmp_path / "antiga"
    with servidor_e_navegador(app, tmp_path, largura=1280, altura=800) as (p, base):
        repo = app.state.runtime.repositorio
        destino = app.state.runtime.supervisor.destino
        ids = [criar(repo, antiga, f"Faixa {n}", b"x" * 200_000) for n in range(3)]
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3")
        abrir_transferencia(p, destino)
        p.esperar(f"const b=document.querySelector('{DIALOGO} button.botao'); return !!b && !b.hidden")
        assert "necessários" in p.js(f"return [...document.querySelectorAll('{DIALOGO} dd')].at(-1).textContent")
        p.js(f"document.querySelector('{DIALOGO} button.botao').click()")
        p.esperar(f"return document.querySelector('{DIALOGO} [role=status]').textContent.startsWith('Transferindo')")
        assert p.js(f"return !!document.querySelector('{DIALOGO} progress')")
        # Fechar a janela não para a transferência; reabrir mostra o andamento.
        p.js(f"[...document.querySelectorAll('{DIALOGO} button')].find(b=>b.textContent==='Fechar').click()")
        p.esperar(f"return !document.querySelector('{DIALOGO}')")
        assert app.state.runtime.transferencias.ativa()
        p.js("document.querySelector('#transferir-biblioteca').click()")
        p.esperar(f"return document.querySelector('{DIALOGO} [role=status]')?.textContent.startsWith('Transferindo')")
        p.js(f"[...document.querySelectorAll('{DIALOGO} button')].find(b=>b.textContent==='Cancelar transferência').click()")
        p.esperar(f"return document.querySelector('{DIALOGO} [role=status]').textContent.startsWith('Transferência cancelada.')", timeout=20)
        texto = p.js(f"return document.querySelector('{DIALOGO} [role=status]').textContent")
        assert "Os demais continuam onde estavam." in texto
        fim = time.monotonic() + 5
        while app.state.runtime.transferencias.ativa() and time.monotonic() < fim:
            time.sleep(0.05)
        restantes = [i for i in ids if repo.obter(i).tarefa.arquivo.is_relative_to(antiga)]
        assert restantes and all((antiga / i.hex / "media.mp3").is_file() for i in ids)
        assert not (app.state.runtime.supervisor.trabalho / "transferencia").exists()
        liberar.set()
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []
