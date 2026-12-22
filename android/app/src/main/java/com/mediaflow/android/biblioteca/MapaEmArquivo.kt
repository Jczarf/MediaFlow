package com.mediaflow.android.biblioteca

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Algo pequeno sobre cada mídia (onde parou, se é favorita), num arquivo só
 * dele: muda a toda hora e não pode disputar a gravação com os registros. A
 * mudança vale na hora, e o disco vem depois, sem repetir escritas. Um arquivo
 * ilegível equivale a vazio.
 */
internal class MapaEmArquivo<T : Any>(
    private val arquivo: File, private val abrir: (JSONArray) -> T?, private val guardar: (T) -> List<Any>,
) {
    private val dados = MutableStateFlow(ler())
    val valores: StateFlow<Map<String, T>> = dados.asStateFlow()
    private val pedidos = Channel<Unit>(Channel.CONFLATED)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { for (pedido in pedidos) escrever() }
    }

    fun mudar(mudanca: (Map<String, T>) -> Map<String, T>) {
        val antes = dados.value
        dados.update(mudanca)
        if (dados.value != antes) pedidos.trySend(Unit)
    }

    private fun ler(): Map<String, T> = try {
        val raiz = JSONObject(arquivo.readText())
        raiz.keys().asSequence().mapNotNull { id -> raiz.optJSONArray(id)?.let(abrir)?.let { id to it } }.toMap()
    } catch (_: Exception) {
        // A próxima gravação tomaria o lugar dele: o que houver ali fica guardado ao lado.
        if (arquivo.length() > 0) runCatching { arquivo.copyTo(File(arquivo.path + ".ilegivel"), overwrite = true) }
        emptyMap()
    }

    private fun escrever() {
        val raiz = JSONObject()
        dados.value.forEach { (id, valor) -> raiz.put(id, JSONArray(guardar(valor))) }
        try { gravarAtomicamente(arquivo, raiz.toString().toByteArray()) } catch (_: IOException) { }
    }
}
