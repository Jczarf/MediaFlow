package com.mediaflow.android.motor

import java.net.URI
import java.net.URLDecoder

/**
 * As cinco origens aceitas e o reconhecimento dos endereços.
 *
 * Mesmas regras de desktop/src/mediaflow/services/motor/origens.py, implementadas aqui
 * sem compartilhar código: hosts aceitos, formas de endereço e versão
 * canônica. Extratores do yt-dlp e domínios de mídia ficam no adaptador
 * Python (motor_android.py), que é quem fala com o yt-dlp.
 */
internal enum class Origem(
    val nome: String,
    val instrucao: String,
    val exemplo: String,
    val hosts: Set<String>,
    val playlists: Boolean = false,
) {
    YouTube(
        "YouTube", "Cole o link de um vídeo, Short ou playlist.", "https://www.youtube.com/watch?v=…",
        setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be"), playlists = true,
    ),
    Instagram(
        "Instagram", "Cole o link de um Reel ou publicação em vídeo.", "https://www.instagram.com/reel/…",
        setOf("instagram.com", "www.instagram.com"),
    ),
    TikTok(
        "TikTok", "Cole o link de um vídeo do TikTok.", "https://www.tiktok.com/@perfil/video/…",
        setOf("tiktok.com", "www.tiktok.com", "m.tiktok.com", "vm.tiktok.com", "vt.tiktok.com"),
    ),
    Facebook(
        "Facebook", "Cole o link de um vídeo ou Reel.", "https://www.facebook.com/reel/…",
        setOf("facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com", "fb.watch"),
    ),
    X(
        "X", "Cole o link de uma publicação com vídeo.", "https://x.com/perfil/status/…",
        setOf("x.com", "www.x.com", "mobile.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com"),
    );

    /** Identificador usado pelo adaptador Python e gravado nos registros. */
    val id: String get() = if (this == X) "twitter" else name.lowercase()

    companion object {
        fun porId(id: String?): Origem? = entries.firstOrNull { it.id == id }
        fun doHost(host: String): Origem? = entries.firstOrNull { host in it.hosts }
    }
}

internal enum class TipoEndereco { Video, Playlist, VideoEmPlaylist }

internal data class Endereco(
    val origem: Origem,
    val tipo: TipoEndereco,
    val url: String,
    val idExterno: String?,
    val urlPlaylist: String? = null,
)

/** O link é de outra origem suportada; a interface oferece trocar a seleção. */
internal class OrigemDivergente(val origem: Origem) :
    ErroMidia("Este link pertence ao ${origem.nome}.")

private val IdYouTube = Regex("[A-Za-z0-9_-]{11}")
private val ListaYouTube = Regex("[A-Za-z0-9_-]{12,64}")
// Playlists criadas por pessoas (PL) e álbuns (OLAK5uy_); mixes, "Gostei",
// "Assistir mais tarde" e envios de canal ficam de fora (ver naoSuportado).
private val PrefixosLista = listOf("PL", "OLAK5uy_")
private val IdInstagram = Regex("[A-Za-z0-9_-]{5,64}")
private val IdNumerico = Regex("[0-9]{5,25}")
private val CodigoCurto = Regex("[A-Za-z0-9]{5,20}")
private val Usuario = Regex("[A-Za-z0-9_.-]{1,64}")

private val SemSuporte = mapOf(
    "t.co" to "Links t.co podem levar a qualquer site. Abra a publicação e copie o endereço x.com/…/status/….",
)

private val MensagemForma = mapOf(
    Origem.YouTube to "Informe o link de um vídeo, Short ou playlist do YouTube.",
    Origem.Instagram to "Informe o link de um Reel ou de uma publicação (instagram.com/reel/… ou /p/…).",
    Origem.TikTok to "Informe o link de um vídeo do TikTok (tiktok.com/@perfil/video/… ou vm.tiktok.com/…).",
    Origem.Facebook to "Informe o link de um vídeo ou Reel do Facebook, inclusive um link de compartilhamento /share/r/…, /share/v/… ou fb.watch/….",
    Origem.X to "Informe o link de uma publicação do X (x.com/perfil/status/…).",
)

/** Host do endereço HTTPS, ou erro para credenciais, portas e esquemas inválidos. */
private fun validarHttps(valor: String): URI {
    val uri = runCatching { URI(valor.trim()) }.getOrNull()
    if (uri?.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null || uri.port !in listOf(-1, 443)) {
        throw ErroMidia("Informe um endereço HTTPS válido.")
    }
    return uri
}

private fun parametros(uri: URI): Map<String, List<String>> =
    uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.groupBy(
        { URLDecoder.decode(it.substringBefore('='), "UTF-8") },
        { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") },
    )

/**
 * Reconhece um endereço de uma das cinco origens. Devolve `null` para hosts
 * fora delas (links HTTPS diretos, tratados à parte). Com [esperada], um
 * endereço de outra origem levanta [OrigemDivergente].
 */
internal fun identificarOrigem(valor: String, esperada: Origem? = null): Endereco? {
    val uri = validarHttps(valor)
    val host = uri.host.lowercase().trimEnd('.')
    SemSuporte[host]?.let { throw ErroMidia(it) }
    val origem = Origem.doHost(host) ?: return null
    if (esperada != null && origem != esperada) throw OrigemDivergente(origem)
    val caminho = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
    val q = parametros(uri)
    fun unico(chave: String) = q[chave]?.singleOrNull()
    val endereco = when (origem) {
        Origem.YouTube -> youtube(host, caminho, unico("v"), unico("list"))
        Origem.Instagram -> instagram(host, caminho)
        Origem.TikTok -> tiktok(host, caminho)
        Origem.Facebook -> facebook(host, caminho, unico("v"))
        Origem.X -> twitter(caminho)
    }
    // Conteúdo legítimo fora do escopo (Mix, canal, perfil) recebe uma
    // explicação própria; o resto é endereço que o MediaFlow não reconhece.
    return endereco ?: throw ErroMidia(naoSuportado(origem, caminho, unico("list")) ?: MensagemForma.getValue(origem))
}

internal const val MensagemMix =
    "Este link corresponde a um Mix automático do YouTube. Esse tipo de coleção ainda não é " +
        "suportado pelo MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual."
internal const val MensagemListaPessoal =
    "Este link corresponde a uma lista pessoal do YouTube, como \"Gostei\" ou \"Assistir mais " +
        "tarde\", que só abre com login. Esse tipo de coleção não é suportado pelo MediaFlow. " +
        "Utilize uma playlist pública ou o link de um vídeo individual."
internal const val MensagemCanal =
    "Este link corresponde a um canal do YouTube. Baixar canais inteiros não é suportado pelo " +
        "MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual."

private val OrientacaoPerfil = mapOf(
    Origem.Instagram to "Utilize o link de um Reel ou de uma publicação em vídeo.",
    Origem.TikTok to "Utilize o link de um vídeo individual.",
    Origem.X to "Utilize o link de uma publicação com vídeo.",
)

// Primeiros segmentos que não são nomes de perfil.
private val Reservados = mapOf(
    Origem.Instagram to setOf("explore", "accounts", "direct", "about", "legal", "developer", "stories", "reel", "reels", "p", "tv"),
    Origem.X to setOf("i", "home", "explore", "search", "settings", "notifications", "messages", "login", "signup", "tos", "privacy"),
)

internal fun mensagemPerfil(origem: Origem) =
    "Este link corresponde a um perfil do ${origem.nome}. Baixar perfis inteiros não é suportado " +
        "pelo MediaFlow. ${OrientacaoPerfil.getValue(origem)}"

/** Mensagem para um conteúdo legítimo que o MediaFlow não baixa, ou `null`. Igual ao computador. */
private fun naoSuportado(origem: Origem, caminho: List<String>, list: String?): String? = when (origem) {
    Origem.YouTube -> when {
        caminho == listOf("playlist") && list in setOf("LL", "WL", "LM") -> MensagemListaPessoal
        caminho == listOf("playlist") && list != null && ListaYouTube.matches(list) && list.startsWith("RD") -> MensagemMix
        caminho == listOf("playlist") && list != null && ListaYouTube.matches(list) && list.startsWith("UU") -> MensagemCanal
        caminho.isNotEmpty() && (caminho[0].startsWith("@") || caminho[0] in setOf("channel", "c", "user")) -> MensagemCanal
        else -> null
    }
    Origem.TikTok -> if (caminho.size == 1 && caminho[0].startsWith("@")) mensagemPerfil(origem) else null
    Origem.Instagram, Origem.X ->
        if (caminho.size == 1 && caminho[0].lowercase() !in Reservados.getValue(origem)) mensagemPerfil(origem) else null
    Origem.Facebook -> null
}

private fun youtube(host: String, caminho: List<String>, v: String?, list: String?): Endereco? {
    val lista = list?.takeIf { ListaYouTube.matches(it) && PrefixosLista.any(it::startsWith) }
    val video = when {
        host == "youtu.be" -> caminho.singleOrNull()
        caminho == listOf("watch") -> v
        caminho.size == 2 && caminho[0] == "shorts" -> caminho[1]
        caminho == listOf("playlist") -> {
            val url = "https://www.youtube.com/playlist?list=${lista ?: return null}"
            return Endereco(Origem.YouTube, TipoEndereco.Playlist, url, null, url)
        }
        else -> return null
    }
    if (video == null || !IdYouTube.matches(video)) return null
    val url = "https://www.youtube.com/watch?v=$video"
    return if (lista == null) Endereco(Origem.YouTube, TipoEndereco.Video, url, video)
    else Endereco(Origem.YouTube, TipoEndereco.VideoEmPlaylist, url, video, "https://www.youtube.com/playlist?list=$lista")
}

private fun instagram(host: String, caminho: List<String>): Endereco? {
    if (caminho.firstOrNull() == "share") {
        val codigo = when {
            caminho.size == 2 -> caminho[1]
            caminho.size == 3 && caminho[1] in setOf("reel", "p") -> caminho[2]
            else -> return null
        }
        if (!IdInstagram.matches(codigo)) return null
        return Endereco(Origem.Instagram, TipoEndereco.Video,
            "https://$host/${caminho.joinToString("/")}/", null)
    }
    val partes = if (caminho.size == 3 && Usuario.matches(caminho[0])) caminho.drop(1) else caminho
    if (partes.size != 2 || partes[0] !in setOf("reel", "reels", "p", "tv") || !IdInstagram.matches(partes[1])) return null
    val tipo = if (partes[0] == "reels") "reel" else partes[0]
    return Endereco(Origem.Instagram, TipoEndereco.Video, "https://www.instagram.com/$tipo/${partes[1]}/", partes[1])
}

private fun tiktok(host: String, caminho: List<String>): Endereco? {
    if (host == "vm.tiktok.com" || host == "vt.tiktok.com") {
        // Link curto oficial: o adaptador confere o destino depois do redirecionamento.
        val codigo = caminho.singleOrNull()?.takeIf { CodigoCurto.matches(it) } ?: return null
        return Endereco(Origem.TikTok, TipoEndereco.Video, "https://$host/$codigo/", null)
    }
    if (caminho.size == 2 && caminho[0] == "t" && CodigoCurto.matches(caminho[1])) {
        return Endereco(Origem.TikTok, TipoEndereco.Video, "https://www.tiktok.com/t/${caminho[1]}/", null)
    }
    if (caminho.size == 3 && caminho[0].startsWith("@") && Usuario.matches(caminho[0].drop(1)) &&
        caminho[1] == "video" && IdNumerico.matches(caminho[2])) {
        return Endereco(Origem.TikTok, TipoEndereco.Video, "https://www.tiktok.com/${caminho[0]}/video/${caminho[2]}", caminho[2])
    }
    return null
}

private val CodigoFacebook = Regex("[A-Za-z0-9_-]{3,64}")

/** Reconhecimento apenas do host HTTPS; não inicia rede nem valida o conteúdo. */
internal fun origemDoLink(valor: String): Origem? =
    runCatching { Origem.doHost(validarHttps(valor).host.lowercase().trimEnd('.')) }.getOrNull()

private fun facebook(host: String, caminho: List<String>, v: String?): Endereco? {
    val curto = when {
        host == "fb.watch" -> caminho.singleOrNull()?.takeIf { CodigoFacebook.matches(it) }
            ?.let { "https://fb.watch/$it/" }
        caminho.size == 3 && caminho[0] == "share" && caminho[1] in setOf("r", "v") &&
            CodigoFacebook.matches(caminho[2]) -> "https://$host/share/${caminho[1]}/${caminho[2]}/"
        else -> null
    }
    if (curto != null) return Endereco(Origem.Facebook, TipoEndereco.Video, curto, null)
    if (host == "fb.watch") return null
    if (caminho.size == 2 && caminho[0] == "reel" && IdNumerico.matches(caminho[1])) {
        return Endereco(Origem.Facebook, TipoEndereco.Video, "https://www.facebook.com/reel/${caminho[1]}", caminho[1])
    }
    val video = when {
        caminho == listOf("watch") || caminho == listOf("video.php") -> v
        caminho.size in 3..4 && caminho[1] == "videos" -> caminho.last()
        else -> null
    }
    if (video == null || !IdNumerico.matches(video)) return null
    return Endereco(Origem.Facebook, TipoEndereco.Video, "https://www.facebook.com/watch/?v=$video", video)
}

private fun twitter(caminho: List<String>): Endereco? {
    var partes = caminho
    if (partes.size == 5 && partes[1] == "status" && partes[3] in setOf("video", "photo")) partes = partes.take(3)
    if (partes.size == 4 && partes.take(3) == listOf("i", "web", "status")) partes = listOf("i", "status", partes[3])
    if (partes.size != 3 || partes[1] != "status" || !IdNumerico.matches(partes[2])) return null
    if (partes[0] != "i" && !Usuario.matches(partes[0])) return null
    return Endereco(Origem.X, TipoEndereco.Video, "https://x.com/i/status/${partes[2]}", partes[2])
}
