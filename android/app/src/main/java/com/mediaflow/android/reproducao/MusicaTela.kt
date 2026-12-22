package com.mediaflow.android.reproducao

import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.material3.LocalContentColor
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import com.mediaflow.android.ui.entre
import com.mediaflow.android.ui.Tato
import com.mediaflow.android.ui.RecorteDaPassagem
import com.mediaflow.android.ui.Passagem
import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import androidx.compose.foundation.Image
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import com.mediaflow.android.motor.encerrar
import com.mediaflow.android.ui.Acoes
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.Equalizador
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCapa
import com.mediaflow.android.ui.CorDoRelogio
import com.mediaflow.android.ui.FormaPainel
import com.mediaflow.android.ui.IconeReproducao
import com.mediaflow.android.ui.LarguraMaxima
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.PinoDeslizante
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TrilhaDeslizante
import com.mediaflow.android.ui.arrastoSoDaqui
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.TrocaVertical
import com.mediaflow.android.ui.tomDaCapa
import com.mediaflow.android.ui.duracao
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.pressionavel

/** De quanto em quanto tempo a posição é lida do player. */
private const val PassoDaPosicao = 500L

/** Posição atualizada enquanto o composable está visível e a música toca. */
@Composable
private fun rememberPosicao(reprodutor: Reprodutor, estado: EstadoMusica): MutableLongState {
    val posicao = remember { mutableLongStateOf(reprodutor.posicao()) }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ciclo, estado.tocando, estado.indice, estado.atual?.id, estado.ligada, estado.saltos) {
        // Com o app fora da tela ninguém vê a barra: a leitura para e recomeça na volta.
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            posicao.longValue = reprodutor.posicao()
            while (estado.tocando) {
                delay(PassoDaPosicao)
                posicao.longValue = reprodutor.posicao()
            }
        }
    }
    return posicao
}

/** Faixa atual acima da navegação, no tom da capa. Sem sessão de música, não ocupa espaço. */
@Composable
internal fun Miniplayer(reprodutor: Reprodutor, estado: EstadoMusica, capa: Any?, ligacao: LigacaoDoPlayer, aoExpandir: () -> Unit) {
    val atual = estado.atual ?: return
    val alvo = tomDaCapa(capa)
    val tom by animateColorAsState(alvo, tween(Movimento.Longa), label = "tom-miniplayer")
    TemaDaCapa(alvo) {
        val cores = MaterialTheme.colorScheme
        val posicao by rememberPosicao(reprodutor, estado)
        val densidade = LocalDensity.current
        val largura = with(densidade) { LocalWindowInfo.current.containerSize.width.toDp() }
        val compacto = largura < 360.dp
        val troca = rememberTrocaDeFaixa(reprodutor, estado)
        Column(Modifier.fillMaxWidth().onGloballyPositioned { ligacao.mini = it.boundsInRoot() }.drawBehind { drawRect(tom) }) {
            Row(
                // Para cima, abre o player preso ao dedo; para os lados, troca a faixa.
                Modifier.fillMaxWidth().then(ligacao.arrastar(aberto = false)).then(troca.arrastar())
                    .clickable(onClickLabel = "Abrir o player", onClick = aoExpandir)
                    .padding(start = Margem, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!compacto) {
                    Miniatura(capa, 0, audio = true, Modifier.size(44.dp).onGloballyPositioned { ligacao.capaMini = it.boundsInRoot() })
                    Spacer(Modifier.width(12.dp))
                } else SideEffect { ligacao.capaMini = Rect.Zero }
                Column(Modifier.weight(1f).clipToBounds().graphicsLayer { translationX = troca.desvio; alpha = troca.nitidez }) {
                    TrocaVertical(atual.titulo) { titulo ->
                        Text(titulo, Modifier.basicMarquee(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                    // Usa o estado do controlador de mídia.
                    val situacao = when {
                        estado.erro != null -> "Falha na reprodução"
                        estado.carregando -> "Carregando"
                        estado.tocando -> "Tocando"
                        else -> "Pausado"
                    }
                    Text(
                        if (compacto) "$situacao, ${estado.indice + 1}/${estado.fila.size}" else "$situacao, ${estado.indice + 1} de ${estado.fila.size}",
                        maxLines = if (compacto) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (estado.erro != null) cores.error else cores.onSurfaceVariant,
                    )
                }
                IconButton(onClick = reprodutor::alternar) { IconeReproducao(estado.tocando) }
                IconButton(onClick = reprodutor::proxima, enabled = estado.indice < estado.fila.lastIndex || estado.repeticao != Player.REPEAT_MODE_OFF) {
                    Icon(Simbolo.Proxima, "Próxima faixa")
                }
                // Encerra a música e fecha o miniplayer (a fila de música esvazia; nenhum arquivo é apagado).
                IconButton(onClick = reprodutor::encerrar) {
                    Icon(Simbolo.Fechar, "Encerrar reprodução", tint = cores.onSurfaceVariant)
                }
            }
            val progresso = posicaoSuave(posicao, estado.duracao)
            LinearProgressIndicator(
                progress = { progresso.value },
                modifier = Modifier.fillMaxWidth().height(2.dp), color = cores.primary,
                trackColor = cores.outlineVariant, gapSize = 0.dp, strokeCap = StrokeCap.Butt, drawStopIndicator = {},
            )
        }
    }
}

/**
 * Parte da faixa já tocada, de 0 a 1. A barra desliza entre uma leitura e outra; quando a posição
 * salta, vai logo para o lugar. Com o dedo nela ([arrastando]), fica com ele, e é dali que segue.
 */
@Composable
private fun posicaoSuave(posicao: Long, duracao: Long, arrastando: Float? = null): State<Float> {
    val alvo = if (duracao > 0) (posicao.toFloat() / duracao).coerceIn(0f, 1f) else 0f
    val valor = remember { Animatable(alvo) }
    LaunchedEffect(alvo, arrastando) {
        when {
            arrastando != null -> valor.snapTo(arrastando)
            abs(alvo - valor.value) * duracao > PassoDaPosicao * 3 -> valor.animateTo(alvo, tween(Movimento.Media, easing = Movimento.Entrada))
            else -> valor.animateTo(alvo, tween(PassoDaPosicao.toInt(), easing = LinearEasing))
        }
    }
    return valor.asState()
}

/** Só esta parte acompanha a posição quadro a quadro; o resto do player fica parado. */
@Composable
private fun PosicaoNaFaixa(posicao: Long, duracao: Long, arrastando: Float?, controle: @Composable (Float) -> Unit) {
    val suave by posicaoSuave(posicao, duracao, arrastando)
    controle(arrastando ?: suave)
}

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
private fun rememberTrocaDeFaixa(reprodutor: Reprodutor, estado: EstadoMusica): TrocaDeFaixa {
    val escopo = rememberCoroutineScope()
    val tato = lembrarTato()
    val limite = with(LocalDensity.current) { 72.dp.toPx() }
    return remember(reprodutor, limite) { TrocaDeFaixa(reprodutor, escopo, tato, limite) }.also { SideEffect { it.estado = estado } }
}

/** O lugar da capa no player: a imagem é desenhada por baixo dele, vinda do miniplayer. */
@Composable
private fun LugarDaCapa(ligacao: LigacaoDoPlayer, modifier: Modifier) = Box(modifier.onGloballyPositioned { if (ligacao.passagem.fracao == 1f || ligacao.capaCheia.width <= 0f) ligacao.capaCheia = Rect(it.positionInWindow() - it.findRootCoordinates().positionInWindow(), it.size.toSize()) })

/** Uma capa só, do tamanho em que a passagem estiver: miniatura no começo, de ponta a ponta no fim. */
@Composable
private fun CapaViajante(capa: Any?, ligacao: LigacaoDoPlayer, troca: TrocaDeFaixa) {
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
private fun PrepararVizinhas(estado: EstadoMusica, capaDaFaixa: @Composable (String) -> Any?) {
    val contexto = LocalContext.current
    listOf(estado.indice + 1, estado.indice - 1).forEach { posicao ->
        val capa = estado.fila.getOrNull(posicao)?.let { key(it.id) { capaDaFaixa(it.id) } } ?: return@forEach
        LaunchedEffect(capa) { SingletonImageLoader.get(contexto).enqueue(pedidoDaCapa(contexto, capa)) }
    }
}

/**
 * Player em tela cheia, que nasce do miniplayer e volta para ele; fechar não
 * interrompe a música.
 */
@Composable
internal fun PlayerExpandido(
    reprodutor: Reprodutor, estado: EstadoMusica, capa: Any?, capaDaFaixa: @Composable (String) -> Any?, ligacao: LigacaoDoPlayer, navegacaoAtiva: Boolean, aoRecolher: () -> Unit,
) {
    val alvo = tomDaCapa(capa)
    if (navegacaoAtiva) CorDoRelogio(claro = true, navegacao = true)
    TemaDaCapa(alvo) { ConteudoDoPlayer(reprodutor, estado, capa, capaDaFaixa, alvo, ligacao, navegacaoAtiva, aoRecolher) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConteudoDoPlayer(
    reprodutor: Reprodutor, estado: EstadoMusica, capa: Any?, capaDaFaixa: @Composable (String) -> Any?, alvo: Color, ligacao: LigacaoDoPlayer, navegacaoAtiva: Boolean, aoRecolher: () -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    val atual = estado.atual
    var arrastando by remember { mutableStateOf<Float?>(null) }
    var filaAberta by remember { mutableStateOf(false) }
    var posicao by rememberPosicao(reprodutor, estado)
    val densidade = LocalDensity.current
    val janela = LocalWindowInfo.current.containerSize
    val compacto = with(densidade) {
        janela.height.toDp() < 500.dp || janela.width.toDp() < 360.dp
    }

    val escopo = rememberCoroutineScope()
    val troca = rememberTrocaDeFaixa(reprodutor, estado)
    val informacoes: @Composable ColumnScope.() -> Unit = {
        TrocaVertical(atual?.titulo ?: "Nenhuma faixa", Modifier.fillMaxWidth()) { titulo ->
            Text(titulo, Modifier.fillMaxWidth().graphicsLayer { translationX = troca.desvio * .6f; alpha = troca.nitidez }, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Text(
            "faixa ${estado.indice + 1} de ${estado.fila.size}".let { lugar ->
                // O nome de quem canta fica como a pessoa o escreve: "deadmau5" não vira "Deadmau5".
                (atual?.autor?.ifBlank { null } ?: atual?.origem?.ifBlank { null })?.let { "$it, $lugar" } ?: lugar.replaceFirstChar(Char::uppercaseChar)
            },
            Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant,
        )
        estado.erro?.let {
            Text(it, Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cores.error)
        }
    }
    val controles: @Composable ColumnScope.() -> Unit = {
        val duracaoMs = estado.duracao.coerceAtLeast(1)
        val interacaoPosicao = remember { MutableInteractionSource() }
        PosicaoNaFaixa(posicao, estado.duracao, arrastando) { mostrada -> Slider(
            value = mostrada,
            onValueChange = { arrastando = it },
            onValueChangeFinished = {
                arrastando?.let { posicao = (it * duracaoMs).toLong(); reprodutor.buscar(posicao) }
                arrastando = null
            },
            enabled = estado.duracao > 0,
            modifier = Modifier.arrastoSoDaqui().semantics { contentDescription = "Posição na faixa" },
            interactionSource = interacaoPosicao,
            thumb = { PinoDeslizante(interacaoPosicao, estado.duracao > 0) },
            track = { TrilhaDeslizante(0f, it.value, estado.duracao > 0) },
        ) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val mostrada = (arrastando?.let { (it * duracaoMs).toLong() } ?: posicao).coerceIn(0, estado.duracao.coerceAtLeast(0))
            Text(duracao(mostrada / 1_000), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
            Text(duracao(estado.duracao / 1_000), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconToggleButton(
                checked = estado.aleatorio, onCheckedChange = { reprodutor.alternarAleatorio() },
                colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = cores.primaryContainer, checkedContentColor = cores.onPrimaryContainer),
                modifier = Modifier.semantics { stateDescription = if (estado.aleatorio) "ativada" else "desativada" },
            ) {
                Icon(Simbolo.Aleatorio, "Reprodução aleatória", tint = if (estado.aleatorio) cores.onPrimaryContainer else cores.onSurfaceVariant)
            }
            IconButton(onClick = reprodutor::anterior, Modifier.size(56.dp)) { Icon(Simbolo.Anterior, "Faixa anterior", Modifier.size(32.dp)) }
            val interacao = remember { MutableInteractionSource() }
            FilledIconButton(onClick = reprodutor::alternar, Modifier.size(72.dp).pressionavel(interacao, .92f), interactionSource = interacao) {
                IconeReproducao(estado.tocando, Modifier.size(34.dp))
            }
            IconButton(onClick = reprodutor::proxima, Modifier.size(56.dp)) { Icon(Simbolo.Proxima, "Próxima faixa", Modifier.size(32.dp)) }
            val repeticao = estado.repeticao != Player.REPEAT_MODE_OFF
            IconToggleButton(
                checked = repeticao, onCheckedChange = { reprodutor.alternarRepeticao() },
                colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = cores.primaryContainer, checkedContentColor = cores.onPrimaryContainer),
                modifier = Modifier.semantics {
                    stateDescription = when (estado.repeticao) {
                        Player.REPEAT_MODE_ALL -> "repetir todas"
                        Player.REPEAT_MODE_ONE -> "repetir esta faixa"
                        else -> "desativada"
                    }
                },
            ) {
                Icon(
                    if (estado.repeticao == Player.REPEAT_MODE_ONE) Simbolo.RepetirUm else Simbolo.Repetir, "Repetição",
                    tint = if (repeticao) cores.onPrimaryContainer else cores.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(FormaCampo).clickable(role = androidx.compose.ui.semantics.Role.Button) { filaAberta = true }.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Simbolo.Fila, null, Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text("Fila de reprodução (${estado.fila.size})", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Icon(Simbolo.Recolher, null, tint = cores.onSurfaceVariant)
        }
    }

    val passagem = ligacao.passagem
    // Voltar do Android: o player recua na direção do miniplayer junto com o gesto.
    androidx.activity.compose.PredictiveBackHandler(enabled = navegacaoAtiva && !filaAberta) { progresso ->
        passagem.acompanharVoltar(aoRecolher) { seguir -> progresso.collect { seguir(it.progress) } }
    }
    val tom by animateColorAsState(alvo, tween(Movimento.Longa), label = "tom-player")
    val raioDaPeca = with(densidade) { 24.dp.toPx() }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val fracao = passagem.fracao
            clip = fracao < 1f
            if (clip) {
                val inteira = Rect(0f, 0f, size.width, size.height)
                val peca = ligacao.mini.takeIf { it.width > 0f } ?: Rect(0f, size.height, size.width, size.height)
                shape = RecorteDaPassagem(entre(peca, inteira, fracao), raioDaPeca * (1f - fracao * fracao))
            }
        }.then(ligacao.arrastar(aberto = true, habilitado = navegacaoAtiva && !compacto)).then(troca.arrastar())
            // O fundo cobre o miniplayer logo no começo: o texto dele some dentro da mesma peça.
            .drawBehind { drawRect(tom, alpha = (passagem.fracao * 7f).coerceAtMost(1f)) },
    ) {
        CapaViajante(capa, ligacao, troca)
        if (navegacaoAtiva) PrepararVizinhas(estado, capaDaFaixa)
        CompositionLocalProvider(LocalContentColor provides Color.White) { Box(Modifier.fillMaxSize().graphicsLayer {
            val fracao = passagem.fracao
            alpha = ((fracao - .4f) / .45f).coerceIn(0f, 1f)
            // Nome e controles vêm logo abaixo da capa, onde quer que ela esteja.
            if (ligacao.capaCheia.width > 0f && ligacao.capaMini.width > 0f) translationY = (1f - fracao) * (ligacao.capaMini.bottom - ligacao.capaCheia.bottom).coerceAtLeast(0f)
        }) {
        val topo: @Composable (Modifier) -> Unit = { modificador ->
            Row(modificador.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = aoRecolher) { Icon(Simbolo.Expandir, "Recolher o player") }
                Text(
                    "Reprodutor de áudio", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                )
                Acoes("Mais opções do player", listOf("Encerrar reprodução" to { reprodutor.encerrar(); aoRecolher() }))
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val area = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
            // Deitado, a largura paga a capa mesmo com pouca altura; os controles rolam ao lado.
            val deitado = maxWidth > maxHeight && maxWidth >= 560.dp
            if (compacto && !deitado) {
                SideEffect { ligacao.capaCheia = Rect.Zero }
                Column(Modifier.fillMaxSize().then(area)) {
                    topo(Modifier)
                    Column(
                        Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().align(Alignment.CenterHorizontally)
                            .verticalScroll(rememberScrollState()).padding(horizontal = Margem).padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        informacoes()
                        Spacer(Modifier.height(8.dp))
                        controles()
                    }
                }
            } else if (deitado) {
                // Horizontal: capa à esquerda até as bordas, controles à direita.
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxHeight().weight(.9f)) {
                        LugarDaCapa(ligacao, Modifier.matchParentSize())
                        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(72.dp).background(Brush.horizontalGradient(listOf(tom.copy(alpha = 0f), tom))))
                    }
                    Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))) {
                        topo(Modifier)
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            informacoes()
                            Spacer(Modifier.height(4.dp))
                            controles()
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // A capa ocupa o que sobra dos controles, por trás da barra de estado.
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        LugarDaCapa(ligacao, Modifier.matchParentSize())
                        // A capa se desfaz no tom dela, sem um corte entre a imagem e os controles.
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(112.dp).background(Brush.verticalGradient(listOf(tom.copy(alpha = 0f), tom))))
                        // Só para o relógio e os botões continuarem legíveis sobre capas claras.
                        Box(
                            Modifier.fillMaxWidth().height(168.dp)
                                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .68f), Color.Black.copy(alpha = .5f), Color.Transparent))),
                        )
                        topo(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)))
                    }
                    Column(
                        Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().align(Alignment.CenterHorizontally)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                            .padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        informacoes()
                        Spacer(Modifier.height(8.dp))
                        controles()
                    }
                }
            }
        }
        } }
    }

    if (filaAberta) {
        ModalBottomSheet(
            onDismissRequest = { filaAberta = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = FormaPainel, containerColor = cores.surfaceContainer,
            contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        ) {
            Text(
                "Fila de reprodução", Modifier.padding(horizontal = Margem, vertical = 6.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "Arraste para reordenar. Tirar daqui não apaga o arquivo.",
                Modifier.padding(horizontal = Margem), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
            )
            val lista = rememberLazyListState(initialFirstVisibleItemIndex = estado.indice)
            // Chave estável por faixa (e ocorrência): tirar uma da fila anima as demais no lugar.
            val chaves = remember(estado.fila) {
                val vistas = HashMap<String, Int>()
                estado.fila.map { faixa -> "${faixa.id}#${vistas.merge(faixa.id, 1, Int::plus)}" }
            }
            val tato = lembrarTato()
            val arraste = remember(chaves) { ArrasteDaFila(chaves, lista, tato, reprodutor::mover) }
            LaunchedEffect(arraste, arraste.chave) { if (arraste.chave != null) arraste.rolarNaBorda() }
            LazyColumn(state = lista, contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(arraste.ordem, key = { _, i -> chaves[i] }) { posicao, i ->
                    val faixa = estado.fila[i]
                    val chave = chaves[i]
                    val tocando = i == estado.indice
                    val emArraste = chave == arraste.chave
                    val fundo by animateColorAsState(
                        when {
                            emArraste -> lerp(alvo, Color.White, .2f)
                            tocando -> lerp(alvo, Color.White, .16f)
                            else -> cores.surfaceContainer
                        },
                        tween(Movimento.Media), label = "faixa",
                    )
                    val elevacao by animateDpAsState(if (emArraste) 8.dp else 0.dp, tween(Movimento.Curta), label = "elevacao-faixa")
                    Surface(
                        Modifier
                            .then(if (emArraste) Modifier.zIndex(1f).graphicsLayer { translationY = arraste.deslocamento } else Modifier.animateItem())
                            .fillMaxWidth()
                            .semantics {
                                // Sem arrastar (leitor de tela): mover uma posição de cada vez.
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction("Mover para cima") { reprodutor.mover(posicao, posicao - 1); true }.takeIf { posicao > 0 },
                                    CustomAccessibilityAction("Mover para baixo") { reprodutor.mover(posicao, posicao + 1); true }.takeIf { posicao < chaves.lastIndex },
                                )
                            },
                        color = fundo, shadowElevation = elevacao,
                    ) {
                        Row(
                            Modifier.clickable(onClickLabel = "Tocar") { reprodutor.irPara(posicao) }
                                .padding(start = Margem, end = 4.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp)) {
                                Miniatura(capaDaFaixa(faixa.id), 0, audio = true, Modifier.matchParentSize())
                                if (tocando) Box(Modifier.matchParentSize().clip(FormaCapa).background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
                                    Equalizador(estado.tocando, Color.White, Modifier.size(18.dp, 16.dp))
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(faixa.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    listOfNotNull(if (tocando) "Tocando agora".takeIf { estado.tocando } ?: "Pausado" else null, faixa.autor.ifBlank { faixa.origem }.ifBlank { null }).joinToString(" · ").ifEmpty { "Arquivo local" },
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                                )
                            }
                            if (!tocando) IconButton(onClick = { reprodutor.remover(posicao) }) {
                                Icon(Simbolo.Fechar, "Tirar ${faixa.titulo} da fila", Modifier.size(20.dp), tint = cores.onSurfaceVariant)
                            }
                            // Alça: arrastar para mudar a ordem.
                            Box(
                                Modifier.size(AlvoMinimo).pointerInput(arraste, chave) {
                                    detectDragGestures(
                                        onDragStart = { arraste.pegar(chave) },
                                        onDragEnd = { escopo.launch { arraste.soltar() } },
                                        onDragCancel = arraste::desistir,
                                        onDrag = { mudanca, delta -> mudanca.consume(); arraste.arrastar(delta.y) },
                                    )
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Simbolo.Arrastar, "Arrastar ${faixa.titulo}", tint = cores.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Arrastar uma faixa da fila: ela troca de lugar com as vizinhas sob o dedo, e o player só recebe o
 * movimento ao soltar. Vale para uma fila; quando ela muda, começa outro.
 */
@Stable
private class ArrasteDaFila(private val chaves: List<String>, private val lista: LazyListState, private val tato: Tato, private val mover: (Int, Int) -> Unit) {
    /** Posições da fila na ordem em que aparecem agora. */
    var ordem by mutableStateOf(chaves.indices.toList())
        private set
    var chave by mutableStateOf<String?>(null)
        private set
    /** Quanto a faixa está fora do lugar dela na lista. */
    var deslocamento by mutableFloatStateOf(0f)
        private set
    private var assentando = false

    fun pegar(nova: String) {
        if (assentando) return
        chave = nova
        deslocamento = 0f
        tato.segurar()
    }

    fun arrastar(delta: Float) {
        if (chave == null || assentando) return
        deslocamento += delta
        acomodar()
    }

    /** Passou da metade da vizinha: as duas trocam de lugar. */
    private fun acomodar() {
        val atual = ordem.indexOfFirst { chaves[it] == chave }
        val vizinha = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.index == if (deslocamento > 0) atual + 1 else atual - 1 } ?: return
        if (abs(deslocamento) <= vizinha.size / 2f) return
        // A lista se guia pela primeira linha à vista; se é ela que sai do lugar, a rolagem fica onde está.
        if (minOf(atual, vizinha.index) <= lista.firstVisibleItemIndex) lista.requestScrollToItem(lista.firstVisibleItemIndex, lista.firstVisibleItemScrollOffset)
        ordem = ordem.toMutableList().apply { add(vizinha.index, removeAt(atual)) }
        deslocamento += if (vizinha.index > atual) -vizinha.size.toFloat() else vizinha.size.toFloat()
        tato.marcar()
    }

    /** Levada até a borda, a lista rola por baixo dela, tanto mais rápido quanto mais ela passa. */
    suspend fun rolarNaBorda() {
        var antes = withFrameNanos { it }
        while (true) {
            val agora = withFrameNanos { it }
            val segundos = (agora - antes) / 1_000_000_000f
            antes = agora
            if (assentando) continue
            val janela = lista.layoutInfo
            val eu = janela.visibleItemsInfo.firstOrNull { it.key == chave } ?: continue
            val topo = eu.offset + deslocamento
            val fim = janela.viewportEndOffset - janela.afterContentPadding
            val excesso = if (topo < 0f) topo else (topo + eu.size - fim).coerceAtLeast(0f)
            if (excesso == 0f) continue
            deslocamento += lista.scrollBy((excesso * 14f).coerceIn(-1_800f, 1_800f) * segundos)
            acomodar()
        }
    }

    suspend fun soltar() {
        if (chave == null || assentando) return
        assentando = true
        try {
            animate(deslocamento, 0f, animationSpec = spring(stiffness = 900f, visibilityThreshold = 1f)) { valor, _ -> deslocamento = valor }
        } finally {
            val origem = chaves.indexOf(chave)
            val destino = ordem.indexOfFirst { chaves[it] == chave }
            chave = null
            deslocamento = 0f
            assentando = false
            if (origem != destino) mover(origem, destino)
        }
    }

    fun desistir() {
        chave = null
        deslocamento = 0f
        ordem = chaves.indices.toList()
    }
}
