package com.mediaflow.android.motor

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** O que outros players mostram de uma música: nome, artista, álbum, capa e letra. */
internal class Etiquetas(val titulo: String, val artista: String = "", val album: String = "", val faixa: Int = 0, val capaJpeg: ByteArray? = null, val letra: String = "")

/**
 * Põe as [etiquetas] no começo de um MP3 (ID3v2.3, lido por todos os players),
 * no lugar das que houver. O som não é tocado: só o cabeçalho muda. O arquivo
 * é trocado de uma vez; numa falha, o original continua inteiro.
 */
@Throws(IOException::class)
internal fun etiquetarMp3(arquivo: File, etiquetas: Etiquetas) {
    val temporario = File(arquivo.path + ".etiquetas")
    try {
        val inicio = RandomAccessFile(arquivo, "r").use { leitura ->
            val cabecalho = ByteArray(10)
            if (leitura.length() < 10) 0L else { leitura.readFully(cabecalho); tamanhoDoId3(cabecalho) }
        }
        if (inicio >= arquivo.length()) throw IOException("MP3 sem áudio depois das etiquetas")
        temporario.outputStream().use { saida ->
            saida.write(codificarId3(etiquetas))
            arquivo.inputStream().use { entrada ->
                var falta = inicio
                while (falta > 0) falta -= entrada.skip(falta).also { if (it <= 0) throw IOException("Leitura sem progresso") }
                entrada.copyTo(saida, 256 * 1024)
            }
        }
        if (!temporario.renameTo(arquivo)) throw IOException("Não foi possível substituir o MP3")
    } finally {
        temporario.delete()
    }
}

/** Quantos bytes ocupa a etiqueta ID3v2 que começa em [cabecalho]; 0 quando não há. */
internal fun tamanhoDoId3(cabecalho: ByteArray): Long {
    if (cabecalho.size < 10 || cabecalho[0] != 'I'.code.toByte() || cabecalho[1] != 'D'.code.toByte() || cabecalho[2] != '3'.code.toByte()) return 0
    val corpo = (6..9).fold(0L) { soma, i -> (soma shl 7) or (cabecalho[i].toLong() and 0x7f) }
    val rodape = if (cabecalho[5].toInt() and 0x10 != 0) 10 else 0
    return 10 + corpo + rodape
}

internal fun codificarId3(etiquetas: Etiquetas): ByteArray {
    val quadros = ByteArrayOutputStream()
    fun quadro(id: String, corpo: ByteArray) {
        quadros.write(id.toByteArray(Charsets.ISO_8859_1))
        quadros.write(byteArrayOf((corpo.size ushr 24).toByte(), (corpo.size ushr 16).toByte(), (corpo.size ushr 8).toByte(), corpo.size.toByte(), 0, 0))
        quadros.write(corpo)
    }
    fun texto(id: String, valor: String) {
        // UTF-16 com marca de ordem: acentos e emojis valem em qualquer player.
        if (valor.isNotBlank()) quadro(id, byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) + valor.trim().toByteArray(Charsets.UTF_16LE))
    }
    texto("TIT2", etiquetas.titulo)
    texto("TPE1", etiquetas.artista)
    texto("TALB", etiquetas.album)
    if (etiquetas.faixa > 0) texto("TRCK", etiquetas.faixa.toString())
    etiquetas.capaJpeg?.let { quadro("APIC", byteArrayOf(0) + "image/jpeg".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 3, 0) + it) }
    // Idioma desconhecido ("und") e descrição vazia; a letra vai sem os tempos, que poucos players leem.
    if (etiquetas.letra.isNotBlank()) quadro(
        "USLT", byteArrayOf(1) + "und".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0xff.toByte(), 0xfe.toByte(), 0, 0, 0xff.toByte(), 0xfe.toByte()) +
            etiquetas.letra.trim().toByteArray(Charsets.UTF_16LE),
    )
    val corpo = quadros.toByteArray()
    val tamanho = byteArrayOf((corpo.size ushr 21 and 0x7f).toByte(), (corpo.size ushr 14 and 0x7f).toByte(), (corpo.size ushr 7 and 0x7f).toByte(), (corpo.size and 0x7f).toByte())
    return "ID3".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(3, 0, 0) + tamanho + corpo
}

/** Nome para mostrar a partir do nome de um arquivo: sem a extensão e com espaços no lugar dos traços baixos. */
internal fun nomeLegivel(arquivo: String): String {
    val base = arquivo.substringBeforeLast('.').ifBlank { arquivo }.let { if (' ' in it) it else it.replace('_', ' ').replace('+', ' ') }
    return base.replace(Regex("\\s+"), " ").trim().ifBlank { arquivo }
}
