package com.mediaflow.android.ui

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.LocalContentColor
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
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
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import kotlin.math.abs
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
 * - Durações: 120 ms (estado de um controle), 200 ms (conteúdo que entra ou
 *   troca) e 280 ms (tela inteira, como o player). Medido num aparelho de
 *   120 Hz: acima disto a tela responde na hora e ainda assim parece lenta.
 * - Curvas: entrada desacelerada (o elemento chega e assenta) e saída
 *   acelerada (some sem disputar atenção); molas sem quique para o toque.
 * - Nada é animado só por decoração: cada animação mostra de onde algo veio,
 *   para onde foi ou que um toque foi recebido.
 * - O que se repete a cada quadro é lido só no desenho: a tela não é refeita
 *   para mover uma barra, e acompanha 90 ou 120 Hz.
 *
 * O Compose segue a escala de animação do Android: com "Remover animações"
 * (acessibilidade) ou a escala em 0, as transições terminam na hora. O que é
 * contínuo, como a luz na marca, fica parado nesse caso ([animacoesReduzidas]).
 */
internal object Movimento {
    const val Curta = 120
    const val Media = 200
    const val Longa = 280

    /** Entrada: desacelera e assenta (Material "emphasized decelerate"). */
    val Entrada = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Saída: acelera para fora (Material "emphasized accelerate"). */
    val Saida = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    /** Um traço à mão: sai devagar, corre e pousa. */
    val Traco = CubicBezierEasing(0.45f, 0.05f, 0.2f, 1f)

    fun <T> mola() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 700f)
    /** Peças que deslizam até a escolhida: passam um fio do ponto e assentam. */
    fun <T> molaViva() = spring<T>(dampingRatio = .78f, stiffness = 650f)
    /** Página que acompanha o dedo: assenta rápido, com um fio de vida no fim. */
    fun pagina() = spring(dampingRatio = .92f, stiffness = 650f, visibilityThreshold = .5f)
    /** A capa que toma o lugar da outra: chega sem passar do ponto. */
    fun troca() = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 700f, visibilityThreshold = 1f)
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

private fun deslize() = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f, visibilityThreshold = IntOffset.VisibilityThreshold)

/** Tela que se abre por cima (Sobre, Termos, Atualização): entra pela direita, cobrindo a anterior, e sai pelo mesmo lado. */
internal fun <T> AnimatedContentTransitionScope<T>.trocaProfunda(abrindo: Boolean): ContentTransform =
    if (abrindo) {
        slideInHorizontally(deslize()) { it }.togetherWith(slideOutHorizontally(deslize()) { -it / 4 }).using(null).apply { targetContentZIndex = 1f }
    } else {
        slideInHorizontally(deslize()) { -it / 4 }.togetherWith(slideOutHorizontally(deslize()) { it }).using(null).apply { targetContentZIndex = -1f }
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
    val valor = animateFloatAsState(if (pressionado) escala else 1f, Movimento.molaToque(), label = "pressao")
    graphicsLayer { scaleX = valor.value; scaleY = valor.value }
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

/**
 * O arrasto para o lado que começa nesta peça é só dela. Numa barra dentro de uma página que também
 * desliza, um gesto rápido passaria do limite das duas no mesmo instante, e moveria a página junto.
 */
internal fun Modifier.arrastoSoDaqui() = pointerInput(Unit) {
    awaitEachGesture {
        val toque = awaitFirstDown(requireUnconsumed = false)
        var dela = false
        while (true) {
            // A peça, que está por dentro, já recebeu este movimento; quem está em volta ainda não.
            val mudanca = awaitPointerEvent().changes.firstOrNull { it.id == toque.id } ?: break
            if (!mudanca.pressed) break
            if (abs(mudanca.position.x - toque.position.x) > viewConfiguration.touchSlop) dela = true
            if (dela) mudanca.consume()
        }
    }
}

/** Valor de progresso que desliza entre as atualizações em vez de saltar. */
@Composable
internal fun progressoSuave(alvo: Float, intervaloMs: Int = 500): State<Float> =
    animateFloatAsState(alvo.coerceIn(0f, 1f), tween(intervaloMs, easing = LinearEasing), label = "progresso")

/**
 * Falso enquanto a tela ainda recebe as medidas da janela. A altura do relógio chega um quadro depois
 * do conteúdo; sem esta espera, a lista inteira desceria deslizando a cada abertura e a cada giro.
 */
internal val LocalLugaresFirmes = compositionLocalOf { true }

/** A linha que entra, sai ou muda de posição na lista anda até o lugar novo, em vez de saltar. */
@Composable
internal fun LazyItemScope.lugarNaLista(
    entrada: FiniteAnimationSpec<Float>? = Movimento.mola(),
    saida: FiniteAnimationSpec<Float>? = Movimento.mola(),
): Modifier = if (LocalLugaresFirmes.current) Modifier.animateItem(fadeInSpec = entrada, fadeOutSpec = saida) else Modifier

/** Falso dentro de uma tela que já chega deslizando. */
internal val LocalChegadaDasPecas = staticCompositionLocalOf { true }

/**
 * Peças de uma tela que acabou de abrir: chegam subindo, as de cima primeiro.
 * Quem está mais abaixo espera um pouco mais; fora da tela, não há espera.
 */
internal fun Modifier.surgirEmOrdem(): Modifier = composed {
    if (!LocalChegadaDasPecas.current || animacoesReduzidas()) return@composed Modifier
    // Já apresentada: voltar a ela (rolagem, rotação) não repete a chegada.
    var pronta by rememberSaveable { mutableStateOf(false) }
    val progresso = remember { Animatable(if (pronta) 1f else 0f) }
    // A posição só escolhe a espera: sem ela, a peça aparece do mesmo jeito, na hora.
    val altura = remember { floatArrayOf(0f) }
    val medida = LocalWindowInfo.current.containerSize.height.coerceAtLeast(1)
    val aberta = LocalAberta.current
    LaunchedEffect(aberta) {
        if (!aberta || progresso.value == 1f) return@LaunchedEffect
        withFrameNanos { }
        pronta = true
        val fracao = (altura[0] / medida).takeIf { it.isFinite() } ?: 0f
        delay((fracao.coerceIn(0f, 1f) * 60).toLong())
        progresso.animateTo(1f, spring(dampingRatio = .88f, stiffness = 650f))
    }
    val salto = with(LocalDensity.current) { 28.dp.toPx() }
    onPlaced { altura[0] = it.positionInWindow().y }.graphicsLayer {
        // Aparece logo e ainda se move: a tela nunca fica vazia à espera.
        alpha = (progresso.value * 2.5f).coerceIn(0f, 1f)
        translationY = (1f - progresso.value) * salto
    }
}

/** Seta de abrir e recolher: gira até o outro sentido, em vez de trocar de desenho. */
@Composable
internal fun SetaDeAbrir(aberta: Boolean, descricao: String? = null, modifier: Modifier = Modifier, cor: Color = LocalContentColor.current) {
    val giro = animateFloatAsState(if (aberta) 180f else 0f, Movimento.molaViva(), label = "seta")
    Icon(Simbolo.Expandir, descricao, modifier.graphicsLayer { rotationZ = giro.value }, tint = cor)
}

/** O símbolo salta de leve quando o destino dele passa a ser o escolhido. */
@Composable
internal fun Modifier.saltarAoEscolher(escolhido: Boolean): Modifier {
    val salto = remember { Animatable(1f) }
    var antes by remember { mutableStateOf(escolhido) }
    LaunchedEffect(escolhido) {
        if (escolhido && !antes) salto.snapTo(.7f)
        antes = escolhido
        // Também desfaz um salto interrompido por outra troca.
        if (salto.value != 1f) salto.animateTo(1f, spring(dampingRatio = .42f, stiffness = 480f))
    }
    return graphicsLayer { scaleX = salto.value; scaleY = salto.value }
}

/** Os três gestos da logo, na ordem em que a mão os faria: a perna e o arco, o segundo arco e a seta. */
internal class TracoMedido {
    private val partes = Simbolo.TracoDaMarca.split("M").filter { it.isNotBlank() }
        .map { parte -> PathMeasure().apply { setPath(PathParser().parsePathString("M$parte").toPath(), false) } }
    private val total = partes.sumOf { it.length.toDouble() }.toFloat()
    private val trecho = Path()

    /** O pedaço entre [de] e [ate] (0 a 1 do traço inteiro). */
    fun entre(de: Float, ate: Float): Path {
        trecho.reset()
        var antes = 0f
        for (parte in partes) {
            val a = de * total - antes
            val b = ate * total - antes
            if (b > 0f && a < parte.length) parte.getSegment(a.coerceAtLeast(0f), b.coerceAtMost(parte.length), trecho, true)
            antes += parte.length
        }
        return trecho
    }
}

internal const val EspessuraDaMarca = 2.98f

/** A marca em traço grande, saindo pela direita e por baixo, um tom abaixo do fundo; ela se desenha quando a tela abre. */
internal fun Modifier.marcaAoFundo(): Modifier = composed {
    val reduzido = animacoesReduzidas()
    var desenhada by rememberSaveable { mutableStateOf(false) }
    val progresso = remember { Animatable(if (desenhada || reduzido) 1f else 0f) }
    val aberta = LocalAberta.current
    LaunchedEffect(aberta) {
        if (aberta && progresso.value < 1f) { desenhada = true; progresso.animateTo(1f, tween(1_100, delayMillis = 120, easing = Movimento.Traco)) }
    }
    val marca = remember { TracoMedido() }
    drawWithCache {
        val lado = 236.dp.toPx()
        val escala = lado / 24f
        val subida = 14.dp.toPx()
        val traco = Stroke(EspessuraDaMarca, cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            clipRect {
                withTransform({
                    translate(this@onDrawBehind.size.width - lado * .8f, -subida)
                    scale(escala, escala, Offset.Zero)
                }) { if (progresso.value > 0f) drawPath(marca.entre(0f, progresso.value), Color.Black.copy(alpha = .13f), style = traco) }
            }
        }
    }
}

/** Espera por algo que não informa progresso: a luz percorre o traço da logo. */
@Composable
internal fun MarcaFluindo(cor: Color, modifier: Modifier = Modifier) {
    val marca = remember { TracoMedido() }
    val luz = if (animacoesReduzidas()) null else rememberInfiniteTransition(label = "marca")
        .animateFloat(0f, 1.35f, infiniteRepeatable(tween(1_500, easing = Movimento.Traco)), label = "luz")
    Canvas(modifier) {
        val escala = size.minDimension / 24f
        val traco = Stroke(EspessuraDaMarca, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({ scale(escala, escala, Offset.Zero) }) {
            drawPath(marca.entre(0f, 1f), cor.copy(alpha = if (luz == null) 1f else .2f), style = traco)
            val ponta = luz?.value ?: return@withTransform
            drawPath(marca.entre((ponta - .35f).coerceAtLeast(0f), ponta.coerceAtMost(1f)), cor, style = traco)
        }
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

private val BarrasParadas = floatArrayOf(.45f, .8f, .6f)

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
            )
        }
    } else null
    Canvas(modifier) {
        val largura = size.width / 5
        repeat(3) { i ->
            val h = size.height * (alturas?.get(i)?.value ?: BarrasParadas[i])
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
    val valor = animateFloatAsState(alvo, if (concluida) tween(420, easing = Movimento.Entrada) else tween(300, easing = LinearEasing), label = "barra")
    val cor by androidx.compose.animation.animateColorAsState(if (concluida) corConcluida else cores.primary, tween(Movimento.Longa), label = "cor-barra")
    val brilho = if (!reduzido && !concluida) {
        rememberInfiniteTransition(label = "brilho-barra").animateFloat(
            -0.3f, 1.3f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "brilho",
        )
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
        val preenchido = if (indeterminado) size.width else size.width * valor.value
        if (!indeterminado && preenchido > 0f) drawRoundRect(cor, size = Size(preenchido.coerceAtLeast(size.height), size.height), cornerRadius = raio)
        if (indeterminado && reduzido) {
            drawRoundRect(cor, topLeft = Offset(size.width * .36f, 0f), size = Size(size.width * .28f, size.height), cornerRadius = raio)
        }
        if (brilho != null) {
            val faixa = size.width * .28f
            val centro = size.width * brilho.value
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
