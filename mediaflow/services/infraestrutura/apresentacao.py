"""Documentos da distribuição oficial e decisões locais do perfil."""

import hashlib
import json
import os
import re
from dataclasses import dataclass
from datetime import UTC, datetime
from pathlib import Path
from tempfile import NamedTemporaryFile
from threading import Lock

from mediaflow.services.infraestrutura.privado import caminho_redirecionado, proteger_arquivo

DOCUMENTOS = Path(__file__).resolve().parents[2] / "documentos"
LINKS = {
    "desenvolvedor": r"https://github\.com/[A-Za-z0-9-]+",
    "repositorio": r"https://github\.com/[A-Za-z0-9-]+/[A-Za-z0-9_][A-Za-z0-9_.-]*",
    "apoio": r"https://github\.com/sponsors/[A-Za-z0-9-]+",
}


@dataclass(frozen=True)
class DocumentoTermos:
    versao: str
    sha256: str
    texto: str

    @classmethod
    def carregar(cls):
        documento = cls(**json.loads((DOCUMENTOS / "termos.json").read_text(encoding="utf-8")))
        if hashlib.sha256(documento.texto.encode()).hexdigest() != documento.sha256:
            raise ValueError("Documento de termos inválido.")
        return documento


def links_oficiais():
    try:
        dados = json.loads((DOCUMENTOS / "links-oficiais.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        dados = None
    links = dict.fromkeys(LINKS)
    if isinstance(dados, dict):
        for chave, padrao in LINKS.items():
            url = dados.get(chave)
            if isinstance(url, str) and re.fullmatch(padrao, url):
                links[chave] = url
    return links


class DocumentoDesatualizado(ValueError):
    pass


class ApresentacaoLocal:
    def __init__(self, diretorio: Path):
        self.documento = DocumentoTermos.carregar()
        self._aceite = diretorio / "aceite-termos.json"
        self._sobre = diretorio / "preferencia-sobre.json"
        self._lock = Lock()
        self._aceito = self._registro_valido()
        self._ocultar_sobre = self._ler(self._sobre).get("ocultar") is True

    @property
    def aceito(self):
        with self._lock:
            return self._aceito

    @property
    def ocultar_sobre(self):
        with self._lock:
            return self._ocultar_sobre

    @staticmethod
    def _ler(arquivo):
        try:
            if not caminho_redirecionado(arquivo):
                dado = json.loads(arquivo.read_text(encoding="utf-8"))
                if isinstance(dado, dict):
                    return dado
        except (ValueError, OSError):
            pass
        return {}

    def _registro_valido(self):
        dados = self._ler(self._aceite)
        instante = dados.get("aceito_em")
        if not isinstance(instante, str):
            return False
        try:
            data = datetime.fromisoformat(instante)
        except ValueError:
            return False
        return (data.tzinfo == UTC and dados.get("versao") == self.documento.versao
                and dados.get("sha256") == self.documento.sha256)

    @staticmethod
    def _gravar(arquivo, dados):
        temporario = None
        try:
            with NamedTemporaryFile(mode="w", encoding="utf-8", dir=arquivo.parent,
                                    prefix=".apresentacao-", delete=False) as f:
                temporario = Path(f.name)
                json.dump(dados, f)
                f.flush()
                os.fsync(f.fileno())
            proteger_arquivo(temporario)
            temporario.replace(arquivo)
        finally:
            if temporario is not None:
                temporario.unlink(missing_ok=True)

    def aceitar(self, versao, sha256):
        if (versao, sha256) != (self.documento.versao, self.documento.sha256):
            raise DocumentoDesatualizado("Os termos mudaram. Reabra o aplicativo e leia a versão atual.")
        with self._lock:
            if not self._aceito:
                self._gravar(self._aceite, {"versao": versao, "sha256": sha256,
                                         "aceito_em": datetime.now(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")})
                self._aceito = True

    def salvar_sobre(self, ocultar):
        with self._lock:
            self._gravar(self._sobre, {"ocultar": ocultar})
            self._ocultar_sobre = ocultar
