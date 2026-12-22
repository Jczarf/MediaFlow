package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.armazenamento.nomeDocumento
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.segundosFfmpeg
import com.mediaflow.android.transferencias.LeituraTempo
import com.mediaflow.android.transferencias.PlanoRecorte
import com.mediaflow.android.transferencias.Trecho
import com.mediaflow.android.transferencias.TrechoForaDaMidia
import com.mediaflow.android.transferencias.avaliarTrecho
import com.mediaflow.android.transferencias.cobreTudo
import com.mediaflow.android.transferencias.digitosDe
import com.mediaflow.android.transferencias.digitosDeTempo
import com.mediaflow.android.transferencias.lerTempo
import com.mediaflow.android.transferencias.mascararTempo
import com.mediaflow.android.transferencias.planejarRecorte
import com.mediaflow.android.transferencias.podeRecortar
import com.mediaflow.android.transferencias.recorteConfere

class TrechoTest {
    @Test
    fun `mascara preenche da direita como um cronometro`() {
        assertEquals("", mascararTempo(""))
        assertEquals("0:05", mascararTempo("5"))
        assertEquals("0:45", mascararTempo("45"))
        assertEquals("2:30", mascararTempo("230"))
        assertEquals("10:00", mascararTempo("1000"))
        assertEquals("1:30:00", mascararTempo("13000"))
        assertEquals("12:00:00", mascararTempo("120000"))
        // Colar "2:30" ou digitar letras: só os dígitos contam, no máximo seis.
        assertEquals("230", digitosDeTempo("2:30"))
        assertEquals("123456", digitosDeTempo("12a34:56789"))
        // Apagar o último dígito de "0:30" e de "0:03" volta a "0:00"; digitar sobre "0:00" continua da direita.
        assertEquals("3", digitosDeTempo("0:3"))
        assertEquals("0", digitosDeTempo("0:0"))
        assertEquals("200", digitosDeTempo("0:00200"))
        assertEquals("", digitosDeTempo(""))
    }

    @Test
    fun `leitura valida segundos e minutos`() {
        assertEquals(LeituraTempo.Vazio, lerTempo(""))
        assertEquals(LeituraTempo.Valido(150), lerTempo("230"))
        assertEquals(LeituraTempo.Valido(3_723), lerTempo("10203"))
        assertEquals(LeituraTempo.Invalido("Os segundos vão de 00 a 59."), lerTempo("260"))
        assertTrue((lerTempo("9000") as LeituraTempo.Invalido).mensagem.contains("H:MM:SS"))
        assertEquals(LeituraTempo.Invalido("Os minutos vão de 00 a 59."), lerTempo("16000"))
        assertTrue(lerTempo("2a0") is LeituraTempo.Invalido)
        // Ida e volta pelos atalhos e pela barra.
        for (s in listOf(0L, 5L, 59L, 60L, 150L, 3_599L, 3_600L, 3_723L, 35_999L)) {
            assertEquals(LeituraTempo.Valido(s), lerTempo(digitosDe(s)))
        }
    }

    @Test
    fun `avaliacao explica cada problema no campo certo`() {
        val dez = 600L
        assertEquals(Trecho(150, 540), avaliarTrecho("230", "900", dez).trecho)
        assertEquals("Informe o início.", avaliarTrecho("", "900", dez).erroInicio)
        assertEquals("Informe o fim.", avaliarTrecho("0", "", dez).erroFim)
        assertEquals("Passa da duração da mídia (10:00).", avaliarTrecho("0", "1001", dez).erroFim)
        assertEquals("Começa depois do fim da mídia (10:00).", avaliarTrecho("1000", "1000", dez).erroInicio)
        assertEquals("O fim precisa ser depois do início.", avaliarTrecho("500", "500", dez).erroFim)
        assertEquals("O fim precisa ser depois do início.", avaliarTrecho("500", "430", dez).erroFim)
        assertEquals("Os segundos vão de 00 a 59.", avaliarTrecho("270", "900", dez).erroInicio)
        assertFalse(avaliarTrecho("0", "100", 0).valida)
        // Fim exatamente na duração é permitido; do início ao fim é a mídia inteira.
        assertTrue(avaliarTrecho("0", "1000", dez).trecho!!.cobreTudo(dez))
        assertFalse(avaliarTrecho("1", "1000", dez).trecho!!.cobreTudo(dez))
    }

    @Test
    fun `recorte confere o trecho com a duracao real do arquivo`() {
        assertEquals(PlanoRecorte(150_000, 390_000), planejarRecorte(Trecho(150, 540), 600_000))
        // Até 1 s além do fim é arredondamento: vai até o fim real.
        assertEquals(PlanoRecorte(500_000, 99_400), planejarRecorte(Trecho(500, 600), 599_400))
        val longe = assertThrows(TrechoForaDaMidia::class.java) { planejarRecorte(Trecho(500, 600), 521_000) }
        assertTrue(longe.message!!.startsWith("A mídia baixada tem 8:41; o trecho vai até 10:00."))
        val depois = assertThrows(TrechoForaDaMidia::class.java) { planejarRecorte(Trecho(530, 540), 521_000) }
        assertTrue(depois.message!!.contains("começa em 8:50"))
        assertThrows(TrechoForaDaMidia::class.java) { planejarRecorte(Trecho(1, 2), 0) }
    }

    @Test
    fun `duracao do recorte aceita o quadro-chave anterior so no video`() {
        val plano = PlanoRecorte(5_000, 8_000)
        assertTrue(recorteConfere(plano, 8_020, video = false))
        assertFalse(recorteConfere(plano, 9_000, video = false))
        assertTrue(recorteConfere(plano, 9_000, video = true))
        assertFalse(recorteConfere(plano, 7_000, video = true))
        assertFalse(recorteConfere(plano, 40_000, video = true))
    }

    @Test
    fun `nome do arquivo leva o trecho sem caracteres proibidos`() {
        assertEquals("(2m30s–9m00s)", Trecho(150, 540).sufixo)
        assertEquals("(1h02m03s–1h10m00s)", Trecho(3_723, 4_200).sufixo)
        assertEquals("2:30–9:00", Trecho(150, 540).rotulo)
        assertEquals("Aula (2m30s–9m00s).mp4", nomeDocumento("Aula", "mp4", Trecho(150, 540).sufixo))
        // Título longo: quem encurta é o título, nunca o trecho.
        val nome = nomeDocumento("x".repeat(300), "mp3", Trecho(0, 5).sufixo)
        assertTrue(nome.endsWith(" (0m00s–0m05s).mp3"))
        assertTrue(nome.length <= 124)
        val midia = Midia("id", "Aula: parte 1", "https://exemplo.org", formato = "mp3", trechoInicio = 150, trechoFim = 540)
        assertEquals("Aula - parte 1 (2m30s–9m00s).mp3", midia.nomeArquivo)
        assertEquals("MP3 · trecho 2:30–9:00", midia.copy(qualidade = "").formatoQualidade)
    }

    @Test
    fun `trecho incoerente num registro vira midia inteira`() {
        assertNull(Trecho.deRegistro(-1, -1))
        assertNull(Trecho.deRegistro(10, 10))
        assertNull(Trecho.deRegistro(-5, 10))
        assertEquals(Trecho(0, 10), Trecho.deRegistro(0, 10))
    }

    @Test
    fun `trecho so nas cinco origens em mp4 ou mp3 com duracao`() {
        val video = Opcao("1080", "mp4", altura = 1080)
        val audio = Opcao("mp3", "mp3", audio = true)
        val consulta = Consulta("https://youtu.be/x", "T", "YouTube", duracao = 600, opcoes = listOf(video, audio), idOrigem = "youtube")
        assertTrue(podeRecortar(consulta, video))
        assertTrue(podeRecortar(consulta, audio))
        assertFalse(podeRecortar(consulta.copy(duracao = 0), video))
        assertFalse(podeRecortar(consulta.copy(idOrigem = ""), Opcao("original", "mp4")))
    }

    @Test
    fun `tempo para o ffmpeg nao depende do idioma`() {
        assertEquals("150.000", segundosFfmpeg(150_000))
        assertEquals("0.050", segundosFfmpeg(50))
        assertEquals("3723.400", segundosFfmpeg(3_723_400))
    }
}
