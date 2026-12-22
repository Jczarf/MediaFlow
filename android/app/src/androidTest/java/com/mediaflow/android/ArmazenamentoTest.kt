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
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.TituloRecuperado
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.transferencias.ArquivoNaoConfirmado
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers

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
    private fun Biblioteca(app: Application, raiz: File) = com.mediaflow.android.biblioteca.Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias)

    /** Biblioteca com uma pasta escolhida e o acesso do Android simulado como concedido (só a consulta ao Android é substituída). */
    private fun bibliotecaComPasta(): com.mediaflow.android.biblioteca.Biblioteca {
        preferencias.edit().putString("pasta_downloads", "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FMediaFlow").commit()
        return com.mediaflow.android.biblioteca.Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias, acessoDaPasta = { Acesso.Autorizado })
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
        assertTrue(validarMidia(amostra("importacao.m4a"), Esperado.M4a))
        assertThrows(ErroMidia::class.java) { validarMidia(amostra("sintetico.mp4"), Esperado.M4a) }
        assertThrows(ErroMidia::class.java) { validarMidia(amostra("sintetico.mp3"), Esperado.M4a) }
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

        // Com a gravação de volta, a tarefa segue até a rede: o servidor inexistente vira espera, também gravada.
        bloqueio.deleteRecursively()
        kotlinx.coroutines.runBlocking {
            val fila = launch(Dispatchers.IO) { biblioteca.executarFila() }
            withTimeout(20_000) { while ("Nova tentativa" !in biblioteca.midias.value.single().erro) delay(20) }
            assertEquals(null, biblioteca.falhaGravacao.value)
            fila.cancelAndJoin()
            val gravada = (Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida).midias.single()
            assertEquals(biblioteca.midias.value.single(), gravada)
            assertEquals(Estado.Pendente, gravada.estado)
        }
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
    fun falhaAoGravarExclusaoPreservaArquivosERegistrosEmMemoria() {
        val arquivo = amostra("sintetico.mp3", File(raiz, "midia/$id.mp3"))
        val bytes = arquivo.readBytes()
        val biblioteca = Biblioteca(app, raiz)
        kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }
        val antes = biblioteca.midias.value
        // Bloqueia somente o temporário da próxima gravação; o registro anterior permanece.
        val bloqueio = File(raiz, "registros.json.tmp").apply { mkdirs() }
        File(bloqueio, "ocupado").writeText("x")

        assertThrows(ErroMidia::class.java) { biblioteca.removerVarios(listOf(id)) }

        assertEquals(antes, biblioteca.midias.value)
        assertTrue(bytes.contentEquals(arquivo.readBytes()))
        assertEquals(antes, (Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida).midias)
    }

    @Test
    fun aberturaAposExclusaoInterrompidaPreservaOsDoisArquivos() {
        val alvo = amostra("sintetico.mp3", File(raiz, "midia/$id.mp3"))
        val outroId = java.util.UUID.randomUUID().toString()
        val outro = amostra("sintetico.mp4", File(raiz, "midia/$outroId.mp4"))
        val antesAlvo = alvo.readBytes()
        val antesOutro = outro.readBytes()
        val registro = Midia(outroId, "Outro", "", Estado.Disponivel, arquivo = outro.name, formato = "mp4", tamanho = outro.length())
        // Estado persistido depois da retirada do registro, antes de apagar o arquivo.
        Registros(File(raiz, "registros.json")).gravar(listOf(registro), emptyList())

        val biblioteca = Biblioteca(app, raiz)
        kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }
        val porId = biblioteca.midias.value.associateBy { it.id }
        assertEquals(registro, porId[outroId])
        assertEquals(TituloRecuperado, porId[id]?.titulo)
        assertEquals(Estado.Disponivel, porId[id]?.estado)
        assertTrue(antesAlvo.contentEquals(alvo.readBytes()))
        assertTrue(antesOutro.contentEquals(outro.readBytes()))
    }

    @Test
    fun repetirPublicacaoInterrompidaReutilizaArquivoValidado() {
        val pendente = amostra("sintetico.mp3", File(raiz, "pendentes/$id.mp3"))
        val copia = pendente.inputStream().use(::hashDe)
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(listOf(Midia(id, "mediaflow-repetir-${System.nanoTime()}", "https://example.invalid/audio.mp3",
            Estado.Interrompido, formato = "mp3", audio = true, opcao = "original", pendente = pendente.name)), emptyList())
        val biblioteca = Biblioteca(app, raiz)
        kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }
        val armazem = ArmazemProjeto(app.contentResolver)
        try {
            biblioteca.repetir(id)
            biblioteca.repetir(id)
            assertEquals(Estado.Pendente, biblioteca.midias.value.single().estado)
            kotlinx.coroutines.runBlocking { biblioteca.executarFila() }
            val pronta = biblioteca.midias.value.single()
            assertEquals(Estado.Disponivel, pronta.estado)
            assertEquals(copia, armazem.ler(pronta.local).use(::hashDe))
            assertEquals(copia.sha256, pronta.sha256)
            assertFalse(pendente.exists())
            assertEquals(pronta, (registros.ler() as Registros.Leitura.Lida).midias.single())
        } finally {
            biblioteca.midias.value.filter { it.externa }.forEach { armazem.apagar(it.local) }
        }
    }

    @Test
    fun recuperacaoLiberaDocumentoMediaStoreAindaPendente() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("mediaflow-pendente-${System.nanoTime()}.mp3", "audio/mpeg")
        val uri = android.net.Uri.parse(local.documento)
        try {
            val pendente = amostra("sintetico.mp3", File(raiz, "pendentes/$id.mp3"))
            val copia = pendente.inputStream().use(::hashDe)
            // Simula interrupção depois da escrita, antes de liberar IS_PENDING.
            pendente.inputStream().use { entrada -> app.contentResolver.openOutputStream(uri, "w")!!.use { entrada.copyTo(it) } }
            fun pendenteNoSistema() = app.contentResolver.query(uri, arrayOf("is_pending"), null, null, null)!!.use {
                assertTrue(it.moveToFirst()); it.getInt(0)
            }
            assertEquals(1, pendenteNoSistema())
            Registros(File(raiz, "registros.json")).gravar(listOf(Midia(id, "Pendente", "https://example.invalid/a.mp3",
                Estado.Processando, arquivo = local.nome, documento = local.documento, formato = "mp3", audio = true,
                sha256 = copia.sha256, pendente = pendente.name, tamanho = copia.bytes)), emptyList())
            val biblioteca = Biblioteca(app, raiz)
            kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }
            val pronta = biblioteca.midias.value.single()
            assertEquals(Estado.Disponivel, pronta.estado)
            assertEquals(local.documento, pronta.documento)
            assertEquals(0, pendenteNoSistema())
            assertEquals(copia, armazem.ler(pronta.local).use(::hashDe))
            assertFalse(pendente.exists())
        } finally {
            armazem.apagar(local)
        }
    }

    @Test
    fun repetirComDocumentoInacessivelNaoPublicaUmaSegundaCopia() {
        val pendente = amostra("sintetico.mp3", File(raiz, "pendentes/$id.mp3"))
        val copia = pendente.inputStream().use(::hashDe)
        val documento = "content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2Fteste.mp3"
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(listOf(Midia(id, "mediaflow-inacessivel-${System.nanoTime()}", "https://example.invalid/a.mp3",
            Estado.Interrompido, arquivo = "teste.mp3", documento = documento, formato = "mp3", audio = true,
            sha256 = copia.sha256, pendente = pendente.name, tamanho = copia.bytes)), emptyList())
        val biblioteca = Biblioteca(app, raiz)
        kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }
        try {
            biblioteca.repetir(id)
            kotlinx.coroutines.runBlocking { biblioteca.executarFila() }
            val item = biblioteca.midias.value.single()
            assertEquals(documento, item.documento)
            assertFalse(item.estado == Estado.Disponivel)
            assertEquals(copia, pendente.inputStream().use(::hashDe))
        } finally {
            biblioteca.midias.value.filter { it.externa && it.documento != documento }.forEach { ArmazemProjeto(app.contentResolver).apagar(it.local) }
        }
    }

    @Test
    fun publicacaoExternaConfirmadaAposInterrupcaoLiberaCopiaPendente() {
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("mediaflow-recuperacao-${System.nanoTime()}.mp3", "audio/mpeg")
        try {
            val pendente = amostra("sintetico.mp3", File(raiz, "pendentes/$id.mp3"))
            val copia = pendente.inputStream().use(::hashDe)
            pendente.inputStream().use { entrada -> armazem.escrever(local).use { entrada.copyTo(it) } }
            val registro = Midia(id, "Publicação interrompida", "", Estado.Processando,
                arquivo = local.nome, documento = local.documento, formato = "mp3", audio = true,
                sha256 = copia.sha256, pendente = pendente.name, tamanho = copia.bytes)
            val registros = Registros(File(raiz, "registros.json"))
            registros.gravar(listOf(registro), emptyList())

            val biblioteca = Biblioteca(app, raiz)
            kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }

            val pronta = biblioteca.midias.value.single()
            assertEquals(Estado.Disponivel, pronta.estado)
            assertEquals(copia, armazem.ler(local).use(::hashDe))
            assertEquals("", pronta.pendente)
            assertFalse(pendente.exists())
            assertEquals(pronta, (registros.ler() as Registros.Leitura.Lida).midias.single())
        } finally {
            armazem.apagar(local)
        }
    }

    @Test
    fun publicacaoExternaIncompletaNaoApagaCopiaPendenteValida() {
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("mediaflow-parcial-${System.nanoTime()}.mp3", "audio/mpeg")
        try {
            val pendente = amostra("sintetico.mp3", File(raiz, "pendentes/$id.mp3"))
            val copia = pendente.inputStream().use(::hashDe)
            armazem.escrever(local).use { it.write(byteArrayOf(1, 2, 3)) }
            Registros(File(raiz, "registros.json")).gravar(listOf(Midia(id, "Parcial", "", Estado.Processando,
                arquivo = local.nome, documento = local.documento, formato = "mp3", audio = true,
                sha256 = copia.sha256, pendente = pendente.name)), emptyList())

            val biblioteca = Biblioteca(app, raiz)
            kotlinx.coroutines.runBlocking { biblioteca.aguardarRecuperacao() }

            val item = biblioteca.midias.value.single()
            assertEquals(Estado.Interrompido, item.estado)
            assertEquals("", item.documento)
            assertEquals(pendente.name, item.pendente)
            assertEquals(copia, pendente.inputStream().use(::hashDe))
            assertFalse(armazem.existe(local))
        } finally {
            if (armazem.existe(local)) armazem.apagar(local)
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
