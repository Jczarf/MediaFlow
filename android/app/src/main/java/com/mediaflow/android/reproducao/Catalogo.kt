package com.mediaflow.android.reproducao

import androidx.media3.common.MediaMetadata
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Gosto
import com.mediaflow.android.biblioteca.ListaFavoritas
import com.mediaflow.android.biblioteca.ListaMaisTocadas
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.artistas
import com.mediaflow.android.biblioteca.corresponde
import com.mediaflow.android.biblioteca.favoritas
import com.mediaflow.android.biblioteca.maisTocadas
import com.mediaflow.android.biblioteca.palavras

/** Uma lista ou um conjunto de listas que o carro mostra. [capa]: a mídia que a representa. */
internal data class PastaDeMusica(val id: String, val nome: String, val quantas: Int, val tipo: Int, val capa: Midia? = null, val emGrade: Boolean = false)

/**
 * A biblioteca de músicas como o Android Auto e outros aparelhos navegam nela:
 * as mesmas listas do app, só com os áudios que abrem agora. O carro mostra no
 * máximo quatro abas, e só pastas entre elas.
 */
internal class Catalogo(midias: List<Midia>, gostos: Map<String, Gosto>, private val organizacao: OrganizacaoBiblioteca) {
    val musicas = midias.filter { it.audio && it.estado == Estado.Disponivel }.sortedByDescending { it.concluido }
    private val proprias = listOf(favoritas(musicas, gostos), maisTocadas(musicas, gostos)).filter { it.midias.isNotEmpty() }
    private val porArtista by lazy { artistas(musicas) }
    private val porColecao by lazy {
        val membros = musicas.filter { organizacao.grupo(it).isNotBlank() }.groupBy(organizacao::grupo)
        organizacao.grupos(musicas).mapNotNull { c -> membros[c.id]?.let { c to it } }
    }

    val raiz = PastaDeMusica(Raiz, "MediaFlow", 0, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** As pastas dentro de [id]; nulo quando [id] não tem pastas. */
    fun pastas(id: String): List<PastaDeMusica>? = when (id) {
        Raiz -> listOfNotNull(
            PastaDeMusica(Musicas, "Músicas", musicas.size, MediaMetadata.MEDIA_TYPE_PLAYLIST, musicas.firstOrNull()),
            PastaDeMusica(Listas, "Para você", proprias.size, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, proprias.firstOrNull()?.midias?.first()).takeIf { proprias.isNotEmpty() },
            PastaDeMusica(Artistas, "Artistas", porArtista.size, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, porArtista.firstOrNull()?.midias?.first(), emGrade = true).takeIf { porArtista.isNotEmpty() },
            PastaDeMusica(Colecoes, "Coleções", porColecao.size, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, porColecao.firstOrNull()?.second?.first(), emGrade = true).takeIf { porColecao.isNotEmpty() },
        )
        Listas -> proprias.map { PastaDeMusica(it.id, it.nome, it.midias.size, MediaMetadata.MEDIA_TYPE_PLAYLIST, it.midias.first()) }
        Artistas -> porArtista.map { PastaDeMusica(it.id, it.nome, it.midias.size, MediaMetadata.MEDIA_TYPE_ARTIST, it.midias.first()) }
        Colecoes -> porColecao.map { (c, itens) -> PastaDeMusica(PrefixoColecao + c.id, c.nome, itens.size, MediaMetadata.MEDIA_TYPE_PLAYLIST, itens.first()) }
        else -> null
    }

    /** As músicas de uma lista; nulo quando ela não existe mais. */
    fun musicas(id: String): List<Midia>? = when {
        id == Musicas -> musicas
        id == ListaFavoritas || id == ListaMaisTocadas -> proprias.firstOrNull { it.id == id }?.midias
        id.startsWith(PrefixoColecao) -> porColecao.firstOrNull { (c, _) -> PrefixoColecao + c.id == id }?.second
        else -> porArtista.firstOrNull { it.id == id }?.midias
    }

    fun pasta(id: String): PastaDeMusica? = if (id == Raiz) raiz else listOf(Raiz, Listas, Artistas, Colecoes).firstNotNullOfOrNull { dentro -> pastas(dentro)?.firstOrNull { it.id == id } }

    fun buscar(texto: String): List<Midia> = palavras(texto).let { termo -> if (termo.isEmpty()) emptyList() else musicas.filter { corresponde("${it.titulo} ${it.autor}", termo) } }

    /** "Toque Fulano": um artista, uma lista ou coleção com esse nome e, por fim, as músicas que o citam. Sem nome, tudo. */
    fun porVoz(texto: String): List<Midia> {
        val termo = palavras(texto)
        if (termo.isEmpty()) return musicas
        return porArtista.firstOrNull { corresponde(it.nome, termo) }?.midias
            ?: proprias.firstOrNull { corresponde(it.nome, termo) }?.midias
            ?: porColecao.firstOrNull { (c, _) -> corresponde(c.nome, termo) }?.second
            ?: buscar(texto)
    }

    companion object {
        const val Raiz = "raiz"
        const val Musicas = "musicas"
        const val Listas = "listas"
        const val Artistas = "artistas"
        const val Colecoes = "colecoes"
        private const val PrefixoColecao = "colecao:"

        /** Uma música dentro de uma lista: tocá-la põe a lista inteira na fila. O nome de um artista pode ter barra; o id de uma mídia, não. */
        fun idNaLista(lista: String, midia: String) = "$lista/$midia"
        fun idDaMidia(pedido: String) = pedido.substringAfterLast('/')
        fun lista(pedido: String): String? = if ('/' in pedido) pedido.substringBeforeLast('/') else null
    }
}
