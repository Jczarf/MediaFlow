package com.mediaflow.android

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.acessoDoProjeto
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros

/**
 * Encerramento da transferência que corre ao lado. A publicação da primeira tarefa espera a
 * segunda chegar ao ponto do ensaio; só a resposta HTTP e o acesso à pasta são controlados.
 */
@RunWith(AndroidJUnit4::class)
class AntecipacaoFilaTest {
    private enum class Segunda { BloqueadaErroComum, BloqueadaErroDeRede, Recusada }

    @Test fun pausaDevolveAntecipadaEncerradaComErroComum() = ensaiarPausa(Segunda.BloqueadaErroComum)
    @Test fun pausaDevolveAntecipadaEncerradaComErroDeRede() = ensaiarPausa(Segunda.BloqueadaErroDeRede)

    private fun ensaiarPausa(segunda: Segunda) = ensaiar(segunda, pausar = true) { b, pedidos, executar, liberar ->
        assertEquals(listOf(Estado.Disponivel, Estado.Pendente, Estado.Pendente), b.midias.value.map { it.estado })
        assertEquals("", b.midias.value[1].erro)
        // As duas primeiras correm juntas: a ordem dos pedidos entre elas não importa.
        assertEquals(listOf("primeira", "segunda"), pedidos.sorted())
        // Ainda pausada: nenhuma tarefa é admitida.
        executar()
        assertEquals(2, pedidos.size)
        // Retomada: a devolvida e a terceira correm juntas, e nenhuma se perde.
        liberar()
        executar()
        assertEquals(List(3) { Estado.Disponivel }, b.midias.value.map { it.estado })
        assertEquals(listOf("primeira", "segunda", "segunda", "terceira"), pedidos.sorted())
    }

    @Test fun falhaRealAntesDaPausaContinuaComoFalha() = ensaiar(Segunda.Recusada, pausar = true) { b, pedidos, executar, liberar ->
        assertEquals(listOf(Estado.Disponivel, Estado.Falhou, Estado.Pendente), b.midias.value.map { it.estado })
        assertTrue(b.midias.value[1].erro.isNotBlank())
        liberar()
        executar()
        // A falha não volta sozinha para a fila nem impede a próxima.
        assertEquals(listOf(Estado.Disponivel, Estado.Falhou, Estado.Disponivel), b.midias.value.map { it.estado })
        // A falha abriu vaga para a terceira, que a pausa devolveu e a retomada pediu de novo.
        assertEquals(1, pedidos.count { it == "primeira" })
        assertEquals(1, pedidos.count { it == "segunda" })
        assertTrue(pedidos.count { it == "terceira" } in 1..2)
    }

    @Test fun cancelarAntecipadaComErroComumNaoViraFalha() =
        ensaiar(Segunda.BloqueadaErroComum, pausar = false, cancelar = true) { b, pedidos, _, _ ->
            assertEquals(listOf(Estado.Disponivel, Estado.Cancelado, Estado.Disponivel), b.midias.value.map { it.estado })
            assertEquals("", b.midias.value[1].erro)
            assertEquals(listOf("primeira", "segunda", "terceira"), pedidos.sorted())
        }

    private fun ensaiar(
        modo: Segunda, pausar: Boolean, cancelar: Boolean = false,
        conferir: suspend (Biblioteca, List<String>, suspend () -> Unit, () -> Unit) -> Unit,
    ) = runBlocking<Unit> {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = aplicativoDaFila(ins.targetContext.applicationContext as Application)
        val nome = "fila-antecipacao-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val bytes = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
        val tipo = "audio/mpeg".toMediaType()
        val pedidos = CopyOnWriteArrayList<String>()
        val segundaLendo = AtomicBoolean()
        val ensaiada = AtomicBoolean()
        val pausada = AtomicBoolean()
        val falhaDoEnsaio = CopyOnWriteArrayList<String>()
        lateinit var b: Biblioteca
        val tarefas = listOf("primeira", "segunda", "terceira").map {
            Midia(UUID.randomUUID().toString(), "$nome-$it", "https://example.invalid/$it.mp3",
                Estado.Pendente, formato = "mp3", opcao = "original", audio = true)
        }

        fun aguardar(descricao: String, condicao: () -> Boolean) {
            val limite = System.nanoTime() + 10_000_000_000
            while (!condicao()) {
                if (System.nanoTime() > limite) { falhaDoEnsaio += descricao; return }
                Thread.sleep(10)
            }
        }

        val cliente = OkHttpClient.Builder().addInterceptor { chain ->
            val caminho = chain.request().url.encodedPath.removeSurrounding("/", ".mp3")
            pedidos += caminho
            val ensaio = caminho == "segunda" && pedidos.count { it == caminho } == 1
            val corpo = if (!ensaio || modo == Segunda.Recusada) bytes.toResponseBody(tipo) else object : ResponseBody() {
                override fun contentType() = tipo
                override fun contentLength() = bytes.size.toLong()
                private val fluxo = object : Source {
                    private var iniciada = false
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (!iniciada) {
                            iniciada = true
                            sink.write(bytes, 0, 1024)
                            return 1024
                        }
                        segundaLendo.set(true)
                        aguardar("a segunda não foi cancelada") { chain.call().isCanceled() }
                        // O motor pode encerrar com uma exceção que não é de cancelamento nem de rede.
                        if (modo == Segunda.BloqueadaErroComum) throw IllegalStateException("Motor encerrado")
                        throw IOException("Leitura cancelada")
                    }
                    override fun timeout() = Timeout.NONE
                    override fun close() = Unit
                }.buffer()
                override fun source(): BufferedSource = fluxo
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (ensaio && modo == Segunda.Recusada) 500 else 200).message("Ensaio")
                .header("Content-Type", "audio/mpeg").body(corpo).build()
        }.build()

        val coordenador = Executors.newSingleThreadExecutor { Thread(it, "coordenador-ensaio") }
        // A primeira consulta de acesso fora do coordenador, com pedidos feitos, é a da publicação da primeira.
        val acesso = {
            if (Thread.currentThread().name.startsWith("coordenador-ensaio")) {
                if (pausada.get()) Acesso.AguardandoAutorizacao else acessoDoProjeto(app)
            } else {
                if (pedidos.isNotEmpty() && ensaiada.compareAndSet(false, true)) {
                    if (modo == Segunda.Recusada) aguardar("a segunda não falhou") {
                        b.diagnostico.arquivo.isFile && b.diagnostico.arquivo.readLines()
                            .any { "operacao=Download" in it && "resultado=ok" !in it }
                    } else aguardar("a segunda não começou") { segundaLendo.get() }
                    if (cancelar) b.cancelar(tarefas[1].id)
                    if (pausar) pausada.set(true)
                }
                acessoDoProjeto(app)
            }
        }
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(tarefas, emptyList())
        b = Biblioteca(app, raiz, preferencias = app.getSharedPreferences(nome, 0), apresentacao = aceiteDeTeste(app, raiz),
            acessoAoProjeto = acesso, clienteTransferencia = cliente)
        try {
            b.aguardarRecuperacao()
            val executar: suspend () -> Unit = {
                withTimeout(30_000) { withContext(coordenador.asCoroutineDispatcher()) { b.executarFila() } }
            }
            executar()
            assertTrue("A publicação da primeira não passou pelo ensaio", ensaiada.get())
            conferir(b, pedidos, executar) { pausada.set(false) }
            assertEquals(emptyList<String>(), falhaDoEnsaio)
            assertEquals(tarefas.map { it.id }, b.midias.value.map { it.id })
            assertEquals(b.midias.value, (registros.ler() as Registros.Leitura.Lida).midias)
            assertTrue(File(raiz, "trabalhos").listFiles().orEmpty().isEmpty())
        } finally {
            b.interromper()
            coordenador.shutdown()
            b.midias.value.filter { it.externa }.forEach { ArmazemProjeto(app.contentResolver).apagar(it.local) }
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }
}
