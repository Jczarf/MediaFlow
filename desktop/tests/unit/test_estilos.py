"""Contratos de acessibilidade e integridade dos estilos."""

import re
from dataclasses import dataclass
from pathlib import Path

CSS_DIR = Path(__file__).resolve().parents[2] / "src" / "mediaflow" / "static" / "css"
ARQUIVOS = sorted(CSS_DIR.glob("*.css"))
COR_LITERAL = re.compile(r"#[0-9a-fA-F]{3,8}\b|\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch)\(")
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


def test_transicoes_listam_propriedades_explicitas():
    for regra in REGRAS:
        for propriedade in ("transition", "transition-property"):
            valor = regra.valor(propriedade)
            assert valor is None or not re.search(r"(?<![\w-])all(?![\w-])", valor), (
                f"{regra.arquivo} {regra.seletores}: use propriedades explícitas, não 'all'"
            )


def test_cores_somente_como_tokens_em_base():
    for regra in REGRAS:
        for propriedade, valor in regra.declaracoes:
            if COR_LITERAL.search(valor):
                assert regra.arquivo == "base.css" and propriedade.startswith("--"), (
                    f"{regra.arquivo} {regra.seletores} {propriedade}: declare a cor como token em base.css"
                )


def test_escala_unica_de_letras_raios_e_controles():
    """Tamanho solto é o que deixa cada tela de um jeito: letra, canto e altura de controle saem dos tokens de base.css."""
    livres = {"0", "50%", "inherit", "100%", ".9em", "0.9em"}
    for regra in REGRAS:
        letra = regra.valor("font-size")
        assert letra is None or letra in livres or letra.startswith("var(--fonte-tamanho-"), (
            f"{regra.arquivo} {regra.seletores}: font-size {letra} fora da escala")
        raio = regra.valor("border-radius")
        for medida in re.findall(r"(?<![\w(-])(\d+(?:\.\d+)?)px", re.sub(r"calc\([^)]*\)+", "", raio or "")):
            assert float(medida) <= 4, f"{regra.arquivo} {regra.seletores}: border-radius {raio} fora da escala"
        for propriedade in ("height", "min-height"):
            medida = re.fullmatch(r"(\d+)px", regra.valor(propriedade) or "")
            assert medida is None or not 30 <= int(medida[1]) <= 50, (
                f"{regra.arquivo} {regra.seletores}: {propriedade} {medida and medida[0]}; use --controle-p, --controle ou --controle-g")


def test_espacos_na_escala():
    """Vãos de 10, 14 e 18 px lado a lado parecem desalinho: padding, margin e gap usam os tokens --espacamento-*."""
    for regra in REGRAS:
        if all("::" in s for s in regra.seletores):
            continue  # Desenho feito em CSS: a medida é da figura, não do espaço entre peças.
        for propriedade, valor in regra.declaracoes:
            if not re.match(r"(padding|margin|gap|row-gap|column-gap)(-|$)", propriedade):
                continue
            for medida in re.findall(r"(?<![\w.])(\d+)px", valor):
                assert int(medida) <= 3 or int(medida) >= 56, (
                    f"{regra.arquivo} {regra.seletores}: {propriedade} {valor}; use --espacamento-*")


def test_hover_somente_para_ponteiro_fino():
    for regra in REGRAS:
        if any(":hover" in s for s in regra.seletores):
            assert any("(hover: hover)" in c and "(pointer: fine)" in c for c in regra.contexto), (
                f"{regra.arquivo} {regra.seletores}: em telas de toque o hover fica preso após o toque"
            )


def test_animacoes_respeitam_movimento_reduzido():
    animados = {
        seletor for regra in REGRAS if not regra.reduzido
        and (regra.valor("animation") or regra.valor("animation-name")) not in (None, "none")
        for seletor in regra.seletores
    }
    reduzidos = {
        seletor for regra in REGRAS if regra.reduzido
        and (regra.valor("animation-duration") or regra.valor("animation") == "none"
             or regra.valor("animation-name") == "none")
        for seletor in regra.seletores
    }
    assert animados <= reduzidos, f"Animações sem variante de movimento reduzido: {sorted(animados - reduzidos)}"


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
