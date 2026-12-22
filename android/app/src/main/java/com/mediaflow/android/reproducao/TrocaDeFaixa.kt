package com.mediaflow.android.reproducao

import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInWindow
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import com.mediaflow.android.ui.entre
import com.mediaflow.android.ui.Tato
import com.mediaflow.android.ui.Passagem
import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.lembrarTato

/**
 * O que liga o miniplayer ao player: os dois são a mesma peça em tamanhos
 * diferentes. As áreas são medidas nos lugares de verdade, e [passagem] diz em
 * que ponto do caminho ela está.
 */
@Stable
internal class LigacaoDoPlayer(val passagem: Passagem, private val escopo: CoroutineScope, private val aoDecidir: (Boolean) -> Unit) {
    var mini by mutableStateOf(Rect.Zero)
    var capaMini by mutableStateOf(Rect.Zero)
    var capaCheia by mutableStateOf(Rect.Zero)

    /** Um pixel do dedo é um pixel do topo do player. */
    private val percurso get() = mini.top.coerceAtLeast(600f)

    @Composable
    fun arrastar(aberto: Boolean, habilitado: Boolean = true): Modifier = Modifier.draggable(
        rememberDraggableState { delta -> escopo.launch { passagem.mover(-delta / percurso) } }, Orientation.Vertical, habilitado,
        onDragStopped = { velocidade ->
            val abrir = passagem.decidir(aberto, -velocidade / percurso)
            escopo.launch { passagem.levar(abrir, -velocidade / percurso) }
            aoDecidir(abrir)
        },
    )
}

/** Arrastar para o lado troca a faixa: o nome e a capa vão com o dedo, e a outra chega pelo lado oposto. */
@Stable
internal class TrocaDeFaixa(private val reprodutor: Reprodutor, private val escopo: CoroutineScope, private val tato: Tato, private val limite: Float) {
    private val valor = Animatable(0f)
    /** Conta os arrastos: um novo toma o lugar do que ainda estava terminando. */
    private var gesto = 0
    var estado by mutableStateOf(EstadoMusica())
    val desvio get() = valor.value
    val nitidez get() = (1f - abs(valor.value) / (limite * 2.4f)).coerceIn(0f, 1f)

    private fun temVizinha(paraFrente: Boolean) = estado.fila.size > 1 &&
        (estado.repeticao == Player.REPEAT_MODE_ALL || estado.aleatorio || if (paraFrente) estado.indice < estado.fila.lastIndex else estado.indice > 0)

    @Composable
    fun arrastar(): Modifier = Modifier.draggable(
        rememberDraggableState { delta ->
            // Sem faixa daquele lado, o arrasto resiste.
            val solto = temVizinha(valor.value + delta < 0f)
            escopo.launch { valor.snapTo(valor.value + if (solto) delta else delta * .25f) }
        }, Orientation.Horizontal,
        onDragStarted = { gesto++ },
        onDragStopped = { velocidade -> escopo.launch { soltar(velocidade) } },
    )

    private suspend fun soltar(velocidade: Float) {
        val meu = gesto
        val chegaria = valor.value + velocidade * .12f
        val paraFrente = chegaria < 0f
        if (abs(chegaria) < limite || !temVizinha(paraFrente)) {
            valor.animateTo(0f, Movimento.mola(), velocidade)
            return
        }
        tato.marcar()
        val sentido = if (paraFrente) -1f else 1f
        val antes = estado.atual?.id to estado.indice
        try {
            valor.animateTo(sentido * limite * 2.4f, spring(stiffness = 900f, visibilityThreshold = 1f), velocidade)
        } finally {
            // Pegar de novo no meio da saída não desfaz a troca que já foi decidida.
            if (paraFrente) reprodutor.proxima() else reprodutor.faixaAnterior()
        }
        withTimeoutOrNull(700) { snapshotFlow { estado.atual?.id to estado.indice }.first { it != antes } }
        if (gesto != meu) return
        valor.snapTo(-sentido * limite * 1.6f)
        valor.animateTo(0f, spring(dampingRatio = .82f, stiffness = 380f))
    }
}

@Composable
internal fun rememberTrocaDeFaixa(reprodutor: Reprodutor, estado: EstadoMusica): TrocaDeFaixa {
    val escopo = rememberCoroutineScope()
    val tato = lembrarTato()
    val limite = with(LocalDensity.current) { 72.dp.toPx() }
    return remember(reprodutor, limite) { TrocaDeFaixa(reprodutor, escopo, tato, limite) }.also { SideEffect { it.estado = estado } }
}

/** O lugar da capa no player: a imagem é desenhada por baixo dele, vinda do miniplayer. */
@Composable
internal fun LugarDaCapa(ligacao: LigacaoDoPlayer, modifier: Modifier) = Box(modifier.onGloballyPositioned { if (ligacao.passagem.fracao == 1f || ligacao.capaCheia.width <= 0f) ligacao.capaCheia = Rect(it.positionInWindow() - it.findRootCoordinates().positionInWindow(), it.size.toSize()) })

/** Uma capa só, do tamanho em que a passagem estiver: miniatura no começo, de ponta a ponta no fim. */
@Composable
internal fun CapaViajante(capa: Any?, ligacao: LigacaoDoPlayer, troca: TrocaDeFaixa) {
    val contexto = LocalContext.current
    val densidade = LocalDensity.current
    // O tamanho muda a cada quadro: a imagem é lida inteira uma vez, e não de novo a cada medida.
    val pedido = remember(capa) { capa?.let { pedidoDaCapa(contexto, it) } }
    // Na troca de faixa, a capa de antes fica até a nova estar pronta: o lugar nunca aparece vazio.
    var anterior by remember { mutableStateOf<Painter?>(null) }
    val raio = with(densidade) { 10.dp.toPx() }
    fun area(): Rect {
        val cheia = ligacao.capaCheia
        val mini = ligacao.capaMini.takeIf { it.width > 0f } ?: Rect(cheia.center, cheia.width * .2f)
        val fracao = ligacao.passagem.fracao
        // De lado ela abre antes de crescer: a capa preenche a peça em vez de deixar um vão.
        val lados = 1f - (1f - fracao) * (1f - fracao) * (1f - fracao)
        val largura = entre(mini, cheia, lados)
        val altura = entre(mini, cheia, fracao)
        return Rect(largura.left, altura.top, largura.right, altura.bottom)
    }
    Box(
        Modifier.layout { medida, limites ->
            val a = area()
            val peca = medida.measure(Constraints.fixed(a.width.roundToInt().coerceAtLeast(0), a.height.roundToInt().coerceAtLeast(0)))
            layout(limites.maxWidth, limites.maxHeight) { peca.place(a.left.roundToInt(), a.top.roundToInt()) }
        }.graphicsLayer {
            val fracao = ligacao.passagem.fracao
            translationX = troca.desvio * (1f + fracao)
            alpha = if (ligacao.capaCheia.width <= 0f) 0f else troca.nitidez
            clip = true
            shape = RoundedCornerShape(CornerSize(raio * (1f - fracao)))
        }.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (pedido == null) Icon(Simbolo.Nota, null, Modifier.fillMaxSize(.28f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            anterior?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            AsyncImage(
                pedido, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                onSuccess = { anterior = it.painter }, onError = { anterior = null },
            )
        }
    }
}

/** O tamanho original serve à miniatura e à tela inteira, e fica na memória para as duas. */
private fun pedidoDaCapa(contexto: Context, capa: Any) = ImageRequest.Builder(contexto).data(capa).size(coil3.size.Size.ORIGINAL).build()

/** Com o player aberto, as capas das faixas ao lado já ficam prontas para a troca. */
@Composable
internal fun PrepararVizinhas(estado: EstadoMusica, capaDaFaixa: @Composable (String) -> Any?) {
    val contexto = LocalContext.current
    listOf(estado.indice + 1, estado.indice - 1).forEach { posicao ->
        val capa = estado.fila.getOrNull(posicao)?.let { key(it.id) { capaDaFaixa(it.id) } } ?: return@forEach
        LaunchedEffect(capa) { SingletonImageLoader.get(contexto).enqueue(pedidoDaCapa(contexto, capa)) }
    }
}
