package com.mediaflow.android

import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chaquo.python.Python
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.duracaoMs
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.transferencias.Trecho
import com.mediaflow.android.transferencias.planejarRecorte
import com.mediaflow.android.transferencias.recorteConfere

/** Medição local opt-in, sem rede, sem limiares dependentes do hardware. */
@RunWith(AndroidJUnit4::class)
class BenchmarkLocalTest {
    @Test fun perfilLocal() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("benchmark_local") == "1")
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext.applicationContext
        val raiz = File(app.cacheDir, "benchmark-${UUID.randomUUID()}").apply { mkdirs() }
        val motor = Motor(app)
        val diag = Diagnostico(File(raiz, "diag"))
        fun pss() = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss
        fun relatar(texto: String) = Log.i("MF-Benchmark", texto)
        try {
            assertFalse("Execute em processo novo, separado da regressão.", Python.isStarted())
            val antes = pss()
            val inicio = System.nanoTime()
            val versao = motor.versao()
            val frio = (System.nanoTime() - inicio) / 1_000_000
            assertTrue(versao.isNotBlank())
            relatar("python_frio_ms=$frio pss_antes_kib=$antes pss_python_kib=${pss()}")
            val quentes = List(10) {
                val t = System.nanoTime()
                assertEquals(versao, motor.versao())
                (System.nanoTime() - t) / 1_000_000
            }
            relatar("python_quente_ms=${quentes.joinToString(",")}")
            for (formato in listOf("mp3", "mp4")) {
                val fonte = File(raiz, "fonte.$formato")
                ins.context.assets.open("sintetico-20s.$formato").use { entrada ->
                    fonte.outputStream().use { entrada.copyTo(it) }
                }
                val hash = fonte.inputStream().use(::hashDe)
                val plano = planejarRecorte(Trecho(5, 13), duracaoMs(fonte))
                val tempos = mutableListOf<Long>()
                repeat(10) {
                    val saida = File(raiz, "saida.$formato")
                    val t = System.nanoTime()
                    motor.recortar(fonte, saida, plano, formato, raiz, diag)
                    tempos += (System.nanoTime() - t) / 1_000_000
                    assertEquals(formato == "mp3", validarMidia(saida,
                        if (formato == "mp3") Esperado.Audio else Esperado.VideoComAudio))
                    assertTrue(recorteConfere(plano, duracaoMs(saida), video = formato == "mp4"))
                    assertTrue(saida.delete())
                }
                assertEquals(hash, fonte.inputStream().use(::hashDe))
                relatar("recorte_${formato}_ms=${tempos.joinToString(",")} pss_kib=${pss()}")
            }
            assertTrue(motor.aguardarProcessos())
        } finally {
            raiz.deleteRecursively()
        }
    }
}
