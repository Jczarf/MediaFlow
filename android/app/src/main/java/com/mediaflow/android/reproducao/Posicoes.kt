package com.mediaflow.android.reproducao

import com.mediaflow.android.biblioteca.MapaEmArquivo
import java.io.File

/** Onde uma mídia parou. */
internal data class Ponto(val ms: Long, val duracao: Long, val quando: Long) {
    val fracao get() = if (duracao > 0) (ms.toFloat() / duracao).coerceIn(0f, 1f) else 0f
}

private const val MaximoDePontos = 400

/** Curto demais, mal começou ou já acabou: da próxima vez, começa do início. */
internal fun valeLembrar(ms: Long, duracao: Long): Boolean =
    duracao >= 60_000 && ms >= 10_000 && ms <= duracao - maxOf(10_000, duracao / 20)

/** Posições lembradas. Perder este arquivo só faz os vídeos começarem do início. */
internal class Posicoes(arquivo: File, private val agora: () -> Long = System::currentTimeMillis) {
    private val mapa = MapaEmArquivo(
        arquivo, { p -> Ponto(p.optLong(0), p.optLong(1), p.optLong(2)).takeIf { valeLembrar(it.ms, it.duracao) } }, { listOf(it.ms, it.duracao, it.quando) },
    )
    val pontos = mapa.valores

    fun de(id: String): Ponto? = pontos.value[id]

    fun guardar(id: String, ms: Long, duracao: Long) {
        if (duracao <= 0) return
        if (!valeLembrar(ms, duracao)) return esquecer(listOf(id))
        mapa.mudar { atuais ->
            val novos = atuais + (id to Ponto(ms, duracao, agora()))
            if (novos.size <= MaximoDePontos) novos
            else novos.entries.sortedByDescending { it.value.quando }.take(MaximoDePontos).associate { it.toPair() }
        }
    }

    fun esquecer(ids: Collection<String>) = mapa.mudar { it - ids.toSet() }
}
