package com.mediaflow.android.biblioteca

import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.clienteConsulta
import com.mediaflow.android.motor.identificarOrigem
import java.io.IOException
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

/** A busca de artistas em andamento. */
internal data class BuscaDeAutores(val feitas: Int, val total: Int)

/** Como ela terminou: quantas mídias ganharam nome e, se parou antes, por quê. */
internal data class FimDaBusca(val completadas: Int, val motivo: String? = null)

private val PerfilNoEndereco = Regex("""https://(?:www\.|m\.)?(?:tiktok\.com/@|x\.com/|twitter\.com/)([A-Za-z0-9_.]{1,64})/(?:video|photo|status)/.*""")

/** Até a 1.3.0 o app não guardava quem publicou. No TikTok e no X, o endereço já diz. */
internal fun autorPeloEndereco(midia: Midia): String? = sequenceOf(midia.origemResolvida, midia.origem)
    .firstNotNullOfOrNull { PerfilNoEndereco.matchEntire(it)?.groupValues?.get(1) }?.takeUnless { it == "i" }

/** O vídeo do YouTube a consultar; nulo para as outras origens. */
internal fun videoDoYouTube(midia: Midia): String? = if (midia.plataforma != Origem.YouTube.id) null
    else runCatching { identificarOrigem(midia.origem)?.idExterno }.getOrNull()?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }

/** Dá para descobrir de quem é: pelo endereço, pela plataforma ou pela etiqueta do arquivo importado. */
internal fun podeTerAutor(midia: Midia): Boolean = midia.estado == Estado.Disponivel && midia.autor.isBlank() &&
    (autorPeloEndereco(midia) != null || videoDoYouTube(midia) != null || (midia.audio && midia.vinculoRecuperado))

/** O canal, sem o complemento dos canais automáticos de música, como nos downloads novos. */
internal fun autorDaResposta(texto: String): String? = try {
    JSONObject(texto).optString("author_name").replace(Regex("""\s+-\s+(?:Topic|Tema)$"""), "").let { textoDeEtiqueta(it, MaximoDoAutor) }.ifEmpty { null }
} catch (_: JSONException) { null }

/** O YouTube pediu calma: insistir só pioraria. */
internal class PlataformaPediuPausa : ErroMidia("O YouTube limitou as consultas por agora. Tente de novo mais tarde; o que já foi completado fica.")

/**
 * Consulta pública de um vídeo (oEmbed): título e canal, sem extrair nem baixar
 * nada. Nulo quando o vídeo não está mais público.
 */
@Throws(IOException::class)
internal fun consultarAutor(video: String, cliente: Call.Factory = clienteConsulta): String? {
    val endereco = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
        .addQueryParameter("format", "json").addQueryParameter("url", "https://www.youtube.com/watch?v=$video").build()
    return cliente.newCall(Request.Builder().url(endereco).build()).execute().use { resposta ->
        when {
            resposta.code == 429 -> throw PlataformaPediuPausa()
            resposta.code in 500..599 -> throw IOException("HTTP ${resposta.code}")
            !resposta.isSuccessful -> null
            else -> resposta.peekBody(64 * 1024).string().let(::autorDaResposta)
        }
    }
}
