package com.mediaflow.android.biblioteca

import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.TipoEndereco
import com.mediaflow.android.motor.identificarOrigem

/** Identidade da origem, independente do título, caminho e organização local. */
internal data class IdentidadeOrigem(val plataforma: String, val chave: String)

internal fun identidadeOrigem(url: String, plataforma: String): IdentidadeOrigem? {
    if (url.isBlank()) return null
    val reconhecida = runCatching { identificarOrigem(url) }.getOrElse { return null }
    if (reconhecida == null) return IdentidadeOrigem("", url).takeIf { plataforma.isBlank() }
    if (reconhecida.tipo == TipoEndereco.Playlist || plataforma.isNotBlank() && plataforma != reconhecida.origem.id) return null
    return IdentidadeOrigem(reconhecida.origem.id, reconhecida.idExterno ?: reconhecida.url)
}

/** Um link curto só ganha identidade definitiva com destino válido da mesma origem. */
internal fun resolverOrigemCurta(original: String, plataforma: String, resolvida: String): String {
    if (plataforma != Origem.TikTok.id || resolvida.isBlank()) return ""
    val entrada = runCatching { identificarOrigem(original, Origem.TikTok) }.getOrNull() ?: return ""
    if (entrada.idExterno != null || entrada.tipo != TipoEndereco.Video) return ""
    val destino = runCatching { identificarOrigem(resolvida, Origem.TikTok) }.getOrNull() ?: return ""
    return destino.url.takeIf { destino.tipo == TipoEndereco.Video && destino.idExterno != null }.orEmpty()
}

internal fun identidadeOrigem(midia: Midia): IdentidadeOrigem? =
    identidadeOrigem(resolverOrigemCurta(midia.origem, midia.plataforma, midia.origemResolvida).ifBlank { midia.origem }, midia.plataforma)

internal enum class VinculoDownload { NaFila, Disponivel, Inacessivel, Anterior }
internal data class CorrespondenciaDownload(val midia: Midia, val vinculo: VinculoDownload)

internal fun vinculoDownload(midia: Midia, acessivel: Boolean): VinculoDownload = when {
    midia.estado.ativo || midia.estado == Estado.Pendente -> VinculoDownload.NaFila
    midia.estado == Estado.Disponivel -> if (acessivel) VinculoDownload.Disponivel else VinculoDownload.Inacessivel
    else -> VinculoDownload.Anterior
}

/** Para um pedido individual, compara a qualidade efetivamente produzida quando conhecida. */
internal fun mesmaVariante(registro: Midia, pedido: Midia): Boolean {
    if (registro.formato != pedido.formato || registro.audio != pedido.audio || registro.trecho != pedido.trecho) return false
    if (registro.formato == "mp4" && registro.semAudio != pedido.semAudio) return false
    val opcao = registro.opcaoEfetiva.ifBlank { registro.opcao }
    return opcao.isNotBlank() && opcao == pedido.opcao
}

/** A qualidade de uma playlist em execução ainda pode coincidir com a pedida. */
internal fun variantePossivelNaFila(registro: Midia, pedido: Midia): Boolean {
    if (!registro.estado.ativo && registro.estado != Estado.Pendente) return false
    if (registro.formato != "mp4" || pedido.formato != "mp4" || registro.trecho != pedido.trecho ||
        registro.semAudio != pedido.semAudio || registro.opcaoEfetiva.isNotBlank()) return false
    val limite = registro.opcao.takeIf { it.startsWith("ate-") }?.removePrefix("ate-")?.toIntOrNull() ?: return false
    val altura = pedido.opcao.toIntOrNull()
    val outroLimite = pedido.opcao.takeIf { it.startsWith("ate-") }?.removePrefix("ate-")?.toIntOrNull()
    return if (altura != null) altura in 1..limite else limite > 0 && outroLimite != null && outroLimite > 0
}

internal fun mesmaOrigem(registro: Midia, pedido: Midia): Boolean {
    val identidade = identidadeOrigem(pedido) ?: return false
    val anterior = identidadeOrigem(registro) ?: return false
    if (anterior == identidade) return true
    // Dois destinos conhecidos e diferentes nunca coincidem, mesmo que o alias tenha sido reutilizado.
    // Um registro legado com o mesmo link curto continua sendo um candidato, não prova de identidade.
    if (anterior.plataforma != Origem.TikTok.id || identidade.plataforma != Origem.TikTok.id) return false
    if (!anterior.chave.startsWith("https://") && !identidade.chave.startsWith("https://")) return false
    return identidadeOrigem(registro.origem, registro.plataforma) == identidadeOrigem(pedido.origem, pedido.plataforma)
}

/** Verifica a fila nos dois sentidos, inclusive quando o pedido é uma política até-N. */
internal fun pedidoJaNaFila(registro: Midia, pedido: Midia): Boolean {
    if (registro.id == pedido.id || vinculoDownload(registro, false) != VinculoDownload.NaFila || !mesmaOrigem(registro, pedido)) return false
    val pendente = pedido.copy(estado = Estado.Pendente, opcaoEfetiva = "")
    return mesmaVariante(registro, pendente) || variantePossivelNaFila(registro, pendente) ||
        variantePossivelNaFila(pendente, registro.copy(opcao = registro.opcaoEfetiva.ifBlank { registro.opcao }))
}

internal class ConflitoDownload(val correspondencias: List<CorrespondenciaDownload>) : ErroMidia(
    if (correspondencias.any { it.vinculo == VinculoDownload.NaFila }) "Esta mídia já está na fila." else "Existe um registro equivalente na biblioteca ou no histórico.",
)

internal data class ResumoDuplicadosPlaylist(
    val disponiveis: Set<String> = emptySet(),
    val inacessiveis: Set<String> = emptySet(),
    val anteriores: Set<String> = emptySet(),
    val naFila: Set<String> = emptySet(),
    val registrosPorVideo: Map<String, Set<String>> = emptyMap(),
) {
    val registrados get() = disponiveis + inacessiveis + anteriores
    val registrosConfirmaveis get() = registrados.flatMapTo(mutableSetOf()) { registrosPorVideo[it].orEmpty() }
}
