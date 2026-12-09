package com.mediaflow.android

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.motor.InicioCabecalho
import com.mediaflow.android.motor.MaximoMoov
import com.mediaflow.android.motor.localizarMoov

/** Localização da caixa moov para a inspeção local de MP4 remotos. */
class InspecaoMp4Test {
    private fun caixa(tipo: String, tamanho: Long, conteudo: Int = 0): ByteArray {
        val bytes = ByteBuffer.allocate(8 + conteudo)
        bytes.putInt(tamanho.toInt()).put(tipo.toByteArray(Charsets.ISO_8859_1))
        return bytes.array()
    }

    private fun caixa64(tipo: String, tamanho: Long): ByteArray =
        ByteBuffer.allocate(16).putInt(1).put(tipo.toByteArray(Charsets.ISO_8859_1)).putLong(tamanho).array()

    @Test
    fun `moov no inicio dispensa outra busca`() {
        val arquivo = caixa("ftyp", 24, 16) + caixa("moov", 100, 92) + caixa("mdat", 5_000_000)
        val faixa = localizarMoov(arquivo.copyOf(InicioCabecalho.coerceAtMost(arquivo.size)), 5_000_124) { error("não deveria buscar") }
        assertTrue(faixa!!.isEmpty())
    }

    @Test
    fun `moov no fim e buscado pelo deslocamento`() {
        val mdat = 3_000_000L
        val inicio = caixa("ftyp", 24, 16) + caixa("mdat", mdat)
        val total = 24 + mdat + 2_000
        val cabecas = mapOf(24 + mdat to caixa("moov", 2_000))
        val faixa = localizarMoov(inicio, total) { cabecas[it] }
        assertEquals((24 + mdat) until total, faixa)
    }

    @Test
    fun `mdat com tamanho de 64 bits`() {
        val mdat = 5_000_000_000L
        val inicio = caixa("ftyp", 24, 16) + caixa64("mdat", mdat)
        val total = 24 + mdat + 500
        val faixa = localizarMoov(inicio, total) { if (it == 24 + mdat) caixa("moov", 500) else null }
        assertEquals((24 + mdat) until total, faixa)
    }

    @Test
    fun `limites recusam caixas invalidas ou moov grande demais`() {
        assertNull(localizarMoov(caixa("ftyp", 4), 100) { null })                          // tamanho menor que o cabeçalho
        assertNull(localizarMoov(caixa("ftyp", 24, 16), null) { null })                     // fim sem moov e sem total
        val inicio = caixa("ftyp", 24, 16) + caixa("mdat", 1_000)
        assertNull(localizarMoov(inicio, 1_024 + MaximoMoov + 10) { caixa("moov", MaximoMoov + 10) })
        assertNull(localizarMoov(inicio, 2_000) { null })                                   // servidor não entregou a cabeça
    }
}
