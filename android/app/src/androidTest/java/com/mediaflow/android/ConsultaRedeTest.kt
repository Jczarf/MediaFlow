package com.mediaflow.android

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.ObservadorTransferencia
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.sistema.Diagnostico
import java.io.File
import java.util.UUID
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Medição opcional. Usa endereços públicos de teste e não baixa as mídias. */
@RunWith(AndroidJUnit4::class)
class ConsultaRedeTest {
    @Test fun video() = medir("https://www.youtube.com/watch?v=aqz-KE-bpKQ")

    @Test fun direto() = medir("https://media.w3.org/2010/05/sintel/trailer.mp4")

    private fun medir(url: String) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("consulta_rede") == "1")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        check(app.packageName != "com.mediaflow.android")
        val pasta = File(app.cacheDir, "consulta-${UUID.randomUUID()}")
        val diagnostico = Diagnostico(pasta)
        val motor = Motor(app)
        try {
            val repeticoes = InstrumentationRegistry.getArguments().getString("repeticoes")?.toIntOrNull() ?: 3
            require(repeticoes in 1..5)
            repeat(repeticoes) {
                val observador = ObservadorTransferencia { _, _, _ -> }
                val resultado = motor.consultar(url, null, diagnostico = diagnostico, observador = observador)
                assertTrue(resultado is Resultado.Unica && resultado.consulta.opcoes.isNotEmpty())
                val opcoes = (resultado as Resultado.Unica).consulta.opcoes
                Log.i("MF-Consulta", "opcoes=" + opcoes.joinToString { it.id })
            }
        } finally {
            if (diagnostico.arquivo.exists()) {
                diagnostico.arquivo.useLines { linhas ->
                    linhas.filter { "[desempenho]" in it }.forEach { Log.i("MF-Consulta", it) }
                }
            }
            pasta.deleteRecursively()
        }
    }
}
