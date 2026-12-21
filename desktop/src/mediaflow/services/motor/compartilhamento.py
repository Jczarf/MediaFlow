"""Resolução dos links oficiais de compartilhamento do Facebook e do Instagram.

`facebook.com/share/r/…`, `/share/v/…`, `fb.watch/…` e `instagram.com/share/…`
não trazem o id da mídia, e os extratores do yt-dlp não os aceitam. Aqui o
link é seguido um salto por vez, sem redirecionamento automático: cada destino
passa por `identificar()` (HTTPS, sem usuário/senha/porta, host exato da mesma
origem) antes da conexão seguinte, e o nome é resolvido e conferido como IP
público antes de conectar. A conexão vai direto ao IP conferido, sem proxy,
cookies ou credenciais, e lê só o status e o cabeçalho Location; o corpo da
resposta nunca é lido. O resultado é o endereço canônico da mídia, o mesmo
que a consulta devolve e a fila guarda. O cancelamento da consulta é conferido
antes de cada salto e, durante o salto, desliga o socket (`cancelamento.py`).

O TikTok não passa por aqui: `vm.tiktok.com`, `vt.tiktok.com` e `tiktok.com/t/`
são aceitos pelo próprio extrator vm.tiktok, e a consulta confere o id final.
"""

import http.client
import socket
import ssl
import threading
import time
from collections.abc import Callable
from functools import partial
from urllib.parse import urljoin, urlsplit

from mediaflow.exceptions import ErroExtracao, URLInvalidaError
from mediaflow.services.motor.cancelamento import Cancelamento, desligar
from mediaflow.services.motor.falhas import MENSAGENS, CodigoFalha, mensagem, nome_com_artigo
from mediaflow.services.motor.origens import Endereco, identificar
from mediaflow.services.motor.rede import ConexaoBloqueada, ip_publico, somente_internet

LIMITE_SALTOS = 5
PRAZO_S = 15.0
_REDIRECIONAMENTOS = {301, 302, 303, 307, 308}
# Primeiro segmento dos destinos que pedem login em vez de levar à mídia.
_LOGIN = {"login", "login.php", "checkpoint", "accounts"}
_CABECALHOS = {
    "User-Agent": "Mozilla/5.0 (compatible; MediaFlow)",
    "Accept": "text/html",
    "Accept-Encoding": "identity",
}

# (url, segundos restantes) -> (status, Location)
Consulta = Callable[[str, float], tuple[int, str | None]]


def _ip_conferido(host: str) -> str:
    """Resolve o nome, exige que todos os endereços sejam públicos e devolve o preferido pelo sistema."""
    try:
        # A ordem do sistema põe por último o que não tem rota (IPv6 em rede só com IPv4).
        enderecos = [info[4][0] for info in socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)]
    except OSError as erro:
        raise ConexaoBloqueada(f"Não foi possível resolver {host}.") from erro
    if not enderecos or not all(ip_publico(ip) for ip in enderecos):
        raise ConexaoBloqueada(f"{host} resolve para um endereço fora da internet pública.")
    return enderecos[0]


class _ConexaoConferida(http.client.HTTPSConnection):
    """HTTPS ao IP já conferido, com SNI e certificado do nome original."""

    def __init__(self, host: str, ip: str, timeout: float):
        super().__init__(host, 443, timeout=timeout, context=ssl.create_default_context())
        self._ip = ip
        # Fechar e interromper nunca ao mesmo tempo: o descritor não pode ser reaproveitado no meio.
        self._trava = threading.Lock()
        self._interrompida = False

    def connect(self):
        bruto = socket.create_connection((self._ip, 443), self.timeout)
        try:
            sock = self._context.wrap_socket(bruto, server_hostname=self.host, do_handshake_on_connect=False)
        except BaseException:
            bruto.close()
            raise
        with self._trava:
            self.sock = sock
            if self._interrompida:
                desligar(sock)
        # O handshake (com a verificação do certificado) fica visível para interromper().
        sock.do_handshake()

    def interromper(self):
        """Chamado por outra thread: desbloqueia o handshake ou a leitura em andamento."""
        with self._trava:
            self._interrompida = True
            desligar(self.sock)

    def close(self):
        with self._trava:
            super().close()


def consultar_salto(url: str, restante: float, *, cancelamento: Cancelamento | None = None) -> tuple[int, str | None]:
    """Um GET sem seguir redirecionamento; devolve o status e o Location."""
    cancelamento = cancelamento or Cancelamento()
    partes = urlsplit(url)
    caminho = (partes.path or "/") + (f"?{partes.query}" if partes.query else "")
    conexao = _ConexaoConferida(partes.hostname, _ip_conferido(partes.hostname), cancelamento.limite(restante))
    try:
        with cancelamento.ao_cancelar(conexao.interromper):
            conexao.request("GET", caminho, headers=_CABECALHOS)
            resposta = conexao.getresponse()
            return resposta.status, resposta.getheader("Location")
    finally:
        conexao.close()


def resolver_compartilhamento(
    endereco: Endereco, consultar: Consulta | None = None, *,
    saltos: int = LIMITE_SALTOS, prazo: float = PRAZO_S, relogio: Callable[[], float] = time.monotonic,
    cancelamento: Cancelamento | None = None,
) -> Endereco:
    """Segue o link até o endereço canônico da mídia, na mesma origem."""
    if not endereco.compartilhamento:
        return endereco
    cancelamento = cancelamento or Cancelamento()
    consultar = consultar or partial(consultar_salto, cancelamento=cancelamento)
    origem = endereco.origem
    nome = nome_com_artigo(origem.nome)
    falha = (f"Não foi possível resolver o link de compartilhamento do {origem.nome}. "
             "Abra o vídeo e copie o endereço direto dele.")
    # Não confiar num Endereco montado à mão: validar antes da primeira conexão.
    atual = identificar(endereco.url, origem.id)
    inicio = relogio()
    visitados = set()
    for _ in range(saltos):
        if not atual.compartilhamento:
            break
        if atual.url in visitados:
            raise ErroExtracao(falha, codigo=CodigoFalha.EXTRATOR)
        visitados.add(atual.url)
        cancelamento.conferir()
        restante = prazo - (relogio() - inicio)
        if restante <= 0:
            raise ErroExtracao(f"O {origem.nome} demorou para resolver o link. Tente novamente.", codigo=CodigoFalha.REDE)
        try:
            with somente_internet():
                status, destino = consultar(atual.url, cancelamento.limite(restante))
        except (OSError, http.client.HTTPException) as erro:
            # Socket desligado pelo cancelamento: não é falha de rede.
            cancelamento.conferir()
            raise ErroExtracao(mensagem(CodigoFalha.REDE, MENSAGENS[CodigoFalha.REDE], nome),
                               codigo=CodigoFalha.REDE) from erro
        cancelamento.conferir()
        if status == 401:
            raise ErroExtracao(mensagem(CodigoFalha.LOGIN, "", nome), codigo=CodigoFalha.LOGIN)
        if status == 403:
            raise ErroExtracao(f"O {origem.nome} recusou o acesso ao link de compartilhamento. "
                               "Abra o vídeo e copie o endereço direto dele.", codigo=CodigoFalha.BLOQUEIO)
        if status not in _REDIRECIONAMENTOS or not destino:
            raise ErroExtracao(falha, codigo=CodigoFalha.EXTRATOR)
        atual = _proximo(atual, destino, origem.id, nome)
    if atual.compartilhamento or atual.id_externo is None or atual.tipo != "video":
        raise ErroExtracao(falha, codigo=CodigoFalha.EXTRATOR)
    return atual


def _proximo(atual: Endereco, destino: str, origem_id: str, nome: str) -> Endereco:
    fora = f"O link de compartilhamento levou a um endereço fora do {atual.origem.nome} ou inseguro."
    try:
        url = urljoin(atual.url, destino.strip())
        caminho = [p for p in urlsplit(url).path.split("/") if p]
    except ValueError as erro:
        raise URLInvalidaError(fora) from erro
    try:
        proximo = identificar(url, origem_id)
    except URLInvalidaError as erro:
        # A página de login fica no próprio domínio; o resto é destino inesperado.
        if caminho and caminho[0].lower() in _LOGIN and _mesmo_host_da_origem(url, atual):
            raise ErroExtracao(mensagem(CodigoFalha.LOGIN, "", nome), codigo=CodigoFalha.LOGIN) from erro
        raise URLInvalidaError(fora) from erro
    return proximo


def _mesmo_host_da_origem(url: str, atual: Endereco) -> bool:
    try:
        partes = urlsplit(url)
        return (partes.scheme == "https" and partes.port in (None, 443) and partes.username is None
                and (partes.hostname or "") in atual.origem.hosts)
    except ValueError:
        return False
