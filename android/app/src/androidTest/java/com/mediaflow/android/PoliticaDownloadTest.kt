package com.mediaflow.android

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Política de downloads na camada de execução, com chamadas diretas à
 * Biblioteca (sem interface). Biblioteca e preferências próprias em `cache/`;
 * os dados do app não são tocados. O teste do MediaStore grava e apaga só
 * arquivos sintéticos que ele mesmo cria em Download/MediaFlow.
 */
@RunWith(AndroidJUnit4::class)
class PoliticaDownloadTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private lateinit var raiz: File
    private lateinit var nomePreferencias: String
    private lateinit var preferencias: SharedPreferences
    private val consulta = Consulta("https://exemplo.invalid/a.mp4", "A", "Link direto", opcoes = emptyList())
    private val opcao = Opcao("original", "mp4")
    private val arvore = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FOutra"

    @Before
    fun preparar() {
        raiz = File(app.cacheDir, "politica-${System.nanoTime()}").apply { mkdirs() }
        nomePreferencias = "politica-${System.nanoTime()}"
        preferencias = app.getSharedPreferences(nomePreferencias, Context.MODE_PRIVATE)
    }

    @After
    fun limpar() {
        raiz.deleteRecursively()
        app.deleteSharedPreferences(nomePreferencias)
    }

    /** Só as consultas ao Android sobre acesso podem ser substituídas; o resto é a Biblioteca real. */
    private fun biblioteca(prefs: SharedPreferences = preferencias, pasta: Acesso? = null, projeto: Acesso? = null) =
        Biblioteca(
            app, raiz, preferencias = prefs, apresentacao = aceiteDeTeste(app, raiz),
            acessoDaPasta = pasta?.let { a -> { _: Uri -> a } } ?: { acessoDaArvore(app, it) },
            acessoAoProjeto = projeto?.let { a -> { a } } ?: { acessoDoProjeto(app) },
        )

    private fun semTransferencia() {
        listOf("trabalhos", "pendentes", "midia").forEach { assertTrue(it, File(raiz, it).listFiles().orEmpty().isEmpty()) }
    }

    private fun aguardar(condicao: () -> Boolean) {
        val limite = System.currentTimeMillis() + 10_000
        while (!condicao()) {
            check(System.currentTimeMillis() < limite) { "tempo esgotado" }
            Thread.sleep(50)
        }
    }

    @Test
    fun instalacaoNovaUsaAPastaDoMediaFlowSemPedirNada() {
        val b = biblioteca()
        aguardar { b.inicializada.value }
        assertEquals(Destino.Projeto, b.destinoConfigurado())
        assertEquals(null, b.bloqueioAtual())                 // Android 10+: não há permissão a pedir
        assertEquals("Pasta do MediaFlow", b.pasta.value.nome)
        b.adicionar(consulta, opcao)
        assertEquals(1, b.midias.value.size)
    }

    @Test
    fun android8e9SemPermissaoNaoCriamNemExecutamTarefas() {
        val pendente = Midia("11111111-2222-4333-8444-555555555555", "Pendente", "https://exemplo.invalid/p.mp4", Estado.Pendente, opcao = "original")
        val falha = Midia("21111111-2222-4333-8444-555555555555", "Falha", "https://exemplo.invalid/f.mp4", Estado.Falhou, opcao = "original", erro = "x")
        Registros(File(raiz, "registros.json")).gravar(listOf(pendente, falha), emptyList())
        val b = biblioteca(projeto = Acesso.NaoAutorizado)
        assertEquals(Bloqueio.SemPermissao, b.bloqueioAtual())

        val erro = assertThrows(DownloadBloqueado::class.java) { b.adicionar(consulta, opcao) }
        assertEquals(ArmazenamentoNaoAutorizado, erro.message)
        val item = ItemPlaylist(1, "v1", "Vídeo", 10, "", true)
        val playlist = ConsultaPlaylist("https://www.youtube.com/playlist?list=PL", "Lista", "", 1, false, listOf(item))
        assertThrows(DownloadBloqueado::class.java) { b.adicionarPlaylist(playlist, listOf(item), "mp3", false) }
        assertThrows(DownloadBloqueado::class.java) { b.repetir(falha.id) }
        runBlocking { b.executarFila() }
        assertEquals(Estado.Pendente, b.midias.value.first { it.id == pendente.id }.estado)
        assertEquals(2, b.midias.value.size)
        semTransferencia()

        // Com a permissão concedida, a fila volta a rodar (e falha pelo host inexistente, sem rede).
        val liberada = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { liberada.executarFila() }
        assertEquals(Estado.Falhou, liberada.midias.value.first { it.id == pendente.id }.estado)
    }

    @Test
    fun pastaEscolhidaSemPermissaoPersistidaNaoLiberaNemVoltaSozinhaParaAPastaDoMediaFlow() {
        preferencias.edit().putString("pasta_downloads", arvore).commit()
        val b = biblioteca()
        assertEquals(Bloqueio.AcessoRevogado, b.bloqueioAtual())
        assertThrows(DownloadBloqueado::class.java) { b.adicionar(consulta, opcao) }
        assertEquals(arvore, preferencias.getString("pasta_downloads", null))
        assertEquals(Bloqueio.Indisponivel, biblioteca(pasta = Acesso.Indisponivel).bloqueioAtual())
        assertEquals(null, biblioteca(pasta = Acesso.Autorizado).bloqueioAtual())
    }

    @Test
    fun voltarParaAPastaDoMediaFlowETrocaExplicita() {
        preferencias.edit().putString("pasta_downloads", arvore).commit()
        val b = biblioteca(pasta = Acesso.Autorizado)
        runBlocking { b.mudarPasta(Destino.Projeto, transferir = false, removerOriginais = false) }
        assertEquals(Destino.Projeto, b.destinoConfigurado())
        assertFalse(preferencias.contains("pasta_downloads"))
    }

    @Test
    fun falhaAoGravarAPastaEscolhidaMantemAPastaAnterior() {
        val b = biblioteca(PreferenciasSemGravacao(preferencias), pasta = Acesso.Autorizado)
        val erro = assertThrows(ErroMidia::class.java) {
            runBlocking { b.mudarPasta(Destino.Pasta(Uri.parse(arvore)), transferir = false, removerOriginais = false) }
        }
        assertEquals(FalhaAoGravarAutorizacao, erro.message)
        assertEquals(Destino.Projeto, biblioteca().destinoConfigurado())
    }

    @Test
    fun atualizacaoDa053PassaAUsarAPastaDoMediaFlowEPreservaMidiasAntigas() {
        val id = "31111111-2222-4333-8444-555555555555"
        File(raiz, "midia").mkdirs()
        InstrumentationRegistry.getInstrumentation().context.assets.open("sintetico.mp3").use { e ->
            File(raiz, "midia/$id.mp3").outputStream().use { e.copyTo(it) }
        }
        val antiga = Midia(id, "Áudio", "https://exemplo.org/a.mp3", Estado.Disponivel, arquivo = "$id.mp3", formato = "mp3", audio = true)
        Registros(File(raiz, "registros.json")).gravar(listOf(antiga), emptyList())
        preferencias.edit().putString("destino_confirmado", "padrao").putInt("politica_destino", 1).commit()
        val b = biblioteca()
        aguardar { b.inicializada.value }
        assertEquals(Destino.Projeto, b.destinoConfigurado())
        assertEquals(null, b.bloqueioAtual())
        assertTrue(b.acessivel(b.midias.value.single()))
        assertTrue(File(raiz, "midia/$id.mp3").isFile)
        assertFalse(preferencias.contains("destino_confirmado"))
        // A mídia antiga está fora da pasta atual e pode ser trazida por escolha do usuário.
        assertEquals(1, runBlocking { b.arquivosForaDaPasta() })
    }

    @Test
    fun pastaDoMediaFlowGravaSemSobrescreverEmCadaVersaoDoAndroid() {
        val armazem = ArmazemProjeto(app.contentResolver)
        val nome = "mediaflow-teste-${System.nanoTime()}.mp3"
        val dados = ByteArray(4_096) { it.toByte() }
        val primeiro = armazem.criar(nome, "audio/mpeg")
        armazem.escrever(primeiro).use { it.write(dados) }
        val segundo = armazem.criar(nome, "audio/mpeg")
        armazem.escrever(segundo).use { it.write(byteArrayOf(1, 2, 3)) }
        try {
            val prefixo = if (Build.VERSION.SDK_INT >= 29) "content://media/" else "file://"
            assertTrue(primeiro.documento.startsWith(prefixo))
            assertTrue(segundo.documento.startsWith(prefixo))
            // O MediaStore ou a reserva de um nome livre preserva os dois arquivos.
            assertNotEquals(armazem.atualizado(primeiro).nome, armazem.atualizado(segundo).nome)
            assertArrayEquals(dados, armazem.ler(primeiro).use { it.readBytes() })
            assertArrayEquals(byteArrayOf(1, 2, 3), armazem.ler(segundo).use { it.readBytes() })
            assertTrue(armazem.existe(primeiro))
            assertTrue(armazem.contem(primeiro))
        } finally {
            assertTrue(armazem.apagar(primeiro))
            armazem.apagar(segundo)
        }
        assertFalse(armazem.existe(primeiro))
    }
}

/** Preferências em que toda gravação síncrona falha, como num disco cheio. */
private class PreferenciasSemGravacao(private val real: SharedPreferences) : SharedPreferences by real {
    override fun edit(): SharedPreferences.Editor = Editor(real.edit())

    private class Editor(private val real: SharedPreferences.Editor) : SharedPreferences.Editor by real {
        override fun putString(key: String?, value: String?) = apply { real.putString(key, value) }
        override fun putInt(key: String?, value: Int) = apply { real.putInt(key, value) }
        override fun putBoolean(key: String?, value: Boolean) = apply { real.putBoolean(key, value) }
        override fun remove(key: String?) = apply { real.remove(key) }
        override fun commit() = false
        override fun apply() = Unit
    }
}
