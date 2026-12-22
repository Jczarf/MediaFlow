package com.mediaflow.android

import com.mediaflow.android.reproducao.chegaPelaFrente
import com.mediaflow.android.reproducao.vizinhaDe
import org.junit.Assert.*
import org.junit.Test

class TrocaDeFaixaTest {
    @Test
    fun vizinhaExisteSoDentroDaFilaOuDandoAVolta() {
        assertEquals(1, vizinhaDe(0, 3, daVolta = false, paraFrente = true))
        assertNull(vizinhaDe(0, 3, daVolta = false, paraFrente = false))
        assertNull(vizinhaDe(2, 3, daVolta = false, paraFrente = true))
        assertEquals(0, vizinhaDe(2, 3, daVolta = true, paraFrente = true))
        assertEquals(2, vizinhaDe(0, 3, daVolta = true, paraFrente = false))
        // Sozinha na fila, repetir não é trocar.
        for (frente in listOf(true, false)) { assertNull(vizinhaDe(0, 1, true, frente)); assertNull(vizinhaDe(0, 0, true, frente)) }
        assertEquals(1, vizinhaDe(0, 2, daVolta = true, paraFrente = false))
    }

    @Test
    fun aFaixaChegaDoLadoCerto() {
        assertTrue(chegaPelaFrente(1, 2, 5, daVolta = false))
        assertTrue(chegaPelaFrente(0, 4, 5, daVolta = false))
        assertFalse(chegaPelaFrente(3, 1, 5, daVolta = true))
        // Do fim para o começo de uma fila que se repete é seguir adiante, e o contrário, voltar.
        assertTrue(chegaPelaFrente(4, 0, 5, daVolta = true))
        assertFalse(chegaPelaFrente(0, 4, 5, daVolta = true))
        assertFalse(chegaPelaFrente(4, 0, 5, daVolta = false))
    }
}
