package com.mediaflow.android

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.RecuperacaoEstado
import com.mediaflow.android.sistema.Sessoes

@RunWith(AndroidJUnit4::class)
class RecuperacaoEstadoTest {
    @Test fun sessaoRetidaConservaSelecaoELiberaEstadoAoFechar() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext.applicationContext as Application
        val nome = "estado-recuperacao-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdirs() }
        val biblioteca = Biblioteca(app, raiz, preferencias = app.getSharedPreferences(nome, 0), apresentacao = aceiteDeTeste(app, raiz))
        biblioteca.aguardarRecuperacao()
        val store = ViewModelStore()
        try {
            ins.runOnMainSync {
                val factory = ViewModelProvider.NewInstanceFactory()
                val anterior = ViewModelProvider(store, factory)[RecuperacaoEstado::class.java]
                val sessoes = Sessoes()
                anterior.abrir(biblioteca, sessoes)
                val sessao = requireNotNull(anterior.sessao.value)
                sessao.semManifesto.value = true
                sessao.projeto.value = false
                sessao.escolhidos.value = setOf("selecionado")
                sessao.confirmar.value = true
                sessao.job.value = sessao.escopo.launch { awaitCancellation() }

                // Um novo consumidor do mesmo armazenamento obtém a mesma instância, não um plano reconstruído.
                val novo = ViewModelProvider(store, factory)[RecuperacaoEstado::class.java]
                assertSame(anterior, novo)
                assertSame(sessao, novo.sessao.value)
                novo.abrir(biblioteca, sessoes)
                assertSame(sessao, novo.sessao.value)
                assertTrue(sessao.semManifesto.value)
                assertFalse(sessao.projeto.value)
                assertEquals(setOf("selecionado"), sessao.escolhidos.value)
                assertTrue(sessao.confirmar.value)
                assertTrue(requireNotNull(sessao.job.value).isActive)

                novo.fechar()
                assertNull(novo.sessao.value)
                assertTrue(requireNotNull(sessao.job.value).isCancelled)
                novo.abrir(biblioteca, sessoes)
                val outra = requireNotNull(novo.sessao.value)
                assertNotEquals(sessao.id, outra.id)
                assertTrue(outra.escolhidos.value.isEmpty())
                assertFalse(outra.confirmar.value)
                store.clear()
                assertNull(novo.sessao.value)
            }
        } finally {
            ins.runOnMainSync { store.clear() }
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }
}
