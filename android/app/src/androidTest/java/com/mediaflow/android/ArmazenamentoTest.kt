package com.mediaflow.android

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Validação de mídia e recuperação da biblioteca com o MediaExtractor e o
 * sistema de arquivos reais. Usa uma pasta própria em `cache/`, sem tocar
 * nos dados nem nas preferências do app.
 */
@RunWith(AndroidJUnit4::class)
class ArmazenamentoTest {
    private val instrumentacao = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentacao.targetContext.applicationContext as Application
    private lateinit var raiz: File
    private val id = "0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10"
    // Preferências próprias do teste: as do app não são lidas nem alteradas.
    private val nomePreferencias = "teste-${System.nanoTime()}"
    private val preferencias = app.getSharedPreferences(nomePreferencias, 0)

    @Before
    fun preparar() {
        raiz = File(app.cacheDir, "teste-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun limpar() {
        raiz.deleteRecursively()
        app.deleteSharedPreferences(nomePreferencias)
    }

    @Suppress("TestFunctionName")
    private fun Biblioteca(app: Application, raiz: File) = com.mediaflow.android.Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias)

    /** Biblioteca com uma pasta escolhida e o acesso do Android simulado como concedido (só a consulta ao Android é substituída). */
    private fun bibliotecaComPasta(): com.mediaflow.android.Biblioteca {
        preferencias.edit().putString("pasta_downloads", "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FMediaFlow").commit()
        return com.mediaflow.android.Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias, acessoDaPasta = { Acesso.Autorizado })
    }

    private fun amostra(nome: String, destino: File = File(raiz, nome)): File {
        destino.parentFile?.mkdirs()
        instrumentacao.context.assets.open(nome).use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        return destino
    }

    @Test
    fun validaMidiasReais() {
        assertFalse(validarMidia(amostra("sintetico.mp4"), Esperado.VideoComAudio))
        assertTrue(validarMidia(amostra("sintetico.mp3"), Esperado.Audio))
        assertTrue(validarMidia(amostra("sintetico.mp3"), Esperado.Qualquer))
    }

    @Test
    fun recusaArquivoQueSoTemExtensaoDeMidia() {
        val falso = File(raiz, "falso.mp4").apply { writeText("<html>não sou vídeo</html>") }
        val vazio = File(raiz, "vazio.mp4").apply { writeBytes(ByteArray(0)) }
        val truncado = File(raiz, "truncado.mp4").apply { writeBytes(amostra("sintetico.mp4").readBytes().copyOf(512)) }

        assertThrows(ErroMidia::class.java) { validarMidia(falso, Esperado.Qualquer) }
        assertThrows(ErroMidia::class.java) { validarMidia(vazio, Esperado.Qualquer) }
        assertThrows(ErroMidia::class.java) { validarMidia(truncado, Esperado.Qualquer) }
        assertThrows(ErroMidia::class.java) { validarMidia(File(raiz, "inexistente.mp4"), Esperado.Qualquer) }
        assertThrows(ErroMidia::class.java) { validarMidia(amostra("sintetico.mp3"), Esperado.VideoComAudio) }
    }

    @Test
    fun registrosCorrompidosNaoApagamMidias() {
        val video = amostra("sintetico.mp4", File(raiz, "midia/$id.mp4"))
        val bytes = video.readBytes()
        File(raiz, "registros.json").writeText("""{"versao":1,"midias":[{"id":""")
        File(raiz, "trabalhos/$id").mkdirs()
        File(raiz, "trabalhos/$id/saida").writeText("parcial")

        val biblioteca = Biblioteca(app, raiz)

        val item = biblioteca.midias.value.single()
        assertEquals(Estado.Disponivel, item.estado)
        assertEquals(TituloRecuperado, item.titulo)
        assertTrue(bytes.contentEquals(File(raiz, "midia/$id.mp4").readBytes()))
        assertFalse(File(raiz, "trabalhos/$id").exists())
        val isolado = raiz.listFiles()!!.single { it.name.startsWith("registros.json.ilegivel-") }
        assertEquals("""{"versao":1,"midias":[{"id":""", isolado.readText())
        assertTrue(Registros(File(raiz, "registros.json")).ler() is Registros.Leitura.Lida)
    }

    @Test
    fun arquivoRecuperadoInvalidoFicaPreservadoForaDaBiblioteca() {
        File(raiz, "midia").mkdirs()
        val falso = File(raiz, "midia/$id.mp4").apply { writeText("<html>não sou vídeo</html>") }

        val item = Biblioteca(app, raiz).midias.value.single()

        assertEquals(Estado.Falhou, item.estado)
        assertEquals(ArquivoNaoConfirmado, item.erro)
        assertTrue(item.preservada && !item.podeRepetir)
        assertTrue(falso.isFile)
        // Reabrir não promove o arquivo de novo nem o apaga.
        assertEquals(Estado.Falhou, Biblioteca(app, raiz).midias.value.single().estado)
        assertTrue(falso.isFile)
    }

    @Test
    fun falhaDeGravacaoNaoCriaTarefaEFicaVisivel() {
        val biblioteca = bibliotecaComPasta()   // a falha que interessa aqui é a de gravação, não a de autorização
        val bloqueio = File(raiz, "registros.json").apply { delete(); mkdirs() }
        File(bloqueio, "ocupado").writeText("x")
        val consulta = Consulta("https://exemplo.org/a.mp4", "A", "Link direto", opcoes = emptyList())
        val opcao = Opcao("original", "mp4")

        assertThrows(ErroMidia::class.java) { biblioteca.adicionar(consulta, opcao) }
        assertTrue(biblioteca.midias.value.isEmpty())
        assertTrue(biblioteca.falhaGravacao.value != null)

        bloqueio.deleteRecursively()
        biblioteca.adicionar(consulta, opcao)
        assertEquals(1, biblioteca.midias.value.size)
        assertEquals(null, biblioteca.falhaGravacao.value)
    }

    @Test
    fun falhaDeGravacaoAoPrepararNaoIniciaATransferencia() {
        // Pasta escolhida pelo seletor e autorizada (o caminho com mais verificações).
        val biblioteca = bibliotecaComPasta()
        // Link direto que nunca é contatado: a fila precisa parar antes da rede.
        biblioteca.adicionar(Consulta("https://exemplo.invalid/a.mp4", "A", "Link direto", opcoes = emptyList()), Opcao("original", "mp4"))
        val tarefa = biblioteca.midias.value.single()
        val bloqueio = File(raiz, "registros.json").apply { delete(); mkdirs() }
        File(bloqueio, "ocupado").writeText("x")

        kotlinx.coroutines.runBlocking { biblioteca.executarFila() }

        assertEquals(Estado.Pendente, biblioteca.midias.value.single().estado)
        assertFalse(File(raiz, "trabalhos/${tarefa.id}").exists())
        assertTrue(biblioteca.falhaGravacao.value != null)

        // Com a gravação de volta, a tarefa segue normalmente (e falha pelo host inexistente).
        bloqueio.deleteRecursively()
        kotlinx.coroutines.runBlocking { biblioteca.executarFila() }
        assertEquals(Estado.Falhou, biblioteca.midias.value.single().estado)
        assertEquals(null, biblioteca.falhaGravacao.value)
        assertEquals(Estado.Falhou, Biblioteca(app, raiz).midias.value.single().estado)
    }

    @Test
    fun legadoSoSaiDasPreferenciasDepoisDaMigracaoConferida() {
        val antigo = """[{"id":"$id","titulo":"Antigo","origem":"https://exemplo.org/a.mp3","estado":"Falhou","formato":"mp3"}]"""
        preferencias.edit().putString("midias", antigo).commit()
        try {
            val biblioteca = Biblioteca(app, raiz)
            assertEquals("Antigo", biblioteca.midias.value.single().titulo)
            assertEquals(null, preferencias.getString("midias", null))
            assertTrue(Registros(File(raiz, "registros.json")).ler() is Registros.Leitura.Lida)
        } finally {
            preferencias.edit().remove("midias").commit()
        }
    }

    @Test
    fun exclusaoPeloUsuarioRemoveArquivoEMiniatura() {
        amostra("sintetico.mp3", File(raiz, "midia/$id.mp3"))
        File(raiz, "miniaturas").mkdirs()
        File(raiz, "miniaturas/$id.jpg").writeText("x")
        val biblioteca = Biblioteca(app, raiz)

        biblioteca.remover(id)

        assertTrue(biblioteca.midias.value.isEmpty())
        assertFalse(File(raiz, "midia/$id.mp3").exists())
        assertFalse(File(raiz, "miniaturas/$id.jpg").exists())
        assertEquals(emptyList<Midia>(), (Biblioteca(app, raiz).midias.value))
    }
}
