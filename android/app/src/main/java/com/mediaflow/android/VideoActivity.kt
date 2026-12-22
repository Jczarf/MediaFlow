package com.mediaflow.android

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.MediaSession
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.contaComoOuvida
import com.mediaflow.android.reproducao.AparelhoDoVideo
import com.mediaflow.android.reproducao.EstadoVideo
import com.mediaflow.android.reproducao.VideoTela
import com.mediaflow.android.ui.Escuro
import com.mediaflow.android.ui.Formas
import com.mediaflow.android.ui.LocalTemaEscuro
import com.mediaflow.android.ui.Tipografia
import com.mediaflow.android.ui.abrirMidiaExterna
import com.mediaflow.android.ui.comTamanhoPadrao
import com.mediaflow.android.ui.compartilharMidias

/** O decodificador de vídeo simulado do emulador entrega quadros verdes; nele, vale o de software. */
@OptIn(UnstableApi::class)
private val Decodificadores = MediaCodecSelector { tipo, seguro, tunel ->
    val todos = MediaCodecSelector.DEFAULT.getDecoderInfos(tipo, seguro, tunel)
    if (Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish") todos.sortedBy { it.hardwareAccelerated } else todos
}

/**
 * Player de vídeo. É uma atividade à parte porque a janela flutuante leva a
 * atividade inteira, e porque só aqui a tela gira. Toca apenas arquivos da
 * biblioteca: quem chama passa os ids, nunca endereços.
 */
@OptIn(UnstableApi::class)
class VideoActivity : ComponentActivity(), AparelhoDoVideo {
    private val biblioteca get() = (application as MediaFlowApp).biblioteca
    private lateinit var estado: EstadoVideo
    private val preferencias by lazy { getSharedPreferences("mediaflow", Context.MODE_PRIVATE) }
    private var player: ExoPlayer? = null
    private var sessao: MediaSession? = null
    private var superficie: SurfaceView? = null
    private var fila = emptyList<String>()
    private var emSequencia = false
    /** O vídeo e o ponto em que a tela saiu de vista; a volta recomeça dali, em pausa. */
    private var atual: String? = null
    private var ponto = 0L
    private var tocarAoAbrir = true
    private var contado = false
    /** Quanto deste vídeo já passou de fato: retomar do meio não conta como ter visto. */
    private var visto = 0L
    private var emJanela by mutableStateOf(false)
    private var retomado by mutableStateOf<Long?>(null)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.comTamanhoPadrao())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Uma janela flutuante de antes não continua tocando ao lado deste vídeo.
        aberta?.get()?.takeIf { it !== this }?.let { it.soltarPlayer(); it.finish() }
        aberta = WeakReference(this)
        val barras = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(barras, barras)
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        fila = intent.getStringArrayListExtra(Fila).orEmpty()
        emSequencia = intent.getBooleanExtra(Sequencia, false)
        atual = savedInstanceState?.getString(Id) ?: intent.getStringExtra(Id)
        if (savedInstanceState != null) {
            ponto = savedInstanceState.getLong(PontoSalvo)
            tocarAoAbrir = false
        } else atual?.let(::retomar)
        if (atual == null) { finish(); return }
        estado = EstadoVideo { atualizarJanela() }
        preferencias.getString("legenda", null)?.let(estado::escolherLegenda)
        setContent {
            MaterialTheme(Escuro, shapes = Formas, typography = Tipografia) { CompositionLocalProvider(LocalTemaEscuro provides true) {
                VideoTela(
                    estado, midia(estado.id ?: atual), this, emJanela, retomado,
                    aoRecomecar = { retomado = null; player?.seekTo(0); player?.play() }, aoEsquecerRetomada = { retomado = null },
                    aoLigarSuperficie = { superficie = it; player?.setVideoSurfaceView(it) },
                    aoSoltarSuperficie = { player?.clearVideoSurfaceView(it); if (superficie === it) superficie = null },
                    aoLegenda = { idioma -> estado.escolherLegenda(idioma); preferencias.edit { putString("legenda", idioma) } },
                    aoFechar = ::fechar,
                    aoAbrirFora = { midia(estado.id)?.let { player?.pause(); abrirMidiaExterna(this, biblioteca, it, ::avisar) } },
                    aoCompartilhar = { midia(estado.id)?.let { player?.pause(); compartilharMidias(this, biblioteca, listOf(it), ::avisar) } },
                )
            } }
        }
        lifecycleScope.launch {
            // Um desligamento no meio do filme perde no máximo estes segundos.
            var voltas = 0
            while (true) {
                delay(2_000)
                val p = player?.takeIf { it.isPlaying } ?: continue
                if (++voltas % 3 == 0) lembrar()
                visto += 2_000
                if (!contado && contaComoOuvida(visto, p.duration)) { contado = true; atual?.let(biblioteca.gostos::tocou) }
            }
        }
    }

    private fun midia(id: String?): Midia? = id?.let { biblioteca.midias.value.firstOrNull { m -> m.id == it } }
    private fun avisar(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_LONG).show()

    private fun retomar(id: String) {
        val lembrado = biblioteca.posicoes.de(id)
        // Dois segundos antes: dá tempo de reconhecer a cena.
        ponto = lembrado?.let { (it.ms - 2_000).coerceAtLeast(0) } ?: 0
        retomado = lembrado?.ms
    }

    override fun onStart() {
        super.onStart()
        if (player != null || isFinishing) return
        val itens = fila.ifEmpty { listOfNotNull(atual) }.mapNotNull { id ->
            midia(id)?.takeIf { !it.audio && biblioteca.acessivel(it) }?.let { m ->
                MediaItem.Builder().setMediaId(m.id).setUri(biblioteca.uriReproducao(m)).setSubtitleConfigurations(biblioteca.legendas.de(m.id).map { l ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(l.arquivo)).setMimeType(MimeTypes.TEXT_VTT).setLanguage(l.idioma).setId(l.idioma).build()
                }).setMediaMetadata(
                    MediaMetadata.Builder().setTitle(m.titulo).apply { if (m.autor.isNotBlank()) setArtist(m.autor) }.build(),
                ).build()
            }
        }
        val inicio = itens.indexOfFirst { it.mediaId == atual }
        if (inicio < 0) { avisar("O arquivo não está acessível agora."); finish(); return }
        val novo = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true).setMediaCodecSelector(Decodificadores))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = novo
        novo.addListener(ouvinte)
        // Numa coleção, um vídeo puxa o outro; avulso, para no fim.
        novo.pauseAtEndOfMediaItems = !emSequencia
        superficie?.let(novo::setVideoSurfaceView)
        novo.setMediaItems(itens, inicio, ponto)
        estado.ligar(novo)
        novo.prepare()
        novo.playWhenReady = tocarAoAbrir
        sessao = MediaSession.Builder(this, novo).setId("video-${System.identityHashCode(this)}").setCallback(object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
                if (controller.packageName == packageName || controller.isTrusted) super.onConnect(session, controller) else MediaSession.ConnectionResult.reject()
        }).build()
    }

    private val ouvinte = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            if (id == atual) return
            atual = id
            contado = false
            visto = 0
            retomar(id)
            // Voltar a um vídeo visto pela metade também continua de onde parou.
            if (ponto > 0) player?.seekTo(ponto)
        }

        override fun onPositionDiscontinuity(antes: Player.PositionInfo, depois: Player.PositionInfo, motivo: Int) {
            val anterior = antes.mediaItem?.mediaId ?: return
            if (anterior != depois.mediaItem?.mediaId) {
                val total = biblioteca.posicoes.de(anterior)?.duracao ?: estado.duracao
                biblioteca.posicoes.guardar(anterior, antes.positionMs, total)
            }
        }

        override fun onIsPlayingChanged(tocando: Boolean) {
            if (tocando) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                lembrar()
            }
            atualizarJanela()
        }

        override fun onPlayerError(erro: PlaybackException) = biblioteca.diagnostico.registrar("vídeo", "falha de leitura (${erro.errorCodeName})")
    }

    private fun lembrar() {
        val p = player ?: return
        val id = p.currentMediaItem?.mediaId ?: return
        biblioteca.posicoes.guardar(id, if (p.playbackState == Player.STATE_ENDED) p.duration else p.currentPosition, p.duration)
    }

    /** Decodificador e sessão são do vídeo à vista: saem com ele, sem esperar a tela ser destruída. */
    private fun soltarPlayer() {
        val p = player ?: return
        lembrar()
        // Visto até o fim, a volta não começa no último quadro.
        ponto = if (p.playbackState == Player.STATE_ENDED) 0 else p.currentPosition
        // A tela pode apagar com o vídeo tocando: na volta ele espera, para nada se perder.
        tocarAoAbrir = false
        estado.desligar()
        sessao?.release()
        p.removeListener(ouvinte)
        p.release()
        sessao = null
        player = null
    }

    override fun onStop() {
        soltarPlayer()
        super.onStop()
        // A janela flutuante foi dispensada.
        if (emJanela && !isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        if (aberta?.get() === this) aberta = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(Id, atual)
        outState.putLong(PontoSalvo, player?.currentPosition ?: ponto)
    }

    private fun fechar() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, R.anim.video_sai)
    }

    internal fun tocandoAgora(): String? = estado.id?.takeIf { estado.tocando }
    internal fun comErro(): Boolean = estado.erro

    // --- Aparelho ---

    override var brilho: Float
        get() = window.attributes.screenBrightness.takeIf { it >= 0 }
            ?: runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(.5f)
        set(valor) { window.attributes = window.attributes.apply { screenBrightness = valor } }

    private val som by lazy { getSystemService(AudioManager::class.java) }
    override var volume: Float
        get() = som.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / som.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        set(valor) {
            // Sob "Não perturbe" alguns aparelhos recusam a mudança.
            runCatching { som.setStreamVolume(AudioManager.STREAM_MUSIC, (valor * som.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0) }
        }

    @SuppressLint("SourceLockedOrientationActivity")
    override fun girar() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    override fun mostrarBarras(sim: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (sim) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // --- Janela flutuante ---

    private val temJanela by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    override val abrirJanela: (() -> Unit)? get() = if (temJanela) ::entrarNaJanela else null

    private fun medidasDaJanela(): PictureInPictureParams {
        val proporcao = estado.proporcao.takeIf { it > 0 } ?: (16f / 9)
        return PictureInPictureParams.Builder()
            // O Android recusa janelas mais estreitas ou mais largas que isto.
            .setAspectRatio(Rational((proporcao.coerceIn(.42f, 2.38f) * 1_000).roundToInt(), 1_000))
            .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(player?.isPlaying == true).setSeamlessResizeEnabled(true) }
            .build()
    }

    private fun entrarNaJanela() {
        // Recusada nas configurações do aparelho, ela lança em vez de responder.
        val entrou = runCatching { enterPictureInPictureMode(medidasDaJanela()) }.getOrDefault(false)
        if (!entrou) avisar("O Android não abriu a janela flutuante. Confira a permissão dela nas configurações do aparelho.")
    }

    private fun atualizarJanela() {
        if (temJanela && !isFinishing) runCatching { setPictureInPictureParams(medidasDaJanela()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // A partir do Android 12 o próprio sistema faz a passagem (setAutoEnterEnabled).
        if (Build.VERSION.SDK_INT < 31 && temJanela && player?.isPlaying == true) runCatching { enterPictureInPictureMode(medidasDaJanela()) }
    }

    override fun onPictureInPictureModeChanged(ligada: Boolean, configuracao: Configuration) {
        super.onPictureInPictureModeChanged(ligada, configuracao)
        // Dispensada, a tela já está parando: onStop encerra. De volta à tela cheia, segue normal.
        if (ligada || lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) emJanela = ligada
    }

    // --- Teclado e controle ---

    /** A pessoa anda pelos botões com Tab ou setas: espaço passa a valer para o botão em foco. */
    private var andandoPelosBotoes = false

    /** Antes disso, o foco está no Voltar só por ser o primeiro, e o espaço fecharia o vídeo em vez de pausar. */
    @SuppressLint("RestrictedApi") // O lint confunde o método público da Activity com o do androidx.core.
    override fun dispatchKeyEvent(evento: KeyEvent): Boolean {
        if (evento.keyCode == KeyEvent.KEYCODE_TAB || evento.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) andandoPelosBotoes = true
        if (!andandoPelosBotoes && evento.keyCode in Atalhos) {
            if (evento.action == KeyEvent.ACTION_DOWN) atalho(evento.keyCode)
            return true
        }
        return super.dispatchKeyEvent(evento)
    }

    override fun dispatchTouchEvent(evento: android.view.MotionEvent): Boolean {
        andandoPelosBotoes = false
        return super.dispatchTouchEvent(evento)
    }

    override fun onKeyDown(codigo: Int, evento: KeyEvent): Boolean = atalho(codigo) || super.onKeyDown(codigo, evento)

    private fun atalho(codigo: Int): Boolean {
        when (codigo) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K -> estado.alternar()
            KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_MEDIA_REWIND -> estado.pular(-10_000)
            KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> estado.pular(10_000)
            else -> return false
        }
        return true
    }

    companion object {
        private const val Id = "id"
        private const val Fila = "fila"
        private const val Sequencia = "sequencia"
        private const val PontoSalvo = "ponto"
        private val Atalhos = setOf(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_L)
        private var aberta: WeakReference<VideoActivity>? = null

        /** [fila]: os vídeos à volta, na ordem da tela; em [sequencia], um puxa o outro. */
        internal fun abrir(contexto: Context, biblioteca: Biblioteca, midia: Midia, fila: List<Midia>, sequencia: Boolean, avisar: (String) -> Unit) {
            if (!biblioteca.acessivel(midia)) {
                avisar(biblioteca.indisponibilidade.value[midia.id] ?: "O arquivo não está acessível agora.")
                return
            }
            val videos = fila.filter { !it.audio }.ifEmpty { listOf(midia) }
            // Uma lista enorme não cabe no pedido do Android; ficam os vizinhos.
            val i = videos.indexOfFirst { it.id == midia.id }.coerceAtLeast(0)
            val perto = videos.subList((i - 100).coerceAtLeast(0), (i + 101).coerceAtMost(videos.size))
            contexto.startActivity(Intent(contexto, VideoActivity::class.java).putExtra(Id, midia.id)
                .putStringArrayListExtra(Fila, perto.mapTo(ArrayList()) { it.id }).putExtra(Sequencia, sequencia))
            @Suppress("DEPRECATION")
            (contexto as? android.app.Activity)?.overridePendingTransition(R.anim.video_entra, 0)
        }
    }
}
