package com.mediaflow.android

import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Gosto
import com.mediaflow.android.biblioteca.ListaFavoritas
import com.mediaflow.android.biblioteca.ListaMaisTocadas
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.textoDeEtiqueta
import com.mediaflow.android.reproducao.Catalogo
import org.junit.Assert.*
import org.junit.Test

class CatalogoTest {
    private fun musica(n: Int, titulo: String, autor: String = "", audio: Boolean = true) = Midia(
        "0000000$n-2222-4333-8444-555555555555", titulo, "", Estado.Disponivel, formato = if (audio) "mp3" else "mp4", audio = audio, autor = autor, concluido = n.toLong(),
    )
    private val midias = listOf(
        musica(1, "Trovão", "AC/DC"), musica(2, "Raio", "ac/dc"), musica(3, "Água", "Céu"), musica(4, "Clipe da água", "Céu", audio = false),
        musica(5, "Noite em claro", "Fulano"), musica(6, "Ao vivo", "Fulano").copy(estado = Estado.Pendente),
    )
    private val gostos = mapOf(midias[2].id to Gosto(favorita = true), midias[0].id to Gosto(vezes = 3, ultima = 9), midias[3].id to Gosto(favorita = true))
    private val organizacao = OrganizacaoBiblioteca().criar(midias, listOf(midias[0].id, midias[3].id, midias[4].id), "Viagem")
    private val catalogo = Catalogo(midias, gostos, organizacao)

    @Test
    fun abasDoCarroSaoPoucasETemSoOQueExiste() {
        assertEquals(listOf("Músicas", "Para você", "Artistas", "Coleções"), catalogo.pastas(Catalogo.Raiz)!!.map { it.nome })
        assertEquals(listOf("Músicas"), Catalogo(listOf(midias[4]), emptyMap(), OrganizacaoBiblioteca()).pastas(Catalogo.Raiz)!!.map { it.nome })
        // Vídeo, tarefa e arquivo de fora não entram.
        assertEquals(listOf("Noite em claro", "Água", "Raio", "Trovão"), catalogo.musicas.map { it.titulo })
        assertEquals(listOf(ListaFavoritas, ListaMaisTocadas), catalogo.pastas(Catalogo.Listas)!!.map { it.id })
        assertEquals(listOf(2), catalogo.pastas(Catalogo.Colecoes)!!.map { it.quantas })
    }

    @Test
    fun cadaListaAbreAsPropriasMusicas() {
        val artista = catalogo.pastas(Catalogo.Artistas)!!.single()
        assertEquals(2, artista.quantas)
        assertEquals(setOf("Trovão", "Raio"), catalogo.musicas(artista.id)!!.map { it.titulo }.toSet())
        val colecao = catalogo.pastas(Catalogo.Colecoes)!!.single()
        assertEquals("Viagem", colecao.nome)
        assertEquals(listOf("Noite em claro", "Trovão"), catalogo.musicas(colecao.id)!!.map { it.titulo })
        for (id in listOf(Catalogo.Raiz, artista.id, colecao.id, ListaFavoritas, Catalogo.Musicas)) assertEquals(id, catalogo.pasta(id)?.id)
        for (id in listOf("", "x", "colecao:x", "artista:ninguém", "lista:x")) { assertNull(id, catalogo.pastas(id)); assertNull(id, catalogo.musicas(id)); assertNull(id, catalogo.pasta(id)) }
        assertNull(catalogo.musicas(Catalogo.Raiz))
    }

    @Test
    fun oPedidoGuardaAListaMesmoComBarraNoNome() {
        val artista = catalogo.pastas(Catalogo.Artistas)!!.single().id
        assertTrue("/" in artista)
        val pedido = Catalogo.idNaLista(artista, midias[0].id)
        assertEquals(artista, Catalogo.lista(pedido))
        assertEquals(midias[0].id, Catalogo.idDaMidia(pedido))
        assertNull(Catalogo.lista(midias[0].id))
        assertEquals(midias[0].id, Catalogo.idDaMidia(midias[0].id))
    }

    @Test
    fun vozAchaArtistaListaColecaoEMusica() {
        fun nomes(texto: String) = catalogo.porVoz(texto).map { it.titulo }
        assertEquals(setOf("Trovão", "Raio"), nomes("ac/dc").toSet())
        assertEquals(listOf("Água"), nomes("favoritas"))
        assertEquals(listOf("Noite em claro", "Trovão"), nomes("viagem"))
        assertEquals(listOf("Água"), nomes("agua"))
        assertEquals(listOf("Noite em claro"), nomes("fulano noite"))
        assertEquals(catalogo.musicas, catalogo.porVoz("  "))
        assertTrue(nomes("nada disso").isEmpty())
        assertTrue(catalogo.buscar("").isEmpty())
    }

    @Test
    fun nomeEditadoFicaNumaLinhaELimpo() {
        assertEquals("Canção número 1", textoDeEtiqueta("  Canção\n número\t 1 \u0000", 240))
        assertEquals("abc", textoDeEtiqueta("abc def", 4))
        assertEquals("", textoDeEtiqueta(" \n ", 10))
    }
}
