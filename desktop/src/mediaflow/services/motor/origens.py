"""Origens de mídia aceitas e validação dos endereços.

A lista é fechada. Cada origem declara os hosts aceitos, as formas de
endereço, os extratores do yt-dlp que podem tratá-las e os hosts de onde vêm
fluxos e miniaturas. Um endereço só chega ao yt-dlp depois de reconhecido
aqui, já na forma canônica, e o yt-dlp roda restrito aos extratores da
origem: o extrator genérico nunca é habilitado, para que o MediaFlow não
vire um cliente HTTP para endereços arbitrários (inclusive da rede local).

Para acrescentar uma origem, veja docs/engenharia/arquitetura.md, "Novas origens".
"""

import re
from dataclasses import dataclass
from typing import Literal
from urllib.parse import parse_qs, urlsplit

from mediaflow.exceptions import URLInvalidaError

TipoEndereco = Literal["video", "playlist", "video_em_playlist"]


@dataclass(frozen=True)
class Origem:
    id: str
    nome: str
    hosts: frozenset[str]
    # Nomes de extratores do yt-dlp (IE_NAME), comparados por fullmatch sem caixa.
    extratores: tuple[str, ...]
    # Sufixos de domínio aceitos para fluxos de mídia e miniaturas.
    hosts_midia: tuple[str, ...]
    hosts_miniatura: tuple[str, ...]
    instrucao: str
    exemplo: str
    playlists: bool = False
    # A faixa só de áudio informada pelo extrator é a da própria mídia.
    audio_separado: bool = True
    # O id devolvido pelo extrator é o mesmo da URL canônica: um destino com
    # outro id é outra mídia.
    id_conferido: bool = False


ORIGENS: dict[str, Origem] = {o.id: o for o in (
    Origem(
        id="youtube", nome="YouTube",
        hosts=frozenset({"youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be"}),
        extratores=("youtube", "youtube:tab", "youtubeytbe"),
        hosts_midia=("googlevideo.com",),
        hosts_miniatura=("ytimg.com", "img.youtube.com"),
        instrucao="Cole o link de um vídeo, Short ou playlist.",
        exemplo="https://www.youtube.com/watch?v=…",
        playlists=True,
        id_conferido=True,
    ),
    Origem(
        id="instagram", nome="Instagram",
        hosts=frozenset({"instagram.com", "www.instagram.com"}),
        extratores=("instagram",),
        hosts_midia=("cdninstagram.com", "fbcdn.net"),
        hosts_miniatura=("cdninstagram.com", "fbcdn.net"),
        instrucao="Cole o link de um Reel ou publicação em vídeo.",
        exemplo="https://www.instagram.com/reel/…",
    ),
    Origem(
        id="tiktok", nome="TikTok",
        hosts=frozenset({"tiktok.com", "www.tiktok.com", "m.tiktok.com", "vm.tiktok.com", "vt.tiktok.com"}),
        extratores=("tiktok", r"vm\.tiktok"),
        hosts_midia=("tiktok.com", "tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com", "tiktokv.com"),
        hosts_miniatura=("tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com"),
        instrucao="Cole o link de um vídeo do TikTok.",
        exemplo="https://www.tiktok.com/@perfil/video/…",
        # É a música associada à publicação (music.playUrl), que pode não ter a fala.
        audio_separado=False,
        id_conferido=True,
    ),
    Origem(
        id="facebook", nome="Facebook",
        hosts=frozenset({"facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com"}),
        extratores=("facebook", "facebook:reel"),
        hosts_midia=("fbcdn.net",),
        hosts_miniatura=("fbcdn.net",),
        instrucao="Cole o link de um vídeo ou Reel.",
        exemplo="https://www.facebook.com/reel/…",
    ),
    Origem(
        id="twitter", nome="X",
        hosts=frozenset({"x.com", "www.x.com", "mobile.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com"}),
        extratores=("twitter", "twitter:card"),
        hosts_midia=("twimg.com",),
        hosts_miniatura=("twimg.com",),
        instrucao="Cole o link de uma publicação com vídeo.",
        exemplo="https://x.com/perfil/status/…",
    ),
)}

# Encurtadores que só o extrator genérico resolveria.
_SEM_SUPORTE = {
    "t.co": ("twitter", "Links t.co podem levar a qualquer site. Abra a publicação e copie o endereço x.com/…/status/…."),
}
# Hosts usados só em links de compartilhamento, resolvidos por `compartilhamento.py`.
# Não entram em `Origem.hosts`: o destino de uma extração nunca é um deles.
_HOSTS_COMPARTILHAMENTO = {"fb.watch": "facebook"}

_ID_YOUTUBE = re.compile(r"[A-Za-z0-9_-]{11}")
_LISTA_YOUTUBE = re.compile(r"[A-Za-z0-9_-]{12,64}")
# Playlists criadas por pessoas (PL) e álbuns do YouTube Music (OLAK5uy_).
# Mixes (RD), "Gostei" (LL), "Assistir mais tarde" (WL) e envios de canal
# (UU) são automáticos, privados ou equivalem a baixar um canal inteiro;
# `_nao_suportado` explica cada caso ao usuário.
_PREFIXOS_LISTA = ("PL", "OLAK5uy_")
_ID_INSTAGRAM = re.compile(r"[A-Za-z0-9_-]{5,64}")
_ID_NUMERICO = re.compile(r"[0-9]{5,25}")
_CODIGO_CURTO = re.compile(r"[A-Za-z0-9]{5,20}")
_USUARIO = re.compile(r"[A-Za-z0-9_.-]{1,64}")
_CODIGO_FACEBOOK = re.compile(r"[A-Za-z0-9_-]{3,64}")


@dataclass(frozen=True)
class Endereco:
    origem: Origem
    tipo: TipoEndereco
    # Vídeo: endereço canônico da mídia; playlist: endereço canônico da playlist.
    url: str
    id_externo: str | None
    url_playlist: str | None = None
    id_playlist: str | None = None
    # Link oficial de compartilhamento: precisa ser resolvido antes de chegar
    # ao yt-dlp (veja compartilhamento.py). A fila nunca guarda um destes.
    compartilhamento: bool = False


class OrigemDivergente(URLInvalidaError):
    """O endereço é de outra origem suportada, não da que foi escolhida."""

    def __init__(self, origem: Origem):
        super().__init__(f"Este link pertence ao {origem.nome}." if origem.id != "twitter"
                         else "Este link pertence ao X.")
        self.origem = origem


def host_permitido(host: str | None, sufixos: tuple[str, ...]) -> bool:
    if not host:
        return False
    host = host.lower().rstrip(".")
    return any(host == s or host.endswith("." + s) for s in sufixos)


def origem_por_id(identificador: str) -> Origem:
    try:
        return ORIGENS[identificador]
    except KeyError:
        raise URLInvalidaError("Origem não suportada.") from None


def _partes(url: str):
    if not isinstance(url, str) or len(url) > 2048:
        raise URLInvalidaError("URL inválida.")
    try:
        partes = urlsplit(url.strip())
        porta = partes.port
    except ValueError as erro:
        raise URLInvalidaError("URL malformada.") from erro
    if partes.scheme != "https":
        raise URLInvalidaError("A URL deve utilizar HTTPS.")
    host = (partes.hostname or "").rstrip(".")
    # Usuário, senha e portas fora do padrão não aparecem em links legítimos.
    if partes.username is not None or partes.password is not None or porta not in (None, 443):
        raise URLInvalidaError("URL com credenciais ou porta não é aceita.")
    if not host or not host.isascii():
        raise URLInvalidaError("Endereço sem domínio válido.")
    return partes, host.lower()


def origem_do_host(host: str) -> Origem | None:
    return next((o for o in ORIGENS.values() if host in o.hosts), None)


def identificar(url: str, origem_esperada: str | None = None) -> Endereco:
    """Reconhece a origem e a forma do endereço e devolve a versão canônica.

    Com `origem_esperada`, um endereço de outra origem suportada levanta
    `OrigemDivergente`, para a interface oferecer a troca.
    """
    partes, host = _partes(url)
    if host in _SEM_SUPORTE:
        _, mensagem = _SEM_SUPORTE[host]
        raise URLInvalidaError(mensagem)
    origem = origem_do_host(host) or ORIGENS.get(_HOSTS_COMPARTILHAMENTO.get(host, ""))
    if origem is None:
        raise URLInvalidaError("Endereço de um site não suportado pelo MediaFlow.")
    if origem_esperada is not None and origem.id != origem_esperada:
        origem_por_id(origem_esperada)
        raise OrigemDivergente(origem)
    caminho = [p for p in partes.path.split("/") if p]
    consulta = parse_qs(partes.query, keep_blank_values=True)
    endereco = _CANONICOS[origem.id](origem, host, caminho, consulta)
    if endereco is None:
        # Conteúdo legítimo fora do escopo (Mix, canal, perfil) recebe uma
        # explicação própria; o resto é endereço que o MediaFlow não reconhece.
        raise URLInvalidaError(_nao_suportado(origem, caminho, consulta) or _MENSAGEM_FORMA[origem.id])
    return endereco


def _unico(consulta: dict, chave: str) -> str | None:
    valores = consulta.get(chave, [])
    return valores[0] if len(valores) == 1 else None


def _youtube(origem, host, caminho, consulta):
    lista = _unico(consulta, "list")
    if lista is not None and not (_LISTA_YOUTUBE.fullmatch(lista) and lista.startswith(_PREFIXOS_LISTA)):
        lista = None
    if host == "youtu.be":
        video = caminho[0] if len(caminho) == 1 else None
    elif caminho == ["watch"]:
        video = _unico(consulta, "v")
    elif len(caminho) == 2 and caminho[0] == "shorts":
        video = caminho[1]
    elif caminho == ["playlist"]:
        if lista is None:
            return None
        url = f"https://www.youtube.com/playlist?list={lista}"
        return Endereco(origem, "playlist", url, None, url, lista)
    else:
        return None
    if video is None or not _ID_YOUTUBE.fullmatch(video):
        return None
    url = f"https://www.youtube.com/watch?v={video}"
    if lista is None:
        return Endereco(origem, "video", url, video)
    return Endereco(origem, "video_em_playlist", url, video,
                    f"https://www.youtube.com/playlist?list={lista}", lista)


def _instagram(origem, host, caminho, consulta):
    if caminho and caminho[0] == "share":
        # /share/CÓDIGO, /share/reel/CÓDIGO e /share/p/CÓDIGO: o código não é o da mídia.
        if len(caminho) == 2 or (len(caminho) == 3 and caminho[1] in ("reel", "p")):
            if _ID_INSTAGRAM.fullmatch(caminho[-1]):
                return Endereco(origem, "video", f"https://{host}/{'/'.join(caminho)}/", None, compartilhamento=True)
        return None
    if (len(caminho) == 3 and _USUARIO.fullmatch(caminho[0])
            and caminho[0].lower() not in _RESERVADOS["instagram"]):
        caminho = caminho[1:]
    if len(caminho) != 2 or caminho[0] not in ("reel", "reels", "p", "tv"):
        return None
    tipo, codigo = caminho
    if not _ID_INSTAGRAM.fullmatch(codigo):
        return None
    tipo = "reel" if tipo == "reels" else tipo
    return Endereco(origem, "video", f"https://www.instagram.com/{tipo}/{codigo}/", codigo)


def _tiktok(origem, host, caminho, consulta):
    if host in ("vm.tiktok.com", "vt.tiktok.com"):
        # Link curto oficial: o identificador só aparece depois do redirecionamento,
        # que o extrator vm.tiktok resolve; o destino é conferido após a extração.
        if len(caminho) == 1 and _CODIGO_CURTO.fullmatch(caminho[0]):
            return Endereco(origem, "video", f"https://{host}/{caminho[0]}/", None)
        return None
    if len(caminho) == 2 and caminho[0] == "t" and _CODIGO_CURTO.fullmatch(caminho[1]):
        # Mesmo link curto no domínio principal; o extrator vm.tiktok só aceita o www.
        return Endereco(origem, "video", f"https://www.tiktok.com/t/{caminho[1]}/", None)
    if (len(caminho) == 3 and caminho[0].startswith("@") and _USUARIO.fullmatch(caminho[0][1:])
            and caminho[1] == "video" and _ID_NUMERICO.fullmatch(caminho[2])):
        return Endereco(origem, "video", f"https://www.tiktok.com/{caminho[0]}/video/{caminho[2]}", caminho[2])
    return None


def _facebook(origem, host, caminho, consulta):
    if host == "fb.watch":
        if len(caminho) == 1 and _CODIGO_FACEBOOK.fullmatch(caminho[0]):
            return Endereco(origem, "video", f"https://fb.watch/{caminho[0]}/", None, compartilhamento=True)
        return None
    if (len(caminho) == 3 and caminho[0] == "share" and caminho[1] in ("r", "v")
            and _CODIGO_FACEBOOK.fullmatch(caminho[2])):
        return Endereco(origem, "video", f"https://{host}/share/{caminho[1]}/{caminho[2]}/", None, compartilhamento=True)
    video = None
    if len(caminho) == 2 and caminho[0] == "reel" and _ID_NUMERICO.fullmatch(caminho[1]):
        return Endereco(origem, "video", f"https://www.facebook.com/reel/{caminho[1]}", caminho[1])
    if caminho in (["watch"], ["video.php"]):
        video = _unico(consulta, "v")
    elif len(caminho) in (3, 4) and caminho[1] == "videos":
        video = caminho[-1]
    if video is None or not _ID_NUMERICO.fullmatch(video):
        return None
    return Endereco(origem, "video", f"https://www.facebook.com/watch/?v={video}", video)


def _twitter(origem, host, caminho, consulta):
    # /perfil/status/ID/video/1 aponta para a mesma publicação.
    if len(caminho) == 5 and caminho[1] == "status" and caminho[3] in ("video", "photo"):
        caminho = caminho[:3]
    if len(caminho) == 4 and caminho[:3] == ["i", "web", "status"]:
        caminho = ["i", "status", caminho[3]]
    if len(caminho) != 3 or caminho[1] != "status" or not _ID_NUMERICO.fullmatch(caminho[2]):
        return None
    if caminho[0] != "i" and not _USUARIO.fullmatch(caminho[0]):
        return None
    return Endereco(origem, "video", f"https://x.com/i/status/{caminho[2]}", caminho[2])


_CANONICOS = {
    "youtube": _youtube, "instagram": _instagram, "tiktok": _tiktok,
    "facebook": _facebook, "twitter": _twitter,
}

_MENSAGEM_FORMA = {
    "youtube": "Informe o link de um vídeo, Short ou playlist do YouTube.",
    "instagram": "Informe o link de um Reel ou de uma publicação (instagram.com/reel/…, /p/… ou /share/…).",
    "tiktok": "Informe o link de um vídeo do TikTok (tiktok.com/@perfil/video/…, tiktok.com/t/… ou vm.tiktok.com/…).",
    "facebook": ("Informe o link de um vídeo ou Reel (facebook.com/reel/…, /watch?v=…, /página/videos/…, "
                 "/share/r/…, /share/v/… ou fb.watch/…)."),
    "twitter": "Informe o link de uma publicação do X (x.com/perfil/status/…).",
}


MENSAGEM_MIX = ("Este link corresponde a um Mix automático do YouTube. Esse tipo de coleção ainda não é "
                "suportado pelo MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual.")
MENSAGEM_LISTA_PESSOAL = ("Este link corresponde a uma lista pessoal do YouTube, como \"Gostei\" ou \"Assistir mais "
                          "tarde\", que só abre com login. Esse tipo de coleção não é suportado pelo MediaFlow. "
                          "Utilize uma playlist pública ou o link de um vídeo individual.")
MENSAGEM_CANAL = ("Este link corresponde a um canal do YouTube. Baixar canais inteiros não é suportado pelo "
                  "MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual.")
MENSAGEM_COMPARTILHAMENTO = ("Este link de compartilhamento do Instagram não é reconhecido. Abra a publicação e "
                             "copie o endereço instagram.com/reel/… ou instagram.com/p/….")
_PERFIL = {
    "instagram": "Utilize o link de um Reel ou de uma publicação em vídeo.",
    "tiktok": "Utilize o link de um vídeo individual.",
    "twitter": "Utilize o link de uma publicação com vídeo.",
}
# Primeiros segmentos que não são nomes de perfil.
_RESERVADOS = {
    "instagram": {"explore", "accounts", "direct", "about", "legal", "developer", "stories", "reel", "reels", "p", "tv",
                  "share"},
    "twitter": {"i", "home", "explore", "search", "settings", "notifications", "messages", "login", "signup", "tos", "privacy"},
}


def mensagem_perfil(origem: Origem) -> str:
    return (f"Este link corresponde a um perfil do {origem.nome}. Baixar perfis inteiros não é suportado "
            f"pelo MediaFlow. {_PERFIL[origem.id]}")


def _nao_suportado(origem: Origem, caminho: list[str], consulta: dict) -> str | None:
    """Mensagem para um conteúdo legítimo que o MediaFlow não baixa, ou None."""
    if origem.id == "youtube":
        lista = _unico(consulta, "list")
        if caminho == ["playlist"] and lista:
            if lista in ("LL", "WL", "LM"):
                return MENSAGEM_LISTA_PESSOAL
            if _LISTA_YOUTUBE.fullmatch(lista) and lista.startswith("RD"):
                return MENSAGEM_MIX
            if _LISTA_YOUTUBE.fullmatch(lista) and lista.startswith("UU"):
                return MENSAGEM_CANAL
        if caminho and (caminho[0].startswith("@") or caminho[0] in ("channel", "c", "user")):
            return MENSAGEM_CANAL
        return None
    if origem.id == "instagram" and len(caminho) > 1 and caminho[0].lower() == "share":
        return MENSAGEM_COMPARTILHAMENTO
    if origem.id == "tiktok" and len(caminho) == 1 and caminho[0].startswith("@"):
        return mensagem_perfil(origem)
    if origem.id in ("instagram", "twitter") and len(caminho) == 1 and caminho[0].lower() not in _RESERVADOS[origem.id]:
        return mensagem_perfil(origem)
    return None


# Início dos endereços canônicos de cada origem (veja as funções acima). Permite
# filtrar a biblioteca por origem a partir da URL gravada, sem coluna própria.
PREFIXOS_CANONICOS = {
    "youtube": ("https://www.youtube.com/",),
    "instagram": ("https://www.instagram.com/",),
    "tiktok": ("https://www.tiktok.com/", "https://vm.tiktok.com/", "https://vt.tiktok.com/"),
    "facebook": ("https://www.facebook.com/",),
    "twitter": ("https://x.com/",),
}


MENSAGEM_DESTINO = "O link levou a um endereço fora da origem escolhida."
MENSAGEM_CONSULTAR_COMPARTILHAMENTO = ("Links de compartilhamento precisam ser consultados antes de baixar: "
                                       "a fila guarda o endereço final do vídeo. Cole o link e consulte novamente.")
MENSAGEM_OUTRA_MIDIA = "O link levou a outra mídia, diferente da consultada. Consulte o link novamente."


def confirmar_destino(origem: Origem, webpage_url: object, id_esperado: str | None = None,
                      id_obtido: object = None) -> None:
    """Depois da extração: o conteúdo precisa continuar na mesma origem.

    Com `id_esperado` (o id da URL canônica), nas origens com `id_conferido`
    o id devolvido pelo extrator também precisa ser o mesmo.
    """
    if isinstance(webpage_url, str):
        try:
            host = (urlsplit(webpage_url).hostname or "").lower()
        except ValueError:
            host = ""
        if host not in origem.hosts:
            raise URLInvalidaError(MENSAGEM_DESTINO)
    # Sem id devolvido, a consulta já falha como metadados incompletos.
    if origem.id_conferido and id_esperado is not None and id_obtido is not None and str(id_obtido) != id_esperado:
        raise URLInvalidaError(MENSAGEM_OUTRA_MIDIA)


def endereco_apos_extracao(endereco: Endereco, dados: dict) -> Endereco:
    """Link curto já extraído: o endereço canônico da mídia, se o extrator o confirmar.

    A fila passa a guardar a URL estável com o id, em vez de depender de o link
    curto continuar levando à mesma mídia. Sem confirmação, fica o original.
    """
    if endereco.id_externo is not None or not endereco.origem.id_conferido:
        return endereco
    try:
        final = identificar(str(dados.get("webpage_url") or ""), endereco.origem.id)
    except URLInvalidaError:
        return endereco
    if final.tipo != "video" or final.compartilhamento or final.id_externo != str(dados.get("id")):
        return endereco
    return final
