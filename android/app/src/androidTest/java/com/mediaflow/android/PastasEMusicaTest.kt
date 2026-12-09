package com.mediaflow.android

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.DownloadBloqueado
import com.mediaflow.android.armazenamento.PastaInacessivel
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Opcao

/**
 * Pasta de downloads, entrega de arquivos a outros apps e sessão de música, no
 * Android real. Usa uma biblioteca própria em `cache/` e preferências próprias.
 */
@RunWith(AndroidJUnit4::class)
class PastasEMusicaTest {
    private val instrumentacao = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentacao.targetContext.applicationContext as Application
    // Preferências próprias do teste: as do app não são lidas nem alteradas.
    private val nomePreferencias = "teste-${System.nanoTime()}"
    private val preferencias = app.getSharedPreferences(nomePreferencias, 0)
    private lateinit var raiz: File
    private val id = "6f1d2c3b-4a59-4e8f-9b7a-1c2d3e4f5a60"

    // Árvore do provedor do sistema que o app nunca recebeu: sem permissão persistida.
    private val arvoreSemPermissao = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
    private val documentoSemPermissao =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fa.mp3"

    @Before
    fun preparar() {
        raiz = File(app.cacheDir, "teste-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun limpar() {
        raiz.deleteRecursively()
        app.deleteSharedPreferences(nomePreferencias)
    }

    private fun aguardar(descricao: String, condicao: () -> Boolean) {
        val limite = System.currentTimeMillis() + 10_000
        while (!condicao()) {
            check(System.currentTimeMillis() < limite) { "Tempo esgotado: $descricao" }
            Thread.sleep(50)
        }
    }

    @Test
    fun registroEmPastaSemAcessoFicaIndisponivelSemSerApagado() {
        val externa = Midia(
            id, "Faixa externa", "https://exemplo.org/a.mp3", Estado.Disponivel, arquivo = "a.mp3", formato = "mp3",
            tamanho = 10, audio = true, documento = documentoSemPermissao, sha256 = "a".repeat(64),
        )
        Registros(File(raiz, "registros.json")).gravar(listOf(externa), emptyList())

        val biblioteca = Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias)
        aguardar("revalidação") { id in biblioteca.indisponibilidade.value }

        val item = biblioteca.midias.value.single()
        assertEquals(Estado.Disponivel, item.estado)          // o registro continua: o arquivo pode voltar
        assertEquals(documentoSemPermissao, item.documento)
        assertFalse(biblioteca.acessivel(item))
        assertTrue(biblioteca.indisponibilidade.value.getValue(id).contains("acesso"))
    }

    @Test
    fun limparHistoricoPreservaPublicacaoExternaAindaNaoConferida() {
        val externa = Midia(id, "Faixa externa", "https://exemplo.org/a.mp3", Estado.Interrompido,
            arquivo = "a.mp3", formato = "mp3", documento = documentoSemPermissao, sha256 = "a".repeat(64))
        val semArquivo = Midia(java.util.UUID.randomUUID().toString(), "Falha", "", Estado.Falhou)
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(listOf(externa, semArquivo), emptyList())
        val biblioteca = Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias)
        runBlocking { biblioteca.aguardarRecuperacao() }
        val antes = biblioteca.midias.value.first { it.id == id }

        biblioteca.limparHistorico()

        assertEquals(listOf(antes), biblioteca.midias.value)
        assertEquals(listOf(antes), (registros.ler() as Registros.Leitura.Lida).midias)
    }

    @Test
    fun pastaSemAcessoBloqueiaDownloadsSemVoltarParaAPadrao() {
        preferencias.edit().putString("pasta_downloads", arvoreSemPermissao.toString()).commit()
        val biblioteca = Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias)
        aguardar("conferência de acesso") { biblioteca.inicializada.value }

        assertEquals(Acesso.NaoAutorizado, biblioteca.pasta.value.acesso)
        assertFalse(biblioteca.pasta.value.utilizavel)

        assertEquals(Bloqueio.AcessoRevogado, biblioteca.pasta.value.bloqueio)
        // Nenhuma tarefa nova é aceita para uma pasta sem acesso.
        val erro = assertThrows(DownloadBloqueado::class.java) {
            biblioteca.adicionar(Consulta("https://exemplo.invalid/a.mp4", "A", "Link direto", opcoes = emptyList()), Opcao("original", "mp4"))
        }
        assertEquals(PastaInacessivel, erro.message)
        assertTrue(biblioteca.midias.value.isEmpty())

        // Uma tarefa que já estava na fila espera, sem cair na pasta padrão.
        val pendente = Midia("7f1d2c3b-4a59-4e8f-9b7a-1c2d3e4f5a60", "A", "https://exemplo.invalid/a.mp4", Estado.Pendente, opcao = "original")
        Registros(File(raiz, "registros.json")).gravar(listOf(pendente), emptyList())
        val reaberta = Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias)
        runBlocking { reaberta.executarFila() }

        val tarefa = reaberta.midias.value.single()
        assertEquals(Estado.Pendente, tarefa.estado)
        assertEquals("", tarefa.documento)
        assertEquals("", tarefa.arquivo)
        assertTrue(File(raiz, "midia").listFiles().orEmpty().isEmpty())   // nada caiu na pasta padrão
        assertEquals(arvoreSemPermissao.toString(), preferencias.getString("pasta_downloads", null))
    }

    @Test
    fun midiaDaPastaPadraoSaiPorContentUriComMimeCorreto() {
        val midia = Midia(id, "Vídeo", "https://exemplo.org/v.mp4", Estado.Disponivel, arquivo = "$id.mp4", formato = "mp4")
        // Só o mapeamento do FileProvider; o arquivo não precisa existir.
        val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.arquivos", File(app.filesDir, "midia/$id.mp4"))
        assertEquals("content", uri.scheme)
        assertEquals("${app.packageName}.arquivos", uri.authority)
        assertEquals("video/mp4", midia.mime)
        assertEquals("audio/mpeg", midia.copy(formato = "mp3", audio = true).mime)

        val abrir = Intent(Intent.ACTION_VIEW).setDataAndType(uri, midia.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertTrue(abrir.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertFalse(abrir.data.toString().startsWith("file:"))
    }

    @Test
    fun sessaoDeMusicaIgnoraEnderecosEnviadosDeFora() {
        val token = SessionToken(app, ComponentName(app, ServicoMusica::class.java))
        val futuro = MediaController.Builder(app, token).buildAsync()
        val controle = futuro.get(10, TimeUnit.SECONDS)
        try {
            fun noPrincipal(acao: () -> Unit) = instrumentacao.runOnMainSync(acao)
            assertTrue(controle.isConnected)
            noPrincipal {
                controle.setMediaItems(
                    listOf(
                        // Arquivo qualquer do aparelho, com identificador que não existe na biblioteca.
                        MediaItem.Builder().setMediaId("nao-existe").setUri("file:///sdcard/Music/qualquer.mp3").build(),
                        MediaItem.Builder().setMediaId("").setUri("https://exemplo.org/x.mp3").build(),
                    ),
                )
                controle.prepare()
            }
            Thread.sleep(500)
            var quantidade = -1
            noPrincipal { quantidade = controle.mediaItemCount }
            assertEquals(0, quantidade)
        } finally {
            instrumentacao.runOnMainSync { MediaController.releaseFuture(futuro) }
        }
    }
}
