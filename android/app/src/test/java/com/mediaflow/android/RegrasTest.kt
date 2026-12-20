package com.mediaflow.android

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.avaliarTrilhas
import com.mediaflow.android.motor.enderecoHttps
import com.mediaflow.android.motor.extensao
import com.mediaflow.android.sistema.sanitizar
import com.mediaflow.android.transferencias.SemEspaco
import com.mediaflow.android.transferencias.mensagemDeFalha
import com.mediaflow.android.transferencias.podeExportarPara

class RegrasTest {
    @Test
    fun `mensagens de falha separam espaco, conexao e erro generico`() {
        assertEquals(SemEspaco, mensagemDeFalha(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(SemEspaco, mensagemDeFalha(RuntimeException(IOException("No space left on device"))))
        assertTrue("conectar" in mensagemDeFalha(UnknownHostException("exemplo.org")))
        assertTrue("conectar" in mensagemDeFalha(IOException(SocketTimeoutException())))
        assertEquals("Motivo próprio", mensagemDeFalha(ErroMidia("Motivo próprio")))
        assertEquals("Não foi possível salvar a mídia.", mensagemDeFalha(IllegalStateException("interno")))
    }

    @Test
    fun `trilhas definem se a saida e aceita`() {
        assertFalse(avaliarTrilhas(listOf("video/avc", "audio/mp4a-latm"), Esperado.VideoComAudio))
        assertTrue(avaliarTrilhas(listOf("audio/mpeg"), Esperado.Audio))
        assertTrue(avaliarTrilhas(listOf("audio/mp4a-latm"), Esperado.M4a))
        assertThrows(ErroMidia::class.java) { avaliarTrilhas(listOf("audio/opus"), Esperado.M4a) }
        assertThrows(ErroMidia::class.java) { avaliarTrilhas(listOf("video/avc", "audio/mp4a-latm"), Esperado.M4a) }
        assertTrue(avaliarTrilhas(listOf("audio/mp4a-latm"), Esperado.Qualquer))
        assertFalse(avaliarTrilhas(listOf("video/avc"), Esperado.Qualquer))
        assertThrows(ErroMidia::class.java) { avaliarTrilhas(listOf("video/avc"), Esperado.VideoComAudio) }
        assertThrows(ErroMidia::class.java) { avaliarTrilhas(listOf("video/avc"), Esperado.Audio) }
        assertThrows(ErroMidia::class.java) { avaliarTrilhas(emptyList(), Esperado.Qualquer) }
        assertThrows(ErroMidia::class.java) { avaliarTrilhas(listOf("text/vtt"), Esperado.Qualquer) }
    }

    @Test
    fun `diagnostico omite credenciais, cabecalhos e segredos`() {
        assertEquals("ver https://exemplo.org/…", sanitizar("ver https://usuario:senha@exemplo.org/a?b=1"))
        assertEquals("resposta | Cookie: [omitido]", sanitizar("resposta | Cookie: SID=abc; HSID=def"))
        assertEquals("Authorization: [omitido]", sanitizar("Authorization: Bearer abc.def"))
        assertEquals("usou Bearer [omitido] na chamada", sanitizar("usou Bearer abc.def-123 na chamada"))
        assertEquals("falhou token=[omitido] e sessionid=[omitido]", sanitizar("falhou token=xyz e sessionid=42"))
        assertEquals("x-guest-token: [omitido]", sanitizar("x-guest-token: 1234"))
    }

    @Test
    fun `exportacao so grava em documento vazio`() {
        assertTrue(podeExportarPara(0))
        assertFalse(podeExportarPara(10))
        assertFalse(podeExportarPara(null))
    }

    @Test
    fun `diagnostico guarda so o host das urls`() {
        val texto = sanitizar("GET https://rr2---sn.googlevideo.com/videoplayback?sig=abc&ip=1.2.3.4 falhou; ver https://exemplo.org")
        assertEquals("GET https://rr2---sn.googlevideo.com/… falhou; ver https://exemplo.org", texto)
    }

    @Test
    fun `extensao aceita so formatos conhecidos`() {
        assertEquals("mp4", extensao("video/mp4", "x"))
        assertEquals("webm", extensao("application/octet-stream", "Clipe.WEBM"))
        assertThrows(ErroMidia::class.java) { extensao("text/html", "pagina.mp4") }
        assertThrows(ErroMidia::class.java) { extensao(null, "arquivo.exe") }
    }

    @Test
    fun `apenas https sem credenciais e aceito`() {
        assertThrows(ErroMidia::class.java) { enderecoHttps("http://exemplo.org/a.mp4") }
        assertThrows(ErroMidia::class.java) { enderecoHttps("https://usuario:senha@exemplo.org/a.mp4") }
        assertEquals("exemplo.org", enderecoHttps(" https://exemplo.org/a.mp4 ").host)
    }
}
