package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.Destino
import com.mediaflow.android.armazenamento.EstadoPasta
import com.mediaflow.android.armazenamento.bloqueioDe
import com.mediaflow.android.armazenamento.chaveDoDestino
import com.mediaflow.android.armazenamento.destinoDaChave
import com.mediaflow.android.biblioteca.documentoValido
import com.mediaflow.android.sistema.pedidoBloqueadoPeloSistema
import com.mediaflow.android.sistema.pedirNotificacoesNaAbertura

/** Regras puras da política de downloads e das notificações. */
class PoliticaTest {
    @Test
    fun `pasta do MediaFlow libera sem permissao no Android 10 ou mais`() {
        assertNull(bloqueioDe(Destino.Projeto, Acesso.NaoNecessario, true))
        // Android 8 e 9: com a permissão nativa concedida.
        assertNull(bloqueioDe(Destino.Projeto, Acesso.Autorizado, true))
    }

    @Test
    fun `android 8 e 9 sem permissao nativa bloqueiam a pasta do MediaFlow`() {
        assertEquals(Bloqueio.SemPermissao, bloqueioDe(Destino.Projeto, Acesso.NaoAutorizado, true))
        assertEquals(Bloqueio.SemPermissao, bloqueioDe(Destino.Projeto, Acesso.AguardandoAutorizacao, true))
        assertEquals(Bloqueio.Indisponivel, bloqueioDe(Destino.Projeto, Acesso.Indisponivel, true))
        assertEquals(Bloqueio.Indisponivel, bloqueioDe(Destino.Projeto, Acesso.NaoNecessario, false))
    }

    @Test
    fun `area interna do app nunca recebe downloads`() {
        for (acesso in Acesso.entries) assertEquals(Bloqueio.SemPasta, bloqueioDe(Destino.Padrao, acesso, true))
        val projeto = EstadoPasta(Destino.Projeto, "Pasta do MediaFlow", "", Acesso.NaoNecessario, null)
        assertTrue(projeto.liberada)
        assertTrue(projeto.utilizavel)
        assertFalse(EstadoPasta(Destino.Padrao, "", "", Acesso.NaoNecessario, null).utilizavel)
    }

    @Test
    fun `registros aceitam so enderecos seguros`() {
        assertTrue(documentoValido("content://media/external/downloads/12"))
        assertTrue(documentoValido("file:///storage/emulated/0/Download/MediaFlow/a.mp3"))
        assertFalse(documentoValido("file:///storage/emulated/0/Download/MediaFlow/../../data/x"))
        assertFalse(documentoValido("file:///sdcard/x.mp3"))
        assertFalse(documentoValido("file:///storage/emulated/0/Download/MediaFlow/sub/a.mp3"))
        assertFalse(documentoValido("/storage/emulated/0/a.mp3"))
        assertFalse(documentoValido("https://exemplo.org/a.mp3"))
    }

    @Test
    fun `diario de migracao identifica os destinos`() {
        assertEquals(Destino.Projeto, destinoDaChave(chaveDoDestino(Destino.Projeto)))
        assertEquals(Destino.Padrao, destinoDaChave(chaveDoDestino(Destino.Padrao)))
    }

    @Test
    fun `notificacoes sao solicitadas espontaneamente apenas uma vez`() {
        assertTrue(pedirNotificacoesNaAbertura(true, 0))
        assertFalse(pedirNotificacoesNaAbertura(true, 1))
        assertFalse(pedirNotificacoesNaAbertura(true, 2))
        assertFalse(pedirNotificacoesNaAbertura(false, 0))
    }

    @Test
    fun `janela de notificacoes bloqueada so com evidencia`() {
        // Primeira recusa: o Android ainda pode perguntar.
        assertFalse(pedidoBloqueadoPeloSistema(false, justificativaAntes = false, justificativaDepois = true, pedidos = 1))
        // Primeira janela fechada sem decisão.
        assertFalse(pedidoBloqueadoPeloSistema(false, justificativaAntes = false, justificativaDepois = false, pedidos = 1))
        // Segunda recusa: o Android não mostra mais a janela.
        assertTrue(pedidoBloqueadoPeloSistema(false, justificativaAntes = true, justificativaDepois = false, pedidos = 2))
        // Segunda janela fechada sem decisão: continua podendo perguntar.
        assertFalse(pedidoBloqueadoPeloSistema(false, justificativaAntes = true, justificativaDepois = true, pedidos = 2))
        // Resposta imediata sem janela depois de recusas anteriores (atualização da 0.5.0).
        assertTrue(pedidoBloqueadoPeloSistema(false, justificativaAntes = false, justificativaDepois = false, pedidos = 2))
        assertFalse(pedidoBloqueadoPeloSistema(true, justificativaAntes = true, justificativaDepois = false, pedidos = 2))
    }
}
