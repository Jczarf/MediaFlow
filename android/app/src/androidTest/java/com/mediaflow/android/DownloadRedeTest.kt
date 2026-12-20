package com.mediaflow.android

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.*
import com.mediaflow.android.sistema.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Ensaio opt-in com Big Buck Bunny, Blender Foundation, CC BY 3.0. */
class DownloadRedeTest {
    @Test fun m4a() { baixar("m4a") }
    @Test fun video4k() { baixar("2160") }

    private fun baixar(id: String) = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("download_rede") == "1")
        val app = ins.targetContext
        check(app.packageName != "com.mediaflow.android")
        val pasta = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val motor = Motor(app)
        val diag = Diagnostico(File(pasta, "diag"))
        val observador = ObservadorTransferencia { _, _, _ -> }
        val medicao = MedicaoDesempenho()
        try {
            val consulta = (motor.consultar("https://www.youtube.com/watch?v=aqz-KE-bpKQ", null,
                diagnostico = diag, observador = observador) as Resultado.Unica).consulta
            val opcao = consulta.opcoes.firstOrNull { it.id == id }
            assertNotNull("Opção ausente: $id; disponíveis: ${consulta.opcoes.map { it.id }}", opcao)
            opcao!!
            Log.i("MF-Download", "opcao=$id tamanho_estimado=${opcao.tamanho}")
            val midia = Midia(UUID.randomUUID().toString(), "Big Buck Bunny", consulta.origem,
                formato = opcao.formato, opcao = id, audio = opcao.audio, plataforma = "youtube")
            val saida = File(pasta, "saida")
            val produzido = motor.transferir(midia, pasta, saida, observador, diag, medicao) {}
            assertEquals(id, produzido.opcao)
            val audio = id == "m4a"
            assertEquals(audio, validarMidia(saida, if (audio) Esperado.M4a else Esperado.VideoComAudio,
                altaResolucao = produzido.altaResolucao, exigirMp4H264 = !audio && produzido.altaResolucao == null))
            Log.i("MF-Download", "opcao=$id bytes=${saida.length()} " + medicao.resumo(OperacaoMedida.Download, Origem.YouTube, "ok"))
        } finally {
            if (diag.arquivo.exists()) diag.arquivo.useLines { linhas ->
                linhas.filter { "[desempenho]" in it }.forEach { Log.i("MF-Download", it) }
            }
            pasta.deleteRecursively()
        }
    }
}
