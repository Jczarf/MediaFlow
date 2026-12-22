package com.mediaflow.android.biblioteca

import kotlinx.coroutines.CancellationException
import com.mediaflow.android.ui.entre
import com.mediaflow.android.ui.RecorteDaPassagem
import com.mediaflow.android.ui.Passagem
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Passagem entre a biblioteca e uma coleção, que dividem a mesma lista: a tela
 * de antes fica como imagem, e a coleção cresce do cartão tocado até ocupar
 * tudo. Na volta, é a imagem da coleção que encolhe até o cartão.
 */
@Stable
internal class AberturaDaColecao {
    /** Onde está o cartão de cada coleção, em relação à lista. */
    val areas = mutableMapOf<String?, Rect>()
    private var moldura: LayoutCoordinates? = null
    private var camada: GraphicsLayer? = null
    private var gravando by mutableStateOf(false)
    private var imagem by mutableStateOf<ImageBitmap?>(null)
    private var area by mutableStateOf(Rect.Zero)
    private var abrindo by mutableStateOf(true)
    private val passagem = Passagem(true)
    private var trabalho: Job? = null
    private var rumoAColecao = false

    fun medir(id: String, peca: LayoutCoordinates) {
        moldura?.takeIf { it.isAttached && peca.isAttached }?.let { areas[id] = it.localBoundingBoxOf(peca, clipBounds = false) }
    }

    /** Uma passagem por vez. Voltar com a coleção ainda abrindo a recolhe dali mesmo, sem esperar que ela termine. */
    fun passar(escopo: CoroutineScope, area: Rect, abrindo: Boolean, trocar: () -> Unit) {
        val anterior = trabalho?.takeIf { it.isActive }
        // Toque ou voltar repetido: já está a caminho.
        if (anterior != null && abrindo == rumoAColecao) return
        val desfazer = anterior != null && !abrindo && imagem != null
        rumoAColecao = abrindo
        trabalho = escopo.launch {
            anterior?.cancelAndJoin()
            if (desfazer) passagem.levar(false) else imagem = null
            if (desfazer) trocar() else animar(area, abrindo, trocar)
            // Sem a imagem, o conteúdo está no lugar dele: é o fim de qualquer passagem.
            imagem = null
        }
    }

    private suspend fun animar(area: Rect, abrindo: Boolean, trocar: () -> Unit) {
        gravando = true
        val foto = try {
            // Um quadro para gravar a tela como está; sem a imagem, a troca acontece do mesmo jeito.
            withFrameNanos { }
            withFrameNanos { }
            camada?.toImageBitmap()
        } catch (erro: CancellationException) {
            throw erro
        } catch (_: RuntimeException) {
            null
        } finally {
            gravando = false
        }
        passagem.fixar(aberta = !abrindo)
        this.area = area
        this.abrindo = abrindo
        imagem = foto
        trocar()
        if (foto == null) return
        withFrameNanos { }
        passagem.levar(abrindo, velocidade = 0f)
    }

    @Composable
    fun moldura(): Modifier {
        val gravadora = rememberGraphicsLayer().also { camada = it }
        return Modifier.onGloballyPositioned { moldura = it }.drawWithContent {
            val foto = imagem
            when {
                gravando -> {
                    gravadora.record { this@drawWithContent.drawContent() }
                    drawLayer(gravadora)
                }
                foto != null && abrindo -> { drawImage(foto); drawContent() }
                foto != null -> {
                    drawContent()
                    val fracao = passagem.fracao
                    val agora = entre(area, Rect(0f, 0f, size.width, size.height), fracao)
                    val escala = agora.width / size.width
                    val recorte = Path().apply { addRoundRect(RoundRect(agora, CornerRadius(18.dp.toPx() * (1f - fracao * fracao * fracao)))) }
                    clipPath(recorte) {
                        withTransform({ translate(agora.left, agora.top); scale(escala, escala, Offset.Zero) }) { drawImage(foto, alpha = (fracao * 7f).coerceAtMost(1f)) }
                    }
                }
                else -> drawContent()
            }
        }
    }

    fun conteudo(fundo: Color): Modifier = Modifier.graphicsLayer {
        val fracao = passagem.fracao
        if (imagem == null || !abrindo || fracao >= 1f) return@graphicsLayer
        val agora = entre(area, Rect(0f, 0f, size.width, size.height), fracao)
        val escala = agora.width / size.width
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = escala
        scaleY = escala
        translationX = agora.left
        translationY = agora.top
        alpha = (fracao * 7f).coerceIn(0f, 1f)
        clip = true
        shape = RecorteDaPassagem(Rect(0f, 0f, size.width, agora.height / escala), 18.dp.toPx() * (1f - fracao * fracao * fracao) / escala)
    }.pointerInput(Unit) {
        // Enquanto uma tela cobre a outra, o segundo toque de um toque duplo cairia num item que ainda nem se vê.
        awaitPointerEventScope {
            while (true) {
                val evento = awaitPointerEvent(PointerEventPass.Initial)
                val coberta = imagem != null && if (abrindo) passagem.fracao < .9f else passagem.fracao > .1f
                if (coberta) evento.changes.forEach { it.consume() }
            }
        }
    }.background(fundo)
}
