package com.mediaflow.android

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.sistema.ApresentacaoLocal
import com.mediaflow.android.sistema.MensagemTermos
import com.mediaflow.android.sistema.Sessoes

internal fun aceiteDeTeste(app: Application, raiz: File) = ApresentacaoLocal(app.assets, raiz).apply {
    aceitar(requireNotNull(termos))
}

@RunWith(AndroidJUnit4::class)
class ApresentacaoTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    @Test
    fun termosLocaisFalhaDeGravacaoEReabertura() {
        val raiz = app.cacheDir.resolve("termos-${UUID.randomUUID()}").apply { mkdir() }
        try {
            val perfil = ApresentacaoLocal(app.assets, raiz)
            val termos = requireNotNull(perfil.termos)
            assertFalse(perfil.aceito.value)
            assertTrue(termos.texto.contains("## Serviços externos e marcas"))
            assertTrue(perfil.lerAsset("documentos/MediaFlow-MIT.txt").startsWith("MIT License"))
            assertEquals("https://github.com/Jczarf", perfil.desenvolvedor)
            assertEquals("https://github.com/Jczarf/MediaFlow", perfil.repositorio)
            assertNull(perfil.apoio)
            val registro = raiz.resolve("aceite-termos.json")
            registro.mkdir()
            registro.resolve("impedeSubstituicao").createNewFile()
            assertThrows(IOException::class.java) { perfil.aceitar(termos) }
            assertFalse(perfil.aceito.value)
            registro.deleteRecursively()
            registro.writeText("{")
            assertFalse(ApresentacaoLocal(app.assets, raiz).aceito.value)
            perfil.salvarSobre(true)
            assertTrue(ApresentacaoLocal(app.assets, raiz).ocultarSobre.value)
            assertFalse(ApresentacaoLocal(app.assets, raiz).aceito.value)
            perfil.aceitar(termos)
            val reaberta = ApresentacaoLocal(app.assets, raiz)
            assertTrue(reaberta.aceito.value)
            reaberta.salvarSobre(false)
            assertTrue(ApresentacaoLocal(app.assets, raiz).aceito.value)
            assertFalse(ApresentacaoLocal(app.assets, raiz).ocultarSobre.value)
        } finally {
            raiz.deleteRecursively()
        }
    }

    @Test
    fun restauracaoDaActivityPreservaAberturaAposEncerrarProcesso() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val atividade = Activity()
            val inicial = Sessoes()
            inicial.onActivityStarted(atividade)
            inicial.sobreConcluido = inicial.sessao.value
            inicial.configuracaoApresentada = inicial.sessao.value
            inicial.abrindoFluxoProprio()
            inicial.onActivityStopped(atividade)
            val salvo = Bundle().also { inicial.onActivitySaveInstanceState(atividade, it) }

            val restaurada = Sessoes()
            restaurada.onActivityCreated(atividade, salvo)
            restaurada.onActivityStarted(atividade)
            assertEquals(inicial.sessao.value, restaurada.sessao.value)
            assertEquals(restaurada.sessao.value, restaurada.sobreConcluido)
            assertEquals(restaurada.sessao.value, restaurada.configuracaoApresentada)

            restaurada.onActivityStopped(atividade)
            restaurada.onActivityStarted(atividade)
            assertNotEquals(restaurada.sessao.value, restaurada.sobreConcluido)
            assertNotEquals(restaurada.sessao.value, restaurada.configuracaoApresentada)
        }
    }

    @Test
    fun bibliotecaRecusaChamadasDiretasEPreservaPendencia() {
        val nome = "termos-${UUID.randomUUID()}"
        val raiz = File(app.cacheDir, nome).apply { mkdir() }
        val prefs = app.getSharedPreferences(nome, Context.MODE_PRIVATE)
        try {
            val falha = Midia(id = UUID.randomUUID().toString(), titulo = "Falha", origem = "https://exemplo.invalid/a.mp4", estado = Estado.Falhou,
                grupo = UUID.randomUUID().toString())
            val pendente = Midia(id = UUID.randomUUID().toString(), titulo = "Pendente", origem = "https://exemplo.invalid/b.mp4", estado = Estado.Pendente)
            Registros(raiz.resolve("registros.json")).gravar(listOf(falha, pendente), emptyList())
            val biblioteca = Biblioteca(app, raiz, preferencias = prefs)
            val consulta = Consulta("https://exemplo.invalid/a.mp4", "A", "Link direto", opcoes = emptyList())
            val opcao = Opcao("original", "mp4")
            val operacoes = listOf<() -> Unit>(
                { runBlocking { biblioteca.consultar(consulta.origem, null) } },
                { biblioteca.adicionar(consulta, opcao) },
                { biblioteca.repetir(falha.id) },
                { biblioteca.repetirFalhasGrupo(falha.grupo) },
            )
            for (acao in operacoes) {
                assertEquals(MensagemTermos, assertThrows(ErroMidia::class.java) { acao() }.message)
            }
            biblioteca.despertarFila()
            runBlocking { biblioteca.executarFila() }
            assertEquals(listOf(Estado.Falhou, Estado.Pendente), biblioteca.midias.value.map { it.estado })
            assertFalse(raiz.resolve("aceite-termos.json").exists())
        } finally {
            raiz.deleteRecursively()
            app.deleteSharedPreferences(nome)
        }
    }
}
