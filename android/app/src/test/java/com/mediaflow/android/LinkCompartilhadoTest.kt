package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.motor.linkCompartilhado

class LinkCompartilhadoTest {
    @Test fun aceitaOLinkSozinhoOuNoMeioDoTexto() {
        assertEquals("https://youtu.be/abcdefghijk?si=x", linkCompartilhado("https://youtu.be/abcdefghijk?si=x"))
        assertEquals("https://vm.tiktok.com/Abc123/", linkCompartilhado("Veja só: https://vm.tiktok.com/Abc123/ no TikTok"))
        assertEquals("https://www.instagram.com/reel/Abc123/", linkCompartilhado("Olha\nhttps://www.instagram.com/reel/Abc123/\n#reel"))
    }

    @Test fun retiraPontuacaoDaFrase() {
        assertEquals("https://x.com/a/status/12345", linkCompartilhado("Vídeo (https://x.com/a/status/12345)."))
        assertEquals("https://fb.watch/Abc123/", linkCompartilhado("“https://fb.watch/Abc123/”"))
    }

    @Test fun prefereUmaPlataformaReconhecida() {
        assertEquals("https://youtu.be/abcdefghijk", linkCompartilhado("https://exemplo.org/post https://youtu.be/abcdefghijk"))
        assertEquals("https://exemplo.org/a.mp4", linkCompartilhado("https://exemplo.org/a.mp4 https://exemplo.org/b.mp4"))
        // Um host parecido não passa por plataforma.
        assertEquals("https://youtu.be/abcdefghijk", linkCompartilhado("https://youtube.com.evil.example/watch https://youtu.be/abcdefghijk"))
    }

    @Test fun recusaTextoSemLinkSeguro() {
        for (texto in listOf(null, "", "só um texto", "http://exemplo.org/a.mp4", "ftp://exemplo.org", "content://midia/1", "https://"))
            assertNull(texto, linkCompartilhado(texto))
        assertNull(linkCompartilhado("https://exemplo.org/" + "a".repeat(5_000)))
    }
}
