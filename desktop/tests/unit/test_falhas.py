"""Classificação de falhas com mensagens no formato real do yt-dlp."""

import errno
import socket

import pytest
from yt_dlp.utils import DownloadError, ExtractorError, GeoRestrictedError

from mediaflow.exceptions import ErroDownload, FormatoIndisponivel
from mediaflow.services.motor.falhas import (
    FALHA_DOWNLOAD, FALHA_INICIO, MENSAGENS, CodigoFalha as C, classificar, falha_do_link, mensagem,
)

ID = "jNQXAC9IVRw"


def baixar(texto, *, expected=True, causa=None):
    """Reproduz o encadeamento real: ExtractorError dentro de DownloadError."""
    interno = ExtractorError(texto, expected=expected, video_id=ID, ie="youtube")
    if causa is not None:
        interno.__cause__ = causa
    return DownloadError(f"ERROR: {interno}", exc_info=(type(interno), interno, None))


@pytest.mark.parametrize("erro, codigo", [
    (baixar("Private video. Sign in if you've been granted access to this video"), C.PRIVADO),
    (baixar("Video unavailable. This video is private"), C.PRIVADO),
    (baixar("Video unavailable. This video has been removed by the uploader"), C.REMOVIDO),
    (baixar("This video has been removed for violating YouTube's Terms of Service"), C.REMOVIDO),
    (baixar("Video unavailable"), C.REMOVIDO),
    (baixar("Sign in to confirm your age. This video may be inappropriate for some users."), C.IDADE),
    (baixar("Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication."), C.LIMITE),
    (baixar("Join this channel to get access to members-only content like this video, and other exclusive perks."), C.MEMBROS),
    (baixar("This live event will begin in 3 hours."), C.AO_VIVO),
    (baixar("Premieres in 2 days"), C.AO_VIVO),
    (baixar("Unable to download webpage: HTTP Error 429: Too Many Requests"), C.LIMITE),
    (baixar("Unable to download webpage: <urlopen error [Errno -3] Temporary failure in name resolution>"), C.REDE),
    (baixar("Unable to download API page: The read operation timed out"), C.REDE),
    (DownloadError("ERROR: unable to download video data: HTTP Error 403: Forbidden"), C.RECUSA),
    (baixar("Unable to extract yt initial data", expected=False), C.EXTRATOR),
    (baixar("Erro interno inesperado", expected=False), C.EXTRATOR),
    (baixar("Requested format is not available. Use --list-formats for a list of available formats"), C.FORMATO),
    (DownloadError("ERROR: unable to write data: [Errno 28] No space left on device"), C.DISCO),
    (DownloadError("ERROR: unable to open for writing: [Errno 13] Permission denied: 'media.mp4'"), C.PERMISSAO),
    (DownloadError("ERROR: geo", exc_info=(GeoRestrictedError, GeoRestrictedError(
        "The uploader has not made this video available in your country"), None)), C.REGIAO),
    (baixar("Mensagem desconhecida e esperada"), C.DESCONHECIDO),
])
def test_mensagens_do_extrator(erro, codigo):
    assert classificar(erro) == codigo


@pytest.mark.parametrize("erro, codigo", [
    (OSError(errno.ENOSPC, "No space left on device"), C.DISCO),
    (PermissionError(errno.EACCES, "Permission denied"), C.PERMISSAO),
    (OSError(errno.EROFS, "Read-only file system"), C.PERMISSAO),
    (TimeoutError(), C.REDE),
    (ConnectionResetError(), C.REDE),
    (socket.gaierror(-3, "Temporary failure in name resolution"), C.REDE),
    (FormatoIndisponivel("Formato não está mais disponível."), C.FORMATO),
    (RuntimeError("falha simulada"), C.DESCONHECIDO),
])
def test_erros_do_sistema(erro, codigo):
    assert classificar(erro) == codigo


def test_causa_encadeada_pelo_motor():
    # executar_download embrulha o DownloadError; a causa original decide.
    try:
        try:
            raise OSError(errno.ENOSPC, "No space left on device")
        except OSError as interno:
            raise ErroDownload("Não foi possível concluir o download.") from interno
    except ErroDownload as erro:
        assert classificar(erro) == C.DISCO


def test_codigo_explicito_prevalece():
    erro = ErroDownload("FFmpeg ausente", codigo=C.DEPENDENCIAS)
    erro.__cause__ = OSError(errno.ENOSPC, "No space left on device")
    assert classificar(erro) == C.DEPENDENCIAS


def test_ciclos_na_cadeia_nao_travam():
    a, b = RuntimeError("a"), RuntimeError("b")
    a.__context__, b.__context__ = b, a
    assert classificar(a) == C.DESCONHECIDO


def test_mensagens_fixas_e_sem_dados_da_origem():
    assert set(MENSAGENS) == set(C) - {C.DESCONHECIDO}
    for texto in MENSAGENS.values():
        assert texto.endswith(".") and "http" not in texto.lower() and ID not in texto
    assert mensagem(C.DESCONHECIDO, FALHA_DOWNLOAD) == FALHA_DOWNLOAD
    assert mensagem(C.PRIVADO, FALHA_DOWNLOAD) == "Este vídeo é privado."


def test_mensagens_com_nome_da_origem_ficam_gramaticais():
    from mediaflow.services.motor.falhas import CodigoFalha, mensagem, nome_com_artigo
    for codigo in (CodigoFalha.LOGIN, CodigoFalha.BLOQUEIO, CodigoFalha.LIMITE, CodigoFalha.REDE,
                   CodigoFalha.RECUSA, CodigoFalha.EXTRATOR, CodigoFalha.CODEC):
        texto = mensagem(codigo, "", nome_com_artigo("Facebook"))
        assert " em o " not in texto and " de o " not in texto and "{origem}" not in texto
        assert texto[0].isupper()
    assert mensagem(CodigoFalha.LOGIN, "", nome_com_artigo("X")).startswith("O X só libera")


@pytest.mark.parametrize("codigo", list(MENSAGENS))
def test_so_o_que_e_do_link_conta_contra_ele(codigo):
    fora = {C.REDE, C.LIMITE, C.INATIVIDADE, C.DISCO, C.PERMISSAO, C.DEPENDENCIAS}
    assert falha_do_link(mensagem(codigo, FALHA_DOWNLOAD, "o YouTube")) is (codigo not in fora)
    assert falha_do_link(mensagem(codigo, FALHA_DOWNLOAD)) is (codigo not in fora)


def test_falha_desconhecida_conta_e_a_do_programa_nao():
    assert falha_do_link(FALHA_DOWNLOAD) and falha_do_link(None)
    assert not falha_do_link(FALHA_INICIO)
