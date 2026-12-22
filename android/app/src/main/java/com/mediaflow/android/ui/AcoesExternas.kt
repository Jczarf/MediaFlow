package com.mediaflow.android.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.armazenamento.EstadoPasta
import com.mediaflow.android.armazenamento.diretorioDoProjeto
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.sistema.Sessoes

/**
 * Vídeos abrem no app que o Android escolher (o padrão do usuário ou a lista
 * de apps compatíveis), com leitura temporária só deste arquivo.
 */
internal fun abrirMidiaExterna(contexto: Context, biblioteca: Biblioteca, item: Midia, avisar: (String) -> Unit) {
    if (!biblioteca.acessivel(item)) {
        avisar(biblioteca.indisponibilidade.value[item.id] ?: "O arquivo não está acessível agora.")
        return
    }
    val abrir = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(biblioteca.uriParaOutroApp(item), item.mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        contexto.startActivity(abrir)
    } catch (_: ActivityNotFoundException) {
        avisar("Nenhum app instalado abre este tipo de arquivo. Use Compartilhar ou Exportar.")
    } catch (_: SecurityException) {
        avisar("Não foi possível entregar o arquivo ao outro app. Use Compartilhar ou Exportar.")
    }
}


/**
 * Abre no gerenciador de arquivos do aparelho a pasta de downloads (sem [item]) ou a pasta do arquivo.
 * Com mais de um gerenciador, o próprio Android pergunta qual usar. Se nenhum abrir pastas, diz onde elas estão.
 */
internal fun abrirPastaExterna(contexto: Context, biblioteca: Biblioteca, sessoes: Sessoes, pasta: EstadoPasta, item: Midia?, avisar: (String) -> Unit) {
    val pastaDoArquivo = biblioteca.pastaParaGerenciador(item)
    if (pastaDoArquivo == null) {
        avisar("Este arquivo está na área interna do app, que o gerenciador de arquivos não abre. " +
            "Em Configurações, traga-o para a pasta de downloads, ou use Exportar.")
        return
    }
    if (item == null && pasta.projeto && !diretorioDoProjeto().exists()) {
        avisar("A pasta MediaFlow ainda não existe. Ela é criada em Download no primeiro download.")
        return
    }
    val onde = item?.let { biblioteca.descreverLocal(it) } ?: pasta.local
    // Android 8 e 9: o app Arquivos do sistema só abre a raiz do armazenamento e fecha com erro ao
    // receber uma pasta. Abre-se a raiz e o caminho fica dito na tela.
    val soRaiz = Build.VERSION.SDK_INT < 29
    val abrir = Intent(Intent.ACTION_VIEW).apply {
        if (soRaiz) {
            val raiz = android.provider.DocumentsContract.getDocumentId(pastaDoArquivo).substringBefore(':')
            setDataAndType(
                android.provider.DocumentsContract.buildRootUri(pastaDoArquivo.authority, raiz),
                android.provider.DocumentsContract.Root.MIME_TYPE_ITEM,
            )
        } else {
            setDataAndType(pastaDoArquivo, android.provider.DocumentsContract.Document.MIME_TYPE_DIR)
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        sessoes.abrindoFluxoProprio()
        contexto.startActivity(abrir)
        // Toast, e não aviso na tela do app: fica visível por cima do gerenciador, onde o usuário está.
        if (soRaiz) android.widget.Toast.makeText(contexto, "Abra: $onde", android.widget.Toast.LENGTH_LONG).show()
    } catch (_: ActivityNotFoundException) {
        avisar("Nenhum gerenciador de arquivos abre pastas diretamente. Seus arquivos estão em: $onde")
    } catch (_: SecurityException) {
        avisar("O gerenciador de arquivos não aceitou abrir esta pasta. Seus arquivos estão em: $onde")
    }
}

/** Um arquivo vai por ACTION_SEND; vários, por ACTION_SEND_MULTIPLE, com leitura temporária só deles. */
internal fun compartilharMidias(contexto: Context, biblioteca: Biblioteca, itens: List<Midia>, avisar: (String) -> Unit) {
    val acessiveis = itens.filter { biblioteca.acessivel(it) }
    if (acessiveis.isEmpty()) {
        avisar(itens.firstOrNull()?.let { biblioteca.indisponibilidade.value[it.id] } ?: "O arquivo não está acessível agora.")
        return
    }
    try {
        val uris = acessiveis.map { biblioteca.uriParaOutroApp(it) }
        val tipos = acessiveis.map { it.mime }.distinct()
        val tipo = tipos.singleOrNull() ?: tipos.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
        val mensagem = (if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))).apply {
            type = tipo
            clipData = ClipData.newRawUri(acessiveis.first().nomeArquivo, uris.first()).also { clip ->
                uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        contexto.startActivity(Intent.createChooser(mensagem, if (uris.size == 1) "Compartilhar mídia" else "Compartilhar ${uris.size} mídias"))
    } catch (_: Exception) {
        avisar(if (acessiveis.size == 1) "Não foi possível compartilhar este arquivo." else "Não foi possível compartilhar estes arquivos.")
    }
}

/** Abre a rede no app dela, ou no navegador, para a pessoa achar o vídeo e voltar com o link. */
internal fun abrirPlataforma(contexto: Context, sessoes: Sessoes, origem: Origem, avisar: (String) -> Unit) {
    val endereco = if (origem == Origem.X) "https://x.com/" else "https://www.${origem.id}.com/"
    try {
        sessoes.abrindoFluxoProprio()
        contexto.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(endereco)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        avisar("Nenhum app ou navegador abre o ${origem.nome} neste aparelho.")
    }
}
