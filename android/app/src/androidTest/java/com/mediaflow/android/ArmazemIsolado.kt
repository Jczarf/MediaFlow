package com.mediaflow.android

import android.app.Application
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore.MediaColumns
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Com `-e armazem_isolado 1`, os ensaios da fila publicam em `cache/` do pacote de teste,
 * e não em Download/MediaFlow. Serve a aparelhos com dados pessoais. O MediaStore não é exercitado.
 */
internal fun aplicativoDaFila(app: Application): Application =
    if (InstrumentationRegistry.getArguments().getString("armazem_isolado") == "1") AplicativoIsolado(app) else app

@RequiresApi(29)
private class AplicativoIsolado(base: Application) : Application() {
    private val resolvedor: ContentResolver

    init {
        attachBaseContext(base)
        resolvedor = ContentResolver.wrap(ProvedorIsolado(base, File(base.cacheDir, "armazem-isolado")))
    }

    override fun getApplicationContext(): Context = this
    override fun getContentResolver(): ContentResolver = resolvedor
}

private class ProvedorIsolado(contexto: Context, private val pasta: File) : ContentProvider() {
    private val itens = ConcurrentHashMap<Long, ContentValues>()
    private val proximo = AtomicLong()

    init {
        attachInfo(contexto, null)
    }

    override fun onCreate() = true
    private fun id(uri: Uri) = uri.lastPathSegment?.toLongOrNull()
    private fun arquivo(id: Long) = File(pasta.apply { mkdirs() }, id.toString())

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val id = proximo.incrementAndGet()
        itens[id] = ContentValues(values).apply { put(MediaColumns._ID, id) }
        arquivo(id).createNewFile()
        return uri.buildUpon().appendPath(id.toString()).build()
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val colunas = projection ?: arrayOf(MediaColumns._ID, MediaColumns.DISPLAY_NAME)
        return MatrixCursor(colunas).apply {
            id(uri)?.let(itens::get)?.let { item ->
                addRow(colunas.map { if (it == MediaColumns.SIZE) arquivo(id(uri)!!).length() else item.get(it) })
            }
        }
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int =
        id(uri)?.let(itens::get)?.let { it.putAll(values); 1 } ?: 0

    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int {
        val id = id(uri) ?: return 0
        itens.remove(id) ?: return 0
        arquivo(id).delete()
        return 1
    }

    override fun getType(uri: Uri): String? = id(uri)?.let(itens::get)?.getAsString(MediaColumns.MIME_TYPE)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(arquivo(requireNotNull(id(uri)).also { requireNotNull(itens[it]) }), ParcelFileDescriptor.parseMode(mode))
}
