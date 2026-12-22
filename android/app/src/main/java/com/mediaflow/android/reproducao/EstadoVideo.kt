package com.mediaflow.android.reproducao

import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters

internal val Velocidades = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** "1×", "1,25×": sem casas que não dizem nada. */
internal fun rotuloDaVelocidade(valor: Float): String {
    val texto = if (valor % 1f == 0f) valor.toInt().toString() else valor.toString().trimEnd('0').replace('.', ',')
    return "$texto×"
}

/** O que a tela do vídeo mostra. O player some quando a tela sai de vista; isto fica. */
@Stable
@OptIn(UnstableApi::class)
internal class EstadoVideo(private val aoMudarProporcao: () -> Unit) : Player.Listener {
    var player: ExoPlayer? = null
        private set
    var tocando by mutableStateOf(false)
        private set
    /** Vai tocar assim que puder: o botão mostra a pausa também enquanto carrega. */
    var querTocar by mutableStateOf(false)
        private set
    var esperando by mutableStateOf(false)
        private set
    var acabou by mutableStateOf(false)
        private set
    var id by mutableStateOf<String?>(null)
        private set
    var temAnterior by mutableStateOf(false)
        private set
    var temProximo by mutableStateOf(false)
        private set
    var duracao by mutableLongStateOf(0L)
        private set
    var posicao by mutableLongStateOf(0L)
        private set
    /** Largura dividida pela altura; zero até o arquivo dizer. */
    var proporcao by mutableFloatStateOf(0f)
        private set
    var quadroPronto by mutableStateOf(false)
        private set
    var erro by mutableStateOf(false)
        private set
    var velocidade by mutableFloatStateOf(1f)
        private set
    /** Dedo segurando o vídeo: o dobro da velocidade, só enquanto ele está lá. */
    var acelerado by mutableStateOf(false)
        private set
    /** Idiomas das legendas deste vídeo e o que está ligado; nulo é sem legenda. */
    var idiomas by mutableStateOf<List<String>>(emptyList())
        private set
    var legenda by mutableStateOf<String?>(null)
        private set
    var falas by mutableStateOf<List<String>>(emptyList())
        private set
    private var tocavaAntesDoArraste = false

    fun ligar(novo: ExoPlayer) {
        player = novo
        novo.addListener(this)
        novo.setPlaybackSpeed(velocidade)
        aplicarLegenda()
        ler()
    }

    /** A escolha vale para os próximos vídeos que tiverem o mesmo idioma. */
    fun escolherLegenda(idioma: String?) {
        legenda = idioma
        aplicarLegenda()
    }

    private fun aplicarLegenda() {
        val p = player ?: return
        val idioma = legenda
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, idioma == null).setPreferredTextLanguage(idioma).build()
        if (idioma == null) falas = emptyList()
    }

    override fun onCues(cueGroup: CueGroup) { falas = cueGroup.cues.mapNotNull { it.text?.toString()?.trim()?.ifEmpty { null } } }

    fun desligar() {
        ler()
        player?.removeListener(this)
        player = null
        tocando = false
        quadroPronto = false
        acelerado = false
    }

    fun ler() {
        val p = player ?: return
        posicao = p.currentPosition.coerceAtLeast(0)
        duracao = p.duration.coerceAtLeast(0)
        tocando = p.isPlaying
        querTocar = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        esperando = p.playbackState == Player.STATE_BUFFERING
        acabou = p.playbackState == Player.STATE_ENDED
        id = p.currentMediaItem?.mediaId
        idiomas = p.currentMediaItem?.localConfiguration?.subtitleConfigurations?.mapNotNull { it.language }.orEmpty()
        temAnterior = p.hasPreviousMediaItem()
        temProximo = p.hasNextMediaItem()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) { quadroPronto = false; erro = false }
        ler()
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
            proporcao = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            aoMudarProporcao()
        }
    }

    override fun onRenderedFirstFrame() { quadroPronto = true }
    override fun onPlayerError(error: PlaybackException) { erro = true }

    fun alternar() {
        val p = player ?: return
        when {
            erro -> { erro = false; p.prepare(); p.play() }
            p.playbackState == Player.STATE_ENDED -> { p.seekTo(0); p.play() }
            p.playWhenReady -> p.pause()
            else -> p.play()
        }
    }

    fun proximo() { player?.seekToNextMediaItem(); player?.play() }

    /** Como no player de música: já andou um pouco, volta ao começo; senão, vai ao anterior. */
    fun anterior() {
        val p = player ?: return
        if (p.currentPosition > 4_000 || !p.hasPreviousMediaItem()) p.seekTo(0) else p.seekToPreviousMediaItem()
        p.play()
    }

    fun pular(ms: Long) {
        val p = player ?: return
        val fim = p.duration.takeIf { it > 0 } ?: return
        p.setSeekParameters(SeekParameters.EXACT)
        p.seekTo((p.currentPosition + ms).coerceIn(0, fim))
        ler()
    }

    /** O vídeo acompanha o dedo: o player entra no modo de busca rápida e mostra cada ponto. */
    fun comecarArraste() {
        val p = player ?: return
        tocavaAntesDoArraste = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        p.pause()
        p.isScrubbingModeEnabled = true
    }

    fun arrastar(ms: Long) {
        val p = player ?: return
        posicao = ms.coerceIn(0, duracao)
        p.seekTo(posicao)
    }

    fun terminarArraste() {
        val p = player ?: return
        p.isScrubbingModeEnabled = false
        p.setSeekParameters(SeekParameters.EXACT)
        p.seekTo(posicao)
        if (tocavaAntesDoArraste) p.play()
    }

    fun escolherVelocidade(valor: Float) {
        velocidade = valor
        player?.setPlaybackSpeed(valor)
    }

    fun acelerar(sim: Boolean) {
        val p = player ?: return
        if (sim == acelerado || (sim && !p.isPlaying)) return
        acelerado = sim
        p.setPlaybackSpeed(if (sim) maxOf(2f, velocidade) else velocidade)
    }
}
