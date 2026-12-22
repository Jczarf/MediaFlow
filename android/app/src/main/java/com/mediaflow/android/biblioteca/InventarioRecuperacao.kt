package com.mediaflow.android.biblioteca

import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import com.mediaflow.android.motor.nomeLegivel
import com.mediaflow.android.armazenamento.Copia
import com.mediaflow.android.armazenamento.Local

internal const val LimiteBuscaRecuperacao = 20_000
internal const val LimiteBytesRecuperacao = 32L * 1024 * 1024 * 1024
internal const val LimiteProfundidadeRecuperacao = 16

internal data class EntradaRecuperacao(val local: Local, val tamanho: Long?, val pasta: List<String> = emptyList())
internal data class InventarioRecuperacao(
    val arquivos: List<ArquivoConferido>, val examinados: Int, val inacessiveis: Int, val bytesLidos: Long,
    val ignorados: Int = 0, val problemas: List<String> = emptyList(),
    val pastas: Map<Local, List<String>> = emptyMap(),
)

internal data class MetadadosImportacao(val audio: Boolean, val duracao: Long = 0, val qualidade: String = "", val titulo: String = "", val autor: String = "")

internal data class BuscaRecuperacao(val inventario: InventarioRecuperacao, val candidatos: List<CandidatoRecuperacao>) {
    fun resumoBusca(): String {
        if (candidatos.isEmpty()) return "Nenhuma mídia compatível encontrada. Confira a pasta e a permissão de leitura."
        val contagens = candidatos.groupingBy { it.situacao }.eachCount()
        val vinculos = candidatos.count { it.relincagem }
        val novas = (contagens[SituacaoRecuperacao.Recuperavel] ?: 0) - vinculos
        return buildList {
            if (novas > 0) add(if (novas == 1) "1 mídia nova" else "$novas mídias novas")
            if (vinculos > 0) add(if (vinculos == 1) "1 vínculo a restaurar" else "$vinculos vínculos a restaurar")
            contagens[SituacaoRecuperacao.Ambigua]?.let { add(if (it == 1) "1 correspondência ambígua" else "$it correspondências ambíguas") }
            contagens[SituacaoRecuperacao.Conflito]?.let { add(if (it == 1) "1 conflito" else "$it conflitos") }
            contagens[SituacaoRecuperacao.Ausente]?.let { add("$it sem arquivo livre") }
            contagens[SituacaoRecuperacao.JaRegistrada]?.let { add("$it já na biblioteca") }
        }.joinToString(" · ")
    }

    fun foraDaSelecao() = candidatos.filter { it.situacao != SituacaoRecuperacao.Recuperavel }
        .sortedBy { it.situacao == SituacaoRecuperacao.JaRegistrada }
}

/** A árvore concede acesso, mas não faz parte da identidade do documento. */
internal fun identidadeDocumento(uri: String): String? = runCatching {
    val u = URI(uri)
    if (u.scheme != "content" || u.rawAuthority.isNullOrBlank()) return null
    val partes = u.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
    val id = when {
        partes.size == 2 && partes[0] == "document" -> partes[1]
        partes.size == 4 && partes[0] == "tree" && partes[2] == "document" -> partes[3]
        else -> return null
    }
    "${u.rawAuthority}/${URLDecoder.decode(id.replace("+", "%2B"), "UTF-8")}"
}.getOrNull()

internal fun chaveDocumentoPrimario(relativo: String?): String? = relativo?.takeIf {
    it.isNotBlank() && it.split('/').all(::nomeSimples)
}?.let { "documento:com.android.externalstorage.documents/primary:$it" }

/** Quando uma referência local antiga não pode ser convertida, não presume que seja distinta do SAF. */
internal fun aliasLocalIncerto(a: String, b: String): Boolean {
    fun semConversao(chave: String) = chave.startsWith("content://media/") || chave.startsWith("file://")
    fun documento(chave: String) = chave.startsWith("documento:com.android.externalstorage.documents/") ||
        chave.startsWith("documento:com.android.providers.media.documents/")
    return semConversao(a) && documento(b) || semConversao(b) && documento(a) ||
        documento(a) && documento(b) && a.substringBefore('/') != b.substringBefore('/')
}

internal class LimiteRecuperacao : IOException("Limite de busca atingido. Escolha uma pasta menor.")

/** Só lê candidatos compatíveis pelo tamanho. Os limites nunca produzem um plano parcial silencioso. */
internal fun conferirArquivos(
    manifesto: ManifestoBiblioteca,
    entradas: Sequence<EntradaRecuperacao>,
    abrir: (Local) -> InputStream,
    validar: (Local, Midia) -> Boolean,
    verificarCancelamento: () -> Unit = {},
    aoAvancar: (Int, Long) -> Unit = { _, _ -> },
    limiteItens: Int = LimiteBuscaRecuperacao,
    limiteBytes: Long = LimiteBytesRecuperacao,
): InventarioRecuperacao {
    val seguras = prepararManifesto(manifesto.midias, manifesto.organizacao).midias
    val tamanhos = seguras.mapTo(hashSetOf()) { it.tamanho }
    val maximo = tamanhos.maxOrNull() ?: return InventarioRecuperacao(emptyList(), 0, 0, 0)
    val porCopia = seguras.groupBy { Copia(it.tamanho, it.sha256) }
    val conferidos = mutableListOf<ArquivoConferido>()
    val pastas = mutableMapOf<Local, List<String>>()
    var examinados = 0
    var inacessiveis = 0
    var bytes = 0L
    val buffer = ByteArray(256 * 1024)
    for (entrada in entradas) {
        verificarCancelamento()
        if (++examinados > limiteItens) throw LimiteRecuperacao()
        try {
            if (entrada.tamanho != null && entrada.tamanho !in tamanhos) continue
            val hash = MessageDigest.getInstance("SHA-256")
            var total = 0L
            abrir(entrada.local).use { fluxo ->
                while (true) {
                    verificarCancelamento()
                    val n = fluxo.read(buffer)
                    if (n < 0) break
                    if (n == 0) throw IOException("Leitura sem progresso")
                    if (bytes > limiteBytes - n) throw LimiteRecuperacao()
                    bytes += n
                    total += n
                    if (total > maximo) break
                    hash.update(buffer, 0, n)
                }
            }
            if (total !in tamanhos) continue
            val copia = Copia(total, hash.digest().joinToString("") { "%02x".format(it) })
            val correspondencias = porCopia[copia].orEmpty()
            if (correspondencias.isNotEmpty()) {
                // Um manifesto não pode declarar uma faixa de áudio como vídeo (ou vice-versa).
                if (correspondencias.all { validar(entrada.local, it) }) {
                    conferidos += ArquivoConferido(entrada.local, copia)
                    pastas[entrada.local] = entrada.pasta
                }
                else inacessiveis++
            }
        } catch (erro: CancellationException) { throw erro }
        catch (erro: LimiteRecuperacao) { throw erro }
        catch (_: Exception) { inacessiveis++ }
        finally { aoAvancar(examinados, bytes) }
    }
    verificarCancelamento()
    return InventarioRecuperacao(conferidos, examinados, inacessiveis, bytes, pastas = pastas)
}


/** Descoberta assistida: identidade nova por conteúdo, sem inventar origem ou agrupamento. */
internal fun descobrirMidias(
    entradas: Sequence<EntradaRecuperacao>,
    abrir: (Local) -> InputStream,
    somenteAudio: (Local) -> Boolean,
    verificarCancelamento: () -> Unit = {},
    aoAvancar: (Int, Long) -> Unit = { _, _ -> },
    limiteItens: Int = LimiteBuscaRecuperacao,
    limiteBytes: Long = LimiteBytesRecuperacao,
    metadados: ((Local) -> MetadadosImportacao)? = null,
): Pair<ManifestoBiblioteca, InventarioRecuperacao> {
    val registros = linkedMapOf<Copia, Midia>()
    val conferidos = mutableListOf<ArquivoConferido>()
    val buffer = ByteArray(256 * 1024)
    var examinados = 0
    var inacessiveis = 0
    var ignorados = 0
    val problemas = mutableListOf<String>()
    val pastas = mutableMapOf<Local, List<String>>()
    fun problema(nome: String, motivo: String) {
        if (problemas.size < 30) problemas += "$nome: $motivo"
    }
    var bytes = 0L
    for (entrada in entradas) {
        verificarCancelamento()
        if (++examinados > limiteItens) throw LimiteRecuperacao()
        try {
            val local = entrada.local
            val formato = local.nome.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
            if (!localRecuperavel(local) || formato !in FormatosAceitos) {
                ignorados++
                problema(local.nome, "Formato não suportado")
                continue
            }
            val info = metadados?.invoke(local) ?: MetadadosImportacao(somenteAudio(local))
            val audio = info.audio
            if (!audio && formato in setOf("mp3", "m4a", "ogg", "wav")) throw IOException("Formato incompatível com as trilhas.")
            val hash = MessageDigest.getInstance("SHA-256")
            var total = 0L
            abrir(local).use { fluxo ->
                while (true) {
                    verificarCancelamento()
                    val n = fluxo.read(buffer)
                    if (n < 0) break
                    if (n == 0) throw IOException("Leitura sem progresso")
                    if (bytes > limiteBytes - n) throw LimiteRecuperacao()
                    bytes += n
                    total += n
                    hash.update(buffer, 0, n)
                }
            }
            if (total == 0L || entrada.tamanho != null && entrada.tamanho != total) throw IOException("Tamanho inconsistente.")
            val copia = Copia(total, hash.digest().joinToString("") { "%02x".format(it) })
            if (copia !in registros) {
                if (registros.size >= LimiteItensManifesto) throw LimiteRecuperacao()
                val id = java.util.UUID.nameUUIDFromBytes("mediaflow:descoberta:${copia.bytes}:${copia.sha256}".toByteArray(Charsets.UTF_8)).toString()
                registros[copia] = Midia(id, info.titulo.ifBlank { nomeLegivel(local.nome) }.take(240), "", Estado.Disponivel,
                    formato = formato, tamanho = total, audio = audio, sha256 = copia.sha256,
                    duracao = info.duracao, qualidade = info.qualidade, autor = info.autor.take(120))
            }
            conferidos += ArquivoConferido(local, copia)
            pastas[local] = entrada.pasta
        } catch (erro: CancellationException) { throw erro }
        catch (erro: LimiteRecuperacao) { throw erro }
        catch (erro: Exception) {
            inacessiveis++
            problema(entrada.local.nome, (erro as? com.mediaflow.android.motor.ErroMidia)?.message ?: "Leitura ou validação falhou")
        }
        finally { aoAvancar(examinados, bytes) }
    }
    verificarCancelamento()
    return prepararManifesto(registros.values.toList(), OrganizacaoBiblioteca()) to InventarioRecuperacao(conferidos, examinados, inacessiveis, bytes, ignorados, problemas, pastas)
}
