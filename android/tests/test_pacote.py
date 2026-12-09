"""Conferência dos arquivos distribuídos no APK e no pacote de fontes."""

import importlib.util
import io
import tarfile
import zipfile
from pathlib import Path

import pytest

CAMINHO = Path(__file__).resolve().parents[2] / "packaging/android/conferir-pacote.py"
especificacao = importlib.util.spec_from_file_location("conferir_pacote", CAMINHO)
verificador = importlib.util.module_from_spec(especificacao)
especificacao.loader.exec_module(verificador)


@pytest.fixture
def pacote(tmp_path):
    raiz = tmp_path / "repo"
    fontes, apk = {}, {}

    def gravar(nome, dados):
        caminho = raiz / nome
        caminho.parent.mkdir(parents=True, exist_ok=True)
        caminho.write_bytes(dados)

    for i, nome in enumerate(verificador.RECEITAS):
        dados = b"receita"
        if i:
            arquivo = f"fonte{i}.tar.gz"
            fontes[f"fontes/{arquivo}"] = dados
            dados = f"{verificador.soma(dados)} {arquivo} https://example.invalid/{arquivo}\n".encode()
        gravar(nome, dados)
        fontes[nome] = dados
    for nome in verificador.LICENCAS_NATIVAS:
        fontes[f"licencas/{nome}"] = apk[f"assets/{nome}"] = nome.encode()
    nome = "TERCEIROS.txt"
    gravar(f"android/app/src/main/assets/licencas/{nome}", b"avisos")
    apk[f"assets/licencas/{nome}"] = b"avisos"
    for nome in verificador.DOCUMENTOS:
        gravar(f"desktop/src/mediaflow/documentos/{nome}", nome.encode())
        apk[f"assets/documentos/{nome}"] = nome.encode()
    hashes = []
    for nome in verificador.BINARIOS:
        dados = nome.encode()
        apk[f"lib/{nome}"] = dados
        hashes.append(f"{verificador.soma(dados)}  {nome}\n")
    fontes["BINARIOS.sha256"] = "".join(hashes).encode()
    return raiz, apk, fontes


def conferir(pacote):
    raiz, apk, fontes = pacote
    a, f = io.BytesIO(), io.BytesIO()
    with zipfile.ZipFile(a, "w") as z:
        for nome, dados in apk.items():
            z.writestr(nome, dados)
    with tarfile.open(fileobj=f, mode="w:gz") as t:
        for nome, dados in fontes.items():
            membro = tarfile.TarInfo("fontes-motor/" + nome)
            membro.size = len(dados)
            t.addfile(membro, io.BytesIO(dados))
    a.seek(0)
    f.seek(0)
    # A interface do verificador recebe caminhos de arquivos.
    arq_apk, arq_fontes = raiz / "teste.apk", raiz / "fontes.tar.gz"
    arq_apk.write_bytes(a.read())
    arq_fontes.write_bytes(f.read())
    verificador.conferir(arq_apk, arq_fontes, raiz)


def test_pacote_correspondente(pacote):
    conferir(pacote)


@pytest.mark.parametrize("indice,nome", [
    (1, "assets/FFmpeg-LGPL-2.1"),
    (1, "lib/arm64-v8a/libmf_ffmpeg.so"),
    (2, "fontes/fonte1.tar.gz"),
    (2, "packaging/android/compilar-midias.sh"),
    (1, "assets/documentos/termos.json"),
])
def test_recusa_conteudo_divergente(pacote, indice, nome):
    pacote[indice][nome] = b"divergente"
    with pytest.raises(ValueError, match="divergente"):
        conferir(pacote)


def test_recusa_licenca_ausente(pacote):
    del pacote[1]["assets/LAME-LGPL"]
    with pytest.raises(KeyError):
        conferir(pacote)
