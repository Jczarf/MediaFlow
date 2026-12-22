package com.mediaflow.android.reproducao

import kotlin.math.abs
import com.mediaflow.android.ui.entre
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.mediaflow.android.motor.encerrar
import com.mediaflow.android.ui.IconeReproducao
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.TrocaVertical
import com.mediaflow.android.ui.tomDaCapa
import com.mediaflow.android.ui.duracao

/** De quanto em quanto tempo a posição é lida do player. */
private const val PassoDaPosicao = 500L

/** Posição atualizada enquanto o composable está visível e a música toca. */
@Composable
internal fun rememberPosicao(reprodutor: Reprodutor, estado: EstadoMusica): MutableLongState {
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
                Column(Modifier.weight(1f).clipToBounds().graphicsLayer { translationX = troca.desvio; alpha = troca.nitidez }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                IconButton(onClick = reprodutor::proxima, enabled = estado.temProxima) {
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
                // Enfeite: a posição se lê e se muda no player, e aqui ela só roubaria o toque dos botões no leitor de tela.
                modifier = Modifier.fillMaxWidth().height(2.dp).clearAndSetSemantics {}, color = cores.primary,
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
internal fun PosicaoNaFaixa(posicao: Long, duracao: Long, arrastando: Float?, controle: @Composable (Float) -> Unit) {
    val suave by posicaoSuave(posicao, duracao, arrastando)
    controle(arrastando ?: suave)
}
