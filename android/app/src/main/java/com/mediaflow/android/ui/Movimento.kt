package com.mediaflow.android.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Movimento do MediaFlow: curto, com propósito e sempre opcional.
 *
 * - Durações: 150 ms (estado de um controle), 250 ms (conteúdo que entra ou
 *   troca) e 350 ms (tela inteira, como o player).
 * - Curvas: entrada desacelerada (o elemento chega e assenta) e saída
 *   acelerada (some sem disputar atenção); molas sem quique para o toque.
 * - Nada é animado só por decoração: cada animação mostra de onde algo veio,
 *   para onde foi ou que um toque foi recebido.
 *
 * O Compose segue a escala de animação do Android: com "Remover animações"
 * (acessibilidade) ou a escala em 0, as transições terminam na hora. O
 * esqueleto de carregamento, que é contínuo, fica parado nesse caso
 * ([animacoesReduzidas]).
 */
internal object Movimento {
    const val Curta = 150
    const val Media = 250
    const val Longa = 350

    /** Entrada: desacelera e assenta (Material "emphasized decelerate"). */
    val Entrada = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Saída: acelera para fora (Material "emphasized accelerate"). */
    val Saida = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    fun <T> mola() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    fun <T> molaToque() = spring<T>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
}

/** A escala de animação do sistema está em 0 (o usuário pediu para remover animações). */
@Composable
internal fun animacoesReduzidas(): Boolean {
    val contexto = LocalContext.current
    return remember(contexto) {
        Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Troca entre abas: desliza um pouco na direção da aba escolhida enquanto
 * esmaece, para dizer de que lado veio a tela, sem atravessar a tela toda.
 */
internal fun <T> AnimatedContentTransitionScope<T>.trocaLateral(para: Int): ContentTransform {
    val deslocamento = { largura: Int -> largura / 10 * para }
    return (slideInHorizontally(tween(Movimento.Media, easing = Movimento.Entrada)) { deslocamento(it) } +
        fadeIn(tween(Movimento.Media, delayMillis = 40, easing = LinearEasing)))
        .togetherWith(
            slideOutHorizontally(tween(Movimento.Curta, easing = Movimento.Saida)) { -deslocamento(it) } +
                fadeOut(tween(Movimento.Curta, easing = LinearEasing)),
        )
}

/** Tela que se abre por cima (Configurações): entra pela direita e sai pelo mesmo lado. */
internal fun <T> AnimatedContentTransitionScope<T>.trocaProfunda(abrindo: Boolean): ContentTransform =
    if (abrindo) {
        (slideInHorizontally(tween(Movimento.Longa, easing = Movimento.Entrada)) { it / 3 } + fadeIn(tween(Movimento.Media)))
            .togetherWith(fadeOut(tween(Movimento.Curta)))
    } else {
        fadeIn(tween(Movimento.Media, delayMillis = 60))
            .togetherWith(slideOutHorizontally(tween(Movimento.Media, easing = Movimento.Saida)) { it / 3 } + fadeOut(tween(Movimento.Curta)))
    }

/**
 * Conteúdo novo (resultado de consulta, aviso, seção) chega subindo 12 dp e
 * aparecendo. Roda uma vez, quando o elemento entra na composição.
 */
internal fun Modifier.surgir(atraso: Int = 0): Modifier = composed {
    val deslocamento = with(LocalDensity.current) { 12.dp.toPx() }
    val progresso = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progresso.animateTo(1f, tween(Movimento.Media, delayMillis = atraso, easing = Movimento.Entrada)) }
    graphicsLayer {
        alpha = progresso.value
        translationY = (1f - progresso.value) * deslocamento
    }
}

/** Resposta ao toque: o controle afunda levemente enquanto pressionado e volta com mola. */
internal fun Modifier.pressionavel(interacao: InteractionSource, escala: Float = 0.96f): Modifier = composed {
    val pressionado by interacao.collectIsPressedAsState()
    val valor by animateFloatAsState(if (pressionado) escala else 1f, Movimento.molaToque(), label = "pressao")
    graphicsLayer { scaleX = valor; scaleY = valor }
}

/** Ícone de reproduzir/pausar que troca com uma pequena rotação de escala, sem piscar. */
@Composable
internal fun IconeReproducao(tocando: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        tocando, label = "reproduzir-pausar",
        transitionSpec = {
            (scaleIn(tween(Movimento.Curta, easing = Movimento.Entrada), initialScale = .6f) + fadeIn(tween(Movimento.Curta)))
                .togetherWith(scaleOut(tween(Movimento.Curta), targetScale = .6f) + fadeOut(tween(Movimento.Curta)))
        },
    ) { agora ->
        Icon(if (agora) Simbolo.Pausa else Simbolo.Reproduzir, if (agora) "Pausar" else "Reproduzir", modifier)
    }
}

/** Texto que muda de valor (faixa atual): o novo sobe enquanto o anterior sai por cima. */
@Composable
internal fun <T> TrocaVertical(valor: T, modifier: Modifier = Modifier, conteudo: @Composable (T) -> Unit) {
    AnimatedContent(
        valor, modifier, label = "troca-vertical",
        transitionSpec = {
            (slideInVertically(tween(Movimento.Media, easing = Movimento.Entrada)) { it / 2 } + fadeIn(tween(Movimento.Media)))
                .togetherWith(slideOutVertically(tween(Movimento.Curta, easing = Movimento.Saida)) { -it / 2 } + fadeOut(tween(Movimento.Curta)))
        },
    ) { conteudo(it) }
}

/** Valor de progresso que desliza entre as atualizações em vez de saltar. */
@Composable
internal fun progressoSuave(alvo: Float, intervaloMs: Int = 500): Float {
    val valor by animateFloatAsState(alvo.coerceIn(0f, 1f), tween(intervaloMs, easing = LinearEasing), label = "progresso")
    return valor
}

/**
 * Bloco de carregamento com brilho passando, no formato do que vai aparecer.
 * Parado quando o sistema pede para remover animações.
 */
@Composable
internal fun Esqueleto(modifier: Modifier) {
    val base = MaterialTheme.colorScheme.surfaceVariant
    val brilho = MaterialTheme.colorScheme.surface
    if (animacoesReduzidas()) {
        Box(modifier.clip(FormaCampo).background(base))
        return
    }
    val transicao = rememberInfiniteTransition(label = "esqueleto")
    val posicao by transicao.animateFloat(
        -1f, 2f, infiniteRepeatable(tween(1_200, easing = FastOutSlowInEasing)), label = "brilho",
    )
    BoxWithConstraints(modifier.clip(FormaCampo)) {
        val largura = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(
                    listOf(base, brilho.copy(alpha = .9f), base),
                    start = androidx.compose.ui.geometry.Offset(largura * posicao - largura / 2, 0f),
                    end = androidx.compose.ui.geometry.Offset(largura * posicao + largura / 2, 0f),
                ),
            ),
        )
    }
}

/** Confirmações táteis só nos momentos que contam: algo foi aceito ou recusado. */
internal class Tato(private val feedback: androidx.compose.ui.hapticfeedback.HapticFeedback) {
    fun confirmar() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    fun recusar() = feedback.performHapticFeedback(HapticFeedbackType.Reject)
    fun alternar(ligado: Boolean) = feedback.performHapticFeedback(if (ligado) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    fun marcar() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    /** Toque longo que começa a seleção na biblioteca. */
    fun segurar() = feedback.performHapticFeedback(HapticFeedbackType.LongPress)
}

@Composable
internal fun lembrarTato(): Tato {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Tato(feedback) }
}

/** Transição de opacidade para mudanças de estado. */
@Composable
internal fun alfaAnimado(visivel: Boolean, minimo: Float = 0f): Float =
    animateFloatAsState(if (visivel) 1f else minimo, tween(Movimento.Curta), label = "alfa").value

/**
 * Animação de conclusão com mola, traçado do visto e expansão da onda.
 * Com movimento reduzido, apresenta diretamente o estado final.
 */
@Composable
internal fun MarcaConcluido(cor: Color, modifier: Modifier = Modifier, tamanho: Dp = 28.dp, corVisto: Color = Color.White) {
    val reduzido = animacoesReduzidas()
    val disco = remember { Animatable(if (reduzido) 1f else 0f) }
    val visto = remember { Animatable(if (reduzido) 1f else 0f) }
    val onda = remember { Animatable(if (reduzido) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduzido) return@LaunchedEffect
        launch { disco.animateTo(1f, spring(dampingRatio = .55f, stiffness = Spring.StiffnessMediumLow)) }
        launch { delay(140); visto.animateTo(1f, tween(320, easing = Movimento.Entrada)) }
        launch { onda.animateTo(1f, tween(700, easing = LinearOutSlowInEasing)) }
    }
    val caminho = remember { Path() }
    val trecho = remember { Path() }
    val medida = remember { PathMeasure() }
    Canvas(modifier.size(tamanho)) {
        val raio = size.minDimension / 2
        if (onda.value < 1f) {
            drawCircle(cor.copy(alpha = (1f - onda.value) * .5f), radius = raio * (1f + onda.value * .9f), style = Stroke(2.dp.toPx()))
        }
        drawCircle(cor, radius = raio * disco.value.coerceAtLeast(0f))
        caminho.reset()
        caminho.moveTo(size.width * .28f, size.height * .52f)
        caminho.lineTo(size.width * .44f, size.height * .67f)
        caminho.lineTo(size.width * .73f, size.height * .37f)
        medida.setPath(caminho, false)
        trecho.reset()
        medida.getSegment(0f, medida.length * visto.value, trecho, true)
        drawPath(trecho, corVisto, style = Stroke(size.minDimension * .1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * Três barras de equalizador na faixa que está tocando. Paradas (mais
 * baixas) quando pausada ou com animações removidas.
 */
@Composable
internal fun Equalizador(tocando: Boolean, cor: Color, modifier: Modifier = Modifier) {
    val reduzido = animacoesReduzidas()
    val alturas = if (tocando && !reduzido) {
        val transicao = rememberInfiniteTransition(label = "equalizador")
        listOf(420, 560, 360).mapIndexed { i, duracao ->
            transicao.animateFloat(
                .25f, 1f, infiniteRepeatable(tween(duracao, delayMillis = i * 90, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "barra-$i",
            ).value
        }
    } else listOf(.45f, .8f, .6f)
    Canvas(modifier) {
        val largura = size.width / 5
        alturas.forEachIndexed { i, altura ->
            val h = size.height * altura
            drawRoundRect(
                cor, topLeft = Offset(largura * (i * 2), size.height - h), size = Size(largura, h),
                cornerRadius = CornerRadius(largura / 2),
            )
        }
    }
}

/**
 * Barra de progresso do download: trilho arredondado e preenchimento na cor
 * primária com um brilho que corre enquanto a transferência avança. Sem
 * [progresso], o brilho percorre a barra inteira (tamanho desconhecido).
 * [concluida] enche a barra e troca a cor para a de sucesso.
 */
@Composable
internal fun BarraDownload(progresso: Float?, modifier: Modifier = Modifier, concluida: Boolean = false, corConcluida: Color = Color.Unspecified) {
    val cores = MaterialTheme.colorScheme
    val reduzido = animacoesReduzidas()
    val alvo = if (concluida) 1f else progresso ?: 0f
    val valor by animateFloatAsState(alvo, if (concluida) tween(420, easing = Movimento.Entrada) else tween(300, easing = LinearEasing), label = "barra")
    val cor by androidx.compose.animation.animateColorAsState(if (concluida) corConcluida else cores.primary, tween(Movimento.Longa), label = "cor-barra")
    val brilho = if (!reduzido && !concluida) {
        rememberInfiniteTransition(label = "brilho-barra").animateFloat(
            -0.3f, 1.3f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "brilho",
        ).value
    } else null
    val trilho = cores.primary.copy(alpha = .14f)
    Canvas(modifier.fillMaxWidth().height(8.dp).semantics {
        progressBarRangeInfo = when {
            concluida -> ProgressBarRangeInfo(1f, 0f..1f)
            progresso == null -> ProgressBarRangeInfo.Indeterminate
            else -> ProgressBarRangeInfo(progresso.coerceIn(0f, 1f), 0f..1f)
        }
    }) {
        val raio = CornerRadius(size.height / 2)
        drawRoundRect(trilho, cornerRadius = raio)
        val indeterminado = progresso == null && !concluida
        val preenchido = if (indeterminado) size.width else size.width * valor
        if (!indeterminado && preenchido > 0f) drawRoundRect(cor, size = Size(preenchido.coerceAtLeast(size.height), size.height), cornerRadius = raio)
        if (indeterminado && reduzido) {
            drawRoundRect(cor, topLeft = Offset(size.width * .36f, 0f), size = Size(size.width * .28f, size.height), cornerRadius = raio)
        }
        if (brilho != null) {
            val faixa = size.width * .28f
            val centro = size.width * brilho
            val base = if (indeterminado) cor.copy(alpha = .55f) else Color.White.copy(alpha = .35f)
            val inicio = (centro - faixa / 2).coerceAtLeast(0f)
            val fim = (centro + faixa / 2).coerceAtMost(preenchido)
            if (fim > inicio) {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, base, Color.Transparent), startX = centro - faixa / 2, endX = centro + faixa / 2),
                    topLeft = Offset(inicio, 0f), size = Size(fim - inicio, size.height), cornerRadius = raio,
                )
            }
        }
    }
}
