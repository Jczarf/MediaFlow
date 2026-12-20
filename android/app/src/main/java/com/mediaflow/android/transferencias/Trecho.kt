package com.mediaflow.android.transferencias

import java.io.Serializable
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.ui.duracao

/**
 * Trecho de uma mídia escolhido pelo usuário, em segundos inteiros, do
 * [inicio] (incluído) ao [fim].
 *
 * O download é sempre da mídia inteira, conferida como qualquer outra; o
 * recorte é feito no aparelho, sobre o arquivo já validado, e só o trecho é
 * publicado. O arquivo inteiro fica na área interna do app até o trecho ser
 * publicado e é apagado em seguida, sem nada para o usuário limpar.
 *
 * - MP3: recorte exato (quadros de 26 ms), sem recodificar.
 * - MP4: sem recodificar (o FFmpeg do app não tem codificador H.264), o
 *   vídeo começa no quadro-chave anterior ao início, em geral de 0 a 2 s
 *   antes; nunca falta o que foi pedido.
 */
internal data class Trecho(val inicio: Long, val fim: Long) : Serializable {
    init {
        require(inicio >= 0 && fim > inicio) { "Trecho inválido" }
    }

    val duracao get() = fim - inicio

    /** "2:30–9:00", para a interface. */
    val rotulo get() = "${relogio(inicio)}–${relogio(fim)}"

    /** "(2m30s–9m00s)", para o nome do arquivo: sem ":" (proibido em vários sistemas de arquivos). */
    val sufixo get() = "(${tempoNoNome(inicio)}–${tempoNoNome(fim)})"

    companion object {
        /** Trecho gravado num registro; valores incoerentes viram "mídia inteira". */
        fun deRegistro(inicio: Long, fim: Long): Trecho? = if (inicio >= 0 && fim > inicio) Trecho(inicio, fim) else null
    }
}

/** "2:30" ou "1:02:30" (o mesmo formato das durações do app). */
internal fun relogio(segundos: Long): String = duracao(segundos)

private fun tempoNoNome(segundos: Long): String {
    val h = segundos / 3600
    val m = (segundos / 60 % 60).toString().padStart(2, '0')
    val s = (segundos % 60).toString().padStart(2, '0')
    return if (h > 0) "${h}h${m}m${s}s" else "${segundos / 60}m${s}s"
}

/** Marca, em `pendentes/`, do download inteiro guardado para o recorte: `<id>.inteiro.<formato>`. */
internal const val SufixoInteiro = ".inteiro."

/** Máximo de dígitos digitados: até 99:59:59. */
internal const val DigitosDeTempo = 6

/**
 * Só os dígitos, sem zeros à esquerda e no máximo [DigitosDeTempo]: o usuário
 * pode colar "2:30" ou digitar 230. Apagar volta a "0:00" (como um
 * cronômetro), e digitar sobre "0:00" continua da direita.
 */
internal fun digitosDeTempo(texto: String): String {
    val todos = texto.filter { it in '0'..'9' }
    val significativos = todos.trimStart('0')
    return if (significativos.isEmpty() && todos.isNotEmpty()) "0" else significativos.take(DigitosDeTempo)
}

/**
 * Máscara enquanto digita, preenchida da direita (como um cronômetro):
 * "5" → "0:05", "230" → "2:30", "1000" → "10:00", "13000" → "1:30:00".
 */
internal fun mascararTempo(digitos: String): String {
    if (digitos.isEmpty()) return ""
    val d = digitos.padStart(3, '0')
    val segundos = d.takeLast(2)
    val resto = d.dropLast(2)
    if (resto.length <= 2) return "${resto.trimStart('0').ifEmpty { "0" }}:$segundos"
    val minutos = resto.takeLast(2)
    val horas = resto.dropLast(2).trimStart('0').ifEmpty { "0" }
    return "$horas:$minutos:$segundos"
}

/** Dígitos que reproduzem [segundos] na máscara (atalhos e barra). */
internal fun digitosDe(segundos: Long): String {
    val h = segundos / 3600
    val m = segundos / 60 % 60
    val s = segundos % 60
    return when {
        h > 0 -> "$h${m.toString().padStart(2, '0')}${s.toString().padStart(2, '0')}"
        m > 0 -> "$m${s.toString().padStart(2, '0')}"
        else -> "$s"
    }
}

/** Leitura de um campo de tempo: segundos, ou a mensagem que explica o problema. */
internal sealed interface LeituraTempo {
    data class Valido(val segundos: Long) : LeituraTempo
    data class Invalido(val mensagem: String) : LeituraTempo
    data object Vazio : LeituraTempo
}

internal fun lerTempo(digitos: String): LeituraTempo {
    if (digitos.isEmpty()) return LeituraTempo.Vazio
    if (digitos.length > DigitosDeTempo || digitos.any { it !in '0'..'9' }) return LeituraTempo.Invalido("Use só números, como 2:30.")
    val d = digitos.padStart(DigitosDeTempo, '0')
    val h = d.substring(0, 2).toLong()
    val m = d.substring(2, 4).toLong()
    val s = d.substring(4, 6).toLong()
    return when {
        s > 59 -> LeituraTempo.Invalido("Os segundos vão de 00 a 59.")
        m > 59 && h == 0L -> LeituraTempo.Invalido("Os minutos vão de 00 a 59. Para 1 hora ou mais, use H:MM:SS.")
        m > 59 -> LeituraTempo.Invalido("Os minutos vão de 00 a 59.")
        else -> LeituraTempo.Valido(h * 3600 + m * 60 + s)
    }
}

/** Resultado da validação dos dois campos contra a duração informada pela origem. */
internal data class AvaliacaoTrecho(
    val trecho: Trecho? = null,
    val erroInicio: String? = null,
    val erroFim: String? = null,
) {
    val valida get() = trecho != null
}

/**
 * Regras do trecho antes de enfileirar. [duracao] é a da consulta, em
 * segundos; sem ela (lives, alguns links) não há trecho.
 */
internal fun avaliarTrecho(inicio: String, fim: String, duracao: Long): AvaliacaoTrecho {
    if (duracao <= 0) return AvaliacaoTrecho(erroFim = "A origem não informou a duração; baixe a mídia inteira.")
    val total = relogio(duracao)
    val a = lerTempo(inicio)
    val b = lerTempo(fim)
    var erroInicio = when (a) {
        LeituraTempo.Vazio -> "Informe o início."
        is LeituraTempo.Invalido -> a.mensagem
        is LeituraTempo.Valido -> if (a.segundos >= duracao) "Começa depois do fim da mídia ($total)." else null
    }
    var erroFim = when (b) {
        LeituraTempo.Vazio -> "Informe o fim."
        is LeituraTempo.Invalido -> b.mensagem
        is LeituraTempo.Valido -> if (b.segundos > duracao) "Passa da duração da mídia ($total)." else null
    }
    if (erroInicio == null && erroFim == null && a is LeituraTempo.Valido && b is LeituraTempo.Valido) {
        if (b.segundos <= a.segundos) erroFim = "O fim precisa ser depois do início."
        else return AvaliacaoTrecho(Trecho(a.segundos, b.segundos))
    }
    return AvaliacaoTrecho(null, erroInicio, erroFim)
}

/** Trecho disponível: só nas cinco origens (yt-dlp), em MP4 ou MP3, com duração informada. */
internal fun podeRecortar(consulta: Consulta, opcao: Opcao): Boolean =
    consulta.idOrigem.isNotBlank() && consulta.duracao > 0 && opcao.id != "original" &&
        (opcao.formato == "mp3" || (opcao.formato == "mp4" && opcao.altura <= 1080))

/** O trecho é a mídia inteira: baixa sem recortar. */
internal fun Trecho.cobreTudo(duracao: Long) = inicio == 0L && fim >= duracao

/** Recorte a aplicar no arquivo baixado, em milissegundos. */
internal data class PlanoRecorte(val inicioMs: Long, val duracaoMs: Long)

/** O arquivo baixado não tem o trecho pedido: não há como recortar (nem adianta tentar de novo). */
internal class TrechoForaDaMidia(mensagem: String) : ErroMidia(mensagem)

/** Folga entre a duração anunciada (segundos inteiros) e a do arquivo real. */
internal const val ToleranciaDuracaoMs = 1_000L

/**
 * Confere o trecho com a duração real do arquivo baixado. Até 1 s além do
 * fim é arredondamento da origem e o recorte vai até o fim; mais que isso,
 * ou um início depois do fim, é erro explicado, sem ajuste silencioso.
 */
internal fun planejarRecorte(trecho: Trecho, realMs: Long): PlanoRecorte {
    if (realMs <= 0) throw TrechoForaDaMidia("Não foi possível ler a duração da mídia baixada para recortar o trecho.")
    val inicioMs = trecho.inicio * 1_000
    val fimMs = trecho.fim * 1_000
    val real = relogio((realMs + 500) / 1_000)
    if (inicioMs >= realMs) {
        throw TrechoForaDaMidia("A mídia baixada tem $real; o trecho começa em ${relogio(trecho.inicio)}. Adicione de novo com um trecho dentro da duração.")
    }
    if (fimMs > realMs + ToleranciaDuracaoMs) {
        throw TrechoForaDaMidia("A mídia baixada tem $real; o trecho vai até ${relogio(trecho.fim)}. Adicione de novo com um trecho dentro da duração.")
    }
    return PlanoRecorte(inicioMs, minOf(fimMs, realMs) - inicioMs)
}

/**
 * O recorte tem a duração esperada? MP3: até meio segundo de diferença. MP4:
 * pode começar antes (quadro-chave anterior), até 30 s, nunca mais curto.
 */
internal fun recorteConfere(plano: PlanoRecorte, obtidoMs: Long, video: Boolean): Boolean =
    obtidoMs >= plano.duracaoMs - 500 && obtidoMs <= plano.duracaoMs + if (video) 30_000 else 500

/** Espaço livre que o recorte precisa na área interna, com folga, a partir do arquivo inteiro. */
internal fun espacoParaRecorte(tamanhoInteiro: Long, realMs: Long, plano: PlanoRecorte): Long {
    val proporcao = if (realMs > 0) (plano.duracaoMs + 30_000).toDouble() / realMs else 1.0
    return (tamanhoInteiro * proporcao.coerceAtMost(1.0)).toLong() + 16L * 1024 * 1024
}
