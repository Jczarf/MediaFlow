package com.mediaflow.android

import com.mediaflow.android.biblioteca.EtapaFila
import com.mediaflow.android.biblioteca.cabeAntecipacao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineFilaTest {
    @Test
    fun transferenciaAdiantadaNaoProcessaNemAbreTerceiraVaga() = runBlocking {
        val anterior = EtapaFila()
        val seguinte = EtapaFila()
        anterior.liberar()
        anterior.aguardar(42)
        val eventos = mutableListOf("transferida")
        val tarefa = launch(start = CoroutineStart.UNDISPATCHED) {
            seguinte.aguardar(87)
            eventos.add("processada")
        }
        assertFalse(seguinte.transferida.isCompleted)
        eventos.add("publicada anterior")
        seguinte.liberar()
        tarefa.join()
        assertEquals(listOf("transferida", "publicada anterior", "processada"), eventos)
        assertEquals(87L, seguinte.transferida.await())
    }

    @Test
    fun cancelarEnquantoEsperaNaoIniciaProcessamento() = runBlocking {
        val etapa = EtapaFila()
        var processou = false
        val tarefa = launch(start = CoroutineStart.UNDISPATCHED) {
            etapa.aguardar(100)
            processou = true
        }
        tarefa.invokeOnCompletion { etapa.encerrar() }
        tarefa.cancelAndJoin()
        etapa.liberar()
        assertFalse(processou)
        assertEquals(0L, etapa.transferida.await())
    }

    @Test
    fun sobrepoeTransferenciaMasAguardaPublicacaoAntesDeConverter() = runBlocking {
        withTimeout(2_000) {
            val primeira = EtapaFila()
            val segunda = EtapaFila()
            val baixou = CompletableDeferred<Unit>()
            val eventos = mutableListOf<String>()
            val tarefa = launch {
                primeira.aguardar(50)
                eventos.add("convertendo")
                baixou.await()
                eventos.add("publicada")
            }
            lateinit var seguinte: kotlinx.coroutines.Job
            primeira.conduzir(tarefa) { bytes ->
                assertEquals(50L, bytes)
                seguinte = launch {
                    eventos.add("baixando")
                    baixou.complete(Unit)
                    segunda.aguardar(60)
                    eventos.add("convertendo seguinte")
                }
            }
            segunda.conduzir(seguinte) {}
            assertEquals(listOf("convertendo", "baixando", "publicada", "convertendo seguinte"), eventos)
        }
    }

    @Test
    fun cancelamentoAntesDaTransferenciaLiberaCoordenadorSemAntecipar() = runBlocking {
        withTimeout(2_000) {
            val tarefa = launch(start = CoroutineStart.LAZY) { error("Não deve iniciar") }
            tarefa.cancelAndJoin()
            EtapaFila().conduzir(tarefa) { error("Não há transferência concluída") }
        }
    }

    @Test
    fun reservaConsideraConversaoRecorteERestanteSemEstouro() {
        val margem = 512L * 1024 * 1024
        assertTrue(cabeAntecipacao(margem + 250, 100, 50))
        assertFalse(cabeAntecipacao(margem + 249, 100, 50))
        assertFalse(cabeAntecipacao(Long.MAX_VALUE, Long.MAX_VALUE))
        assertFalse(cabeAntecipacao(Long.MAX_VALUE, 0))
    }
}
