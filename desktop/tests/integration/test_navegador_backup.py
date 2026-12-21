"""Backup da biblioteca pela interface: exportar, prévia, cancelar e confirmar, em janela larga e estreita."""

from uuid import UUID

import pytest

from navegador import chromium, servidor_e_navegador
from test_biblioteca import SupervisorBiblioteca, concluir
from test_navegador_historico import PRONTA, abrir

from conftest import TOKEN
from mediaflow.app import criar_app
from mediaflow.domain.tarefas import TarefaDownload
from mediaflow.services.infraestrutura import backup

URL = "https://www.youtube.com/watch?v=abcdefghijk"
DIALOGO = "dialog.restauracao"


def criar(repo, pasta, titulo):
    return UUID(concluir(repo, repo.criar(TarefaDownload.criar(URL, "mp3-320"), titulo=titulo), pasta)[0])


def escolher_arquivo(p, conteudo, nome="MediaFlow-biblioteca.json"):
    p.js("document.querySelector('#configuracoes').matches(':popover-open') || document.querySelector('#abrir-configuracoes').click()")
    p.esperar("return document.querySelector('#configuracoes').matches(':popover-open')")
    p.js("""const dt = new DataTransfer();
        dt.items.add(new File([arguments[0]], arguments[1], {type: 'application/json'}));
        const campo = document.querySelector('#arquivo-backup');
        campo.files = dt.files;
        campo.dispatchEvent(new Event('change'));""", conteudo, nome)


@pytest.mark.parametrize("largura", [1280, 360])
def test_exportar_previa_cancelar_e_restaurar(tmp_path, largura):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=largura, altura=800) as (p, base):
        repo = app.state.runtime.repositorio
        destino = app.state.runtime.supervisor.destino
        ids = [criar(repo, destino, t) for t in ("Faixa A", "Faixa B", "Faixa C com um título bem comprido para quebrar a linha")]
        abrir(p, base)
        p.esperar("return document.querySelectorAll('.biblioteca-lista > li').length===3")
        p.js("document.querySelector('#abrir-configuracoes').click()")
        p.esperar("return document.querySelector('#configuracoes').matches(':popover-open')")
        assert "Não inclui os arquivos de vídeo e áudio" in p.js("return document.querySelector('#titulo-backup').parentElement.textContent")
        p.js("document.querySelector('#exportar-backup').click()")
        p.esperar("return document.querySelector('#backup-status').textContent.startsWith('Backup com 3 registros salvo')")
        conteudo = backup.exportar(repo, destino)[0].decode()

        # Dois registros saem da biblioteca (os arquivos ficam); o backup os traz de volta.
        repo.excluir_concluidas(ids[1:])
        p.js("document.querySelector('#configuracoes').hidePopover()")
        escolher_arquivo(p, conteudo)
        p.esperar(f"const b=document.querySelector('{DIALOGO} button.botao'); return !!b && !b.hidden")
        resumo = p.js(f"return [...document.querySelectorAll('{DIALOGO} dd')].map(d=>d.textContent)")
        assert resumo[1:] == ["3", "2", "1", "0", "0", "2 de 2"]
        assert p.js("return document.activeElement.textContent") == "Restaurar 2 registros"
        assert "nada da biblioteca atual é alterado ou apagado" in p.js(f"return document.querySelector('{DIALOGO}').textContent")
        # Medir depois da animação de entrada do diálogo.
        p.esperar(f"return document.querySelector('{DIALOGO}').getAnimations({{subtree: true}}).length===0")
        assert p.js(f"""const d=document.querySelector('{DIALOGO}').getBoundingClientRect();
            return d.left>=0 && d.right<=innerWidth && document.querySelector('{DIALOGO}').scrollWidth<=d.width+1""")
        # Esc fecha sem restaurar.
        p.js(f"document.querySelector('{DIALOGO}').dispatchEvent(new Event('cancel',{{cancelable:true}}))")
        p.esperar(f"return !document.querySelector('{DIALOGO}')")
        assert len(repo.listar()) == 1

        escolher_arquivo(p, conteudo)
        p.esperar(f"const b=document.querySelector('{DIALOGO} button.botao'); return !!b && !b.hidden")
        p.js(f"document.querySelector('{DIALOGO} button.botao').click()")
        p.esperar(f"return !document.querySelector('{DIALOGO}') && document.body.textContent.includes('2 registros restaurados')")
        assert {r.tarefa.id for r in repo.listar()} == set(ids)
        p.esperar("return document.querySelectorAll('.biblioteca-lista .botao-tocar:not(:disabled)').length===3 && " + PRONTA[7:])
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []


def test_fila_ocupada_e_arquivo_invalido(tmp_path):
    chromium()
    app = criar_app(tmp_path / "dados", token=TOKEN, fabrica=SupervisorBiblioteca)
    with servidor_e_navegador(app, tmp_path, largura=1280, altura=800) as (p, base):
        repo = app.state.runtime.repositorio
        destino = app.state.runtime.supervisor.destino
        a = criar(repo, destino, "Faixa A")
        conteudo = backup.exportar(repo, destino)[0].decode()
        repo.excluir_concluidas([a])
        repo.criar(TarefaDownload.criar(URL, "mp3-320"))
        abrir(p, base)
        escolher_arquivo(p, conteudo)
        p.esperar(f"return document.querySelector('{DIALOGO}')?.textContent.includes('Há downloads na fila')")
        assert p.js(f"return document.querySelector('{DIALOGO} button.botao').hidden")
        p.js(f"[...document.querySelectorAll('{DIALOGO} button')].find(b=>b.textContent==='Voltar').click()")
        p.esperar(f"return !document.querySelector('{DIALOGO}')")
        escolher_arquivo(p, "isto não é um backup", "foto.json")
        p.esperar(f"return document.querySelector('{DIALOGO} [role=status]')?.textContent.startsWith('Não foi possível ler o backup')")
        assert p.js(f"return document.querySelector('{DIALOGO} button.botao').hidden")
        assert [r.tarefa.estado.value for r in repo.listar()] == ["pendente"]
        assert p.js("return window.errosExecucao") == []
        assert p.js("return window.violacoesCsp") == []
