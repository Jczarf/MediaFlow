"""Regras do DESIGN.md verificadas diretamente nas folhas de estilo.

Cada teste corresponde a uma proibição do Design System. Uma regra
verificada roda a cada execução; uma frase no documento pode ser esquecida.
"""

import re
from dataclasses import dataclass
from pathlib import Path

import pytest

CSS_DIR = Path(__file__).resolve().parents[2] / "mediaflow" / "static" / "css"
ARQUIVOS = sorted(CSS_DIR.glob("*.css"))
COR_LITERAL = re.compile(r"#[0-9a-fA-F]{3,8}\b|\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch)\(")
TEMPO = re.compile(r"(?<![\w-])(\d*\.?\d+)(ms|s)\b")
MOVIMENTO_REDUZIDO = "prefers-reduced-motion: reduce"


@dataclass(frozen=True)
class Regra:
    arquivo: str
    contexto: tuple[str, ...]
    seletores: tuple[str, ...]
    declaracoes: tuple[tuple[str, str], ...]

    def valor(self, propriedade):
        valores = [v for p, v in self.declaracoes if p == propriedade]
        return valores[-1] if valores else None

    @property
    def reduzido(self):
        return any(MOVIMENTO_REDUZIDO in c for c in self.contexto)

    @property
    def inicial(self):
        return any(c.startswith("@starting-style") for c in self.contexto)


def _regras(caminho):
    css = re.sub(r"/\*.*?\*/", "", caminho.read_text(encoding="utf-8"), flags=re.S)
    pilha, inicio = [], 0
    for i, c in enumerate(css):
        if c == "{":
            pilha.append((" ".join(css[inicio:i].split()), i + 1))
            inicio = i + 1
        elif c == "}":
            prelude, abertura = pilha.pop()
            inicio = i + 1
            if prelude.startswith("@"):
                continue
            declaracoes = []
            for item in css[abertura:i].split(";"):
                if ":" in item:
                    p, v = item.split(":", 1)
                    declaracoes.append((p.strip().lower(), " ".join(v.split())))
            yield Regra(
                caminho.name,
                tuple(p for p, _ in pilha),
                tuple(s.strip() for s in prelude.split(",")),
                tuple(declaracoes),
            )
        elif c == ";" and (not pilha or pilha[-1][0].startswith("@")):
            inicio = i + 1
    assert not pilha, f"{caminho.name}: chaves desbalanceadas"


REGRAS = [r for arquivo in ARQUIVOS for r in _regras(arquivo)]


def _ms(numero, unidade):
    return float(numero) * (1000 if unidade == "s" else 1)


def test_folhas_de_estilo_encontradas():
    assert {a.name for a in ARQUIVOS} >= {"base.css", "componentes.css", "downloads.css", "layout.css", "media.css"}
    assert REGRAS


def test_transicoes_listam_propriedades_explicitas():
    for regra in REGRAS:
        for propriedade in ("transition", "transition-property"):
            valor = regra.valor(propriedade)
            assert valor is None or not re.search(r"(?<![\w-])all(?![\w-])", valor), (
                f"{regra.arquivo} {regra.seletores}: use propriedades explícitas, não 'all'"
            )


def test_sem_ease_in_na_interface():
    for regra in REGRAS:
        for propriedade, valor in regra.declaracoes:
            assert not re.search(r"\bease-in\b(?!-out)", valor), (
                f"{regra.arquivo} {regra.seletores}: ease-in atrasa a resposta; use ease-out"
            )


def test_nada_surge_de_escala_zero():
    for regra in REGRAS:
        for _, valor in regra.declaracoes:
            assert not re.search(r"scale[XY]?\(\s*0*\.?0*\s*[,)]", valor), (
                f"{regra.arquivo} {regra.seletores}: comece de 0.95–0.97, nunca de 0"
            )


def test_cores_somente_como_tokens_em_base():
    for regra in REGRAS:
        for propriedade, valor in regra.declaracoes:
            if COR_LITERAL.search(valor):
                assert regra.arquivo == "base.css" and propriedade.startswith("--"), (
                    f"{regra.arquivo} {regra.seletores} {propriedade}: declare a cor como token em base.css"
                )


def test_hover_somente_para_ponteiro_fino():
    for regra in REGRAS:
        if any(":hover" in s for s in regra.seletores):
            assert any("(hover: hover)" in c and "(pointer: fine)" in c for c in regra.contexto), (
                f"{regra.arquivo} {regra.seletores}: em telas de toque o hover fica preso após o toque"
            )


KEYFRAMES_PERMITIDOS = {"girar"}


def test_keyframes_somente_para_indicador_continuo():
    # Keyframes recomeçam do zero quando interrompidos; a interface usa transições.
    # Exceção: movimento contínuo e linear de atividade (indicador giratório).
    css = "".join(a.read_text(encoding="utf-8") for a in ARQUIVOS)
    assert set(re.findall(r"@keyframes\s+([\w-]+)", css)) <= KEYFRAMES_PERMITIDOS
    animados = []
    for regra in REGRAS:
        valor = regra.valor("animation") or regra.valor("animation-name")
        if valor is None or regra.reduzido:
            continue
        assert valor.split()[0] in KEYFRAMES_PERMITIDOS and "linear" in valor, (
            f"{regra.arquivo} {regra.seletores}: use transition interrompível"
        )
        animados += regra.seletores
    reduzidos = {s for r in REGRAS if r.reduzido and r.valor("animation-duration") for s in r.seletores}
    assert set(animados) <= reduzidos, "indicador contínuo sem variante de movimento reduzido"


def test_movimento_reduzido_neutraliza_transformacoes_animadas():
    neutralizados = {
        s for r in REGRAS if r.reduzido and r.valor("transform") == "none" for s in r.seletores
    }
    estados = (":active", ":hover", ":focus", "[open]")
    animados = {
        s for r in REGRAS if not r.reduzido
        and r.valor("transform") not in (None, "none")
        and (r.inicial or any(e in s for s in r.seletores for e in estados))
        for s in r.seletores
    }
    assert animados, "nenhuma transformação animada encontrada; o teste perdeu o alvo"
    assert animados <= neutralizados, f"sem variante de movimento reduzido: {sorted(animados - neutralizados)}"


def test_movimento_reduzido_nao_transiciona_transform():
    for regra in REGRAS:
        if regra.reduzido:
            valor = regra.valor("transition-property") or regra.valor("transition") or ""
            assert "transform" not in valor, f"{regra.arquivo} {regra.seletores}"


def _tokens_de_duracao():
    return {
        p: v for r in REGRAS if r.arquivo == "base.css"
        for p, v in r.declaracoes if p.startswith("--duracao-")
    }


@pytest.mark.parametrize("token,valor", sorted(_tokens_de_duracao().items()))
def test_duracoes_dentro_dos_limites(token, valor):
    numero, unidade = TEMPO.fullmatch(valor).groups()
    limite = 500 if token.startswith("--duracao-dialogo") else 300
    assert 0 < _ms(numero, unidade) <= limite, f"{token}: {valor} excede {limite} ms"


def test_transicoes_usam_tokens_ou_duracoes_curtas():
    for regra in REGRAS:
        for propriedade in ("transition", "transition-duration"):
            for numero, unidade in TEMPO.findall(regra.valor(propriedade) or ""):
                assert _ms(numero, unidade) <= 300, f"{regra.arquivo} {regra.seletores}: {propriedade}"


def test_pressao_mais_lenta_que_retorno():
    tokens = {p: _ms(*TEMPO.fullmatch(v).groups()) for p, v in _tokens_de_duracao().items()}
    assert tokens["--duracao-pressao"] > tokens["--duracao-retorno"]
    assert tokens["--duracao-dialogo-entrada"] > tokens["--duracao-dialogo-saida"]


def test_tokens_definidos_uma_unica_vez():
    vistos = {}
    for regra in REGRAS:
        if regra.seletores == (":root",) and not regra.contexto:
            for propriedade, _ in regra.declaracoes:
                if propriedade.startswith("--"):
                    assert propriedade not in vistos, (
                        f"{propriedade} redefinido em {regra.arquivo} (antes em {vistos[propriedade]})"
                    )
                    vistos[propriedade] = regra.arquivo


def test_tokens_usados_existem():
    definidos = {p for r in REGRAS for p, _ in r.declaracoes if p.startswith("--")}
    for regra in REGRAS:
        for _, valor in regra.declaracoes:
            for token in re.findall(r"var\(\s*(--[\w-]+)", valor):
                assert token in definidos, f"{regra.arquivo} {regra.seletores}: {token} indefinido"
