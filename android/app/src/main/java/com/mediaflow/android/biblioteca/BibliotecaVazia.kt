package com.mediaflow.android.biblioteca

import com.mediaflow.android.motor.Origem
import com.mediaflow.android.ui.Falta

/** Para onde ir quando a Biblioteca não tem o que mostrar. */
internal enum class Saida { TirarFiltros, LimparBusca, BuscarEmTudo, AdicionarArquivos, Importar, Baixar }

internal data class MotivoDoVazio(val falta: Falta, val titulo: String, val texto: String, val saidas: List<Pair<Saida, String>>)

private fun quantos(n: Int, um: String, varios: String) = if (n == 1) "1 $um" else "$n $varios"

/**
 * Por que a lista ficou vazia e o que ajuda dali. A resposta depende do que a
 * própria pessoa escolheu: filtro, origem, busca ou nada disso.
 */
internal fun explicarVazio(
    salvos: List<Midia>, contexto: List<Midia>, organizacao: OrganizacaoBiblioteca,
    busca: String, audio: Boolean?, origem: String, emColecao: Boolean, podeImportar: Boolean = true,
    /** Favoritas e artistas abrem como coleções, mas ninguém adiciona nada a elas por aqui. */
    editavel: Boolean = true,
): MotivoDoVazio {
    if (salvos.isEmpty()) return MotivoDoVazio(
        Falta.Midia, "A biblioteca está vazia", "O que você baixar ou importar aparece aqui, com capa, nome e artista.",
        listOfNotNull(Saida.Baixar to "Baixar por um link", (Saida.Importar to "Importar do aparelho").takeIf { podeImportar }),
    )
    val tipo = when (audio) { null -> null; true -> "áudio"; false -> "vídeo" }
    val deOnde = when (origem) { "" -> ""; OrigemLocal -> " importado do aparelho"; OrigemDireta -> " de link direto"; else -> Origem.porId(origem)?.let { " do ${it.nome}" }.orEmpty() }
    val falta = when (audio) { null -> Falta.Midia; true -> Falta.Musica; false -> Falta.Video }
    val filtrando = audio != null || origem.isNotEmpty()
    val lugar = if (!emColecao) "na biblioteca" else if (editavel) "nesta coleção" else "nesta lista"
    if (busca.isNotBlank()) {
        val termo = busca.trim().let { if (it.length > 32) it.take(30).trimEnd() + "…" else it }
        val semFiltros = if (!filtrando) 0 else buscarBiblioteca(contexto, organizacao, busca, null, "", emColecao).let { it.midias.size + it.grupos.size }
        val emTudo = if (!emColecao) 0 else buscarBiblioteca(salvos, organizacao, busca, null, "", false).let { it.midias.size + it.grupos.size }
        val oQue = "Nenhum ${tipo ?: "arquivo"}$deOnde"
        return when {
            semFiltros > 0 -> MotivoDoVazio(
                Falta.Resultado, "$oQue com “$termo”", "Fora deste filtro há ${quantos(semFiltros, "resultado", "resultados")} para essa busca.",
                listOf(Saida.TirarFiltros to if (semFiltros == 1) "Ver o resultado" else "Ver os $semFiltros resultados", Saida.LimparBusca to "Limpar a busca"),
            )
            emTudo > 0 -> MotivoDoVazio(
                Falta.Resultado, "Nada com “$termo” $lugar", "No resto da biblioteca há ${quantos(emTudo, "resultado", "resultados")} para essa busca.",
                listOf(Saida.BuscarEmTudo to "Ver na biblioteca toda", Saida.LimparBusca to "Limpar a busca"),
            )
            else -> MotivoDoVazio(
                Falta.Resultado, "Nada com “$termo” $lugar", "A busca olha o título, o artista e o nome das coleções. Confira a grafia ou use menos palavras.",
                listOf(Saida.LimparBusca to "Limpar a busca"),
            )
        }
    }
    val n = contexto.size
    fun serve(midia: Midia) = (audio == null || midia.audio == audio) && correspondeOrigem(midia, origem)
    val outroTipo = if (audio == true) quantos(n, "vídeo", "vídeos") else quantos(n, "áudio", "áudios")
    val soOutroTipo = audio != null && contexto.none { it.audio == audio }
    val texto = when {
        n == 0 -> "Ainda não há arquivos aqui."
        // O tipo inteiro falta: a origem escolhida não muda a resposta.
        soOutroTipo -> if (n == 1) "O único arquivo ${if (emColecao) "dela" else "daqui"} é um ${if (audio == true) "vídeo" else "áudio"}." else "Os $n arquivos ${if (emColecao) "dela" else "daqui"} são ${if (audio == true) "vídeos" else "áudios"}."
        else -> "Com os outros filtros há ${quantos(n, "arquivo", "arquivos")} $lugar."
    }
    val ver = when {
        soOutroTipo -> if (n == 1) "Ver o ${outroTipo.removePrefix("1 ")}" else "Ver os $outroTipo"
        n == 1 -> "Ver o arquivo"
        else -> "Ver os $n arquivos"
    }
    return MotivoDoVazio(
        falta, "Nenhum ${tipo ?: "arquivo"}$deOnde $lugar", texto,
        listOfNotNull(
            (Saida.TirarFiltros to ver).takeIf { filtrando && n > 0 },
            (Saida.AdicionarArquivos to "Adicionar arquivos à coleção").takeIf { emColecao && editavel && salvos.any { serve(it) && it !in contexto } },
            (Saida.Baixar to "Baixar por um link").takeIf { !emColecao },
        ),
    )
}
