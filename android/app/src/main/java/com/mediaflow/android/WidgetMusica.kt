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
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import java.io.File
import kotlin.random.Random
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.tempoTotal
import com.mediaflow.android.reproducao.FilaGuardada
import com.mediaflow.android.reproducao.GuardaDaFila
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.tomDominante

/** O que o widget mostra: a faixa; sem ela, as [musicas] da biblioteca, prontas para tocar; sem nenhuma, o convite para baixar. */
internal class FaixaDoWidget(val midia: Midia?, val tocando: Boolean, val temProxima: Boolean, val musicas: List<Midia> = emptyList())

/** O que toca quando não há fila, pelo widget ou pelo atalho, na ordem em que a Biblioteca abre. */
internal fun musicasProntas(biblioteca: Biblioteca): List<Midia> =
    biblioteca.midias.value.filter { it.audio && biblioteca.acessivel(it) }.sortedByDescending { it.concluido }

/** A biblioteca inteira como fila: downloads novos entram no fim, como em "Tocar tudo". */
internal fun filaInteira(musicas: List<String>, aleatorio: Boolean, acaso: Random = Random): FilaGuardada? = if (musicas.isEmpty()) null
    else if (aleatorio) FilaGuardada(musicas.shuffled(acaso), 0, 0, acompanha = true, aleatorio = true, original = musicas)
    else FilaGuardada(musicas, 0, 0, acompanha = true)

/**
 * Música na tela inicial. Com o app fechado, mostra a fila guardada e retoma
 * dela; tocando, o serviço o atualiza a cada mudança.
 */
class WidgetMusica : AppWidgetProvider() {
    @OptIn(UnstableApi::class)
    override fun onReceive(contexto: Context, pedido: Intent) {
        if (pedido.action != AcaoTocarTudo) { super.onReceive(contexto, pedido); return }
        val app = contexto.applicationContext as MediaFlowApp
        val fila = filaInteira(musicasProntas(app.biblioteca).map { it.id }, pedido.getBooleanExtra("aleatorio", false)) ?: return
        app.filaPedida = fila
        app.receberFila?.invoke()
        // Daqui em diante é o "tocar" de sempre: o receptor do Media3 põe o serviço em primeiro plano.
        MediaButtonReceiver().onReceive(contexto, tecla(KeyEvent.KEYCODE_MEDIA_PLAY))
    }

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

        /** Com a música fechada: a fila guardada ou, sem ela, a biblioteca. */
        fun atualizarGuardada(contexto: Context) {
            val gerente = AppWidgetManager.getInstance(contexto) ?: return
            if (gerente.getAppWidgetIds(ComponentName(contexto, WidgetMusica::class.java)).isNotEmpty()) atualizar(contexto, faixaGuardada(contexto))
        }

        fun podePedir(contexto: Context) = AppWidgetManager.getInstance(contexto)?.isRequestPinAppWidgetSupported == true

        /** O Android pergunta à pessoa e escolhe o lugar. A prévia é o próprio widget, como ele vai ficar. */
        fun pedir(contexto: Context) {
            val gerente = AppWidgetManager.getInstance(contexto) ?: return
            Thread {
                val previa = Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, desenharWidget(contexto, faixaGuardada(contexto))) }
                // O Android recusa o pedido de quem já saiu da tela.
                try { gerente.requestPinAppWidget(ComponentName(contexto, WidgetMusica::class.java), previa, null) } catch (_: IllegalStateException) {}
            }.start()
        }

        private fun faixaGuardada(contexto: Context): FaixaDoWidget {
            val app = contexto.applicationContext as MediaFlowApp
            val porId = app.biblioteca.midias.value.associateBy { it.id }
            val fila = GuardaDaFila(File(app.filesDir, "fila-musica.json")).ler()?.semAusentes { it in porId }
            return FaixaDoWidget(fila?.let { porId[it.ids[it.indice]] }, tocando = false, temProxima = fila != null && fila.indice < fila.ids.lastIndex, musicasProntas(app.biblioteca))
        }
    }
}

private const val LadoDaCapa = 192
private const val AcaoTocarTudo = "com.mediaflow.android.TOCAR_TUDO"

@OptIn(UnstableApi::class)
internal fun desenharWidget(contexto: Context, faixa: FaixaDoWidget): RemoteViews {
    val visao = RemoteViews(contexto.packageName, R.layout.widget_musica)
    fun abrir(codigo: Int, pedido: Intent) = PendingIntent.getActivity(contexto, codigo, pedido, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val midia = faixa.midia
    fun pintar(capaDe: Midia, tomDaCapa: Boolean = true) {
        val imagem = (contexto.applicationContext as MediaFlowApp).biblioteca.miniatura(capaDe).takeIf { it.isFile }?.let { lerCapa(it) }
        visao.setInt(R.id.widget_fundo, "setColorFilter", (imagem?.takeIf { tomDaCapa }?.let(::tomDe) ?: VermelhoMarca).toArgb())
        if (imagem != null) visao.setImageViewBitmap(R.id.widget_capa, arredondar(imagem)) else visao.setImageViewResource(R.id.widget_capa, R.drawable.widget_capa_previa)
    }
    val naBiblioteca = abrir(12, abrirApp(contexto).putExtra("destino", "Biblioteca"))
    if (midia == null && faixa.musicas.isNotEmpty()) {
        fun tocarTudo(codigo: Int, aleatorio: Boolean) = PendingIntent.getBroadcast(
            contexto, codigo, Intent(contexto, WidgetMusica::class.java).setAction(AcaoTocarTudo).putExtra("aleatorio", aleatorio), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // A biblioteca não é uma faixa: a capa é da mais recente, e a cor, a da marca.
        pintar(faixa.musicas.first(), tomDaCapa = false)
        visao.setTextViewText(R.id.widget_titulo, "Suas músicas")
        visao.setTextViewText(R.id.widget_autor, listOf(if (faixa.musicas.size == 1) "1 faixa" else "${faixa.musicas.size} faixas", tempoTotal(faixa.musicas)).filter { it.isNotEmpty() }.joinToString(", "))
        visao.setViewVisibility(R.id.widget_tocar, View.VISIBLE)
        visao.setImageViewResource(R.id.widget_tocar, R.drawable.widget_tocar)
        visao.setContentDescription(R.id.widget_tocar, "Tocar suas músicas")
        visao.setOnClickPendingIntent(R.id.widget_tocar, tocarTudo(13, false))
        visao.setViewVisibility(R.id.widget_proxima, if (faixa.musicas.size > 1) View.VISIBLE else View.GONE)
        visao.setImageViewResource(R.id.widget_proxima, R.drawable.widget_aleatorio)
        visao.setContentDescription(R.id.widget_proxima, "Tocar em ordem aleatória")
        visao.setOnClickPendingIntent(R.id.widget_proxima, tocarTudo(14, true))
        visao.setOnClickPendingIntent(R.id.widget_raiz, naBiblioteca)
        return visao
    }
    if (midia == null) {
        visao.setInt(R.id.widget_fundo, "setColorFilter", VermelhoMarca.toArgb())
        visao.setImageViewResource(R.id.widget_capa, R.drawable.widget_capa_previa)
        visao.setTextViewText(R.id.widget_titulo, "MediaFlow")
        visao.setTextViewText(R.id.widget_autor, "Baixar link copiado")
        val colar = abrir(11, abrirCom(contexto, Pedido.Colar))
        visao.setViewVisibility(R.id.widget_tocar, View.VISIBLE)
        visao.setImageViewResource(R.id.widget_tocar, R.drawable.bloco_colar)
        visao.setContentDescription(R.id.widget_tocar, "Baixar link copiado")
        visao.setOnClickPendingIntent(R.id.widget_tocar, colar)
        visao.setViewVisibility(R.id.widget_proxima, View.GONE)
        visao.setOnClickPendingIntent(R.id.widget_raiz, colar)
        return visao
    }
    pintar(midia)
    visao.setTextViewText(R.id.widget_titulo, midia.titulo)
    visao.setTextViewText(R.id.widget_autor, midia.autor.ifBlank { midia.origemConhecida?.nome ?: "Arquivo local" })
    visao.setViewVisibility(R.id.widget_tocar, View.VISIBLE)
    visao.setViewVisibility(R.id.widget_proxima, if (faixa.temProxima) View.VISIBLE else View.GONE)
    visao.setImageViewResource(R.id.widget_tocar, if (faixa.tocando) R.drawable.widget_pausa else R.drawable.widget_tocar)
    visao.setContentDescription(R.id.widget_tocar, if (faixa.tocando) "Pausar" else "Tocar")
    visao.setOnClickPendingIntent(R.id.widget_raiz, naBiblioteca)
    // Tocar pode ter de acordar o app: vai pelo receptor, que sabe pôr o serviço em primeiro plano.
    visao.setOnClickPendingIntent(R.id.widget_tocar, if (faixa.tocando) aoServico(contexto, KeyEvent.KEYCODE_MEDIA_PAUSE) else PendingIntent.getBroadcast(
        contexto, KeyEvent.KEYCODE_MEDIA_PLAY, tecla(KeyEvent.KEYCODE_MEDIA_PLAY).setClass(contexto, MediaButtonReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    ))
    visao.setImageViewResource(R.id.widget_proxima, R.drawable.widget_proxima)
    visao.setContentDescription(R.id.widget_proxima, "Próxima faixa")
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
