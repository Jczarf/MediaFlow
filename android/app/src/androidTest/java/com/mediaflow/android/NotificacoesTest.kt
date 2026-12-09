package com.mediaflow.android

import android.app.PendingIntent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia

@RunWith(AndroidJUnit4::class)
class NotificacoesTest {
    @Test
    fun avisosEAcoesNaoColidemEntreMidiasEGrupos() {
        val a = Midia("b08df72a-e7e9-4b31-ae99-085eecbaa61c", "A", "", Estado.Disponivel)
        val b = Midia("88063d73-b0f4-4218-a7a4-136bf2a7beb4", "B", "", Estado.Disponivel)
        assertEquals(a.id.hashCode() and 0xFFFF, b.id.hashCode() and 0xFFFF)
        val grupoA = a.copy(grupo = a.id)
        val grupoB = b.copy(grupo = a.id)
        val chaves = listOf(a, b, grupoA).map(::chaveAvisoConcluido)
        assertEquals(3, chaves.toSet().size)
        assertEquals(chaveAvisoConcluido(grupoA), chaveAvisoConcluido(grupoB))
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val pedidos = chaves.flatMap { chave ->
            listOf(false, true).map { tocar ->
                PendingIntent.getActivity(app, 65536, intentAvisoConcluido(app, chave, tocar),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
        }
        try {
            assertEquals(6, pedidos.toSet().size)
        } finally {
            pedidos.forEach { it.cancel() }
        }
    }
}
