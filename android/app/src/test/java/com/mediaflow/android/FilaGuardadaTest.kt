package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mediaflow.android.reproducao.FilaGuardada
import com.mediaflow.android.reproducao.GuardaDaFila
import com.mediaflow.android.reproducao.desembaralhar
import com.mediaflow.android.reproducao.embaralhar
import com.mediaflow.android.reproducao.restaDoSono

class FilaGuardadaTest {
    @get:Rule val pasta = TemporaryFolder()
    private val fila = FilaGuardada(listOf("a", "b", "c", "b"), 2, 61_000, acompanha = true, aleatorio = true, repeticao = 2, velocidade = 1.25f, original = listOf("b", "a", "b", "c"))

    @Test
    fun voltaIgualEEncerrarApaga() {
        val arquivo = pasta.root.resolve("fila.json")
        GuardaDaFila(arquivo).guardar(fila)
        assertEquals(fila, GuardaDaFila(arquivo).ler())
        // Também sem ter lido antes.
        GuardaDaFila(arquivo).guardar(null)
        assertFalse(arquivo.exists())
        assertNull(GuardaDaFila(arquivo).ler())
    }

    @Test
    fun arquivoRuimOuVazioNaoAbreFila() {
        val arquivo = pasta.newFile("fila.json")
        for (texto in listOf("", "{", """{"ids":[]}""", """{"ids":"x"}""")) { arquivo.writeText(texto); assertNull(GuardaDaFila(arquivo).ler()) }
        arquivo.writeText("""{"ids":["a"],"indice":9,"ms":-5,"repeticao":7,"velocidade":99}""")
        assertEquals(FilaGuardada(listOf("a"), 0, 0, repeticao = 2, velocidade = 4f), GuardaDaFila(arquivo).ler())
    }

    @Test
    fun faixaExcluidaDaLugarASeguinteDoComeco() {
        assertEquals(fila, fila.semAusentes { true })
        assertEquals(fila.copy(ids = listOf("b", "c", "b"), indice = 1), fila.semAusentes { it != "a" })
        assertEquals(fila.copy(ids = listOf("a", "b", "b"), indice = 2, ms = 0), fila.semAusentes { it != "c" })
        assertEquals(fila.copy(ids = listOf("a"), indice = 0, ms = 0), fila.semAusentes { it == "a" })
        assertNull(fila.semAusentes { false })
    }

    @Test
    fun tempoQueFaltaParaDormir() {
        assertNull(restaDoSono(0, 5))
        assertEquals("no fim", restaDoSono(SonoNoFimDaFaixa, 5))
        assertEquals("30 min", restaDoSono(1_800_000, 1))
        assertEquals("1 min", restaDoSono(1_800_000, 1_799_000))
        assertEquals("1 min", restaDoSono(1_000, 9_000))
    }

    @Test
    fun oSorteioComecaNaFaixaAtualENaoPerdeNenhuma() {
        repeat(50) { semente ->
            val ordem = embaralhar(12, 7, kotlin.random.Random(semente))
            assertEquals(7, ordem.first())
            assertEquals((0 until 12).toSet(), ordem.toSet())
            assertEquals(12, ordem.size)
        }
        assertEquals(listOf(0), embaralhar(1, 0))
    }

    private fun volta(fila: List<String>, original: List<String>, atual: Int) = desembaralhar(fila, original, atual).map(fila::get)

    @Test
    fun desligarOSorteioDevolveAOrdemDeAntes() {
        val original = listOf("a", "b", "c", "d", "e")
        assertEquals(original, volta(listOf("c", "e", "a", "d", "b"), original, 0))
        // O que saiu da fila não volta, e o que foi baixado durante o sorteio fica no fim.
        assertEquals(listOf("a", "b", "c", "e", "nova"), volta(listOf("c", "e", "a", "b", "nova"), original, 1))
        // "Tocar a seguir" continua sendo a seguir.
        assertEquals(listOf("a", "b", "c", "x", "y", "d", "e"), volta(listOf("c", "x", "y", "e", "a", "d", "b"), original, 0))
        assertEquals(listOf("x", "a", "b", "c", "d", "e"), volta(listOf("c", "x", "e", "a", "d", "b"), original, 1))
    }

    @Test
    fun faixaRepetidaNaFilaNaoSeMultiplica() {
        val fila = listOf("a", "b", "a", "c")
        val ordem = desembaralhar(fila, listOf("a", "a", "b", "c"), 2)
        assertEquals(setOf(0, 1, 2, 3), ordem.toSet())
        assertEquals(4, ordem.size)
        assertEquals(listOf("a", "a", "b", "c"), ordem.map(fila::get))
        assertEquals(0, ordem.indexOf(2))
    }

    @Test
    fun saidaDeSomComFalhaNaoCondenaOArquivo() {
        assertTrue(falhaDoSom(5_001))
        assertFalse(falhaDoSom(2_005))
        assertFalse(falhaDoSom(4_001))
    }

    @Test
    fun widgetPedeABibliotecaInteira() {
        assertNull(filaInteira(emptyList(), aleatorio = true))
        assertEquals(FilaGuardada(listOf("a", "b", "c"), 0, 0, acompanha = true), filaInteira(listOf("a", "b", "c"), aleatorio = false))
        val ordem = List(30) { "$it" }
        val sorteada = filaInteira(ordem, aleatorio = true, acaso = kotlin.random.Random(7))!!
        assertTrue(sorteada.aleatorio && sorteada.acompanha)
        assertEquals(ordem, sorteada.original)
        assertNotEquals(ordem, sorteada.ids)
        assertEquals(ordem.toSet(), sorteada.ids.toSet())
    }
}
