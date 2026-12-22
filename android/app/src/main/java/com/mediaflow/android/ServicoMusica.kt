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
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.core.content.FileProvider
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.SystemClock
import androidx.media3.exoplayer.source.ShuffleOrder
import com.mediaflow.android.reproducao.Catalogo
import com.mediaflow.android.reproducao.FilaGuardada
import com.mediaflow.android.reproducao.GuardaDaFila
import com.mediaflow.android.reproducao.Volumes
import com.mediaflow.android.reproducao.PastaDeMusica
import com.mediaflow.android.reproducao.desembaralhar
import com.mediaflow.android.reproducao.ehDoCarro
import com.mediaflow.android.reproducao.embaralhar
import com.mediaflow.android.reproducao.ganhoPara
import com.mediaflow.android.reproducao.medirVolume
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.contaComoOuvida

/**
 * Reprodução de áudios da biblioteca, com sessão de mídia do Android (controles
 * na notificação, na tela de bloqueio e em fones Bluetooth) e as listas de
 * músicas para o Android Auto ([Catalogo]). Separado do serviço de downloads:
 * cada um tem sua fila e seu ciclo de vida.
 *
 * O player só toca mídias da biblioteca: um comando de outro processo traz o
 * identificador da mídia, e [Sessao.onAddMediaItems] resolve o endereço aqui
 * dentro, só para áudios concluídos e acessíveis. Endereços enviados de fora
 * são ignorados.
 */
class ServicoMusica : MediaLibraryService() {
    private var sessao: MediaLibrarySession? = null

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
    private val comandoFavoritar = SessionCommand(AcaoFavoritar, Bundle.EMPTY)

    /** O coração acompanha a faixa: na notificação, na tela de bloqueio e no carro. */
    @OptIn(UnstableApi::class)
    private fun botoes(): List<CommandButton> {
        val id = sessao?.player?.currentMediaItem?.mediaId ?: return listOf(botaoEncerrar)
        val favorita = biblioteca.gostos.todos.value[id]?.favorita == true
        return listOf(
            CommandButton.Builder(if (favorita) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (favorita) "Tirar das favoritas" else "Marcar como favorita").setSessionCommand(comandoFavoritar)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW).build(),
            botaoEncerrar,
        )
    }

    @OptIn(UnstableApi::class)
    private fun mostrarBotoes() {
        val s = sessao ?: return
        s.mediaNotificationControllerInfo?.let { s.setMediaButtonPreferences(it, botoes()) }
    }

    private val biblioteca get() = (application as MediaFlowApp).biblioteca
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /**
     * Áudios que a fila já considerou, quando ela acompanha a biblioteca
     * ("Reproduzir tudo" ou tocar uma faixa sem busca nem filtro de origem);
     * `null` quando a fila é uma seleção ou veio de outro controle.
     */
    private var conhecidos: Set<String>? = null
    /** A ordem de antes do sorteio, enquanto o aleatório está ligado. */
    private var ordemOriginal: List<String>? = null
    private val guarda by lazy { GuardaDaFila(File(filesDir, "fila-musica.json")) }
    private val volumes by lazy { Volumes(File(filesDir, "volumes.json")) }
    private val gravacoes = Channel<FilaGuardada?>(Channel.CONFLATED)
    private var ajusteDeVolume: Job? = null
    private var sono: Job? = null
    /** Volume que deixa a faixa igual às outras e, por cima, o que o timer vai baixando. */
    private var ganho = 1f
    private var descida = 1f
    /** Até quando o timer vai e a sessão de som que o equalizador do aparelho ajusta. */
    private var sonoAte = 0L
    private var sessaoDeSom = 0
    /** Não abriram para medir: não vale tentar a cada execução. */
    private val semMedida = HashSet<String>()
    private val comandoSono = SessionCommand(AcaoSono, Bundle.EMPTY)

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
                // A saída de som falhou, não o arquivo: tirar as faixas esvaziaria a fila sem motivo.
                if (falhaDoSom(error.errorCode)) return
                if (player.hasNextMediaItem()) {
                    val tocar = player.playWhenReady
                    player.removeMediaItem(player.currentMediaItemIndex)
                    player.prepare()
                    player.playWhenReady = tocar
                }
            }
        })
        val abrir = PendingIntent.getActivity(
            this, 1, abrirApp(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // O sorteio é feito aqui, na própria fila: ela mostra o que vai tocar, e "Tocar a seguir" toca a seguir.
        player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(0))
        sessaoDeSom = getSystemService(AudioManager::class.java).generateAudioSessionId().coerceAtLeast(0)
        if (sessaoDeSom > 0) player.audioSessionId = sessaoDeSom
        avisarEqualizador(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
        restaurar(player)
        player.addListener(acompanhante)
        sessao = MediaLibrarySession.Builder(this, player, Sessao()).setSessionActivity(abrir).build()
        publicarExtras()
        escopo.launch(Dispatchers.IO) { for (fila in gravacoes) guarda.guardar(fila) }
        escopo.launch {
            var voltas = 0
            while (true) { delay(PassoDaConta); if (player.isPlaying) { contar(player); if (++voltas % 5 == 0) guardar() } }
        }
        escopo.launch { biblioteca.volumeParelho.collect { ajustarVolume() } }
        escopo.launch { biblioteca.gostos.todos.collect { mostrarBotoes() } }
        // Quem está com uma lista aberta no carro a vê mudar quando a biblioteca muda.
        escopo.launch {
            combine(biblioteca.midias.map { l -> l.filter { it.audio && it.estado == Estado.Disponivel } }.distinctUntilChanged(), biblioteca.gostos.todos, biblioteca.organizacao) { _, _, _ -> }
                .drop(1).collect { listOf(Catalogo.Raiz, Catalogo.Musicas, Catalogo.Listas, Catalogo.Artistas, Catalogo.Colecoes).forEach { sessao?.notifyChildrenChanged(it, Int.MAX_VALUE, null) } }
        }
        // Se o processo morreu tocando, o widget ainda mostra a pausa.
        avisarWidget()
        (application as MediaFlowApp).redesenharWidget = ::avisarWidget
        (application as MediaFlowApp).receberFila = { sessao?.player?.let { restaurar(it); it.prepare() } }
        // Ícone pequeno da notificação de mídia: a marca do MediaFlow, não o "play" padrão do Media3.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.icone_notificacao) },
        )
        // Downloads concluídos e exclusões chegam à fila de reprodução sem precisar tocar de novo.
        // Só elas: o progresso das transferências muda a lista várias vezes por segundo.
        escopo.launch { biblioteca.midias.map { lista -> lista.filter { it.estado == Estado.Disponivel } }.distinctUntilChanged().collect(::sincronizar) }
    }

    // --- A música continua de onde parou ---

    /** A fila volta em pausa e sem preparar nada: nenhuma notificação aparece só por abrir o app. */
    private fun restaurar(player: Player) {
        val app = application as MediaFlowApp
        val fila = app.filaPedida ?: guarda.ler() ?: return
        app.filaPedida = null
        val itens = resolver(fila.ids)
        val valida = fila.semAusentes { it in itens } ?: return
        player.setMediaItems(valida.ids.map { itens.getValue(it) }, valida.indice, valida.ms)
        player.shuffleModeEnabled = valida.aleatorio
        player.repeatMode = valida.repeticao
        player.setPlaybackSpeed(valida.velocidade)
        conhecidos = if (valida.acompanha) audiosProntos() else null
        ordemOriginal = if (valida.aleatorio) valida.original.ifEmpty { valida.ids } else null
    }

    private fun audiosProntos() = biblioteca.midias.value.filter { it.audio && it.estado == Estado.Disponivel }.mapTo(HashSet()) { it.id }

    private fun filaAtual(): FilaGuardada? {
        val player = sessao?.player ?: return null
        if (player.mediaItemCount == 0) return null
        return FilaGuardada(
            List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }, player.currentMediaItemIndex, player.currentPosition.coerceAtLeast(0),
            conhecidos != null, player.shuffleModeEnabled, player.repeatMode, player.playbackParameters.speed, ordemOriginal.orEmpty(),
        )
    }

    private fun guardar() {
        gravacoes.trySend(filaAtual())
        val player = sessao?.player ?: return
        // Um programa ou mixagem de horas lembra o próprio ponto, como um vídeo; uma música, não.
        val id = player.currentMediaItem?.mediaId ?: return
        if (player.duration >= AudioLongoMs) biblioteca.posicoes.guardar(id, player.currentPosition, player.duration)
    }

    /** Quanto da faixa atual já tocou de fato: começar do meio ou pular adiante não é ouvir. */
    private var ouvido = 0L
    private var contada = false

    private fun contar(player: Player) {
        ouvido += PassoDaConta
        if (contada || !contaComoOuvida(ouvido, player.duration)) return
        contada = true
        player.currentMediaItem?.mediaId?.let(biblioteca.gostos::tocou)
    }

    private val acompanhante = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, motivo: Int) {
            contada = false
            ouvido = 0
            // Fila esvaziada por qualquer caminho: o timer não fica esperando para parar a próxima música.
            if (item == null && sonoAte != 0L) depois { programarSono(0) }
        }

        override fun onShuffleModeEnabledChanged(ligado: Boolean) = depois(::acertarOrdem)

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) guardar()
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) ajustarVolume()
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) mostrarBotoes()
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) avisarWidget()
        }

        override fun onPlayWhenReadyChanged(tocar: Boolean, motivo: Int) {
            // "No fim desta faixa" aconteceu.
            if (!tocar && motivo == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) programarSono(0)
        }
    }

    // --- Ordem aleatória ---

    private fun idsDaFila() = sessao?.player?.let { p -> List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId } }.orEmpty()

    /** Mudar a fila no meio de um aviso do player deixaria a sessão com a fila nova e a posição velha: espera ele terminar. */
    private fun depois(acao: () -> Unit) { escopo.launch(Dispatchers.Main) { acao() } }

    /**
     * Ligado, a faixa atual vira a primeira e as outras são sorteadas depois
     * dela; desligado, volta a ordem de antes. Uma fila pedida já com o
     * aleatório ligado chega sorteada, com [ordemOriginal] preenchida.
     */
    private fun acertarOrdem() {
        val player = sessao?.player ?: return
        val original = ordemOriginal
        val ordem = when {
            player.shuffleModeEnabled == (original != null) -> return
            original == null -> embaralhar(player.mediaItemCount, player.currentMediaItemIndex).also { ordemOriginal = idsDaFila() }
            else -> { ordemOriginal = null; desembaralhar(idsDaFila(), original, player.currentMediaItemIndex) }
        }
        if (player.mediaItemCount > 1) reordenar(player, ordem)
        guardar()
    }

    /** Troca o que está em volta da faixa atual, que não para de tocar. */
    private fun reordenar(player: Player, ordem: List<Int>) {
        val atual = player.currentMediaItemIndex
        val itens = List(player.mediaItemCount, player::getMediaItemAt)
        val lugar = ordem.indexOf(atual)
        player.removeMediaItems(atual + 1, itens.size)
        player.removeMediaItems(0, atual)
        ordem.take(lugar).takeIf { it.isNotEmpty() }?.let { antes -> player.addMediaItems(0, antes.map(itens::get)) }
        ordem.drop(lugar + 1).takeIf { it.isNotEmpty() }?.let { depois -> player.addMediaItems(depois.map(itens::get)) }
    }

    // --- Equalizador do aparelho ---

    private fun avisarEqualizador(acao: String) {
        if (sessaoDeSom <= 0) return
        sendBroadcast(Intent(acao).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessaoDeSom).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC))
    }

    private fun publicarExtras() {
        sessao?.setSessionExtras(Bundle().apply { putLong(ExtraSono, sonoAte); putInt(ExtraSessaoDeSom, sessaoDeSom) })
    }

    private var avisoDoWidget: Job? = null

    /** Uma troca de faixa dispara vários eventos seguidos; o widget só precisa do último. */
    private fun avisarWidget() {
        avisoDoWidget?.cancel()
        avisoDoWidget = escopo.launch {
            delay(120)
            val player = sessao?.player ?: return@launch
            val id = player.currentMediaItem?.mediaId
            val faixa = FaixaDoWidget(
                biblioteca.midias.value.firstOrNull { it.id == id }, player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE,
                player.hasNextMediaItem(), if (id == null) musicasProntas(biblioteca) else emptyList(),
            )
            withContext(Dispatchers.IO) { WidgetMusica.atualizar(this@ServicoMusica, faixa) }
        }
    }

    // --- Volume igual entre as faixas ---

    private fun aplicarVolume() { sessao?.player?.volume = ganho * descida }

    private fun ajustarVolume() {
        val player = sessao?.player ?: return
        ajusteDeVolume?.cancel()
        if (!biblioteca.volumeParelho.value) { ganho = 1f; aplicarVolume(); return }
        val id = player.currentMediaItem?.mediaId ?: return
        volumes.de(id)?.let { ganho = ganhoPara(it); aplicarVolume() }
        if (!player.isPlaying) return
        ajusteDeVolume = escopo.launch {
            if (volumes.de(id) == null && id !in semMedida) {
                val alvo = ganhoPara(medir(id))
                // Descoberto no meio da faixa: o volume desliza, sem degrau.
                val inicio = ganho
                repeat(20) { i -> ganho = inicio + (alvo - inicio) * (i + 1) / 20; aplicarVolume(); delay(30) }
            }
            // A próxima já entra no volume certo.
            val seguinte = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { player.getMediaItemAt(it).mediaId }
            if (seguinte != null && volumes.de(seguinte) == null && seguinte !in semMedida) medir(seguinte)
        }
    }

    private suspend fun medir(id: String): Double? {
        val midia = biblioteca.midias.value.firstOrNull { it.id == id } ?: return null
        return withContext(Dispatchers.Default) {
            medirVolume(this@ServicoMusica, biblioteca.uriReproducao(midia))?.also { volumes.guardar(id, it, audiosProntos()) }
        }.also { if (it == null) semMedida += id }
    }

    // --- Timer para dormir ---

    /** [minutos]: zero cancela; negativo para no fim da faixa. */
    @OptIn(UnstableApi::class)
    private fun programarSono(minutos: Int) {
        val player = sessao?.player as? ExoPlayer ?: return
        sono?.cancel()
        descida = 1f
        aplicarVolume()
        player.pauseAtEndOfMediaItems = minutos < 0
        sonoAte = when { minutos == 0 -> 0L; minutos < 0 -> SonoNoFimDaFaixa; else -> SystemClock.elapsedRealtime() + minutos * 60_000L }
        publicarExtras()
        if (minutos <= 0) return
        val comecoDaDescida = sonoAte - DescidaMs
        sono = escopo.launch {
            // Com a música em pausa o aparelho dorme, e a espera dorme junto: vale o relógio, conferido aos poucos.
            while (SystemClock.elapsedRealtime() < comecoDaDescida) delay((comecoDaDescida - SystemClock.elapsedRealtime()).coerceIn(1, 15_000))
            // Some aos poucos: um corte seco acorda. Passou da hora com a música parada: não há o que parar.
            if (player.isPlaying && SystemClock.elapsedRealtime() < sonoAte) {
                val passos = 100
                repeat(passos) { i -> descida = 1f - (i + 1f) / passos; aplicarVolume(); delay(DescidaMs / passos) }
                player.pause()
            }
            programarSono(0)
        }
    }

    private fun sincronizar(midias: List<Midia>) {
        val player = sessao?.player ?: return
        if (player.mediaItemCount == 0) {
            conhecidos = null
            ordemOriginal = null
            return
        }
        val fila = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        val (remover, novos) = sincronizarFila(fila, midias, conhecidos)
        // De trás para frente, para os índices continuarem valendo; a faixa atual excluída passa para a próxima.
        remover.asReversed().forEach { player.removeMediaItem(it) }
        renomear(player, midias)
        if (novos.isEmpty()) return
        conhecidos = conhecidos.orEmpty() + novos.map { it.id }
        val itens = resolver(novos.map { it.id }).let { prontos -> novos.mapNotNull { prontos[it.id] } }
        if (itens.isNotEmpty()) {
            player.addMediaItems(itens)
            biblioteca.diagnostico.registrar("música", "${itens.size} ${if (itens.size == 1) "faixa nova entrou" else "faixas novas entraram"} na fila")
        }
    }

    /** Nome e artista editados na Biblioteca chegam ao player e à notificação sem interromper a faixa. */
    private fun renomear(player: Player, midias: List<Midia>) {
        val porId = midias.associateBy { it.id }
        val mudaram = (0 until player.mediaItemCount).filter { i ->
            val item = player.getMediaItemAt(i)
            porId[item.mediaId]?.let { it.titulo != item.mediaMetadata.title?.toString() || it.autor != item.mediaMetadata.artist?.toString().orEmpty() } == true
        }
        if (mudaram.isEmpty()) return
        val prontos = resolver(mudaram.map { player.getMediaItemAt(it).mediaId })
        mudaram.forEach { i -> prontos[player.getMediaItemAt(i).mediaId]?.let { player.replaceMediaItem(i, it) } }
        avisarWidget()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = sessao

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
        // A última posição, sem esperar a gravação de fundo, que sai junto com o serviço.
        guarda.guardar(filaAtual())
        (application as MediaFlowApp).redesenharWidget = null
        (application as MediaFlowApp).receberFila = null
        avisarEqualizador(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        escopo.cancel()
        sessao?.run {
            player.release()
            release()
        }
        sessao = null
        super.onDestroy()
    }

    // --- Listas para o carro ---

    private fun catalogo() = Catalogo(biblioteca.midias.value.filter(biblioteca::acessivel), biblioteca.gostos.todos.value, biblioteca.organizacao.value)

    /** Só esta capa, só para quem pediu, só para ler. */
    private fun capaPara(pacote: String, midia: Midia): android.net.Uri? {
        val arquivo = biblioteca.miniatura(midia).takeIf { it.isFile } ?: return null
        val uri = FileProvider.getUriForFile(this, "$packageName.arquivos", arquivo)
        if (pacote != packageName) runCatching { grantUriPermission(pacote, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        return uri
    }

    @OptIn(UnstableApi::class)
    private fun itemDaPasta(pasta: PastaDeMusica, pacote: String): MediaItem = MediaItem.Builder().setMediaId(pasta.id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(pasta.nome).setIsBrowsable(true).setIsPlayable(false).setMediaType(pasta.tipo)
            .apply { if (pasta.quantas > 0 && pasta.tipo in listOf(MediaMetadata.MEDIA_TYPE_PLAYLIST, MediaMetadata.MEDIA_TYPE_ARTIST)) setSubtitle(if (pasta.quantas == 1) "1 música" else "${pasta.quantas} músicas") }
            .setArtworkUri(pasta.capa?.let { capaPara(pacote, it) })
            .apply { if (pasta.emGrade) setExtras(Bundle().apply { putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM) }) }
            .build(),
    ).build()

    private fun itemNaLista(lista: String, midia: Midia, pacote: String): MediaItem = itemMusical(midia, null).let { base ->
        base.buildUpon().setMediaId(Catalogo.idNaLista(lista, midia.id))
            .setMediaMetadata(base.mediaMetadata.buildUpon().setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setArtworkUri(capaPara(pacote, midia)).build()).build()
    }

    private fun filhos(id: String, pacote: String): List<MediaItem>? {
        val c = catalogo()
        return c.pastas(id)?.map { itemDaPasta(it, pacote) } ?: c.musicas(id)?.map { itemNaLista(id, it, pacote) }
    }

    /** Fora da linha principal: uma biblioteca grande confere centenas de capas no disco. */
    private fun <T : Any> noFundo(acao: () -> LibraryResult<T>): ListenableFuture<LibraryResult<T>> = Futures.submit(java.util.concurrent.Callable { acao() }, Dispatchers.IO.asExecutor())

    private fun pagina(itens: List<MediaItem>, pagina: Int, tamanho: Int): ImmutableList<MediaItem> =
        ImmutableList.copyOf(itens.drop((pagina.toLong() * tamanho).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).take(tamanho))

    private inner class Sessao : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(itemDaPasta(Catalogo(emptyList(), emptyMap(), biblioteca.organizacao.value).raiz, browser.packageName), params))

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = noFundo {
            filhos(parentId, browser.packageName)?.let { LibraryResult.ofItemList(pagina(it, page, pageSize), params) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> = noFundo {
            val c = catalogo()
            val item = c.pasta(mediaId)?.let { itemDaPasta(it, browser.packageName) } ?: c.musicas.firstOrNull { it.id == Catalogo.idDaMidia(mediaId) }
                ?.let { itemNaLista(Catalogo.lista(mediaId) ?: Catalogo.Musicas, it, browser.packageName) }
            item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
            session.notifySearchResultChanged(browser, query, catalogo().buscar(query).size, params)
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = noFundo {
            LibraryResult.ofItemList(pagina(catalogo().buscar(query).map { itemNaLista(Catalogo.Musicas, it, browser.packageName) }, page, pageSize), params)
        }

        // isTrusted é a forma do Media3 de consultar a lista de confiança do Android (MediaSessionManager).
        @OptIn(UnstableApi::class)
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            // O próprio app (tela e notificação de mídia), controladores que o Android declara confiáveis
            // (interface do sistema, tela de bloqueio, Bluetooth) e o Android Auto, conferido pela assinatura.
            val permitido = controller.packageName == packageName || controller.isTrusted || ehDoCarro(this@ServicoMusica, controller.packageName)
            if (!permitido) return MediaSession.ConnectionResult.reject()
            if (session.isMediaNotificationController(controller) || controller.packageName == packageName) {
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(
                        MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(comandoEncerrar).add(comandoSono).add(comandoFavoritar).build(),
                    )
                    .apply { if (session.isMediaNotificationController(controller)) setMediaButtonPreferences(botoes()) }
                    .build()
            }
            // O carro mostra os mesmos botões da notificação, e o toque chega por aqui.
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(comandoEncerrar).add(comandoFavoritar).build()).build()
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == AcaoSono) {
                programarSono(args.getInt(ExtraMinutos))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == AcaoFavoritar) {
                session.player.currentMediaItem?.mediaId?.let { id -> biblioteca.gostos.favoritar(listOf(id), biblioteca.gostos.todos.value[id]?.favorita != true) }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction != AcaoEncerrar) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            // Uma parada explícita esvazia a fila, remove a notificação e permite encerrar o serviço.
            programarSono(0)
            session.player.stop()
            session.player.clearMediaItems()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> {
            val ids = mediaItems.map { Catalogo.idDaMidia(it.mediaId) }
            return resolver(ids).let { prontos -> Futures.immediateFuture(ids.mapNotNull(prontos::get)) }
        }

        /** O carro pede uma faixa de dentro de uma lista, e a voz, um nome: nos dois casos a fila é a lista inteira. */
        private fun pedidoDoCarro(itens: List<MediaItem>): Triple<List<String>, Int, Boolean>? {
            val unico = itens.singleOrNull() ?: return null
            unico.requestMetadata.searchQuery?.let { nome -> return Triple(catalogo().porVoz(nome).map { it.id }, 0, nome.isBlank()) }
            val lista = Catalogo.lista(unico.mediaId) ?: return null
            val id = Catalogo.idDaMidia(unico.mediaId)
            val ids = catalogo().musicas(lista)?.map { it.id }?.takeIf { id in it } ?: listOf(id)
            return Triple(ids, ids.indexOf(id), lista == Catalogo.Musicas)
        }

        /** Troca da fila inteira: decide se ela acompanha a biblioteca e mantém o início na faixa pedida. */
        @OptIn(UnstableApi::class)
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
            startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val doCarro = pedidoDoCarro(mediaItems)
            if (doCarro != null && doCarro.first.isEmpty()) return Futures.immediateFailedFuture(UnsupportedOperationException("Nada com esse nome"))
            val ids = doCarro?.first ?: mediaItems.map { it.mediaId }
            conhecidos = if (doCarro?.third == true || (controller.packageName == packageName && pedeAcompanhar(mediaItems))) audiosProntos() else null
            // Faixas que não resolvem (removidas, sem acesso) saem; o início continua na faixa pedida.
            val prontos = resolver(ids)
            val pedida = doCarro?.second ?: startIndex
            var resolvidos = ids.mapIndexedNotNull { i, id -> prontos[id]?.let { i to it } }
            var inicio = if (pedida == C.INDEX_UNSET) C.INDEX_UNSET
                else resolvidos.indexOfFirst { it.first >= pedida }.takeIf { it >= 0 } ?: 0
            ordemOriginal = null
            if (mediaSession.player.shuffleModeEnabled) {
                ordemOriginal = resolvidos.map { it.second.mediaId }
                if (resolvidos.size > 1) resolvidos = embaralhar(resolvidos.size, inicio.coerceAtLeast(0)).map(resolvidos::get)
                inicio = 0
            }
            // Um áudio de horas recomeça de onde parou, se ninguém pediu outro ponto.
            val lembrado = resolvidos.getOrNull(inicio)?.second?.takeIf { startPositionMs <= 0 }?.let { biblioteca.posicoes.de(it.mediaId) }?.takeIf { it.duracao >= AudioLongoMs }
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolvidos.map { it.second }, inicio, lembrado?.ms ?: startPositionMs))
        }

        /** "Tocar" no fone ou no carro com o app fechado: a fila volta e segue do ponto em que estava. */
        @OptIn(UnstableApi::class)
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val lida = guarda.ler()
            val prontos = resolver(lida?.ids.orEmpty())
            val fila = lida?.semAusentes { it in prontos } ?: return Futures.immediateFailedFuture(UnsupportedOperationException("Nada a retomar"))
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(fila.ids.map(prontos::getValue), fila.indice, fila.ms))
        }
    }

    /** Os áudios pedidos que existem e podem ser abertos, prontos para o player. */
    private fun resolver(ids: Collection<String>): Map<String, MediaItem> {
        val pedidos = ids.toHashSet()
        return biblioteca.midias.value.filter { it.id in pedidos && it.audio && biblioteca.acessivel(it) }
            .associate { m -> m.id to itemMusical(m, biblioteca.uriReproducao(m), capa = biblioteca.miniatura(m).takeIf { it.isFile }) }
    }
}

/** Falha ao abrir ou alimentar a saída de som do aparelho (códigos 5000 do Media3); o arquivo está bom. */
internal fun falhaDoSom(codigo: Int) = codigo in 5_000..5_999

/** Ação própria da sessão para encerrar a reprodução. */
private const val AcaoEncerrar = "com.mediaflow.android.ENCERRAR"
private const val AcaoFavoritar = "com.mediaflow.android.FAVORITAR"

/** Timer para dormir: o pedido leva os minutos, e a sessão diz a todos quando ele acaba. */
internal const val AcaoSono = "com.mediaflow.android.SONO"
internal const val ExtraMinutos = "minutos"
internal const val ExtraSono = "sono"
internal const val SonoNoFimDaFaixa = -1L
/** Sessão de som do player, para abrir o equalizador do aparelho nela. */
internal const val ExtraSessaoDeSom = "som"
private const val DescidaMs = 10_000L
private const val PassoDaConta = 2_000L

/** Daqui para cima é programa, aula ou mixagem: vale lembrar onde parou. */
private const val AudioLongoMs = 15 * 60_000L

/** Pedido da tela: a fila acompanha a biblioteca (downloads novos entram no fim). */
private const val ExtraAcompanhar = "com.mediaflow.android.ACOMPANHAR"

/**
 * Faixa para a sessão: só o que a mídia informa (título e origem); nada de artista ou álbum inventados.
 * [acompanhar] viaja nos metadados do pedido, junto com a própria fila, para não haver corrida entre
 * a troca da fila e a escolha de acompanhar a biblioteca.
 */
@OptIn(UnstableApi::class)
internal fun itemMusical(midia: Midia, uri: android.net.Uri?, acompanhar: Boolean = false, capa: java.io.File? = null): MediaItem {
    val metadados = MediaMetadata.Builder()
        .setTitle(midia.titulo)
        .setDisplayTitle(midia.titulo)
        .apply { midia.origemConhecida?.let { setSubtitle(it.nome) } }
        .apply { if (midia.autor.isNotBlank()) setArtist(midia.autor) }
        // Só o endereço: a sessão abre a imagem no próprio app e a entrega pronta à notificação.
        .apply { if (capa != null) setArtworkUri(android.net.Uri.fromFile(capa)) }
        // Antes de abrir o arquivo, é daqui que a tela sabe o tamanho da faixa.
        .apply { if (midia.duracao > 0) setDurationMs(midia.duracao * 1_000) }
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
