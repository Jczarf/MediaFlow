package com.mediaflow.android.sistema

import android.content.res.AssetManager
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import com.mediaflow.android.biblioteca.gravarAtomicamente

internal data class DocumentoTermos(val versao: String, val sha256: String, val texto: String) {
    companion object {
        fun ler(texto: String): DocumentoTermos {
            val dados = JSONObject(texto)
            val documento = DocumentoTermos(dados.getString("versao"), dados.getString("sha256"), dados.getString("texto"))
            val hash = MessageDigest.getInstance("SHA-256").digest(documento.texto.toByteArray())
                .joinToString("") { "%02x".format(it) }
            require(hash == documento.sha256) { "Documento de termos inválido." }
            return documento
        }
    }

    fun registroValido(registro: String): Boolean = runCatching {
        val dados = JSONObject(registro)
        dados.getString("versao") == versao && dados.getString("sha256") == sha256 &&
            Instant.parse(dados.getString("aceito_em")).toString() == dados.getString("aceito_em")
    }.getOrDefault(false)
}

internal const val MensagemTermos = "Aceite os termos de uso vigentes para consultar ou baixar mídias."

/** Estado desta instalação. Cada decisão só altera o estado em memória após a gravação atômica. */
internal class ApresentacaoLocal(private val assets: AssetManager, raiz: File) {
    val termos = runCatching { DocumentoTermos.ler(lerAsset("documentos/termos.json")) }.getOrNull()
    private val registro = File(raiz, "aceite-termos.json")
    private val preferencia = File(raiz, "preferencia-sobre.json")
    private val estadoAceite = MutableStateFlow(lido(registro)?.let { termos?.registroValido(it) } == true)
    val aceito = estadoAceite.asStateFlow()
    private val estadoSobre = MutableStateFlow(runCatching {
        JSONObject(lido(preferencia).orEmpty()).opt("ocultar") == true
    }.getOrDefault(false))
    val ocultarSobre = estadoSobre.asStateFlow()

    private val links = runCatching { JSONObject(lerAsset("documentos/links-oficiais.json")) }.getOrNull()
    val desenvolvedor = link("desenvolvedor", Regex("https://github\\.com/[A-Za-z0-9-]+"))
    val repositorio = link("repositorio", Regex("https://github\\.com/[A-Za-z0-9-]+/[A-Za-z0-9_][A-Za-z0-9_.-]*"))
    val apoio = link("apoio", Regex("https://github\\.com/sponsors/[A-Za-z0-9-]+"))

    private fun link(chave: String, formato: Regex): String? =
        (links?.opt(chave) as? String)?.takeIf(formato::matches)

    fun lerAsset(caminho: String): String = assets.open(caminho).bufferedReader().use { it.readText() }

    private fun lido(arquivo: File): String? = runCatching { arquivo.readText() }.getOrNull()

    @Synchronized
    @Throws(IOException::class)
    fun aceitar(documento: DocumentoTermos) {
        check(documento == termos) { "Os termos mudaram. Reabra o aplicativo." }
        if (estadoAceite.value) return
        val dados = JSONObject()
            .put("versao", documento.versao)
            .put("sha256", documento.sha256)
            .put("aceito_em", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
        gravarAtomicamente(registro, dados.toString().toByteArray())
        estadoAceite.value = true
    }

    @Synchronized
    @Throws(IOException::class)
    fun salvarSobre(ocultar: Boolean) {
        gravarAtomicamente(preferencia, JSONObject().put("ocultar", ocultar).toString().toByteArray())
        estadoSobre.value = ocultar
    }
}
