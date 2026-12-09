package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.audio

class FilaMusicalTest {
    private fun audio(id: String, concluido: Long = 0, estado: Estado = Estado.Disponivel) =
        Midia(id = id, titulo = id, origem = "", estado = estado, audio = true, formato = "mp3", concluido = concluido)

    private fun video(id: String) = Midia(id = id, titulo = id, origem = "", estado = Estado.Disponivel, formato = "mp4")

    @Test
    fun `fila que acompanha a biblioteca recebe so os audios concluidos depois, na ordem de conclusao`() {
        val biblioteca = listOf(
            audio("a"), audio("b"), video("v"),
            audio("novo-2", concluido = 20), audio("novo-1", concluido = 10),
            audio("baixando", estado = Estado.Baixando),
        )
        val (remover, novos) = sincronizarFila(listOf("a", "b"), biblioteca, conhecidos = setOf("a", "b"))
        assertTrue(remover.isEmpty())
        assertEquals(listOf("novo-1", "novo-2"), novos.map { it.id })
    }

    @Test
    fun `selecao e filas de fora nao recebem downloads novos`() {
        val (_, novos) = sincronizarFila(listOf("a"), listOf(audio("a"), audio("novo")), conhecidos = null)
        assertTrue(novos.isEmpty())
    }

    @Test
    fun `audio ja conhecido ou ja na fila nao entra de novo`() {
        // "b" ficou de fora da fila (o usuário tirou), mas já era conhecido; "c" já está na fila.
        val (_, novos) = sincronizarFila(listOf("a", "c"), listOf(audio("a"), audio("b"), audio("c")), conhecidos = setOf("a", "b"))
        assertTrue(novos.isEmpty())
    }

    @Test
    fun `faixas excluidas da biblioteca saem da fila, de qualquer posicao`() {
        val (remover, _) = sincronizarFila(listOf("a", "x", "b", "y"), listOf(audio("a"), audio("b")), conhecidos = null)
        assertEquals(listOf(1, 3), remover)
    }

    @Test
    fun `fila esvaziada pela exclusao nao recebe faixas novas`() {
        val (remover, novos) = sincronizarFila(listOf("x"), listOf(audio("novo")), conhecidos = setOf("x"))
        assertEquals(listOf(0), remover)
        assertTrue(novos.isEmpty())
    }
}
