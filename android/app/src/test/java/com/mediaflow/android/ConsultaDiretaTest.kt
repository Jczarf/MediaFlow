package com.mediaflow.android

import java.net.URI
import java.net.SocketTimeoutException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.clienteConsulta
import com.mediaflow.android.motor.clienteHttp
import com.mediaflow.android.motor.consultarArquivo

class ConsultaDiretaTest {
    private val uri = URI("https://example.com/video.mp4")

    @Test
    fun usaGetComRangeUmaVezELeTamanhoCompleto() {
        var chamadas = 0
        val cliente = OkHttpClient.Builder().addInterceptor { cadeia ->
            chamadas++
            val pedido = cadeia.request()
            assertEquals("GET", pedido.method)
            assertEquals("bytes=0-0", pedido.header("Range"))
            Response.Builder().request(pedido).protocol(Protocol.HTTP_1_1)
                .code(206).message("Partial Content").header("Content-Type", "video/mp4")
                .header("Content-Range", "bytes 0-0/12345").header("Content-Length", "1")
                .body(byteArrayOf(0).toResponseBody()).build()
        }.build()
        val consulta = consultarArquivo(uri, null, cliente)
        assertEquals(1, chamadas)
        assertEquals(12345L, consulta.opcoes.single().tamanho)
    }

    @Test
    fun respostaParcialSemTotalNaoUsaTamanhoDoFragmento() {
        val cliente = OkHttpClient.Builder().addInterceptor { cadeia ->
            Response.Builder().request(cadeia.request()).protocol(Protocol.HTTP_1_1)
                .code(206).message("Partial Content").header("Content-Type", "video/mp4")
                .header("Content-Length", "1").body(byteArrayOf(0).toResponseBody()).build()
        }.build()
        assertEquals(-1L, consultarArquivo(uri, null, cliente).opcoes.single().tamanho)
    }

    @Test
    fun servidorSemRangePodeRetornarArquivoInteiro() {
        val cliente = OkHttpClient.Builder().addInterceptor { cadeia ->
            Response.Builder().request(cadeia.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").header("Content-Type", "video/mp4")
                .header("Content-Length", "12345").body(byteArrayOf(0).toResponseBody()).build()
        }.build()
        assertEquals(12345L, consultarArquivo(uri, null, cliente).opcoes.single().tamanho)
    }

    @Test
    fun falhasHttpNaoDisparamNovaConsulta() {
        for (codigo in listOf(403, 404, 429, 503)) {
            var chamadas = 0
            val cliente = OkHttpClient.Builder().addInterceptor { cadeia ->
                chamadas++
                Response.Builder().request(cadeia.request()).protocol(Protocol.HTTP_1_1)
                    .code(codigo).message("Falha").body("".toResponseBody()).build()
            }.build()
            assertThrows(ErroMidia::class.java) { consultarArquivo(uri, null, cliente) }
            assertEquals(1, chamadas)
        }
    }

    @Test
    fun timeoutNaoDisparaNovaConsultaELimiteNaoAfetaDownload() {
        var chamadas = 0
        val cliente = OkHttpClient.Builder().addInterceptor {
            chamadas++
            throw SocketTimeoutException("timeout")
        }.build()
        assertThrows(ErroMidia::class.java) { consultarArquivo(uri, null, cliente) }
        assertEquals(1, chamadas)
        assertEquals(15000, clienteConsulta.callTimeoutMillis)
        assertEquals(0, clienteHttp.callTimeoutMillis)
    }
}
