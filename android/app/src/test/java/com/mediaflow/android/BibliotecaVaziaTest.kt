package com.mediaflow.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.MotivoDoVazio
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.OrigemDireta
import com.mediaflow.android.biblioteca.OrigemLocal
import com.mediaflow.android.biblioteca.Saida
import com.mediaflow.android.biblioteca.contarOrigens
import com.mediaflow.android.biblioteca.explicarVazio
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.ui.Falta

class BibliotecaVaziaTest {
    private fun midia(titulo: String, audio: Boolean = false, plataforma: String = "") =
        Midia(UUID.randomUUID().toString(), titulo, "", Estado.Disponivel, audio = audio, plataforma = plataforma)

    private val nenhuma = OrganizacaoBiblioteca()
    private fun saidas(v: MotivoDoVazio) = v.saidas.map { it.first }

    @Test
    fun filtroDizOQueHaNoLugar() {
        val videos = List(4) { midia("Curta $it") }
        val musica = midia("Trilha", audio = true)
        val v = explicarVazio(videos + musica, videos, nenhuma, "", true, "", emColecao = true)
        assertEquals("Nenhum áudio nesta coleção", v.titulo)
        assertEquals("Os 4 arquivos dela são vídeos.", v.texto)
        assertEquals(Falta.Musica, v.falta)
        assertEquals(listOf(Saida.TirarFiltros to "Ver os 4 vídeos", Saida.AdicionarArquivos to "Adicionar arquivos à coleção"), v.saidas)
        // Sem nenhum áudio fora dela, não há o que adicionar para resolver.
        assertEquals(listOf(Saida.TirarFiltros), saidas(explicarVazio(videos + midia("Outro"), videos, nenhuma, "", true, "", true)))
        val um = explicarVazio(listOf(musica), listOf(musica), nenhuma, "", false, "", false)
        assertEquals("O único arquivo daqui é um áudio.", um.texto)
        assertEquals("Ver o áudio", um.saidas.first().second)
    }

    @Test
    fun origemEntraNoTitulo() {
        val salvos = listOf(midia("A", plataforma = Origem.TikTok.id), midia("B", audio = true))
        val v = explicarVazio(salvos, salvos, nenhuma, "", true, Origem.TikTok.id, false)
        assertEquals("Nenhum áudio do TikTok na biblioteca", v.titulo)
        assertEquals("Ver os 2 arquivos", v.saidas.first().second)
    }

    @Test
    fun buscaApontaOndeOResultadoEsta() {
        val curtas = List(3) { midia("Curta $it") }
        val fora = midia("Canção da zebra", audio = true)
        val salvos = curtas + fora
        val noResto = explicarVazio(salvos, curtas, nenhuma, "cancao", null, "", true)
        assertEquals(listOf(Saida.BuscarEmTudo, Saida.LimparBusca), saidas(noResto))
        assertEquals("No resto da biblioteca há 1 resultado para essa busca.", noResto.texto)
        val filtrada = explicarVazio(salvos, salvos, nenhuma, " zebra ", false, "", false)
        assertEquals("Nenhum vídeo com “zebra”", filtrada.titulo)
        assertEquals(listOf(Saida.TirarFiltros to "Ver o resultado", Saida.LimparBusca to "Limpar a busca"), filtrada.saidas)
        val nada = explicarVazio(salvos, salvos, nenhuma, "x".repeat(80), null, "", false)
        assertEquals(listOf(Saida.LimparBusca), saidas(nada))
        assertTrue(nada.titulo.length < 60)
    }

    @Test
    fun filtroDeOrigemSoOfereceAsQueExistem() {
        val tiktok = Origem.TikTok.id
        val salvos = listOf(midia("A", plataforma = tiktok), midia("B", plataforma = tiktok), midia("C").copy(vinculoRecuperado = true), midia("D"))
        assertEquals(mapOf(tiktok to 2, OrigemDireta to 1, OrigemLocal to 1), contarOrigens(salvos))
        // Todo arquivo cabe em alguma origem do filtro.
        assertEquals(salvos.size, contarOrigens(salvos).values.sum())
        assertTrue(contarOrigens(emptyList()).isEmpty())
    }
}
