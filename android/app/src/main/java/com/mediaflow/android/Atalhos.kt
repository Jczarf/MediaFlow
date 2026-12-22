package com.mediaflow.android

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** O que o app faz ao abrir por um atalho do ícone ou pelo bloco dos ajustes rápidos. */
internal enum class Pedido { Colar, Musica }

internal const val ExtraPedido = "pedido"

/**
 * Toda entrada de fora: atalho, notificação, widget e menu Compartilhar. Sem
 * estas marcas, um pedido parecido com o que abriu o app (os extras não contam)
 * só o traz para a frente, na tela em que estava, e sobre um vídeo surgiria
 * uma segunda tela principal.
 */
internal fun abrirApp(contexto: Context): Intent = Intent(contexto, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal fun abrirCom(contexto: Context, pedido: Pedido): Intent = abrirApp(contexto).putExtra(ExtraPedido, pedido.name)

/** Atalhos ao segurar o ícone do app. Criados pelo código para valer em qualquer identificador de pacote. */
internal fun publicarAtalhos(contexto: Context) {
    fun atalho(id: String, nome: String, icone: Int, abrir: Intent, ordem: Int) =
        ShortcutInfoCompat.Builder(contexto, id).setShortLabel(nome).setIcon(IconCompat.createWithResource(contexto, icone)).setIntent(abrir).setRank(ordem).build()
    // O aparelho pode recusar por excesso de pedidos; o app funciona igual sem eles.
    runCatching {
        ShortcutManagerCompat.setDynamicShortcuts(contexto, listOf(
            atalho("colar", "Baixar link copiado", R.drawable.atalho_colar, abrirCom(contexto, Pedido.Colar), 0),
            atalho("musica", "Continuar a música", R.drawable.atalho_musica, abrirCom(contexto, Pedido.Musica), 1),
            atalho("biblioteca", "Biblioteca", R.drawable.atalho_biblioteca, abrirApp(contexto).putExtra("destino", "Biblioteca"), 2),
        ))
    }
}

/** Bloco dos ajustes rápidos: abre o app já consultando o link que a pessoa copiou. */
class BlocoColar : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        // Uma ação, não um estado de ligado e desligado.
        qsTile?.apply { state = Tile.STATE_INACTIVE; if (Build.VERSION.SDK_INT >= 29) subtitle = "O que foi copiado"; updateTile() }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::abrir) else abrir()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun abrir() {
        val pedido = abrirCom(this, Pedido.Colar)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 7, pedido, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(pedido)
    }
}
