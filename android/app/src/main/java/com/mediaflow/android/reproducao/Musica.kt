package com.mediaflow.android.reproducao

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mediaflow.android.ServicoMusica
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.itemMusical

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
        val pedido = MediaController.Builder(contexto, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (controle === controller) desconectar()
                }
            })
            .buildAsync()
        futuro = pedido
        pedido.addListener({
            // A Activity pode ter parado e criado outra conexão enquanto esta terminava.
            if (futuro !== pedido) return@addListener
            val conectado = runCatching { pedido.get() }.getOrNull()
            if (conectado == null) {
                desconectar()
                return@addListener
            }
            controle = conectado
            conectado.addListener(ouvinte)
            atualizar(conectado)
            val comandos = pendentes.toList()
            pendentes.clear()
            comandos.forEach { it(conectado) }
        }, ContextCompat.getMainExecutor(contexto))
    }

    fun desconectar() {
        val anterior = futuro
        futuro = null
        controle?.removeListener(ouvinte)
        controle = null
        // Comandos ainda não entregues pertencem à conexão que foi encerrada.
        pendentes.clear()
        estadoInterno.value = EstadoMusica()
        anterior?.let { MediaController.releaseFuture(it) }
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
