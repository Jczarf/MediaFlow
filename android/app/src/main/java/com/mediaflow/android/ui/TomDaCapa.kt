package com.mediaflow.android.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import java.util.WeakHashMap
import android.view.Window
import android.view.View
import android.app.Activity
import android.util.LruCache
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.scale
import androidx.core.view.WindowCompat
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fundo de quem ainda não tem capa, ou tem uma capa sem cor (preto e branco). */
internal val TomNeutro = Color(0xff30282a)
/** Sem capa, ou antes de conhecê-la: o vinho da marca, e não um cinza sem dono. */
internal val TomDaMarca = Color(0xff4a171d)

/** Menores que isto, as amostras já bastam para a cor dominante. */
private const val LadoAmostra = 32
private const val FaixasDeMatiz = 24
private val tons = LruCache<String, Color>(128)

/**
 * Tom escuro tirado da capa, para o fundo do resultado e do player. A
 * luminosidade é fixa: qualquer que seja a imagem, o texto branco por cima
 * mantém o contraste.
 */
@Composable
internal fun tomDaCapa(imagem: Any?): Color {
    val contexto = LocalContext.current
    val chave = imagem?.toString()
    val tom by produceState(chave?.let(tons::get) ?: TomDaMarca, chave) {
        value = chave?.let(tons::get) ?: TomDaMarca
        if (chave == null || tons.get(chave) != null) return@produceState
        val pedido = ImageRequest.Builder(contexto).data(imagem).size(LadoAmostra).allowHardware(false)
            // A amostra minúscula não toma o lugar da capa na memória.
            .memoryCachePolicy(CachePolicy.DISABLED).build()
        val resultado = SingletonImageLoader.get(contexto).execute(pedido).image ?: return@produceState
        val calculado = withContext(Dispatchers.Default) {
            try {
                val reduzida = resultado.toBitmap().scale(LadoAmostra, LadoAmostra)
                val pontos = IntArray(LadoAmostra * LadoAmostra)
                reduzida.getPixels(pontos, 0, LadoAmostra, 0, 0, LadoAmostra, LadoAmostra)
                tomDominante(pontos)
            } catch (erro: CancellationException) {
                throw erro
            } catch (_: RuntimeException) {
                TomDaMarca
            }
        }
        tons.put(chave, calculado)
        value = calculado
    }
    return tom
}

/** O matiz que mais aparece entre os pontos com cor; pontos quase cinza, pretos ou estourados não votam. */
internal fun tomDominante(pontos: IntArray): Color {
    val votos = FloatArray(FaixasDeMatiz)
    val matizes = FloatArray(FaixasDeMatiz)
    val saturacoes = FloatArray(FaixasDeMatiz)
    var total = 0f
    for (ponto in pontos) {
        val r = (ponto shr 16 and 0xff) / 255f
        val g = (ponto shr 8 and 0xff) / 255f
        val b = (ponto and 0xff) / 255f
        val maior = maxOf(r, g, b)
        val amplitude = maior - minOf(r, g, b)
        if (maior < .15f || amplitude < .08f) continue
        val saturacao = amplitude / maior
        val matiz = 60f * when (maior) {
            r -> ((g - b) / amplitude + 6f) % 6f
            g -> (b - r) / amplitude + 2f
            else -> (r - g) / amplitude + 4f
        }
        val faixa = (matiz / 360f * FaixasDeMatiz).toInt().coerceIn(0, FaixasDeMatiz - 1)
        // Amarelos escurecem para um oliva sem vida: só ganham quando a capa não oferece outra cor.
        val peso = saturacao * maior * if (matiz in 38f..105f) .3f else 1f
        votos[faixa] += peso
        matizes[faixa] += matiz * peso
        saturacoes[faixa] += saturacao * peso
        total += peso
    }
    // Poucos pontos com cor: a imagem é cinza na prática, e um detalhe não deve tingir a tela.
    if (total < pontos.size * .02f) return TomNeutro
    val eleita = votos.indices.maxBy { votos[it] }
    val matiz = (matizes[eleita] / votos[eleita]).coerceIn(0f, 360f)
    // Vermelho escuro com pouca cor também é marrom: os tons quentes ganham um mínimo maior.
    val saturacao = (saturacoes[eleita] / votos[eleita]).coerceIn(if (quente(matiz)) .5f else .2f, .58f)
    return Color.hsl(matizDaFamilia(matiz), saturacao, .21f)
}

/** Interface sobre o tom da capa: branco no lugar do vermelho e das tintas, nos dois temas do app. */
@Composable
internal fun TemaDaCapa(tom: Color, conteudo: @Composable () -> Unit) {
    val cores = Escuro.copy(
        primary = Color.White, onPrimary = tom,
        primaryContainer = Color.White.copy(alpha = .18f), onPrimaryContainer = Color.White,
        // Trilha das barras de posição e progresso.
        secondaryContainer = Color.White.copy(alpha = .26f), onSecondaryContainer = Color.White,
        background = tom, onBackground = Color.White,
        surface = tom, onSurface = Color.White,
        surfaceVariant = Color.White.copy(alpha = .14f), onSurfaceVariant = Color.White.copy(alpha = .76f),
        surfaceContainer = lerp(tom, Color.White, .1f),
        outline = Color.White.copy(alpha = .5f), outlineVariant = Color.White.copy(alpha = .2f),
    )
    MaterialTheme(colorScheme = cores, typography = MaterialTheme.typography) {
        CompositionLocalProvider(LocalContentColor provides Color.White, content = conteudo)
    }
}

/** O que uma tela pede às barras do sistema. */
private class PedidoDeBarras(var claro: Boolean, var navegacao: Boolean)

/** Pedidos de cada janela, do que está embaixo ao que está por cima: vale sempre o último que continua na tela. */
private val pedidosDeBarras = WeakHashMap<Window, MutableList<PedidoDeBarras>>()

private fun aplicarBarras(janela: Window, vista: View, temaEscuro: Boolean) {
    val barras = WindowCompat.getInsetsController(janela, vista)
    val pedido = pedidosDeBarras[janela]?.lastOrNull()
    barras.isAppearanceLightStatusBars = if (pedido != null) !pedido.claro else !temaEscuro
    barras.isAppearanceLightNavigationBars = !temaEscuro && pedido?.navegacao != true
}

/** Relógio e ícones do sistema em branco ([claro]) ou escuros; [navegacao] põe os de baixo em branco também. */
@Composable
internal fun CorDoRelogio(claro: Boolean, navegacao: Boolean = false) {
    val vista = LocalView.current
    val temaEscuro = LocalTemaEscuro.current
    // Uma tela aberta em diálogo tem janela própria; as demais usam a da atividade.
    val janela = (vista.parent as? DialogWindowProvider)?.window ?: (vista.context as? Activity)?.window ?: return
    val pedido = remember(janela) { PedidoDeBarras(claro, navegacao) }
    DisposableEffect(janela, pedido) {
        val fila = pedidosDeBarras.getOrPut(janela) { mutableListOf() }
        fila += pedido
        onDispose {
            fila -= pedido
            aplicarBarras(janela, vista, temaEscuro)
        }
    }
    // Só o pedido muda; o lugar dele na ordem das telas, não. No mesmo quadro da tela, e não no
    // seguinte: na abertura, que é o quadro mais demorado, a hora ficaria escura sobre o vermelho.
    DisposableEffect(janela, pedido, claro, navegacao, temaEscuro) {
        pedido.claro = claro
        pedido.navegacao = navegacao
        aplicarBarras(janela, vista, temaEscuro)
        onDispose { }
    }
}

/** O tema da pessoa, que não muda dentro dos painéis coloridos. */
internal val LocalTemaEscuro = staticCompositionLocalOf { false }

private fun quente(matiz: Float) = matiz <= 70f || matiz >= 335f

/**
 * Laranjas e amarelos escuros viram marrom e oliva. Aqui eles se aproximam do
 * vinho, da família da logo; as cores frias ficam como estão na capa.
 */
internal fun matizDaFamilia(matiz: Float): Float = when {
    matiz <= 70f -> 354f + matiz * (6f / 70f)
    // De volta ao verde sem degrau visível entre um amarelo e um verde vizinho.
    matiz < 110f -> 110f + (matiz - 70f) * .25f
    else -> matiz
}
