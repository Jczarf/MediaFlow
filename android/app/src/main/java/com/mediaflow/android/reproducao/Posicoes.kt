package com.mediaflow.android.reproducao

import com.mediaflow.android.biblioteca.gravarAtomicamente
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Onde uma mídia parou. */
internal data class Ponto(val ms: Long, val duracao: Long, val quando: Long) {
    val fracao get() = if (duracao > 0) (ms.toFloat() / duracao).coerceIn(0f, 1f) else 0f
}

private const val MaximoDePontos = 400

/** Curto demais, mal começou ou já acabou: da próxima vez, começa do início. */
internal fun valeLembrar(ms: Long, duracao: Long): Boolean =
    duracao >= 60_000 && ms >= 10_000 && ms <= duracao - maxOf(10_000, duracao / 20)

/**
 * Posições lembradas, em arquivo próprio: mudam a cada poucos segundos e não
 * podem disputar a gravação com os registros da biblioteca. Perder este
 * arquivo só faz os vídeos começarem do início.
 */
internal class Posicoes(private val arquivo: File, private val agora: () -> Long = System::currentTimeMillis) {
    private val dados = MutableStateFlow(ler())
    val pontos = dados.asStateFlow()
    private val gravar = Channel<Unit>(Channel.CONFLATED)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { for (pedido in gravar) escrever() }
    }

    fun de(id: String): Ponto? = dados.value[id]

    fun guardar(id: String, ms: Long, duracao: Long) {
        if (duracao <= 0) return
        if (!valeLembrar(ms, duracao)) return esquecer(listOf(id))
        dados.update { atuais ->
            val novos = atuais + (id to Ponto(ms, duracao, agora()))
            if (novos.size <= MaximoDePontos) novos
            else novos.entries.sortedByDescending { it.value.quando }.take(MaximoDePontos).associate { it.toPair() }
        }
        gravar.trySend(Unit)
    }

    fun esquecer(ids: Collection<String>) {
        if (ids.none { it in dados.value }) return
        dados.update { it - ids.toSet() }
        gravar.trySend(Unit)
    }

    private fun ler(): Map<String, Ponto> = try {
        val raiz = JSONObject(arquivo.readText())
        raiz.keys().asSequence().mapNotNull { id ->
            val p = raiz.optJSONArray(id) ?: return@mapNotNull null
            Ponto(p.optLong(0), p.optLong(1), p.optLong(2)).takeIf { valeLembrar(it.ms, it.duracao) }?.let { id to it }
        }.toMap()
    } catch (_: Exception) {
        emptyMap()
    }

    private fun escrever() {
        val raiz = JSONObject()
        dados.value.forEach { (id, p) -> raiz.put(id, org.json.JSONArray(listOf(p.ms, p.duracao, p.quando))) }
        try { gravarAtomicamente(arquivo, raiz.toString().toByteArray()) } catch (_: IOException) { }
    }
}
