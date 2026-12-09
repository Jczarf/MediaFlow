package com.mediaflow.android

import android.app.Application
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.ArmazenamentoRecuperacao
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.ManifestoBiblioteca
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.PastaBackupCompartilhado
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.SituacaoRecuperacao
import com.mediaflow.android.biblioteca.chaveDocumentoPrimario
import com.mediaflow.android.biblioteca.conferirArquivos
import com.mediaflow.android.biblioteca.identidadeDocumento
import com.mediaflow.android.biblioteca.lerManifesto
import com.mediaflow.android.biblioteca.planejarRecuperacao
import com.mediaflow.android.biblioteca.prepararManifesto
import com.mediaflow.android.biblioteca.salvarBackupCompartilhado
import com.mediaflow.android.biblioteca.sincronizarDiretorio
import com.mediaflow.android.motor.ErroMidia

@RunWith(AndroidJUnit4::class)
class RecuperacaoBibliotecaTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as Application

    @Test fun aberturaConfereAlternativasLocaisEConservaArquivoComHashDivergente() = runBlocking {
        val nome = "reconciliacao-local-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val prefs = app.getSharedPreferences(nome, 0)
        try {
            val original = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
            val outro = ins.context.assets.open("sintetico-20s.mp3").use { it.readBytes() }
            val copia = original.inputStream().use(::hashDe)
            val a = UUID.randomUUID().toString()
            val b = UUID.randomUUID().toString()
            val c = UUID.randomUUID().toString()
            val pasta = File(raiz, "midia").apply { mkdirs() }
            val alternativa = File(pasta, "$a-1.mp3").apply { writeBytes(original) }
            val divergente = File(pasta, "$b.mp3").apply { writeBytes(outro) }
            val publicada = File(pasta, "$c.mp3").apply { writeBytes(original) }
            fun item(id: String, estado: Estado = Estado.Disponivel) = Midia(id, "Ensaio $id", "", estado,
                arquivo = "$id.mp3", formato = "mp3", audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
            val registros = Registros(File(raiz, "registros.json"))
            registros.gravar(listOf(item(a), item(b), item(c, Estado.Processando).copy(arquivo = "", sha256 = "")), emptyList())
            val biblioteca = Biblioteca(app, raiz, preferencias = prefs, apresentacao = aceiteDeTeste(app, raiz))
            biblioteca.aguardarRecuperacao()
            val porId = biblioteca.midias.value.associateBy { it.id }
            assertEquals(Estado.Disponivel, porId.getValue(a).estado)
            assertEquals(alternativa.name, porId.getValue(a).arquivo)
            assertEquals(Estado.Falhou, porId.getValue(b).estado)
            assertTrue(porId.getValue(b).preservada)
            assertFalse(biblioteca.acessivel(porId.getValue(b)))
            assertEquals(Estado.Disponivel, porId.getValue(c).estado)
            assertEquals(copia.sha256, porId.getValue(c).sha256)
            assertArrayEquals(original, alternativa.readBytes())
            assertArrayEquals(outro, divergente.readBytes())
            assertArrayEquals(original, publicada.readBytes())
            assertEquals(biblioteca.midias.value, (registros.ler() as Registros.Leitura.Lida).midias)
        } finally {
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }

    @Test fun reconheceArquivoRealRenomeadoNoMediaStoreSemAlterarSeusBytes() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val id = UUID.randomUUID().toString()
        val raiz = File(app.cacheDir, "recuperacao-$id").apply { mkdirs() }
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("ensaio-recuperacao-$id.mp3", "audio/mpeg")
        try {
            val dados = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
            // Tag ID3v1 exclusiva evita coincidência com outras fixtures já publicadas.
            val tag = ByteArray(128).apply { "TAG$id".toByteArray().copyInto(this) }
            val bytes = dados + tag
            armazem.escrever(local).use { it.write(bytes) }
            val copia = bytes.inputStream().use(::hashDe)
            val antiga = Midia(id, "Nome anterior", "https://youtu.be/abcdefghijk", Estado.Disponivel,
                arquivo = "nome-antigo.mp3", formato = "mp3", audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
            val manifesto = prepararManifesto(listOf(antiga), OrganizacaoBiblioteca())
            val b = Biblioteca(app, raiz, preferencias = app.getSharedPreferences("recuperacao-$id", 0), apresentacao = aceiteDeTeste(app, raiz))
            b.aguardarRecuperacao()
            val busca = b.buscarRecuperacao(manifesto, emptyList(), incluirProjeto = true)
            val candidato = busca.candidatos.single()
            assertEquals(SituacaoRecuperacao.Recuperavel, candidato.situacao)
            assertEquals(local.documento, candidato.local!!.documento)
            assertEquals(chaveDocumentoPrimario("Download/MediaFlow/${local.nome}"), ArmazenamentoRecuperacao(app).chave(local).second)
            assertEquals(copia, armazem.ler(local).use(::hashDe))
            assertTrue(b.midias.value.isEmpty())
            // Uma declaração de vídeo não pode aproveitar um arquivo somente de áudio.
            val invalida = prepararManifesto(listOf(antiga.copy(audio = false, formato = "mp4")), OrganizacaoBiblioteca())
            val buscaInvalida = b.buscarRecuperacao(invalida, emptyList(), incluirProjeto = true)
            assertTrue(buscaInvalida.inventario.inacessiveis > 0)
            assertTrue(buscaInvalida.candidatos.none { it.situacao == SituacaoRecuperacao.Recuperavel })
            assertEquals(copia, armazem.ler(local).use(::hashDe))
        } finally {
            armazem.apagar(local)
            raiz.deleteRecursively()
            app.deleteSharedPreferences("recuperacao-$id")
        }
    }

    @Test fun exportaManifestoRelidoSemSubstituirDocumentoPreexistente() = runBlocking {
        val id = UUID.randomUUID().toString()
        val raiz = File(app.cacheDir, "backup-$id").apply { mkdirs() }
        val pasta = File(app.filesDir, "diagnostico").apply { mkdirs() }
        val destino = File(pasta, "ensaio-backup-$id.json")
        check(destino.createNewFile())
        try {
            val arquivo = File(raiz, "midia/$id.mp3").apply { parentFile?.mkdirs() }
            ins.context.assets.open("sintetico.mp3").use { entrada -> arquivo.outputStream().use { entrada.copyTo(it) } }
            val copia = arquivo.inputStream().use(::hashDe)
            val midia = Midia(id, "Ensaio backup", "https://youtu.be/abcdefghijk", Estado.Disponivel,
                arquivo = arquivo.name, formato = "mp3", audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
            val org = OrganizacaoBiblioteca().criar(listOf(midia), listOf(id), "Ensaio coleção")
            Registros(File(raiz, "registros.json")).gravar(listOf(midia), emptyList(), org)
            val b = Biblioteca(app, raiz, preferencias = app.getSharedPreferences("backup-$id", 0), apresentacao = aceiteDeTeste(app, raiz))
            b.aguardarRecuperacao()
            val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.arquivos", destino)
            assertEquals(1, b.exportarManifesto(uri))
            val lido = b.abrirManifesto(uri)
            assertEquals(b.manifestoAtual(), lido)
            assertEquals("Ensaio coleção", lido.organizacao.colecao(lido.midias.single())!!.nome)
            val antes = destino.readBytes()
            try {
                b.exportarManifesto(uri)
                fail("Substituiu um documento existente")
            } catch (_: ErroMidia) { }
            assertArrayEquals(antes, destino.readBytes())
            assertEquals(copia, arquivo.inputStream().use(::hashDe))
        } finally {
            destino.delete()
            raiz.deleteRecursively()
            app.deleteSharedPreferences("backup-$id")
        }
    }

    @Test fun backupsCompartilhadosSaoPublicadosSemSubstituirCopias() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val resolver = app.contentResolver
        val colecao = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val col = android.provider.MediaStore.MediaColumns._ID
        val nomeCol = android.provider.MediaStore.MediaColumns.DISPLAY_NAME
        val caminhoCol = android.provider.MediaStore.MediaColumns.RELATIVE_PATH
        val pendenteCol = android.provider.MediaStore.MediaColumns.IS_PENDING
        val id = UUID.randomUUID().toString()
        val midia = Midia(id, "Ensaio backup", "https://youtu.be/abcdefghijk", Estado.Disponivel,
            formato = "mp3", audio = true, tamanho = 128, sha256 = "a".repeat(64))
        val manifesto = prepararManifesto(listOf(midia), OrganizacaoBiblioteca())
        val criados = mutableListOf<android.net.Uri>()
        fun criar(m: ManifestoBiblioteca): android.net.Uri {
            val nome = salvarBackupCompartilhado(resolver, m)
            val uri = requireNotNull(resolver.query(colecao, arrayOf(col, pendenteCol), "$nomeCol=? AND $caminhoCol=?",
                arrayOf(nome, PastaBackupCompartilhado), null)).use { c ->
                assertTrue(c.moveToFirst())
                val encontrada = android.content.ContentUris.withAppendedId(colecao, c.getLong(0))
                criados += encontrada
                assertEquals(0, c.getInt(1))
                assertFalse(c.moveToNext())
                encontrada
            }
            assertEquals(m, requireNotNull(resolver.openInputStream(uri)).use(::lerManifesto))
            return uri
        }
        try {
            val anterior = criar(manifesto)
            val nova = prepararManifesto(listOf(midia.copy(titulo = "Nome atualizado")), OrganizacaoBiblioteca())
            val atual = criar(nova)
            assertNotEquals(anterior, atual)
            assertEquals(manifesto, requireNotNull(resolver.openInputStream(anterior)).use(::lerManifesto))
        } finally {
            criados.forEach { resolver.delete(it, null, null) }
        }
    }

    @Test fun backupAutomaticoExigeAdesaoENaoDuplicaCopia() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val id = UUID.randomUUID().toString()
        val raiz = File(app.cacheDir, "auto-backup-$id").apply { mkdirs() }
        val nomePrefs = "auto-backup-$id"
        val prefs = app.getSharedPreferences(nomePrefs, 0)
        val resolver = app.contentResolver
        val colecao = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val col = android.provider.MediaStore.MediaColumns._ID
        val caminho = android.provider.MediaStore.MediaColumns.RELATIVE_PATH
        fun copias(): Set<android.net.Uri> {
            val encontradas = mutableSetOf<android.net.Uri>()
            requireNotNull(resolver.query(colecao, arrayOf(col), "$caminho=?", arrayOf(PastaBackupCompartilhado), null)).use { c ->
                while (c.moveToNext()) {
                    val uri = android.content.ContentUris.withAppendedId(colecao, c.getLong(0))
                    val m = runCatching { resolver.openInputStream(uri)?.use(::lerManifesto) }.getOrNull()
                    if (m?.midias?.singleOrNull()?.id == id) encontradas += uri
                }
            }
            return encontradas
        }
        try {
            val arquivo = File(raiz, "midia/$id.mp3").apply { parentFile?.mkdirs() }
            ins.context.assets.open("sintetico.mp3").use { entrada -> arquivo.outputStream().use { entrada.copyTo(it) } }
            val copia = arquivo.inputStream().use(::hashDe)
            val midia = Midia(id, "Backup automático de ensaio", "", Estado.Disponivel,
                arquivo = arquivo.name, formato = "mp3", audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
            Registros(File(raiz, "registros.json")).gravar(listOf(midia), emptyList())
            val b = Biblioteca(app, raiz, preferencias = prefs, apresentacao = aceiteDeTeste(app, raiz))
            b.aguardarRecuperacao()
            assertFalse(b.backupAutomatico.value)
            assertNull(b.verificarBackupAutomatico())
            assertTrue(copias().isEmpty())
            kotlinx.coroutines.withTimeout(15_000) { requireNotNull(b.definirBackupAutomatico(true)).join() }
            assertTrue(prefs.getBoolean("backup_automatico", false))
            assertTrue(prefs.getLong("backup_ultimo", 0) > 0)
            assertEquals(1, copias().size)
            val primeira = copias().single()
            assertEquals(b.manifestoAtual(), requireNotNull(resolver.openInputStream(primeira)).use(::lerManifesto))
            kotlinx.coroutines.withTimeout(15_000) { requireNotNull(b.verificarBackupAutomatico()).join() }
            assertEquals(setOf(primeira), copias())
            b.definirBackupAutomatico(false)
            assertFalse(prefs.getBoolean("backup_automatico", true))
            assertNull(b.verificarBackupAutomatico())
            assertEquals(setOf(primeira), copias())
        } finally {
            copias().forEach { resolver.delete(it, null, null) }
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nomePrefs)
        }
    }

    /** Ensaio opcional com a árvore sintética autorizada pelo seletor real. */
    @Test fun arvoreAutorizadaComCopiasIdenticasExigeRevisao() {
        val args = InstrumentationRegistry.getArguments()
        val arvore = args.getString("arvore_recuperacao")
        assumeTrue(!arvore.isNullOrBlank())
        val hash = requireNotNull(args.getString("sha256_recuperacao"))
        val tamanho = requireNotNull(args.getString("tamanho_recuperacao")).toLong()
        val quantidade = requireNotNull(args.getString("quantidade_recuperacao")).toInt()
        val id = UUID.randomUUID().toString()
        val midia = Midia(id, "Ensaio SAF", "", Estado.Disponivel, formato = "mp3", audio = true, tamanho = tamanho, sha256 = hash)
        val manifesto = prepararManifesto(listOf(midia), OrganizacaoBiblioteca())
        val armazenamento = ArmazenamentoRecuperacao(app)
        val inventario = conferirArquivos(manifesto, armazenamento.daArvore(android.net.Uri.parse(arvore)), armazenamento::abrir, armazenamento::validar)
        assertEquals(quantidade, inventario.arquivos.size)
        assertEquals(0, inventario.inacessiveis)
        assertEquals(quantidade, inventario.arquivos.map { identidadeDocumento(it.local.documento) }.distinct().size)
        assertEquals(SituacaoRecuperacao.Ambigua, planejarRecuperacao(manifesto, emptyList(), inventario.arquivos).single().situacao)
    }

    @Test fun restauraVinculoSemCopiarEExcluirPreservaOriginal() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val id = UUID.randomUUID().toString()
        val raiz = File(app.cacheDir, "restauracao-$id").apply { mkdirs() }
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("ensaio-restauracao-$id.mp3", "audio/mpeg")
        try {
            val dados = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
            val tag = ByteArray(128).apply { "TAG$id".toByteArray().copyInto(this) }
            val bytes = dados + tag
            armazem.escrever(local).use { it.write(bytes) }
            val copia = bytes.inputStream().use(::hashDe)
            val midia = Midia(id, "Nome antigo", "https://youtu.be/abcdefghijk", Estado.Disponivel,
                formato = "mp3", audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
            val org = OrganizacaoBiblioteca().criar(listOf(midia), listOf(id), "Recuperada")
            val manifesto = prepararManifesto(listOf(midia), org)
            val falharSync = java.util.concurrent.atomic.AtomicBoolean(false)
            fun biblioteca() = Biblioteca(app, raiz, preferencias = app.getSharedPreferences("restauracao-$id", 0), apresentacao = aceiteDeTeste(app, raiz),
                sincronizarRegistros = { pasta -> if (falharSync.get()) throw java.io.IOException("falha de sincronização de ensaio") else sincronizarDiretorio(pasta) })
            val b = biblioteca()
            b.aguardarRecuperacao()
            val iniciada = java.util.concurrent.CountDownLatch(1)
            val liberar = java.util.concurrent.CountDownLatch(1)
            val anterior = async(Dispatchers.IO) {
                try {
                    b.buscarRecuperacao(manifesto, emptyList(), true) { _, _ ->
                        iniciada.countDown(); check(liberar.await(10, java.util.concurrent.TimeUnit.SECONDS))
                    }
                    false
                } catch (_: ErroMidia) { true }
            }
            val busca = try {
                check(iniciada.await(10, java.util.concurrent.TimeUnit.SECONDS))
                b.buscarRecuperacao(manifesto, emptyList(), true)
            } finally { liberar.countDown() }
            assertTrue(anterior.await())
            assertEquals(SituacaoRecuperacao.Recuperavel, busca.candidatos.single().situacao)
            // Uma cópia de resultado não é autorização para aplicar um plano.
            try { b.aplicarRecuperacao(busca.copy(), setOf(id)); fail("Aceitou plano que não foi emitido") } catch (_: ErroMidia) { }
            assertTrue(b.midias.value.isEmpty())
            // Induz falha antes da renomeação atômica do registro.
            val tmp = File(raiz, "registros.json.tmp"); check(tmp.mkdir())
            try { b.aplicarRecuperacao(busca, setOf(id)); fail("Gravou apesar da falha de armazenamento") } catch (_: ErroMidia) { }
            finally { tmp.delete() }
            assertTrue(b.midias.value.isEmpty())
            assertTrue(b.organizacao.value.colecoes.isEmpty())
            assertEquals(copia, armazem.ler(local).use(::hashDe))
            // Altera conteúdo depois da prévia sem mudar tamanho.
            val alterado = bytes.copyOf().apply { this[lastIndex] = 1 }
            armazem.escrever(local).use { it.write(alterado) }
            try { b.aplicarRecuperacao(busca, setOf(id)); fail("Aceitou arquivo alterado") } catch (_: ErroMidia) { }
            assertTrue(b.midias.value.isEmpty())
            armazem.escrever(local).use { it.write(bytes) }
            val nova = b.buscarRecuperacao(manifesto, emptyList(), true)
            falharSync.set(true)
            assertEquals(1, b.aplicarRecuperacao(nova, setOf(id)))
            assertNotNull(b.falhaGravacao.value)
            assertTrue(b.falhaGravacao.value!!.contains("sincronização"))
            falharSync.set(false)
            val m = b.midias.value.single()
            assertTrue(m.vinculoRecuperado)
            assertEquals(local.documento, m.documento)
            assertEquals("Recuperada", b.organizacao.value.colecao(m)!!.nome)
            assertTrue(b.acessivel(m))
            assertEquals(local.documento, b.uriReproducao(m).toString())
            assertTrue(File(raiz, "midia").listFiles().orEmpty().isEmpty())
            val relida = biblioteca(); relida.aguardarRecuperacao()
            assertEquals(m, relida.midias.value.single())
            assertEquals("Recuperada", relida.organizacao.value.colecao(m)!!.nome)
            val repetida = relida.buscarRecuperacao(manifesto, emptyList(), true)
            assertEquals(SituacaoRecuperacao.JaRegistrada, repetida.candidatos.single().situacao)
            try { relida.aplicarRecuperacao(repetida, setOf(id)); fail("Duplicou registro") } catch (_: ErroMidia) { }
            assertEquals(1, relida.midias.value.size)
            relida.remover(id)
            assertTrue(relida.midias.value.isEmpty())
            assertEquals(copia, armazem.ler(local).use(::hashDe))
            val novamente = relida.buscarRecuperacao(manifesto, emptyList(), true)
            assertEquals(1, relida.aplicarRecuperacao(novamente, setOf(id)))
            assertEquals(1 to 0, relida.removerVarios(setOf(id)))
            assertTrue(relida.midias.value.isEmpty())
            assertEquals(copia, armazem.ler(local).use(::hashDe))
        } finally {
            armazem.apagar(local)
            raiz.deleteRecursively()
            app.deleteSharedPreferences("restauracao-$id")
        }
    }

    @Test fun descobertaSemManifestoReconfereConteudoEPreservaOriginal() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val id = UUID.randomUUID().toString()
        val raiz = File(app.cacheDir, "descoberta-$id").apply { mkdirs() }
        val armazem = ArmazemProjeto(app.contentResolver)
        val local = armazem.criar("ensaio-descoberta-$id.mp3", "audio/mpeg")
        val preferencias = "descoberta-$id"
        fun biblioteca() = Biblioteca(app, raiz, preferencias = app.getSharedPreferences(preferencias, 0), apresentacao = aceiteDeTeste(app, raiz))
        try {
            val audio = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
            val bytes = audio + ByteArray(128).apply { "TAG$id".toByteArray().copyInto(this) }
            val copia = bytes.inputStream().use(::hashDe)
            armazem.escrever(local).use { it.write(bytes) }
            val b = biblioteca()
            b.aguardarRecuperacao()
            val busca = b.buscarSemManifesto(emptyList(), true)
            val candidato = busca.candidatos.single { it.midia.sha256 == copia.sha256 }
            assertEquals(SituacaoRecuperacao.Recuperavel, candidato.situacao)
            assertEquals(local.documento, candidato.local!!.documento)
            assertEquals("", candidato.midia.origem)
            assertEquals("", candidato.midia.grupo)
            assertTrue(b.midias.value.isEmpty())
            val selecionados = setOf(candidato.midia.id)
            armazem.escrever(local).use { it.write(bytes.copyOf().apply { this[lastIndex] = 1 }) }
            try { b.aplicarRecuperacao(busca, selecionados); fail("Aceitou conteúdo alterado após prévia") } catch (_: ErroMidia) { }
            assertTrue(b.midias.value.isEmpty())
            armazem.escrever(local).use { it.write(bytes) }
            val nova = b.buscarSemManifesto(emptyList(), true)
            assertEquals(candidato, nova.candidatos.single { it.midia.id in selecionados })
            assertEquals(1, b.aplicarRecuperacao(nova, selecionados))
            val recuperada = b.midias.value.single()
            assertTrue(recuperada.vinculoRecuperado)
            assertEquals(local.documento, b.uriReproducao(recuperada).toString())
            assertEquals(copia, armazem.ler(local).use(::hashDe))
            val relida = biblioteca(); relida.aguardarRecuperacao()
            assertEquals(recuperada, relida.midias.value.single())
            val repetida = relida.buscarSemManifesto(emptyList(), true)
            assertEquals(SituacaoRecuperacao.JaRegistrada, repetida.candidatos.single { it.midia.id in selecionados }.situacao)
            relida.remover(recuperada.id)
            assertTrue(relida.midias.value.isEmpty())
            assertEquals(copia, armazem.ler(local).use(::hashDe))
        } finally {
            armazem.apagar(local)
            raiz.deleteRecursively()
            app.deleteSharedPreferences(preferencias)
        }
    }

    @Test fun autorizacaoRecusadaNaoDeixaRastreamentoFicticio() = runBlocking {
        val nome = "recusa-saf-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val prefs = app.getSharedPreferences(nome, 0)
        val arvore = android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Music/$nome")
        try {
            val b = Biblioteca(app, raiz, preferencias = prefs, apresentacao = aceiteDeTeste(app, raiz))
            b.aguardarRecuperacao()
            assertThrows(SecurityException::class.java) { b.autorizarPastaRecuperacao(nome, arvore) }
            assertFalse(prefs.getStringSet("pastas_leitura_recuperacao", emptySet()).orEmpty().contains(arvore.toString()))
            assertFalse(app.contentResolver.persistedUriPermissions.any { it.uri == arvore })
            b.encerrarBuscaRecuperacao(nome)
        } finally {
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }

    @Test fun arvoreSemPermissaoPersistidaNaoPodeSerEnumerada() {
        val arvore = android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Music/MediaFlow-ensaio-${UUID.randomUUID()}")
        assertThrows(ErroMidia::class.java) { ArmazenamentoRecuperacao(app).daArvore(arvore).toList() }
    }
}
