package com.mediaflow.android.reproducao

import java.io.File
import java.util.Locale

/** Legenda publicada junto do vídeo, em WebVTT, na área do app. */
internal data class Legenda(val idioma: String, val arquivo: File)

private val IdiomaValido = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*")

/** "Português (Brasil)": o nome do idioma na língua de quem usa o app. */
internal fun nomeDoIdioma(codigo: String): String =
    Locale.forLanguageTag(codigo).getDisplayName(Locale.forLanguageTag("pt-BR")).ifBlank { codigo }.replaceFirstChar(Char::uppercaseChar)

/** Um arquivo por idioma: `<id>.<idioma>.vtt`. Saem junto com a mídia. */
internal class Legendas(private val pasta: File) {
    fun guardar(id: String, idioma: String, texto: String) {
        if (!IdiomaValido.matches(idioma)) return
        pasta.mkdirs()
        File(pasta, "$id.$idioma.vtt").writeText(texto)
    }

    /** Português primeiro; depois, na ordem dos nomes. */
    fun de(id: String): List<Legenda> = pasta.listFiles { f -> f.name.startsWith("$id.") && f.name.endsWith(".vtt") }.orEmpty()
        .map { Legenda(it.name.removePrefix("$id.").removeSuffix(".vtt"), it) }.filter { IdiomaValido.matches(it.idioma) }
        .sortedWith(compareBy({ !it.idioma.startsWith("pt") }, { nomeDoIdioma(it.idioma) }))

    fun apagar(id: String) { de(id).forEach { it.arquivo.delete() } }
}
