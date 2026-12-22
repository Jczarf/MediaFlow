package com.mediaflow.android.armazenamento

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.gravarAtomicamente
import com.mediaflow.android.biblioteca.nomeSimples

/**
 * Onde fica um arquivo da biblioteca: [nome] na pasta interna do app, ou o
 * documento [documento] (URI `content://`) numa pasta escolhida pelo usuário.
 */
internal data class Local(val nome: String, val documento: String = "") {
    val externo get() = documento.isNotBlank()
}

/**
 * Uma pasta onde a biblioteca grava. [criar] nunca reaproveita um nome
 * existente: a pasta interna escolhe outro nome, e o Storage Access Framework
 * renomeia sozinho (por exemplo, "nome (1).mp3").
 */
internal interface Armazem {
    fun criar(nome: String, mime: String): Local
    fun escrever(local: Local): OutputStream
    fun ler(local: Local): InputStream
    fun apagar(local: Local): Boolean
    fun existe(local: Local): Boolean
    /** O local já é desta pasta (não precisa ser transferido). */
    fun contem(local: Local): Boolean
    /** O local com o nome final que o sistema deu ao arquivo (o MediaStore pode renomear ao liberar). */
    fun atualizado(local: Local): Local = local
}

internal class ArmazemInterno(private val pasta: File) : Armazem {
    override fun criar(nome: String, mime: String): Local {
        pasta.mkdirs()
        val base = nome.substringBeforeLast('.')
        val extensao = nome.substringAfterLast('.', "")
        val arquivo = generateSequence(0) { it + 1 }
            .map { File(pasta, if (it == 0) nome else "$base-$it.$extensao") }
            // createNewFile reserva o nome de forma atômica: nunca há sobrescrita.
            .first { it.createNewFile() }
        return Local(arquivo.name)
    }

    private fun arquivo(local: Local): File {
        require(!local.externo && nomeSimples(local.nome)) { "Local fora da pasta interna" }
        return File(pasta, local.nome)
    }

    override fun escrever(local: Local): OutputStream = arquivo(local).outputStream()
    override fun ler(local: Local): InputStream = arquivo(local).inputStream()
    override fun apagar(local: Local): Boolean = arquivo(local).delete()
    override fun existe(local: Local): Boolean = !local.externo && arquivo(local).isFile
    override fun contem(local: Local): Boolean = !local.externo
}

internal data class Copia(val bytes: Long, val sha256: String)

/** Copia tudo, devolvendo o tamanho e o SHA-256 do que foi lido. Não fecha os fluxos. */
internal fun copiarComHash(entrada: InputStream, saida: OutputStream, aoAvancar: (Long) -> Unit = {}): Copia {
    val resumo = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(256 * 1024)
    var total = 0L
    while (true) {
        val lidos = entrada.read(buffer)
        if (lidos < 0) break
        resumo.update(buffer, 0, lidos)
        saida.write(buffer, 0, lidos)
        total += lidos
        aoAvancar(total)
    }
    saida.flush()
    return Copia(total, resumo.digest().hex())
}

internal fun hashDe(entrada: InputStream): Copia = copiarComHash(entrada, Descarte)

/** OutputStream.nullOutputStream() só existe a partir do Android 13. */
private object Descarte : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/**
 * Copia [origem] para um local novo de [destino] e confere a cópia relendo-a:
 * tamanho e SHA-256 iguais aos da origem (e ao [esperado], quando conhecido).
 * [aoCriar] recebe o local antes de qualquer byte ser gravado, para que quem
 * chama registre que aquele documento é do MediaFlow. Numa falha, a cópia
 * criada aqui é apagada e a origem fica intacta.
 */
internal fun transferirVerificando(
    abrirOrigem: () -> InputStream,
    destino: Armazem,
    nome: String,
    mime: String,
    esperado: String = "",
    aoCriar: (Local) -> Unit = {},
    aoDesfazer: (Local, Boolean) -> Unit = { _, _ -> },
    aoAvancar: (Long) -> Unit = {},
): Pair<Local, Copia> {
    val local = destino.criar(nome, mime)
    try {
        aoCriar(local)
        val origem = abrirOrigem().use { entrada -> destino.escrever(local).use { saida -> copiarComHash(entrada, saida, aoAvancar) } }
        val relida = destino.ler(local).use(::hashDe)
        if (relida != origem || (esperado.isNotBlank() && esperado != origem.sha256)) {
            throw IOException("A cópia não confere com o original (tamanho ou SHA-256)")
        }
        return destino.atualizado(local) to origem
    } catch (erro: Throwable) {
        // O documento foi criado nesta chamada: é do MediaFlow e está incompleto ou divergente.
        val apagado = runCatching { destino.apagar(local) }.getOrDefault(false)
        runCatching { aoDesfazer(local, apagado) }
        throw erro
    }
}

/**
 * Diário de uma transferência da biblioteca para outra pasta, gravado de forma
 * atômica a cada passo. Se o app for encerrado no meio, a próxima abertura sabe
 * quais cópias foram criadas pelo MediaFlow, quais já valem e quais originais
 * ainda podem ser removidos.
 */
internal class DiarioMigracao(private val arquivo: File) {
    enum class Passo { Copiando, Movido, Concluido }

    data class Item(
        val id: String,
        val passo: Passo,
        val origem: Local,
        val copia: Local? = null,
    )

    data class Estado(
        /** Pasta de destino: URI da árvore, ou vazio para a pasta padrão do app. */
        val destino: String,
        val removerOriginais: Boolean,
        val total: Int,
        val itens: List<Item> = emptyList(),
    )

    fun ler(): Estado? = runCatching {
        if (!arquivo.isFile) return null
        val raiz = JSONObject(arquivo.readText())
        val itens = raiz.getJSONArray("itens")
        Estado(
            raiz.getString("destino"), raiz.getBoolean("remover_originais"), raiz.getInt("total"),
            List(itens.length()) { i ->
                val item = itens.getJSONObject(i)
                Item(
                    item.getString("id"), Passo.valueOf(item.getString("passo")),
                    Local(item.getString("origem_nome"), item.optString("origem_documento")),
                    item.optString("copia_nome").takeIf { it.isNotBlank() }?.let { Local(it, item.optString("copia_documento")) },
                )
            },
        )
    }.getOrNull()

    fun gravar(estado: Estado) {
        val itens = JSONArray()
        estado.itens.forEach {
            itens.put(
                JSONObject().put("id", it.id).put("passo", it.passo.name)
                    .put("origem_nome", it.origem.nome).put("origem_documento", it.origem.documento)
                    .put("copia_nome", it.copia?.nome.orEmpty()).put("copia_documento", it.copia?.documento.orEmpty()),
            )
        }
        val raiz = JSONObject().put("destino", estado.destino).put("remover_originais", estado.removerOriginais)
            .put("total", estado.total).put("itens", itens)
        gravarAtomicamente(arquivo, raiz.toString().toByteArray())
    }

    fun encerrar() {
        arquivo.delete()
    }

    val existe get() = arquivo.isFile
}

internal data class ItemMigracao(val id: String, val nome: String, val mime: String, val origem: Local, val sha256: String)

internal data class ResultadoMigracao(val transferidos: Int, val total: Int, val falha: String? = null, val originaisMantidos: Int = 0) {
    val completa get() = falha == null && transferidos == total
}

/**
 * Transfere os arquivos para [destino], um por vez, sem nunca apagar um
 * original antes de a cópia estar conferida e o registro da mídia apontar para
 * ela ([aoMover] precisa gravar os registros e falhar se não conseguir).
 * Para no primeiro erro: o que já foi transferido continua válido no destino,
 * e o restante fica no lugar de origem.
 */
internal fun migrar(
    itens: List<ItemMigracao>,
    origemDe: (Local) -> Armazem,
    destino: Armazem,
    diario: DiarioMigracao,
    destinoId: String,
    removerOriginais: Boolean,
    aoMover: (ItemMigracao, Local, Copia) -> Unit,
    aoProgresso: (feitos: Int, total: Int) -> Unit = { _, _ -> },
    cancelado: () -> Boolean = { false },
): ResultadoMigracao {
    var estado = DiarioMigracao.Estado(destinoId, removerOriginais, itens.size)
    diario.gravar(estado)
    var feitos = 0
    var mantidos = 0
    fun registrar(item: DiarioMigracao.Item) {
        estado = estado.copy(itens = estado.itens.filterNot { it.id == item.id } + item)
        diario.gravar(estado)
    }
    for (item in itens) {
        if (cancelado()) return ResultadoMigracao(feitos, itens.size, "Transferência cancelada.", mantidos)
        try {
            val (copia, conferida) = transferirVerificando(
                { origemDe(item.origem).ler(item.origem) }, destino, item.nome, item.mime, item.sha256,
                aoCriar = { registrar(DiarioMigracao.Item(item.id, DiarioMigracao.Passo.Copiando, item.origem, it)) },
            )
            try {
                aoMover(item, copia, conferida)
            } catch (erro: Exception) {
                // O registro continua no original: a cópia conferida não tem uso.
                runCatching { destino.apagar(copia) }
                throw erro
            }
            registrar(DiarioMigracao.Item(item.id, DiarioMigracao.Passo.Movido, item.origem, copia))
            if (removerOriginais && !runCatching { origemDe(item.origem).apagar(item.origem) }.getOrDefault(false)) mantidos++
            registrar(DiarioMigracao.Item(item.id, DiarioMigracao.Passo.Concluido, item.origem, copia))
            feitos++
            aoProgresso(feitos, itens.size)
        } catch (erro: Exception) {
            // A cópia deste item, se criada, já foi apagada; o diário não precisa mais dela.
            estado = estado.copy(itens = estado.itens.filterNot { it.id == item.id })
            diario.gravar(estado)
            return ResultadoMigracao(feitos, itens.size, erro.message ?: erro.javaClass.simpleName, mantidos)
        }
    }
    diario.encerrar()
    return ResultadoMigracao(feitos, itens.size, null, mantidos)
}

/**
 * Conclui o que uma migração interrompida deixou, decidindo pelo que o
 * registro da mídia aponta ([localRegistrado]):
 * - registro ainda no original: a cópia (criada pelo MediaFlow, segundo o
 *   diário) é apagada, porque pode estar incompleta e o original continua;
 * - registro já na cópia: o item conta como transferido, e o original é
 *   removido só se isso tinha sido autorizado na confirmação.
 * Devolve o estado lido, para a interface oferecer a retomada, ou `null` se
 * não havia migração pendente.
 */
internal fun recuperarMigracao(
    diario: DiarioMigracao,
    localRegistrado: (String) -> Local?,
    armazemDe: (Local) -> Armazem?,
): DiarioMigracao.Estado? {
    val estado = diario.ler() ?: return null
    for (item in estado.itens) {
        val copia = item.copia ?: continue
        val registrado = localRegistrado(item.id)
        when {
            registrado == item.origem && item.passo == DiarioMigracao.Passo.Copiando ->
                armazemDe(copia)?.let { runCatching { it.apagar(copia) } }
            registrado == copia && item.passo != DiarioMigracao.Passo.Concluido && estado.removerOriginais ->
                armazemDe(item.origem)?.let { runCatching { it.apagar(item.origem) } }
            // Registro removido ou em outro lugar: nada é apagado sem prova de que sobra.
            else -> Unit
        }
    }
    diario.encerrar()
    return estado
}

/**
 * Nome legível e seguro para um documento numa pasta do usuário. O [sufixo]
 * (trecho) nunca é cortado pelo limite de tamanho: quem encurta é o título.
 */
internal fun nomeDocumento(titulo: String, formato: String, sufixo: String = ""): String {
    val base = titulo.removeSuffix(".$formato")
        // O que um nome de arquivo não aceita vira o que uma pessoa escreveria no lugar, e não um traço baixo.
        .replace(Regex("""\s*:\s+"""), " - ").replace(Regex("""[/\\|:]"""), "-").replace('"', '\'')
        .replace(Regex("""[*?<>]"""), "").replace(Regex("""\p{Cntrl}"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim().trimStart('.').take(120 - if (sufixo.isEmpty()) 0 else sufixo.length + 1).trim()
        // "título....mp3": os pontos do fim se confundem com a extensão.
        .trimEnd('.', '…', ' ')
        .ifBlank { "Mídia" }
    return if (sufixo.isEmpty()) "$base.$formato" else "$base $sufixo.$formato"
}

internal data class ProgressoMigracao(val feitos: Int, val total: Int)

internal data class PlanoMigracao(
    val destino: Destino,
    val atual: EstadoPasta,
    val nova: EstadoPasta,
    val arquivos: Int,
    val bytes: Long,
    /** Arquivos inacessíveis agora (sem permissão ou removidos): ficam onde estão. */
    val inacessiveis: Int,
)
