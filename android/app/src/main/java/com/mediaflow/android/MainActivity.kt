package com.mediaflow.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import com.mediaflow.android.biblioteca.Aparencia
import com.mediaflow.android.biblioteca.RecuperacaoEstado
import com.mediaflow.android.sistema.SessaoAtualizacao
import com.mediaflow.android.ui.Abertura
import com.mediaflow.android.ui.Aplicativo
import com.mediaflow.android.ui.ApresentacaoMediaFlow
import com.mediaflow.android.ui.Claro
import com.mediaflow.android.ui.Escuro
import com.mediaflow.android.ui.Tela
import com.mediaflow.android.ui.Tipografia

class MainActivity : ComponentActivity() {
    private val janelaEmFoco = MutableStateFlow(false)
    private val destino = MutableStateFlow<Tela?>(null)
    /** Mídia pedida pela ação "Tocar"/"Reproduzir" da notificação de concluído. */
    private val reproduzirPedido = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as MediaFlowApp
        val biblioteca = app.biblioteca
        val abertura = Abertura.instalar(this, recriada = savedInstanceState != null) { biblioteca.inicializada.value }
        super.onCreate(savedInstanceState)
        val estadoRecuperacao = ViewModelProvider(this)[RecuperacaoEstado::class.java]
        val sessaoAtualizacao = ViewModelProvider(this)[SessaoAtualizacao::class.java]
        enableEdgeToEdge()
        receberDestino(intent)
        setContent {
            val aparencia by biblioteca.aparencia.collectAsStateWithLifecycle()
            val aberta by abertura.collectAsStateWithLifecycle()
            LaunchedEffect(aparencia) { Abertura.aplicarTema(this@MainActivity, aparencia) }
            val escuro = aparencia == Aparencia.Escura ||
                (aparencia == Aparencia.Sistema && isSystemInDarkTheme())
            SideEffect {
                val barras = WindowCompat.getInsetsController(window, window.decorView)
                barras.isAppearanceLightStatusBars = !escuro
                barras.isAppearanceLightNavigationBars = !escuro
            }
            MaterialTheme(colorScheme = if (escuro) Escuro else Claro, typography = Tipografia) {
                val pedido by destino.collectAsStateWithLifecycle()
                val emFoco by janelaEmFoco.collectAsStateWithLifecycle()
                ApresentacaoMediaFlow(biblioteca, app.sessoes, aberta, sessaoAtualizacao, emFoco, sair = ::finish) { abrirSobre, abrirAtualizacao ->
                    val tocarPedido by reproduzirPedido.collectAsStateWithLifecycle()
                    Aplicativo(biblioteca, app.sessoes, aparencia, pedido, estadoRecuperacao, abrirSobre, abrirAtualizacao, tocarPedido, { reproduzirPedido.value = null }) { destino.value = null }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val biblioteca = (application as MediaFlowApp).biblioteca
        // Permissões e arquivos podem ter mudado fora do app (pasta revogada, cartão removido).
        biblioteca.revalidarAcessos()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        janelaEmFoco.value = hasFocus
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receberDestino(intent)
    }

    private fun receberDestino(intent: Intent?) {
        when (intent?.getStringExtra("destino")) {
            "Downloads" -> destino.value = Tela.Downloads
            "Biblioteca" -> destino.value = Tela.Biblioteca
        }
        intent?.removeExtra("destino")
        intent?.getStringExtra("reproduzir")?.let {
            reproduzirPedido.value = it
            intent.removeExtra("reproduzir")
        }
    }
}
