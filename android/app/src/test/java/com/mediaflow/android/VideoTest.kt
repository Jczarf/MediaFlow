package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mediaflow.android.reproducao.Arraste
import com.mediaflow.android.reproducao.Posicoes
import com.mediaflow.android.reproducao.alcanceDoArraste
import com.mediaflow.android.reproducao.arrasteDe
import com.mediaflow.android.reproducao.recuoDosBotoes
import com.mediaflow.android.reproducao.rotuloDaVelocidade
import com.mediaflow.android.reproducao.subidaDaLegenda
import com.mediaflow.android.reproducao.valeLembrar

class VideoTest {
    @get:Rule val pasta = TemporaryFolder()

    private fun esperar(condicao: () -> Boolean) {
        val limite = System.nanoTime() + 3_000_000_000
        while (!condicao()) { check(System.nanoTime() < limite) { "Não gravou" }; Thread.sleep(5) }
    }

    @Test
    fun soLembraOMeioDeAlgoComprido() {
        val filme = 7_200_000L
        assertFalse(valeLembrar(5_000, filme))
        assertTrue(valeLembrar(1_800_000, filme))
        // Nos créditos já acabou.
        assertFalse(valeLembrar(7_000_000, filme))
        assertFalse(valeLembrar(20_000, 40_000))
        assertFalse(valeLembrar(55_000, 60_000))
    }

    @Test
    fun pontosVoltamDoArquivoEUmArquivoRuimNaoImpedeNada() {
        val arquivo = pasta.newFile("posicoes.json")
        arquivo.writeText("{estragado")
        val p = Posicoes(arquivo) { 42 }
        assertTrue(p.pontos.value.isEmpty())
        p.guardar("a", 60_000, 600_000)
        p.guardar("b", 90_000, 600_000)
        p.guardar("curto", 5_000, 20_000)
        esperar { "\"b\"" in arquivo.readText() }
        val relido = Posicoes(arquivo)
        assertEquals(60_000L, relido.de("a")?.ms)
        assertEquals(.15f, relido.de("b")!!.fracao, .001f)
        assertNull(relido.de("curto"))
        // Visto até o fim: da próxima vez começa do início.
        relido.guardar("a", 599_000, 600_000)
        relido.esquecer(listOf("b", "nunca-existiu"))
        assertTrue(relido.pontos.value.isEmpty())
        esperar { arquivo.readText() == "{}" }
    }

    @Test
    fun guardaSoAsMaisRecentes() {
        var hora = 0L
        val p = Posicoes(pasta.newFile("muitas.json")) { hora++ }
        repeat(450) { p.guardar("v$it", 60_000, 600_000) }
        assertEquals(400, p.pontos.value.size)
        assertNull(p.de("v0"))
        assertNotNull(p.de("v449"))
    }

    @Test
    fun oLadoEADirecaoEscolhemOGesto() {
        assertEquals(Arraste.Tempo, arrasteDe(100f, 1_000f, 30f, 10f))
        assertEquals(Arraste.Brilho, arrasteDe(100f, 1_000f, 5f, -30f))
        assertEquals(Arraste.Volume, arrasteDe(900f, 1_000f, 5f, 30f))
        assertEquals(Arraste.Fechar, arrasteDe(500f, 1_000f, 5f, 30f))
        assertNull(arrasteDe(500f, 1_000f, 5f, -30f))
    }

    @Test
    fun arrastoCurtoEFinoConformeADuracao() {
        assertEquals(11_000L, alcanceDoArraste(11_000))
        assertEquals(60_000L, alcanceDoArraste(300_000))
        assertEquals(900_000L, alcanceDoArraste(7_200_000))
    }

    @Test
    fun velocidadeSemCasasSobrando() {
        assertEquals(listOf("0,5×", "1×", "1,25×", "2×"), listOf(.5f, 1f, 1.25f, 2f).map(::rotuloDaVelocidade))
    }

    /** Alturas em dp: o S25 deitado, um celular maior, um tablet e os dois em pé, com um filme bem largo no meio da tela. */
    @Test
    fun legendaNaoFicaPorBaixoDoBotaoNemDaBarra() {
        for ((tela, sobra) in listOf(360f to 0f, 411f to 0f, 800f to 0f, 780f to 314f, 891f to 359f)) for (texto in listOf(33f, 54f)) {
            val pe = tela - sobra - subidaDaLegenda(tela, sobra, texto, controles = true)
            val botao = tela / 2 - recuoDosBotoes(tela, comLegenda = true)
            assertTrue("$tela dp: a legenda toca o botão", pe - texto >= botao + 38f)
            assertTrue("$tela dp: a legenda toca a barra", pe <= tela - 132f)
            assertTrue("$tela dp: o botão toca o título", botao - 38f >= 68f)
        }
        assertEquals("sem legenda, o botão fica no meio", 0f, recuoDosBotoes(360f, comLegenda = false))
        assertEquals(12f, subidaDaLegenda(360f, 0f, 54f, controles = false))
    }
}
