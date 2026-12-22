package com.mediaflow.android.armazenamento

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import com.mediaflow.android.motor.ErroMidia

/** Onde os downloads são gravados. */
internal sealed interface Destino {
    /**
     * Pasta do MediaFlow em Download (Download/MediaFlow), o destino padrão.
     * Android 10+: gravada pelo MediaStore, sem permissão (o app pode criar
     * arquivos nas coleções públicas). Android 8 e 9: arquivo comum, com a
     * permissão nativa de armazenamento (`WRITE_EXTERNAL_STORAGE`).
     */
    data object Projeto : Destino
    /** Área interna do app: só arquivos de versões até a 0.5.2; não recebe downloads novos. */
    data object Padrao : Destino
    /** Pasta escolhida pelo usuário no seletor do Android (`ACTION_OPEN_DOCUMENT_TREE`). */
    data class Pasta(val arvore: Uri) : Destino
}

internal enum class Acesso(val rotulo: String) {
    Autorizado("Autorizado"),
    AguardandoAutorizacao("Aguardando autorização"),
    NaoAutorizado("Não autorizado"),
    Indisponivel("Indisponível"),
    NaoNecessario("Não necessário"),
    Desativado("Desativado nas configurações do Android"),
}

/** Por que um download não pode começar agora. */
internal enum class Bloqueio(val mensagem: String) {
    /** Android 8 e 9: falta a permissão nativa de armazenamento para gravar em Download/MediaFlow. */
    SemPermissao(ArmazenamentoNaoAutorizado),
    /** Destino sem uso (área interna): não deveria ocorrer depois da 0.5.4. */
    SemPasta(ArmazenamentoNaoAutorizado),
    AcessoRevogado(PastaInacessivel),
    Indisponivel(PastaIndisponivel),
}

/** O que a interface mostra sobre a pasta de downloads. */
internal data class EstadoPasta(
    val destino: Destino,
    val nome: String,
    val local: String,
    val acesso: Acesso,
    val espaco: Long?,
    /** A pasta aceita gravação agora. */
    val disponivel: Boolean = true,
) {
    val padrao get() = destino == Destino.Padrao
    val projeto get() = destino == Destino.Projeto
    /** A pasta pode receber downloads agora. */
    val utilizavel get() = (acesso == Acesso.Autorizado || acesso == Acesso.NaoNecessario) && disponivel && !padrao
    val bloqueio: Bloqueio? get() = bloqueioDe(destino, acesso, disponivel)
    val liberada get() = bloqueio == null
}

/**
 * Regra única de downloads:
 * - pasta do MediaFlow: liberada no Android 10+ (não há permissão a pedir) e,
 *   no Android 8 e 9, com a permissão nativa de armazenamento;
 * - pasta escolhida: liberada com a permissão persistida do seletor;
 * - em qualquer caso, a pasta precisa estar disponível;
 * - a área interna do app não recebe downloads.
 */
internal fun bloqueioDe(destino: Destino, acesso: Acesso, disponivel: Boolean): Bloqueio? = when {
    destino == Destino.Padrao -> Bloqueio.SemPasta
    acesso == Acesso.Indisponivel || !disponivel -> Bloqueio.Indisponivel
    acesso == Acesso.Autorizado || acesso == Acesso.NaoNecessario -> null
    destino == Destino.Projeto -> Bloqueio.SemPermissao
    else -> Bloqueio.AcessoRevogado
}

internal const val PastaInacessivel =
    "O MediaFlow não possui mais acesso à pasta de downloads selecionada. Restabeleça o acesso ou escolha outro diretório para continuar."

internal const val PastaIndisponivel =
    "A pasta de downloads está indisponível agora (pasta movida, cartão removido ou provedor fora do ar). " +
        "Restabeleça a pasta ou escolha outro diretório para continuar."

internal const val ArmazenamentoNaoAutorizado =
    "Não foi possível iniciar o download. Permita o acesso ao armazenamento para continuar."

/** Onde o seletor do Android abre quando o usuário vai escolher outra pasta: em Download. */
internal fun pastaSugerida(): Uri = DocumentsContract.buildDocumentUri(ArmazenamentoExterno, "primary:Download")

internal const val PastaDoProjeto = "MediaFlow"
private val CaminhoRelativoProjeto = "${android.os.Environment.DIRECTORY_DOWNLOADS}/$PastaDoProjeto/"

/** Diretório da pasta do MediaFlow (Android 8 e 9 gravam nele direto). */
@Suppress("DEPRECATION")
internal fun diretorioDoProjeto(): File =
    File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), PastaDoProjeto)

/** O local é um arquivo da pasta do MediaFlow (MediaStore no Android 10+, arquivo comum no 8 e 9). */
internal fun localDoProjeto(documento: String): Boolean =
    documento.startsWith("content://media/") || documento.startsWith("file://")

/**
 * Acesso real à pasta do MediaFlow: armazenamento compartilhado montado e,
 * no Android 8 e 9, a permissão de escrita concedida na janela do Android.
 */
internal fun acessoDoProjeto(contexto: Context): Acesso {
    if (android.os.Environment.getExternalStorageState() != android.os.Environment.MEDIA_MOUNTED) return Acesso.Indisponivel
    if (Build.VERSION.SDK_INT >= 29) return Acesso.NaoNecessario
    val concedida = androidx.core.content.ContextCompat.checkSelfPermission(
        contexto, android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    return if (concedida) Acesso.Autorizado else Acesso.NaoAutorizado
}

/** Nome e localização da pasta do MediaFlow, como o sistema descreve o volume principal. */
internal fun descreverProjeto(contexto: Context): Pair<String, String> {
    val volume = volumeDoArmazenamento(contexto, "primary")?.getDescription(contexto) ?: "Armazenamento interno"
    return "Pasta do MediaFlow" to "$volume › Download › $PastaDoProjeto"
}

internal fun espacoDoProjeto(): Long? = runCatching {
    StatFs(android.os.Environment.getExternalStorageDirectory().path).availableBytes
}.getOrNull()

/**
 * Arquivos da pasta do MediaFlow. Android 10+: itens do MediaStore em
 * Download/MediaFlow, criados como pendentes e liberados ao fechar a escrita;
 * o MediaStore renomeia sozinho um nome repetido ("nome (1).mp3"), então nada
 * é sobrescrito. Android 8 e 9: arquivos comuns, com nome livre escolhido
 * pelo app. O app só apaga itens que ele mesmo criou.
 */
internal class ArmazemProjeto(private val resolver: ContentResolver) : Armazem {
    override fun criar(nome: String, mime: String): Local {
        if (Build.VERSION.SDK_INT >= 29) {
            val base = nome.substringBeforeLast('.')
            val extensao = nome.substringAfterLast('.', "")
            // O MediaStore renomeia quando já existe um arquivo com o nome. Um registro sem arquivo
            // (deixado por uma instalação anterior ou por outro app) faz o insert falhar por nome
            // repetido: tenta-se o próximo nome livre, sem nunca sobrescrever nada.
            for (tentativa in 0 until 20) {
                val candidato = if (tentativa == 0) nome else "$base ($tentativa).$extensao"
                // Com o registro órfão, criar até funciona: o Android só recusaria ao publicar, com tudo já baixado.
                if (semArquivo(candidato)) continue
                val valores = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, candidato)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, CaminhoRelativoProjeto)
                    put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = try {
                    resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, valores)
                } catch (_: android.database.SQLException) {
                    continue
                } catch (_: IllegalStateException) {
                    continue
                } ?: throw IOException("O Android recusou criar o arquivo em Download/$PastaDoProjeto")
                return Local(nomeDoItem(uri) ?: candidato, uri.toString())
            }
            throw IOException("Não há nome livre para o arquivo em Download/$PastaDoProjeto")
        }
        val pasta = diretorioDoProjeto().apply { mkdirs() }
        val base = nome.substringBeforeLast('.')
        val extensao = nome.substringAfterLast('.', "")
        val arquivo = generateSequence(0) { it + 1 }
            .map { File(pasta, if (it == 0) nome else "$base ($it).$extensao") }
            .first { it.createNewFile() }
        return Local(arquivo.name, Uri.fromFile(arquivo).toString())
    }

    /** O índice de mídia ainda tem este nome, mas o arquivo foi apagado sem avisar o Android. */
    @androidx.annotation.RequiresApi(29)
    private fun semArquivo(nome: String): Boolean = runCatching {
        val colecao = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val id = resolver.query(
            colecao, arrayOf(android.provider.MediaStore.MediaColumns._ID),
            "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(CaminhoRelativoProjeto, nome), null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return false
        try { resolver.openFileDescriptor(android.content.ContentUris.withAppendedId(colecao, id), "r")?.close(); false } catch (_: java.io.FileNotFoundException) { true }
    }.getOrDefault(false)

    private fun nomeDoItem(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private fun arquivo(local: Local): File = File(requireNotNull(Uri.parse(local.documento).path)).also {
        require(it.canonicalPath.startsWith(diretorioDoProjeto().canonicalPath)) { "Local fora da pasta do MediaFlow" }
    }

    override fun escrever(local: Local): OutputStream {
        val externo = local.documento.startsWith("content://")
        val uri = Uri.parse(local.documento)
        val saida = if (externo) {
            val descritor = resolver.openFileDescriptor(uri, "w") ?: throw IOException("Arquivo indisponível para escrita")
            android.os.ParcelFileDescriptor.AutoCloseOutputStream(descritor)
        } else arquivo(local).outputStream()
        return object : java.io.FilterOutputStream(saida) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                // A releitura pode encontrar dados ainda em cache. Sincronize antes de publicar.
                try {
                    saida.fd.sync()
                } finally {
                    super.close()
                }
                confirmarPublicacao(local)
            }
        }
    }

    /** Libera um item já escrito, inclusive após interrupção antes da publicação. */
    fun confirmarPublicacao(local: Local) {
        if (Build.VERSION.SDK_INT < 29 || !local.documento.startsWith("content://")) return
        val uri = Uri.parse(local.documento)
        val pendente = resolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns.IS_PENDING), null, null, null)
            ?.use { if (it.moveToFirst()) it.getInt(0) != 0 else null }
            ?: throw IOException("Documento indisponível para publicação")
        if (pendente && resolver.update(uri, android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null) != 1) throw IOException("O Android não confirmou a publicação do arquivo")
    }

    override fun ler(local: Local): InputStream =
        if (local.documento.startsWith("content://")) {
            resolver.openInputStream(Uri.parse(local.documento)) ?: throw IOException("Arquivo indisponível para leitura")
        } else arquivo(local).inputStream()

    override fun apagar(local: Local): Boolean =
        if (local.documento.startsWith("content://")) runCatching { resolver.delete(Uri.parse(local.documento), null, null) > 0 }.getOrDefault(false)
        else arquivo(local).delete()

    override fun existe(local: Local): Boolean = runCatching {
        if (local.documento.startsWith("content://")) {
            resolver.query(Uri.parse(local.documento), arrayOf(android.provider.MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.moveToFirst() } ?: false
        } else arquivo(local).isFile
    }.getOrDefault(false)

    override fun contem(local: Local): Boolean = local.externo && localDoProjeto(local.documento)

    /** Ao liberar um item pendente, o MediaStore pode trocar o nome ("nome (1).mp3") para não sobrescrever outro. */
    override fun atualizado(local: Local): Local =
        if (local.documento.startsWith("content://")) nomeDoItem(Uri.parse(local.documento))?.let { local.copy(nome = it) } ?: local
        else local
}

/** Um download foi recusado pela política de armazenamento; nenhuma tarefa foi criada. */
internal class DownloadBloqueado(val bloqueio: Bloqueio) : ErroMidia(bloqueio.mensagem)

/** Documentos de uma pasta autorizada. Leitura, exclusão e conferência valem para qualquer documento da mesma árvore. */
internal class ArmazemPasta(private val resolver: ContentResolver, private val arvore: Uri) : Armazem {
    private val raiz = DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore))

    override fun criar(nome: String, mime: String): Local {
        val documento = DocumentsContract.createDocument(resolver, raiz, mime, nome)
            ?: throw IOException("A pasta de downloads recusou a criação do arquivo")
        return Local(nomeDoDocumento(resolver, documento) ?: nome, documento.toString())
    }

    override fun escrever(local: Local): OutputStream =
        resolver.openOutputStream(Uri.parse(local.documento), "w") ?: throw IOException("Documento indisponível para escrita")

    override fun ler(local: Local): InputStream =
        resolver.openInputStream(Uri.parse(local.documento)) ?: throw IOException("Documento indisponível para leitura")

    override fun apagar(local: Local): Boolean = DocumentsContract.deleteDocument(resolver, Uri.parse(local.documento))

    override fun existe(local: Local): Boolean = local.externo && runCatching {
        resolver.query(Uri.parse(local.documento), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)

    override fun contem(local: Local): Boolean = local.externo && arvoreDoDocumento(Uri.parse(local.documento)) == arvore
}

/** Árvore autorizada à qual pertence um documento criado pelo MediaFlow. */
internal fun arvoreDoDocumento(documento: Uri): Uri? = runCatching {
    DocumentsContract.buildTreeDocumentUri(documento.authority, DocumentsContract.getTreeDocumentId(documento))
}.getOrNull()

internal fun nomeDoDocumento(resolver: ContentResolver, documento: Uri): String? = runCatching {
    resolver.query(documento, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}.getOrNull()

/**
 * Situação real do acesso a uma árvore: a permissão persistida de leitura e
 * escrita existe e o provedor responde pela pasta (um cartão removido ou um
 * provedor desinstalado deixam a pasta indisponível mesmo com a permissão).
 */
internal fun acessoDaArvore(contexto: Context, arvore: Uri): Acesso {
    val resolver = contexto.contentResolver
    val permitida = resolver.persistedUriPermissions.any { it.uri == arvore && it.isReadPermission && it.isWritePermission }
    if (!permitida) return Acesso.NaoAutorizado
    val raiz = runCatching { DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore)) }
        .getOrNull() ?: return Acesso.Indisponivel
    val ok = runCatching {
        resolver.query(raiz, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use {
            it.moveToFirst() && (it.getInt(0) and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0
        } ?: false
    }.getOrDefault(false)
    return if (ok) Acesso.Autorizado else Acesso.Indisponivel
}

internal fun persistirArvore(contexto: Context, arvore: Uri) {
    contexto.contentResolver.takePersistableUriPermission(
        arvore, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )
}

internal fun liberarArvore(contexto: Context, arvore: Uri) {
    runCatching {
        contexto.contentResolver.releasePersistableUriPermission(
            arvore, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    }
}

private const val ArmazenamentoExterno = "com.android.externalstorage.documents"

/**
 * Nome e localização de uma pasta escolhida, só com o que o sistema informa:
 * no provedor de armazenamento do Android, o volume (descrição do
 * StorageManager, como "Armazenamento interno compartilhado" ou o nome do
 * cartão SD) e o caminho que o provedor declara no identificador da pasta;
 * nos demais provedores, o nome da pasta e o app que a fornece.
 */
internal fun descreverArvore(contexto: Context, arvore: Uri): Pair<String, String> {
    val resolver = contexto.contentResolver
    val raiz = runCatching { DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore)) }.getOrNull()
    val nome = raiz?.let { nomeDoDocumento(resolver, it) } ?: "Pasta escolhida"
    val id = runCatching { DocumentsContract.getTreeDocumentId(arvore) }.getOrNull().orEmpty()
    if (arvore.authority == ArmazenamentoExterno && ':' in id) {
        val volume = id.substringBefore(':')
        val caminho = id.substringAfter(':').split('/').filter { it.isNotBlank() }
        val descricao = volumeDoArmazenamento(contexto, volume)?.getDescription(contexto)
            ?: if (volume == "primary") "Armazenamento interno" else "Armazenamento externo"
        return nome to (listOf(descricao) + caminho).joinToString(" › ")
    }
    val provedor = runCatching {
        val info = contexto.packageManager.resolveContentProvider(arvore.authority.orEmpty(), 0)
        info?.loadLabel(contexto.packageManager)?.toString()
    }.getOrNull()
    return nome to listOfNotNull(provedor, nome).joinToString(" › ")
}

internal fun volumeDoArmazenamento(contexto: Context, volume: String) = runCatching {
    val armazenamento = contexto.getSystemService(StorageManager::class.java)
    armazenamento.storageVolumes.firstOrNull {
        if (volume == "primary") it.isPrimary else it.uuid.equals(volume, ignoreCase = true)
    }
}.getOrNull()

/** Espaço livre da pasta escolhida, quando o sistema permite determiná-lo (Android 11+ no provedor do sistema). */
internal fun espacoDaArvore(contexto: Context, arvore: Uri): Long? {
    if (arvore.authority != ArmazenamentoExterno || Build.VERSION.SDK_INT < 30) return null
    val id = runCatching { DocumentsContract.getTreeDocumentId(arvore) }.getOrNull() ?: return null
    val diretorio: File = volumeDoArmazenamento(contexto, id.substringBefore(':'))?.directory ?: return null
    return runCatching { StatFs(diretorio.path).availableBytes }.getOrNull()
}

/** Identificação de um destino no diário de migração. */
internal fun chaveDoDestino(destino: Destino): String = when (destino) {
    Destino.Projeto -> "projeto"
    Destino.Padrao -> ""
    is Destino.Pasta -> destino.arvore.toString()
}

internal fun destinoDaChave(chave: String): Destino = when (chave) {
    "projeto" -> Destino.Projeto
    "" -> Destino.Padrao
    else -> Destino.Pasta(Uri.parse(chave))
}

/** Documento da pasta Download/MediaFlow no provedor de armazenamento do Android (para o gerenciador de arquivos). */
internal fun documentoDaPastaDoProjeto(): Uri =
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/$PastaDoProjeto")
