package com.mediaflow.android

import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.mediaflow.android.armazenamento.Armazem
import com.mediaflow.android.armazenamento.ArmazemInterno
import com.mediaflow.android.armazenamento.DiarioMigracao
import com.mediaflow.android.armazenamento.ItemMigracao
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.armazenamento.migrar
import com.mediaflow.android.armazenamento.nomeDocumento
import com.mediaflow.android.armazenamento.recuperarMigracao
import com.mediaflow.android.motor.ErroMidia

/** Transferência da biblioteca entre pastas, com dados sintéticos em pastas temporárias. */
class MigracaoTest {
    private lateinit var raiz: File
    private lateinit var origem: File
    private lateinit var destino: File
    private lateinit var diario: DiarioMigracao

    @Before
    fun preparar() {
        raiz = Files.createTempDirectory("migracao").toFile()
        origem = File(raiz, "origem").apply { mkdirs() }
        destino = File(raiz, "destino").apply { mkdirs() }
        diario = DiarioMigracao(File(raiz, "migracao.json"))
    }

    @After
    fun limpar() {
        raiz.deleteRecursively()
    }

    private fun midia(nome: String, bytes: ByteArray): ItemMigracao {
        File(origem, nome).writeBytes(bytes)
        val sha = hashDe(bytes.inputStream()).sha256
        return ItemMigracao(nome.substringBefore('.'), nome, "audio/mpeg", Local(nome), sha)
    }

    /** Pasta de destino que falha depois de [limite] bytes ou grava bytes trocados. */
    private class Instavel(pasta: File, private val limite: Long = Long.MAX_VALUE, private val corromper: Boolean = false) : Armazem {
        private val interno = ArmazemInterno(pasta)
        val criados = mutableListOf<Local>()
        override fun criar(nome: String, mime: String) = interno.criar(nome, mime).also { criados += it }
        override fun escrever(local: Local): OutputStream = object : FilterOutputStream(interno.escrever(local)) {
            var escritos = 0L
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (escritos + len > limite) throw IOException("ENOSPC (simulado)")
                escritos += len
                if (corromper) out.write(ByteArray(len) { 7 }, 0, len) else out.write(b, off, len)
            }
        }
        override fun ler(local: Local): InputStream = interno.ler(local)
        override fun apagar(local: Local) = interno.apagar(local)
        override fun existe(local: Local) = interno.existe(local)
        override fun contem(local: Local) = false
    }

    @Test
    fun `transfere conferindo e so entao remove os originais`() {
        val itens = listOf(midia("a.mp3", ByteArray(300_000) { it.toByte() }), midia("b.mp3", ByteArray(10) { 1 }))
        val registros = itens.associate { it.id to it.origem }.toMutableMap()
        val resultado = migrar(
            itens, { ArmazemInterno(origem) }, ArmazemInterno(destino), diario, "destino", removerOriginais = true,
            aoMover = { item, local, _ ->
                // Quando o registro muda, a cópia já foi relida e conferida e o original ainda existe.
                assertTrue(File(origem, item.origem.nome).isFile)
                registros[item.id] = local
            },
        )
        assertTrue(resultado.completa)
        assertEquals(2, resultado.transferidos)
        itens.forEach { item ->
            val copia = File(destino, registros.getValue(item.id).nome)
            assertEquals(item.sha256, copia.inputStream().use(::hashDe).sha256)
            assertFalse(File(origem, item.origem.nome).exists())
        }
        assertFalse(diario.existe)
    }

    @Test
    fun `nao sobrescreve arquivo existente no destino`() {
        File(destino, "a.mp3").writeText("do usuário")
        val item = midia("a.mp3", byteArrayOf(1, 2, 3))
        var novo: Local? = null
        migrar(listOf(item), { ArmazemInterno(origem) }, ArmazemInterno(destino), diario, "d", false, { _, local, _ -> novo = local })
        assertEquals("do usuário", File(destino, "a.mp3").readText())
        assertEquals("a-1.mp3", novo!!.nome)
        assertTrue(File(origem, "a.mp3").isFile)   // sem autorização, o original fica
    }

    @Test
    fun `falta de espaco no meio preserva originais e apaga a copia parcial`() {
        val itens = listOf(midia("a.mp3", ByteArray(1_000) { 1 }), midia("b.mp3", ByteArray(600_000) { 2 }))
        val pasta = Instavel(destino, limite = 300_000)
        val movidos = mutableListOf<String>()
        val resultado = migrar(itens, { ArmazemInterno(origem) }, pasta, diario, "d", true, { item, _, _ -> movidos += item.id })
        assertEquals(1, resultado.transferidos)
        assertNotNull(resultado.falha)
        assertEquals(listOf("a"), movidos)
        assertTrue(File(origem, "b.mp3").isFile)            // original do item que falhou intacto
        assertFalse(File(destino, pasta.criados.last().nome).exists())  // cópia parcial apagada
        // O diário fica com o item concluído, para a retomada saber onde parou.
        assertEquals(listOf("a"), diario.ler()!!.itens.map { it.id })
    }

    @Test
    fun `copia corrompida e detectada pelo SHA-256`() {
        val item = midia("a.mp3", ByteArray(1_000) { it.toByte() })
        val pasta = Instavel(destino, corromper = true)
        val resultado = migrar(listOf(item), { ArmazemInterno(origem) }, pasta, diario, "d", true, { _, _, _ -> error("não deveria mover") })
        assertEquals(0, resultado.transferidos)
        assertTrue(resultado.falha!!.contains("SHA-256"))
        assertTrue(File(origem, "a.mp3").isFile)
        assertTrue(destino.listFiles()!!.isEmpty())
    }

    @Test
    fun `original diferente do registrado nao e transferido`() {
        val item = midia("a.mp3", byteArrayOf(1, 2, 3))
        File(origem, "a.mp3").writeBytes(byteArrayOf(9, 9, 9))   // alterado fora do app depois do registro
        val resultado = migrar(listOf(item), { ArmazemInterno(origem) }, ArmazemInterno(destino), diario, "d", true, { _, _, _ -> })
        assertEquals(0, resultado.transferidos)
        assertArrayEquals(byteArrayOf(9, 9, 9), File(origem, "a.mp3").readBytes())
        assertTrue(destino.listFiles()!!.isEmpty())
    }

    @Test
    fun `falha ao gravar o registro desfaz a copia e mantem o original`() {
        val item = midia("a.mp3", byteArrayOf(1, 2, 3))
        val resultado = migrar(listOf(item), { ArmazemInterno(origem) }, ArmazemInterno(destino), diario, "d", true,
            { _, _, _ -> throw ErroMidia("Não foi possível gravar a biblioteca.") })
        assertEquals(0, resultado.transferidos)
        assertTrue(File(origem, "a.mp3").isFile)
        assertTrue(destino.listFiles()!!.isEmpty())
    }

    /** Pasta de teste que aceita locais marcados com o nome do lado em `documento`. */
    private class Lado(private val pasta: File) : Armazem {
        override fun criar(nome: String, mime: String) = error("não usado")
        override fun escrever(local: Local): OutputStream = error("não usado")
        override fun ler(local: Local): InputStream = File(pasta, local.nome).inputStream()
        override fun apagar(local: Local) = File(pasta, local.nome).delete()
        override fun existe(local: Local) = File(pasta, local.nome).isFile
        override fun contem(local: Local) = true
    }

    @Test
    fun `recuperacao decide pelo que o registro aponta`() {
        File(origem, "copiando.mp3").writeText("original 1")
        File(destino, "copiando.mp3").writeText("parcial")
        File(origem, "movido.mp3").writeText("original 2")
        File(destino, "movido.mp3").writeText("original 2")
        File(origem, "ja-no-registro.mp3").writeText("original 3")
        File(destino, "ja-no-registro.mp3").writeText("original 3")
        fun o(nome: String) = Local(nome, "content://origem/$nome")
        fun d(nome: String) = Local(nome, "content://destino/$nome")
        diario.gravar(DiarioMigracao.Estado("d", removerOriginais = true, total = 3, itens = listOf(
            DiarioMigracao.Item("1", DiarioMigracao.Passo.Copiando, o("copiando.mp3"), d("copiando.mp3")),
            DiarioMigracao.Item("2", DiarioMigracao.Passo.Movido, o("movido.mp3"), d("movido.mp3")),
            // Encerrado entre a gravação do registro e a do diário.
            DiarioMigracao.Item("3", DiarioMigracao.Passo.Copiando, o("ja-no-registro.mp3"), d("ja-no-registro.mp3")),
        )))
        val registros = mapOf("1" to o("copiando.mp3"), "2" to d("movido.mp3"), "3" to d("ja-no-registro.mp3"))
        val estado = recuperarMigracao(diario, registros::get) { local ->
            if (local.documento.startsWith("content://origem")) Lado(origem) else Lado(destino)
        }
        assertNotNull(estado)
        assertFalse(diario.existe)
        // Item 1: o registro continua no original; a cópia criada pelo MediaFlow sai.
        assertTrue(File(origem, "copiando.mp3").isFile)
        assertFalse(File(destino, "copiando.mp3").exists())
        // Item 2: já movido, com remoção autorizada; o original sai e a cópia fica.
        assertFalse(File(origem, "movido.mp3").exists())
        assertTrue(File(destino, "movido.mp3").isFile)
        // Item 3: o diário dizia "copiando", mas o registro já estava na cópia: nada da cópia é apagado.
        assertTrue(File(destino, "ja-no-registro.mp3").isFile)
    }

    @Test
    fun `sem diario nao ha recuperacao`() {
        assertNull(recuperarMigracao(diario, { null }, { null }))
    }

    @Test
    fun `nomes de documento sao legiveis e seguros`() {
        assertEquals("Aula 1 - introdução.mp3", nomeDocumento("Aula 1: introdução", "mp3"))
        assertEquals("'Caminandes 2 - Gran Dillama' - Curta.mp4", nomeDocumento("\"Caminandes 2: Gran Dillama\" - Curta", "mp4"))
        assertEquals("Por que 10-30 AC-DC.mp3", nomeDocumento("Por que? 10:30 <AC/DC>", "mp3"))
        assertEquals("duas linhas.mp3", nomeDocumento("duas\nlinhas", "mp3"))
        assertEquals("Mídia.mp4", nomeDocumento("???", "mp4"))
        assertEquals("a-b-c.mp4", nomeDocumento("a/b\\c", "mp4"))
        assertEquals("Mídia.mp4", nomeDocumento("  ..  ", "mp4"))
        assertEquals("arquivo.mp3", nomeDocumento("arquivo.mp3", "mp3"))
        assertEquals(124, nomeDocumento("x".repeat(300), "mp4").length)
    }
}
