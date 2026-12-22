package com.mediaflow.android.reproducao

import androidx.compose.material3.LocalContentColor
import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.entre
import com.mediaflow.android.ui.RecorteDaPassagem
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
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
import com.mediaflow.android.ui.CelularEstreito
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TrilhaDeslizante
import com.mediaflow.android.ui.arrastoSoDaqui
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.tomDaCapa
import com.mediaflow.android.ui.duracao
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.pressionavel
import com.mediaflow.android.ui.saltarAoEscolher

/**
 * Player em tela cheia, que nasce do miniplayer e volta para ele; fechar não
 * interrompe a música.
 */
@Composable
internal fun PlayerExpandido(
    reprodutor: Reprodutor, estado: EstadoMusica, capa: Any?, capaDaFaixa: @Composable (String) -> Any?, ligacao: LigacaoDoPlayer, navegacaoAtiva: Boolean,
    favorita: Boolean, aoFavoritar: (Boolean) -> Unit, letras: AcessoALetras, aoRecolher: () -> Unit,
) {
    val alvo = tomDaCapa(capa)
    if (navegacaoAtiva) CorDoRelogio(claro = true, navegacao = true)
    TemaDaCapa(alvo) { ConteudoDoPlayer(reprodutor, estado, capa, capaDaFaixa, alvo, ligacao, navegacaoAtiva, favorita, aoFavoritar, letras, aoRecolher) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConteudoDoPlayer(
    reprodutor: Reprodutor, estado: EstadoMusica, capa: Any?, capaDaFaixa: @Composable (String) -> Any?, alvo: Color, ligacao: LigacaoDoPlayer, navegacaoAtiva: Boolean,
    favorita: Boolean, aoFavoritar: (Boolean) -> Unit, letras: AcessoALetras, aoRecolher: () -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    val atual = estado.atual
    var arrastando by remember { mutableStateOf<Float?>(null) }
    var filaAberta by remember { mutableStateOf(false) }
    var velocidadeAberta by remember { mutableStateOf(false) }
    var sonoAberto by remember { mutableStateOf(false) }
    var letraAberta by rememberSaveable { mutableStateOf(false) }
    var editandoLetra by remember { mutableStateOf<String?>(null) }
    var posicao by rememberPosicao(reprodutor, estado)
    val densidade = LocalDensity.current
    val janela = LocalWindowInfo.current.containerSize
    val compacto = with(densidade) {
        janela.height.toDp() < 500.dp || janela.width.toDp() < 360.dp
    }

    val escopo = rememberCoroutineScope()
    val troca = rememberTrocaDeFaixa(reprodutor, estado)
    val mostrada by remember(troca) { derivedStateOf { troca.mostrada } }
    val informacoes: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.fillMaxWidth().then(troca.texto).animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val faixa = mostrada?.faixa
                    Text(faixa?.titulo ?: "Nenhuma faixa", Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(
                        "faixa ${(mostrada?.indice ?: 0) + 1} de ${estado.fila.size}".let { lugar ->
                            // O nome de quem canta fica como a pessoa o escreve: "deadmau5" não vira "Deadmau5".
                            (faixa?.autor?.ifBlank { null } ?: faixa?.origem?.ifBlank { null })?.let { "$it, $lugar" } ?: lugar.replaceFirstChar(Char::uppercaseChar)
                        },
                        Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant,
                    )
                }
                estado.erro?.let {
                    Text(it, Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cores.error)
                }
            }
            if (atual != null) {
                val tato = lembrarTato()
                IconToggleButton(favorita, { tato.marcar(); aoFavoritar(it) }, Modifier.offset(x = 12.dp, y = (-6).dp)) {
                    Icon(if (favorita) Simbolo.CoracaoCheio else Simbolo.Coracao, "Favorita", Modifier.size(26.dp).saltarAoEscolher(favorita), tint = cores.onSurface)
                }
            }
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
            IconButton(onClick = troca::avancar, Modifier.size(56.dp), enabled = estado.temProxima) { Icon(Simbolo.Proxima, "Próxima faixa", Modifier.size(32.dp)) }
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(FormaCampo).clickable(role = androidx.compose.ui.semantics.Role.Button) { filaAberta = true }.heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Simbolo.Fila, null, Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                // Num celular estreito o nome inteiro sairia cortado ao lado das opções.
                val curto = with(densidade) { janela.width.toDp() } < CelularEstreito
                Text("${if (curto) "Fila" else "Fila de reprodução"} (${estado.fila.size})", Modifier.weight(1f).semantics { contentDescription = "Fila de reprodução (${estado.fila.size})" }, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OpcoesDaMusica(estado, letraAberta, { letraAberta = !letraAberta }, { velocidadeAberta = true }, { sonoAberto = true })
        }
    }

    val passagem = ligacao.passagem
    // Voltar do Android: o player recua na direção do miniplayer junto com o gesto.
    androidx.activity.compose.PredictiveBackHandler(enabled = navegacaoAtiva && !filaAberta && !letraAberta) { progresso ->
        passagem.acompanharVoltar(aoRecolher) { seguir -> progresso.collect { seguir(it.progress) } }
    }
    // Com a letra aberta, voltar traz a capa de volta antes de recolher o player.
    androidx.activity.compose.BackHandler(enabled = navegacaoAtiva && !filaAberta && letraAberta) { letraAberta = false }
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
        CapaViajante(ligacao, troca, capaDaFaixa, comVizinhas = navegacaoAtiva)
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
                val equalizador = lembrarEqualizador(estado.som)
                Acoes("Mais opções do player", listOfNotNull(equalizador?.let { "Equalizador do aparelho" to it }, atual?.let { faixa -> "Editar a letra" to { editandoLetra = faixa.id } }, "Encerrar reprodução" to { reprodutor.encerrar(); aoRecolher() }))
            }
        }
        // No lugar da capa, com os controles sempre à mão.
        val letra: @Composable (Modifier) -> Unit = { modificador ->
            AnimatedVisibility(letraAberta, modificador, enter = fadeIn(tween(Movimento.Media)), exit = fadeOut(tween(Movimento.Media))) {
                PainelDaLetra(letras, reprodutor, estado, tom) { editandoLetra = it }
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
                        // Sem espaço para a capa, a letra rola num bloco próprio, acima dos controles.
                        if (letraAberta) Box(Modifier.fillMaxWidth().height(220.dp)) { letra(Modifier.matchParentSize()) }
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
                        letra(Modifier.matchParentSize())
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
                        letra(Modifier.matchParentSize())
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

    editandoLetra?.let { id -> FolhaDaLetra(letras.texto(id), { letras.guardar(id, it); letraAberta = it.isNotBlank() }) { editandoLetra = null } }
    if (velocidadeAberta) FolhaDeVelocidade(estado.velocidade, reprodutor::escolherVelocidade) { velocidadeAberta = false }
    if (sonoAberto) FolhaDeSono(estado.sono, reprodutor::programarSono) { sonoAberto = false }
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
                            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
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
