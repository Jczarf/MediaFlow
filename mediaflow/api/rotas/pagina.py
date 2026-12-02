"""Página única da interface."""

from functools import lru_cache
from pathlib import Path

from fastapi import APIRouter
from fastapi.responses import HTMLResponse

from mediaflow import __version__

STATIC_DIR = Path(__file__).resolve().parents[2] / "static"
router = APIRouter()


@lru_cache(maxsize=1)
def _pagina() -> str:
    # O ícone leva a versão no endereço: navegadores guardam o ícone da aba
    # por muito tempo, e depois de atualizar a aba mostraria a marca antiga.
    html = (STATIC_DIR / "index.html").read_text(encoding="utf-8")
    for icone in ("/static/favicon.ico", "/static/favicon.svg"):
        html = html.replace(f'href="{icone}"', f'href="{icone}?v={__version__}"')
    return html


@router.get("/")
def home():
    return HTMLResponse(_pagina())
