package com.mediaflow.android.armazenamento

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.IOException
import java.io.File
import java.io.InputStream
import com.mediaflow.android.biblioteca.EntradaRecuperacao
import com.mediaflow.android.biblioteca.FormatosAceitos
import com.mediaflow.android.biblioteca.LimiteBuscaRecuperacao
import com.mediaflow.android.biblioteca.LimiteProfundidadeRecuperacao
import com.mediaflow.android.biblioteca.LimiteRecuperacao
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.MetadadosImportacao
import com.mediaflow.android.biblioteca.chaveDocumentoPrimario
import com.mediaflow.android.biblioteca.chaveLocal
import com.mediaflow.android.biblioteca.identidadeDocumento
import com.mediaflow.android.biblioteca.nomeSimples
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.avaliarTrilhas

/** Inventário restrito às árvores escolhidas e à pasta do projeto. Não grava documentos. */
internal class ArmazenamentoRecuperacao(private val app: Context) {
    private val resolver = app.contentResolver

    fun daArvore(arvore: Uri, verificarCancelamento: () -> Unit = {}, incluirOutros: Boolean = false): Sequence<EntradaRecuperacao> = sequence {
        if (!resolver.persistedUriPermissions.any { it.uri == arvore && it.isReadPermission })
            throw ErroMidia("Autorize a leitura da pasta antes de procurar mídias.")
        val raiz = DocumentsContract.getTreeDocumentId(arvore)
        val pendentes = ArrayDeque<Pair<String, List<String>>>().apply { add(raiz to emptyList()) }
        val visitadas = hashSetOf<String>()
        var contagem = 0
        val colunas = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_FLAGS)
        while (pendentes.isNotEmpty()) {
            verificarCancelamento()
            val (id, pasta) = pendentes.removeFirst()
            if (!visitadas.add(id)) continue
            if (pasta.size > LimiteProfundidadeRecuperacao) throw LimiteRecuperacao()
            val filhos = DocumentsContract.buildChildDocumentsUriUsingTree(arvore, id)
            val entradas = mutableListOf<EntradaRecuperacao>()
            // Fecha o cursor antes de abrir ou conferir cada arquivo.
            resolver.query(filhos, colunas, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    verificarCancelamento()
                    if (++contagem > LimiteBuscaRecuperacao) throw LimiteRecuperacao()
                    val filho = c.getString(0) ?: continue
                    val nome = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pendentes.add(filho to (pasta + nome))
                    } else if (nomeSimples(nome) && (c.getInt(4) and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT) == 0 && (incluirOutros || pareceMidia(nome, mime))) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(arvore, filho)
                        entradas += EntradaRecuperacao(Local(nome, uri.toString()), if (c.isNull(3)) null else c.getLong(3).takeIf { it >= 0 }, pasta)
                    }
                }
            } ?: throw IOException("Não foi possível listar a pasta autorizada.")
            yieldAll(entradas)
        }
    }

    fun doProjeto(verificarCancelamento: () -> Unit = {}, incluirOutros: Boolean = false): Sequence<EntradaRecuperacao> = sequence {
        if (acessoDoProjeto(app) !in setOf(Acesso.Autorizado, Acesso.NaoNecessario)) throw ErroMidia("Pasta do MediaFlow indisponível.")
        if (Build.VERSION.SDK_INT >= 29) {
            val colecao = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val cols = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE)
            val entradas = mutableListOf<EntradaRecuperacao>()
            resolver.query(colecao, cols, "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0",
                arrayOf("Download/$PastaDoProjeto/"), null)?.use { c ->
                var n = 0
                while (c.moveToNext()) {
                    verificarCancelamento()
                    if (++n > LimiteBuscaRecuperacao) throw LimiteRecuperacao()
                    val nome = c.getString(1) ?: continue
                    if (!nomeSimples(nome) || (!incluirOutros && !pareceMidia(nome, c.getString(2).orEmpty()))) continue
                    val uri = android.content.ContentUris.withAppendedId(colecao, c.getLong(0))
                    entradas += EntradaRecuperacao(Local(nome, uri.toString()), if (c.isNull(3)) null else c.getLong(3).takeIf { it >= 0 })
                }
            } ?: throw IOException("Não foi possível listar a pasta do MediaFlow.")
            yieldAll(entradas)
        } else {
            val pasta = diretorioDoProjeto()
            if (pasta.exists()) {
                val arquivos = pasta.listFiles() ?: throw IOException("Não foi possível listar a pasta do MediaFlow.")
                if (arquivos.size > LimiteBuscaRecuperacao) throw LimiteRecuperacao()
                for (arquivo in arquivos) {
                    verificarCancelamento()
                    if (arquivo.isFile && arquivo.canonicalFile.parentFile == pasta.canonicalFile && (incluirOutros || pareceMidia(arquivo.name, "")))
                        yield(EntradaRecuperacao(Local(arquivo.name, Uri.fromFile(arquivo).toString()), arquivo.length()))
                }
            }
        }
    }

    /** A conversão oficial não concede nova permissão. Sem equivalência conhecida, conserva a chave original. */
    fun chave(local: Local): Pair<Boolean, String> {
        if (!local.externo) return chaveLocal(local)
        val uri = Uri.parse(local.documento)
        val documento = if (uri.authority == "media") runCatching { MediaStore.getDocumentUri(app, uri) }.getOrNull() else uri
        if (uri.authority != "media" && documento != null) identidadeDocumento(documento.toString())?.let { return true to "documento:$it" }
        // No volume primário do provedor local, a URI legada e o documento
        // ExternalStorageProvider usam o mesmo caminho relativo verificado.
        if (uri.scheme == "file") {
            val relativo = runCatching {
                val base = android.os.Environment.getExternalStorageDirectory().canonicalFile.toPath()
                val arquivo = File(requireNotNull(uri.path)).canonicalFile.toPath()
                arquivo.takeIf { it.startsWith(base) }?.let { base.relativize(it).toString() }
            }.getOrNull()
            chaveDocumentoPrimario(relativo)?.let { return true to it }
        }
        if (Build.VERSION.SDK_INT >= 29 && uri.authority == "media") {
            val relativo = runCatching {
                resolver.query(uri, arrayOf(MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst() && c.getString(0) == MediaStore.VOLUME_EXTERNAL_PRIMARY && nomeSimples(c.getString(2).orEmpty()))
                        c.getString(1)?.let { it.trimEnd('/') + "/" + c.getString(2) } else null
                }
            }.getOrNull()
            chaveDocumentoPrimario(relativo)?.let { return true to it }
        }
        if (documento != null) identidadeDocumento(documento.toString())?.let { return true to "documento:$it" }
        return chaveLocal(local)
    }

    fun abrir(local: Local): InputStream {
        val uri = Uri.parse(local.documento)
        if (uri.scheme == "file") {
            val f = File(requireNotNull(uri.path))
            require(f.canonicalFile.parentFile == diretorioDoProjeto().canonicalFile)
        } else {
            require(uri.scheme == "content")
            val arvore = arvoreDoDocumento(uri)
            if (arvore != null) require(resolver.persistedUriPermissions.any { it.uri == arvore && it.isReadPermission })
            else require(uri.authority == "media")
        }
        return armazem(local).ler(local)
    }

    fun validar(local: Local, midia: Midia): Boolean = somenteAudio(local) == midia.audio

    fun somenteAudio(local: Local): Boolean = metadados(local).audio

    fun metadados(local: Local): MetadadosImportacao {
        val extrator = MediaExtractor()
        return try {
            val uri = Uri.parse(local.documento)
            if (uri.scheme == "file" && localDoProjeto(local.documento)) {
                val f = File(requireNotNull(uri.path)); require(f.canonicalFile.parentFile == diretorioDoProjeto().canonicalFile)
                extrator.setDataSource(f.path)
                examinarTrilhas(extrator).comEtiquetas { it.setDataSource(f.path) }
            } else {
                resolver.openFileDescriptor(uri, "r")?.use { fd ->
                    extrator.setDataSource(fd.fileDescriptor)
                    examinarTrilhas(extrator).comEtiquetas { it.setDataSource(fd.fileDescriptor) }
                } ?: throw IOException("Documento indisponível para leitura.")
            }
        } finally { extrator.release() }
    }

    /** O nome e o artista gravados numa música valem mais que o nome do arquivo. Num vídeo, eles raramente dizem algo. */
    private fun MetadadosImportacao.comEtiquetas(abrir: (MediaMetadataRetriever) -> Unit): MetadadosImportacao {
        if (!audio) return this
        val leitor = MediaMetadataRetriever()
        return try {
            abrir(leitor)
            fun ler(chave: Int) = leitor.extractMetadata(chave)?.trim().orEmpty()
            copy(titulo = ler(MediaMetadataRetriever.METADATA_KEY_TITLE), autor = ler(MediaMetadataRetriever.METADATA_KEY_ARTIST))
        } catch (_: RuntimeException) {
            this
        } finally {
            runCatching { leitor.release() }
        }
    }

    private fun examinarTrilhas(extrator: MediaExtractor): MetadadosImportacao {
        val formatos = List(extrator.trackCount) { extrator.getTrackFormat(it) }
        val tipos = formatos.map { it.getString(MediaFormat.KEY_MIME).orEmpty() }
        val audio = avaliarTrilhas(tipos, Esperado.Qualquer)
        val decodificadores = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        fun suporta(prefixo: String): Boolean = formatos.indices.filter { tipos[it].startsWith(prefixo) }.any { i ->
            runCatching { decodificadores.findDecoderForFormat(formatos[i]) != null }.getOrDefault(false)
        }
        if (tipos.any { it.startsWith("audio/") } && !suporta("audio/") ||
            !audio && !suporta("video/")) throw ErroMidia("Codec sem decodificador compatível neste aparelho")
        fun inteiro(f: MediaFormat, chave: String): Int = runCatching { f.getInteger(chave) }.getOrDefault(0)
        val duracao = formatos.maxOfOrNull { runCatching { it.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L) }?.coerceAtLeast(0L) ?: 0L
        val trilha = formatos.firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(if (audio) "audio/" else "video/") }
        val qualidade = trilha?.let {
            if (audio) (inteiro(it, MediaFormat.KEY_BIT_RATE) / 1000).takeIf { n -> n > 0 }?.let { n -> "$n kbps" }
            else minOf(inteiro(it, MediaFormat.KEY_WIDTH), inteiro(it, MediaFormat.KEY_HEIGHT)).takeIf { n -> n > 0 }?.let { n -> "${n}p" }
        }.orEmpty()
        return MetadadosImportacao(audio, (duracao / 1_000_000), qualidade)
    }

    private fun armazem(local: Local): Armazem = when {
        localDoProjeto(local.documento) -> ArmazemProjeto(resolver)
        else -> ArmazemPasta(resolver, arvoreDoDocumento(Uri.parse(local.documento)) ?: throw IOException("Documento fora das pastas autorizadas."))
    }
}

private fun pareceMidia(nome: String, mime: String) = mime.startsWith("audio/") || mime.startsWith("video/") ||
    nome.substringAfterLast('.', "").lowercase() in FormatosAceitos
