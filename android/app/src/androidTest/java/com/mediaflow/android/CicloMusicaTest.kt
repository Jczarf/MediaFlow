package com.mediaflow.android

import android.app.Application
import android.os.Process
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.reproducao.Reprodutor

/** Somente em perfil descartável: o serviço usa a biblioteca real da aplicação. */
@RunWith(AndroidJUnit4::class)
class CicloMusicaTest {
    @Test fun reconectarSemInterromperFaixaNemExecutarComandoAntigo() = runBlocking<Unit> {
        val ins = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("ciclo_musica") == "1")
        check(Process.myUid() / 100000 > 0) { "Use somente perfil descartável." }
        val app = ins.targetContext.applicationContext as Application
        val registros = File(app.filesDir, "registros.json")
        check(!registros.exists())
        val id = UUID.randomUUID().toString()
        val arquivo = File(app.filesDir, "midia/$id.mp3").apply { parentFile?.mkdirs() }
        ins.context.assets.open("sintetico-20s.mp3").use { entrada ->
            arquivo.outputStream().use { entrada.copyTo(it) }
        }
        val hash = arquivo.inputStream().use(::hashDe)
        val faixa = Midia(id, "Ensaio ciclo musical", "", Estado.Disponivel,
            arquivo = arquivo.name, formato = "mp3", audio = true, tamanho = hash.bytes, sha256 = hash.sha256)
        Registros(registros).gravar(listOf(faixa), emptyList())
        aceiteDeTeste(app, app.filesDir).salvarSobre(true)
        val r = Reprodutor(app)
        var atividade: ActivityScenario<MainActivity>? = null
        suspend fun aguardar(condicao: () -> Boolean) = withTimeout(10000) {
            while (!withContext(Dispatchers.Main) { condicao() }) delay(50)
        }
        try {
            atividade = ActivityScenario.launch(MainActivity::class.java)
            (app as MediaFlowApp).biblioteca.aguardarRecuperacao()
            withContext(Dispatchers.Main) {
                // A primeira conexão é abandonada antes de seu callback; não deve tocar.
                r.tocar(listOf(faixa))
                r.desconectar()
                r.conectar()
            }
            delay(700)
            assertFalse(r.estado.value.ativa)
            withContext(Dispatchers.Main) { r.tocar(listOf(faixa)) }
            aguardar { r.estado.value.tocando && r.posicao() > 100 }
            val antes = withContext(Dispatchers.Main) { r.posicao() }
            repeat(5) {
                withContext(Dispatchers.Main) {
                    r.desconectar()
                    r.conectar()
                }
                aguardar { r.estado.value.tocando && r.estado.value.atual?.id == id }
            }
            withContext(Dispatchers.Main) { r.desconectar() }
            delay(500)
            withContext(Dispatchers.Main) { r.conectar() }
            aguardar { r.estado.value.tocando && r.posicao() > antes + 300 }
            assertEquals(listOf(id), r.estado.value.fila.map { it.id })
            withContext(Dispatchers.Main) { r.encerrar() }
            aguardar { !r.estado.value.ativa }
            assertEquals(hash, arquivo.inputStream().use(::hashDe))
        } finally {
            withContext(Dispatchers.Main) { r.desconectar() }
            atividade?.close()
        }
    }
}
