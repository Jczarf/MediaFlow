package com.mediaflow.android

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros

/** Transferências lado a lado e volta sozinha depois de uma queda de rede. Só a resposta HTTP é controlada. */
@RunWith(AndroidJUnit4::class)
class ParaleloFilaTest {
    @Test
    fun duasPorServidorETresNoTotalAteAcabar() = ensaiar(
        List(4) { "a.invalid" } + List(3) { "b.invalid" },
        responder = { _, _ -> Thread.sleep(250); true },
    ) { b, juntas, _ ->
        b.executarFila()
        assertTrue(b.midias.value.map { it.estado to it.erro }.toString(), b.midias.value.all { it.estado == Estado.Disponivel })
        assertEquals(3, juntas.getValue("").get())
        assertEquals(2, juntas.getValue("a.invalid").get())
    }

    @Test
    fun quedaDeRedeVoltaSozinhaParaAFila() = ensaiar(
        List(3) { "a.invalid" }, responder = { _, pedido -> pedido > 2 },
    ) { b, _, pedidos ->
        val fila = b
        kotlinx.coroutines.coroutineScope {
            val execucao = async(Dispatchers.IO) { fila.executarFila() }
            withTimeout(3_000) { while (fila.midias.value.none { it.estado == Estado.Pendente && "Nova tentativa" in it.erro }) delay(20) }
            assertTrue(fila.midias.value.none { it.estado == Estado.Falhou })
            withTimeout(15_000) { execucao.await() }
        }
        assertTrue(b.midias.value.all { it.estado == Estado.Disponivel && it.erro.isEmpty() })
        // Duas caíram juntas, e só elas repetiram.
        assertEquals(5, pedidos.size)
    }

    @Test
    fun tarefaNovaComecaSemEsperarADaFrente() = ensaiar(
        List(1) { "a.invalid" }, responder = { caminho, _ -> if (caminho == "0") Thread.sleep(1_500); true },
    ) { b, _, pedidos ->
        kotlinx.coroutines.coroutineScope {
            val execucao = async(Dispatchers.IO) { b.executarFila() }
            withTimeout(3_000) { while (pedidos.isEmpty()) delay(10) }
            val opcao = com.mediaflow.android.motor.Opcao("original", "mp3", audio = true)
            b.adicionar(com.mediaflow.android.motor.Consulta("https://b.invalid/nova.mp3", "nova", "", opcoes = listOf(opcao)), opcao)
            withTimeout(1_000) { while ("nova" !in pedidos) delay(10) }
            assertNotEquals(Estado.Disponivel, b.midias.value.first().estado)
            withTimeout(15_000) { execucao.await() }
        }
        assertTrue(b.midias.value.all { it.estado == Estado.Disponivel })
    }

    private fun ensaiar(
        servidores: List<String>, responder: (caminho: String, pedido: Int) -> Boolean,
        conferir: suspend (Biblioteca, Map<String, AtomicInteger>, List<String>) -> Unit,
    ) = runBlocking<Unit> {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = aplicativoDaFila(ins.targetContext.applicationContext as Application)
        val nome = "fila-paralela-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val bytes = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
        val tipo = "audio/mpeg".toMediaType()
        val pedidos = CopyOnWriteArrayList<String>()
        val agora = (servidores + "b.invalid" + "").distinct().associateWith { AtomicInteger() }
        val maximo = agora.mapValues { AtomicInteger() }
        val cliente = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            val caminho = url.encodedPath.removeSurrounding("/", ".mp3")
            pedidos += caminho
            val n = pedidos.size
            val chaves = listOf("", url.host)
            chaves.forEach { c -> val a = agora.getValue(c).incrementAndGet(); maximo.getValue(c).updateAndGet { maxOf(it, a) } }
            try {
                if (!responder(caminho, n)) throw SocketTimeoutException("ensaio")
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Ensaio")
                    .header("Content-Type", "audio/mpeg").body(bytes.toResponseBody(tipo)).build()
            } finally { chaves.forEach { agora.getValue(it).decrementAndGet() } }
        }.build()
        Registros(File(raiz, "registros.json")).gravar(servidores.mapIndexed { i, s ->
            Midia(UUID.randomUUID().toString(), "$nome-$i", "https://$s/$i.mp3", Estado.Pendente, formato = "mp3", opcao = "original", audio = true)
        }, emptyList())
        val b = Biblioteca(app, raiz, preferencias = app.getSharedPreferences(nome, 0), apresentacao = aceiteDeTeste(app, raiz), clienteTransferencia = cliente)
        try {
            b.aguardarRecuperacao()
            conferir(b, maximo, pedidos)
            assertTrue(File(raiz, "trabalhos").listFiles().orEmpty().isEmpty())
        } finally {
            b.interromper()
            b.midias.value.filter { it.externa }.forEach { ArmazemProjeto(app.contentResolver).apagar(it.local) }
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }
}
