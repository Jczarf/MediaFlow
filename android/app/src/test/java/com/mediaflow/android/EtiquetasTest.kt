package com.mediaflow.android

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.armazenamento.nomeDocumento
import com.mediaflow.android.motor.Etiquetas
import com.mediaflow.android.motor.codificarId3
import com.mediaflow.android.motor.etiquetarMp3
import com.mediaflow.android.motor.nomeLegivel
import com.mediaflow.android.motor.tamanhoDoId3

class EtiquetasTest {
    private val som = ByteArray(5_000) { if (it == 0) 0xff.toByte() else if (it == 1) 0xfb.toByte() else (it * 31).toByte() }

    /** Lê os quadros como um player faria. */
    private fun quadros(etiqueta: ByteArray): Map<String, ByteArray> = buildMap {
        var i = 10
        while (i + 10 <= etiqueta.size) {
            val n = (0..3).fold(0) { soma, k -> (soma shl 8) or (etiqueta[i + 4 + k].toInt() and 0xff) }
            put(String(etiqueta, i, 4, Charsets.ISO_8859_1), etiqueta.copyOfRange(i + 10, i + 10 + n))
            i += 10 + n
        }
    }
    private fun texto(corpo: ByteArray) = String(corpo, 3, corpo.size - 3, Charsets.UTF_16LE)

    @Test fun nomeArtistaECapaVaoParaDentroDoMp3SemTocarNoSom() {
        val arquivo = File.createTempFile("ensaio", ".mp3")
        try {
            arquivo.writeBytes(som)
            val capa = ByteArray(300) { it.toByte() }
            etiquetarMp3(arquivo, Etiquetas("Canção 😍", "Artista", "Playlist", 3, capa))
            val bytes = arquivo.readBytes()
            val fim = tamanhoDoId3(bytes).toInt()
            assertArrayEquals(som, bytes.copyOfRange(fim, bytes.size))
            val lidos = quadros(bytes.copyOf(fim))
            assertEquals("Canção 😍", texto(lidos.getValue("TIT2")))
            assertEquals("Artista", texto(lidos.getValue("TPE1")))
            assertEquals("Playlist", texto(lidos.getValue("TALB")))
            assertEquals("3", texto(lidos.getValue("TRCK")))
            assertTrue(lidos.getValue("APIC").takeLast(300).toByteArray().contentEquals(capa))
            // Etiquetar de novo troca, em vez de empilhar.
            etiquetarMp3(arquivo, Etiquetas("Outro nome"))
            val outra = arquivo.readBytes()
            assertEquals(setOf("TIT2"), quadros(outra.copyOf(tamanhoDoId3(outra).toInt())).keys)
            assertArrayEquals(som, outra.copyOfRange(tamanhoDoId3(outra).toInt(), outra.size))
        } finally { arquivo.delete() }
    }

    @Test fun arquivoSemEtiquetaComecaNoSom() {
        assertEquals(0L, tamanhoDoId3(som.copyOf(10)))
        assertEquals(0L, tamanhoDoId3(ByteArray(3)))
        // 10 bytes de cabeçalho e um corpo de 257, em grupos de 7 bits.
        assertEquals(267L, tamanhoDoId3("ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 2, 1)))
        assertEquals(tamanhoDoId3(codificarId3(Etiquetas("a", capaJpeg = ByteArray(70_000)))), codificarId3(Etiquetas("a", capaJpeg = ByteArray(70_000))).size.toLong())
    }

    @Test fun nomesDeArquivoViramNomesDeGente() {
        assertEquals("trailer", nomeLegivel("trailer.mp4"))
        assertEquals("Minha música nova", nomeLegivel("Minha_música_nova.mp3"))
        assertEquals("snake_case fica", nomeLegivel("snake_case fica.mp3"))
        assertEquals("sem extensao", nomeLegivel("sem_extensao"))
        assertEquals("Um título.mp3", nomeDocumento("Um título...", "mp3"))
        assertEquals("Reticências.mp3", nomeDocumento("Reticências…", "mp3"))
    }
}
