package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.VinculoDownload
import com.mediaflow.android.biblioteca.identidadeOrigem
import com.mediaflow.android.biblioteca.mesmaOrigem
import com.mediaflow.android.biblioteca.mesmaVariante
import com.mediaflow.android.biblioteca.pedidoJaNaFila
import com.mediaflow.android.biblioteca.resolverOrigemCurta
import com.mediaflow.android.biblioteca.variantePossivelNaFila
import com.mediaflow.android.biblioteca.vinculoDownload
import com.mediaflow.android.transferencias.atendePolitica

class IdentidadeMidiaTest {
    private val youtube = "https://www.youtube.com/watch?v=abcdefghijk"
    private val base = Midia("id", "Título", youtube, formato = "mp4", opcao = "720", plataforma = "youtube")

    @Test fun aliasesDasOrigensConhecidas() {
        val pares = listOf(
            youtube to "https://youtu.be/abcdefghijk?si=abc",
            youtube to "https://music.youtube.com/watch?v=abcdefghijk",
            youtube to "https://m.youtube.com/shorts/abcdefghijk",
            "https://www.instagram.com/reel/ABCDE/" to "https://instagram.com/p/ABCDE/?igsh=abc",
            "https://www.tiktok.com/@perfil/video/1234567" to "https://m.tiktok.com/@outro/video/1234567",
            "https://www.facebook.com/reel/1234567" to "https://m.facebook.com/watch?v=1234567",
            "https://twitter.com/perfil/status/1234567" to "https://x.com/i/status/1234567",
        )
        pares.forEach { (a, b) -> assertNotNull(identidadeOrigem(a, "")); assertEquals(identidadeOrigem(a, ""), identidadeOrigem(b, "")) }
        assertNotEquals(identidadeOrigem(youtube, ""), identidadeOrigem("https://youtu.be/lmnopqrstuv", ""))
        assertNull(identidadeOrigem(youtube, "instagram"))
        assertNull(identidadeOrigem("", ""))
        assertNull(identidadeOrigem("https://www.youtube.com/playlist?list=PLabcdefghijk", "youtube"))
        assertNotEquals(identidadeOrigem("https://exemplo.org/video.mp4?a=1", ""), identidadeOrigem("https://exemplo.org/video.mp4?a=2", ""))
        assertNotEquals(identidadeOrigem("https://vm.tiktok.com/ABCDE/", ""), identidadeOrigem("https://www.tiktok.com/@perfil/video/1234567", ""))
    }

    @Test fun linksCurtosResolvidosCompartilhamIdentidadeSemConfundirRedirecionamentos() {
        val destino = "https://www.tiktok.com/@perfil/video/123456789"
        val curto = base.copy(origem = "https://vm.tiktok.com/ABCDE/", plataforma = "tiktok", origemResolvida = destino)
        val longo = curto.copy(origem = destino, origemResolvida = "")
        val alias = curto.copy(origem = "https://vt.tiktok.com/FGHIJ/")
        assertTrue(mesmaOrigem(curto, longo))
        assertTrue(mesmaOrigem(longo, alias))
        assertFalse(mesmaOrigem(curto, curto.copy(origemResolvida = destino.replace("123456789", "987654321"))))
        val legado = curto.copy(origemResolvida = "")
        assertTrue(mesmaOrigem(legado, curto)) // mesmo endereço, ainda sem identidade definitiva
        assertFalse(mesmaOrigem(legado, longo))
        assertEquals("", resolverOrigemCurta(curto.origem, "tiktok", youtube))
        assertEquals("", resolverOrigemCurta(curto.origem, "tiktok", "https://vt.tiktok.com/FGHIJ/"))
        assertEquals("", resolverOrigemCurta(destino, "tiktok", destino.replace("123456789", "987654321")))
        assertEquals(destino, resolverOrigemCurta(curto.origem, "tiktok", "$destino?token=teste"))
    }

    @Test fun formatoQualidadeRecorteEOrganizacaoSaoIndependentes() {
        val anterior = base.copy(id = "outro", titulo = "Renomeado", grupo = "playlist", documento = "content://outra/pasta", opcao = "ate-1080", opcaoEfetiva = "720")
        assertTrue(mesmaOrigem(anterior, base)); assertTrue(mesmaVariante(anterior, base))
        assertFalse(mesmaVariante(anterior, base.copy(opcao = "1080")))
        assertFalse(mesmaVariante(anterior, base.copy(formato = "mp3", audio = true, opcao = "mp3")))
        assertFalse(mesmaVariante(anterior, base.copy(trechoInicio = 1, trechoFim = 10)))
        assertFalse(mesmaVariante(anterior, base.copy(semAudio = true)))
        assertFalse(mesmaOrigem(base.copy(origem = ""), base))
        assertFalse(mesmaVariante(base.copy(opcao = "ate-1080"), base))
    }

    @Test fun qualidadeDePlaylistPendentePodeCoincidirMasNaoEVarianteConfirmada() {
        val pendente = base.copy(opcao = "ate-720")
        assertFalse(mesmaVariante(pendente, base))
        assertTrue(variantePossivelNaFila(pendente, base))
        assertTrue(variantePossivelNaFila(pendente, base.copy(opcao = "480")))
        assertFalse(variantePossivelNaFila(pendente, base.copy(opcao = "1080")))
        assertTrue(variantePossivelNaFila(pendente, base.copy(opcao = "ate-1080")))
        assertFalse(variantePossivelNaFila(pendente.copy(estado = Estado.Disponivel), base))
        assertFalse(variantePossivelNaFila(pendente.copy(opcaoEfetiva = "480"), base))
        assertFalse(atendePolitica(base.copy(estado = Estado.Disponivel, semAudio = true), "ate-720"))
    }

    @Test fun repeticaoConsideraPoliticasNosDoisSentidos() {
        val falha = base.copy(id = "falha", estado = Estado.Falhou, opcao = "ate-720")
        assertTrue(pedidoJaNaFila(base, falha))
        assertTrue(pedidoJaNaFila(base.copy(opcao = "ate-720"), falha.copy(opcao = "480")))
        assertFalse(pedidoJaNaFila(base.copy(opcao = "1080"), falha))
        assertFalse(pedidoJaNaFila(base.copy(estado = Estado.Disponivel), falha))
        assertFalse(pedidoJaNaFila(base.copy(id = falha.id), falha))
    }

    @Test fun estadosNaoConfundemRegistroComArquivoDisponivel() {
        assertEquals(VinculoDownload.NaFila, vinculoDownload(base, false))
        Estado.entries.filter { it.ativo }.forEach { assertEquals(VinculoDownload.NaFila, vinculoDownload(base.copy(estado = it), false)) }
        assertEquals(VinculoDownload.Disponivel, vinculoDownload(base.copy(estado = Estado.Disponivel), true))
        assertEquals(VinculoDownload.Inacessivel, vinculoDownload(base.copy(estado = Estado.Disponivel), false))
        assertEquals(VinculoDownload.Anterior, vinculoDownload(base.copy(estado = Estado.Falhou), false))
    }
}
