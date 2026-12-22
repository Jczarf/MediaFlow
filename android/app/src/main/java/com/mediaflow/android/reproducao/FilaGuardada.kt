package com.mediaflow.android.reproducao

import com.mediaflow.android.biblioteca.gravarAtomicamente
import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/** O que estava tocando: a fila, a faixa, o ponto e os modos. Só identificadores; os arquivos são resolvidos na volta. */
internal data class FilaGuardada(
    val ids: List<String>, val indice: Int, val ms: Long, val acompanha: Boolean = false,
    val aleatorio: Boolean = false, val repeticao: Int = 0, val velocidade: Float = 1f,
) {
    /** A mesma fila sem o que saiu da biblioteca, ainda na mesma faixa; sem ela, no começo da que ocupou o lugar. */
    fun semAusentes(existe: (String) -> Boolean): FilaGuardada? {
        val restam = ids.indices.filter { existe(ids[it]) }
        if (restam.isEmpty()) return null
        val mesma = restam.indexOf(indice)
        return if (mesma >= 0) copy(ids = restam.map { ids[it] }, indice = mesma)
        else copy(ids = restam.map { ids[it] }, indice = restam.indexOfFirst { it > indice }.coerceAtLeast(0), ms = 0)
    }
}

/** Memória da música entre uma abertura e outra. Encerrar a reprodução apaga. */
internal class GuardaDaFila(private val arquivo: File) {
    private var gravada: FilaGuardada? = null

    @Synchronized
    fun ler(): FilaGuardada? = try {
        val r = JSONObject(arquivo.readText())
        val ids = r.getJSONArray("ids").let { lista -> List(lista.length()) { lista.getString(it) } }
        FilaGuardada(
            ids, r.optInt("indice").coerceIn(0, (ids.size - 1).coerceAtLeast(0)), r.optLong("ms").coerceAtLeast(0), r.optBoolean("acompanha"),
            r.optBoolean("aleatorio"), r.optInt("repeticao").coerceIn(0, 2), r.optDouble("velocidade", 1.0).toFloat().coerceIn(.25f, 4f),
        ).takeIf { ids.isNotEmpty() }.also { gravada = it }
    } catch (_: Exception) {
        null
    }

    @Synchronized
    fun guardar(fila: FilaGuardada?) {
        if (fila != null && fila == gravada) return
        if (fila == null) arquivo.delete() else try {
            gravarAtomicamente(arquivo, JSONObject().put("ids", JSONArray(fila.ids)).put("indice", fila.indice).put("ms", fila.ms).put("acompanha", fila.acompanha)
                .put("aleatorio", fila.aleatorio).put("repeticao", fila.repeticao).put("velocidade", fila.velocidade.toDouble()).toString().toByteArray())
        } catch (_: IOException) {
            return
        }
        gravada = fila
    }
}
