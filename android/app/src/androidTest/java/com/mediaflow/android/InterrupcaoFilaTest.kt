package com.mediaflow.android

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros

/** A fila, a leitura, o cancelamento e a publicação são reais; somente a resposta HTTP é controlada. */
@RunWith(AndroidJUnit4::class)
class InterrupcaoFilaTest {
    @Test fun cancelarTransferenciaBloqueadaLiberaProximaTarefa() = ensaiar(true)
    @Test fun interromperTransferenciaBloqueadaNaoMarcaComoCancelamentoVoluntario() = ensaiar(false)

    private fun ensaiar(voluntario: Boolean) = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = aplicativoDaFila(ins.targetContext.applicationContext as Application)
        val nome = "fila-interrupcao-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val preferencias = app.getSharedPreferences(nome, 0)
        val bytes = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
        val esperado = bytes.inputStream().use(::hashDe)
        val leituraBloqueada = CountDownLatch(1)
        val chamadaCancelada = CountDownLatch(1)
        val cliente = OkHttpClient.Builder().addInterceptor { chain ->
            val primeira = chain.request().url.encodedPath == "/primeira.mp3"
            val corpo = object : ResponseBody() {
                override fun contentType() = "audio/mpeg".toMediaType()
                override fun contentLength() = bytes.size.toLong()
                private val fluxo = object : Source {
                    private var posicao = 0
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (primeira && posicao > 0) {
                            leituraBloqueada.countDown()
                            val limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
                            while (!chain.call().isCanceled() && System.nanoTime() < limite) Thread.sleep(10)
                            if (chain.call().isCanceled()) {
                                chamadaCancelada.countDown()
                                throw IOException("Leitura cancelada")
                            }
                            throw IOException("Tempo de espera do ensaio esgotado")
                        }
                        if (posicao == bytes.size) return -1
                        val n = minOf(byteCount, 8192L, (bytes.size - posicao).toLong()).toInt()
                        sink.write(bytes, posicao, n)
                        posicao += n
                        return n.toLong()
                    }
                    override fun timeout() = Timeout.NONE
                    override fun close() = Unit
                }.buffer()
                override fun source(): BufferedSource = fluxo
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").header("Content-Type", "audio/mpeg").body(corpo).build()
        }.build()
        fun tarefa(caminho: String) = Midia(UUID.randomUUID().toString(), "$nome-$caminho",
            "https://example.invalid/$caminho.mp3", Estado.Pendente, formato = "mp3", opcao = "original", audio = true)
        val primeira = tarefa("primeira")
        val segunda = tarefa("segunda")
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(listOf(primeira, segunda), emptyList())
        val b = Biblioteca(app, raiz, preferencias = preferencias, apresentacao = aceiteDeTeste(app, raiz),
            clienteTransferencia = cliente)
        try {
            b.aguardarRecuperacao()
            val execucao = async(Dispatchers.IO) { b.executarFila() }
            try {
                assertTrue("A leitura não começou", leituraBloqueada.await(10, TimeUnit.SECONDS))
                assertEquals(Estado.Baixando, b.midias.value.first().estado)
                if (voluntario) b.cancelar(primeira.id) else b.interromper()
                assertTrue("A chamada não foi cancelada", chamadaCancelada.await(3, TimeUnit.SECONDS))
                withTimeout(15_000) { execucao.await() }
            } finally {
                b.interromper()
                execucao.cancel()
            }
            val (encerrada, pronta) = b.midias.value
            assertEquals(if (voluntario) Estado.Cancelado else Estado.Interrompido, encerrada.estado)
            assertTrue(encerrada.arquivo.isBlank() && encerrada.documento.isBlank())
            assertEquals(pronta.erro, Estado.Disponivel, pronta.estado)
            assertEquals(esperado, ArmazemProjeto(app.contentResolver).ler(pronta.local).use(::hashDe))
            assertTrue(File(raiz, "trabalhos").listFiles().orEmpty().isEmpty())
            assertEquals(b.midias.value, (registros.ler() as Registros.Leitura.Lida).midias)
        } finally {
            b.midias.value.filter { it.externa }.forEach { ArmazemProjeto(app.contentResolver).apagar(it.local) }
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }
}
