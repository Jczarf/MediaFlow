package com.mediaflow.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** O que faltou, desenhado na primeira capa da prateleira. */
internal enum class Falta(val larga: Boolean = false) { Musica, Video(larga = true), Resultado, Midia, Arquivo }

/**
 * Lugar sem nada para mostrar: a prateleira de capas aparece com as peças que
 * faltam, o texto diz o motivo e as linhas de [saidas] levam adiante.
 */
@Composable
internal fun Vazio(falta: Falta, titulo: String, texto: String, modifier: Modifier = Modifier, saidas: @Composable ColumnScope.() -> Unit = {}) {
    val cores = MaterialTheme.colorScheme
    Bloco(modifier) {
        Column(Modifier.fillMaxWidth().background(cores.surfaceVariant).padding(vertical = 18.dp)) {
            Prateleira(falta, 124.dp, Modifier.fillMaxWidth())
            Column(
                Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp).semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(titulo, style = MaterialTheme.typography.titleLarge)
                Text(texto, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
            }
        }
        saidas()
    }
}

/** O mesmo aviso onde há pouco espaço, como numa folha com o teclado aberto. */
@Composable
internal fun VazioCurto(falta: Falta, titulo: String, texto: String, modifier: Modifier = Modifier) {
    val cores = MaterialTheme.colorScheme
    Bloco(modifier) {
        Row(
            Modifier.fillMaxWidth().background(cores.surfaceVariant).padding(14.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Prateleira(falta, 60.dp, Modifier.width(if (falta.larga) 107.dp else 60.dp), recuo = 0.dp, sozinha = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                Text(texto, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
            }
        }
    }
}

/** A primeira capa traz o que se procurava; as outras são só o lugar delas, sumindo para o lado. */
@Composable
private fun Prateleira(falta: Falta, altura: Dp, modifier: Modifier, recuo: Dp = 18.dp, sozinha: Boolean = false) {
    val reduzido = animacoesReduzidas()
    val chegada = remember { Animatable(if (reduzido) 1f else 0f) }
    val gesto = remember { Animatable(if (reduzido) 1f else 0f) }
    LaunchedEffect(Unit) { chegada.animateTo(1f, spring(dampingRatio = .78f, stiffness = 210f)) }
    LaunchedEffect(Unit) { gesto.animateTo(1f, tween(1_050, delayMillis = 180, easing = Movimento.Traco)) }
    // O lugar vazio é a cor da capa bem diluída no bloco; no escuro ela viraria marrom, e o cinza serve melhor.
    val fundoDoBloco = MaterialTheme.colorScheme.surfaceVariant
    val silhueta = if (fundoDoBloco.luminance() < .5f) lerp(fundoDoBloco, Color.White, .08f) else lerp(fundoDoBloco, VermelhoMarca, .12f)
    val simbolo: ImageVector? = when (falta) { Falta.Resultado -> Simbolo.Buscar; Falta.Arquivo -> Simbolo.Pasta; else -> null }
    val pintor = simbolo?.let { rememberVectorPainter(it) }
    val marca = remember { TracoMedido() }
    Spacer(modifier.height(altura).drawWithCache {
        val capa = Size(if (falta.larga) size.height * 16 / 9 else size.height, size.height)
        val canto = CornerRadius(if (sozinha) 10.dp.toPx() else 14.dp.toPx())
        val contorno = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, capa), canto)) }
        val tinta = Brush.linearGradient(listOf(Color(0xffc22a35), Color(0xff7d141d)), Offset.Zero, Offset(capa.width * .8f, capa.height))
        val inicio = recuo.toPx()
        val passo = capa.width + 10.dp.toPx()
        val salto = 56.dp.toPx()
        onDrawBehind {
            if (!sozinha) {
                var i = 1
                while (inicio + passo * i < size.width) {
                    // As de trás chegam de mais longe: a fila se estica ao entrar.
                    val x = inicio + passo * i + (1f - chegada.value) * salto * i
                    val alfa = (.95f - .32f * (i - 1)).coerceAtLeast(.2f) * chegada.value.coerceIn(0f, 1f)
                    drawRoundRect(silhueta, Offset(x, 0f), capa, canto, alpha = alfa)
                    i++
                }
            }
            withTransform({ translate(inicio + (1f - chegada.value) * salto * .4f, 0f) }) {
                clipPath(contorno) {
                    drawRect(tinta, size = capa)
                    val fundo = capa.height * 1.5f / 24f
                    if (falta == Falta.Musica || falta == Falta.Video) withTransform({
                        translate(capa.width - capa.height * 1.12f, -capa.height * .3f)
                        scale(fundo, fundo, Offset.Zero)
                    }) { drawPath(marca.entre(0f, 1f), Color.White.copy(alpha = .09f), style = Traco) }
                }
                when (falta) {
                    Falta.Musica -> silencio(capa, gesto.value)
                    Falta.Video -> semVideo(capa, gesto.value)
                    Falta.Midia -> {
                        val escala = capa.height * .6f / 24f
                        withTransform({
                            translate((capa.width - 24f * escala) / 2, (capa.height - 24f * escala) / 2)
                            scale(escala, escala, Offset.Zero)
                        }) { if (gesto.value > 0f) drawPath(marca.entre(0f, gesto.value), Color.White, style = Traco) }
                    }
                    else -> pintor?.let {
                        val lado = capa.height * .44f
                        // A lupa varre um pouco antes de parar; a pasta só assenta.
                        val desvio = if (falta == Falta.Resultado) kotlin.math.sin(gesto.value * Math.PI * 2).toFloat() * capa.width * .1f else 0f
                        withTransform({ translate((capa.width - lado) / 2 + desvio, (capa.height - lado) / 2) }) {
                            with(it) { draw(Size(lado, lado), colorFilter = ColorFilter.tint(Color.White)) }
                        }
                    }
                }
            }
        }
    })
}

private val Traco = Stroke(EspessuraDaMarca, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val Onda = floatArrayOf(.36f, .7f, .5f, 1f, .62f, .82f, .4f)

/** A onda se cala: fica a silhueta dela e, no meio, a linha parada. */
private fun DrawScope.silencio(capa: Size, gesto: Float) {
    val barra = capa.height * .055f
    val passo = barra * 2f
    var x = capa.width / 2 - (passo * (Onda.size - 1) + barra) / 2
    Onda.forEachIndexed { i, altura ->
        // Do meio para as pontas, como um som que acaba.
        val atraso = kotlin.math.abs(i - Onda.size / 2) * .09f
        val calada = ((gesto - atraso) / (1f - .27f)).coerceIn(0f, 1f)
        val cheia = maxOf(barra, capa.height * .5f * altura)
        barraDaOnda(x, cheia, barra, capa.height, .26f)
        barraDaOnda(x, cheia + (barra - cheia) * calada, barra, capa.height, 1f)
        x += passo
    }
}

private fun DrawScope.barraDaOnda(x: Float, altura: Float, largura: Float, total: Float, alfa: Float) =
    drawRoundRect(Color.White, Offset(x, (total - altura) / 2), Size(largura, altura), CornerRadius(largura / 2), alpha = alfa)

/** Só o contorno do reproduzir: o vídeo dele não está ali. */
private fun DrawScope.semVideo(capa: Size, gesto: Float) {
    val lado = capa.height * .17f
    val centro = Offset(capa.width / 2, capa.height / 2)
    val seta = Path().apply {
        moveTo(centro.x - lado * .72f, centro.y - lado)
        lineTo(centro.x + lado, centro.y)
        lineTo(centro.x - lado * .72f, centro.y + lado)
        close()
    }
    drawPath(seta, Color.White, alpha = (1f - gesto) * .9f)
    drawPath(seta, Color.White, style = Stroke(capa.height * .042f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
