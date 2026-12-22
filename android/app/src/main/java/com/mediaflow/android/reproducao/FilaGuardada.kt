package com.mediaflow.android.reproducao

import com.mediaflow.android.biblioteca.gravarAtomicamente
import java.io.File
import java.io.IOException
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/** O que estava tocando: a fila, a faixa, o ponto e os modos. Só identificadores; os arquivos são resolvidos na volta. */
internal data class FilaGuardada(
    val ids: List<String>, val indice: Int, val ms: Long, val acompanha: Boolean = false,
    val aleatorio: Boolean = false, val repeticao: Int = 0, val velocidade: Float = 1f,
    /** Com o aleatório ligado, a ordem de antes do sorteio: é a ela que a fila volta. */
    val original: List<String> = emptyList(),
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

/** Uma ordem sorteada para [tamanho] faixas, com a atual em primeiro: o que já tocou também pode voltar. */
internal fun embaralhar(tamanho: Int, atual: Int, acaso: Random = Random): List<Int> = listOf(atual) + (0 until tamanho).filter { it != atual }.shuffled(acaso)

/**
 * A ordem de [original] para o que ainda está em [fila] (posições dela). O que
 * entrou durante o sorteio e viria logo depois da [atual] continua a seguir
 * dela; o resto do que entrou vai para o fim.
 */
internal fun desembaralhar(fila: List<String>, original: List<String>, atual: Int): List<Int> {
    if (fila.isEmpty()) return emptyList()
    val lugares = fila.indices.groupBy { fila[it] }.mapValues { ArrayDeque(it.value) }
    // A mesma faixa duas vezes na fila: a que está tocando fica com o primeiro lugar.
    lugares[fila[atual]]?.let { it.remove(atual); it.addFirst(atual) }
    val conhecidas = original.mapNotNull { lugares[it]?.removeFirstOrNull() }
    val vistas = conhecidas.toHashSet()
    val aSeguir = (atual + 1..fila.lastIndex).takeWhile { it !in vistas }
    val outras = fila.indices.filter { it !in vistas && it !in aSeguir }
    val lugar = conhecidas.indexOf(atual)
    // A própria atual entrou durante o sorteio: ela abre a fila, seguida do que vinha depois dela.
    return if (lugar < 0) listOf(atual) + aSeguir + conhecidas + (outras - atual)
        else conhecidas.take(lugar + 1) + aSeguir + conhecidas.drop(lugar + 1) + outras
}

/** Memória da música entre uma abertura e outra. Encerrar a reprodução apaga. */
internal class GuardaDaFila(private val arquivo: File) {
    private var gravada: FilaGuardada? = null

    @Synchronized
    fun ler(): FilaGuardada? = try {
        val r = JSONObject(arquivo.readText())
        fun textos(chave: String) = r.optJSONArray(chave)?.let { lista -> List(lista.length()) { lista.getString(it) } }.orEmpty()
        val ids = textos("ids")
        FilaGuardada(
            ids, r.optInt("indice").coerceIn(0, (ids.size - 1).coerceAtLeast(0)), r.optLong("ms").coerceAtLeast(0), r.optBoolean("acompanha"),
            r.optBoolean("aleatorio"), r.optInt("repeticao").coerceIn(0, 2), r.optDouble("velocidade", 1.0).toFloat().coerceIn(.25f, 4f),
            textos("original"),
        ).takeIf { ids.isNotEmpty() }.also { gravada = it }
    } catch (_: Exception) {
        null
    }

    @Synchronized
    fun guardar(fila: FilaGuardada?) {
        if (fila != null && fila == gravada) return
        if (fila == null) arquivo.delete() else try {
            gravarAtomicamente(arquivo, JSONObject().put("ids", JSONArray(fila.ids)).put("indice", fila.indice).put("ms", fila.ms).put("acompanha", fila.acompanha)
                .put("aleatorio", fila.aleatorio).put("repeticao", fila.repeticao).put("velocidade", fila.velocidade.toDouble())
                .apply { if (fila.original.isNotEmpty()) put("original", JSONArray(fila.original)) }.toString().toByteArray())
        } catch (_: IOException) {
            return
        }
        gravada = fila
    }
}
