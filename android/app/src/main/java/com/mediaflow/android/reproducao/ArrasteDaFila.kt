package com.mediaflow.android.reproducao

import kotlin.math.abs
import com.mediaflow.android.ui.Tato
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.core.animate
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

/**
 * Arrastar uma faixa da fila: ela troca de lugar com as vizinhas sob o dedo, e o player só recebe o
 * movimento ao soltar. Vale para uma fila; quando ela muda, começa outro.
 */
@Stable
internal class ArrasteDaFila(private val chaves: List<String>, private val lista: LazyListState, private val tato: Tato, private val mover: (Int, Int) -> Unit) {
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
