package com.mediaflow.android

import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.FimDaBusca
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.PlataformaPediuPausa
import com.mediaflow.android.biblioteca.autorDaResposta
import com.mediaflow.android.biblioteca.autorPeloEndereco
import com.mediaflow.android.biblioteca.consultarAutor
import com.mediaflow.android.biblioteca.podeTerAutor
import com.mediaflow.android.biblioteca.videoDoYouTube
import com.mediaflow.android.sistema.contarNovidades
import com.mediaflow.android.ui.resumoDaBusca
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

/** O que só acontece com quem vem de uma versão anterior. */
class AtualizacaoDaBibliotecaTest {
    private fun midia(origem: String, plataforma: String = "", autor: String = "", audio: Boolean = true) =
        Midia("id", "Título", origem, Estado.Disponivel, plataforma = plataforma, autor = autor, audio = audio)

    @Test
    fun novidadesSoParaQuemAtualizouEPorUmaSemana() {
        val dia = 86_400_000L
        assertTrue(contarNovidades(0, 1_000, 5_000, 6_000))
        assertFalse("instalação nova", contarNovidades(0, 5_000, 5_000, 6_000))
        assertFalse("já viu", contarNovidades(26, 1_000, 5_000, 6_000))
        assertTrue(contarNovidades(25, 1_000, 5_000, 5_000 + 6 * dia))
        assertFalse("não é mais novidade", contarNovidades(0, 1_000, 5_000, 5_000 + 8 * dia))
    }

    @Test
    fun enderecoJaDizQuemPublicou() {
        assertEquals("fulana.oficial", autorPeloEndereco(midia("https://www.tiktok.com/@fulana.oficial/video/7000000000000000000", "tiktok")))
        assertEquals("fulana", autorPeloEndereco(midia("https://x.com/fulana/status/1800000000000000000", "x")))
        assertNull("caminho genérico do X", autorPeloEndereco(midia("https://x.com/i/status/1800000000000000000", "x")))
        // Link curto: vale o endereço que a consulta confirmou.
        assertEquals("perfil", autorPeloEndereco(midia("https://vm.tiktok.com/ZM123456/", "tiktok").copy(origemResolvida = "https://www.tiktok.com/@perfil/video/7000000000000000000")))
        for (outro in listOf("https://www.instagram.com/reel/AbCdEf12345/", "https://exemplo.org/@x/video/1", "")) assertNull(outro, autorPeloEndereco(midia(outro)))
    }

    @Test
    fun soPerguntaDoQueNaoTemNome() {
        val youtube = midia("https://www.youtube.com/watch?v=abcdefghijk", "youtube")
        assertEquals("abcdefghijk", videoDoYouTube(youtube))
        assertTrue(podeTerAutor(youtube))
        assertFalse(podeTerAutor(youtube.copy(autor = "Alguém")))
        assertFalse(podeTerAutor(youtube.copy(estado = Estado.Falhou)))
        assertFalse("sem como saber", podeTerAutor(midia("https://www.instagram.com/reel/AbCdEf12345/", "instagram")))
        assertTrue("importado com etiqueta possível", podeTerAutor(midia("").copy(vinculoRecuperado = true)))
        assertFalse(podeTerAutor(midia("", audio = false).copy(vinculoRecuperado = true)))
    }

    private fun servidor(codigo: Int, corpo: String) = OkHttpClient.Builder().addInterceptor { c ->
        assertEquals("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3Dabcdefghijk", c.request().url.toString())
        Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(codigo).message("x").body(corpo.toResponseBody()).build()
    }.build()

    @Test
    fun respostaDaPlataforma() {
        assertEquals("Fulano", consultarAutor("abcdefghijk", servidor(200, """{"author_name":"Fulano - Topic","title":"x"}""")))
        for (codigo in listOf(400, 401, 403, 404)) assertNull(consultarAutor("abcdefghijk", servidor(codigo, "Unauthorized")))
        assertThrows(PlataformaPediuPausa::class.java) { consultarAutor("abcdefghijk", servidor(429, "")) }
        assertThrows(IOException::class.java) { consultarAutor("abcdefghijk", servidor(503, "")) }
        for (ruim in listOf("", "<html>", "[]", """{"author_name":""}""", """{"title":"x"}""")) assertNull(ruim, autorDaResposta(ruim))
    }

    @Test
    fun resumoDizOQueAconteceu() {
        assertEquals("1 mídia ganhou o nome do artista.", resumoDaBusca(FimDaBusca(1)))
        assertEquals("Nenhum nome novo foi encontrado.", resumoDaBusca(FimDaBusca(0)))
        assertEquals("40 mídias ganharam o nome do artista. Parou.", resumoDaBusca(FimDaBusca(40, "Parou.")))
        assertEquals("Parou.", resumoDaBusca(FimDaBusca(0, "Parou.")))
    }
}
