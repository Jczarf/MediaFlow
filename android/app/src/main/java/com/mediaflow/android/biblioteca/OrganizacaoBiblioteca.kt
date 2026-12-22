package com.mediaflow.android.biblioteca

import com.mediaflow.android.motor.Origem
import java.text.Normalizer
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import com.mediaflow.android.motor.ErroMidia

internal data class ColecaoBiblioteca(val id: String, val nome: String, val automatica: Boolean)

/** Sobreposição organizacional. O lote de download permanece em Midia.grupo. */
internal data class OrganizacaoBiblioteca(
    val colecoes: Map<String, ColecaoBiblioteca> = emptyMap(),
    val vinculos: Map<String, String> = emptyMap(),
) {
    fun grupo(midia: Midia): String = vinculos[midia.id] ?: midia.grupo

    fun colecao(midia: Midia): ColecaoBiblioteca? = grupo(midia).takeIf { it.isNotBlank() }?.let { id ->
        colecoes[id] ?: ColecaoBiblioteca(id, midia.grupoTitulo.ifBlank { "Playlist" }, true)
    }

    fun grupos(midias: List<Midia>): List<ColecaoBiblioteca> =
        midias.asSequence().filter { it.estado == Estado.Disponivel }.mapNotNull(::colecao).distinctBy { it.id }.toList()

    fun membros(midias: List<Midia>, id: String): List<Midia> =
        midias.filter { it.estado == Estado.Disponivel && grupo(it) == id }

    fun limpar(midias: List<Midia>): OrganizacaoBiblioteca {
        val ids = midias.mapTo(HashSet()) { it.id }
        val grupos = midias.mapTo(HashSet(), ::grupo)
        return copy(colecoes = colecoes.filterKeys { it in grupos }, vinculos = vinculos.filterKeys { it in ids })
    }

    private fun exigirMidias(midias: List<Midia>, ids: Collection<String>): Set<String> {
        val pedidos = ids.toSet()
        val existentes = midias.filter { it.estado == Estado.Disponivel }.mapTo(HashSet()) { it.id }
        if (pedidos.isEmpty() || !existentes.containsAll(pedidos)) throw ErroMidia("Selecione arquivos disponíveis na biblioteca.")
        return pedidos
    }

    fun criar(midias: List<Midia>, ids: Collection<String>, nome: String): OrganizacaoBiblioteca {
        val pedidos = exigirMidias(midias, ids)
        val c = ColecaoBiblioteca(UUID.randomUUID().toString(), nomeColecao(nome), false)
        return copy(colecoes = colecoes + (c.id to c), vinculos = vinculos + pedidos.associateWith { c.id }).limpar(midias)
    }

    fun mover(midias: List<Midia>, ids: Collection<String>, destino: String): OrganizacaoBiblioteca {
        val pedidos = exigirMidias(midias, ids)
        val c = if (destino.isBlank()) null else grupos(midias).firstOrNull { it.id == destino }
            ?: throw ErroMidia("A coleção não está mais disponível.")
        return copy(
            colecoes = if (c == null) colecoes else colecoes + (c.id to c),
            vinculos = vinculos + pedidos.associateWith { destino },
        ).limpar(midias)
    }

    fun renomear(midias: List<Midia>, id: String, nome: String): OrganizacaoBiblioteca {
        val c = grupos(midias).firstOrNull { it.id == id } ?: throw ErroMidia("Coleção indisponível.")
        return copy(colecoes = colecoes + (id to c.copy(nome = nomeColecao(nome))))
    }

    fun desagrupar(midias: List<Midia>, id: String): OrganizacaoBiblioteca {
        if (grupos(midias).none { it.id == id }) throw ErroMidia("Coleção indisponível.")
        val ids = midias.filter { grupo(it) == id }.map { it.id }
        return copy(colecoes = colecoes - id, vinculos = vinculos + ids.associateWith { "" }).limpar(midias)
    }

    fun codificar(): JSONObject = JSONObject()
        .put("colecoes", JSONArray(colecoes.values.map { JSONObject().put("id", it.id).put("nome", it.nome).put("automatica", it.automatica) }))
        .put("vinculos", JSONObject(vinculos))
}

internal enum class ModoImportacao(val rotulo: String) {
    Avulsas("Mídias avulsas"), Pastas("Uma coleção por subpasta"),
    Existente("Coleção existente"), Nova("Nova coleção"),
}

internal data class OrganizacaoImportacao(
    val modo: ModoImportacao = ModoImportacao.Avulsas,
    val destino: String = "", val nome: String = "",
)

/** Organiza somente novos vínculos; os registros e agrupamentos existentes não são alterados. */
internal fun organizarImportadas(
    organizacao: OrganizacaoBiblioteca, midias: List<Midia>,
    novas: List<CandidatoRecuperacao>, pastas: Map<com.mediaflow.android.armazenamento.Local, List<String>>,
    pedido: OrganizacaoImportacao,
): OrganizacaoBiblioteca {
    if (novas.isEmpty()) return organizacao
    val ids = novas.map { it.midia.id }
    return when (pedido.modo) {
        ModoImportacao.Avulsas -> organizacao
        ModoImportacao.Existente -> organizacao.mover(midias, ids, pedido.destino.also { require(it.isNotBlank()) })
        ModoImportacao.Nova -> organizacao.criar(midias, ids, pedido.nome)
        ModoImportacao.Pastas -> {
            val porPasta = novas.groupBy { pastas[it.local].orEmpty() }
            porPasta.entries.fold(organizacao) { org, (caminho, itens) ->
                if (caminho.isEmpty()) org else {
                    val nome = caminho.joinToString(" › ").filterNot(Char::isISOControl).trim().take(120).ifBlank { "Pasta importada" }
                    org.criar(midias, itens.map { it.midia.id }, nome)
                }
            }
        }
    }
}

internal fun nomeColecao(nome: String): String = nome.trim().takeIf { it.isNotEmpty() && it.length <= 120 && it.none(Char::isISOControl) }
    ?: throw ErroMidia("Informe um nome de 1 a 120 caracteres.")

internal fun decodificarOrganizacao(json: JSONObject?): OrganizacaoBiblioteca {
    if (json == null) return OrganizacaoBiblioteca()
    val cs = json.getJSONArray("colecoes")
    val colecoes = (0 until cs.length()).map { i ->
        val c = cs.getJSONObject(i)
        val id = UUID.fromString(c.getString("id")).toString()
        val automatica = c.getBoolean("automatica")
        val nome = c.getString("nome")
        require(nome.isNotBlank() && nome.length <= (if (automatica) 240 else 120))
        ColecaoBiblioteca(id, nome, automatica)
    }
    require(colecoes.map { it.id }.distinct().size == colecoes.size)
    val vs = json.getJSONObject("vinculos")
    val vinculos = vs.keys().asSequence().associate { id ->
        val destino = vs.getString(id)
        UUID.fromString(id).toString() to destino.also { if (it.isNotBlank()) require(colecoes.any { c -> c.id == it }) }
    }
    return OrganizacaoBiblioteca(colecoes.associateBy { it.id }, vinculos)
}

/** Fila global ou contextual: cada arquivo acessível uma única vez. */
internal fun audiosReproduziveis(midias: List<Midia>, indisponiveis: Map<String, String>) =
    midias.filter { it.estado == Estado.Disponivel && it.audio && it.id !in indisponiveis }.distinctBy { it.id }

/** Ações de reprodução respeitam o contexto filtrado e nunca incluem vídeos ou mídias inacessíveis. */
internal fun rotuloReproducao(itens: List<Midia>, faixas: List<Midia>, filtrando: Boolean): String? = when {
    faixas.isEmpty() -> null
    filtrando -> "Reproduzir resultados (áudio)"
    itens.any { !it.audio } || faixas.size < itens.size -> "Reproduzir áudios disponíveis"
    else -> "Reproduzir tudo"
}

/** Origem "local": vínculo recuperado sem plataforma conhecida; vazio aceita todas. */
internal fun correspondeOrigem(midia: Midia, origem: String): Boolean =
    when (origem) {
        "" -> true
        OrigemLocal -> midia.vinculoRecuperado && midia.origemConhecida == null
        OrigemDireta -> !midia.vinculoRecuperado && midia.origemConhecida == null
        else -> midia.plataforma == origem
    }

/** O que não veio de uma plataforma: trazido do aparelho ou baixado pelo endereço do próprio arquivo. */
internal const val OrigemLocal = "local"
internal const val OrigemDireta = "direto"
/** As opções do filtro, na ordem em que aparecem. */
internal val OrigensDoFiltro = Origem.entries.map { it.id } + OrigemDireta + OrigemLocal

internal fun nomeDaOrigem(id: String) = when (id) {
    "" -> "Todas as origens"
    OrigemLocal -> "Arquivos locais"
    OrigemDireta -> "Link direto"
    else -> Origem.porId(id)?.nome.orEmpty()
}

/** Quantas mídias há de cada origem do filtro; as que não têm nenhuma ficam de fora. */
internal fun contarOrigens(midias: List<Midia>): Map<String, Int> =
    OrigensDoFiltro.associateWith { id -> midias.count { correspondeOrigem(it, id) } }.filterValues { it > 0 }

internal data class BuscaBiblioteca(
    /** Somente pelo próprio título: base das linhas, da contagem e da reprodução global. */
    val midias: List<Midia>,
    /** Cartões apresentados, na ordem do primeiro membro na lista ordenada. */
    val grupos: List<ColecaoBiblioteca>,
    /** Com busca: membros que cada cartão resume e reproduz. Sem busca: os filtrados de cada grupo. */
    val membrosPorGrupo: Map<String, List<Midia>>,
    /** Sem busca, os agrupados ficam só nos cartões; com busca, as linhas seguem o título. */
    val ocultarAgrupados: Boolean,
)

private val Acentos = Regex("\\p{M}+")

/** O texto como as pessoas o digitam e procuram: sem acento e sem diferença de maiúsculas. Serve à busca e à ordem por nome. */
internal fun semAcento(texto: String): String =
    (if (texto.all { it.code < 128 }) texto else Normalizer.normalize(texto, Normalizer.Form.NFD).replace(Acentos, "")).lowercase()

internal fun palavras(busca: String): List<String> = semAcento(busca).split(' ').filter { it.isNotEmpty() }

/** Todas as palavras da busca aparecem no nome, em qualquer ordem. */
internal fun corresponde(nome: String, palavras: List<String>): Boolean = semAcento(nome).let { n -> palavras.all { it in n } }

/** Onde cada palavra da busca está no nome como ele foi escrito, com os acentos. */
internal fun trechosDaBusca(nome: String, palavras: List<String>): List<IntRange> {
    if (palavras.isEmpty()) return emptyList()
    // Tirar o acento pode mudar a quantidade de letras: cada uma lembra de onde veio.
    val lugares = ArrayList<Int>(nome.length)
    val simples = buildString { nome.forEachIndexed { i, letra -> semAcento(letra.toString()).forEach { append(it); lugares += i } } }
    return palavras.mapNotNull { palavra -> simples.indexOf(palavra).takeIf { it >= 0 }?.let { lugares[it]..lugares[it + palavra.length - 1] } }
}

/**
 * [ordenados]: contexto já ordenado. Tipo ([audio] nulo = todos) e origem valem para linhas e cartões.
 * Com busca, um cartão aparece pelo nome (resumindo os membros filtrados) ou por membros cujo título
 * corresponde (resumindo só esses); o nome do agrupamento nunca traz mídias para as linhas.
 */
internal fun buscarBiblioteca(
    ordenados: List<Midia>, organizacao: OrganizacaoBiblioteca, busca: String,
    audio: Boolean?, origem: String, dentroDeGrupo: Boolean,
): BuscaBiblioteca {
    val termo = palavras(busca)
    val filtrados = ordenados.filter { (audio == null || it.audio == audio) && correspondeOrigem(it, origem) }
    val midias = if (termo.isEmpty()) filtrados else filtrados.filter { corresponde("${it.titulo} ${it.autor}", termo) }
    if (dentroDeGrupo) return BuscaBiblioteca(midias, emptyList(), emptyMap(), false)
    val porGrupo = filtrados.filter { organizacao.grupo(it).isNotBlank() }.groupBy(organizacao::grupo)
    if (termo.isEmpty()) {
        val grupos = filtrados.mapNotNull(organizacao::colecao).distinctBy { it.id }
        return BuscaBiblioteca(midias, grupos, porGrupo, grupos.isNotEmpty())
    }
    val cartoes = porGrupo.values.mapNotNull { membros ->
        val c = organizacao.colecao(membros.first()) ?: return@mapNotNull null
        val resumo = if (corresponde(c.nome, termo)) membros
            else membros.filter { corresponde("${it.titulo} ${it.autor}", termo) }
        if (resumo.isEmpty()) null else c to resumo
    }
    return BuscaBiblioteca(midias, cartoes.map { it.first }, cartoes.associate { (c, m) -> c.id to m }, false)
}

/** Com busca e cartões, mídias e coleções são contadas à parte: um cartão sozinho não vira "0 resultados". */
internal fun contagemResultados(midias: Int, colecoes: Int, buscando: Boolean): String {
    if (!buscando || colecoes == 0) return if (midias == 1) "1 resultado" else "$midias resultados"
    val m = when (midias) { 0 -> "Nenhuma mídia"; 1 -> "1 mídia"; else -> "$midias mídias" }
    return "$m · ${if (colecoes == 1) "1 coleção" else "$colecoes coleções"}"
}

internal const val ItensNaPrevia = 4

internal data class SecoesBiblioteca(val videos: List<Midia>, val audios: List<Midia>)

/** Itens já filtrados no contexto atual; cartões fechados não entram nas seções avulsas. */
internal fun secoesBiblioteca(itens: List<Midia>, organizacao: OrganizacaoBiblioteca, ocultarAgrupados: Boolean): SecoesBiblioteca {
    val elegiveis = if (ocultarAgrupados) itens.filter { organizacao.grupo(it).isBlank() } else itens
    val (videos, audios) = elegiveis.partition { !it.audio }
    return SecoesBiblioteca(videos, audios)
}

internal fun itensDaSecao(itens: List<Midia>, previa: Boolean, aberta: Boolean): List<Midia> =
    if (previa && !aberta && itens.size > ItensNaPrevia + 1) itens.take(ItensNaPrevia) else itens

/** Alterna somente a seção pedida, inclusive os itens recolhidos. */
internal fun alternarSelecaoSecao(selecionados: List<String>, secao: List<Midia>): List<String> {
    val ids = secao.mapTo(linkedSetOf()) { it.id }
    val marcados = selecionados.toSet()
    return if (marcados.containsAll(ids)) (marcados - ids).toList() else (marcados + ids).toList()
}
