package com.mediaflow.android

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.sistema.CanalDownloads
import com.mediaflow.android.sistema.criarCanalDownloads
import com.mediaflow.android.ui.tamanho

/**
 * Serviço em primeiro plano (`dataSync`) que mantém a fila rodando com o app
 * em segundo plano. Não é reiniciado pelo sistema (`START_NOT_STICKY`): tarefas
 * pendentes recomeçam quando o app é aberto de novo, e a que estava em
 * andamento fica interrompida para nova tentativa.
 */
class ServicoFila : Service() {
    private val sessao = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val biblioteca get() = (application as MediaFlowApp).biblioteca
    private val notificacoes get() = getSystemService(NotificationManager::class.java)
    private var fila: Job? = null
    private var ultimoInicio = 0

    /**
     * O serviço em primeiro plano não impede o processador de dormir com a tela apagada, e a conversão é só
     * processador: sem isto ela pararia até alguém ligar a tela. Vale só com a fila rodando.
     */
    private val acordado by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MediaFlow:fila")
            .apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        criarCanalDownloads(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val aceito = biblioteca.apresentacao.aceito.value
        ultimoInicio = startId
        val ativa = if (aceito) biblioteca.midias.value.firstOrNull { it.estado.ativo } else null
        val tipo = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, ID, notificacao(listOfNotNull(ativa), aguardandoAceite = !aceito), tipo)
        } catch (erro: RuntimeException) {
            // A partir do Android 12 o sistema pode recusar (app em segundo plano,
            // limite diário do tipo dataSync no Android 15).
            if (fila?.isActive != true) {
                if (aceito) biblioteca.servicoRecusado("O Android não permitiu iniciar a transferência agora. Abra o app e tente novamente.")
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        // O Android exige a promoção após startForegroundService, mesmo se
        // o serviço recusar a fila. Remova a notificação antes de iniciar trabalho.
        if (!aceito) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (fila?.isActive != true) {
            fila = sessao.launch {
                val acompanhamento = launch {
                    var andamento: Set<String>? = null
                    var ultimo = 0L
                    biblioteca.midias.collectLatest { midias ->
                        // Concluídos com o app fora de cena: aviso próprio, com tocar ou reproduzir.
                        val antes = andamento
                        andamento = midias.filter { it.estado.ativo }.mapTo(HashSet()) { it.id }
                        if (antes != null && !(application as MediaFlowApp).sessoes.emPrimeiroPlano) {
                            midias.filter { it.id in antes && it.estado == Estado.Disponivel }.forEach { avisarConcluido(it, midias) }
                        }
                        // O Android descarta o que passa de cinco atualizações por segundo, e a última, que fica à vista, poderia se perder.
                        delay((ultimo + IntervaloDoAvisoMs - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                        ultimo = SystemClock.elapsedRealtime()
                        notificacoes.notify(ID, notificacao(midias.filter { it.estado.ativo }, espera = midias.firstOrNull { it.estado == Estado.Pendente && it.erro.isNotBlank() }?.erro))
                    }
                }
                try {
                    acordado.acquire(LimiteAcordadoMs)
                    biblioteca.executarFila()
                } finally {
                    if (acordado.isHeld) acordado.release()
                    acompanhamento.cancel()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    // Um pedido de início que chegou depois deste não é descartado.
                    stopSelf(ultimoInicio)
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Fim do tempo permitido ao tipo dataSync (Android 15+). O serviço precisa parar em segundos. */
    @RequiresApi(35)
    override fun onTimeout(startId: Int, fgsType: Int) {
        fila?.cancel()
        biblioteca.interromper()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        biblioteca.interromper()
        sessao.cancel()
        super.onDestroy()
    }

    private fun notificacao(ativas: List<Midia>, aguardandoAceite: Boolean = false, espera: String? = null): Notification {
        val midia = ativas.firstOrNull()
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("destino", "Downloads"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Com várias, a barra soma as que já têm tamanho.
        val progresso = ativas.mapNotNull { it.transferencia.progresso }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.icone_notificacao)
            .setContentTitle(if (ativas.size > 1) "${ativas.size} downloads em andamento" else midia?.titulo ?: "MediaFlow")
            .setForegroundServiceBehavior(if (aguardandoAceite) NotificationCompat.FOREGROUND_SERVICE_DEFERRED
                else NotificationCompat.FOREGROUND_SERVICE_DEFAULT)
            .setContentText(
                when {
                    aguardandoAceite -> "Fila aguardando aceite dos termos"
                    midia == null -> espera ?: "Preparando downloads"
                    ativas.size > 1 -> ativas.joinToString(" · ") { it.titulo }
                    // Contexto da playlist: a tarefa ativa e a posição do vídeo nela.
                    midia.grupo.isNotBlank() -> "${midia.estado.rotulo} · ${midia.grupoTitulo} · item ${midia.posicao}"
                    else -> midia.estado.rotulo
                }
            )
            .setProgress(100, ((progresso ?: 0f) * 100).toInt(), progresso == null)
            .setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(abrir).build()
    }

    /**
     * Download concluído com o app fora de cena. Um aviso por mídia; numa
     * playlist, um só aviso do grupo, atualizado a cada item ("8 de 24").
     * Tocar no aviso abre a Biblioteca; a ação toca o áudio ou abre o vídeo.
     */
    private fun avisarConcluido(midia: Midia, midias: List<Midia>) {
        val chave = chaveAvisoConcluido(midia)
        val abrir = PendingIntent.getActivity(
            this, IdConcluido, intentAvisoConcluido(this, chave).putExtra("destino", "Biblioteca"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val construtor = NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.icone_notificacao)
            .setAutoCancel(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(abrir)
        if (midia.grupo.isNotBlank()) {
            val itens = midias.filter { it.grupo == midia.grupo }
            val prontos = itens.count { it.estado == Estado.Disponivel }
            construtor.setContentTitle("Playlist: ${midia.grupoTitulo.ifBlank { "Playlist" }}")
                .setContentText("$prontos de ${itens.size} concluídos")
        } else {
            val reproduzir = PendingIntent.getActivity(
                this, IdConcluido, intentAvisoConcluido(this, chave, reproduzir = true)
                    .putExtra("reproduzir", midia.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            construtor.setContentTitle(midia.titulo)
                .setContentText(listOf("Download concluído", tamanho(midia.tamanho).takeIf { midia.tamanho > 0 }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "))
                .addAction(0, if (midia.audio) "Tocar" else "Reproduzir", reproduzir)
        }
        notificacoes.notify(chave, IdConcluido, construtor.build())
    }

    private companion object {
        const val IdConcluido = 0x10000
        const val CANAL = CanalDownloads
        const val ID = 21
        const val IntervaloDoAvisoMs = 500L

        /** O mesmo teto que o Android 15 dá ao serviço (6 h por dia): nunca fica preso se algo falhar. */
        const val LimiteAcordadoMs = 6 * 60 * 60 * 1000L
    }
}

internal fun chaveAvisoConcluido(midia: Midia): String =
    if (midia.grupo.isBlank()) "midia:${midia.id}" else "playlist:${midia.grupo}"

internal fun intentAvisoConcluido(contexto: android.content.Context, chave: String, reproduzir: Boolean = false): Intent =
    Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).apply {
        data = Uri.Builder().scheme("mediaflow").authority("concluido")
            .appendPath(chave).appendPath(if (reproduzir) "reproduzir" else "biblioteca").build()
    }
