package com.mediaflow.android

import android.content.ComponentName
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class Faixa(val id: String, val titulo: String, val origem: String)

/** O que a interface mostra da sessão de música. Vem sempre do player do serviço. */
internal data class EstadoMusica(
    val ativa: Boolean = false,
    val tocando: Boolean = false,
    val carregando: Boolean = false,
    val fila: List<Faixa> = emptyList(),
    val indice: Int = 0,
    val duracao: Long = 0,
    val aleatorio: Boolean = false,
    val repeticao: Int = Player.REPEAT_MODE_OFF,
    val erro: String? = null,
) {
    val atual get() = fila.getOrNull(indice)
}

/**
 * Controle da sessão de música a partir da tela. O player pertence ao
 * [ServicoMusica]; a Activity só conecta um MediaController enquanto está
 * visível, então recriar ou fechar a tela não interrompe a música.
 */
internal class Reprodutor(private val contexto: Context) {
    private var futuro: ListenableFuture<MediaController>? = null
    private var controle: MediaController? = null
    private val pendentes = mutableListOf<(MediaController) -> Unit>()
    private val estadoInterno = MutableStateFlow(EstadoMusica())
    val estado = estadoInterno.asStateFlow()

    private val ouvinte = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = atualizar(player)
    }

    fun conectar() {
        if (futuro != null) return
        val token = SessionToken(contexto, ComponentName(contexto, ServicoMusica::class.java))
        val pedido = MediaController.Builder(contexto, token).buildAsync()
        futuro = pedido
        pedido.addListener({
            val conectado = runCatching { pedido.get() }.getOrNull() ?: return@addListener
            controle = conectado
            conectado.addListener(ouvinte)
            atualizar(conectado)
            pendentes.toList().forEach { it(conectado) }
            pendentes.clear()
        }, ContextCompat.getMainExecutor(contexto))
    }

    fun desconectar() {
        controle?.removeListener(ouvinte)
        futuro?.let { MediaController.releaseFuture(it) }
        futuro = null
        controle = null
    }

    private fun comando(acao: (MediaController) -> Unit) {
        controle?.let(acao) ?: run {
            pendentes += acao
            conectar()
        }
    }

    private fun atualizar(player: Player) {
        val fila = List(player.mediaItemCount) { i ->
            val item = player.getMediaItemAt(i)
            Faixa(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.subtitle?.toString().orEmpty())
        }
        estadoInterno.value = EstadoMusica(
            ativa = fila.isNotEmpty(),
            tocando = player.isPlaying,
            carregando = player.playbackState == Player.STATE_BUFFERING,
            fila = fila,
            indice = player.currentMediaItemIndex.coerceAtLeast(0),
            duracao = player.duration.takeIf { it > 0 } ?: 0,
            aleatorio = player.shuffleModeEnabled,
            repeticao = player.repeatMode,
            erro = player.playerError?.let { "Não foi possível tocar esta faixa. O arquivo pode ter sido removido ou a pasta ficou sem acesso." },
        )
    }

    /** Posição atual em milissegundos, lida do player a cada consulta. */
    fun posicao(): Long = controle?.currentPosition ?: 0

    /**
     * Toca [midias] a partir de [inicio]. Só identificadores vão ao serviço, que resolve os arquivos.
     * Com [acompanhar] (a biblioteca inteira, sem busca nem filtro de origem), os áudios baixados
     * depois entram no fim da fila enquanto ela durar.
     */
    fun tocar(midias: List<Midia>, inicio: Int = 0, acompanhar: Boolean = false) = comando { c ->
        c.setMediaItems(midias.map { itemMusical(it, null, acompanhar) }, inicio.coerceIn(0, (midias.size - 1).coerceAtLeast(0)), 0)
        c.prepare()
        c.play()
    }

    fun alternar() = comando { c ->
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    /**
     * Põe [midias] logo depois da faixa atual. Sem fila, começa a tocar. O
     * serviço resolve os arquivos, como em [tocar].
     */
    fun tocarASeguir(midias: List<Midia>) = comando { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItems(midias.map { itemMusical(it, null) }, 0, 0); c.prepare(); c.play()
        } else c.addMediaItems(c.currentMediaItemIndex + 1, midias.map { itemMusical(it, null) })
    }

    /** Acrescenta [midias] ao fim da fila de reprodução. Sem fila, começa a tocar. */
    fun adicionarAFila(midias: List<Midia>) = comando { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItems(midias.map { itemMusical(it, null) }, 0, 0); c.prepare(); c.play()
        } else c.addMediaItems(midias.map { itemMusical(it, null) })
    }

    /** Leva a faixa da posição [de] para [para] (arrastar na folha da fila). */
    fun mover(de: Int, para: Int) = comando { if (de != para) it.moveMediaItem(de, para) }

    fun proxima() = comando { it.seekToNextMediaItem() }
    fun anterior() = comando { it.seekToPrevious() }
    fun buscar(ms: Long) = comando { it.seekTo(ms) }
    fun irPara(indice: Int) = comando { it.seekToDefaultPosition(indice); it.play() }
    fun remover(indice: Int) = comando { it.removeMediaItem(indice) }
    fun alternarAleatorio() = comando { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun alternarRepeticao() = comando {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Parada deliberada: a fila musical é esvaziada e o serviço pode terminar. */
    fun encerrar() = comando { c ->
        c.stop()
        c.clearMediaItems()
    }
}

/** Posição atualizada enquanto o composable está visível e a música toca. */
@Composable
private fun rememberPosicao(reprodutor: Reprodutor, estado: EstadoMusica): Long {
    var posicao by remember { mutableLongStateOf(reprodutor.posicao()) }
    LaunchedEffect(estado.tocando, estado.indice, estado.atual?.id) {
        posicao = reprodutor.posicao()
        while (estado.tocando) {
            delay(500)
            posicao = reprodutor.posicao()
        }
    }
    return posicao
}

/** Faixa em reprodução acima da navegação; some quando não há sessão (não reserva espaço). */
@Composable
internal fun Miniplayer(reprodutor: Reprodutor, estado: EstadoMusica, aoExpandir: () -> Unit) {
    val atual = estado.atual ?: return
    val cores = MaterialTheme.colorScheme
    val posicao = rememberPosicao(reprodutor, estado)
    Surface(
        Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = FormaCartao, color = cores.primaryContainer, shadowElevation = 2.dp,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir o player", onClick = aoExpandir)
                    .padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Capa com o equalizador: tocando, as barras se movem; pausado, ficam paradas.
                Box(Modifier.size(42.dp).clip(FormaCampo).background(VermelhoMarca), contentAlignment = Alignment.Center) {
                    Equalizador(estado.tocando, Color.White, Modifier.size(18.dp, 16.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    TrocaVertical(atual.titulo) { titulo ->
                        Text(titulo, style = MaterialTheme.typography.titleSmall, color = cores.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Estado real do player, não uma suposição da tela.
                    val situacao = when {
                        estado.erro != null -> "Falha na reprodução"
                        estado.carregando -> "Carregando"
                        estado.tocando -> "Tocando"
                        else -> "Pausado"
                    }
                    Text(
                        "$situacao · ${estado.indice + 1} de ${estado.fila.size}",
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
                    Icon(Icons.Outlined.Close, "Encerrar reprodução", tint = cores.onSurfaceVariant)
                }
            }
            // A posição chega a cada 500 ms; a barra desliza entre as leituras.
            val progresso = progressoSuave(if (estado.duracao > 0) posicao.toFloat() / estado.duracao else 0f)
            LinearProgressIndicator(
                progress = { progresso },
                modifier = Modifier.fillMaxWidth().height(3.dp), color = cores.primary,
                trackColor = cores.primary.copy(alpha = .18f), drawStopIndicator = {},
            )
        }
    }
}

/** Player em tela cheia dentro do app; fechar não interrompe a música. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerExpandido(reprodutor: Reprodutor, estado: EstadoMusica, aoRecolher: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val atual = estado.atual
    var arrastando by remember { mutableStateOf<Float?>(null) }
    var filaAberta by remember { mutableStateOf(false) }
    val posicao = rememberPosicao(reprodutor, estado)

    val informacoes: @Composable ColumnScope.() -> Unit = {
        TrocaVertical(atual?.titulo ?: "Nenhuma faixa", Modifier.fillMaxWidth()) { titulo ->
            Text(
                titulo, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        atual?.origem?.ifBlank { null }?.let {
            Text(it, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = cores.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Text(
            "Faixa ${estado.indice + 1} de ${estado.fila.size}", Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        estado.erro?.let {
            Text(it, Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cores.error, textAlign = TextAlign.Center)
        }
    }
    val controles: @Composable ColumnScope.() -> Unit = {
        val duracaoMs = estado.duracao.coerceAtLeast(1)
        Slider(
            value = arrastando ?: progressoSuave(posicao.toFloat() / duracaoMs),
            onValueChange = { arrastando = it },
            onValueChangeFinished = { arrastando?.let { reprodutor.buscar((it * duracaoMs).toLong()) }; arrastando = null },
            enabled = estado.duracao > 0,
            modifier = Modifier.semantics { contentDescription = "Posição na faixa" },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val mostrada = (arrastando?.let { (it * duracaoMs).toLong() } ?: posicao).coerceIn(0, estado.duracao.coerceAtLeast(0))
            Text(duracao(mostrada / 1_000), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
            Text(duracao(estado.duracao / 1_000), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val ativoCor = cores.primary
            IconToggleButton(
                checked = estado.aleatorio, onCheckedChange = { reprodutor.alternarAleatorio() },
                modifier = Modifier.semantics { stateDescription = if (estado.aleatorio) "ativada" else "desativada" },
            ) {
                Icon(Simbolo.Aleatorio, "Reprodução aleatória", tint = if (estado.aleatorio) ativoCor else cores.onSurfaceVariant)
            }
            IconButton(onClick = reprodutor::anterior, Modifier.size(56.dp)) { Icon(Simbolo.Anterior, "Faixa anterior", Modifier.size(32.dp)) }
            val interacao = remember { MutableInteractionSource() }
            FilledIconButton(onClick = reprodutor::alternar, Modifier.size(68.dp).pressionavel(interacao, .9f), interactionSource = interacao) {
                IconeReproducao(estado.tocando, Modifier.size(34.dp))
            }
            IconButton(onClick = reprodutor::proxima, Modifier.size(56.dp)) { Icon(Simbolo.Proxima, "Próxima faixa", Modifier.size(32.dp)) }
            val repeticao = estado.repeticao != Player.REPEAT_MODE_OFF
            IconToggleButton(
                checked = repeticao, onCheckedChange = { reprodutor.alternarRepeticao() },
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
                    tint = if (repeticao) ativoCor else cores.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(
            onClick = { filaAberta = true }, shape = FormaCapsula, color = cores.surface,
            border = BorderStroke(1.dp, cores.outlineVariant), modifier = Modifier.fillMaxWidth().heightIn(min = AlvoMinimo),
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Simbolo.Fila, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Fila de reprodução (${estado.fila.size})", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Icon(Simbolo.Recolher, null, tint = cores.onSurfaceVariant)
            }
        }
    }

    // Arrastar para baixo recolhe o player; soltando antes do limite, ele volta com mola.
    val escopo = rememberCoroutineScope()
    // Voltar preditivo (Android 14+): o player encolhe e desce acompanhando o gesto; soltando, recolhe.
    var voltando by remember { mutableFloatStateOf(0f) }
    androidx.activity.compose.PredictiveBackHandler(enabled = !filaAberta) { progresso ->
        try {
            progresso.collect { voltando = it.progress }
            aoRecolher()
        } catch (erro: kotlinx.coroutines.CancellationException) {
            androidx.compose.animation.core.animate(voltando, 0f, animationSpec = Movimento.mola()) { valor, _ -> voltando = valor }
            throw erro
        }
    }
    val arrasto = remember { Animatable(0f) }
    val limite = with(LocalDensity.current) { 140.dp.toPx() }
    val estadoArrasto = rememberDraggableState { delta -> escopo.launch { arrasto.snapTo((arrasto.value + delta).coerceAtLeast(0f)) } }
    // A arte respira com a reprodução: menor quando pausada, inteira tocando.
    val escalaArte by animateFloatAsState(if (estado.tocando) 1f else .9f, Movimento.mola(), label = "arte")
    val arte = Modifier.graphicsLayer { scaleX = escalaArte; scaleY = escalaArte }
    Surface(
        Modifier.fillMaxSize().offset { IntOffset(0, arrasto.value.roundToInt()) }
            .graphicsLayer {
                val escala = 1f - .1f * voltando
                scaleX = escala; scaleY = escala
                translationY = voltando * 48.dp.toPx()
                shape = RoundedCornerShape((32 * voltando).dp)
                clip = voltando > 0f
            }
            .draggable(
                estadoArrasto, Orientation.Vertical,
                onDragStopped = { velocidade ->
                    if (arrasto.value > limite || velocidade > 2_000f) aoRecolher()
                    else arrasto.animateTo(0f, Movimento.mola())
                },
            ),
        color = cores.background,
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = Margem, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().widthIn(max = LarguraMaxima), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = aoRecolher) { Icon(Simbolo.Expandir, "Recolher o player") }
                Text(
                    "Reprodutor de áudio", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                )
                Acoes("Mais opções do player", listOf("Encerrar reprodução" to { reprodutor.encerrar(); aoRecolher() }))
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                if (maxWidth > maxHeight) {
                    // Horizontal: arte à esquerda, informações e controles à direita.
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        ArteMusical(Modifier.fillMaxHeight(.86f).aspectRatio(1f).then(arte))
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            informacoes()
                            Spacer(Modifier.height(4.dp))
                            controles()
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().widthIn(max = LarguraMaxima).align(Alignment.TopCenter),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Spacer(Modifier.weight(.4f))
                        ArteMusical(Modifier.widthIn(max = 320.dp).fillMaxWidth(.8f).aspectRatio(1f).then(arte))
                        Spacer(Modifier.weight(.5f))
                        informacoes()
                        Spacer(Modifier.height(12.dp))
                        controles()
                        Spacer(Modifier.weight(.3f))
                    }
                }
            }
        }
    }

    if (filaAberta) {
        ModalBottomSheet(
            onDismissRequest = { filaAberta = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = FormaPainel, containerColor = cores.surface,
            contentWindowInsets = { WindowInsets.safeDrawing },
        ) {
            Text(
                "Fila de reprodução", Modifier.padding(horizontal = Margem, vertical = 6.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "Tirar uma faixa da fila não apaga o arquivo. Esta fila é separada da fila de downloads.",
                Modifier.padding(horizontal = Margem), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
            )
            val lista = rememberLazyListState(initialFirstVisibleItemIndex = estado.indice)
            // Chave estável por faixa (e ocorrência): tirar uma da fila anima as demais no lugar.
            val chaves = estado.fila.runningFold(emptyMap<String, Int>() to "") { (vistos, _), faixa ->
                val n = (vistos[faixa.id] ?: 0) + 1
                (vistos + (faixa.id to n)) to "${faixa.id}#$n"
            }.drop(1).map { it.second }
            // Ordem local durante o arraste: a faixa troca de lugar com as vizinhas sob o dedo, e o player
            // só recebe o movimento ao soltar.
            var ordem by remember(chaves) { mutableStateOf(chaves.indices.toList()) }
            var arrastada by remember { mutableStateOf<String?>(null) }
            var deslocamento by remember { mutableFloatStateOf(0f) }
            var origemArraste by remember { mutableIntStateOf(-1) }
            val tato = lembrarTato()
            fun soltar() {
                val chave = arrastada ?: return
                val destino = ordem.indexOfFirst { chaves[it] == chave }
                if (origemArraste >= 0 && destino >= 0 && destino != origemArraste) reprodutor.mover(origemArraste, destino)
                arrastada = null
                deslocamento = 0f
                origemArraste = -1
            }
            LazyColumn(state = lista, contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(ordem, key = { _, i -> chaves[i] }) { posicao, i ->
                    val faixa = estado.fila[i]
                    val chave = chaves[i]
                    val tocando = i == estado.indice
                    val emArraste = chave == arrastada
                    val fundo by animateColorAsState(
                        when {
                            emArraste -> cores.surfaceContainer
                            tocando -> cores.primaryContainer
                            else -> cores.surface
                        },
                        tween(Movimento.Media), label = "faixa",
                    )
                    val elevacao by animateDpAsState(if (emArraste) 8.dp else 0.dp, tween(Movimento.Curta), label = "elevacao-faixa")
                    Surface(
                        Modifier
                            .then(if (emArraste) Modifier.zIndex(1f).graphicsLayer { translationY = deslocamento } else Modifier.animateItem())
                            .fillMaxWidth()
                            .semantics {
                                // Sem arrastar (leitor de tela): mover uma posição de cada vez.
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction("Mover para cima") { reprodutor.mover(posicao, posicao - 1); true }.takeIf { posicao > 0 },
                                    CustomAccessibilityAction("Mover para baixo") { reprodutor.mover(posicao, posicao + 1); true }.takeIf { posicao < ordem.lastIndex },
                                )
                            },
                        color = fundo, shadowElevation = elevacao,
                    ) {
                        Row(
                            Modifier.clickable(onClickLabel = "Tocar") { reprodutor.irPara(posicao) }
                                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Alça: arrastar para mudar a ordem.
                            Box(
                                Modifier.size(AlvoMinimo).pointerInput(chave) {
                                    detectDragGestures(
                                        onDragStart = {
                                            arrastada = chave
                                            origemArraste = posicao
                                            deslocamento = 0f
                                            tato.segurar()
                                        },
                                        onDragEnd = { soltar() },
                                        onDragCancel = { soltar() },
                                        onDrag = { mudanca, delta ->
                                            mudanca.consume()
                                            deslocamento += delta.y
                                            val atual = ordem.indexOfFirst { chaves[it] == chave }
                                            val itens = lista.layoutInfo.visibleItemsInfo
                                            val eu = itens.firstOrNull { it.key == chave } ?: return@detectDragGestures
                                            val alvo = when {
                                                deslocamento > 0 -> itens.firstOrNull { it.index == atual + 1 }?.takeIf { deslocamento > it.size / 2f }
                                                else -> itens.firstOrNull { it.index == atual - 1 }?.takeIf { -deslocamento > it.size / 2f }
                                            }
                                            if (alvo != null) {
                                                ordem = ordem.toMutableList().apply { add(alvo.index, removeAt(atual)) }
                                                deslocamento += if (alvo.index > atual) -alvo.size.toFloat() else alvo.size.toFloat()
                                                tato.marcar()
                                            }
                                            if (eu.offset < lista.layoutInfo.viewportStartOffset + eu.size / 2 && delta.y < 0) {
                                                escopo.launch { lista.scrollBy(delta.y) }
                                            }
                                        },
                                    )
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Simbolo.Arrastar, "Arrastar ${faixa.titulo}", tint = cores.onSurfaceVariant)
                            }
                            Text(
                                "${posicao + 1}", Modifier.width(32.dp), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = if (tocando) cores.onPrimaryContainer else cores.onSurfaceVariant,
                            )
                            Text(
                                faixa.titulo, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium, color = if (tocando) cores.onPrimaryContainer else cores.onSurface,
                            )
                            if (tocando) {
                                Equalizador(estado.tocando, cores.primary, Modifier.padding(horizontal = 14.dp).size(18.dp, 16.dp))
                            } else {
                                IconButton(onClick = { reprodutor.remover(posicao) }) { Icon(Icons.Outlined.Close, "Tirar ${faixa.titulo} da fila") }
                            }
                        }
                    }
                }
            }
        }
    }
}
