package com.mediaflow.android

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

/** Carga local repetida, opt-in; os recursos são amostrados no mesmo processo. */
@RunWith(AndroidJUnit4::class)
class EnduranceLocalTest {
    @Test fun recortesRepetidos() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("endurance_local") == "1")
        val ciclos = InstrumentationRegistry.getArguments().getString("ciclos")?.toIntOrNull() ?: 120
        require(ciclos in 20..1000 && ciclos % 20 == 0)
        val app = ins.targetContext.applicationContext
        val raiz = File(app.cacheDir, "endurance-${UUID.randomUUID()}").apply { mkdirs() }
        val motor = Motor(app)
        val diag = Diagnostico(File(raiz, "diag"))
        fun medir(ciclo: Int, desde: Long) {
            val memoria = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val fds = File("/proc/self/fd").list()?.size ?: -1
            val threads = File("/proc/self/task").list()?.size ?: -1
            Log.i("MF-Endurance", "ciclo=$ciclo elapsed_ms=${SystemClock.elapsedRealtime() - desde} pss_kib=${memoria.totalPss} heap_nativo_bytes=${Debug.getNativeHeapAllocatedSize()} fds=$fds threads=$threads")
        }
        try {
            val versao = motor.versao()
            assertTrue(versao.isNotBlank())
            val fontes = listOf("mp3", "mp4").associateWith { formato ->
                File(raiz, "fonte.$formato").also { f ->
                    ins.context.assets.open("sintetico-20s.$formato").use { entrada ->
                        f.outputStream().use { entrada.copyTo(it) }
                    }
                }
            }
            val hashes = fontes.mapValues { (_, f) -> f.inputStream().use(::hashDe) }
            val planos = fontes.mapValues { (_, f) -> planejarRecorte(Trecho(5, 13), duracaoMs(f)) }
            val inicio = SystemClock.elapsedRealtime()
            medir(0, inicio)
            repeat(ciclos) { i ->
                val formato = if (i % 2 == 0) "mp3" else "mp4"
                val fonte = fontes.getValue(formato)
                val plano = planos.getValue(formato)
                val saida = File(raiz, "saida.$formato")
                assertEquals(versao, motor.versao())
                motor.recortar(fonte, saida, plano, formato, raiz, diag)
                assertEquals(formato == "mp3", validarMidia(saida,
                    if (formato == "mp3") Esperado.Audio else Esperado.VideoComAudio))
                assertTrue(recorteConfere(plano, duracaoMs(saida), video = formato == "mp4"))
                assertTrue(saida.delete())
                if ((i + 1) % 20 == 0) {
                    assertTrue(motor.aguardarProcessos())
                    medir(i + 1, inicio)
                }
            }
            for ((formato, fonte) in fontes) {
                assertEquals(hashes.getValue(formato), fonte.inputStream().use(::hashDe))
            }
            assertFalse(raiz.listFiles().orEmpty().any { it.name.startsWith("saida.") })
            // Uma amostra depois de descanso; não force GC, para não ocultar retenção.
            kotlinx.coroutines.delay(3000)
            medir(ciclos, inicio)
        } finally {
            raiz.deleteRecursively()
        }
    }
}
