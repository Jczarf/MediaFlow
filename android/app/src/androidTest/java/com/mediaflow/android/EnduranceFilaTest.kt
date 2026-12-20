package com.mediaflow.android

import android.app.Application
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros

/** Fila e MediaStore reais (ver [aplicativoDaFila]), com entrada HTTP controlada e reprodução local concorrente. */
@RunWith(AndroidJUnit4::class)
class EnduranceFilaTest {
    @Test fun publicarEmSequenciaComReproducao() = runBlocking<Unit> {
        val ins = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("endurance_fila") == "1")
        val total = InstrumentationRegistry.getArguments().getString("tarefas")?.toIntOrNull() ?: 60
        require(total in 20..200 && total % 20 == 0)
        val app = aplicativoDaFila(ins.targetContext.applicationContext as Application)
        val nome = "endurance-fila-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val prefs = app.getSharedPreferences(nome, 0)
        val bytes = listOf("mp3", "mp4").associateWith { fmt ->
            ins.context.assets.open("sintetico-20s.$fmt").use { it.readBytes() }
        }
        val hashes = bytes.mapValues { (_, dados) -> dados.inputStream().use(::hashDe) }
        val chamadas = AtomicInteger()
        val cliente = OkHttpClient.Builder().addInterceptor { chain ->
            chamadas.incrementAndGet()
            Thread.sleep(40)
            val fmt = chain.request().url.encodedPath.substringAfterLast('.')
            val tipo = if (fmt == "mp3") "audio/mpeg" else "video/mp4"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").header("Content-Type", tipo)
                .body(bytes.getValue(fmt).toResponseBody(tipo.toMediaType())).build()
        }.build()
        val tarefas = List(total) { i ->
            val fmt = if (i % 2 == 0) "mp3" else "mp4"
            Midia(UUID.randomUUID().toString(), "$nome-$i", "https://example.invalid/$i.$fmt",
                Estado.Pendente, formato = fmt, opcao = "original", audio = fmt == "mp3")
        }
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(tarefas, emptyList())
        val b = Biblioteca(app, raiz, preferencias = prefs, apresentacao = aceiteDeTeste(app, raiz),
            clienteTransferencia = cliente)
        var player: ExoPlayer? = null
        fun amostrar(n: Int, inicio: Long) {
            val pss = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss
            val fds = File("/proc/self/fd").list()?.size ?: -1
            Log.i("MF-EnduranceFila", "publicadas=$n tempo_ms=${SystemClock.elapsedRealtime() - inicio} pss_kib=$pss fds=$fds")
        }
        try {
            b.aguardarRecuperacao()
            val faixa = File(raiz, "reproducao.mp3").apply { writeBytes(bytes.getValue("mp3")) }
            val p = withContext(Dispatchers.Main) {
                ExoPlayer.Builder(ins.targetContext).build().also {
                    player = it
                    it.repeatMode = Player.REPEAT_MODE_ONE
                    it.setMediaItem(MediaItem.fromUri(Uri.fromFile(faixa)))
                    it.prepare()
                    it.play()
                }
            }
            withTimeout(10000) {
                while (!withContext(Dispatchers.Main) { p.isPlaying }) delay(50)
            }
            val inicio = SystemClock.elapsedRealtime()
            amostrar(0, inicio)
            val primeira = async(Dispatchers.IO) { b.executarFila() }
            val segunda = async(Dispatchers.IO) { b.executarFila() }
            var ultima = 0
            var amostrasTocando = 0
            var posicaoAnterior = -1L
            var avancos = 0
            try {
                withTimeout(120000) {
                    while (!primeira.isCompleted || !segunda.isCompleted) {
                        val prontas = b.midias.value.count { it.estado == Estado.Disponivel }
                        val (tocando, posicao) = withContext(Dispatchers.Main) {
                            assertNull(p.playerError)
                            p.isPlaying to p.currentPosition
                        }
                        if (tocando) {
                            amostrasTocando++
                            if (posicao > posicaoAnterior && posicaoAnterior >= 0) avancos++
                            posicaoAnterior = posicao
                        }
                        if (prontas / 20 > ultima / 20) {
                            amostrar(prontas, inicio)
                            ultima = prontas
                        }
                        delay(100)
                    }
                    primeira.await()
                    segunda.await()
                }
            } finally {
                b.interromper()
                primeira.cancel()
                segunda.cancel()
            }
            assertTrue("Reprodução não avançou durante a fila", avancos > 0)
            assertEquals(total, chamadas.get())
            val finais = b.midias.value
            assertEquals(tarefas.map { it.id }, finais.map { it.id })
            assertEquals(total, finais.map { it.documento }.distinct().size)
            val armazem = ArmazemProjeto(app.contentResolver)
            for (m in finais) {
                assertEquals(m.erro, Estado.Disponivel, m.estado)
                assertEquals(hashes.getValue(m.formato), armazem.ler(m.local).use(::hashDe))
                assertEquals(hashes.getValue(m.formato).sha256, m.sha256)
            }
            assertEquals(finais, (registros.ler() as Registros.Leitura.Lida).midias)
            assertTrue(File(raiz, "trabalhos").listFiles().orEmpty().isEmpty())
            assertTrue(File(raiz, "pendentes").listFiles().orEmpty().isEmpty())
            amostrar(total, inicio)
            Log.i("MF-EnduranceFila", "chamadas=${chamadas.get()} amostras_tocando=$amostrasTocando avancos=$avancos")
        } finally {
            withContext(Dispatchers.Main) { player?.release() }
            b.midias.value.filter { it.externa }.forEach { ArmazemProjeto(app.contentResolver).apagar(it.local) }
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }
}
