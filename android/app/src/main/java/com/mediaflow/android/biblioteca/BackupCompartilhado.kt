package com.mediaflow.android.biblioteca

import android.content.ContentResolver
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.IOException
import java.time.Instant
import java.util.UUID
import com.mediaflow.android.armazenamento.PastaDoProjeto
import com.mediaflow.android.armazenamento.nomeDoDocumento

internal val PastaBackupCompartilhado = "${Environment.DIRECTORY_DOWNLOADS}/$PastaDoProjeto/Backups/"

/** Cria um documento novo no armazenamento compartilhado, sem substituir cópias anteriores. */
internal fun salvarBackupCompartilhado(resolver: ContentResolver, manifesto: ManifestoBiblioteca): String {
    if (Build.VERSION.SDK_INT < 29) throw IllegalArgumentException("O backup compartilhado exige Android 10 ou mais recente.")
    val bytes = codificarManifesto(manifesto)
    val nome = "MediaFlow-biblioteca-${Instant.now().toString().replace(':', '-')}-${UUID.randomUUID()}.json"
    val valores = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, nome)
        put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
        put(MediaStore.MediaColumns.RELATIVE_PATH, PastaBackupCompartilhado)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valores)
        ?: throw IOException("Não foi possível criar o backup compartilhado.")
    var publicado = false
    try {
        val fd = resolver.openFileDescriptor(uri, "w") ?: throw IOException("Backup indisponível para escrita.")
        ParcelFileDescriptor.AutoCloseOutputStream(fd).use { saida ->
            saida.write(bytes)
            saida.flush()
            saida.fd.sync()
        }
        val relido = resolver.openInputStream(uri)?.use(::lerManifesto)
            ?: throw IOException("Backup indisponível para leitura.")
        if (relido != manifesto) throw IOException("O backup relido não confere.")
        if (resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) != 1)
            throw IOException("O Android não confirmou a publicação do backup.")
        publicado = true
        return nomeDoDocumento(resolver, uri) ?: nome
    } finally {
        // Só remove o documento recém-criado, nunca uma cópia anterior.
        if (!publicado) runCatching { resolver.delete(uri, null, null) }
    }
}


private const val IntervaloBackupAutomatico = 24L * 60 * 60 * 1000

/** Cópia automática somente se houver conteúdo novo e pelo menos um dia desde a última. */
internal fun deveSalvarBackupAutomatico(agora: Long, ultimo: Long, hash: String, hashAnterior: String, total: Int): Boolean =
    total > 0 && hash.isNotBlank() && hash != hashAnterior &&
        (ultimo <= 0 || agora >= ultimo && agora - ultimo >= IntervaloBackupAutomatico)
