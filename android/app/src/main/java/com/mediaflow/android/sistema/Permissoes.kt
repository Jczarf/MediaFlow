package com.mediaflow.android.sistema

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mediaflow.android.armazenamento.Acesso

internal const val CanalDownloads = "downloads"

/** O canal existe desde a abertura, para o estado dele poder ser conferido antes do primeiro download. */
internal fun criarCanalDownloads(contexto: Context) {
    contexto.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CanalDownloads, "Downloads do MediaFlow", NotificationManager.IMPORTANCE_LOW),
    )
}

/**
 * Situação real das notificações de downloads:
 * - Android 13+: sem `POST_NOTIFICATIONS`, "Não autorizado";
 * - notificações do app ou o canal de downloads desligados nas configurações
 *   do Android: "Desativado nas configurações do Android" (no Android 8 a 12
 *   é o único jeito de não haver notificações).
 * Os controles de música não dependem disso: a sessão de mídia tem exceção
 * própria no Android 13+.
 */
internal fun estadoNotificacoes(contexto: Context): Acesso {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return Acesso.NaoAutorizado
    if (!NotificationManagerCompat.from(contexto).areNotificationsEnabled()) return Acesso.Desativado
    val canal = contexto.getSystemService(NotificationManager::class.java).getNotificationChannel(CanalDownloads)
    if (canal != null && canal.importance == NotificationManager.IMPORTANCE_NONE) return Acesso.Desativado
    return Acesso.Autorizado
}

/** Tela oficial do Android para as notificações do app (ou só do canal de downloads, quando é ele que está desligado). */
internal fun configuracoesDeNotificacoes(contexto: Context): Intent {
    val canalDesligado = NotificationManagerCompat.from(contexto).areNotificationsEnabled() &&
        contexto.getSystemService(NotificationManager::class.java).getNotificationChannel(CanalDownloads)
            ?.importance == NotificationManager.IMPORTANCE_NONE
    return if (canalDesligado) {
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, contexto.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, CanalDownloads)
    } else {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, contexto.packageName)
    }
}

internal fun configuracoesDoApp(contexto: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", contexto.packageName, null))

/**
 * Depois de um pedido negado, o Android pode não mostrar mais a janela de
 * permissão. Não há API que diga isso diretamente, e
 * `shouldShowRequestPermissionRationale` sozinho não basta (é `false` tanto
 * antes do primeiro pedido quanto depois de uma recusa definitiva). A
 * conclusão combina o valor antes e depois do pedido e quantos pedidos já
 * houve:
 * - recusa com justificativa antes e sem depois: o sistema não vai mais perguntar;
 * - primeira janela fechada sem decisão: continua podendo perguntar;
 * - sem justificativa antes e depois, a partir do segundo pedido: tratado
 *   como bloqueado (a saída é abrir as configurações, que sempre funciona).
 */
internal fun pedidoBloqueadoPeloSistema(concedida: Boolean, justificativaAntes: Boolean, justificativaDepois: Boolean, pedidos: Int): Boolean =
    !concedida && !justificativaDepois && (justificativaAntes || pedidos >= 2)

/** Solicita espontaneamente uma única vez por instalação; novas tentativas são explícitas. */
internal fun pedirNotificacoesNaAbertura(pedirAoSistema: Boolean, pedidos: Int): Boolean =
    pedirAoSistema && pedidos == 0

/**
 * Sessões em primeiro plano. Uma sessão nova começa quando o app volta a ficar
 * visível depois de ter saído de cena; não contam a recriação da atividade
 * (rotação, tema) nem a volta de um fluxo que o próprio MediaFlow abriu
 * (seletor de pastas, configurações do Android).
 */
internal class Sessoes : Application.ActivityLifecycleCallbacks {
    private val atual = MutableStateFlow(0)
    val sessao = atual.asStateFlow()
    private var visiveis = 0
    private var recriando = false
    private val fluxoProprio = MutableStateFlow(false)
    val emFluxoProprio = fluxoProprio.asStateFlow()

    /** Sessão em que os pedidos de abertura (notificações, pasta) já foram feitos. */
    var configuracaoApresentada by mutableIntStateOf(-1)
    var sobreConcluido = -1

    /** Chamado antes de abrir o seletor de pastas ou as configurações do Android. */
    fun abrindoFluxoProprio() {
        fluxoProprio.value = true
    }

    /** A janela de permissão não tira o app de cena: ao receber o resultado, o fluxo terminou. */
    fun fluxoProprioConcluido() {
        if (visiveis > 0) fluxoProprio.value = false
    }

    /** Alguma tela do app está visível agora (a notificação de concluído fica para quando não está). */
    val emPrimeiroPlano get() = visiveis > 0

    override fun onActivityStarted(activity: Activity) {
        if (visiveis++ > 0) return
        when {
            recriando -> recriando = false
            fluxoProprio.value -> fluxoProprio.value = false
            else -> atual.value++
        }
    }

    override fun onActivityStopped(activity: Activity) {
        visiveis--
        if (activity.isChangingConfigurations) recriando = true
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        // O Android também pode restaurar esta Activity depois de encerrar o processo em segundo plano.
        if (atual.value != 0 || savedInstanceState == null) return
        val anterior = savedInstanceState.getInt(SessaoSalva)
        if (anterior == 0) return
        sobreConcluido = savedInstanceState.getInt(SobreSalvo, -1)
        configuracaoApresentada = savedInstanceState.getInt(ConfiguracaoSalva, -1)
        atual.value = anterior
        recriando = true
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        outState.putInt(SessaoSalva, atual.value)
        outState.putInt(SobreSalvo, sobreConcluido)
        outState.putInt(ConfiguracaoSalva, configuracaoApresentada)
    }

    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private companion object {
        const val SessaoSalva = "mediaflow.apresentacao.sessao"
        const val SobreSalvo = "mediaflow.apresentacao.sobreConcluido"
        const val ConfiguracaoSalva = "mediaflow.apresentacao.configuracaoApresentada"
    }
}
