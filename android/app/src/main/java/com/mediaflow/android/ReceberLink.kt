package com.mediaflow.android

import android.app.Activity
import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import com.mediaflow.android.motor.linkCompartilhado

/** O nome que a pessoa disse ao Assistente; vazio é "toque música". */
internal const val ExtraNome = "nome"

/**
 * Entrada do menu Compartilhar e do Assistente ("toque Fulano no MediaFlow").
 * Não tem tela: tira do pedido o link ou o nome e o entrega à [MainActivity]
 * que já existe. Assim o app não abre uma segunda vez dentro da tarefa de quem
 * o chamou.
 */
class ReceberLink : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val abrir = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) abrir.putExtra(ExtraNome, intent.getStringExtra(SearchManager.QUERY).orEmpty().trim().take(200))
        else {
            val texto = if (intent?.action == Intent.ACTION_SEND) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
            // Vazio: o texto não tinha link, e a tela explica.
            abrir.putExtra("link", linkCompartilhado(texto).orEmpty())
        }
        startActivity(abrir)
        finish()
    }
}
