package com.mediaflow.android

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import java.io.File
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.reproducao.GuardaDaFila
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.tomDominante

/** O que o widget mostra. Sem [midia], ele convida a baixar o link copiado. */
internal class FaixaDoWidget(val midia: Midia?, val tocando: Boolean, val temProxima: Boolean)

/**
 * Música na tela inicial. Com o app fechado, mostra a fila guardada e retoma
 * dela; tocando, o serviço o atualiza a cada mudança.
 */
class WidgetMusica : AppWidgetProvider() {
    override fun onUpdate(contexto: Context, gerente: AppWidgetManager, ids: IntArray) {
        (contexto.applicationContext as MediaFlowApp).redesenharWidget?.let { it(); return }
        // A capa e os registros saem do disco: fora da linha principal, com o receptor à espera.
        val pendente = goAsync()
        Thread {
            try { gerente.updateAppWidget(ids, desenharWidget(contexto, faixaGuardada(contexto))) } finally { pendente.finish() }
        }.start()
    }

    internal companion object {
        /** Nada acontece sem um widget na tela inicial. */
        fun atualizar(contexto: Context, faixa: FaixaDoWidget) {
            val gerente = AppWidgetManager.getInstance(contexto) ?: return
            val ids = gerente.getAppWidgetIds(ComponentName(contexto, WidgetMusica::class.java))
            if (ids.isNotEmpty()) gerente.updateAppWidget(ids, desenharWidget(contexto, faixa))
        }

        fun podePedir(contexto: Context) = AppWidgetManager.getInstance(contexto)?.isRequestPinAppWidgetSupported == true

        /** O Android pergunta à pessoa e escolhe o lugar. */
        fun pedir(contexto: Context) { AppWidgetManager.getInstance(contexto)?.requestPinAppWidget(ComponentName(contexto, WidgetMusica::class.java), null, null) }

        private fun faixaGuardada(contexto: Context): FaixaDoWidget {
            val app = contexto.applicationContext as MediaFlowApp
            val porId = app.biblioteca.midias.value.associateBy { it.id }
            val fila = GuardaDaFila(File(app.filesDir, "fila-musica.json")).ler()?.semAusentes { it in porId }
            return FaixaDoWidget(fila?.let { porId[it.ids[it.indice]] }, tocando = false, temProxima = fila != null && fila.indice < fila.ids.lastIndex)
        }
    }
}

private const val LadoDaCapa = 192

@OptIn(UnstableApi::class)
internal fun desenharWidget(contexto: Context, faixa: FaixaDoWidget): RemoteViews {
    val visao = RemoteViews(contexto.packageName, R.layout.widget_musica)
    fun abrir(codigo: Int, pedido: Intent) = PendingIntent.getActivity(contexto, codigo, pedido, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val midia = faixa.midia
    if (midia == null) {
        visao.setInt(R.id.widget_fundo, "setColorFilter", VermelhoMarca.toArgb())
        visao.setImageViewResource(R.id.widget_capa, R.drawable.icone_notificacao)
        visao.setTextViewText(R.id.widget_titulo, "MediaFlow")
        visao.setTextViewText(R.id.widget_autor, "Baixar link copiado")
        visao.setViewVisibility(R.id.widget_tocar, View.GONE)
        visao.setViewVisibility(R.id.widget_proxima, View.GONE)
        visao.setOnClickPendingIntent(R.id.widget_raiz, abrir(11, abrirCom(contexto, Pedido.Colar)))
        return visao
    }
    val imagem = (contexto.applicationContext as MediaFlowApp).biblioteca.miniatura(midia).takeIf { it.isFile }?.let { lerCapa(it) }
    visao.setInt(R.id.widget_fundo, "setColorFilter", (imagem?.let(::tomDe) ?: VermelhoMarca).toArgb())
    if (imagem != null) visao.setImageViewBitmap(R.id.widget_capa, arredondar(imagem)) else visao.setImageViewResource(R.id.widget_capa, R.drawable.icone_notificacao)
    visao.setTextViewText(R.id.widget_titulo, midia.titulo)
    visao.setTextViewText(R.id.widget_autor, midia.autor.ifBlank { midia.origemConhecida?.nome ?: "Arquivo local" })
    visao.setViewVisibility(R.id.widget_tocar, View.VISIBLE)
    visao.setViewVisibility(R.id.widget_proxima, if (faixa.temProxima) View.VISIBLE else View.GONE)
    visao.setImageViewResource(R.id.widget_tocar, if (faixa.tocando) R.drawable.widget_pausa else R.drawable.widget_tocar)
    visao.setContentDescription(R.id.widget_tocar, if (faixa.tocando) "Pausar" else "Tocar")
    visao.setOnClickPendingIntent(R.id.widget_raiz, abrir(12, Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("destino", "Biblioteca")))
    // Tocar pode ter de acordar o app: vai pelo receptor, que sabe pôr o serviço em primeiro plano.
    visao.setOnClickPendingIntent(R.id.widget_tocar, if (faixa.tocando) aoServico(contexto, KeyEvent.KEYCODE_MEDIA_PAUSE) else PendingIntent.getBroadcast(
        contexto, KeyEvent.KEYCODE_MEDIA_PLAY, tecla(KeyEvent.KEYCODE_MEDIA_PLAY).setClass(contexto, MediaButtonReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    ))
    visao.setOnClickPendingIntent(R.id.widget_proxima, aoServico(contexto, KeyEvent.KEYCODE_MEDIA_NEXT))
    return visao
}

private fun tecla(codigo: Int) = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, codigo))

private fun aoServico(contexto: Context, codigo: Int): PendingIntent = PendingIntent.getService(
    contexto, codigo, tecla(codigo).setClass(contexto, ServicoMusica::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** Pequena de propósito: o Android limita o que um widget carrega. */
private fun lerCapa(arquivo: File): Bitmap? {
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(arquivo.path, medidas)
    val menor = minOf(medidas.outWidth, medidas.outHeight)
    if (menor <= 0) return null
    return BitmapFactory.decodeFile(arquivo.path, BitmapFactory.Options().apply { inSampleSize = (menor / LadoDaCapa).coerceAtLeast(1) })
}

private fun tomDe(imagem: Bitmap) = Bitmap.createScaledBitmap(imagem, 24, 24, true).let { p ->
    tomDominante(IntArray(24 * 24).also { p.getPixels(it, 0, 24, 0, 0, 24, 24) })
}

/** O meio da capa, num quadrado de cantos redondos. */
private fun arredondar(imagem: Bitmap): Bitmap {
    val saida = Bitmap.createBitmap(LadoDaCapa, LadoDaCapa, Bitmap.Config.ARGB_8888)
    val escala = LadoDaCapa.toFloat() / minOf(imagem.width, imagem.height)
    val tinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(imagem, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(escala, escala); postTranslate((LadoDaCapa - imagem.width * escala) / 2, (LadoDaCapa - imagem.height * escala) / 2) })
        }
    }
    val canto = LadoDaCapa * .17f
    Canvas(saida).drawRoundRect(RectF(0f, 0f, LadoDaCapa.toFloat(), LadoDaCapa.toFloat()), canto, canto, tinta)
    return saida
}
