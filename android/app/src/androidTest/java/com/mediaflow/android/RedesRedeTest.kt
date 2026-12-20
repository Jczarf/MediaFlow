package com.mediaflow.android

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.ObservadorTransferencia
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.duracaoMs
import com.mediaflow.android.motor.lerTrilhas
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.MedicaoDesempenho
import com.mediaflow.android.sistema.OperacaoMedida
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Ensaio opcional com a rede real: `-e redes_rede 1 -e url <publicação>`. Consulta e baixa
 * para o cache o menor vídeo, o MP3 e o M4A, quando oferecidos. `-e qualidade 1080` baixa
 * só essa opção e decodifica o primeiro quadro. Use só publicações de licença conferida. A primeira falha encerra o ensaio, sem repetir.
 */
class RedesRedeTest {
    @Test fun publicacao() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val argumentos = InstrumentationRegistry.getArguments()
        assumeTrue(argumentos.getString("redes_rede") == "1")
        val app = ins.targetContext
        check(app.packageName != "com.mediaflow.android")
        val pasta = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val motor = Motor(app)
        val diag = Diagnostico(File(pasta, "diag"))
        val observador = ObservadorTransferencia { _, _, _ -> }
        try {
            val consulta = (motor.consultar(requireNotNull(argumentos.getString("url")), null,
                diagnostico = diag, observador = observador) as Resultado.Unica).consulta
            val origem = requireNotNull(Origem.porId(consulta.idOrigem))
            Log.i("MF-Redes", "${origem.id} duracao=${consulta.duracao} opcoes=" + consulta.opcoes.joinToString {
                "${it.id}(${it.larguraPixels}x${it.alturaPixels} mudo=${it.semAudio} confirmado=${it.codecsConfirmados} bytes=${it.tamanho})"
            })
            val menorVideo = consulta.opcoes.filter { !it.audio }.minByOrNull { it.altura }
            val pedida = argumentos.getString("qualidade")
            val escolhidas = if (pedida == null) listOfNotNull(menorVideo) + consulta.opcoes.filter { it.audio }
                else listOf(consulta.opcoes.first { it.id == pedida })
            for (opcao in escolhidas) {
                val trabalho = File(pasta, opcao.id).apply { mkdirs() }
                val saida = File(trabalho, "saida")
                val medicao = MedicaoDesempenho()
                val midia = Midia(UUID.randomUUID().toString(), "Ensaio", consulta.origem, formato = opcao.formato,
                    opcao = opcao.id, audio = opcao.audio, plataforma = origem.id, origemResolvida = consulta.origemResolvida)
                val produzido = motor.transferir(midia, trabalho, saida, observador, diag, medicao) {}
                val esperado = when (opcao.formato) {
                    "mp3" -> Esperado.Audio
                    "m4a" -> Esperado.M4a
                    else -> Esperado.VideoComAudio
                }
                assertEquals(opcao.audio, validarMidia(saida, esperado, semAudio = produzido.semAudio,
                    altaResolucao = produzido.altaResolucao, exigirMp4H264 = !opcao.audio && produzido.altaResolucao == null))
                Log.i("MF-Redes", "${origem.id} ${opcao.id} ok bytes=${saida.length()} duracao_ms=${duracaoMs(saida)} " +
                    medicao.resumo(OperacaoMedida.Download, origem, "ok"))
                if (pedida != null) {
                    Log.i("MF-Redes", "${origem.id} ${opcao.id} trilhas=${lerTrilhas(saida)} primeiro_quadro=${primeiroQuadro(saida)}")
                }
            }
        } finally {
            if (diag.arquivo.exists()) diag.arquivo.useLines { linhas -> linhas.forEach { Log.i("MF-Redes", it) } }
            pasta.deleteRecursively()
        }
    }
}
