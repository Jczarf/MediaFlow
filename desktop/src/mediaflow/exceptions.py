class MediaFlowError(Exception):
    """Erro do domínio; `codigo` opcional classifica a falha para o usuário."""

    def __init__(self, *args, codigo=None):
        super().__init__(*args)
        self.codigo = codigo


class URLInvalidaError(MediaFlowError):
    pass


class ErroExtracao(MediaFlowError):
    pass


class ErroDownload(MediaFlowError):
    pass


class FormatoIndisponivel(ErroDownload):
    pass


class ConsultaCancelada(MediaFlowError):
    """A consulta foi abandonada pelo navegador ou passou do prazo; nada a informar ao usuário."""
