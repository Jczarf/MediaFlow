package com.mediaflow.android.transferencias

import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.ErroMidia
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException

/** Transferências ao mesmo tempo. A conversão e a publicação continuam uma por vez. */
internal const val LimiteSimultaneo = 3
/** Da mesma origem, menos: muitas juntas são o que faz uma plataforma limitar a conexão. */
internal const val LimitePorOrigem = 2
/** Por quanto tempo uma origem que limitou a conexão recebe um pedido por vez. */
internal const val CautelaMs = 10 * 60_000L

private const val MargemDeEspaco = 512L * 1024 * 1024
/** Quanto guardar para uma mídia cujo tamanho ainda não se sabe. */
internal const val ReservaDesconhecida = 300L * 1024 * 1024

/** O que falta receber e mais duas cópias, para a conversão e o recorte. */
internal fun reservaDe(total: Long, recebido: Long): Long =
    if (total <= 0) ReservaDesconhecida else (total - recebido).coerceAtLeast(0) + total * 2

/** Cabe outra transferência ao lado das que já têm espaço reservado? */
internal fun cabeMaisUma(livre: Long, reservas: List<Long>): Boolean {
    var resta = livre - MargemDeEspaco - ReservaDesconhecida
    for (reserva in reservas) {
        if (reserva > resta) return false
        resta -= reserva
    }
    return resta >= 0
}

/** Com o que falta receber em todas, ainda sobra a margem? */
internal fun cabeORestante(livre: Long, restantes: List<Long>): Boolean {
    var resta = livre - MargemDeEspaco
    for (restante in restantes) {
        if (restante > resta) return false
        resta -= restante
    }
    return resta >= 0
}

/** O servidor que atende a tarefa: a plataforma ou, num link direto, o endereço dele. */
internal fun origemNaFila(midia: Midia): String =
    midia.plataforma.ifBlank { runCatching { URI(midia.origem).host }.getOrNull().orEmpty() }

/** Falhas que o tempo resolve. As esperas crescem a cada tentativa seguida da mesma origem. */
internal enum class MotivoTemporario(vararg val esperasMs: Long) {
    Rede(4_000, 15_000, 45_000, 120_000),
    Limite(45_000, 150_000, 420_000),
    /** Endereço negado no meio do caminho: duas novas consultas bastam para saber se era passageiro. */
    Recusa(5_000, 30_000),
}

/** Falha que pode passar sozinha; [motivo] define quanto esperar. */
internal class ErroTemporario(mensagem: String, val motivo: MotivoTemporario) : ErroMidia(mensagem)

internal fun motivoTemporario(erro: Throwable): MotivoTemporario? {
    if (erro is ErroTemporario) return erro.motivo
    if (erro is ErroMidia) return null
    val causas = generateSequence(erro) { it.cause }.take(8)
    return MotivoTemporario.Rede.takeIf {
        causas.any { it is UnknownHostException || it is ConnectException || it is SocketTimeoutException || it is SocketException }
    }
}

/** O que a tarefa diz enquanto espera. Esperas curtas não têm hora: ela mudaria antes de ser lida. */
internal fun avisoDeEspera(origem: String?, motivo: MotivoTemporario, ms: Long, agora: java.time.LocalTime = java.time.LocalTime.now()): String {
    val quando = if (ms < 60_000) "em instantes" else "às ${agora.plusSeconds(ms / 1_000 + 59).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}"
    return when (motivo) {
        MotivoTemporario.Rede -> "Sem resposta ${origem?.let { "do $it" } ?: "da origem"}. Nova tentativa $quando."
        MotivoTemporario.Limite -> "${origem?.let { "O $it" } ?: "A origem"} limitou a conexão. Nova tentativa $quando."
        MotivoTemporario.Recusa -> "${origem?.let { "O $it" } ?: "A origem"} recusou o pedido. Nova tentativa $quando."
    }
}

/**
 * Quem espera e por quanto tempo. A espera é da origem, não da tarefa: se a
 * conexão caiu ou a plataforma limitou, tentar a próxima da lista só gastaria
 * a playlist inteira em falhas. Depois da espera, a vez é de quem tentou menos.
 */
internal class Esperas(private val relogio: () -> Long) {
    private class Espera(val ate: Long, val seguidas: Int, val motivo: MotivoTemporario)
    sealed interface Decisao {
        /** Volta à fila; a origem fica parada por mais [ms]. */
        class Esperar(val ms: Long) : Decisao
        /** Só esta tarefa esgotou as tentativas. */
        data object Desistir : Decisao
        /** Nada desta origem passou em nenhuma tentativa. */
        data object DesistirDaOrigem : Decisao
    }

    private val origens = HashMap<String, Espera>()
    private val tentativas = HashMap<String, Int>()
    private val limitadas = HashMap<String, Long>()

    fun falhou(id: String, origem: String, motivo: MotivoTemporario): Decisao {
        val agora = relogio()
        if (motivo == MotivoTemporario.Limite) limitadas[origem] = agora
        val feitas = (tentativas[id] ?: 0) + 1
        tentativas[id] = feitas
        // A recusa é do endereço desta tarefa, e não prova que a origem inteira parou.
        if (motivo == MotivoTemporario.Recusa) {
            if (feitas > motivo.esperasMs.size) { tentativas.remove(id); return Decisao.Desistir }
            val ms = motivo.esperasMs[feitas - 1]
            if ((origens[origem]?.ate ?: 0L) < agora + ms) origens[origem] = Espera(agora + ms, 0, motivo)
            return Decisao.Esperar(ms)
        }
        val atual = origens[origem]
        // Outra transferência da mesma queda: conta como uma falha só.
        if (atual != null && atual.ate > agora && atual.motivo == motivo) {
            if (feitas > motivo.esperasMs.size) { tentativas.remove(id); return Decisao.Desistir }
            return Decisao.Esperar(atual.ate - agora)
        }
        val seguidas = if (atual?.motivo == motivo) atual.seguidas else 0
        if (seguidas >= motivo.esperasMs.size) {
            origens.remove(origem)
            tentativas.clear()
            return Decisao.DesistirDaOrigem
        }
        val ms = motivo.esperasMs[seguidas]
        origens[origem] = Espera(agora + ms, seguidas + 1, motivo)
        if (feitas > motivo.esperasMs.size) { tentativas.remove(id); return Decisao.Desistir }
        return Decisao.Esperar(ms)
    }

    fun funcionou(id: String, origem: String) {
        tentativas.remove(id)
        // Uma transferência que já corria quando a origem limitou não prova que ela voltou.
        if (origens[origem]?.let { it.motivo == MotivoTemporario.Limite && it.ate > relogio() } != true) origens.remove(origem)
    }

    private fun vagas(origem: String) = if (limitadas[origem]?.let { relogio() - it < CautelaMs } == true) 1 else LimitePorOrigem

    /** A pessoa voltou ao app ou pediu de novo: uma queda de rede não precisa esperar. O limite da plataforma, sim. */
    fun apressar() {
        val agora = relogio()
        origens.replaceAll { _, e -> if (e.motivo == MotivoTemporario.Rede && e.ate > agora) Espera(agora, e.seguidas, e.motivo) else e }
    }

    fun parada(origem: String): Boolean = (origens[origem]?.ate ?: 0L) > relogio()

    /** Quanto falta para alguma destas origens voltar a tentar; nulo se nenhuma está parada. */
    fun falta(origensNaFila: Collection<String>): Long? {
        val agora = relogio()
        return origensNaFila.mapNotNull { origens[it]?.ate }.filter { it > agora }.minOrNull()?.minus(agora)
    }

    /** A próxima da fila que pode começar, ao lado das [emCurso] (a origem de cada uma). */
    fun escolher(midias: List<Midia>, emAndamento: Set<String>, emCurso: List<String>): Midia? {
        if (emCurso.size >= LimiteSimultaneo) return null
        return midias.asSequence().filter { it.estado == Estado.Pendente && it.id !in emAndamento }
            .filter { midia -> origemNaFila(midia).let { o -> !parada(o) && emCurso.count { it == o } < vagas(o) } }
            .minByOrNull { tentativas[it.id] ?: 0 }
    }
}
