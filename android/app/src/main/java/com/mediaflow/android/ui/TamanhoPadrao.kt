package com.mediaflow.android.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/** Telas de fábrica ficam nesta faixa, do celular pequeno ao tablet grande, em dp do lado menor. */
private val LarguraPlausivel = 320..1_400

/** A partir daqui é tablet ou dobrável aberto. */
private const val LarguraDeTablet = 600

/**
 * O app tem um tamanho só: letra, negrito e "tamanho da exibição" escolhidos no
 * aparelho não mudam o desenho das telas. Vale para a janela inteira, com as
 * folhas e os diálogos; as notificações, que são do Android, seguem o sistema.
 */
internal fun Context.comTamanhoPadrao(): Context = createConfigurationContext(Configuration().apply {
    fontScale = 1f
    if (Build.VERSION.SDK_INT >= 31) fontWeightAdjustment = 0
    densityDpi = dpiPadraoDaTela(this@comTamanhoPadrao)
})

@Suppress("DEPRECATION")
private fun dpiPadraoDaTela(contexto: Context): Int {
    val atual = contexto.resources.configuration.densityDpi
    val tela = ContextCompat.getDisplayOrDefault(contexto)
    // O DPI de fábrica é o da tela do aparelho; num monitor externo, vale o que o sistema calculou.
    if (tela.displayId != Display.DEFAULT_DISPLAY) return atual
    val emUso = DisplayMetrics().also(tela::getRealMetrics)
    return dpiPadrao(
        DisplayMetrics.DENSITY_DEVICE_STABLE, tela.supportedModes.maxOfOrNull { minOf(it.physicalWidth, it.physicalHeight) } ?: 0,
        minOf(emUso.widthPixels, emUso.heightPixels), atual,
    )
}

/**
 * DPI que o aparelho teria sem ajuste nenhum. O [deFabrica] vale na resolução máxima ([ladoDeFabrica], o menor
 * lado em pixels); quem baixa a resolução da tela tem menos pixels no mesmo espaço, e o DPI cai junto. Se a
 * conta der uma tela que não existe, fica o [atual].
 */
internal fun dpiPadrao(deFabrica: Int, ladoDeFabrica: Int, ladoEmUso: Int, atual: Int): Int {
    if (deFabrica <= 0 || ladoDeFabrica <= 0 || ladoEmUso <= 0) return atual
    val dpi = (deFabrica.toFloat() * ladoEmUso / ladoDeFabrica).roundToInt()
    return if (dpi > 0 && ladoEmUso * DisplayMetrics.DENSITY_DEFAULT / dpi in LarguraPlausivel) dpi else atual
}

/** No celular o app fica em pé; tablet e dobrável aberto continuam girando. Chamar depois de [comTamanhoPadrao]. */
@SuppressLint("SourceLockedOrientationActivity")
@Suppress("DEPRECATION")
internal fun Activity.manterEmPe() {
    val medidas = DisplayMetrics().also(ContextCompat.getDisplayOrDefault(this)::getRealMetrics)
    val largura = minOf(medidas.widthPixels, medidas.heightPixels) * DisplayMetrics.DENSITY_DEFAULT / resources.configuration.densityDpi
    if (largura < LarguraDeTablet) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
}
