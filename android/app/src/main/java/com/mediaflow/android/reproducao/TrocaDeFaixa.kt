package com.mediaflow.android.reproducao

import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInWindow
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.media3.common.Player
import androidx.compose.animation.core.animate
import androidx.compose.ui.layout.onSizeChanged
import com.mediaflow.android.ui.entre
import com.mediaflow.android.ui.Tato
import com.mediaflow.android.ui.Passagem
import coil3.request.ImageRequest
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.CornerSize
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

/** A posição ao lado de [indice] na fila; com a repetição da fila inteira, ela dá a volta. Nula onde não há nenhuma. */
internal fun vizinhaDe(indice: Int, tamanho: Int, daVolta: Boolean, paraFrente: Boolean): Int? {
    if (tamanho < 2) return null
    val i = indice + if (paraFrente) 1 else -1
    return if (i in 0 until tamanho) i else if (daVolta) Math.floorMod(i, tamanho) else null
}

/** De que lado chega a faixa [para]: no fim da fila que se repete, a primeira também vem pela frente. */
internal fun chegaPelaFrente(de: Int, para: Int, tamanho: Int, daVolta: Boolean): Boolean =
    if (daVolta && tamanho > 2 && de == tamanho - 1 && para == 0) true else if (daVolta && tamanho > 2 && de == 0 && para == tamanho - 1) false else para > de

internal data class Lugar(val faixa: Faixa, val indice: Int)

/**
 * Trocar de faixa é virar uma página: a capa seguinte vem colada na atual, e as
 * duas andam com o dedo. A música muda no instante em que ele solta; o resto do
 * caminho é só a imagem chegando. O botão, o fim da faixa e a notificação fazem
 * o mesmo movimento.
 */
@Stable
internal class TrocaDeFaixa(private val reprodutor: Reprodutor, private val escopo: CoroutineScope, private val tato: Tato, private val limite: Float) {
    /** Quanto a faixa anda até dar lugar à outra: a largura da peça. */
    var passo by mutableFloatStateOf(limite * 2.4f)
    var desvio by mutableFloatStateOf(0f)
        private set
    private var estado by mutableStateOf(EstadoMusica())
    /** Durante a troca, quem está saindo e quem chega; o player pode já estar na nova. */
    private var saindo by mutableStateOf<Lugar?>(null)
    private var chegando by mutableStateOf<Lugar?>(null)
    private var chegaPelaFrente by mutableStateOf(true)
    private var caminho: Job? = null

    private val daVolta get() = estado.repeticao == Player.REPEAT_MODE_ALL
    val centro: Lugar? get() = saindo ?: estado.atual?.let { Lugar(it, estado.indice) }

    fun vizinha(paraFrente: Boolean): Lugar? {
        chegando?.let { return if (paraFrente == chegaPelaFrente) it else null }
        val i = vizinhaDe(centro?.indice ?: return null, estado.fila.size, daVolta, paraFrente) ?: return null
        return estado.fila.getOrNull(i)?.let { Lugar(it, i) }
    }

    /** 0 com a faixa no lugar; 1 quando a outra o tomou. */
    val andado get() = (abs(desvio) / passo).coerceIn(0f, 1f)
    /** A que ocupa a maior parte do lugar: é o nome dela que se lê. */
    val mostrada: Lugar? get() = if (andado < .5f) centro else vizinha(desvio < 0f) ?: centro

    /** O nome sai com a faixa que vai e volta com a que chega, sem duas linhas de texto se cruzando. */
    val texto = Modifier.graphicsLayer {
        val p = andado
        translationX = (if (p < .5f) desvio else desvio - (if (desvio < 0f) -passo else passo)) * .4f
        alpha = abs(1f - 2f * p)
    }

    @Composable
    fun arrastar(): Modifier = Modifier.draggable(
        rememberDraggableState { delta ->
            // Sem faixa daquele lado, o arrasto resiste.
            desvio = (desvio + if (vizinha(desvio + delta < 0f) != null) delta else delta * .25f).coerceIn(-passo, passo)
        }, Orientation.Horizontal,
        onDragStarted = { assumir() },
        onDragStopped = { velocidade -> soltar(velocidade) },
    )

    /** O dedo pegou a peça no meio do caminho: o que já foi decidido vale, e ele segue dali. */
    private fun assumir() {
        caminho?.cancel()
        val nova = chegando ?: return
        desvio += if (chegaPelaFrente) passo else -passo
        saindo = nova
        chegando = null
        confirmar()
    }

    private fun soltar(velocidade: Float) {
        val chegaria = desvio + velocidade * .12f
        val nova = if (abs(chegaria) < limite) null else vizinha(chegaria < 0f)
        if (nova == null) { caminho = escopo.launch { andar(0f, velocidade); assentar() }; return }
        tato.marcar()
        trocar(centro ?: return, nova, chegaria < 0f, velocidade)
        if (chegaria < 0f) reprodutor.proxima() else reprodutor.faixaAnterior()
    }

    /** O botão de próxima: o mesmo movimento, sem esperar a resposta do serviço. */
    fun avancar() {
        assumir()
        val de = centro
        val nova = vizinha(true)
        if (de != null && nova != null) trocar(de, nova, true, 0f)
        reprodutor.proxima()
    }

    private fun trocar(de: Lugar, nova: Lugar, pelaFrente: Boolean, velocidade: Float) {
        caminho?.cancel()
        saindo = de
        chegando = nova
        chegaPelaFrente = pelaFrente
        caminho = escopo.launch {
            andar(if (pelaFrente) -passo else passo, velocidade)
            // No mesmo quadro: a que chegou vira o centro, e o desvio zera. Nada muda na tela.
            saindo = nova
            chegando = null
            desvio = 0f
            assentar()
        }
    }

    /** O player confirma em instantes; se ele foi para outra faixa, é a dele que vale. */
    private suspend fun assentar() {
        confirmar()
        if (saindo == null) return
        delay(700)
        saindo = null
    }

    private suspend fun andar(ate: Float, velocidade: Float) = animate(desvio, ate, velocidade, Movimento.troca()) { valor, _ -> desvio = valor.coerceIn(-passo, passo) }

    private fun confirmar() { if (chegando == null && saindo?.faixa?.id == estado.atual?.id) saindo = null }

    /** O que o player diz. Uma mudança que não partiu daqui (fim da faixa, notificação, fila) também desliza. */
    fun receber(novo: EstadoMusica) {
        val antes = estado
        if (antes == novo) return
        estado = novo
        val de = antes.atual ?: return
        val para = novo.atual ?: return
        if (saindo != null) { confirmar(); return }
        val mesmaFila = antes.fila.size == novo.fila.size && novo.fila.any { it.id == de.id }
        if (de.id == para.id || desvio != 0f || !mesmaFila) return
        trocar(Lugar(de, antes.indice), Lugar(para, novo.indice), chegaPelaFrente(antes.indice, novo.indice, novo.fila.size, daVolta), 0f)
    }
}

@Composable
internal fun rememberTrocaDeFaixa(reprodutor: Reprodutor, estado: EstadoMusica): TrocaDeFaixa {
    val escopo = rememberCoroutineScope()
    val tato = lembrarTato()
    val limite = with(LocalDensity.current) { 56.dp.toPx() }
    return remember(reprodutor, limite) { TrocaDeFaixa(reprodutor, escopo, tato, limite).apply { receber(estado) } }.also { SideEffect { it.receber(estado) } }
}

/** O lugar da capa no player: a imagem é desenhada por baixo dele, vinda do miniplayer. */
@Composable
internal fun LugarDaCapa(ligacao: LigacaoDoPlayer, modifier: Modifier) = Box(modifier.onGloballyPositioned { if (ligacao.passagem.fracao == 1f || ligacao.capaCheia.width <= 0f) ligacao.capaCheia = Rect(it.positionInWindow() - it.findRootCoordinates().positionInWindow(), it.size.toSize()) })

/** Uma peça só, do tamanho em que a passagem estiver: miniatura no começo, de ponta a ponta no fim. Dentro dela, as capas passam. */
@Composable
internal fun CapaViajante(ligacao: LigacaoDoPlayer, troca: TrocaDeFaixa, capaDaFaixa: @Composable (String) -> Any?, comVizinhas: Boolean) {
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
    val raio = with(LocalDensity.current) { 10.dp.toPx() }
    val centro = troca.centro
    val lados = if (comVizinhas) listOf(troca.vizinha(false) to -1, centro to 0, troca.vizinha(true) to 1) else listOf(centro to 0)
    Box(
        Modifier.layout { medida, limites ->
            val a = area()
            val peca = medida.measure(Constraints.fixed(a.width.roundToInt().coerceAtLeast(0), a.height.roundToInt().coerceAtLeast(0)))
            layout(limites.maxWidth, limites.maxHeight) { peca.place(a.left.roundToInt(), a.top.roundToInt()) }
        }.onSizeChanged { if (it.width > 0) troca.passo = it.width.toFloat() }.graphicsLayer {
            alpha = if (ligacao.capaCheia.width <= 0f) 0f else 1f
            clip = true
            shape = RoundedCornerShape(CornerSize(raio * (1f - ligacao.passagem.fracao)))
        }.background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val vistas = HashSet<String>()
        // O centro primeiro: numa fila de duas faixas, a mesma é a de trás e a da frente, e só a segunda ganha outro nome.
        lados.sortedBy { abs(it.second) }.forEach { (lugar, posicao) ->
            if (lugar == null) return@forEach
            // A capa que chega já está pronta, e continua a mesma peça quando vira o centro: nada é lido de novo.
            key(if (vistas.add(lugar.faixa.id)) lugar.faixa.id else "${lugar.faixa.id}:$posicao") {
                CapaNoLugar(capaDaFaixa(lugar.faixa.id), Modifier.matchParentSize().graphicsLayer { translationX = troca.desvio + posicao * size.width })
            }
        }
    }
}

@Composable
private fun CapaNoLugar(capa: Any?, modifier: Modifier) {
    val contexto = LocalContext.current
    // O tamanho muda a cada quadro: a imagem é lida inteira uma vez, e não de novo a cada medida.
    val pedido = remember(capa) { capa?.let { ImageRequest.Builder(contexto).data(it).size(coil3.size.Size.ORIGINAL).build() } }
    // Se a capa desta mesma faixa melhora, a de antes fica até a nova estar pronta.
    var anterior by remember { mutableStateOf<Painter?>(null) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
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
