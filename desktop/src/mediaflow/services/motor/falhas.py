"""Classificação de falhas do extrator e do sistema em mensagens acionáveis.

O texto bruto do yt-dlp contém URLs, identificadores e detalhes internos e
nunca chega à interface. Somente códigos fixos atravessam o IPC do worker;
o supervisor traduz cada código por esta tabela.
"""

import errno
import re
import socket
from datetime import timedelta
from enum import StrEnum

from yt_dlp.networking.exceptions import HTTPError, TransportError
from yt_dlp.utils import ExtractorError, GeoRestrictedError

from mediaflow.exceptions import FormatoIndisponivel


class CodigoFalha(StrEnum):
    PRIVADO = "privado"
    REMOVIDO = "removido"
    IDADE = "idade"
    MEMBROS = "membros"
    REGIAO = "regiao"
    AO_VIVO = "ao_vivo"
    LIMITE = "limite"
    REDE = "rede"
    RECUSA = "recusa"
    EXTRATOR = "extrator"
    FORMATO = "formato"
    DISCO = "disco"
    PERMISSAO = "permissao"
    DEPENDENCIAS = "dependencias"
    INATIVIDADE = "inatividade"
    LOGIN = "login"
    BLOQUEIO = "bloqueio"
    SEM_VIDEO = "sem_video"
    CODEC = "codec"
    TRECHO = "trecho"
    RECORTE = "recorte"
    DESCONHECIDO = "desconhecido"


MENSAGENS = {
    CodigoFalha.PRIVADO: "Este vídeo é privado.",
    CodigoFalha.REMOVIDO: "Este vídeo foi removido ou está indisponível.",
    CodigoFalha.IDADE: "Este vídeo exige login para confirmar a idade, o que ainda não é suportado.",
    CodigoFalha.MEMBROS: "Este vídeo é exclusivo para membros do canal.",
    CodigoFalha.REGIAO: "Este vídeo não está disponível na sua região.",
    CodigoFalha.AO_VIVO: "Transmissões ao vivo e estreias ainda não são suportadas.",
    CodigoFalha.LIMITE: "{origem} limitou temporariamente esta conexão. Aguarde alguns minutos e tente novamente.",
    CodigoFalha.REDE: "Falha de conexão com {origem}. Verifique a internet e tente novamente.",
    # O endereço do arquivo venceu ou foi negado: um novo costuma passar. Insistindo, é o extrator que ficou para trás.
    CodigoFalha.RECUSA: "{origem} recusou o pedido. Tente de novo mais tarde. Se continuar, uma versão mais nova do MediaFlow costuma resolver.",
    CodigoFalha.EXTRATOR: "{origem} recusou a solicitação. Uma versão mais nova do MediaFlow, com o yt-dlp atualizado, costuma resolver.",
    CodigoFalha.FORMATO: "O formato escolhido não está mais disponível. Consulte o vídeo novamente.",
    CodigoFalha.DISCO: "Espaço insuficiente no destino de downloads.",
    CodigoFalha.PERMISSAO: "Sem permissão para gravar no destino de downloads.",
    CodigoFalha.DEPENDENCIAS: "FFmpeg e FFprobe são necessários para executar downloads.",
    CodigoFalha.INATIVIDADE: "O download ficou sem progresso por tempo demais e foi interrompido. Tente novamente.",
    CodigoFalha.LOGIN: "{origem} só libera este conteúdo com login. O MediaFlow não usa contas nem cookies.",
    CodigoFalha.BLOQUEIO: "{origem} bloqueou o acesso a este conteúdo a partir da sua rede.",
    CodigoFalha.SEM_VIDEO: "Esta publicação não tem um vídeo que o MediaFlow possa baixar.",
    CodigoFalha.CODEC: "{origem} entregou um codec diferente do esperado para esta opção. Consulte o link de novo e escolha outra qualidade ou o MP3.",
    CodigoFalha.TRECHO: "A mídia baixada é mais curta do que a origem informou e não tem o trecho escolhido. Consulte de novo e escolha um trecho dentro da duração.",
    CodigoFalha.RECORTE: "Não foi possível recortar o trecho escolhido. O arquivo inteiro foi descartado; tente novamente.",
}

FALHA_EXTRACAO = "Não foi possível extrair os metadados da mídia."
FALHA_DOWNLOAD = "Falha na execução do motor de download."

# Ordem importa: a primeira regra que casar vence. Mensagens do YouTube que
# citam login (idade, membros, robô) vêm antes de "privado" e "indisponível",
# porque costumam acompanhar o texto genérico "Video unavailable".
_REGRAS = (
    (CodigoFalha.AO_VIVO, ("live event will begin", "premieres in", "premiere will begin",
                           "this live event", "transmissões ao vivo")),
    (CodigoFalha.MEMBROS, ("members-only", "join this channel", "channel's members",
                           "available to this channel")),
    (CodigoFalha.IDADE, ("confirm your age", "age-restricted", "age restricted",
                         "inappropriate for some users")),
    (CodigoFalha.LIMITE, ("not a bot", "http error 429", "too many requests", "rate-limit",
                          "rate limit")),
    (CodigoFalha.BLOQUEIO, ("ip address is blocked", "blocked from accessing")),
    (CodigoFalha.LOGIN, ("login required", "log in to", "logged-in", "logged in", "use --cookies",
                         "--cookies-from-browser", "requires authentication", "login page",
                         "sign in to view")),
    (CodigoFalha.SEM_VIDEO, ("no video formats found", "there's no video", "no video could be found",
                             "no video found", "does not contain a video", "only photos")),
    (CodigoFalha.PRIVADO, ("private video", "video is private")),
    (CodigoFalha.REGIAO, ("not available in your country", "blocked it in your country",
                          "from your location", "geo restrict", "geo-restrict")),
    (CodigoFalha.DISCO, ("no space left on device", "disk quota exceeded")),
    (CodigoFalha.PERMISSAO, ("permission denied", "read-only file system")),
    (CodigoFalha.REMOVIDO, ("video unavailable", "has been removed", "no longer available",
                            "has been terminated", "does not exist", "http error 404",
                            "video is unavailable")),
    (CodigoFalha.FORMATO, ("requested format is not available",)),
    (CodigoFalha.REDE, ("timed out", "name resolution", "name or service not known",
                        "nodename nor servname", "connection reset", "connection refused",
                        "connection aborted", "network is unreachable", "no route to host",
                        "incompleteread", "incomplete read", "urlopen error",
                        "remote end closed", "ssl:", "getaddrinfo")),
    (CodigoFalha.RECUSA, ("http error 403",)),
    (CodigoFalha.EXTRATOR, ("signature", "n challenge", "nsig",
                            "player response", "unable to extract", "js runtime",
                            "please report this issue")),
)

_ERRNO = {
    errno.ENOSPC: CodigoFalha.DISCO,
    errno.EDQUOT: CodigoFalha.DISCO,
    errno.EACCES: CodigoFalha.PERMISSAO,
    errno.EPERM: CodigoFalha.PERMISSAO,
    errno.EROFS: CodigoFalha.PERMISSAO,
}


def _cadeia(erro):
    """Percorre causa, contexto e as referências internas do yt-dlp."""
    pilha, vistos = [erro], set()
    while pilha:
        atual = pilha.pop(0)
        if not isinstance(atual, BaseException) or id(atual) in vistos:
            continue
        vistos.add(id(atual))
        yield atual
        exc_info = getattr(atual, "exc_info", None)
        if isinstance(exc_info, tuple) and len(exc_info) > 1:
            pilha.append(exc_info[1])
        pilha += [getattr(atual, "cause", None), atual.__cause__, atual.__context__]


def classificar(erro: BaseException) -> CodigoFalha:
    cadeia = list(_cadeia(erro))

    # Códigos explícitos do próprio MediaFlow são os mais precisos.
    for item in cadeia:
        codigo = getattr(item, "codigo", None)
        if isinstance(codigo, CodigoFalha):
            return codigo

    for item in cadeia:
        if isinstance(item, OSError) and item.errno in _ERRNO:
            return _ERRNO[item.errno]
        if isinstance(item, GeoRestrictedError):
            return CodigoFalha.REGIAO
        if isinstance(item, FormatoIndisponivel):
            return CodigoFalha.FORMATO

    texto = " ".join(str(item) for item in cadeia).lower()
    for codigo, trechos in _REGRAS:
        if any(t in texto for t in trechos):
            return codigo

    for item in cadeia:
        if isinstance(item, HTTPError):
            status = getattr(getattr(item, "response", None), "status", None) or getattr(item, "status", None)
            if status == 429:
                return CodigoFalha.LIMITE
            if status == 404:
                return CodigoFalha.REMOVIDO
            return CodigoFalha.RECUSA if status == 403 else CodigoFalha.EXTRATOR
        if isinstance(item, (TransportError, TimeoutError, ConnectionError, socket.gaierror)):
            return CodigoFalha.REDE
    # Erro inesperado do extrator (não "expected") indica mudança no YouTube.
    if any(isinstance(item, ExtractorError) and not item.expected for item in cadeia):
        return CodigoFalha.EXTRATOR
    return CodigoFalha.DESCONHECIDO


def mensagem(codigo: CodigoFalha, padrao: str, origem: str = "A origem") -> str:
    """Texto para a interface. `origem` é o nome de exibição ("o YouTube", "o X")."""
    texto = MENSAGENS.get(codigo, padrao).replace("{origem}", origem)
    return texto[:1].upper() + texto[1:]


# Falhas mais antigas do mesmo link não contam: a origem pode ter mudado.
PERIODO_FALHAS = timedelta(hours=24)
# Nesta falha do mesmo link, a tarefa sai da fila sozinha (na anterior, a interface pergunta).
FALHAS_PARA_REMOVER = 3
# Nada dizem sobre o link: rede, limite temporário da origem ou este computador.
_FORA_DO_LINK = (CodigoFalha.REDE, CodigoFalha.LIMITE, CodigoFalha.INATIVIDADE, CodigoFalha.DISCO,
                 CodigoFalha.PERMISSAO, CodigoFalha.DEPENDENCIAS)
FALHA_INICIO = "Não foi possível iniciar o worker."
FALHA_PUBLICACAO = "Não foi possível publicar o arquivo validado."
FALHA_WORKER = "Worker encerrado sem resultado válido."
FALHA_PROTOCOLO = "Protocolo de execução inválido."
FALHA_PROTOCOLO_INCOMPLETO = "Protocolo de execução incompleto."
_PADRAO_FORA_DO_LINK = re.compile("|".join(
    [re.escape(t) for t in (FALHA_INICIO, FALHA_PUBLICACAO, FALHA_WORKER, FALHA_PROTOCOLO, FALHA_PROTOCOLO_INCOMPLETO)]
    + [".+".join(re.escape(parte) for parte in MENSAGENS[c].split("{origem}")) for c in _FORA_DO_LINK]
))


def falha_do_link(erro: str | None) -> bool:
    """A falha conta contra o link? A tarefa guarda a mensagem, não o código."""
    return _PADRAO_FORA_DO_LINK.fullmatch(erro or "") is None


def nome_com_artigo(nome: str) -> str:
    return f"o {nome}"
