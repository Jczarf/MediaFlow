"""Proteção da API local: loopback, origem, sessão do usuário e cabeçalhos."""

import base64
import hashlib
import hmac
import ipaddress
import logging
from urllib.parse import urlsplit

from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse

from mediaflow.services.infraestrutura.sessao import COOKIE

logger = logging.getLogger("mediaflow.api")


def _host_local(valor: str) -> bool:
    try:
        u = urlsplit("//" + valor)
        return (
            u.hostname in ("localhost", "127.0.0.1", "::1")
            and u.username is None and u.password is None
            and not u.path and not u.query and not u.fragment
            and (u.port is None or 0 < u.port <= 65535)
        )
    except ValueError:
        return False


def _cliente_local(request):
    try:
        return ipaddress.ip_address(request.client.host).is_loopback
    except (AttributeError, ValueError):
        return False


# Sem dados do usuário: verificação de vida, identificação e arquivos estáticos.
ROTAS_PUBLICAS = frozenset({"/api/health", "/api/info"})
PREFIXOS_PUBLICOS = ("/static/",)
MENSAGEM_SESSAO = "Sessão não autorizada. Abra o MediaFlow pelo comando mediaflow."
PAGINA_SESSAO = """<!DOCTYPE html><html lang="pt-BR"><head><meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0"><title>MediaFlow</title>
<style>body{font:16px/1.5 system-ui,sans-serif;color:#20201e;background:#f6f6f4;margin:0;padding:48px 24px}
main{max-width:36rem;margin:auto}code{font-family:ui-monospace,monospace}</style></head>
<body><main><h1>Sessão não autorizada</h1>
<p>Por segurança, o MediaFlow só atende o usuário que o iniciou. Abra-o pelo comando
<code>mediaflow</code>, que já abre o navegador autorizado.</p>
<p>Se iniciou com <code>--sem-navegador</code>, use o endereço exibido no terminal.</p>
</main></body></html>"""


_ESTILO_SESSAO = PAGINA_SESSAO.split("<style>", 1)[1].split("</style>", 1)[0]

MENSAGEM_ERRO = ("Erro interno do MediaFlow. Feche e abra o MediaFlow de novo; se continuar, "
                 "gere o relatório de problema em Ajuda.")
# Mesmo estilo da página de sessão (o hash na política de conteúdo vale para as duas).
PAGINA_ERRO = PAGINA_SESSAO.split("<body>", 1)[0] + """<body><main><h1>Algo deu errado no MediaFlow</h1>
<p>O MediaFlow encontrou um erro ao abrir esta página. Seus arquivos e downloads não foram apagados.</p>
<ol><li>Feche esta aba e abra o MediaFlow de novo pelo menu de aplicativos. Se uma versão antiga
tiver ficado aberta, ela é encerrada e a versão instalada assume.</li>
<li>Se o erro continuar, gere um relatório de problema: na interface, em <strong>Ajuda</strong>
› <strong>Gerar relatório de problema</strong>; ou, se ela não abrir, no terminal,
<code>mediaflow --relatorio</code>. Envie o arquivo ao suporte do MediaFlow.</li></ol>
<p>O relatório não leva dados pessoais: nem a pasta pessoal, nem endereços consultados.</p>
</main></body></html>"""
assert PAGINA_ERRO.split("<style>", 1)[1].split("</style>", 1)[0] == _ESTILO_SESSAO
_HASH_ESTILO = base64.b64encode(hashlib.sha256(_ESTILO_SESSAO.encode()).digest()).decode()

# A interface só carrega recursos do próprio servidor. Miniaturas vêm das CDNs
# das origens (o backend já restringe os domínios) por HTTPS; o player usa
# /api/downloads/{id}/arquivo. Sem scripts nem estilos embutidos, exceto o
# estilo da página de sessão, liberado pelo hash.
POLITICA_CONTEUDO = (
    "default-src 'none'; script-src 'self'; "
    f"style-src 'self' 'sha256-{_HASH_ESTILO}'; "
    "img-src 'self' https: data:; media-src 'self'; connect-src 'self'; font-src 'self'; "
    "manifest-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
)


def _token_valido(request, candidato):
    token = getattr(request.app.state, "token", None)
    return bool(token and candidato) and hmac.compare_digest(candidato.encode(), token.encode())


def _autorizado(request):
    autorizacao = request.headers.get("authorization", "")
    if autorizacao.startswith("Bearer "):
        return _token_valido(request, autorizacao.removeprefix("Bearer ").strip())
    return _token_valido(request, request.cookies.get(COOKIE))


def _cabecalhos(request, resposta):
    resposta.headers["X-Content-Type-Options"] = "nosniff"
    resposta.headers["X-Frame-Options"] = "DENY"
    resposta.headers["Referrer-Policy"] = "no-referrer"
    resposta.headers["Content-Security-Policy"] = POLITICA_CONTEUDO
    if request.url.path.endswith(("/capa", "/onda")) and resposta.status_code == 200:
        # A capa e o som de uma mídia não mudam: sem pedir de novo a cada volta à biblioteca.
        resposta.headers["Cache-Control"] = "private, max-age=86400"
    elif request.url.path.startswith("/api/") or resposta.status_code in (303, 401):
        resposta.headers["Cache-Control"] = "no-store"
    else:
        # Revalidar sempre: após atualizar, o navegador não mistura JS antigo com a API nova.
        resposta.headers["Cache-Control"] = "no-cache"
    return resposta


async def proteger_local(request, call_next):
    host = request.headers.get("host", "")
    if not _host_local(host) or not _cliente_local(request):
        return JSONResponse({"detail": "Acesso exclusivamente local."}, status_code=403)
    origem = request.headers.get("origin")
    if origem is not None and origem != f"{request.url.scheme}://{host}":
        return JSONResponse({"detail": "Origem não permitida."}, status_code=403)
    if request.headers.get("sec-fetch-site") in ("cross-site", "same-site"):
        return JSONResponse({"detail": "Origem não permitida."}, status_code=403)

    caminho = request.url.path
    # Entrada pelo comando: troca o token da URL por cookie e o remove do endereço.
    if caminho == "/" and "token" in request.query_params:
        if not _token_valido(request, request.query_params["token"]):
            return _cabecalhos(request, HTMLResponse(PAGINA_SESSAO, status_code=401))
        resposta = RedirectResponse("/", status_code=303)
        resposta.set_cookie(COOKIE, request.app.state.token, max_age=400 * 86400,
                            path="/", httponly=True, samesite="strict")
        return _cabecalhos(request, resposta)
    if caminho not in ROTAS_PUBLICAS and not caminho.startswith(PREFIXOS_PUBLICOS) and not _autorizado(request):
        if caminho == "/":
            return _cabecalhos(request, HTMLResponse(PAGINA_SESSAO, status_code=401))
        return _cabecalhos(request, JSONResponse({"detail": MENSAGEM_SESSAO}, status_code=401))

    if request.method not in ("GET", "HEAD", "OPTIONS"):
        if request.headers.get("x-mediaflow") != "1":
            return JSONResponse({"detail": "Requisição local não autorizada."}, status_code=403)
        if request.headers.get("content-type", "").split(";")[0].strip().lower() != "application/json":
            return JSONResponse({"detail": "Envie application/json."}, status_code=415)
    try:
        resposta = await call_next(request)
    except Exception:
        # Somente método e rota: a query pode conter a URL consultada.
        logger.exception("Erro não tratado em %s %s.", request.method, request.url.path)
        # Nunca o "Internal Server Error" seco: a página diz o que fazer, e a API, o mesmo em JSON.
        if caminho.startswith("/api/"):
            return _cabecalhos(request, JSONResponse({"detail": MENSAGEM_ERRO}, status_code=500))
        return _cabecalhos(request, HTMLResponse(PAGINA_ERRO, status_code=500))
    return _cabecalhos(request, resposta)
