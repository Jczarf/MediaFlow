package com.mediaflow.android

import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros

/** Abrir, trocar, sair de vista e fechar o player de vídeo. Só no app isolado, com a instalação limpa. */
@RunWith(AndroidJUnit4::class)
class VideoAberturaTest {
    private val ins = InstrumentationRegistry.getInstrumentation()

    @Test
    fun umVideoPorVezENenhumFicaParaTras() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("video") == "1")
        val pacote = ins.targetContext.packageName
        check(pacote != "com.mediaflow.android") { "Use somente o app isolado." }
        val app = ins.targetContext.applicationContext as MediaFlowApp
        val registros = File(app.filesDir, "registros.json")
        check(!registros.exists()) { "Use uma instalação limpa." }
        val videos = listOf("sintetico-20s.mp4", "sintetico-20s-vp9.mp4", "ausente.mp4").map { nome ->
            val id = UUID.randomUUID().toString()
            val arquivo = File(app.filesDir, "midia/$id.mp4").apply { parentFile?.mkdirs() }
            if (nome != "ausente.mp4") ins.context.assets.open(nome).use { e -> arquivo.outputStream().use { e.copyTo(it) } } else arquivo.writeText("não é um vídeo")
            val hash = arquivo.inputStream().use(::hashDe)
            Midia(id, nome, "", Estado.Disponivel, arquivo = arquivo.name, formato = "mp4", tamanho = hash.bytes, sha256 = hash.sha256, concluido = 1)
        }
        Registros(registros).gravar(videos, emptyList())
        aceiteDeTeste(app, app.filesDir).salvarSobre(true)
        ins.runOnMainSync { app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1 }
        app.biblioteca.aguardarRecuperacao()
        fun abrir(midia: Midia) = ins.runOnMainSync { VideoActivity.abrir(topo() ?: app, app.biblioteca, midia, videos, false) { fail(it) } }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                abrir(videos[0])
                aguardar("primeiro tocando") { noVideo { it.tocandoAgora() == videos[0].id } == true }
                // Outro vídeo com o primeiro ainda aberto: a sessão de mídia dele não pode barrar esta.
                abrir(videos[1])
                aguardar("segundo tocando") { noVideo { it.tocandoAgora() == videos[1].id } == true }
                aguardar("primeiro encerrado") { vivas() == 1 }
                ins.sendKeyDownUpSync(KeyEvent.KEYCODE_MEDIA_PAUSE)
                aguardar("pausa") { noVideo { it.tocandoAgora() == null } == true }
                // Um arquivo que não é vídeo mostra o aviso e deixa sair.
                abrir(videos[2])
                aguardar("aviso de erro") { noVideo { it.comErro() } == true }
                ins.runOnMainSync { topo()?.onBackPressedDispatcher?.onBackPressed() }
                aguardar("volta ao app") { vivas() == 0 && noApp() }
            }
        } finally {
            app.biblioteca.removerVarios(videos.map { it.id })
            if (app.biblioteca.midias.value.isEmpty()) registros.delete()
        }
    }

    private fun topo() = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() as? androidx.activity.ComponentActivity

    private fun <T> noVideo(ler: (VideoActivity) -> T): T? {
        var valor: T? = null
        ins.runOnMainSync { valor = (topo() as? VideoActivity)?.let(ler) }
        return valor
    }

    private fun noApp(): Boolean {
        var sim = false
        ins.runOnMainSync { sim = topo() is MainActivity }
        return sim
    }

    private fun vivas(): Int {
        var n = 0
        ins.runOnMainSync { n = Stage.entries.filter { it != Stage.DESTROYED }.sumOf { e -> ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(e).count { it is VideoActivity } } }
        return n
    }

    private fun aguardar(oQue: String, condicao: () -> Boolean) {
        val limite = SystemClock.elapsedRealtime() + 12_000
        while (!condicao()) { assertTrue("Não aconteceu: $oQue", SystemClock.elapsedRealtime() < limite); SystemClock.sleep(50) }
    }
}
