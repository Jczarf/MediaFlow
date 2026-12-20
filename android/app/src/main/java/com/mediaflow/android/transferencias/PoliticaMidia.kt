package com.mediaflow.android.transferencias

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.sistema.Diagnostico

/** Só um documento que o provedor informa estar vazio recebe a cópia. */
internal fun podeExportarPara(tamanhoAtual: Long?) = tamanhoAtual == 0L

internal const val ExportacaoIncompleta =
    "Não foi possível salvar a cópia. Um arquivo incompleto pode ter ficado na pasta escolhida; " +
        "confira e exclua-o pelo gerenciador de arquivos. O arquivo da biblioteca não foi alterado."

/** Um download existente equivale ao pedido se tem o mesmo tipo e cabe na política. */
internal fun atendePolitica(midia: Midia, politica: String): Boolean = when {
    midia.trecho != null -> false
    politica == "mp3" || politica == "m4a" -> midia.formato == politica
    politica.startsWith("ate-") && midia.formato == "mp4" && !midia.semAudio -> {
        val produzida = (midia.opcaoEfetiva.ifBlank { midia.opcao }).toIntOrNull()
        val limite = politica.removePrefix("ate-").toIntOrNull()
        produzida != null && limite != null && produzida in 1..limite
    }
    else -> false
}

internal const val ArquivoNaoConfirmado =
    "Arquivo preservado, mas não foi possível confirmar que é uma mídia válida. Exclua-o se não precisar dele."

/** A saída está validada, mas a pasta de downloads está inacessível; ela foi guardada para publicar depois. */
internal class PublicacaoAdiada(val nome: String) : ErroMidia(
    "Download concluído e verificado. Ele vai para a pasta de downloads assim que ela estiver autorizada e acessível, " +
        "sem baixar de novo.",
)

internal const val FalhaAoGravarAutorizacao =
    "Não foi possível gravar a autorização da pasta de downloads. Confira o espaço disponível e tente novamente."

internal fun mimeDe(formato: String, audio: Boolean) = when (formato) {
    "mp3" -> "audio/mpeg"
    "m4a" -> "audio/mp4"
    "ogg", "wav" -> "audio/$formato"
    else -> "${if (audio) "audio" else "video"}/$formato"
}

internal const val SemEspaco = "Espaço insuficiente no aparelho. Libere espaço e tente novamente."

/** Texto curto para a interface. O detalhe técnico vai para o [Diagnostico]. */
internal fun mensagemDeFalha(erro: Throwable): String {
    val causas = generateSequence(erro) { it.cause }.take(8).toList()
    return when {
        erro is ErroMidia -> erro.message.orEmpty()
        causas.any { it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m } } -> SemEspaco
        causas.any { it is UnknownHostException || it is ConnectException || it is SocketTimeoutException } ->
            "Não foi possível conectar à origem. Confira a conexão e tente novamente."
        causas.any { it is SSLException } -> "A conexão segura com a origem falhou."
        erro is SecurityException -> "O arquivo original está indisponível."
        erro is IOException -> "Falha ao receber ou gravar a mídia."
        else -> "Não foi possível salvar a mídia."
    }
}
