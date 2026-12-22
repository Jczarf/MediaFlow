package com.mediaflow.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.mediaflow.android.motor.linkCompartilhado

/**
 * Entrada do menu Compartilhar do Android. Não tem tela: tira o link do texto
 * recebido e o entrega à [MainActivity] que já existe. Assim o app não abre
 * uma segunda vez dentro da tarefa de quem compartilhou.
 */
class ReceberLink : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texto = if (intent?.action == Intent.ACTION_SEND) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                // Vazio: o texto não tinha link, e a tela explica.
                .putExtra("link", linkCompartilhado(texto).orEmpty()),
        )
        finish()
    }
}
