package com.mediaflow.android.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Midia

internal enum class TipoAviso {
    /** Deu certo e nada na tela mostra isso. O que a tela já mostra não vira aviso. */
    Confirmacao,
    /** Algo não aconteceu, ou precisa de explicação: fica mais tempo e pode ser fechado. */
    Explicacao,
}

/** Um aviso flutuante. [midia] põe a capa no lugar do ícone; [prazo] desenha o tempo que resta para agir. */
internal class Aviso(
    override val message: String,
    val tipo: TipoAviso,
    val titulo: String? = null,
    val midia: Midia? = null,
    val prazo: Long? = null,
    override val actionLabel: String? = null,
    override val duration: SnackbarDuration = if (tipo == TipoAviso.Explicacao || actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
) : SnackbarVisuals {
    override val withDismissAction get() = tipo == TipoAviso.Explicacao
    private val inicio = SystemClock.uptimeMillis()
    /** Quanto do prazo ainda resta: o cartão muda de lugar entre uma tela e outra, o tempo não recomeça. */
    val restante get() = prazo?.let { (it - (SystemClock.uptimeMillis() - inicio)).coerceIn(0, it) } ?: 0
}

/**
 * Cartão do aviso, da mesma família da doca e logo acima dela. Arrastar para
 * o lado dispensa, menos quando há um prazo: ali, sumir com o cartão não pode
 * ser confundido com desfazer.
 */
@Composable
internal fun CartaoAviso(dados: SnackbarData, imagem: (Midia) -> Any?) {
    val aviso = dados.visuals as? Aviso ?: return
    val cores = MaterialTheme.colorScheme
    val escopo = rememberCoroutineScope()
    val desvio = remember(dados) { Animatable(0f) }
    val limite = with(LocalDensity.current) { 96.dp.toPx() }
    val restante = remember(dados) { Animatable(if (aviso.prazo == null) 1f else aviso.restante.toFloat() / aviso.prazo) }
    val comPrazo = aviso.prazo != null && !animacoesReduzidas()
    LaunchedEffect(dados) { if (comPrazo) restante.animateTo(0f, tween(aviso.restante.toInt(), easing = LinearEasing)) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .graphicsLayer { translationX = desvio.value; alpha = 1f - (abs(desvio.value) / (limite * 3)).coerceAtMost(.8f) }
                .draggable(
                    rememberDraggableState { delta -> escopo.launch { desvio.snapTo(desvio.value + delta) } }, Orientation.Horizontal,
                    enabled = aviso.prazo == null,
                    onDragStopped = { velocidade -> if (abs(desvio.value) > limite || abs(velocidade) > 1_800f) dados.dismiss() else desvio.animateTo(0f, Movimento.mola()) },
                ),
            shape = FormaAviso, color = cores.doca, contentColor = cores.onSurface, shadowElevation = 10.dp, border = BorderStroke(1.dp, cores.outlineVariant),
        ) {
            val corPrazo = cores.primary
            Row(
                Modifier.drawWithContent {
                    drawContent()
                    if (comPrazo) drawRect(corPrazo, Offset(0f, size.height - 3.dp.toPx()), Size(size.width * restante.value, 3.dp.toPx()))
                }.heightIn(min = 60.dp).padding(start = 12.dp, end = if (aviso.actionLabel != null || aviso.withDismissAction) 4.dp else 16.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (aviso.midia != null) {
                    Miniatura(imagemDaLinha(aviso.midia, imagem), 0, aviso.midia.audio, if (aviso.midia.audio) Modifier.size(40.dp) else Modifier.width(64.dp).aspectRatio(16f / 9))
                } else {
                    val certo = aviso.tipo == TipoAviso.Confirmacao
                    Box(Modifier.size(36.dp).clip(FormaCampo).background(if (certo) cores.sucessoContainer else cores.abaEscolhida), contentAlignment = Alignment.Center) {
                        Icon(if (certo) Simbolo.Visto else Simbolo.Info, null, Modifier.size(20.dp), tint = if (certo) cores.sucesso else cores.primary)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                    if (aviso.titulo != null) Text(aviso.titulo, style = MaterialTheme.typography.titleSmall)
                    Text(
                        aviso.message, style = if (aviso.titulo != null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (aviso.titulo != null) cores.onSurfaceVariant else cores.onSurface,
                        // O nome de uma mídia pode ser cortado; uma explicação, nunca.
                        maxLines = if (aviso.titulo != null) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                    )
                }
                aviso.actionLabel?.let { rotulo ->
                    TextButton(onClick = dados::performAction, modifier = Modifier.heightIn(min = AlvoMinimo)) { Text(rotulo, style = MaterialTheme.typography.labelLarge) }
                }
                if (aviso.withDismissAction) AcaoFechar("Fechar aviso", dados::dismiss)
            }
        }
    }
}

private val FormaAviso = RoundedCornerShape(18.dp)

/** Para o que a tela já mostra: não aparece nada, mas quem usa leitor de tela fica sabendo. */
@Composable
internal fun Anuncio(texto: String) {
    if (texto.isNotEmpty()) Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = texto })
}
