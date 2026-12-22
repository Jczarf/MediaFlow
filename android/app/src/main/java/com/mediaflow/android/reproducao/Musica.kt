package com.mediaflow.android.reproducao

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.session.SessionCommand
import com.mediaflow.android.AcaoSono
import com.mediaflow.android.ExtraMinutos
import com.mediaflow.android.ExtraSessaoDeSom
import com.mediaflow.android.ExtraSono
import com.mediaflow.android.SonoNoFimDaFaixa
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mediaflow.android.ServicoMusica
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.falhaDoSom
import com.mediaflow.android.itemMusical

internal data class Faixa(val id: String, val titulo: String, val origem: String, val autor: String = "")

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
    /** Falso enquanto a tela só lembra o que viu por último, sem conexão com o serviço. */
    val ligada: Boolean = false,
    val velocidade: Float = 1f,
    /** Timer para dormir: quando para ([SystemClock.elapsedRealtime]), [SonoNoFimDaFaixa] ou zero. */
    val sono: Long = 0,
    /** Muda quando a posição salta (barra, faixa anterior, fone, notificação), mesmo com a música parada. */
    val saltos: Int = 0,
    /** Há para onde ir de cada lado, contando a repetição. */
    val temAnterior: Boolean = false,
    val temProxima: Boolean = false,
    /** Sessão de som do player: é nela que o equalizador do aparelho age. Zero sem ela. */
    val som: Int = 0,
) {
    val atual get() = fila.getOrNull(indice)
}

/** Entre uma faixa e outra o player carrega por um instante; a música não parou. */
private val Player.emReproducao get() = playWhenReady && playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
    (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

/** Guarda o [Reprodutor] quando a tela é recriada: girar o aparelho não fecha o player nem o miniplayer. */
internal class SessaoReproducao(app: Application) : AndroidViewModel(app) {
    val reprodutor = Reprodutor(app)
    override fun onCleared() = reprodutor.desconectar()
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
    private var ultimaPosicao = 0L
    private var desligadaEm = 0L
    private val estadoInterno = MutableStateFlow(EstadoMusica())
    val estado = estadoInterno.asStateFlow()

    private var saltos = 0

    private val ouvinte = object : Player.Listener {
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { saltos++ }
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

                override fun onExtrasChanged(controller: MediaController, extras: Bundle) { if (controle === controller) atualizar(controller) }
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
            // Os comandos vêm antes da leitura: quem pediu para tocar não vê a fila vazia de um instante atrás.
            val comandos = pendentes.toList()
            pendentes.clear()
            comandos.forEach { it(conectado) }
            atualizar(conectado)
        }, ContextCompat.getMainExecutor(contexto))
    }

    /**
     * A tela saiu de vista: larga a conexão, mas lembra o que mostrava. Na volta, player e miniplayer
     * já estão no lugar, e a próxima conexão corrige o que tiver mudado.
     */
    fun desligar() {
        val lembrado = estadoInterno.value
        ultimaPosicao = posicao()
        desligadaEm = SystemClock.elapsedRealtime()
        largar()
        estadoInterno.value = lembrado.copy(ligada = false)
    }

    /** Larga a conexão e esquece a música. */
    fun desconectar() {
        largar()
        estadoInterno.value = EstadoMusica()
    }

    private fun largar() {
        val anterior = futuro
        futuro = null
        controle?.removeListener(ouvinte)
        controle = null
        // Comandos ainda não entregues pertencem à conexão que foi encerrada.
        pendentes.clear()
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
            Faixa(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.subtitle?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty())
        }
        estadoInterno.value = EstadoMusica(
            ativa = fila.isNotEmpty(),
            tocando = player.emReproducao,
            carregando = player.playbackState == Player.STATE_BUFFERING,
            fila = fila,
            indice = player.currentMediaItemIndex.coerceAtLeast(0),
            // Uma fila que acabou de voltar ainda não abriu o arquivo: o tamanho vem da biblioteca.
            duracao = player.duration.takeIf { it > 0 } ?: player.mediaMetadata.durationMs ?: 0,
            aleatorio = player.shuffleModeEnabled,
            repeticao = player.repeatMode,
            erro = player.playerError?.let {
                if (falhaDoSom(it.errorCode)) "O aparelho não abriu a saída de som. Toque em reproduzir para tentar de novo."
                else "Não foi possível tocar esta faixa. O arquivo pode ter sido removido ou a pasta ficou sem acesso."
            },
            ligada = true,
            saltos = saltos,
            velocidade = player.playbackParameters.speed,
            sono = (player as? MediaController)?.sessionExtras?.getLong(ExtraSono) ?: 0,
            temAnterior = player.hasPreviousMediaItem(),
            temProxima = player.hasNextMediaItem(),
            som = (player as? MediaController)?.sessionExtras?.getInt(ExtraSessaoDeSom) ?: 0,
        )
    }

    /** Posição atual em milissegundos, lida do player a cada consulta. Sem conexão, a última conhecida, contando o tempo que passou. */
    fun posicao(): Long = controle?.currentPosition ?: estadoInterno.value.let { lembrado ->
        if (!lembrado.ativa) return 0
        val passado = if (lembrado.tocando) SystemClock.elapsedRealtime() - desligadaEm else 0
        (ultimaPosicao + passado).coerceAtMost(lembrado.duracao.coerceAtLeast(ultimaPosicao))
    }

    /**
     * Toca [midias] a partir de [inicio]. Só identificadores vão ao serviço, que resolve os arquivos.
     * Com [acompanhar] (a biblioteca inteira, sem busca nem filtro de origem), os áudios baixados
     * depois entram no fim da fila enquanto ela durar.
     */
    fun tocar(midias: List<Midia>, inicio: Int = 0, acompanhar: Boolean = false, aleatorio: Boolean = false) = comando { c ->
        // Quem pede a ordem da lista não quer o sorteio que ficou ligado de outra vez.
        c.shuffleModeEnabled = aleatorio
        c.setMediaItems(midias.map { itemMusical(it, null, acompanhar) }, inicio.coerceIn(0, (midias.size - 1).coerceAtLeast(0)), 0)
        c.prepare()
        c.play()
    }

    fun alternar() = comando { c ->
        // O mesmo critério do ícone: também dá para pausar enquanto carrega.
        if (c.emReproducao) c.pause() else {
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

    fun escolherVelocidade(valor: Float) = comando { it.setPlaybackSpeed(valor) }

    /** Zero cancela; negativo para no fim da faixa. */
    fun programarSono(minutos: Int) = comando { it.sendCustomCommand(SessionCommand(AcaoSono, Bundle.EMPTY), Bundle().apply { putInt(ExtraMinutos, minutos) }) }

    fun proxima() = comando { it.seekToNextMediaItem() }
    fun anterior() = comando { it.seekToPrevious() }
    /** A faixa de trás mesmo com a atual já adiantada: é o que o arrasto para o lado promete. */
    fun faixaAnterior() = comando { it.seekToPreviousMediaItem() }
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
