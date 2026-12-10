"""Aviso de versão nova: consulta as releases públicas e lembra a decisão da pessoa.

Nada é baixado nem instalado aqui. A consulta só acontece depois do aceite dos
termos, uma vez por execução do servidor local, e uma falha nunca atrapalha o uso: sem
resposta, vale o que já se sabia. O endereço do arquivo é montado a partir do
repositório oficial e do nome esperado, e não copiado da resposta.
"""

import json
import logging
import os
import re
import ssl
import sys
from concurrent.futures import Future
from datetime import UTC, datetime, timedelta
from http.client import HTTPException
from pathlib import Path
from threading import Lock
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, HTTPSHandler, Request, build_opener

import certifi

from mediaflow import __version__
from mediaflow.services.infraestrutura.apresentacao import links_oficiais
from mediaflow.services.infraestrutura.privado import gravar_json, ler_json

logger = logging.getLogger("mediaflow.atualizacao")

LEMBRETE = timedelta(days=7)
# Baixou e continua na versão antiga: a instalação provavelmente ficou pela metade.
LEMBRETE_BAIXADA = timedelta(days=1)
TEMPO_LIMITE_S = 10
TAMANHO_MAXIMO = 4 * 1024 * 1024
MAXIMO_DESTAQUES = 6
MAXIMO_TEXTO = 180

_TAG = re.compile(r"computador-v(\d{1,4}\.\d{1,4}\.\d{1,4})")
_VERSAO = re.compile(r"\d{1,4}\.\d{1,4}\.\d{1,4}")
_ARQUIVOS = {
    "windows": r"(?:MediaFlow-Windows|MediaFlow-{v}-windows-x86_64-Setup)\.exe",
    "rpm": r"mediaflow-{v}-\d{{1,3}}\.x86_64\.rpm",
    "deb": r"mediaflow_{v}-\d{{1,3}}_amd64\.deb",
    "appimage": r"MediaFlow-{v}-linux-x86_64\.AppImage",
}


class FalhaVerificacao(Exception):
    """Motivo, em português, para mostrar a quem pediu a verificação."""


def numeros(versao: str) -> tuple[int, ...] | None:
    return tuple(map(int, versao.split("."))) if isinstance(versao, str) and _VERSAO.fullmatch(versao) else None


def formato_instalado() -> str:
    """Como este MediaFlow foi instalado; "fonte" não tem um arquivo único para baixar."""
    if sys.platform == "win32":
        return "windows"
    if os.environ.get("MEDIAFLOW_PACOTE_NATIVO") == "1":
        try:
            sistema = Path("/etc/os-release").read_text(encoding="utf-8", errors="replace")
        except OSError:
            return "fonte"
        familia = " ".join(re.findall(r'^ID(?:_LIKE)?="?([^"\n]*)"?$', sistema, re.M)).split()
        if {"debian", "ubuntu"} & set(familia):
            return "deb"
        return "rpm" if {"fedora", "rhel", "suse", "opensuse"} & set(familia) else "fonte"
    return "appimage" if os.environ.get("MEDIAFLOW_APPIMAGE") == "1" else "fonte"


def destaques(notas) -> list[str]:
    """Itens da seção "Destaques" das notas, como texto simples."""
    if not isinstance(notas, str):
        return []
    secao = re.search(r"^## Destaques\s*$(.*?)(?=^## |^<details|\Z)", notas.replace("\r\n", "\n"), re.M | re.S)
    itens: list[str] = []
    for linha in (secao[1] if secao else "").split("\n"):
        if linha.startswith(("- ", "* ")):
            itens.append(linha[2:].strip())
        elif itens and linha.startswith("  ") and linha.strip():
            itens[-1] += " " + linha.strip()
    limpos = []
    for item in itens:
        item = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", item)
        item = re.sub(r"[*`<>]", "", item).strip()
        if item:
            limpos.append(item if len(item) <= MAXIMO_TEXTO else item[:MAXIMO_TEXTO - 1].rstrip() + "…")
    return limpos[:MAXIMO_DESTAQUES]


def mais_nova(releases, atual: str) -> dict | None:
    """A maior versão publicada do computador, se for mais nova do que a instalada."""
    if not isinstance(releases, list):
        raise FalhaVerificacao("A resposta do GitHub não pôde ser lida. Tente mais tarde.")
    melhor, escolhida = numeros(atual), None
    for release in releases:
        if not isinstance(release, dict) or release.get("draft") is not False or release.get("prerelease") is not False:
            continue
        tag = _TAG.fullmatch(release.get("tag_name") or "") if isinstance(release.get("tag_name"), str) else None
        if tag and melhor is not None and numeros(tag[1]) > melhor:
            melhor, escolhida = numeros(tag[1]), (tag[1], release)
    if escolhida is None:
        return None
    versao, release = escolhida
    arquivos = {}
    anexos = release.get("assets")
    for anexo in anexos if isinstance(anexos, list) else []:
        if not isinstance(anexo, dict) or anexo.get("state") != "uploaded" or not isinstance(anexo.get("name"), str):
            continue
        tamanho = anexo.get("size")
        for formato, padrao in _ARQUIVOS.items():
            if re.fullmatch(padrao.format(v=re.escape(versao)), anexo["name"]):
                if formato == "windows" and arquivos.get(formato, {}).get("nome") == "MediaFlow-Windows.exe":
                    continue
                arquivos[formato] = {"nome": anexo["name"],
                                     "bytes": tamanho if isinstance(tamanho, int) and tamanho > 0 else None}
    publicada = release.get("published_at")
    return {"versao": versao, "publicada": publicada if isinstance(publicada, str) and _instante(publicada) else None,
            "destaques": destaques(release.get("body")), "arquivos": arquivos}


def _instante(valor):
    if not isinstance(valor, str):
        return None
    try:
        data = datetime.fromisoformat(valor)
    except ValueError:
        return None
    return data if data.tzinfo else None


class _SomenteGitHub(HTTPRedirectHandler):
    """O repositório pode mudar de nome; fora da API do GitHub, o desvio é recusado."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        destino = urlsplit(newurl)
        if destino.scheme != "https" or destino.netloc != "api.github.com":
            raise FalhaVerificacao("O GitHub respondeu de um endereço inesperado.")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def buscar(url: str) -> bytes:
    pedido = Request(url, headers={"Accept": "application/vnd.github+json", "User-Agent": "MediaFlow"})
    contexto = ssl.create_default_context(cafile=certifi.where())
    with build_opener(HTTPSHandler(context=contexto), _SomenteGitHub).open(pedido, timeout=TEMPO_LIMITE_S) as resposta:
        corpo = resposta.read(TAMANHO_MAXIMO + 1)
    if len(corpo) > TAMANHO_MAXIMO:
        raise FalhaVerificacao("A resposta do GitHub não pôde ser lida. Tente mais tarde.")
    return corpo


class Atualizacoes:
    def __init__(self, diretorio: Path, *, buscar=None, agora=lambda: datetime.now(UTC), atual=__version__, formato=None):
        self._arquivo = diretorio / "atualizacao.json"
        self._buscar = buscar
        self._agora = agora
        self._atual = atual
        self._formato = formato or formato_instalado()
        self._repositorio = links_oficiais()["repositorio"]
        self._lock = Lock()
        self._consulta: Future[str | None] | None = None
        self._tentativa_automatica = False
        self._dados = self._carregar()

    def _carregar(self):
        """O arquivo é local e alterável: cada campo só vale se tiver a forma esperada."""
        lido = ler_json(self._arquivo)
        dados = {"ativada": lido.get("ativada") is not False}
        for chave in ("verificado_em", "lembrar_em"):
            if _instante(lido.get(chave)):
                dados[chave] = lido[chave]
        for chave in ("lembrar_versao", "ignorada", "baixada"):
            if numeros(lido.get(chave)):
                dados[chave] = lido[chave]
        novidade = lido.get("novidade")
        if isinstance(novidade, dict) and numeros(novidade.get("versao")):
            itens, arquivos = novidade.get("destaques"), novidade.get("arquivos")
            versao = re.escape(novidade["versao"])
            dados["novidade"] = {
                "versao": novidade["versao"],
                "publicada": novidade.get("publicada") if _instante(novidade.get("publicada")) else None,
                "destaques": [i[:MAXIMO_TEXTO] for i in itens if isinstance(i, str)][:MAXIMO_DESTAQUES]
                if isinstance(itens, list) else [],
                "arquivos": {f: {"nome": a["nome"], "bytes": a["bytes"] if type(a.get("bytes")) is int else None}
                             for f, a in arquivos.items()
                             if f in _ARQUIVOS and isinstance(a, dict) and isinstance(a.get("nome"), str)
                             and re.fullmatch(_ARQUIVOS[f].format(v=versao), a["nome"])}
                if isinstance(arquivos, dict) else {},
            }
        return dados

    def _salvar(self, **mudancas):
        """Aplica em memória e grava; sem gravação, vale até fechar o programa."""
        dados = {chave: valor for chave, valor in {**self._dados, **mudancas}.items() if valor is not None}
        self._dados = dados
        try:
            gravar_json(self._arquivo, dados)
        except (OSError, ValueError):
            logger.warning("Não foi possível gravar a preferência de atualização.")
            return False
        return True

    def _novidade(self):
        novidade = self._dados.get("novidade")
        # Depois de atualizar (ou voltar a uma versão), a comparação é sempre com a instalada.
        if not novidade or numeros(self._atual) is None or numeros(novidade["versao"]) <= numeros(self._atual):
            return None
        return novidade

    def estado(self) -> dict:
        with self._lock:
            dados, novidade, agora = self._dados, self._novidade(), self._agora()
            resposta = {"ativada": dados["ativada"], "atual": self._atual, "formato": self._formato,
                        "verificado_em": dados.get("verificado_em"), "novidade": None, "mostrar": False}
            if novidade is None or self._repositorio is None:
                return resposta
            versao = novidade["versao"]
            tag = f"computador-v{versao}"
            arquivo = novidade["arquivos"].get(self._formato)
            lembrar = _instante(dados.get("lembrar_em")) if dados.get("lembrar_versao") == versao else None
            # Um relógio adiantado e depois corrigido não pode calar o aviso para sempre.
            calado = lembrar is not None and agora < lembrar <= agora + LEMBRETE
            resposta["novidade"] = {
                "versao": versao, "publicada": novidade["publicada"], "destaques": novidade["destaques"],
                "bytes": arquivo["bytes"] if arquivo else None,
                "arquivo": f"{self._repositorio}/releases/download/{tag}/{arquivo['nome']}" if arquivo else None,
                "pagina": f"{self._repositorio}/releases/tag/{tag}",
                # Chave legada: tentativa de abrir o pacote, sem confirmação de download.
                "baixada": arquivo is not None and dados.get("baixada") == versao, "ignorada": dados.get("ignorada") == versao,
            }
            resposta["mostrar"] = dados["ativada"] and dados.get("ignorada") != versao and not calado
            return resposta

    def verificar(self, *, manual: bool = False) -> dict:
        """Compartilha a consulta em andamento e entrega o aviso automático uma vez."""
        with self._lock:
            if manual or (self._dados["ativada"] and not self._tentativa_automatica):
                if not manual:
                    self._tentativa_automatica = True
                consulta = self._consulta
                iniciar = consulta is None
                if iniciar:
                    consulta = self._consulta = Future()
            else:
                consulta = None
                iniciar = False

        if iniciar:
            try:
                novidade = mais_nova(self._consultar(), self._atual)
                with self._lock:
                    self._salvar(novidade=novidade, verificado_em=self._agora().isoformat(timespec="seconds"))
            except Exception as erro:
                with self._lock:
                    self._consulta = None
                    consulta.set_exception(erro)
            else:
                with self._lock:
                    self._consulta = None
                    consulta.set_result(novidade["versao"] if novidade else None)

        confirmada = None
        if consulta is not None:
            try:
                confirmada = consulta.result()
            except FalhaVerificacao:
                if manual:
                    raise

        estado = self.estado()
        if not manual and estado["mostrar"] and estado["novidade"]["versao"] == confirmada:
            estado["abrir_automaticamente"] = True
        return estado

    def _consultar(self):
        if self._repositorio is None:
            raise FalhaVerificacao("Esta cópia do MediaFlow não tem um repositório oficial configurado.")
        caminho = urlsplit(self._repositorio).path
        try:
            return json.loads((self._buscar or buscar)(f"https://api.github.com/repos{caminho}/releases?per_page=30"))
        except FalhaVerificacao:
            raise
        except HTTPError as erro:
            logger.info("Verificação de versão: o GitHub respondeu %s.", erro.code)
            if erro.code in (403, 429):
                raise FalhaVerificacao("O GitHub limitou as consultas desta rede. Tente daqui a uma hora.") from erro
            if erro.code == 404:
                raise FalhaVerificacao("A página de versões do MediaFlow não está disponível agora.") from erro
            raise FalhaVerificacao("O GitHub está com problemas. Tente mais tarde.") from erro
        except (ValueError, RecursionError) as erro:
            raise FalhaVerificacao("A resposta do GitHub não pôde ser lida. Tente mais tarde.") from erro
        except (OSError, HTTPException) as erro:
            logger.info("Verificação de versão sem resposta: %s.", type(erro).__name__)
            raise FalhaVerificacao("Não foi possível conectar ao GitHub. Verifique a internet e tente novamente.") from erro

    def decidir(self, acao: str, versao: str | None = None) -> dict:
        with self._lock:
            if acao in ("ativar", "desativar"):
                anterior = self._dados["ativada"]
                if not self._salvar(ativada=acao == "ativar"):
                    self._dados["ativada"] = anterior
                    raise OSError("preferência não gravada")
            elif (novidade := self._novidade()) is not None and novidade["versao"] == versao:
                agora = self._agora()
                # A página da release, sem pacote compatível, não registra tentativa de baixar.
                if acao == "baixar" and self._formato not in novidade["arquivos"]:
                    acao = "adiar"
                prazo = LEMBRETE_BAIXADA if acao == "baixar" else LEMBRETE
                mudancas = {"lembrar_versao": versao, "lembrar_em": (agora + prazo).isoformat(timespec="seconds")}
                if acao == "ignorar":
                    mudancas["ignorada"] = versao
                elif acao == "baixar":
                    # O link foi acionado: a versão deixa de estar ignorada.
                    mudancas.update(baixada=versao, ignorada=None)
                self._salvar(**mudancas)
        return self.estado()
