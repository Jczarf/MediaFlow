package com.mediaflow.android.ui

import android.app.UiModeManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mediaflow.android.biblioteca.Aparencia

/** A abertura do Android já saiu da tela. Antes disso, o que a tela mostra ainda está atrás dela. */
internal val LocalAberta = androidx.compose.runtime.staticCompositionLocalOf { true }

/**
 * Abertura do app: a tela de abertura do próprio Android (SplashScreen), não
 * uma atividade a mais nem um atraso artificial.
 *
 * - O sistema desenha a abertura antes do primeiro quadro, com o fundo do
 *   tema e a marca, que se desenha no Android 12+ (`drawable-v31/abertura_icone`)
 *   e aparece parada no Android 8 a 11.
 * - Ela fica enquanto a biblioteca confere os registros locais e o acesso
 *   aos arquivos (cerca de 25 ms no emulador), no máximo
 *   [EsperaMaxima], para o app não aparecer vazio e se preencher em seguida.
 * - Ela também fica até a marca terminar de se desenhar ([DuracaoMarca],
 *   abaixo de 1 s), para a animação não ser cortada no meio. A saída é a
 *   transição do próprio Android: uma saída personalizada exige passar a
 *   abertura do sistema para a janela do app, e nessa passagem o app
 *   aparecia por um quadro (visto no emulador Android 15). Com "Remover
 *   animações", não há espera pela marca.
 *
 * Só aparece em aberturas a frio ou mornas; voltar a um app ainda em memória
 * não mostra abertura (regra do Android).
 */
internal object Abertura {
    /** Tempo máximo segurando a abertura à espera dos dados locais. */
    const val EsperaMaxima = 2_000L

    /** Duração da animação da marca (`drawable-v31/abertura_icone`, `windowSplashScreenAnimationDuration`). */
    const val DuracaoMarca = 600L

    /** Tempo da transição de saída que o Android faz ao tirar a abertura. */
    private const val SaidaDoSistema = 300L

    /** Rede de segurança: se a condição deixar de ser consultada (sem quadros), a abertura é dada por concluída. */
    private const val Garantia = EsperaMaxima + 1_500L

    /**
     * Instala a abertura. Chamar antes de `super.onCreate`. Devolve um estado
     * que fica verdadeiro quando a abertura saiu da tela (logo de início, se a
     * atividade foi recriada, porque aí não há abertura).
     */
    fun instalar(atividade: ComponentActivity, recriada: Boolean, pronto: () -> Boolean): StateFlow<Boolean> {
        val tela = atividade.installSplashScreen()
        val concluida = MutableStateFlow(recriada)
        if (recriada) return concluida.asStateFlow()
        val inicio = SystemClock.uptimeMillis()
        // Android 12+: o sistema começa a desenhar a marca quando a janela de abertura aparece, junto
        // com o início do processo (bem antes deste onCreate). A abertura fica até a marca terminar,
        // contada desde o início do processo, e até os dados locais estarem prontos.
        // Com "Remover animações" a marca já aparece pronta: nada a esperar além dos dados.
        val reduzidas = Settings.Global.getFloat(atividade.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        val minimo = if (Build.VERSION.SDK_INT >= 31 && !reduzidas) DuracaoMarca else 0L
        var saindo = false
        val marcaTermina = android.os.Process.getStartUptimeMillis() + minimo
        // Avaliada a cada quadro: precisa ser barata.
        tela.setKeepOnScreenCondition {
            val agora = SystemClock.uptimeMillis()
            val manter = agora < marcaTermina || (!pronto() && agora - inicio < EsperaMaxima)
            if (!manter && !saindo) {
                saindo = true
                // A saída (o esmaecer do próprio Android) leva um instante; as janelas do app esperam por ela.
                Handler(Looper.getMainLooper()).postDelayed({ concluida.value = true }, SaidaDoSistema)
            }
            manter
        }
        Handler(Looper.getMainLooper()).postDelayed({ concluida.value = true }, Garantia)
        return concluida.asStateFlow()
    }

    /**
     * Android 12+: informa ao sistema o tema escolhido no app, para a abertura
     * seguinte já usar o fundo certo (sem abrir clara num app escuro). Mudar o
     * valor recria a atividade, como qualquer troca de tema do sistema.
     */
    fun aplicarTema(atividade: ComponentActivity, aparencia: Aparencia) {
        if (Build.VERSION.SDK_INT < 31) return
        val modo = when (aparencia) {
            Aparencia.Sistema -> UiModeManager.MODE_NIGHT_AUTO
            Aparencia.Clara -> UiModeManager.MODE_NIGHT_NO
            Aparencia.Escura -> UiModeManager.MODE_NIGHT_YES
        }
        // O Android guarda o valor por app; só é enviado quando muda (cada envio recria a atividade).
        val preferencias = atividade.getSharedPreferences("mediaflow", android.content.Context.MODE_PRIVATE)
        if (preferencias.getInt("abertura_modo_noturno", -1) == modo) return
        val gerente = atividade.getSystemService(UiModeManager::class.java) ?: return
        preferencias.edit().putInt("abertura_modo_noturno", modo).apply()
        gerente.setApplicationNightMode(modo)
    }
}
