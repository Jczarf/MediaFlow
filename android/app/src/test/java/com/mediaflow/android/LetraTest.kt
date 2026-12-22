package com.mediaflow.android

import com.mediaflow.android.motor.Etiquetas
import com.mediaflow.android.motor.codificarId3
import com.mediaflow.android.reproducao.Letra
import com.mediaflow.android.reproducao.LinhaDaLetra
import com.mediaflow.android.reproducao.Letras
import com.mediaflow.android.reproducao.lerLetra
import com.mediaflow.android.reproducao.letraDoId3
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LetraTest {
    @get:Rule val pasta = TemporaryFolder()

    @Test
    fun legendaPublicadaViraLetraComTempos() {
        val letra = lerLetra("""WEBVTT
            |Kind: captions
            |Language: pt
            |
            |00:00:01.500 --> 00:00:04.000 align:start position:0%
            |♪ <c.colorE5E5E5>Olá</c>, você ♪
            |
            |intro
            |00:04.000 --> 00:06.250
            |duas linhas
            |numa só &amp; pronto
            |
            |00:06.250 --> 00:07.000
            |duas linhas numa só & pronto
            |
            |00:07.000 --> 00:08.000
            |&nbsp;
            |
            |01:00:09.007 --> 01:00:10.000
            |fim""".trimMargin())!!
        assertEquals(listOf(LinhaDaLetra(1_500, "Olá, você"), LinhaDaLetra(4_000, "duas linhas numa só & pronto"), LinhaDaLetra(3_609_007, "fim")), letra.linhas)
        assertTrue(letra.sincronizada)
        assertEquals(-1, letra.linhaEm(1_499)); assertEquals(0, letra.linhaEm(1_500)); assertEquals(1, letra.linhaEm(500_000)); assertEquals(2, letra.linhaEm(Long.MAX_VALUE))
        // SRT usa vírgula no tempo.
        assertEquals(listOf(LinhaDaLetra(2_040, "Oi")), lerLetra("1\n00:00:02,040 --> 00:00:03,000\nOi\n")!!.linhas)
    }

    @Test
    fun lrcComEtiquetasRefraoEAjuste() {
        val letra = lerLetra("[ar:Alguém]\n[offset:+500]\n[00:10.5] <00:10.50>pri<00:11.00>meira\n[01:00.00][00:20.00]refrão\nsegue o refrão\n[00:15]\n[00:12:25]outra")!!
        assertEquals(
            listOf(LinhaDaLetra(10_000, "primeira"), LinhaDaLetra(11_750, "outra"), LinhaDaLetra(14_500, ""), LinhaDaLetra(19_500, "refrão"), LinhaDaLetra(19_500, "segue o refrão"), LinhaDaLetra(59_500, "refrão")),
            letra.linhas,
        )
        // Escrever e ler de novo não muda nada além dos milésimos.
        assertEquals(letra, lerLetra(letra.escrever()))
        assertEquals("[00:10.00] primeira", letra.escrever().lines().first())
    }

    @Test
    fun textoPuroGuardaAsEstrofesENadaAcompanha() {
        val letra = lerLetra("\uFEFF\n\n  um  verso \r\noutro\n\n\n\nrefrão [2x]\n\n")!!
        assertEquals(listOf("um verso", "outro", "", "refrão [2x]"), letra.linhas.map { it.texto })
        assertFalse(letra.sincronizada)
        assertEquals(-1, letra.linhaEm(5_000))
        for (vazio in listOf("", " \n\t\n", "WEBVTT\n\n00:01.000 --> 00:02.000\n♪ ♪\n", "[ar:x]\n[00:01.00]\n")) assertNull(vazio, lerLetra(vazio))
    }

    @Test
    fun letraDentroDoMp3() {
        val texto = "Canção número um\nlinha com emoji 🎧\n\nfim"
        val mp3 = codificarId3(Etiquetas("Título", "Artista", capaJpeg = ByteArray(9_000) { 7 }, letra = texto)) + ByteArray(600)
        assertEquals(texto, letraDoId3(mp3.inputStream()))
        assertNull(letraDoId3(codificarId3(Etiquetas("Sem letra")).inputStream()))
        // ID3v2.4 gravado por outro programa: UTF-8 e tamanhos de sete bits.
        val corpo = byteArrayOf(3) + "por".toByteArray() + "desc".toByteArray() + 0 + "olá\r\nmundo".toByteArray() + 0
        val quadro = "USLT".toByteArray() + byteArrayOf(0, 0, (corpo.size shr 7).toByte(), (corpo.size and 0x7f).toByte(), 0, 0) + corpo
        assertEquals("olá\nmundo", letraDoId3(("ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, quadro.size.toByte()) + quadro).inputStream()))
        // Cortado, adulterado ou de outro tipo: sem letra, sem exceção.
        for (n in listOf(0, 5, 10, 60, 9_000)) assertNull(letraDoId3(mp3.copyOf(n).inputStream()))
        val torto = mp3.copyOf().also { it[14] = 0x7f }
        assertNull(letraDoId3(torto.inputStream()))
        assertNull(letraDoId3(ByteArray(2_000) { (it * 31).toByte() }.inputStream()))
    }

    @Test
    fun guardaTrocaETira() {
        val letras = Letras(pasta.root.resolve("letras"))
        assertNull(letras.texto("a"))
        letras.guardar("a", "  uma\r\nletra \n")
        assertEquals("uma\nletra", letras.texto("a"))
        assertEquals(1, letras.versao.value)
        letras.guardar("a", " \n ")
        assertNull(letras.texto("a"))
        assertEquals(2, letras.versao.value)
        letras.guardar("b", "x"); letras.apagar("b"); assertNull(letras.texto("b"))
    }
}
