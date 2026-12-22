package com.mediaflow.android.reproducao

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.mediaflow.android.ui.FormaCampo
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.IconeReproducao
import com.mediaflow.android.ui.ItemMenu
import com.mediaflow.android.ui.MenuAcoes
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.PinoDeslizante
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TrilhaDeslizante
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.duracao
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.pressionavel
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** O que a tela pede ao aparelho: brilho desta janela, volume da mídia, girar, janela flutuante. */
internal interface AparelhoDoVideo {
    var brilho: Float
    var volume: Float
    fun girar()
    /** Nulo onde o Android não oferece a janela flutuante. */
    val abrirJanela: (() -> Unit)?
    fun mostrarBarras(sim: Boolean)
}

private const val PassoDoToque = 10_000L

/** O que toma o lugar dos botões de baixo enquanto a pessoa escolhe. */
private enum class Painel { Velocidade, Legenda }

/** O que o dedo está mudando agora, para o medidor. */
private class Ajuste(val tipo: Arraste, val valor: Float)
private class Pulo(val lado: Int, val segundos: Int, val vez: Int)

@Composable
internal fun VideoTela(
    estado: EstadoVideo, midia: Midia?, aparelho: AparelhoDoVideo, emJanela: Boolean,
    /** De onde o vídeo recomeçou, enquanto o aviso ainda interessa. */
    retomado: Long?, aoRecomecar: () -> Unit, aoEsquecerRetomada: () -> Unit,
    /** Nulo desliga. */
    aoLegenda: (String?) -> Unit,
    aoLigarSuperficie: (SurfaceView) -> Unit, aoSoltarSuperficie: (SurfaceView) -> Unit,
    aoFechar: () -> Unit, aoAbrirFora: () -> Unit, aoCompartilhar: () -> Unit,
) {
    var visiveis by rememberSaveable { mutableStateOf(true) }
    var trancado by rememberSaveable { mutableStateOf(false) }
    var painel by remember { mutableStateOf<Painel?>(null) }
    // Zero mostra o quadro inteiro; um preenche a tela, cortando as sobras.
    var preenchido by rememberSaveable { mutableStateOf(false) }
    val preenchimento = remember { Animatable(if (preenchido) 1f else 0f) }
    var ajuste by remember { mutableStateOf<Ajuste?>(null) }
    var pulo by remember { mutableStateOf<Pulo?>(null) }
    var tempoNoDedo by remember { mutableStateOf<Long?>(null) }
    var partida by remember { mutableLongStateOf(0L) }
    /** Muda a cada toque nos controles, para contar de novo o tempo até sumirem. */
    var mexeu by remember { mutableIntStateOf(0) }
    val puxada = remember { Animatable(0f) }
    val escopo = rememberCoroutineScope()
    val tato = lembrarTato()
    val leitor = LocalAccessibilityManager.current
    val arrastandoTempo = tempoNoDedo != null

    fun preencher(sim: Boolean) {
        if (sim != preenchido) tato.marcar()
        preenchido = sim
        escopo.launch { preenchimento.animateTo(if (sim) 1f else 0f, Movimento.molaViva()) }
    }

    LaunchedEffect(visiveis, emJanela) { aparelho.mostrarBarras(visiveis && !emJanela) }
    LaunchedEffect(visiveis, estado.querTocar, arrastandoTempo, painel, mexeu, trancado) {
        if (!visiveis || !estado.querTocar || arrastandoTempo || painel != null) return@LaunchedEffect
        val espera = leitor?.calculateRecommendedTimeoutMillis(3_200, containsIcons = true, containsText = true, containsControls = true) ?: 3_200
        if (espera == Long.MAX_VALUE) return@LaunchedEffect
        delay(espera)
        visiveis = false
    }
    // No fim ou num erro, os controles são o próximo passo.
    LaunchedEffect(estado.acabou, estado.erro) { if (estado.acabou || estado.erro) { visiveis = true; trancado = false } }
    // Parou por qualquer caminho (toque duplo, teclado, fone, outro app): os controles dizem que parou.
    LaunchedEffect(estado.querTocar) { if (!estado.querTocar && tempoNoDedo == null && !trancado) visiveis = true }
    LaunchedEffect(estado.tocando, visiveis) { if (estado.tocando && visiveis) while (true) { withFrameNanos { }; if (tempoNoDedo == null) estado.ler() } }
    LaunchedEffect(pulo) { if (pulo != null) { delay(700); pulo = null } }
    LaunchedEffect(ajuste) { if (ajuste != null) { delay(900); ajuste = null } }
    LaunchedEffect(retomado) { if (retomado != null) { delay(6_000); aoEsquecerRetomada() } }

    val gestos = object : GestosDoVideo {
        private var base = 0f
        override fun tocou() {
            if (painel != null) painel = null else visiveis = !visiveis
        }
        override fun somando(lado: Int) = pulo?.lado == lado
        override fun tocouDuasVezes(lado: Int) {
            tato.marcar()
            if (lado == 0) { estado.alternar(); return }
            estado.pular(lado * PassoDoToque)
            val soma = pulo?.takeIf { it.lado == lado }
            pulo = Pulo(lado, (soma?.segundos ?: 0) + 10, (soma?.vez ?: 0) + 1)
        }
        override fun segurou(sim: Boolean) {
            if (sim) tato.segurar()
            estado.acelerar(sim)
        }
        override fun comecou(tipo: Arraste): Boolean {
            when (tipo) {
                Arraste.Tempo -> {
                    // Com os controles recolhidos ninguém lê a posição: sem isto, o arraste partiria de onde eles sumiram.
                    estado.ler()
                    if (estado.duracao <= 0) return false
                    partida = estado.posicao
                    tempoNoDedo = partida
                    estado.comecarArraste()
                }
                Arraste.Brilho -> base = aparelho.brilho
                Arraste.Volume -> base = aparelho.volume
                Arraste.Fechar -> Unit
            }
            return true
        }
        override fun moveu(tipo: Arraste, fracao: Float) {
            when (tipo) {
                Arraste.Tempo -> {
                    val alvo = (partida + (fracao * alcanceDoArraste(estado.duracao)).roundToLong()).coerceIn(0, estado.duracao)
                    tempoNoDedo = alvo
                    estado.arrastar(alvo)
                }
                // Dois terços da altura vão do mínimo ao máximo.
                Arraste.Brilho -> { aparelho.brilho = (base - fracao * 1.5f).coerceIn(.01f, 1f); ajuste = Ajuste(tipo, aparelho.brilho) }
                Arraste.Volume -> { aparelho.volume = (base - fracao * 1.5f).coerceIn(0f, 1f); ajuste = Ajuste(tipo, (base - fracao * 1.5f).coerceIn(0f, 1f)) }
                Arraste.Fechar -> escopo.launch { puxada.snapTo(fracao.coerceAtLeast(0f)) }
            }
        }
        override fun soltou(tipo: Arraste, velocidade: Float) {
            when (tipo) {
                Arraste.Tempo -> { estado.terminarArraste(); tempoNoDedo = null }
                Arraste.Fechar -> if (puxada.value > .18f || (velocidade > 2_600 && puxada.value > .04f)) aoFechar() else escopo.launch { puxada.animateTo(0f, Movimento.molaViva()) }
                else -> Unit
            }
        }
        override fun pincou(fator: Float) {
            escopo.launch { preenchimento.snapTo((preenchimento.value + (fator - 1f) * 2.2f).coerceIn(0f, 1f)) }
        }
        override fun soltouPinca() = preencher(preenchimento.value > .5f)
    }

    MaterialTheme(colorScheme = CoresDoVideo, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                // Com os controles recolhidos, é o que o leitor de tela encontra.
                .semantics { if (!visiveis && !emJanela) { contentDescription = "Vídeo ${midia?.titulo.orEmpty()}"; onClick("Mostrar os controles") { visiveis = true; true } } }
                .gestosDoVideo(!trancado && !emJanela, gestos)
                .then(if (trancado) Modifier.clickable(null, null) { visiveis = !visiveis } else Modifier),
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val p = puxada.value
                    translationY = p * size.height
                    scaleX = 1f - p * .35f; scaleY = scaleX
                },
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    { SurfaceView(it).also(aoLigarSuperficie) }, Modifier.enquadrar(estado.proporcao) { preenchimento.value },
                    onRelease = aoSoltarSuperficie,
                )
                // O primeiro quadro surge do preto, sem piscar o anterior.
                val cobertura = animateFloatAsState(if (estado.quadroPronto) 0f else 1f, tween(Movimento.Media), label = "primeiro-quadro")
                Box(Modifier.fillMaxSize().drawBehind { if (cobertura.value > 0f) drawRect(Color.Black, alpha = cobertura.value) })
            }
            if (emJanela) return@Box

            Falas(estado.falas, visiveis && !trancado, Modifier.enquadrar(estado.proporcao) { preenchimento.value })
            RastroDoPulo(pulo)
            AnimatedVisibility(visiveis && !trancado && puxada.value == 0f, Modifier.fillMaxSize(), enter = fadeIn(tween(Movimento.Curta)), exit = fadeOut(tween(Movimento.Media))) {
                Controles(
                    estado, midia, aparelho, preenchido, retomado, tempoNoDedo, painel,
                    aoMexer = { mexeu++ }, aoArrastarBarra = { tempoNoDedo = it }, aoPreencher = { preencher(!preenchido) },
                    aoPainel = { painel = it }, aoLegenda = aoLegenda, aoTrancar = { trancado = true; visiveis = false },
                    aoRecomecar = aoRecomecar, aoFechar = aoFechar, aoAbrirFora = aoAbrirFora, aoCompartilhar = aoCompartilhar,
                )
            }
            if (trancado) AnimatedVisibility(visiveis, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 24.dp), enter = fadeIn(), exit = fadeOut()) {
                BotaoSobreVideo("Destrancar a tela", Simbolo.Destrancar) { trancado = false; visiveis = true; mexeu++ }
            }
            Medidor(ajuste, Modifier.align(if (ajuste?.tipo == Arraste.Volume) Alignment.CenterStart else Alignment.CenterEnd))
            // Sem os controles, o tempo aparece sozinho, no alto, longe do dedo.
            val dito = when {
                estado.acelerado -> rotuloDaVelocidade(maxOf(2f, estado.velocidade))
                tempoNoDedo != null -> "${duracao((tempoNoDedo ?: 0) / 1_000)}  ${diferenca((tempoNoDedo ?: 0) - partida)}".takeIf { !visiveis || partida >= 0 }
                else -> null
            }
            Legenda(dito, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = if (visiveis) 64.dp else 16.dp))
        }
    }
}

private fun diferenca(ms: Long): String = "${if (ms < 0) "−" else "+"}${duracao(abs(ms) / 1_000)}"

/** O vermelho da marca não se lê fino sobre o vídeo: aqui ele é um tom mais claro. */
private val CoresDoVideo = darkColorScheme(
    primary = Color(0xffe8434d), onPrimary = Color.White, surface = Color(0xff171313), onSurface = Color.White, onSurfaceVariant = Color.White.copy(alpha = .78f),
    background = Color.Black, onBackground = Color.White, outlineVariant = Color.White.copy(alpha = .14f), surfaceContainer = Color(0xff221c1d), error = Color(0xffffb3b6),
)

/** O quadro inteiro ([quanto] zero) ou a tela toda, cortando as sobras ([quanto] um), sem deformar. */
private fun Modifier.enquadrar(proporcao: Float, quanto: () -> Float) = layout { medida, limites ->
    val largura = limites.maxWidth; val altura = limites.maxHeight
    val p = if (proporcao > 0f) proporcao else largura.toFloat() / altura
    val porLargura = largura / p <= altura
    val dentro = if (porLargura) largura.toFloat() to largura / p else altura * p to altura.toFloat()
    val fora = if (porLargura) altura * p to altura.toFloat() else largura.toFloat() to largura / p
    val l = lerp(dentro.first, fora.first, quanto()).roundToInt().coerceAtLeast(1)
    val a = lerp(dentro.second, fora.second, quanto()).roundToInt().coerceAtLeast(1)
    val peca = medida.measure(Constraints.fixed(l, a))
    layout(largura, altura) { peca.place((largura - l) / 2, (altura - a) / 2) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controles(
    estado: EstadoVideo, midia: Midia?, aparelho: AparelhoDoVideo, preenchido: Boolean, retomado: Long?, tempoNoDedo: Long?, painel: Painel?,
    aoMexer: () -> Unit, aoArrastarBarra: (Long?) -> Unit, aoPreencher: () -> Unit, aoPainel: (Painel?) -> Unit, aoLegenda: (String?) -> Unit, aoTrancar: () -> Unit,
    aoRecomecar: () -> Unit, aoFechar: () -> Unit, aoAbrirFora: () -> Unit, aoCompartilhar: () -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    val numeros = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    Box(
        Modifier.fillMaxSize().drawBehind {
            // Sombra só onde há texto: o meio do vídeo continua como é.
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .72f), Color.Transparent), 0f, 150.dp.toPx()), size = Size(size.width, 150.dp.toPx()))
            val alto = 210.dp.toPx().coerceAtMost(size.height * .7f)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .8f)), size.height - alto, size.height), Offset(0f, size.height - alto), Size(size.width, alto))
        }.safeDrawingPadding(),
    ) {
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = aoFechar) { Icon(Simbolo.Voltar, "Fechar o vídeo", tint = Color.White) }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(midia?.titulo.orEmpty(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val linha = listOfNotNull(midia?.autor?.ifBlank { null } ?: midia?.origemConhecida?.nome, midia?.formatoQualidade?.ifBlank { null }).joinToString(" · ")
                if (linha.isNotEmpty()) Text(linha, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            aparelho.abrirJanela?.let { abrir -> IconButton(onClick = abrir) { Icon(Simbolo.Janela, "Ver em janela flutuante", tint = Color.White) } }
            MenuAcoes("Mais opções do vídeo", listOf(
                ItemMenu("Compartilhar", Simbolo.Compartilhar, acao = aoCompartilhar),
                ItemMenu("Abrir em outro app", Simbolo.AbrirFora, acao = aoAbrirFora),
            ), corIcone = Color.White)
        }

        if (estado.erro) Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp).clip(FormaBloco).background(cores.surface).padding(20.dp).widthIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Este aparelho não conseguiu abrir o vídeo", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text("O arquivo pode ter saído da pasta ou usar um formato que o aparelho não decodifica.", style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotaoSobreVideo("Tentar de novo", Simbolo.Atualizar, aoClicar = estado::alternar)
                BotaoSobreVideo("Outro app", Simbolo.AbrirFora, aoClicar = aoAbrirFora)
            }
        } else Row(Modifier.align(Alignment.Center).offset(y = -recuoDosBotoes(with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value }, estado.legenda in estado.idiomas).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            val comLista = estado.temAnterior || estado.temProximo
            if (comLista) BotaoRedondo(Simbolo.Anterior, "Vídeo anterior", true) { aoMexer(); estado.anterior() }
            Box(contentAlignment = Alignment.Center) {
                val interacao = remember { MutableInteractionSource() }
                FilledIconButton(
                    onClick = { aoMexer(); estado.alternar() }, Modifier.size(76.dp).pressionavel(interacao, .92f), interactionSource = interacao,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = VermelhoMarca, contentColor = Color.White),
                ) {
                    if (estado.acabou) Icon(Simbolo.Retroceder, "Ver de novo", Modifier.size(34.dp)) else IconeReproducao(estado.querTocar, Modifier.size(38.dp))
                }
                // Um arquivo local abre num instante: o anel só aparece se demorar.
                var demora by remember { mutableStateOf(false) }
                LaunchedEffect(estado.esperando) { demora = false; if (estado.esperando) { delay(350); demora = true } }
                if (demora) CircularProgressIndicator(Modifier.size(88.dp), color = Color.White, strokeWidth = 3.dp)
            }
            if (comLista) BotaoRedondo(Simbolo.Proxima, "Próximo vídeo", estado.temProximo) { aoMexer(); estado.proximo() }
        }

        Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 900.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
            AnimatedVisibility(retomado != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                val ultimo = remember { mutableLongStateOf(retomado ?: 0) }.also { if (retomado != null) it.longValue = retomado }
                Row(
                    Modifier.padding(bottom = 10.dp).clip(FormaBotao).background(Color.Black.copy(alpha = .62f)).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Continuando de ${duracao(ultimo.longValue / 1_000)}", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = numeros, color = Color.White)
                    TextButton(onClick = { aoMexer(); aoRecomecar() }) { Text("Ver do início", color = cores.primary) }
                }
            }
            val total = estado.duracao.coerceAtLeast(1)
            val interacao = remember { MutableInteractionSource() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val agora = tempoNoDedo ?: estado.posicao
                Text(duracao(agora / 1_000), style = numeros, color = Color.White)
                Slider(
                    value = (agora.toFloat() / total).coerceIn(0f, 1f),
                    onValueChange = {
                        if (tempoNoDedo == null) estado.comecarArraste()
                        val alvo = (it * total).toLong()
                        aoArrastarBarra(alvo)
                        estado.arrastar(alvo)
                    },
                    onValueChangeFinished = { estado.terminarArraste(); aoArrastarBarra(null); aoMexer() },
                    enabled = estado.duracao > 0, interactionSource = interacao,
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Posição no vídeo"; stateDescription = "${duracao(agora / 1_000)} de ${duracao(estado.duracao / 1_000)}" },
                    thumb = { PinoDeslizante(interacao, estado.duracao > 0) },
                    track = { TrilhaDeslizante(0f, it.value, estado.duracao > 0) },
                )
                Text(duracao(estado.duracao / 1_000), style = numeros, color = cores.onSurfaceVariant)
            }
            Crossfade(painel, label = "painel") { aberto ->
                if (aberto != null) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        fun fechar() { aoPainel(null); aoMexer() }
                        when (aberto) {
                            Painel.Velocidade -> Velocidades.forEach { valor -> Escolha(rotuloDaVelocidade(valor), valor == estado.velocidade) { estado.escolherVelocidade(valor); fechar() } }
                            Painel.Legenda -> {
                                Escolha("Sem legenda", estado.legenda !in estado.idiomas) { aoLegenda(null); fechar() }
                                estado.idiomas.forEach { idioma -> Escolha(nomeDoIdioma(idioma), idioma == estado.legenda) { aoLegenda(idioma); fechar() } }
                            }
                        }
                    }
                    IconButton(onClick = { aoPainel(null) }) { Icon(Simbolo.Fechar, "Fechar as opções", tint = Color.White) }
                } else Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(FormaBotao).background(if (estado.velocidade == 1f) Color.White.copy(alpha = .14f) else VermelhoMarca)
                            .clickable(role = Role.Button) { aoPainel(Painel.Velocidade) }.semantics { contentDescription = "Velocidade, ${rotuloDaVelocidade(estado.velocidade)}" }
                            .heightIn(min = 40.dp).widthIn(min = 52.dp).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(rotuloDaVelocidade(estado.velocidade), style = MaterialTheme.typography.labelLarge, color = Color.White) }
                    Spacer(Modifier.weight(1f))
                    if (estado.idiomas.isNotEmpty()) IconButton(onClick = { aoPainel(Painel.Legenda) }) {
                        Icon(Simbolo.Legendas, "Legendas", tint = if (estado.legenda in estado.idiomas) cores.primary else Color.White)
                    }
                    IconButton(onClick = aoTrancar) { Icon(Simbolo.Trancar, "Trancar a tela", tint = Color.White) }
                    IconButton(onClick = { aoMexer(); aoPreencher() }) { Icon(if (preenchido) Simbolo.Ajustar else Simbolo.Preencher, if (preenchido) "Mostrar o quadro inteiro" else "Preencher a tela", tint = Color.White) }
                    IconButton(onClick = { aoMexer(); aparelho.girar() }, Modifier.offset(x = 12.dp)) { Icon(Simbolo.Girar, "Girar a tela", tint = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun Escolha(rotulo: String, atual: Boolean, aoClicar: () -> Unit) = Box(
    Modifier.clip(FormaBotao).background(if (atual) VermelhoMarca else Color.White.copy(alpha = .14f))
        .selectable(atual, role = Role.RadioButton, onClick = aoClicar).heightIn(min = 40.dp).padding(horizontal = 14.dp),
    contentAlignment = Alignment.Center,
) { Text(rotulo, style = MaterialTheme.typography.labelLarge, color = Color.White) }

/** Legenda no pé do quadro, e não da tela: em pé, um filme deitado fica no meio. Sobe se os controles a cobririam. */
@Composable
private fun Falas(linhas: List<String>, controles: Boolean, modifier: Modifier) = BoxWithConstraints(modifier, contentAlignment = Alignment.BottomCenter) {
    val densidade = LocalDensity.current
    val tela = LocalWindowInfo.current.containerSize.height
    var texto by remember { mutableIntStateOf(0) }
    val alvo = with(densidade) { subidaDaLegenda(tela.toDp().value, ((tela - constraints.maxHeight) / 2).coerceAtLeast(0).toDp().value, texto.toDp().value, controles) }
    val subida by animateDpAsState(alvo.dp, tween(Movimento.Media), label = "subida")
    if (linhas.isNotEmpty()) Text(
        linhas.joinToString("\n"), Modifier.offset { IntOffset(0, -subida.roundToPx()) }.padding(horizontal = 24.dp).onSizeChanged { texto = it.height }.clip(FormaCampo).background(Color.Black.copy(alpha = .66f)).padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = Color.White, textAlign = TextAlign.Center,
    )
}

@Composable
private fun BotaoRedondo(icone: ImageVector, descricao: String, habilitado: Boolean, aoClicar: () -> Unit) =
    IconButton(onClick = aoClicar, Modifier.size(54.dp).clip(FormaCapsula).background(Color.Black.copy(alpha = .34f)), enabled = habilitado) { Icon(icone, descricao, Modifier.size(30.dp), tint = Color.White.copy(alpha = if (habilitado) 1f else .35f)) }

@Composable
private fun BotaoSobreVideo(rotulo: String, icone: ImageVector, aoClicar: () -> Unit) = Button(
    onClick = aoClicar, shape = FormaBotao, contentPadding = PaddingValues(horizontal = 16.dp),
    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = .16f), contentColor = Color.White), modifier = Modifier.heightIn(min = 48.dp),
) {
    Icon(icone, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(rotulo, style = MaterialTheme.typography.labelLarge)
}

/** Do lado oposto ao do dedo, para a mão não o cobrir. */
@Composable
private fun Medidor(ajuste: Ajuste?, modifier: Modifier) {
    var ultimo by remember { mutableStateOf(ajuste) }
    if (ajuste != null) ultimo = ajuste
    AnimatedVisibility(ajuste != null, modifier.safeDrawingPadding().padding(horizontal = 24.dp), enter = fadeIn(tween(Movimento.Curta)), exit = fadeOut(tween(Movimento.Media))) {
        val mostrado = ultimo ?: return@AnimatedVisibility
        Column(
            Modifier.clip(FormaBloco).background(Color.Black.copy(alpha = .62f)).padding(horizontal = 14.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(5.dp, 128.dp).clip(FormaCapsula).background(Color.White.copy(alpha = .24f)).drawBehind {
                drawRect(Color.White, Offset(0f, size.height * (1f - mostrado.valor)), Size(size.width, size.height * mostrado.valor))
            })
            Icon(
                when { mostrado.tipo == Arraste.Brilho -> Simbolo.Brilho; mostrado.valor <= 0f -> Simbolo.Mudo; else -> Simbolo.Volume },
                if (mostrado.tipo == Arraste.Brilho) "Brilho" else "Volume", Modifier.size(24.dp), tint = Color.White,
            )
        }
    }
}

/** O lado tocado acende e soma os segundos enquanto os toques continuam. */
@Composable
private fun BoxScope.RastroDoPulo(pulo: Pulo?) {
    var ultimo by remember { mutableStateOf(pulo) }
    if (pulo != null) ultimo = pulo
    val mostrado = ultimo ?: return
    AnimatedVisibility(pulo != null, Modifier.align(if (mostrado.lado < 0) Alignment.CenterStart else Alignment.CenterEnd), enter = fadeIn(tween(80)), exit = fadeOut(tween(Movimento.Media))) {
        val salto = remember { Animatable(1f) }
        LaunchedEffect(mostrado.vez) { salto.snapTo(.8f); salto.animateTo(1f, Movimento.molaToque()) }
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(.38f).drawBehind {
                // Um arco que nasce fora da tela: marca o lado sem desenhar uma caixa.
                val raio = minOf(size.height * .74f, size.width * 1.9f)
                val centro = Offset(if (mostrado.lado < 0) size.width - raio else raio, size.height / 2)
                drawCircle(Color.White.copy(alpha = .15f), raio, centro)
            },
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.graphicsLayer { scaleX = salto.value; scaleY = salto.value }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(if (mostrado.lado < 0) Simbolo.Retroceder else Simbolo.Adiantar, null, Modifier.size(34.dp), tint = Color.White)
                Text("${mostrado.segundos} s", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
        }
    }
}

@Composable
private fun Legenda(texto: String?, modifier: Modifier) {
    var ultimo by remember { mutableStateOf(texto) }
    if (texto != null) ultimo = texto
    AnimatedVisibility(texto != null, modifier, enter = fadeIn(tween(Movimento.Curta)), exit = fadeOut(tween(Movimento.Curta))) {
        Text(
            ultimo.orEmpty(), Modifier.clip(FormaBotao).background(Color.Black.copy(alpha = .62f)).padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), color = Color.White,
        )
    }
}
