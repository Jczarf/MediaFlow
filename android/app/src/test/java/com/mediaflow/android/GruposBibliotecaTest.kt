package com.mediaflow.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.alternarSelecaoSecao
import com.mediaflow.android.biblioteca.audiosReproduziveis
import com.mediaflow.android.biblioteca.codificarRegistros
import com.mediaflow.android.biblioteca.decodificarRegistros
import com.mediaflow.android.biblioteca.itensDaSecao
import com.mediaflow.android.biblioteca.rotuloReproducao
import com.mediaflow.android.biblioteca.secoesBiblioteca
import com.mediaflow.android.motor.ErroMidia

class GruposBibliotecaTest {
    private val lote = UUID.randomUUID().toString()
    private fun midia(id: String = UUID.randomUUID().toString(), grupo: String = "", audio: Boolean = true) =
        Midia(id, "Faixa $id", "", Estado.Disponivel, audio = audio, grupo = grupo, grupoTitulo = "Música")

    @Test
    fun previasIndependentesComColecoesEPlaylists() {
        val videos = List(108) { midia(audio = false) }
        val audios = List(110) { midia() }
        val playlist = List(5) { midia(grupo = lote) }
        val todos = videos + audios + playlist
        val o = OrganizacaoBiblioteca().criar(todos, listOf(videos.first().id, audios.first().id), "Teste")
        val secoes = secoesBiblioteca(todos, o, ocultarAgrupados = true)
        assertEquals(videos.drop(1), secoes.videos)
        assertEquals(audios.drop(1), secoes.audios)
        assertEquals(4, itensDaSecao(secoes.videos, true, false).size)
        assertEquals(4, itensDaSecao(secoes.audios, true, false).size)
        assertEquals(107, itensDaSecao(secoes.videos, true, true).size)
        assertEquals(4, itensDaSecao(secoes.audios, true, false).size)
        assertEquals(4, itensDaSecao(secoes.videos, true, false).size)
        for (n in listOf(0, 4, 5)) assertEquals(n, itensDaSecao(videos.take(n), true, false).size)
        assertEquals(4, itensDaSecao(videos.take(6), true, false).size)
        assertEquals(108, itensDaSecao(videos, false, false).size)
        val desfeita = o.desagrupar(todos, o.colecao(videos.first())!!.id)
        assertEquals(videos, secoesBiblioteca(todos, desfeita, true).videos)
    }

    @Test
    fun selecionarSecaoIncluiRecolhidosSemSelecionarOutrosGrupos() {
        val videos = List(20) { midia(audio = false) }
        val audios = List(30) { midia() }
        val playlist = List(8) { midia(grupo = lote) }
        val todas = videos + audios + playlist
        val o = OrganizacaoBiblioteca().criar(todas, listOf(videos.first().id, audios.first().id), "Teste")
        val secoes = secoesBiblioteca(todas, o, true)
        val inicial = listOf(videos[1].id, audios[1].id)
        val marcados = alternarSelecaoSecao(inicial, secoes.videos)
        assertEquals(secoes.videos.map { it.id }.toSet() + audios[1].id, marcados.toSet())
        assertEquals(20, marcados.size)
        assertEquals(listOf(audios[1].id), alternarSelecaoSecao(marcados, secoes.videos))
        val grupo = o.membros(todas, o.colecao(videos.first())!!.id)
        val filtrados = secoesBiblioteca(grupo.filter { !it.audio }, o, false)
        assertEquals(listOf(videos.first().id), alternarSelecaoSecao(emptyList(), filtrados.videos))
        assertTrue(alternarSelecaoSecao(emptyList(), filtrados.audios).isEmpty())
        assertEquals(playlist.map { it.id }, alternarSelecaoSecao(emptyList(), secoesBiblioteca(playlist, o, false).audios))
    }

    @Test
    fun rotuloDeReproducaoDistingueResultadosVideosEArquivosInacessiveis() {
        val a = midia()
        val b = midia()
        val v = midia(audio = false)
        assertEquals("Reproduzir tudo", rotuloReproducao(listOf(a, b), listOf(a, b), false))
        assertEquals("Reproduzir áudios disponíveis", rotuloReproducao(listOf(a, v), listOf(a), false))
        assertEquals("Reproduzir áudios disponíveis", rotuloReproducao(listOf(a, b), listOf(a), false))
        assertEquals("Reproduzir resultados (áudio)", rotuloReproducao(listOf(a), listOf(a), true))
        assertNull(rotuloReproducao(listOf(v), emptyList(), false))
        assertNull(rotuloReproducao(listOf(a), emptyList(), true))
    }

    @Test
    fun organizacaoEReproducaoComBibliotecaGrande() {
        for (n in listOf(100, 500, 1000)) {
            val automaticos = List(n / 2) { midia(grupo = lote) }
            val avulsos = List(n / 2) { midia() }
            val videos = List(3) { midia(audio = false) }
            val todas = automaticos + avulsos + videos
            val o = OrganizacaoBiblioteca().criar(todas, avulsos.map { it.id }, "Brega")
            val manual = o.grupos(todas).single { !it.automatica }
            assertEquals(avulsos, o.membros(todas, manual.id))
            assertEquals(automaticos, o.membros(todas, lote))
            assertEquals(n, audiosReproduziveis(todas + automaticos, emptyMap()).size)
            assertEquals(n - 1, audiosReproduziveis(todas, mapOf(avulsos.first().id to "sem acesso")).size)
            assertEquals(n / 2, audiosReproduziveis(o.membros(todas, manual.id), emptyMap()).size)
            assertEquals(todas, (decodificarRegistros(codificarRegistros(todas, organizacao = o)) as Registros.Leitura.Lida).midias)
        }
    }

    @Test
    fun moverRenomearEDesagruparPreservamProcedencia() {
        val a = midia(grupo = lote)
        val b = midia()
        val c = midia(grupo = lote)
        val todos = listOf(a, b, c)
        val o = OrganizacaoBiblioteca().criar(todos, listOf(a.id, b.id), "Brega")
        val manual = o.colecao(a)!!
        assertFalse(manual.automatica)
        val movida = o.mover(todos, listOf(c.id), manual.id).renomear(todos, manual.id, "Rock")
        assertEquals(todos, movida.membros(todos, manual.id))
        assertEquals("Rock", movida.colecao(c)?.nome)
        val desfeita = movida.desagrupar(todos, manual.id)
        assertTrue(desfeita.grupos(todos).isEmpty())
        assertEquals(lote, a.grupo)
        val relida = (decodificarRegistros(codificarRegistros(todos, organizacao = desfeita)) as Registros.Leitura.Lida).organizacao
        assertEquals(desfeita, relida)
        assertEquals("", relida.grupo(a))
        assertEquals("", relida.grupo(c))
    }

    @Test
    fun gruposHomonimosEExclusaoNaoMisturamLotes() {
        val a = midia(grupo = lote)
        val b = midia()
        val c = midia()
        val todos = listOf(a, b, c)
        val o = OrganizacaoBiblioteca().criar(todos, listOf(b.id), "Música").criar(todos, listOf(c.id), "Música")
        assertEquals(3, o.grupos(todos).size)
        assertEquals(3, o.grupos(todos).map { it.id }.toSet().size)
        val restante = o.limpar(listOf(a, c))
        assertEquals(2, restante.grupos(listOf(a, c)).size)
        assertFalse(restante.vinculos.containsKey(b.id))
        assertThrows(ErroMidia::class.java) { o.criar(todos, listOf("inexistente"), "x") }
        assertThrows(ErroMidia::class.java) { o.criar(todos, listOf(b.id), "  ") }
    }

    @Test
    fun adicionarAoGrupoAutomaticoPreservaNomeMesmoSemMembroOriginal() {
        val a = midia(grupo = lote)
        val b = midia()
        val o = OrganizacaoBiblioteca().mover(listOf(a,b), listOf(b.id), lote)
        val restante = o.limpar(listOf(b))
        assertEquals("Música", restante.colecao(b)?.nome)
        assertTrue(restante.colecao(b)!!.automatica)
        assertEquals("", b.grupo)
    }

    @Test
    fun descarteSoPermiteTarefasEncerradasSemDadosPreservados() {
        val m = midia("a", "g").copy(estado = Estado.Cancelado)
        assertTrue(m.podeDescartarTarefa)
        assertTrue(m.copy(estado = Estado.Falhou).podeDescartarTarefa)
        assertTrue(m.copy(estado = Estado.Interrompido).podeDescartarTarefa)
        for (estado in listOf(Estado.Disponivel, Estado.Pendente, Estado.Cancelando, Estado.Baixando)) {
            assertFalse(m.copy(estado = estado).podeDescartarTarefa)
        }
        assertFalse(m.copy(arquivo = "a.mp3").podeDescartarTarefa)
        assertFalse(m.copy(documento = "content://teste").podeDescartarTarefa)
        assertFalse(m.copy(pendente = "a.mp3").podeDescartarTarefa)
        assertFalse(m.copy(fonte = "inteiro.mp3").podeDescartarTarefa)
    }
}
