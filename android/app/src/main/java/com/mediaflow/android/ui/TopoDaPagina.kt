package com.mediaflow.android.ui

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * O topo colorido é o começo da página, e não uma barra: rola com ela e vai
 * embora inteiro. Aqui fica até onde ele ainda desce na tela, para a faixa do
 * relógio saber o que tem atrás dela. [rolado] diz quanto a página já andou.
 */
@Stable
internal class TopoDaPagina(private val rolado: () -> Int) {
    private val partes = mutableStateMapOf<String, Int>()

    /** O painel e, encostada nele, a maior das peças que o continuam. */
    private val altura get() = (partes[Painel] ?: 0) + (partes.filterKeys { it != Painel }.values.maxOrNull() ?: 0)
    val fundo: Float get() = (altura - rolado()).coerceAtLeast(0).toFloat()

    /** Quanto a página já andou. */
    val andado get() = rolado()

    fun medir(parte: String, altura: Int) { partes[parte] = altura }
    fun esquecer(parte: String) { partes.remove(parte) }

    companion object { const val Painel = "painel" }
}

/** Em listas, o topo é sempre o primeiro item. */
@Composable
internal fun rememberTopo(lista: LazyListState) =
    remember(lista) { TopoDaPagina { if (lista.firstVisibleItemIndex == 0) lista.firstVisibleItemScrollOffset else Int.MAX_VALUE / 2 } }

@Composable
internal fun rememberTopo(rolagem: ScrollState) = remember(rolagem) { TopoDaPagina { rolagem.value } }

/** Esta peça faz parte do topo colorido. */
@Composable
internal fun Modifier.parteDoTopo(topo: TopoDaPagina, parte: String = TopoDaPagina.Painel): Modifier {
    DisposableEffect(topo, parte) { onDispose { topo.esquecer(parte) } }
    return onSizeChanged { topo.medir(parte, it.height) }
}

/** Altura da faixa do relógio, em pixels. */
@Composable
internal fun alturaDoRelogio(): Int = WindowInsets.statusBars.getTop(LocalDensity.current)

/**
 * Atrás do relógio: enquanto o topo passa por ali, a [cor] dele, para o que
 * está escrito no painel não se misturar com a hora; depois, o fundo da
 * página. As duas se desfazem sobre o conteúdo que rola por baixo.
 */
@Composable
internal fun Modifier.faixaDoRelogio(topo: TopoDaPagina, cor: () -> Color = { VermelhoMarca }): Modifier {
    val fundo = MaterialTheme.colorScheme.background
    val altura = alturaDoRelogio().toFloat()
    return drawWithContent {
        drawContent()
        if (altura <= 0f || topo.andado <= 0) return@drawWithContent
        // No primeiro toque da rolagem ela ainda não existe: aparece nos primeiros milímetros.
        val presenca = (topo.andado / (altura * .35f)).coerceAtMost(1f)
        val limite = topo.fundo
        val sobra = 14.dp.toPx()
        fun faixa(tinta: Color, de: Float, ate: Float) {
            if (ate <= de) return
            drawRect(tinta, Offset(0f, de), Size(size.width, (ate.coerceAtMost(altura) - de).coerceAtLeast(0f)), alpha = presenca)
            if (ate > altura) {
                val inicio = maxOf(de, altura)
                drawRect(
                    Brush.verticalGradient(listOf(tinta, tinta.copy(alpha = 0f)), altura, altura + sobra),
                    Offset(0f, inicio), Size(size.width, (minOf(ate, altura + sobra) - inicio).coerceAtLeast(0f)), alpha = presenca,
                )
            }
        }
        faixa(cor(), 0f, limite)
        faixa(fundo, limite.coerceAtMost(altura + sobra), altura + sobra)
    }
}

/**
 * Relógio e ícones do sistema na cor que se lê sobre o que está atrás deles
 * agora. Se a rolagem parar com o topo quase todo fora, a página anda o pouco
 * que falta para ele sair.
 */
@Composable
internal fun IconesDoRelogio(topo: TopoDaPagina, pagina: ScrollableState) {
    val altura = alturaDoRelogio()
    val tira = with(LocalDensity.current) { 34.dp.toPx() }
    LaunchedEffect(topo, pagina, altura, tira) {
        // Um [collect] simples: enquanto a página anda aqui dentro, a mudança que ela
        // mesma causa espera, em vez de interromper e recomeçar este movimento.
        snapshotFlow { pagina.isScrollInProgress }.collect { andando ->
            val resto = topo.fundo
            // Do topo só restaria uma tira, com o que está nela cortado: sai de vez.
            if (andando || resto <= 0f || resto >= altura + tira || !pagina.canScrollForward) return@collect
            try {
                pagina.animateScrollBy(resto, Movimento.mola())
            } catch (_: CancellationException) {
                // O dedo voltou no meio: a rolagem é dele.
                currentCoroutineContext().ensureActive()
            }
        }
    }
    val sobreOTopo by remember(topo, altura) { derivedStateOf { topo.fundo > altura * .5f } }
    CorDoRelogio(claro = sobreOTopo || LocalTemaEscuro.current)
}

/** O nome da tela e o que se faz nela, na primeira linha da página. Já desconta a faixa do relógio. */
@Composable
internal fun LinhaDoTopo(modifier: Modifier = Modifier, recuo: androidx.compose.ui.unit.Dp = Margem, conteudo: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).heightIn(min = 60.dp).padding(start = recuo, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically, content = conteudo,
)

/** Telas que abrem por cima: o topo, com o voltar, é o começo do que rola. */
@Composable
internal fun PaginaComTopo(
    titulo: String?, icone: androidx.compose.ui.graphics.vector.ImageVector?, descricaoVoltar: String, aoVoltar: () -> Unit,
    modifier: Modifier = Modifier, rolagem: ScrollState = rememberScrollState(), ativa: Boolean = true,
    /** Continua o topo, na mesma cor. */
    abertura: (@Composable () -> Unit)? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val topo = rememberTopo(rolagem)
    if (ativa) IconesDoRelogio(topo, rolagem)
    Column(modifier.fillMaxSize().faixaDoRelogio(topo).verticalScroll(rolagem), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().parteDoTopo(topo)) {
            CabecalhoDeTela(titulo, icone, descricaoVoltar, aoVoltar = aoVoltar)
            abertura?.invoke()
        }
        conteudo()
    }
}
