package com.mediaflow.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CancellationException

/**
 * Caminho entre duas telas: 0 é a de origem, 1 é a que se abre por cima. Dedo,
 * toque e gesto de voltar mexem no mesmo valor, então a passagem pode ser
 * segurada, invertida ou largada no meio, e segue na velocidade que tinha.
 */
@Stable
internal class Passagem(aberta: Boolean) {
    private val valor = Animatable(if (aberta) 1f else 0f).apply { updateBounds(0f, 1f) }
    val fracao get() = valor.value
    /** Nada da tela de cima aparece. */
    val fechada get() = valor.value == 0f && !valor.isRunning
    val parada get() = !valor.isRunning && (valor.value == 0f || valor.value == 1f)

    suspend fun mover(delta: Float) = valor.snapTo((valor.value + delta).coerceIn(0f, 1f))

    suspend fun fixar(aberta: Boolean) = valor.snapTo(if (aberta) 1f else 0f)

    /** Leva até o fim; sem [velocidade], aproveita a que a passagem já tinha. */
    suspend fun levar(abrir: Boolean, velocidade: Float? = null) {
        valor.animateTo(if (abrir) 1f else 0f, spring(dampingRatio = .95f, stiffness = 620f, visibilityThreshold = .0005f), velocidade ?: valor.velocity)
    }

    /** O dedo soltou: decide pelo lugar aonde o movimento chegaria sozinho. [aberta] é de onde o gesto partiu. */
    fun decidir(aberta: Boolean, velocidade: Float): Boolean = valor.value + velocidade * .16f > if (aberta) .68f else .3f

    /** Gesto de voltar do Android: a tela de cima recua com o dedo; largando, fecha. */
    suspend fun acompanharVoltar(aoConcluir: () -> Unit, gesto: suspend (seguir: suspend (Float) -> Unit) -> Unit) = try {
        gesto { valor.snapTo(1f - it * .3f) }
        aoConcluir()
    } catch (erro: CancellationException) {
        levar(true)
        throw erro
    }
}

/** Mantém a passagem de acordo com o estado da tela, sem repetir o que um gesto já começou. */
@Composable
internal fun rememberPassagem(aberta: Boolean): Passagem {
    val passagem = remember { Passagem(aberta) }
    val alvo by rememberUpdatedState(aberta)
    LaunchedEffect(aberta) { passagem.levar(alvo) }
    return passagem
}

/** Recorte da tela que nasce de uma peça: [area] em pixels da própria camada. */
internal class RecorteDaPassagem(private val area: Rect, private val raio: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(area, CornerRadius(raio)))
}

/** Entre a peça e a tela inteira. */
internal fun entre(de: Rect, ate: Rect, fracao: Float) = androidx.compose.ui.geometry.lerp(de, ate, fracao)
