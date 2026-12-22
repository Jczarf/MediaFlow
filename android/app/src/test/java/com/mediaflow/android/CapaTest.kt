package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.AreaUtil
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.areaUtil
import com.mediaflow.android.biblioteca.enderecosDaCapa
import com.mediaflow.android.biblioteca.ondaDaCapa
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.conteudoDoQuadro
import com.mediaflow.android.motor.notaDoQuadro
import com.mediaflow.android.transferencias.erroComum
import com.mediaflow.android.ui.haQuanto
import com.mediaflow.android.ui.matizDaFamilia

class CapaTest {
    private fun quadro(claros: Int, cor: Int, fundo: Int) = IntArray(576) { if (it < claros) cor else fundo }

    @Test fun quadroPretoLetreiroECeuVazioPerdemParaUmaCena() {
        val preto = 0xff000000.toInt()
        val cinza = 0xff808080.toInt()
        assertEquals(0f, conteudoDoQuadro(IntArray(0)), 0f)
        assertEquals(0f, notaDoQuadro(quadro(0, cinza, preto)), 0f)
        assertEquals(0f, conteudoDoQuadro(quadro(0, cinza, 0xffffffff.toInt())), 0f)
        val cena = notaDoQuadro(IntArray(576) { val l = 30 + it * 7 % 200; (0xff shl 24) or (l shl 16) or (l shl 8) or l })
        val letreiro = notaDoQuadro(quadro(40, 0xfff0f0f0.toInt(), preto))
        val ceu = notaDoQuadro(quadro(0, preto, 0xff70a8d0.toInt()))
        assertTrue("$cena > $ceu", cena > ceu)
        assertTrue("$cena > $letreiro", cena > letreiro)
    }

    /** Imagem de teste: preta fora da área, clara dentro. */
    private fun area(largura: Int, altura: Int, util: AreaUtil) =
        areaUtil(largura, altura) { x, y -> if (x in util.esquerda until util.direita && y in util.topo until util.base) 140 else 6 }

    @Test fun faixasPretasSaemSoQuandoVemEmPar() {
        val filme = area(1280, 720, AreaUtil(0, 90, 1280, 630))
        assertEquals(0 to 1280, filme.esquerda to filme.direita)
        assertTrue("$filme", filme.topo in 90..96 && filme.base in 624..630)
        // Miniatura 4:3 do YouTube com um filme largo dentro.
        val pequena = area(480, 360, AreaUtil(0, 78, 480, 282))
        assertTrue("$pequena", pequena.topo in 78..81 && pequena.base in 279..282)
        // Vídeo em pé dentro de um quadro deitado.
        val emPe = area(1280, 720, AreaUtil(437, 0, 843, 720))
        assertTrue("$emPe", emPe.esquerda in 437..443 && emPe.direita in 837..843 && emPe.topo == 0)
        // Céu escuro só em cima e imagem toda escura são parte da cena.
        assertEquals(AreaUtil(0, 0, 1280, 720), area(1280, 720, AreaUtil(0, 200, 1280, 720)))
        assertEquals(AreaUtil(0, 0, 1280, 720), areaUtil(1280, 720) { _, _ -> 5 })
        assertEquals(AreaUtil(0, 0, 1280, 720), areaUtil(1280, 720) { _, _ -> 150 })
    }

    @Test fun capaDoYouTubeEBuscadaNaMelhorResolucao() {
        val id = "aqz-KE-bpKQ"
        fun midia(miniatura: String, origem: String = "https://www.youtube.com/watch?v=$id") = Midia("1", "t", origem, Estado.Disponivel, miniatura = miniatura, plataforma = "youtube")
        val daPlaylist = enderecosDaCapa(midia("https://i.ytimg.com/vi/$id/hqdefault.jpg?sqp=x"))
        assertEquals("https://i.ytimg.com/vi/$id/maxresdefault.jpg", daPlaylist.first())
        assertTrue(daPlaylist.indexOf("https://i.ytimg.com/vi/$id/hqdefault.jpg?sqp=x") > 1)
        // Áudio trazido de outro lugar: sem miniatura gravada, mas com o vídeo conhecido.
        assertEquals("https://i.ytimg.com/vi/$id/maxresdefault.jpg", enderecosDaCapa(midia("")).first())
        val webp = "https://i.ytimg.com/vi_webp/$id/maxresdefault.webp"
        assertEquals(webp, enderecosDaCapa(midia(webp)).first())
        assertEquals(emptyList<String>(), enderecosDaCapa(Midia("1", "t", "", Estado.Disponivel)))
    }

    @Test fun ondaDaCapaDesenhadaRepeteParaAMesmaMidia() {
        assertEquals(ondaDaCapa("abc", 7), ondaDaCapa("abc", 7))
        assertNotEquals(ondaDaCapa("abc", 7), ondaDaCapa("abd", 7))
        assertTrue(ondaDaCapa("abc", 7).all { it in 0f..1f })
    }

    @Test fun tempoDesdeODownload() {
        val agora = 1_800_000_000_000L
        val minuto = 60_000L
        assertEquals("agora", haQuanto(agora - 20_000, agora))
        // Relógio do aparelho atrasado depois do download.
        assertEquals("agora", haQuanto(agora + 5 * minuto, agora))
        assertEquals("há 5 min", haQuanto(agora - 5 * minuto, agora))
        assertEquals("há 3 h", haQuanto(agora - 200 * minuto, agora))
        assertEquals("ontem", haQuanto(agora - 30 * 60 * minuto, agora))
        assertEquals("há 4 dias", haQuanto(agora - 4 * 24 * 60 * minuto, agora))
    }

    @Test fun coresQuentesFicamNoVermelhoDaLogo() {
        listOf(0f, 14f, 35f, 70f).forEach { assertTrue("$it", matizDaFamilia(it) in 354f..360f) }
        assertEquals(210f, matizDaFamilia(210f), 0f)
    }

    @Test fun erroRepetidoNaPlaylistEDitoUmaVez() {
        fun falha(id: String, erro: String) = Midia(id, id, "", Estado.Falhou, erro = erro)
        assertEquals("limite", erroComum(listOf(falha("a", "limite"), falha("b", "limite"))))
        assertNull(erroComum(listOf(falha("a", "limite"), falha("b", "rede"))))
        assertNull(erroComum(listOf(falha("a", "limite"))))
        assertNull(erroComum(listOf(falha("a", ""), falha("b", ""))))
    }
}
