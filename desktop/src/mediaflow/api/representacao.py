"""Conversão de registros persistidos em respostas públicas da API."""

from mediaflow.domain.tarefas import EstadoTarefa
from mediaflow.exceptions import URLInvalidaError
from mediaflow.schemas.downloads import DownloadPublico, GrupoDownload, ProgressoDownload
from mediaflow.services.infraestrutura.arquivos import arquivo_publicado
from mediaflow.services.motor.media import miniatura_da_origem
from mediaflow.services.motor.origens import Origem, identificar


def origem_da_tarefa(url: str) -> Origem | None:
    """A origem é derivada do endereço canônico gravado, não de uma coluna própria."""
    try:
        return identificar(url).origem
    except URLInvalidaError:
        return None


def miniatura_permitida(valor, url_tarefa: str):
    """Miniatura só dos domínios de imagem da origem da tarefa."""
    origem = origem_da_tarefa(url_tarefa)
    return miniatura_da_origem(origem, valor) if origem else None


def publicar(runtime, registro, falhas: int = 0):
    t = registro.tarefa
    evento = runtime.supervisor.ultimo_evento(t.id)
    p = evento.progresso if evento and evento.estado == t.estado == EstadoTarefa.BAIXANDO else None
    arquivo = arquivo_publicado(registro) if t.estado == EstadoTarefa.CONCLUIDO else None
    return DownloadPublico(
        id=t.id, url=t.url, titulo=registro.titulo, miniatura=miniatura_permitida(registro.miniatura, t.url),
        formato_id=t.formato_id, estado=t.estado,
        criado_em=t.criado_em, atualizado_em=t.atualizado_em,
        iniciado_em=t.iniciado_em, finalizado_em=t.finalizado_em,
        tamanho_bytes=t.tamanho_bytes, erro=t.erro,
        progresso=ProgressoDownload(
            bytes_transferidos=p.bytes_transferidos, bytes_totais=p.bytes_totais,
            total_estimado=p.total_estimado, percentual=p.percentual,
            velocidade_bytes_s=p.velocidade_bytes_s, eta_transferencia_s=p.eta_transferencia_s,
        ) if p else None,
        arquivo_url=f"/api/downloads/{t.id}/arquivo" if arquivo is not None else None,
        nome_arquivo=t.arquivo.name if t.arquivo else None, arquivado=registro.arquivado,
        nome=registro.nome, artista=registro.artista, duracao=registro.duracao,
        origem=origem.id if (origem := origem_da_tarefa(t.url)) else None,
        grupo_id=registro.grupo_id, grupo_titulo=registro.grupo_titulo, posicao=registro.posicao, formato_efetivo=registro.formato_efetivo,
        trecho_inicio=registro.trecho_inicio, trecho_fim=registro.trecho_fim, falhas=falhas,
        tentativas=runtime.supervisor.tentativas(t.id) if t.estado == EstadoTarefa.PENDENTE else 0,
    )


def publicar_grupo(grupo, contagem: dict[str, int]) -> GrupoDownload:
    origem = origem_da_tarefa(grupo.url)
    return GrupoDownload(
        id=grupo.id, origem=grupo.origem, titulo=grupo.titulo, url=grupo.url, autor=grupo.autor,
        miniatura=miniatura_da_origem(origem, grupo.miniatura) if origem else None,
        formato_id=grupo.formato_id, total_origem=grupo.total_origem,
        contagem=contagem, selecionados=sum(contagem.values()),
    )
