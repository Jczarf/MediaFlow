package com.mediaflow.android.biblioteca

import com.mediaflow.android.reproducao.Ponto
import java.io.File

/** O que a pessoa faz com cada mídia: marcou como favorita, quantas vezes ouviu ou viu, e quando. */
internal data class Gosto(val favorita: Boolean = false, val vezes: Int = 0, val ultima: Long = 0)

internal class Gostos(arquivo: File, private val agora: () -> Long = System::currentTimeMillis) {
    private val mapa = MapaEmArquivo(
        arquivo, { g -> Gosto(g.optInt(0) == 1, g.optInt(1).coerceAtLeast(0), g.optLong(2)) }, { listOf(if (it.favorita) 1 else 0, it.vezes, it.ultima) },
    )
    val todos = mapa.valores

    fun favoritar(ids: Collection<String>, sim: Boolean) = mapa.mudar { atuais ->
        val novos = atuais + ids.associateWith { (atuais[it] ?: Gosto()).copy(favorita = sim) }
        novos.filterValues { it.favorita || it.vezes > 0 }
    }

    fun favoritas(): Set<String> = todos.value.filterValues { it.favorita }.keys

    fun tocou(id: String) = mapa.mudar { atuais -> atuais + (id to (atuais[id] ?: Gosto()).let { it.copy(vezes = it.vezes + 1, ultima = agora()) }) }

    fun esquecer(ids: Collection<String>) = mapa.mudar { it - ids.toSet() }
}

/** Meio minuto ou metade da mídia, o que vier antes: abrir por engano não conta. */
internal fun contaComoOuvida(ms: Long, duracao: Long): Boolean = ms >= 30_000 || (duracao > 0 && ms >= duracao / 2)

/** Uma lista que a Biblioteca monta sozinha. Abre como uma coleção, mas não se edita. */
internal class ListaPropria(val id: String, val nome: String, val midias: List<Midia>) {
    val colecao = ColecaoBiblioteca(id, nome, automatica = true)
}

internal const val ListaFavoritas = "lista:favoritas"
internal const val ListaMaisTocadas = "lista:mais-tocadas"
private const val PrefixoArtista = "artista:"

internal fun ehListaPropria(id: String?) = id != null && (id.startsWith("lista:") || id.startsWith(PrefixoArtista))

/** Mais recentes primeiro, na ordem em que a Biblioteca as recebeu. */
internal fun favoritas(salvos: List<Midia>, gostos: Map<String, Gosto>) =
    ListaPropria(ListaFavoritas, "Favoritas", salvos.filter { gostos[it.id]?.favorita == true })

/** Uma vez só ainda não diz nada: entra quem voltou a tocar. */
internal fun maisTocadas(salvos: List<Midia>, gostos: Map<String, Gosto>) =
    ListaPropria(ListaMaisTocadas, "Mais tocadas", salvos.filter { (gostos[it.id]?.vezes ?: 0) >= 2 }
        .sortedWith(compareByDescending<Midia> { gostos[it.id]?.vezes }.thenByDescending { gostos[it.id]?.ultima }).take(50))

/** Quem tem mais de uma mídia. Maiúsculas e acentos não separam o mesmo artista; vale a grafia mais comum. */
internal fun artistas(salvos: List<Midia>): List<ListaPropria> =
    salvos.filter { it.autor.isNotBlank() }.groupBy { semAcento(it.autor.trim()) }.filterValues { it.size > 1 }
        .map { (chave, midias) -> ListaPropria(PrefixoArtista + chave, midias.groupingBy { it.autor.trim() }.eachCount().maxBy { it.value }.key, midias) }
        .sortedWith(compareByDescending<ListaPropria> { it.midias.size }.thenBy { semAcento(it.nome) })

/** O que ficou pela metade, do mais recente ao mais antigo. */
internal fun paraContinuar(salvos: List<Midia>, pontos: Map<String, Ponto>): List<Midia> =
    salvos.filter { it.id in pontos }.sortedByDescending { pontos.getValue(it.id).quando }.take(12)
