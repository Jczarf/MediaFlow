package com.mediaflow.android.biblioteca

import java.util.UUID

internal data class ArquivoLocal(val nome: String, val tamanho: Long, val modificado: Long)

internal data class Reconciliacao(
    val midias: List<Midia>,
    /** Miniaturas sem nenhum registro correspondente. São derivadas e podem ser refeitas. */
    val miniaturasDescartaveis: List<String>,
    /** Arquivos desconhecidos mantidos no lugar porque não parecem mídia. */
    val ignorados: List<String>,
    val eventos: List<String>,
    /** Registros promovidos a disponíveis sem confirmação; precisam passar pela validação de mídia. */
    val recuperadas: Set<String> = emptySet(),
) {
    val alterada get() = eventos.isNotEmpty() || miniaturasDescartaveis.isNotEmpty()
}

internal const val TituloRecuperado = "Mídia recuperada"
internal const val ErroArquivoAusente = "O arquivo não foi encontrado no armazenamento do MediaFlow."

/**
 * Confronta os registros com os arquivos de `midia/` ao abrir o app.
 *
 * Nenhum arquivo de mídia é apagado aqui. A regra é conservadora:
 * - tarefas que estavam em andamento ficam interrompidas;
 * - um arquivo publicado cujo registro ainda não dizia "concluído" (o app foi
 *   encerrado entre a publicação e a gravação do registro) volta como disponível;
 * - um arquivo de mídia sem registro (registros perdidos ou corrompidos) entra
 *   na biblioteca como "Mídia recuperada";
 * - um registro concluído cujo arquivo sumiu fica interrompido, com o motivo,
 *   em vez de desaparecer da lista;
 * - um registro não concluído que já aponta para um arquivo (mídia preservada
 *   que não passou na validação) continua como está.
 *
 * Quando a listagem de `midia/` falha, [arquivos] é `null` e os registros são
 * mantidos como estão, sem conclusões sobre arquivos ausentes.
 */
internal fun reconciliar(
    registros: List<Midia>,
    arquivos: List<ArquivoLocal>?,
    miniaturas: List<String>?,
    novoId: () -> String = { UUID.randomUUID().toString() },
): Reconciliacao {
    val eventos = mutableListOf<String>()
    val interrompidas = registros.map { midia ->
        when {
            midia.estado == Estado.Cancelando -> midia.copy(estado = Estado.Cancelado, transferencia = Transferencia())
            midia.estado.ativo -> midia.copy(
                estado = Estado.Interrompido, erro = "A transferência foi interrompida.", transferencia = Transferencia(),
            )
            else -> midia
        }.also { if (it != midia) eventos += "${midia.id}: ${midia.estado} → ${it.estado}" }
    }
    if (arquivos == null) {
        return Reconciliacao(interrompidas, emptyList(), emptyList(), eventos + "listagem de mídia indisponível")
    }
    // Documentos em pastas escolhidas pelo usuário não estão em `midia/`: não
    // reivindicam arquivos locais nem são dados como ausentes por isso. A
    // disponibilidade deles é conferida pela Biblioteca, com acesso à pasta.
    val externas = interrompidas.filter { it.externa }.associateBy { it.id }

    val livres = arquivos.associateByTo(LinkedHashMap()) { it.nome }
    fun reivindicar(nome: String) = livres.remove(nome)
    // Reserve todos os vínculos explícitos, inclusive os arquivos preservados de tarefas
    // encerradas. Uma busca por nome alternativo não pode tomar o arquivo de outro registro.
    val locais = interrompidas.filterNot { it.externa }
    val concluidas = locais.filter { it.estado == Estado.Disponivel }
    val outras = locais.filter { it.estado != Estado.Disponivel }
    val vinculos = (concluidas + outras).associate { it.id to reivindicar(it.arquivo) }
    // Indexe uma única vez: milhares de registros ausentes não devem varrer toda a pasta.
    val porNomeId = livres.keys.groupBy { nome ->
        val base = nome.substringBeforeLast('.')
        base.take(36).takeIf { base.length == 36 || (base.length > 37 && base[36] == '-' && base.substring(37).all(Char::isDigit)) }
    }
    fun doId(id: String) = porNomeId[id].orEmpty().firstNotNullOfOrNull { reivindicar(it) }

    val porId = LinkedHashMap<String, Midia>(externas)
    val promovidas = mutableSetOf<String>()
    concluidas.forEach { midia ->
        val explicito = vinculos[midia.id]
        val local = explicito ?: doId(midia.id)
        porId[midia.id] = if (local != null) {
            val tamanho = local.tamanho.takeIf { it > 0 } ?: midia.tamanho
            if (explicito == null || tamanho != midia.tamanho || local.tamanho <= 0) {
                eventos += "${midia.id}: arquivo local precisa de conferência"
                promovidas += midia.id
                disponivel(midia, local)
            } else midia
        } else {
            eventos += "${midia.id}: arquivo ausente"
            midia.copy(estado = Estado.Interrompido, arquivo = "", erro = ErroArquivoAusente)
        }
    }
    outras.forEach { midia ->
        if (vinculos[midia.id] != null) {
            porId[midia.id] = midia
            return@forEach
        }
        val local = doId(midia.id)
        porId[midia.id] = if (local != null) {
            eventos += "${midia.id}: arquivo publicado recuperado"
            promovidas += midia.id
            disponivel(midia, local)
        } else {
            if (midia.arquivo.isNotBlank()) eventos += "${midia.id}: referência local ausente"
            midia.copy(arquivo = "")
        }
    }

    val ignorados = mutableListOf<String>()
    val recuperadas = livres.values.mapNotNull { local ->
        val formato = local.nome.substringAfterLast('.', "").lowercase()
        if (formato !in FormatosAceitos) {
            ignorados += local.nome
            return@mapNotNull null
        }
        val base = local.nome.substringBeforeLast('.')
        val id = runCatching { UUID.fromString(base).toString() }.getOrNull()?.takeIf { it !in porId } ?: novoId()
        eventos += "$id: arquivo sem registro recuperado (${local.nome})"
        promovidas += id
        disponivel(Midia(id = id, titulo = TituloRecuperado, origem = "", formato = formato, audio = audio(null, formato)), local)
            .also { porId[id] = it }
    }

    val finais = registros.map { porId.getValue(it.id) } + recuperadas
    val ids = finais.mapTo(mutableSetOf()) { it.id }
    val descartaveis = miniaturas.orEmpty().filter { it.removeSuffix(".jpg") !in ids }
    return Reconciliacao(finais, descartaveis, ignorados, eventos, promovidas)
}

private fun disponivel(midia: Midia, local: ArquivoLocal): Midia {
    val formato = local.nome.substringAfterLast('.', "").lowercase().ifBlank { midia.formato }
    return midia.copy(
        estado = Estado.Disponivel, arquivo = local.nome, formato = formato,
        audio = if (formato == midia.formato) midia.audio else audio(null, formato),
        tamanho = local.tamanho, erro = "", transferencia = Transferencia(),
        concluido = midia.concluido.takeIf { it > 0 } ?: local.modificado,
    )
}
