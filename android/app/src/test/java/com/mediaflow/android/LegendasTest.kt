package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mediaflow.android.reproducao.Legendas
import com.mediaflow.android.reproducao.nomeDoIdioma

class LegendasTest {
    @get:Rule val pasta = TemporaryFolder()

    @Test
    fun portuguesVemPrimeiroEApagarSoTiraAsDaMidia() {
        val l = Legendas(pasta.root.resolve("legendas"))
        assertTrue(l.de("a").isEmpty())
        l.guardar("a", "en", "WEBVTT"); l.guardar("a", "pt-BR", "WEBVTT"); l.guardar("ab", "de", "WEBVTT")
        // Um código que não é idioma viraria caminho.
        l.guardar("a", "../fora", "x")
        assertEquals(listOf("pt-BR", "en"), l.de("a").map { it.idioma })
        l.apagar("a")
        assertTrue(l.de("a").isEmpty())
        assertEquals(1, l.de("ab").size)
        assertEquals(1, pasta.root.walk().count { it.isFile })
    }

    @Test
    fun nomeNaLinguaDaPessoa() {
        assertEquals("Português (Brasil)", nomeDoIdioma("pt-BR"))
        assertEquals("Inglês", nomeDoIdioma("en"))
    }
}
