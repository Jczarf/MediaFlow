"""Diagnóstico de dependências locais, sem acesso à origem externa."""
import os
import re
import shutil
from datetime import date
import subprocess

NODE_MINIMO = 22
# Folga para a primeira execução num disco lento: estourar o limite pararia os downloads à toa.
LIMITE_VERIFICACAO_S = 30


def diagnosticar() -> list[str]:
    problemas = []
    for nome in ("ffmpeg", "ffprobe", "node"):
        executavel = shutil.which(nome)
        if executavel is None:
            problemas.append(f"{nome} não encontrado no PATH.")
            continue
        try:
            args = ["-hide_banner", "-encoders"] if nome == "ffmpeg" else (["--version"] if nome == "node" else ["-version"])
            r = subprocess.run(
                [executavel, *args], capture_output=True, text=True, timeout=LIMITE_VERIFICACAO_S, check=True,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            if nome == "ffmpeg" and "libmp3lame" not in r.stdout:
                problemas.append("FFmpeg sem encoder libmp3lame.")
            if nome == "node":
                versao = re.fullmatch(r"v(\d+)\.\d+\.\d+(?:[-+].+)?", r.stdout.strip())
                if versao is None or int(versao[1]) < NODE_MINIMO:
                    problemas.append(f"Node.js {NODE_MINIMO} ou mais recente é necessário para consultar o YouTube.")
        except (OSError, subprocess.SubprocessError):
            problemas.append(f"{nome} não pôde ser executado.")
    return problemas


# O YouTube muda com frequência e o yt-dlp acompanha em lançamentos de poucas
# semanas; acima deste prazo, falhas do extrator tornam-se prováveis.
DIAS_YTDLP_DESATUALIZADO = 60
COMANDO_ATUALIZAR_YTDLP = 'python -m pip install -U "yt-dlp[default]"'


def versao_ytdlp() -> str:
    from yt_dlp.version import __version__
    return __version__


def data_versao(versao: str):
    """Versões do yt-dlp são datas (AAAA.MM.DD, com sufixo opcional de nightly)."""
    try:
        ano, mes, dia = (int(parte) for parte in versao.split(".")[:3])
        return date(ano, mes, dia)
    except (ValueError, TypeError):
        return None


def avisos(hoje: date | None = None) -> list[dict]:
    """Situações que não impedem downloads, mas pedem ação do usuário."""
    versao = versao_ytdlp()
    publicada = data_versao(versao)
    hoje = hoje or date.today()
    if os.environ.get("MEDIAFLOW_PACOTE_NATIVO") == "1":
        comando, atualizacao = None, " Instale uma versão mais recente do pacote do MediaFlow."
    elif os.environ.get("MEDIAFLOW_APPIMAGE") == "1":
        comando, atualizacao = None, " Baixe uma versão mais recente do AppImage."
    else:
        comando, atualizacao = COMANDO_ATUALIZAR_YTDLP, ""
    if publicada is None:
        return [{"codigo": "ytdlp_versao_desconhecida",
                 "mensagem": f"Versão do yt-dlp não reconhecida ({versao}); verifique se está atualizado." + atualizacao,
                 "comando": comando}]
    idade = (hoje - publicada).days
    if idade > DIAS_YTDLP_DESATUALIZADO:
        return [{"codigo": "ytdlp_desatualizado",
                 "mensagem": f"yt-dlp {versao} foi publicado há {idade} dias. "
                             "Atualize para evitar falhas causadas por mudanças no YouTube." + atualizacao,
                 "comando": comando}]
    return []


# Abaixo disto, um único vídeo em 1080p (frequentemente > 1 GB) pode não caber.
ESPACO_BAIXO_BYTES = 2 * 1000**3


def _formatar_bytes(valor: int) -> str:
    for unidade in ("B", "KB", "MB", "GB", "TB"):
        if valor < 1000 or unidade == "TB":
            return f"{valor:.1f} {unidade}".replace(".", ",").replace(",0 ", " ")
        valor /= 1000
    return ""


def aviso_espaco(destino) -> list[dict]:
    """Espaço livre baixo no destino: aviso antes que um download falhe."""
    try:
        livre = shutil.disk_usage(destino).free
    except OSError:
        return []
    if livre >= ESPACO_BAIXO_BYTES:
        return []
    return [{"codigo": "espaco_baixo",
             "mensagem": f"Restam {_formatar_bytes(livre)} livres na pasta de downloads. "
                         "Libere espaço ou escolha outra pasta em Configurações.",
             "comando": None}]


def aviso_lista(isoladas: list, destino) -> list[dict]:
    """A lista de downloads estava danificada e foi guardada à parte ao abrir."""
    if not isoladas:
        return []
    return [{"codigo": "lista_refeita",
             "mensagem": "A lista de downloads estava danificada e começou de novo. Nenhum vídeo ou áudio foi apagado: "
                         f"os arquivos continuam em {destino}. A lista antiga foi guardada como {isoladas[-1].name}.",
             "comando": None}]
