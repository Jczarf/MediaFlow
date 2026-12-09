package com.mediaflow.android.sistema

import java.util.concurrent.CancellationException
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.transferencias.relogio

internal enum class OperacaoMedida { Consulta, Download }

internal enum class EtapaMedida {
    Python, ExtracaoConsulta, SondagemConsulta, Catalogo, Playlist, ConsultaDireta,
    Preparacao, SondagemDownload, ExtracaoETransferencia, ExtracaoDownload,
    TransferenciaRede, TransferenciaDireta, Ffmpeg, Validacao, Recorte, Metadados, Publicacao,
}

/** Uma amostra por operação, sem URL, título, identificador ou dados do aparelho. */
internal class MedicaoDesempenho(
    private val relogio: () -> Long = System::nanoTime,
) {
    private val inicio = relogio()
    private val etapas = mutableListOf<Pair<EtapaMedida, Long>>()

    internal fun agora() = relogio()

    internal fun registrar(etapa: EtapaMedida, ms: Long) {
        if (ms >= 0) etapas.add(etapa to ms)
    }

    internal fun registrarDesde(etapa: EtapaMedida, inicio: Long) =
        registrar(etapa, (relogio() - inicio) / 1_000_000)

    inline fun <T> medir(etapa: EtapaMedida, acao: () -> T): T {
        val inicio = agora()
        try {
            return acao()
        } finally {
            registrarDesde(etapa, inicio)
        }
    }

    fun resumo(operacao: OperacaoMedida, origem: Origem?, resultado: String): String =
        buildString {
            append("operacao=${operacao.name} origem=${origem?.id ?: "direto"} resultado=$resultado")
            append(" total_ms=${(relogio() - inicio) / 1_000_000}")
            etapas.forEach { (etapa, ms) -> append(" ${etapa.name}_ms=$ms") }
        }
}

/** O registro é único, ao final, inclusive em falha ou cancelamento. */
internal inline fun <T> Diagnostico?.medirOperacao(
    operacao: OperacaoMedida,
    origem: Origem?,
    acao: (MedicaoDesempenho) -> T,
): T {
    val medicao = MedicaoDesempenho()
    var resultado = "falha"
    try {
        return acao(medicao).also { resultado = "ok" }
    } catch (erro: CancellationException) {
        resultado = "cancelado"
        throw erro
    } finally {
        this?.registrar("desempenho", medicao.resumo(operacao, origem, resultado))
    }
}
