package com.mediaflow.android.biblioteca

import java.io.InputStream
import org.json.JSONObject
import com.mediaflow.android.reproducao.MaximoDaLetra
import com.mediaflow.android.armazenamento.Copia
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.TipoEndereco
import com.mediaflow.android.motor.identificarOrigem

private const val TipoManifesto = "mediaflow-biblioteca"
private const val VersaoManifesto = 1
internal const val LimiteManifesto = 8 * 1024 * 1024
internal const val LimiteItensManifesto = 10_000
private val HashValido = Regex("[0-9a-f]{64}")

/** O que a pessoa acrescentou às mídias, pelo id de cada uma: a marca de favorita e as letras. Quantas vezes ela ouviu cada coisa não sai do aparelho. */
internal data class Acrescimos(val favoritas: Set<String> = emptySet(), val letras: Map<String, String> = emptyMap())

internal data class ManifestoBiblioteca(val midias: List<Midia>, val organizacao: OrganizacaoBiblioteca, val acrescimos: Acrescimos = Acrescimos())

/** As letras cabem com folga no documento; se um dia passarem disto, as últimas ficam de fora e o backup continua válido. */
private const val LimiteDasLetras = 2 * 1024 * 1024

/** O manifesto transporta metadados, nunca permissões, caminhos ou tarefas executáveis. */
private fun metadadosPortaveis(midia: Midia): Midia {
    val origem = runCatching { identificarOrigem(midia.origem, Origem.porId(midia.plataforma)) }.getOrNull()
        ?.takeIf { it.tipo != TipoEndereco.Playlist }
    return midia.copy(
        origem = origem?.url.orEmpty(), plataforma = origem?.origem?.id.orEmpty(),
        origemResolvida = resolverOrigemCurta(origem?.url.orEmpty(), origem?.origem?.id.orEmpty(), midia.origemResolvida),
        arquivo = "", documento = "", miniatura = "", erro = "", pendente = "", fonte = "",
        transferencia = Transferencia(), vinculoRecuperado = false,
    )
}

private fun elegivelManifesto(midia: Midia) = midia.estado == Estado.Disponivel &&
    midia.tamanho > 0 && HashValido.matches(midia.sha256) && midia.formato in FormatosAceitos &&
    midia.pendente.isBlank() && midia.fonte.isBlank()

internal fun prepararManifesto(midias: List<Midia>, organizacao: OrganizacaoBiblioteca, acrescimos: Acrescimos = Acrescimos()): ManifestoBiblioteca {
    val validas = midias.filter(::elegivelManifesto).map(::metadadosPortaveis)
    require(validas.size <= LimiteItensManifesto && validas.map { it.id }.distinct().size == validas.size)
    val ids = validas.map { it.id }
    var espaco = LimiteDasLetras
    val letras = ids.mapNotNull { id -> acrescimos.letras[id]?.takeIf { it.isNotBlank() && it.length <= MaximoDaLetra && it.length <= espaco }?.let { espaco -= it.length; id to it } }.toMap()
    return ManifestoBiblioteca(validas, organizacao.limpar(validas), Acrescimos(ids.filterTo(LinkedHashSet()) { it in acrescimos.favoritas }, letras))
}

/** Preserva a identidade de mídias concluídas cujo arquivo desapareceu. */
internal fun prepararManifestoRecuperavel(midias: List<Midia>, organizacao: OrganizacaoBiblioteca, acrescimos: Acrescimos = Acrescimos()): ManifestoBiblioteca =
    prepararManifesto(midias.map {
        if (it.estado == Estado.Interrompido && it.erro == ErroArquivoAusente && it.pendente.isBlank() && it.fonte.isBlank())
            it.copy(estado = Estado.Disponivel) else it
    }, organizacao, acrescimos)

internal fun codificarManifesto(manifesto: ManifestoBiblioteca): ByteArray {
    val seguro = prepararManifesto(manifesto.midias, manifesto.organizacao, manifesto.acrescimos)
    return JSONObject().put("tipo", TipoManifesto).put("versao", VersaoManifesto)
        .put("biblioteca", JSONObject(codificarRegistros(seguro.midias, organizacao = seguro.organizacao)))
        // Ao lado dos registros: uma versão anterior do app lê o resto e ignora isto.
        .apply {
            if (seguro.acrescimos.favoritas.isNotEmpty()) put("favoritas", org.json.JSONArray(seguro.acrescimos.favoritas))
            if (seguro.acrescimos.letras.isNotEmpty()) put("letras", JSONObject(seguro.acrescimos.letras))
        }
        .toString().toByteArray(Charsets.UTF_8).also { require(it.size <= LimiteManifesto) }
}

/** Entrada limitada, inclusive para provedores que não informam o tamanho. */
internal fun lerManifesto(entrada: InputStream): ManifestoBiblioteca {
    val bytes = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(32 * 1024)
    while (true) {
        val n = entrada.read(buffer)
        if (n < 0) break
        require(n > 0 && bytes.size() <= LimiteManifesto - n) { "Manifesto excede o limite de leitura." }
        bytes.write(buffer, 0, n)
    }
    val texto = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
    limitarProfundidade(texto)
    val raiz = JSONObject(texto)
    require(raiz.getString("tipo") == TipoManifesto && raiz.opt("versao") == VersaoManifesto) { "Manifesto incompatível." }
    val biblioteca = raiz.getJSONObject("biblioteca")
    require(biblioteca.getJSONArray("midias").length() <= LimiteItensManifesto)
    val lida = decodificarRegistros(biblioteca.toString()) as? Registros.Leitura.Lida ?: error("Biblioteca inválida no manifesto.")
    require(lida.preservados.isEmpty() && lida.midias.all(::elegivelManifesto)) { "Manifesto contém registros inválidos." }
    val favoritas = raiz.optJSONArray("favoritas")?.let { ids -> (0 until ids.length()).mapTo(HashSet()) { ids.optString(it) } }.orEmpty()
    val letras = raiz.optJSONObject("letras")?.let { l -> l.keys().asSequence().associateWith { l.optString(it) } }.orEmpty()
    return prepararManifesto(lida.midias, lida.organizacao, Acrescimos(favoritas, letras))
}

/** Evita entregar árvores arbitrariamente profundas ao parser de JSON. */
private fun limitarProfundidade(texto: String) {
    var nivel = 0
    var cadeia = false
    var escape = false
    for (c in texto) {
        if (cadeia) {
            if (escape) escape = false
            else if (c == '\\') escape = true
            else if (c == '"') cadeia = false
        } else when (c) {
            '"' -> cadeia = true
            '{', '[' -> { nivel++; require(nivel <= 32) { "Manifesto excessivamente aninhado." } }
            '}', ']' -> { nivel--; require(nivel >= 0) }
        }
    }
    require(nivel == 0 && !cadeia)
}

/** O nome de exibição de um documento pode mudar sem alterar seu identificador. */
internal fun localRecuperavel(local: Local) = local.externo && nomeSimples(local.nome) && documentoValido(local.documento)

internal fun chaveLocal(local: Local): Pair<Boolean, String> =
    local.externo to if (local.externo) identidadeDocumento(local.documento)?.let { "documento:$it" } ?: local.documento else local.nome

/** Evidência obtida de um arquivo aberto pelo aplicativo, não de um caminho declarado no manifesto. */
internal data class ArquivoConferido(val local: Local, val copia: Copia)
internal enum class SituacaoRecuperacao { Recuperavel, JaRegistrada, Ausente, Ambigua, Conflito }
internal data class CandidatoRecuperacao(
    val midia: Midia, val situacao: SituacaoRecuperacao, val local: Local? = null,
    // A igualdade do plano também revalida o registro que será substituído.
    val anterior: Midia? = null, val motivo: String? = null,
) {
    val relincagem get() = anterior != null
}

/**
 * Correspondência um a um, por bytes e SHA-256. Nome, título e diretório não provam identidade.
 * Cópias indistinguíveis, IDs conflitantes e arquivos já reivindicados exigem revisão.
 * O planejamento não altera os registros nem lê, move ou apaga arquivos.
 */
internal fun planejarRecuperacao(
    manifesto: ManifestoBiblioteca,
    atuais: List<Midia>,
    arquivos: List<ArquivoConferido>,
    relincaveis: Set<String> = emptySet(),
    semManifesto: Boolean = false,
    identificarLocal: (Local) -> Pair<Boolean, String> = ::chaveLocal,
): List<CandidatoRecuperacao> {
    val seguro = prepararManifesto(manifesto.midias, manifesto.organizacao)
    fun chave(m: Midia) = Copia(m.tamanho, m.sha256)
    val porId = atuais.groupBy { it.id }
    val porHash = atuais.filter { HashValido.matches(it.sha256) }.groupBy(::chave)
    val reivindicados = atuais.filter { it.arquivo.isNotBlank() || it.externa }.mapTo(hashSetOf()) { identificarLocal(it.local) }
    val chavesGerenciadas = atuais.filter { it.externa && !it.vinculoRecuperado }.mapTo(hashSetOf()) { identificarLocal(it.local).second }
    val ativas = atuais.filter { it.estado.ativo || it.estado == Estado.Pendente }
    val porArquivo = arquivos.groupBy { identificarLocal(it.local) }
    val contraditorios = hashSetOf<Copia>()
    val ocupados = hashSetOf<Copia>()
    val livres = mutableListOf<ArquivoConferido>()
    for ((local, observacoes) in porArquivo) {
        val copias = observacoes.mapTo(hashSetOf()) { it.copia }
        if (copias.size > 1) contraditorios.addAll(copias)
        else if (local in reivindicados) ocupados.addAll(copias)
        else {
            val arquivo = observacoes.first()
            if (localRecuperavel(arquivo.local)) livres += arquivo else contraditorios.addAll(copias)
        }
    }
    val porConteudo = livres.groupBy { it.copia }
    val porConteudoManifesto = seguro.midias.groupingBy(::chave).eachCount()
    return seguro.midias.map { m ->
        val registros = porId[m.id].orEmpty()
        val atual = registros.singleOrNull()
        val mesmo = atual != null && chave(atual) == chave(m) && atual.audio == m.audio
        val podeRelincar = mesmo && m.id in relincaveis && atual!!.estado != Estado.Pendente && !atual.estado.ativo &&
            atual.pendente.isBlank() && atual.fonte.isBlank()
        val candidatos = porConteudo[chave(m)].orEmpty()
        val iguais = porHash[chave(m)].orEmpty()
        fun conflito(motivo: String) = CandidatoRecuperacao(m, SituacaoRecuperacao.Conflito, motivo = motivo)
        when {
            registros.size > 1 || atual != null && !mesmo -> conflito("ID repetido ou incompatível com o conteúdo ou tipo")
            iguais.size > 1 -> conflito("Duplicidade lógica: vários registros com o mesmo conteúdo")
            iguais.isNotEmpty() && iguais.single().audio != m.audio -> conflito("Tipo de mídia incompatível")
            mesmo && !podeRelincar -> CandidatoRecuperacao(m, SituacaoRecuperacao.JaRegistrada)
            !mesmo && iguais.isNotEmpty() -> {
                if (semManifesto && iguais.single().id !in relincaveis)
                    CandidatoRecuperacao(m, SituacaoRecuperacao.JaRegistrada)
                else conflito("Duplicidade lógica: conteúdo de outro registro")
            }
            chave(m) in contraditorios -> conflito("Documento inválido ou com conteúdo divergente")
            ativas.any { it.id != m.id && mesmaOrigem(it, m) &&
                (mesmaVariante(it, m) || variantePossivelNaFila(it, m)) } -> conflito("Transferência em andamento para a mesma mídia")
            candidatos.isEmpty() -> CandidatoRecuperacao(m, SituacaoRecuperacao.Ausente,
                motivo = if (chave(m) in ocupados) "Arquivo já reivindicado pela biblioteca" else "Arquivo não encontrado na busca")
            candidatos.size != 1 || porConteudoManifesto.getValue(chave(m)) != 1 ->
                CandidatoRecuperacao(m, SituacaoRecuperacao.Ambigua)
            chavesGerenciadas.any { aliasLocalIncerto(it, identificarLocal(candidatos.single().local).second) } ->
                conflito("O documento pode ser o mesmo de um arquivo gerenciado")
            else -> CandidatoRecuperacao(m, SituacaoRecuperacao.Recuperavel, candidatos.single().local, atual)
        }
    }
}

/** Mescla somente os itens escolhidos. A organização e os metadados atuais têm precedência. */
internal fun restaurarVinculos(
    atuais: List<Midia>, organizacao: OrganizacaoBiblioteca, manifesto: ManifestoBiblioteca,
    candidatos: List<CandidatoRecuperacao>,
): Pair<List<Midia>, OrganizacaoBiblioteca> {
    val porId = atuais.associateBy { it.id }
    val novos = candidatos.map { c ->
        require(c.situacao == SituacaoRecuperacao.Recuperavel)
        val local = requireNotNull(c.local)
        require(localRecuperavel(local))
        require(porId[c.midia.id] == c.anterior)
        val m = c.anterior ?: c.midia
        m.copy(estado = Estado.Disponivel, arquivo = local.nome, documento = local.documento,
            erro = "", pendente = "", fonte = "", transferencia = Transferencia(), vinculoRecuperado = true)
    }
    val substitutos = novos.associateBy { it.id }
    require(substitutos.size == novos.size)
    val lista = atuais.map { substitutos[it.id] ?: it } + novos.filter { it.id !in porId }
    val colecoes = organizacao.colecoes.toMutableMap()
    val vinculos = organizacao.vinculos.toMutableMap()
    val gruposAtuais = atuais.mapNotNull(organizacao::colecao).distinctBy { it.id }.associateBy { it.id }
    for (m in novos.filter { it.id !in porId }) {
        val grupo = manifesto.organizacao.grupo(m)
        if (grupo.isNotBlank()) {
            val atual = gruposAtuais[grupo]
            if (atual != null) colecoes.putIfAbsent(grupo, atual)
            else if (m.id in manifesto.organizacao.vinculos) colecoes.putIfAbsent(grupo, manifesto.organizacao.colecoes.getValue(grupo))
        }
        if (m.id in manifesto.organizacao.vinculos) vinculos[m.id] = grupo
    }
    return lista to OrganizacaoBiblioteca(colecoes, vinculos).limpar(lista)
}
