package com.mediaflow.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Gosto
import com.mediaflow.android.biblioteca.Gostos
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.artistas
import com.mediaflow.android.biblioteca.contaComoOuvida
import com.mediaflow.android.biblioteca.ehListaPropria
import com.mediaflow.android.biblioteca.favoritas
import com.mediaflow.android.biblioteca.maisTocadas
import com.mediaflow.android.biblioteca.paraContinuar
import com.mediaflow.android.reproducao.Ponto

class GostosTest {
    @get:Rule val pasta = TemporaryFolder()
    private fun midia(titulo: String, autor: String = "") = Midia(UUID.randomUUID().toString(), titulo, "", Estado.Disponivel, audio = true, autor = autor)

    @Test
    fun favoritaEContagemSobrevivemEDesmarcarNaoPerdeAContagem() {
        val arquivo = pasta.root.resolve("gostos.json")
        val g = Gostos(arquivo) { 7 }
        g.favoritar(listOf("a", "b"), true)
        g.tocou("a"); g.tocou("a")
        g.favoritar(listOf("a", "b"), false)
        assertEquals(mapOf("a" to Gosto(false, 2, 7)), g.todos.value)
        val limite = System.nanoTime() + 3_000_000_000
        while (Gostos(arquivo).todos.value != g.todos.value) { check(System.nanoTime() < limite); Thread.sleep(5) }
        g.esquecer(listOf("a"))
        assertTrue(g.todos.value.isEmpty())
    }

    @Test
    fun abrirPorEnganoNaoConta() {
        assertFalse(contaComoOuvida(5_000, 200_000))
        assertTrue(contaComoOuvida(30_000, 200_000))
        assertTrue(contaComoOuvida(6_000, 11_000))
        assertFalse(contaComoOuvida(6_000, 0))
    }

    @Test
    fun artistasJuntamGrafiasEPedemMaisDeUma() {
        val a = midia("1", "Céu"); val b = midia("2", "ceu"); val c = midia("3", "Céu"); val d = midia("4", "Outro"); val e = midia("5")
        val lista = artistas(listOf(a, b, c, d, e))
        assertEquals(listOf("Céu"), lista.map { it.nome })
        assertEquals(listOf(a, b, c), lista.single().midias)
        assertTrue(ehListaPropria(lista.single().id))
        assertFalse(ehListaPropria(UUID.randomUUID().toString()))
        assertFalse(ehListaPropria(null))
    }

    @Test
    fun listasSaemNaOrdemCerta() {
        val a = midia("a"); val b = midia("b"); val c = midia("c"); val d = midia("d")
        val todos = listOf(a, b, c, d)
        val gostos = mapOf(a.id to Gosto(true, 1, 9), b.id to Gosto(false, 5, 1), c.id to Gosto(true, 5, 3), "saiu" to Gosto(true, 9, 9))
        assertEquals(listOf(a, c), favoritas(todos, gostos).midias)
        assertEquals(listOf(c, b), maisTocadas(todos, gostos).midias)
        val pontos = mapOf(a.id to Ponto(60_000, 600_000, 1), d.id to Ponto(60_000, 600_000, 2))
        assertEquals(listOf(d, a), paraContinuar(todos, pontos))
    }
}
