package com.mediaflow.android

import java.nio.file.Files
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.EtapaMedida
import com.mediaflow.android.sistema.MedicaoDesempenho
import com.mediaflow.android.sistema.OperacaoMedida
import com.mediaflow.android.sistema.medirOperacao

class DesempenhoTest {
    @Test
    fun registraTemposMonotonicos() {
        var nanos = 0L
        val medicao = MedicaoDesempenho { nanos }
        assertEquals(7, medicao.medir(EtapaMedida.Python) {
            nanos += 2_500_000
            7
        })
        medicao.registrar(EtapaMedida.ExtracaoDownload, 18)
        medicao.registrar(EtapaMedida.TransferenciaRede, -1)
        nanos += 21_000_000
        assertEquals(
            "operacao=Consulta origem=youtube resultado=ok total_ms=23 Python_ms=2 ExtracaoDownload_ms=18",
            medicao.resumo(OperacaoMedida.Consulta, Origem.YouTube, "ok"),
        )
    }

    @Test
    fun registroLocalNaoIncluiResultadoNemMensagemDeErro() {
        val pasta = Files.createTempDirectory("desempenho").toFile()
        try {
            val diagnostico = Diagnostico(pasta)
            val segredo = "https://example.com/privado?token=segredo"
            assertEquals(segredo, diagnostico.medirOperacao(OperacaoMedida.Consulta, Origem.YouTube) {
                it.medir(EtapaMedida.ExtracaoConsulta) { segredo }
            })
            val falha = IllegalStateException(segredo)
            assertSame(falha, runCatching {
                diagnostico.medirOperacao(OperacaoMedida.Download, Origem.TikTok) {
                    it.medir(EtapaMedida.Preparacao) { throw falha }
                }
            }.exceptionOrNull())
            val cancelamento = CancellationException(segredo)
            assertSame(cancelamento, runCatching {
                diagnostico.medirOperacao(OperacaoMedida.Download, null) {
                    it.medir(EtapaMedida.TransferenciaDireta) { throw cancelamento }
                }
            }.exceptionOrNull())
            val linhas = diagnostico.arquivo.readLines()
            assertEquals(3, linhas.size)
            assertTrue(linhas[0].contains("resultado=ok"))
            assertTrue(linhas[1].contains("resultado=falha") && linhas[1].contains("Preparacao_ms="))
            assertTrue(linhas[2].contains("resultado=cancelado") && linhas[2].contains("origem=direto"))
            assertFalse(linhas.any { it.contains("segredo") || it.contains("example.com") })
        } finally {
            pasta.deleteRecursively()
        }
    }
}
