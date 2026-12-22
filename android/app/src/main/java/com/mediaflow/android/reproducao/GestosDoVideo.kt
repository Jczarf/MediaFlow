package com.mediaflow.android.reproducao

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** O que um arrasto no vídeo faz, conforme o lado e a direção em que ele começa. */
internal enum class Arraste { Tempo, Brilho, Volume, Fechar }

/** Um terço de cada lado para brilho e volume; o meio, puxado para baixo, fecha. */
internal fun arrasteDe(x: Float, largura: Float, dx: Float, dy: Float): Arraste? = when {
    abs(dx) > abs(dy) -> Arraste.Tempo
    x < largura * .33f -> Arraste.Brilho
    x > largura * .67f -> Arraste.Volume
    dy > 0 -> Arraste.Fechar
    else -> null
}

/** Quanto do vídeo cabe na largura da tela: ajuste fino num filme, o vídeo todo num curto. */
internal fun alcanceDoArraste(duracao: Long): Long = minOf(duracao, maxOf(60_000L, duracao / 8))

internal interface GestosDoVideo {
    fun tocou()
    /** [lado]: -1 esquerda, 0 meio, 1 direita. */
    fun tocouDuasVezes(lado: Int)
    /** Toques seguidos no mesmo lado continuam somando sem esperar outro duplo. */
    fun somando(lado: Int): Boolean
    fun segurou(sim: Boolean)
    fun comecou(tipo: Arraste): Boolean
    /** Fração da tela andada desde o começo do gesto. */
    fun moveu(tipo: Arraste, fracao: Float)
    fun soltou(tipo: Arraste, velocidade: Float)
    fun pincou(fator: Float)
    fun soltouPinca()
}

@Composable
internal fun Modifier.gestosDoVideo(ativos: Boolean, gestos: GestosDoVideo): Modifier {
    val atual by rememberUpdatedState(gestos)
    if (!ativos) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val toque = awaitFirstDown()
            val folga = viewConfiguration.touchSlop
            // Junto às bordas, o gesto é do sistema: chamar as barras, voltar.
            val borda = 24.dp.toPx()
            val naBorda = toque.position.y < borda || toque.position.y > size.height - borda || toque.position.x < borda / 2 || toque.position.x > size.width - borda / 2
            val primeiro = try {
                withTimeout(viewConfiguration.longPressTimeoutMillis) { esperarDecisao(toque, folga) }
            } catch (_: PointerEventTimeoutCancellationException) {
                Decisao.Segurou
            }
            when (primeiro) {
                Decisao.Segurou -> {
                    atual.segurou(true)
                    try {
                        do { val evento = awaitPointerEvent(); evento.changes.forEach { it.consume() } } while (evento.changes.any { it.pressed })
                    } finally { atual.segurou(false) }
                }
                Decisao.Pinca -> {
                    do {
                        val evento = awaitPointerEvent()
                        if (evento.changes.count { it.pressed } >= 2) atual.pincou(evento.calculateZoom())
                        evento.changes.forEach { it.consume() }
                    } while (evento.changes.any { it.pressed })
                    atual.soltouPinca()
                }
                is Decisao.Moveu -> if (!naBorda) arrastar(toque, primeiro.ate, atual)
                Decisao.Soltou -> {
                    val lado = ladoDe(toque.position.x, size.width)
                    if (lado != 0 && atual.somando(lado)) { atual.tocouDuasVezes(lado); return@awaitEachGesture }
                    val segundo = try {
                        withTimeout(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
                    } catch (_: PointerEventTimeoutCancellationException) { null }
                    if (segundo == null) atual.tocou() else {
                        segundo.consume()
                        atual.tocouDuasVezes(ladoDe(segundo.position.x, size.width))
                        do { val evento = awaitPointerEvent(); evento.changes.forEach { it.consume() } } while (evento.changes.any { it.pressed })
                    }
                }
                Decisao.Nada -> Unit
            }
        }
    }
}

private fun ladoDe(x: Float, largura: Int) = when { x < largura * .36f -> -1; x > largura * .64f -> 1; else -> 0 }

private sealed interface Decisao {
    data object Soltou : Decisao
    data object Segurou : Decisao
    data object Pinca : Decisao
    data object Nada : Decisao
    class Moveu(val ate: Offset) : Decisao
}

private suspend fun AwaitPointerEventScope.esperarDecisao(toque: PointerInputChange, folga: Float): Decisao {
    while (true) {
        val evento = awaitPointerEvent()
        if (evento.changes.count { it.pressed } >= 2) return Decisao.Pinca
        val mudanca = evento.changes.firstOrNull { it.id == toque.id } ?: return Decisao.Nada
        if (mudanca.isConsumed) return Decisao.Nada
        if (!mudanca.pressed) { mudanca.consume(); return Decisao.Soltou }
        if ((mudanca.position - toque.position).getDistance() > folga) { mudanca.consume(); return Decisao.Moveu(mudanca.position) }
    }
}

private suspend fun AwaitPointerEventScope.arrastar(toque: PointerInputChange, ate: Offset, gestos: GestosDoVideo) {
    val inicio = ate - toque.position
    val tipo = arrasteDe(toque.position.x, size.width.toFloat(), inicio.x, inicio.y) ?: return
    if (!gestos.comecou(tipo)) return
    val velocidade = VelocityTracker()
    // Conta a partir de onde a direção ficou clara: nada salta no primeiro movimento.
    while (true) {
        val mudanca = awaitPointerEvent().changes.firstOrNull { it.id == toque.id } ?: break
        mudanca.consume()
        if (!mudanca.pressed) break
        velocidade.addPosition(mudanca.uptimeMillis, mudanca.position)
        val andou = mudanca.position - ate
        gestos.moveu(tipo, if (tipo == Arraste.Tempo) andou.x / size.width else andou.y / size.height)
    }
    gestos.soltou(tipo, velocidade.calculateVelocity().y)
}

// Medidas do player com os controles à vista, em dp.
private const val PeDosControles = 132f
private const val TopoDosControles = 68f
private const val RaioDoBotao = 38f
private const val Folga = 8f
private const val DuasLinhas = 54f

/** Com o celular deitado, os botões do meio sobem o bastante para duas linhas de legenda caberem entre eles e a barra. */
internal fun recuoDosBotoes(tela: Float, comLegenda: Boolean): Float = if (!comLegenda) 0f
    else (PeDosControles + DuasLinhas + Folga + RaioDoBotao - tela / 2).coerceIn(0f, (tela / 2 - RaioDoBotao - TopoDosControles).coerceAtLeast(0f))

/**
 * Distância da legenda ao pé do quadro, que fica a [sobra] do pé da tela. Com os
 * [controles], ela passa por cima da barra e nunca por baixo do botão de tocar:
 * em pé, num filme deitado, desce para fora do quadro.
 */
internal fun subidaDaLegenda(tela: Float, sobra: Float, texto: Float, controles: Boolean): Float = if (!controles) 12f
    else minOf((PeDosControles - sobra).coerceAtLeast(12f), tela / 2 + recuoDosBotoes(tela, true) - RaioDoBotao - Folga - texto - sobra)
