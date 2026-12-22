package com.mediaflow.android

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia

/**
 * Reprodução de áudios da biblioteca, com sessão de mídia do Android (controles
 * na notificação, na tela de bloqueio e em fones Bluetooth). Separado do
 * serviço de downloads: cada um tem sua fila e seu ciclo de vida.
 *
 * O player só toca mídias da biblioteca: um comando de outro processo traz o
 * identificador da mídia, e [Sessao.onAddMediaItems] resolve o endereço aqui
 * dentro, só para áudios concluídos e acessíveis. Endereços enviados de fora
 * são ignorados.
 */
class ServicoMusica : MediaSessionService() {
    private var sessao: MediaSession? = null

    /**
     * "Encerrar reprodução" nos controles de mídia: notificação (Android 12 ou
     * anterior, desenhada pelo Media3) e controles do sistema (Android 13+, que
     * mostram os botões extras da sessão). Faz o mesmo que o "X" do miniplayer.
     */
    private val comandoEncerrar = SessionCommand(AcaoEncerrar, Bundle.EMPTY)

    @OptIn(UnstableApi::class)
    private val botaoEncerrar = CommandButton.Builder(CommandButton.ICON_STOP)
        .setCustomIconResId(R.drawable.icone_encerrar)
        .setDisplayName("Encerrar reprodução")
        .setSessionCommand(comandoEncerrar)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .build()
    private val biblioteca get() = (application as MediaFlowApp).biblioteca
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /**
     * Áudios que a fila já considerou, quando ela acompanha a biblioteca
     * ("Reproduzir tudo" ou tocar uma faixa sem busca nem filtro de origem);
     * `null` quando a fila é uma seleção ou veio de outro controle.
     */
    private var conhecidos: Set<String>? = null

    // O provedor de notificação do Media3 é API instável; a versão está fixada no build.
    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            // Fones desconectados: pausa, não continua no alto-falante.
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Arquivo removido ou sem acesso: segue para a próxima faixa, sem retomar algo pausado pelo usuário.
                biblioteca.diagnostico.registrar("música", "falha de leitura (${error.errorCodeName})")
                if (player.hasNextMediaItem()) {
                    val tocar = player.playWhenReady
                    player.removeMediaItem(player.currentMediaItemIndex)
                    player.prepare()
                    player.playWhenReady = tocar
                }
            }
        })
        val abrir = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        sessao = MediaSession.Builder(this, player).setSessionActivity(abrir).setCallback(Sessao()).build()
        // Ícone pequeno da notificação de mídia: a marca do MediaFlow, não o "play" padrão do Media3.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.icone_notificacao) },
        )
        // Downloads concluídos e exclusões chegam à fila de reprodução sem precisar tocar de novo.
        escopo.launch { biblioteca.midias.collect(::sincronizar) }
    }

    private fun sincronizar(midias: List<Midia>) {
        val player = sessao?.player ?: return
        if (player.mediaItemCount == 0) {
            conhecidos = null
            return
        }
        val fila = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        val (remover, novos) = sincronizarFila(fila, midias, conhecidos)
        // De trás para frente, para os índices continuarem valendo; a faixa atual excluída passa para a próxima.
        remover.asReversed().forEach { player.removeMediaItem(it) }
        if (novos.isEmpty()) return
        conhecidos = conhecidos.orEmpty() + novos.map { it.id }
        val itens = novos.mapNotNull { resolver(it.id) }
        if (itens.isNotEmpty()) {
            player.addMediaItems(itens)
            biblioteca.diagnostico.registrar("música", "${itens.size} ${if (itens.size == 1) "faixa nova entrou" else "faixas novas entraram"} na fila")
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = sessao

    /**
     * Tarefa removida dos recentes: continua tocando se estava tocando (como
     * um player de música); parado ou pausado, o serviço termina e libera o player.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = sessao?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        escopo.cancel()
        sessao?.run {
            player.release()
            release()
        }
        sessao = null
        super.onDestroy()
    }

    private inner class Sessao : MediaSession.Callback {
        // isTrusted é a forma do Media3 de consultar a lista de confiança do Android (MediaSessionManager).
        @OptIn(UnstableApi::class)
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            // O próprio app (tela e notificação de mídia) e controladores que o Android
            // declara confiáveis (interface do sistema, tela de bloqueio, Bluetooth).
            val permitido = controller.packageName == packageName || controller.isTrusted
            if (!permitido) return MediaSession.ConnectionResult.reject()
            if (session.isMediaNotificationController(controller) || controller.packageName == packageName) {
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(comandoEncerrar).build(),
                    )
                    .apply { if (session.isMediaNotificationController(controller)) setMediaButtonPreferences(listOf(botaoEncerrar)) }
                    .build()
            }
            return super.onConnect(session, controller)
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != AcaoEncerrar) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            // Uma parada explícita esvazia a fila, remove a notificação e permite encerrar o serviço.
            session.player.stop()
            session.player.clearMediaItems()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems.mapNotNull { resolver(it.mediaId) })

        /** Troca da fila inteira: decide se ela acompanha a biblioteca e mantém o início na faixa pedida. */
        @OptIn(UnstableApi::class)
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
            startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            conhecidos = if (controller.packageName == packageName && pedeAcompanhar(mediaItems)) {
                biblioteca.midias.value.filter { it.audio && it.estado == Estado.Disponivel }.mapTo(HashSet()) { it.id }
            } else null
            // Faixas que não resolvem (removidas, sem acesso) saem; o início continua na faixa pedida.
            val resolvidos = mediaItems.mapIndexedNotNull { i, item -> resolver(item.mediaId)?.let { i to it } }
            val inicio = if (startIndex == C.INDEX_UNSET) C.INDEX_UNSET
                else resolvidos.indexOfFirst { it.first >= startIndex }.takeIf { it >= 0 } ?: 0
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolvidos.map { it.second }, inicio, startPositionMs))
        }
    }

    private fun resolver(id: String): MediaItem? {
        val midia = biblioteca.midias.value.firstOrNull { it.id == id } ?: return null
        if (!midia.audio || !biblioteca.acessivel(midia)) return null
        return itemMusical(midia, biblioteca.uriReproducao(midia), capa = biblioteca.miniatura(midia).takeIf { it.isFile })
    }
}

/** Ação própria da sessão para encerrar a reprodução. */
private const val AcaoEncerrar = "com.mediaflow.android.ENCERRAR"

/** Pedido da tela: a fila acompanha a biblioteca (downloads novos entram no fim). */
private const val ExtraAcompanhar = "com.mediaflow.android.ACOMPANHAR"

/**
 * Faixa para a sessão: só o que a mídia informa (título e origem); nada de artista ou álbum inventados.
 * [acompanhar] viaja nos metadados do pedido, junto com a própria fila, para não haver corrida entre
 * a troca da fila e a escolha de acompanhar a biblioteca.
 */
internal fun itemMusical(midia: Midia, uri: android.net.Uri?, acompanhar: Boolean = false, capa: java.io.File? = null): MediaItem {
    val metadados = MediaMetadata.Builder()
        .setTitle(midia.titulo)
        .setDisplayTitle(midia.titulo)
        .apply { midia.origemConhecida?.let { setSubtitle(it.nome) } }
        .apply { if (midia.autor.isNotBlank()) setArtist(midia.autor) }
        // Só o endereço: a sessão abre a imagem no próprio app e a entrega pronta à notificação.
        .apply { if (capa != null) setArtworkUri(android.net.Uri.fromFile(capa)) }
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .build()
    return MediaItem.Builder().setMediaId(midia.id).apply { if (uri != null) setUri(uri) }.setMediaMetadata(metadados)
        .apply {
            if (acompanhar) setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(Bundle().apply { putBoolean(ExtraAcompanhar, true) }).build())
        }
        .build()
}

/** O pedido de troca de fila veio da biblioteca inteira. */
internal fun pedeAcompanhar(itens: List<MediaItem>) = itens.firstOrNull()?.requestMetadata?.extras?.getBoolean(ExtraAcompanhar) == true

/**
 * Sincroniza a fila de reprodução com a biblioteca:
 * - faixas cujo áudio saiu da biblioteca (excluído) saem da fila;
 * - com [conhecidos] (a fila acompanha a biblioteca), áudios concluídos que
 *   ainda não estavam lá entram no fim, na ordem em que terminaram.
 * Devolve os ids a remover e os áudios a acrescentar; quem chama aplica no player.
 */
internal fun sincronizarFila(fila: List<String>, midias: List<Midia>, conhecidos: Set<String>?): Pair<List<Int>, List<Midia>> {
    val disponiveis = midias.filter { it.estado == Estado.Disponivel }
    val existentes = disponiveis.mapTo(HashSet()) { it.id }
    val remover = fila.indices.filter { fila[it] !in existentes }
    if (conhecidos == null || fila.size == remover.size) return remover to emptyList()
    val naFila = fila.toHashSet()
    val novos = disponiveis.filter { it.audio && it.id !in conhecidos && it.id !in naFila }.sortedBy { it.concluido }
    return remover to novos
}
