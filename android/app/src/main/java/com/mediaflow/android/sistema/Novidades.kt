package com.mediaflow.android.sistema

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.mediaflow.android.BuildConfig

/** A versão que trouxe as mudanças contadas em `FolhaDeNovidades`; correções depois dela não avisam de novo. */
private const val VersaoDasNovidades = 26
private const val PrazoDoAviso = 7 * 24 * 60 * 60 * 1_000L

/** Quem atualizou precisa saber o que mudou de lugar; quem acabou de instalar, não. Uma semana depois, já não é novidade. */
internal fun contarNovidades(vista: Int, instalada: Long, atualizada: Long, agora: Long): Boolean =
    vista < VersaoDasNovidades && atualizada > instalada && agora - atualizada in 0..PrazoDoAviso

internal class Novidades(contexto: Context, private val preferencias: SharedPreferences) {
    val porContar: Boolean = runCatching { contexto.packageManager.getPackageInfo(contexto.packageName, 0) }.getOrNull()
        ?.let { contarNovidades(preferencias.getInt("novidades_vistas", 0), it.firstInstallTime, it.lastUpdateTime, System.currentTimeMillis()) } == true

    fun vistas() = preferencias.edit { putInt("novidades_vistas", maxOf(VersaoDasNovidades, BuildConfig.VERSION_CODE)) }
}
