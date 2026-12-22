package com.mediaflow.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Números e o que eles contam ("320 kbps", "21,4 MB", "3 vídeos") não quebram entre linhas. */
internal fun semQuebra(texto: String): String = texto.replace(Quantidade, "$1\u00A0$2")

internal val Quantidade = Regex("""(\d) (kbps|KB|MB|GB|B|min|s|vídeos?|áudios?)(?![\p{L}\d])""")

private val PtBr = Locale.forLanguageTag("pt-BR")

private fun numero(valor: Number, decimais: Int) = NumberFormat.getNumberInstance(PtBr).apply {
    maximumFractionDigits = decimais
}.format(valor)

internal fun tamanho(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "${numero(bytes / 1_000_000_000.0, 1)} GB"
    bytes >= 1_000_000 -> "${numero(bytes / 1_000_000.0, 1)} MB"
    bytes >= 1_000 -> "${numero(bytes / 1_000.0, 1)} KB"
    else -> "${numero(bytes.coerceAtLeast(0), 0)} B"
}

internal fun duracao(segundos: Long): String {
    val horas = segundos / 3600
    val minutos = (segundos / 60 % 60).toString().padStart(if (horas > 0) 2 else 1, '0')
    val segundosDia = (segundos % 60).toString().padStart(2, '0')
    return if (horas > 0) "$horas:$minutos:$segundosDia" else "$minutos:$segundosDia"
}

internal fun restante(segundos: Long): String = when {
    segundos >= 3600 -> "${segundos / 3600} h ${segundos / 60 % 60} min"
    segundos >= 60 -> "${segundos / 60} min ${segundos % 60} s"
    else -> "$segundos s"
}

/** "agora", "há 5 min", "há 3 h", "ontem", "há 4 dias"; depois de um mês, a data. */
internal fun haQuanto(instante: Long, agora: Long): String {
    val minutos = ((agora - instante) / 60_000).coerceAtLeast(0)
    val horas = minutos / 60
    val dias = horas / 24
    return when {
        minutos < 1 -> "agora"
        minutos < 60 -> "há $minutos min"
        horas < 24 -> "há $horas h"
        dias == 1L -> "ontem"
        dias < 31 -> "há $dias dias"
        else -> java.time.Instant.ofEpochMilli(instante).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .format(DateTimeFormatter.ofPattern("d 'de' MMM", PtBr))
    }
}

internal fun visualizacoes(quantidade: Long): String = when {
    quantidade >= 1_000_000 -> "${numero(quantidade / 1_000_000.0, 1)} mi de visualizações"
    quantidade >= 1_000 -> "${numero(quantidade / 1_000.0, 1)} mil visualizações"
    quantidade == 1L -> "1 visualização"
    else -> "$quantidade visualizações"
}

internal fun dataPublicacao(valor: String): String = runCatching {
    LocalDate.parse(valor, DateTimeFormatter.BASIC_ISO_DATE)
        .format(DateTimeFormatter.ofPattern("d 'de' MMM 'de' uuuu", PtBr))
}.getOrDefault("")
