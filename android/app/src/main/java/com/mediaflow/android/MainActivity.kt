package com.mediaflow.android

import com.mediaflow.android.ui.LocalTemaEscuro
import com.mediaflow.android.ui.CorDoRelogio
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Aparencia
import com.mediaflow.android.biblioteca.RecuperacaoEstado
import com.mediaflow.android.reproducao.SessaoReproducao
import com.mediaflow.android.sistema.SessaoAtualizacao
import com.mediaflow.android.ui.Abertura
import com.mediaflow.android.ui.Aplicativo
import com.mediaflow.android.ui.ApresentacaoMediaFlow
import com.mediaflow.android.ui.Claro
import com.mediaflow.android.ui.Escuro
import com.mediaflow.android.ui.Formas
import com.mediaflow.android.ui.Tela
import com.mediaflow.android.ui.Tipografia
import com.mediaflow.android.ui.comTamanhoPadrao
import com.mediaflow.android.ui.manterEmPe

class MainActivity : ComponentActivity() {
    private val janelaEmFoco = MutableStateFlow(false)
    private val destino = MutableStateFlow<Tela?>(null)
    /** Mídia pedida pela ação "Tocar"/"Reproduzir" da notificação de concluído. */
    private val reproduzirPedido = MutableStateFlow<String?>(null)

    /** Link vindo do menu Compartilhar ([ReceberLink]); vazio quando o texto não tinha nenhum. */
    private val linkPedido = MutableStateFlow<String?>(null)

    /** Atalho do ícone ou bloco dos ajustes rápidos ([Atalhos]). */
    private val pedidoRapido = MutableStateFlow<Pedido?>(null)

    /** O que a pessoa pediu ao Assistente para tocar; vazio é "toque música". */
    private val nomePedido = MutableStateFlow<String?>(null)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.comTamanhoPadrao())

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as MediaFlowApp
        val biblioteca = app.biblioteca
        val abertura = Abertura.instalar(this, recriada = savedInstanceState != null) { biblioteca.inicializada.value }
        super.onCreate(savedInstanceState)
        val estadoRecuperacao = ViewModelProvider(this)[RecuperacaoEstado::class.java]
        val sessaoAtualizacao = ViewModelProvider(this)[SessaoAtualizacao::class.java]
        val reprodutor = ViewModelProvider(this)[SessaoReproducao::class.java].reprodutor
        enableEdgeToEdge()
        manterEmPe()
        pedirTaxaMaxima()
        lifecycleScope.launch(Dispatchers.IO) { publicarAtalhos(applicationContext) }
        // Reabrir pelos recentes ou recriar a tela não repete uma consulta já entregue.
        val repetido = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (repetido) { intent.removeExtra("link"); intent.removeExtra(ExtraPedido); intent.removeExtra(ExtraNome) }
        receberDestino(intent)
        setContent {
            val aparencia by biblioteca.aparencia.collectAsStateWithLifecycle()
            val aberta by abertura.collectAsStateWithLifecycle()
            LaunchedEffect(aparencia) { Abertura.aplicarTema(this@MainActivity, aparencia) }
            val escuro = aparencia == Aparencia.Escura ||
                (aparencia == Aparencia.Sistema && isSystemInDarkTheme())
            MaterialTheme(colorScheme = if (escuro) Escuro else Claro, typography = Tipografia, shapes = Formas) { CompositionLocalProvider(LocalTemaEscuro provides escuro) {
                // Sem nenhuma tela pedindo outra coisa, as barras seguem o tema.
                CorDoRelogio(claro = escuro)
                val pedido by destino.collectAsStateWithLifecycle()
                val emFoco by janelaEmFoco.collectAsStateWithLifecycle()
                val tocarPedido by reproduzirPedido.collectAsStateWithLifecycle()
                val link by linkPedido.collectAsStateWithLifecycle()
                val rapido by pedidoRapido.collectAsStateWithLifecycle()
                val nome by nomePedido.collectAsStateWithLifecycle()
                val chamado = pedido != null || tocarPedido != null || link != null || rapido != null || nome != null
                ApresentacaoMediaFlow(biblioteca, app.sessoes, aberta, sessaoAtualizacao, emFoco, chamado, sair = ::finish) { abrirSobre, abrirAtualizacao ->
                    Aplicativo(biblioteca, app.sessoes, aparencia, pedido, estadoRecuperacao, reprodutor, abrirSobre, abrirAtualizacao, tocarPedido, { reproduzirPedido.value = null }, link, { linkPedido.value = null }, rapido, { pedidoRapido.value = null }, nome, { nomePedido.value = null }) { destino.value = null }
                }
            } }
        }
    }

    /**
     * Telas de 90, 120 ou 144 Hz: muitos aparelhos deixam em 60 o app que não
     * pede. É só um pedido, na mesma resolução; economia de bateria e limite
     * escolhido pela pessoa continuam valendo.
     */
    private fun pedirTaxaMaxima() {
        val tela = ContextCompat.getDisplayOrDefault(this)
        val atual = tela.mode
        val melhor = tela.supportedModes
            .filter { it.physicalWidth == atual.physicalWidth && it.physicalHeight == atual.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (melhor.refreshRate > 61f) window.attributes = window.attributes.apply { preferredRefreshRate = melhor.refreshRate }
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
        intent?.getStringExtra(ExtraPedido)?.let { nome ->
            pedidoRapido.value = Pedido.entries.firstOrNull { it.name == nome }
            intent.removeExtra(ExtraPedido)
        }
        intent?.getStringExtra(ExtraNome)?.let {
            nomePedido.value = it
            intent.removeExtra(ExtraNome)
        }
        intent?.getStringExtra("link")?.let {
            linkPedido.value = it
            intent.removeExtra("link")
        }
    }
}
