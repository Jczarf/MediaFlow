"""Recuperação de arquivos movidos pela interface, em janela larga e estreita."""

import shutil
from uuid import UUID

import pytest

from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_historico import PRONTA, abrir

from conftest import TOKEN
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado

URL = "https://www.youtube.com/watch?v=abcdefghijk"


@pytest.mark.parametrize("largura", [1280, 360])
def test_procurar_movidos_restaura_so_os_inequivocos(origem, tmp_path, largura):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    antiga = tmp_path / "antiga"
    with servidor_e_navegador(app, tmp_path, largura=largura, altura=800) as (p, base):
        repo = app.state.runtime.repositorio
        destino = app.state.runtime.supervisor.destino
        ids = {titulo: UUID(concluir(repo, repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo=titulo), antiga)[0])
               for titulo in ("Volta A", "Volta B", "Duplicada", "Perdida com um título bem comprido para quebrar a linha")}
        shutil.move(antiga, destino / "Pasta movida")
        shutil.copytree(destino / "Pasta movida" / ids["Duplicada"].hex, destino / "Cópia" / ids["Duplicada"].hex)
        shutil.rmtree(destino / "Pasta movida" / ids["Perdida com um título bem comprido para quebrar a linha"].hex)
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===4")
        # Um aviso só para os quatro, com o que fazer; em cada um, apenas o estado.
        assert p.js("return [...document.querySelectorAll('.item-disponibilidade:not([hidden])')].map(e => e.textContent)") == ["Indisponível"] * 4
        assert p.js("return document.querySelector('#biblioteca-ausentes strong').textContent") == "Nenhum destes arquivos está na pasta de downloads"
        assert p.js("return document.querySelector('#biblioteca-ausentes button').checkVisibility()")

        # Excluir um indisponível remove só o registro: o diálogo diz isso.
        p.js("document.querySelector('.biblioteca-lista .item-marcar').click(); document.querySelector('#selecao-excluir').click()")
        p.esperar("return !!document.querySelector('#confirmar-exclusao-titulo')")
        assert p.js("return document.querySelector('dialog[open]').textContent.includes('só o registro sai da biblioteca')")
        p.js("[...document.querySelectorAll('dialog[open] button')].find(b=>b.textContent==='Voltar').click()")
        p.js("document.querySelector('#selecao-fechar').click()")

        p.js("document.querySelector('#abrir-configuracoes').click()")
        p.esperar("return document.querySelector('#configuracoes').matches(':popover-open')")
        p.js("document.querySelector('#procurar-movidos').click()")
        p.esperar("return document.querySelector('dialog.recuperacao [role=status]')?.textContent.includes(arguments[0])", str(destino))
        p.esperar("return !document.querySelector('dialog.recuperacao button.botao').hidden")
        resumo = p.js("return [...document.querySelectorAll('dialog.recuperacao summary')].map(s=>s.textContent)")
        assert resumo == ["Podem voltar à biblioteca · 2", "Mais de uma cópia encontrada · 1", "Não encontrados · 1"]
        assert p.js("return document.querySelector('dialog.recuperacao button.botao').textContent") == "Restaurar 2 vínculos"
        assert p.js("return document.activeElement.textContent") == "Restaurar 2 vínculos"
        # Cabe na janela, sem rolagem horizontal, inclusive em 360 px.
        # Depois da animação de abertura, que escala o diálogo.
        p.esperar("return getComputedStyle(document.querySelector('dialog.recuperacao')).transform === 'none'")
        assert p.js("""const d=document.querySelector('dialog.recuperacao').getBoundingClientRect();
            return d.left>=0 && d.right<=innerWidth && document.querySelector('dialog.recuperacao').scrollWidth<=d.width+1""")
        # Uma tentativa que falha devolve os botões e o Esc.
        p.js("""const original = window.fetch; window.fetch = (url, opcoes) => {
            if (opcoes?.method !== 'POST') return original(url, opcoes);
            window.fetch = original;
            return Promise.resolve(new Response(JSON.stringify({detail: 'Falha de teste'}), {status: 500, headers: {'Content-Type': 'application/json'}}));
        }; document.querySelector('dialog.recuperacao button.botao').click()""")
        p.esperar("return document.querySelector('#mensagens').textContent.includes('Falha de teste') && !document.querySelector('dialog.recuperacao button.botao').disabled")
        # Esc fecha sem alterar nada; o botão volta a abrir.
        p.js("document.querySelector('dialog.recuperacao').dispatchEvent(new Event('cancel',{cancelable:true}))")
        p.esperar("return !document.querySelector('dialog.recuperacao')")
        assert all(arquivo_publicado(repo.obter(i)) is None for i in ids.values())
        p.js("document.querySelector('#abrir-configuracoes').matches(':popover-open') || document.querySelector('#abrir-configuracoes').click()")
        p.js("document.querySelector('#procurar-movidos').click()")
        p.esperar("return !document.querySelector('dialog.recuperacao button.botao')?.hidden")
        p.js("document.querySelector('dialog.recuperacao button.botao').click()")
        p.esperar("return !document.querySelector('dialog.recuperacao') && document.body.textContent.includes('2 vínculos restaurados')")
        assert {t for t, i in ids.items() if arquivo_publicado(repo.obter(i))} == {"Volta A", "Volta B"}
        p.esperar("return document.querySelectorAll('.biblioteca-lista .botao-tocar:not(:disabled)').length===2 && " + PRONTA[7:])
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []
