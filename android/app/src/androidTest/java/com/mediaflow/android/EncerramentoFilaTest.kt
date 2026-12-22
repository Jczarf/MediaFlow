package com.mediaflow.android

import android.app.Application
import android.os.Build
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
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

/** Ensaio externo: o host encerra o processo após a marca de leitura parcial. */
@RunWith(AndroidJUnit4::class)
class EncerramentoFilaTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as Application
    private val raiz = File(app.filesDir, "ensaio-encerramento")
    private val ids = listOf("e9ea3a3e-4333-4222-8111-987654321001", "e9ea3a3e-4333-4222-8111-987654321002")
    private val bytes get() = ins.context.assets.open("sintetico-20s.mp3").use { it.readBytes() }

    private fun exigir(etapa: String) {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        assumeTrue(InstrumentationRegistry.getArguments().getString("encerramento") == etapa)
        check(Process.myUid() / 100000 > 0) { "Use somente perfil Android descartável." }
    }

    private fun biblioteca(cliente: OkHttpClient) = Biblioteca(app, raiz,
        preferencias = app.getSharedPreferences("ensaio-encerramento", 0),
        apresentacao = aceiteDeTeste(app, raiz), clienteTransferencia = cliente)

    private fun cliente(bloquear: Boolean): OkHttpClient {
        val dados = bytes
        return OkHttpClient.Builder().addInterceptor { chain ->
            val corpo = if (!bloquear) dados.toResponseBody("audio/mpeg".toMediaType()) else object : ResponseBody() {
                override fun contentType() = "audio/mpeg".toMediaType()
                override fun contentLength() = dados.size.toLong()
                private val fluxo = object : Source {
                    var posicao = 0
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (posicao >= 131072) {
                            // As duas correm juntas; só a primeira avisa o host.
                            if (chain.request().url.encodedPath != "/1.mp3") Thread.sleep(90_000)
                            val parcial = File(raiz, "trabalhos/${ids[0]}/saida")
                            check(parcial.length() in 1 until dados.size.toLong())
                            File(raiz, "leitura-parcial").writeText(parcial.length().toString())
                            Thread.sleep(90_000)
                            throw IOException("Host não encerrou o processo")
                        }
                        val n = minOf(byteCount, 8192L, (131072 - posicao).toLong()).toInt()
                        sink.write(dados, posicao, n)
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
    }

    @Test fun iniciar() = runBlocking {
        exigir("iniciar")
        check(!raiz.exists())
        raiz.mkdirs()
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(ids.mapIndexed { i, id ->
            Midia(id, "Ensaio encerramento ${i + 1}", "https://example.invalid/${i + 1}.mp3",
                Estado.Pendente, formato = "mp3", opcao = "original", audio = true)
        }, emptyList())
        val b = biblioteca(cliente(true))
        b.aguardarRecuperacao()
        b.executarFila()
        fail("O host deveria ter encerrado o processo durante a leitura.")
    }

    @Test fun retomar() = runBlocking {
        exigir("retomar")
        assertTrue(File(raiz, "leitura-parcial").isFile)
        val parcial = File(raiz, "trabalhos/${ids[0]}/saida")
        assertTrue(parcial.length() in 1 until bytes.size.toLong())
        val registros = Registros(File(raiz, "registros.json"))
        val antes = (registros.ler() as Registros.Leitura.Lida).midias
        assertTrue(antes.all { it.estado.ativo })
        val b = biblioteca(cliente(false))
        try {
            b.aguardarRecuperacao()
            assertEquals(List(2) { Estado.Interrompido }, b.midias.value.map { it.estado })
            assertFalse(parcial.exists())
            b.repetir(ids[1])
            b.repetir(ids[0])
            // Nova tentativa entra no fim da fila, atrás do pedido já pendente.
            assertEquals(ids.reversed(), b.midias.value.map { it.id })
            b.executarFila()
            assertEquals(ids.reversed(), b.midias.value.map { it.id })
            val esperado = bytes.inputStream().use(::hashDe)
            val armazem = ArmazemProjeto(app.contentResolver)
            for (m in b.midias.value) {
                assertEquals(m.erro, Estado.Disponivel, m.estado)
                assertEquals(esperado, armazem.ler(m.local).use(::hashDe))
            }
            assertEquals(2, b.midias.value.map { it.documento }.distinct().size)
            assertTrue(File(raiz, "trabalhos").listFiles().orEmpty().isEmpty())
            assertEquals(b.midias.value, (registros.ler() as Registros.Leitura.Lida).midias)
        } finally {
            b.midias.value.filter { it.externa }.forEach { ArmazemProjeto(app.contentResolver).apagar(it.local) }
        }
    }
}
