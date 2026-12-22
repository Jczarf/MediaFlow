package com.mediaflow.android

import android.content.ComponentName
import android.content.Intent
import android.media.browse.MediaBrowser
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.reproducao.ehDoCarro
import com.mediaflow.android.reproducao.medirVolume

@RunWith(AndroidJUnit4::class)
class MusicaRetomadaTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as MediaFlowApp

    /** O FFmpeg (ebur128) mede -21,8 LUFS no MP3 e no MP4 do ensaio. */
    @Test
    fun volumeMedidoConfereComReferencia() = runBlocking<Unit> {
        for (nome in listOf("sintetico-20s.mp3", "sintetico-20s.mp4")) {
            val arquivo = File(app.cacheDir, "volume-$nome")
            try {
                ins.context.assets.open(nome).use { e -> arquivo.outputStream().use { e.copyTo(it) } }
                val medido = medirVolume(app, Uri.fromFile(arquivo))
                assertNotNull(nome, medido)
                assertEquals(nome, REFERENCIA, medido!!, .6)
            } finally { arquivo.delete() }
        }
        assertNull(medirVolume(app, Uri.fromFile(File(app.cacheDir, "nao-existe.mp3"))))
    }

    @Test
    fun filaVoltaEmPausaDepoisQueOServicoMorre() = comFaixas(3) { faixas ->
        // O Android 15 só dá o foco de áudio a quem tem tela aberta: tocar acontece com o app à frente.
        var tela: ActivityScenario<MainActivity>? = ActivityScenario.launch(MainActivity::class.java)
        try {
            comControle { c ->
                c.setMediaItems(faixas.map { itemMusical(it, null) }, 1, 0); c.prepare(); c.play()
            }.let { c ->
                aguardar("tocando") { no { c.isPlaying && c.currentPosition > 300 } }
                no { c.pause(); c.seekTo(9_000); c.setPlaybackSpeed(1.5f) }
                aguardar("ponto novo") { no { c.currentPosition == 9_000L } }
                no { c.release() }
            }
            tela?.close(); tela = null
            app.stopService(Intent(app, ServicoMusica::class.java))
            aguardar("fila gravada") { File(app.filesDir, "fila-musica.json").let { it.exists() && "9000" in it.readText() } }
            SystemClock.sleep(800)

            // Outra conexão cria o serviço de novo: mesma faixa, mesmo ponto, em pausa e sem abrir o arquivo.
            val volta = comControle { }
            aguardar("fila de volta") { no { volta.mediaItemCount == 3 } }
            no {
                assertEquals(1, volta.currentMediaItemIndex)
                assertEquals(9_000L, volta.currentPosition)
                assertEquals(1.5f, volta.playbackParameters.speed)
                assertEquals(20_000L, volta.mediaMetadata.durationMs)
                assertFalse(volta.playWhenReady)
                assertEquals(Player.STATE_IDLE, volta.playbackState)
            }
            tela = ActivityScenario.launch(MainActivity::class.java)
            no { volta.prepare(); volta.play() }
            aguardar("segue do ponto") { no { volta.isPlaying && volta.currentPosition > 9_200 } }

            // Encerrar esquece: a próxima abertura não traz nada.
            no { volta.stop(); volta.clearMediaItems() }
            aguardar("fila apagada") { !File(app.filesDir, "fila-musica.json").exists() }
            no { volta.release() }
        } finally { tela?.close() }
    }

    /** O aleatório muda a própria fila: o que ela mostra é o que toca, e desligar devolve a ordem. */
    @Test
    fun aleatorioTocaAOrdemQueAFilaMostra() = comFaixas(8) { faixas ->
        val tela = ActivityScenario.launch(MainActivity::class.java)
        val c = comControle { }
        fun fila() = no { List(c.mediaItemCount) { c.getMediaItemAt(it).mediaId } }
        val ordem = faixas.map { it.id }
        try {
            no { c.setMediaItems(faixas.map { itemMusical(it, null) }, 3, 0); c.prepare(); c.play() }
            aguardar("tocando") { no { c.isPlaying && c.currentPosition > 300 } }
            val antes = no { c.currentPosition }
            no { c.shuffleModeEnabled = true }
            aguardar("sorteio") { fila().let { it.size == 8 && it.first() == ordem[3] && it.toSet() == ordem.toSet() } }
            val sorteada = fila()
            no {
                assertTrue("a faixa recomeçou", c.isPlaying && c.currentPosition >= antes)
                assertEquals(0, c.currentMediaItemIndex)
                assertEquals(1, c.nextMediaItemIndex)
                c.seekToNextMediaItem()
            }
            aguardar("a seguinte da fila") { no { c.currentMediaItem?.mediaId == sorteada[1] && c.currentMediaItemIndex == 1 } }

            // "Tocar a seguir" no meio do sorteio.
            no { c.addMediaItems(2, listOf(itemMusical(faixas[3], null))) }
            aguardar("a seguir") { fila().getOrNull(2) == ordem[3] && no { c.nextMediaItemIndex == 2 } }
            no { c.removeMediaItem(2) }
            aguardar("tirada") { fila() == sorteada }

            // Fechar e abrir com o sorteio ligado: a mesma ordem, e ainda dá para voltar à de antes.
            aguardar("gravada") { File(app.filesDir, "fila-musica.json").let { it.exists() && "original" in it.readText() } }
            no { c.shuffleModeEnabled = false }
            aguardar("ordem de antes") { fila() == ordem && no { c.currentMediaItem?.mediaId == sorteada[1] && c.currentMediaItemIndex == ordem.indexOf(sorteada[1]) } }

            // Pedido já com o aleatório ligado: começa na faixa pedida.
            no { c.shuffleModeEnabled = true; c.setMediaItems(faixas.map { itemMusical(it, null) }, 5, 0); c.prepare(); c.play() }
            aguardar("pedido sorteado") { fila().let { it.size == 8 && it.first() == ordem[5] && it.toSet() == ordem.toSet() } && no { c.currentMediaItemIndex == 0 } }
            no { c.shuffleModeEnabled = false }
            aguardar("ordem do pedido") { fila() == ordem && no { c.currentMediaItemIndex == 5 } }
        } finally {
            no { c.stop(); c.clearMediaItems(); c.release() }
            tela.close()
        }
    }

    /** Sem fila nenhuma, os botões do widget tocam a biblioteca: com o serviço fechado e com ele já aberto. */
    @Test
    fun widgetTocaABibliotecaSemFila() = comFaixas(4) { _ ->
        val musicas = musicasProntas(app.biblioteca)
        val ordem = musicas.map { it.id }
        fun tocar(botao: Int) = ins.runOnMainSync {
            desenharWidget(app, FaixaDoWidget(null, tocando = false, temProxima = false, musicas = musicas)).apply(app, android.widget.FrameLayout(app)).findViewById<android.view.View>(botao).performClick()
        }
        fun fila(c: MediaController) = no { List(c.mediaItemCount) { c.getMediaItemAt(it).mediaId } }
        app.stopService(Intent(app, ServicoMusica::class.java))
        SystemClock.sleep(800)
        File(app.filesDir, "fila-musica.json").delete()
        tocar(R.id.widget_tocar)
        val c = comControle { }
        try {
            aguardar("a biblioteca na fila") { fila(c) == ordem }
            aguardar("pedido de tocar") { no { c.playWhenReady || c.playbackState == Player.STATE_READY } }
            assertFalse(no { c.shuffleModeEnabled })
            no { c.stop(); c.clearMediaItems() }
            aguardar("fila apagada") { !File(app.filesDir, "fila-musica.json").exists() }

            val tela = ActivityScenario.launch(MainActivity::class.java)
            tocar(R.id.widget_proxima)
            aguardar("tocando no aleatório") { no { c.isPlaying && c.shuffleModeEnabled } && fila(c).let { it.size == ordem.size && it.toSet() == ordem.toSet() } }
            no { c.shuffleModeEnabled = false }
            aguardar("ordem da biblioteca") { fila(c) == ordem }
            tela.close()
        } finally { no { c.stop(); c.clearMediaItems(); c.release() } }
    }

    /** Esvaziar a fila por qualquer caminho cancela o timer: ele não pode parar a próxima música. */
    @Test
    fun encerrarCancelaOTimer() = comFaixas(2) { faixas ->
        val tela = ActivityScenario.launch(MainActivity::class.java)
        val c = comControle { }
        try {
            no { c.setMediaItems(faixas.map { itemMusical(it, null) }, 0, 0); c.prepare(); c.play() }
            aguardar("tocando") { no { c.isPlaying } }
            no { c.sendCustomCommand(SessionCommand(AcaoSono, Bundle.EMPTY), Bundle().apply { putInt(ExtraMinutos, 30) }) }
            aguardar("timer") { no { c.sessionExtras.getLong(ExtraSono) > 0 } }
            assertTrue("sessão de som", no { c.sessionExtras.getInt(ExtraSessaoDeSom) } > 0)
            no { c.stop(); c.clearMediaItems() }
            aguardar("timer cancelado") { no { c.sessionExtras.getLong(ExtraSono) == 0L } }
        } finally {
            no { c.release() }
            tela.close()
        }
    }

    /** O nome do pacote não basta: vale a assinatura do Google. */
    @Test
    fun soOAndroidAutoVerdadeiroNavega() {
        val auto = "com.google.android.projection.gearhead"
        for (pacote in listOf(app.packageName, "com.android.settings", "nao.existe", "com.android.systemui")) assertFalse(pacote, ehDoCarro(app, pacote))
        assumeTrue("sem Android Auto neste aparelho", runCatching { app.packageManager.getPackageInfo(auto, 0) }.isSuccess)
        assertTrue(ehDoCarro(app, auto))
        // O Auto dos emuladores tem a chave de teste do Google, que a versão publicada recusa.
        assertEquals(android.os.Build.HARDWARE != "ranchu", ehDoCarro(app, auto, depuracao = false))
    }

    /** O caminho do Android Auto, pelo navegador de mídia do próprio Android: abas, capa, tocar de dentro de uma lista e o coração. */
    @Test
    fun carroNavegaNasListasETocaUmaInteira() = comFaixas(8) { faixas ->
        val tela = ActivityScenario.launch(MainActivity::class.java)
        val ligado = CountDownLatch(1)
        val navegador = no {
            MediaBrowser(app, ComponentName(app, ServicoMusica::class.java), object : MediaBrowser.ConnectionCallback() { override fun onConnected() = ligado.countDown() }, null).apply { connect() }
        }
        fun filhos(id: String): List<MediaBrowser.MediaItem> {
            val chegou = CountDownLatch(1)
            var lista = emptyList<MediaBrowser.MediaItem>()
            no { navegador.subscribe(id, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(pai: String, itens: MutableList<MediaBrowser.MediaItem>) { lista = itens; chegou.countDown() }
            }) }
            assertTrue("lista $id", chegou.await(10, TimeUnit.SECONDS))
            no { navegador.unsubscribe(id) }
            return lista
        }
        try {
            assertTrue("o serviço recusou", ligado.await(10, TimeUnit.SECONDS))
            app.biblioteca.editar(faixas.take(3).map { it.id }, null, "Ensaio/Artista")
            app.biblioteca.gostos.favoritar(listOf(faixas[4].id), true)
            app.biblioteca.miniatura(faixas[7]).apply { parentFile?.mkdirs(); if (!exists()) writeBytes(byteArrayOf(1, 2, 3)) }
            val abas = filhos(navegador.root)
            assertEquals(listOf("Músicas", "Para você", "Artistas"), abas.map { it.description.title.toString() })
            assertTrue(abas.all { it.isBrowsable && !it.isPlayable })
            val todas = filhos(abas[0].mediaId!!)
            assertEquals(faixas.map { it.titulo }.reversed(), todas.map { it.description.title.toString() })
            assertTrue(todas.all { it.isPlayable && !it.isBrowsable })
            assertEquals(3, app.contentResolver.openInputStream(todas.first().description.iconUri!!)!!.use { it.readBytes() }.size.coerceAtMost(3))
            val artista = filhos(abas[2].mediaId!!).single()
            assertEquals("Ensaio/Artista", artista.description.title)
            val doArtista = filhos(artista.mediaId!!)
            assertEquals(3, doArtista.size)

            // Tocar a segunda do artista põe o artista inteiro na fila, a partir dela.
            val controle = no { android.media.session.MediaController(app, navegador.sessionToken) }
            no { controle.transportControls.playFromMediaId(doArtista[1].mediaId, null) }
            val c = comControle { }
            aguardar("artista na fila") { no { c.mediaItemCount == 3 && c.currentMediaItemIndex == 1 && c.isPlaying } }
            assertEquals(doArtista[1].description.title.toString(), no { c.mediaMetadata.title.toString() })

            // O coração da notificação e do carro.
            fun coracao() = no { controle.playbackState?.customActions.orEmpty().firstOrNull { "FAVORITAR" in it.action } }
            aguardar("botão de favorita") { coracao()?.name?.toString() == "Marcar como favorita" }
            val botao = coracao()!!
            no { controle.transportControls.sendCustomAction(botao, null) }
            val atual = no { c.currentMediaItem!!.mediaId }
            aguardar("favorita") { atual in app.biblioteca.gostos.favoritas() && coracao()?.name?.toString() == "Tirar das favoritas" }

            // Mudar o nome da faixa que está tocando não a interrompe.
            aguardar("dois segundos de faixa") { no { c.currentPosition > 2_000 } }
            app.biblioteca.editar(listOf(atual), "Nome novo", "Outro")
            aguardar("nome novo no player") { no { c.mediaMetadata.title.toString() == "Nome novo" && c.mediaMetadata.artist.toString() == "Outro" } }
            assertEquals("a faixa recomeçou", Triple(true, true, 1), no { Triple(c.isPlaying, c.currentPosition > 1_900, c.currentMediaItemIndex) })

            // Pedido por voz sem nome toca tudo, da mais nova para a mais antiga.
            no { controle.transportControls.playFromSearch("", null) }
            aguardar("tudo na fila") { no { c.mediaItemCount == 8 && c.currentMediaItem?.mediaId == faixas[7].id } }
            no { c.stop(); c.clearMediaItems(); c.release() }
        } finally {
            no { navegador.disconnect() }
            tela.close()
        }
    }

    private fun comFaixas(quantas: Int, ensaio: (List<Midia>) -> Unit) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("retomada") == "1")
        check(app.packageName != "com.mediaflow.android") { "Use somente o app isolado." }
        val base = faixasDoEnsaio(quantas)
        try { ensaio(base) } finally {
            app.stopService(Intent(app, ServicoMusica::class.java))
            SystemClock.sleep(400)
            File(app.filesDir, "fila-musica.json").delete()
        }
    }

    /** As mesmas para todos os testes da classe: a biblioteca do processo é lida uma vez só. */
    private fun faixasDoEnsaio(quantas: Int): List<Midia> {
        val registros = File(app.filesDir, "registros.json")
        if (criadas.isEmpty()) {
            check(!registros.exists()) { "Use uma instalação limpa." }
            criadas = List(8) { i ->
                val id = UUID.randomUUID().toString()
                val arquivo = File(app.filesDir, "midia/$id.mp3").apply { parentFile?.mkdirs() }
                ins.context.assets.open("sintetico-20s.mp3").use { e -> arquivo.outputStream().use { e.copyTo(it) } }
                val hash = arquivo.inputStream().use(::hashDe)
                Midia(id, "Faixa $i", "", Estado.Disponivel, arquivo = arquivo.name, formato = "mp3", audio = true, duracao = 20, tamanho = hash.bytes, sha256 = hash.sha256, concluido = 1L + i)
            }
            Registros(registros).gravar(criadas, emptyList())
            aceiteDeTeste(app, app.filesDir).salvarSobre(true)
            runBlocking { app.biblioteca.aguardarRecuperacao() }
            ins.runOnMainSync { app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1 }
        }
        return criadas.take(quantas)
    }

    private fun comControle(acao: (MediaController) -> Unit): MediaController {
        val futuro = no { MediaController.Builder(app, SessionToken(app, ComponentName(app, ServicoMusica::class.java))).buildAsync() }
        val c = futuro.get(10, TimeUnit.SECONDS)
        no { acao(c) }
        return c
    }

    private fun <T> no(acao: () -> T): T {
        var valor: Result<T>? = null
        ins.runOnMainSync { valor = runCatching(acao) }
        return valor!!.getOrThrow()
    }

    private fun aguardar(oQue: String, condicao: () -> Boolean) {
        val limite = SystemClock.elapsedRealtime() + 10_000
        while (!condicao()) { assertTrue("Não aconteceu: $oQue", SystemClock.elapsedRealtime() < limite); SystemClock.sleep(30) }
    }

    companion object {
        private const val REFERENCIA = -21.8
        private var criadas = emptyList<Midia>()

        @JvmStatic @AfterClass
        fun limpar() {
            if (criadas.isEmpty()) return
            val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MediaFlowApp
            app.biblioteca.removerVarios(criadas.map { it.id })
            if (app.biblioteca.midias.value.isEmpty()) File(app.filesDir, "registros.json").delete()
        }
    }
}
