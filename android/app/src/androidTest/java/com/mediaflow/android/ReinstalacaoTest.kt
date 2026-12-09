package com.mediaflow.android

import android.app.Application
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.SituacaoRecuperacao
import com.mediaflow.android.biblioteca.lerManifesto
import com.mediaflow.android.biblioteca.prepararManifesto
import com.mediaflow.android.biblioteca.salvarBackupCompartilhado

/** Ensaio em dois estágios, exclusivamente em perfil Android descartável. */
@RunWith(AndroidJUnit4::class)
class ReinstalacaoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as Application
    private val id = "e9ea3a3e-4333-4222-8111-987654321000"

    private fun exigirEstagio(esperado: String) {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        assumeTrue(InstrumentationRegistry.getArguments().getString("reinstalacao") == esperado)
        check(Process.myUid() / 100000 > 0) { "Use somente um perfil Android descartável." }
    }

    @Test fun preparar() = runBlocking {
        exigirEstagio("preparar")
        val dados = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("ensaio-reinstalacao.mp3", "audio/mpeg")
        armazem.escrever(local).use { it.write(dados) }
        val copia = dados.inputStream().use(::hashDe)
        val midia = Midia(id, "Título histórico de ensaio", "https://youtu.be/abcdefghijk",
            Estado.Disponivel, arquivo = local.nome, documento = local.documento, formato = "mp3",
            audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
        val org = OrganizacaoBiblioteca().criar(listOf(midia), listOf(id), "Coleção histórica")
        val manifesto = prepararManifesto(listOf(midia), org)
        Registros(app.filesDir.resolve("registros.json")).gravar(listOf(midia), emptyList(), org)
        val nome = salvarBackupCompartilhado(app.contentResolver, manifesto)
        assertTrue(nome.endsWith(".json"))
        assertEquals(copia, armazem.ler(local).use(::hashDe))
        println("BACKUP_REINSTALACAO=$nome")
    }

    @Test fun recuperar() = runBlocking {
        exigirEstagio("recuperar")
        val args = InstrumentationRegistry.getArguments()
        val arvore = Uri.parse(requireNotNull(args.getString("arvore_reinstalacao")))
        val nome = requireNotNull(args.getString("backup_reinstalacao"))
        val resolver = app.contentResolver
        assertFalse(app.filesDir.resolve("registros.json").exists())
        assertTrue(resolver.persistedUriPermissions.any { it.uri == arvore && it.isReadPermission })
        val raiz = DocumentsContract.getTreeDocumentId(arvore)
        fun filho(pai: String, nome: String): String {
            val colunas = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            return requireNotNull(resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(arvore, pai), colunas, null, null, null)).use { c ->
                var achado: String? = null
                while (c.moveToNext()) if (c.getString(1) == nome) achado = c.getString(0)
                requireNotNull(achado) { "Documento ausente: $nome" }
            }
        }
        val backup = DocumentsContract.buildDocumentUriUsingTree(arvore, filho(filho(raiz, "Backups"), nome))
        val manifesto = requireNotNull(resolver.openInputStream(backup)).use(::lerManifesto)
        assertEquals(id, manifesto.midias.single().id)
        val perfil = app.filesDir.resolve("ensaio-recuperado").apply { mkdirs() }
        val biblioteca = Biblioteca(app, perfil, preferencias = app.getSharedPreferences("ensaio-recuperado", 0), apresentacao = aceiteDeTeste(app, perfil))
        biblioteca.aguardarRecuperacao()
        assertTrue(biblioteca.midias.value.isEmpty())
        val busca = biblioteca.buscarRecuperacao(manifesto, listOf(arvore), false)
        assertEquals(SituacaoRecuperacao.Recuperavel, busca.candidatos.single().situacao)
        assertEquals(1, biblioteca.aplicarRecuperacao(busca, setOf(id)))
        val midia = biblioteca.midias.value.single()
        assertEquals("Título histórico de ensaio", midia.titulo)
        assertEquals("Coleção histórica", biblioteca.organizacao.value.colecao(midia)!!.nome)
        assertTrue(midia.vinculoRecuperado)
        assertEquals(midia.sha256, requireNotNull(resolver.openInputStream(Uri.parse(midia.documento))).use(::hashDe).sha256)
    }
}
