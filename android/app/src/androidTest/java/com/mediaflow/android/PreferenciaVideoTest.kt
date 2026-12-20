package com.mediaflow.android

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.ResumoDuplicadosPlaylist
import com.mediaflow.android.motor.Compatibilidade
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ConsultaPlaylist
import com.mediaflow.android.motor.ItemPlaylist
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.PreferenciaVideo
import com.mediaflow.android.motor.escolherOpcaoInicial
import com.mediaflow.android.transferencias.ConsultaTela
import com.mediaflow.android.transferencias.PedidoTrecho
import com.mediaflow.android.transferencias.PlaylistTela
import com.mediaflow.android.ui.Claro
import com.mediaflow.android.ui.Escuro
import com.mediaflow.android.ui.Tipografia

/** Dados fictícios, sem rede; a biblioteca e as preferências são próprias do teste. */
@RunWith(AndroidJUnit4::class)
class PreferenciaVideoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as Application
    private val nome = "preferencia-${UUID.randomUUID()}"
    private val raiz = File(app.cacheDir, nome)
    private val prefs = app.getSharedPreferences(nome, 0)

    private val opcoes = listOf(
        Opcao("1080", "mp4", altura = 1080, larguraPixels = 1080, alturaPixels = 1920, compatibilidade = Compatibilidade.Restrita),
        Opcao("720", "mp4", altura = 720, larguraPixels = 720, alturaPixels = 1280, compatibilidade = Compatibilidade.Ampla),
        Opcao("mp3", "mp3", audio = true),
    )

    @Before fun preparar() { raiz.mkdirs() }

    @After fun limpar() {
        raiz.deleteRecursively()
        app.deleteSharedPreferences(nome)
    }

    private fun biblioteca() = Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = prefs)

    @Test
    fun preferenciaTemPadraoPersisteEPreservaDadosAnteriores() {
        prefs.edit().putString("tema", "Escura").putString("origem", "tiktok").commit()
        val salvas = listOf(
            Midia(UUID.randomUUID().toString(), "Lista", "https://www.youtube.com/watch?v=aaaaaaaaaaa", Estado.Falhou,
                opcao = "ate-1080", grupo = UUID.randomUUID().toString()),
            Midia(UUID.randomUUID().toString(), "Vídeo", "https://exemplo.invalid/b", Estado.Falhou, opcao = "720", qualidade = "720p"),
        )
        Registros(raiz.resolve("registros.json")).gravar(salvas, emptyList())

        val atual = biblioteca()
        assertEquals(PreferenciaVideo.Compatibilidade, atual.preferenciaVideo.value)
        assertFalse(prefs.contains("qualidade_video"))
        val antes = atual.midias.value
        atual.selecionarPreferenciaVideo(PreferenciaVideo.Qualidade)
        assertEquals(antes, atual.midias.value)

        val reaberta = biblioteca()
        assertEquals(PreferenciaVideo.Qualidade, reaberta.preferenciaVideo.value)
        assertEquals(listOf("ate-1080", "720"), reaberta.midias.value.map { it.opcao })
        assertEquals("Escura", prefs.getString("tema", null))
        assertEquals("tiktok", prefs.getString("origem", null))

        prefs.edit().putString("qualidade_video", "Desconhecida").commit()
        assertEquals(PreferenciaVideo.Compatibilidade, biblioteca().preferenciaVideo.value)
    }

    @Test
    fun consultaAvisaSoNoFormatoMenosAceitoERespeitaEscolhaManual() {
        val consulta = Consulta("https://exemplo.invalid/reel", "Vídeo de ensaio", "Instagram", duracao = 20,
            opcoes = opcoes, idOrigem = "instagram", largura = 1080, altura = 1920)
        var preferencia by mutableStateOf(PreferenciaVideo.Compatibilidade)
        mostrar {
            var opcao by remember { mutableStateOf(escolherOpcaoInicial(opcoes, preferencia = preferencia)) }
            var trecho by remember { mutableStateOf(PedidoTrecho.inicial(20)) }
            ConsultaTela(Origem.Instagram, {}, null, null, {}, TextFieldValue(consulta.origem), {}, {}, {}, {}, false, null,
                consulta, opcao, { opcao = it }, trecho, { trecho = it }, preferencia = preferencia)
        }.use {
            aguardar("720p — HD")
            assertFalse(tem(Aviso))
            val alturaFormato = altura("Vídeo (MP4)")
            tocar("Qualidade do vídeo")
            tocar("1080p — Full HD")
            aguardar(Aviso)
            capturar("consulta")
            // O aviso continua no recorte, e a preferência nova não troca a escolha.
            tocar("Trecho")
            aguardar("Início")
            // Com fonte ampliada, o rótulo quebra de linha como o do formato, em vez de perder a segunda palavra.
            assertTrue(altura("Vídeo inteiro") >= alturaFormato)
            capturar("trecho")
            aguardar(Aviso)
            preferencia = PreferenciaVideo.Qualidade
            tocar("Qualidade do vídeo")
            tocar("720p — HD")
            aguardarSem(Aviso)
            tocar("Áudio")
            capturar("audio")
            aguardar("MP3 — 320 kbps")
            assertFalse(tem(Aviso))
            tocar("Vídeo (MP4)")
            aguardar("720p — HD")
        }
    }

    @Test
    fun leituraPorAcessibilidadeAnunciaQualidadeOrdemEAviso() {
        val consulta = Consulta("https://exemplo.invalid/reel", "Vídeo de ensaio", "Instagram", duracao = 20, opcoes = opcoes)
        mostrar {
            var opcao by remember { mutableStateOf(opcoes[1]) }
            ConsultaTela(Origem.Instagram, {}, null, null, {}, TextFieldValue(consulta.origem), {}, {}, {}, {}, false, null,
                consulta, opcao, { opcao = it }, PedidoTrecho.inicial(20), {})
        }.use {
            // O seletor é um único alvo de foco, lido com o rótulo e o valor escolhido.
            aguardar("720p — HD")
            esperar("720p no seletor") { seletorAnuncia("720p — HD") }
            tocar("Qualidade do vídeo")
            aguardarMarcado("720p — HD")
            capturar("opcoes")
            tocar("1080p — Full HD")
            aguardar("1080p — Full HD")
            esperar("1080p no seletor") { seletorAnuncia("1080p — Full HD") }
            aguardar(Aviso)
            val ordem = nos().map { it.contentDescription?.toString() ?: it.text?.toString() }
            assertTrue("$ordem", ordem.lastIndexOf("Qualidade do vídeo") in 0 until ordem.indexOf(Aviso))
        }
    }

    /** Segunda parte da atualização isolada: fases `verificar` e, em outro processo, `reabrir` de [Atualizacao130Test]. */
    @Test
    fun atualizacaoMantemPreferenciasAnteriores() {
        val fase = InstrumentationRegistry.getArguments().getString("atualizacao130")
        assumeTrue(fase == "verificar" || fase == "reabrir")
        check(app.packageName != "com.mediaflow.android") { "Use somente o pacote isolado." }
        val anteriores = app.getSharedPreferences("ensaio-atualizacao-130", 0)
        val antes = anteriores.all.filterKeys { it != "qualidade_video" }
        assertEquals("Escura", antes["tema"])
        assertEquals("tiktok", antes["origem"])
        val atual = Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = anteriores)
        assertEquals("Escura", atual.aparencia.value.name)
        assertEquals(Origem.TikTok, atual.origemPreferida())
        if (fase == "verificar") {
            assertFalse(anteriores.contains("qualidade_video"))
            assertEquals(PreferenciaVideo.Compatibilidade, atual.preferenciaVideo.value)
            atual.selecionarPreferenciaVideo(PreferenciaVideo.Qualidade)
            // O processo termina com o teste: aguarda a gravação.
            assertTrue(anteriores.edit().commit())
        } else {
            assertEquals(PreferenciaVideo.Qualidade, atual.preferenciaVideo.value)
        }
        assertEquals(antes, anteriores.all.filterKeys { it != "qualidade_video" })
    }

    @Test
    fun playlistUsaPreferenciaSoNoLimiteInicial() {
        val item = ItemPlaylist(1, "aaaaaaaaaaa", "Item", 20, "", true)
        val playlist = ConsultaPlaylist("https://www.youtube.com/playlist?list=PLensaio", "Lista", "", 1, false, listOf(item))
        var limite by mutableStateOf(PreferenciaVideo.Qualidade.limitePlaylist)
        var pedida = ""
        mostrar {
            PlaylistTela(playlist, { _, _ -> ResumoDuplicadosPlaylist(emptySet(), emptySet(), emptySet(), emptySet(), emptyMap()) },
                { _, politica, _ -> pedida = politica }, {}, true, limite)
        }.use {
            aguardar("Até 2160p")
            aguardarMarcado("Até 2160p")
            capturar("playlist")
            tocar("Até 480p")
            limite = PreferenciaVideo.Compatibilidade.limitePlaylist
            aguardar("Até 480p")
            aguardarMarcado("Até 480p")
            tocar("Adicionar como MP4 à fila")
            tocar("Adicionar à fila")
            esperar("política") { pedida == "ate-480" }
        }
    }

    /** Muda a preferência do app de ensaio e a restaura no fim. Requer instalação isolada. */
    @Test
    fun configuracoesMostramAsDuasOpcoes() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("preferencia_video") == "1")
        check(app.packageName != "com.mediaflow.android") { "Use somente o app isolado." }
        val isolado = app as MediaFlowApp
        aceiteDeTeste(app, app.filesDir).salvarSobre(true)
        ins.runOnMainSync { isolado.sessoes.configuracaoApresentada = isolado.sessoes.sessao.value + 1 }
        val anterior = isolado.biblioteca.preferenciaVideo.value
        isolado.biblioteca.selecionarPreferenciaVideo(PreferenciaVideo.Compatibilidade)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                tocar("Configurações")
                aguardar("Maior compatibilidade (padrão)")
                capturar("configuracoes")
                tocar("Maior qualidade")
                esperar("preferência") { isolado.biblioteca.preferenciaVideo.value == PreferenciaVideo.Qualidade }
                aguardarMarcado("Maior qualidade")
            }
        } finally {
            isolado.biblioteca.selecionarPreferenciaVideo(anterior)
            // O processo termina com o teste: aguarda a gravação.
            app.getSharedPreferences("mediaflow", 0).edit().putString("qualidade_video", anterior.name).commit()
        }
    }

    private fun mostrar(conteudo: @androidx.compose.runtime.Composable () -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).apply {
            onActivity { atividade ->
                atividade.setContent {
                    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Escuro else Claro, typography = Tipografia) {
                        Surface { Box(Modifier.safeDrawingPadding()) { conteudo() } }
                    }
                }
            }
        }

    private fun nos(): List<AccessibilityNodeInfo> {
        // O cache de acessibilidade pode manter o texto anterior depois de uma troca animada.
        if (Build.VERSION.SDK_INT >= 34) ins.uiAutomation.clearCache()
        val janela = ins.uiAutomation.rootInActiveWindow?.takeIf { it.packageName == app.packageName } ?: return emptyList()
        return buildList {
            fun visitar(no: AccessibilityNodeInfo) {
                if (no.isVisibleToUser) add(no)
                for (i in 0 until no.childCount) no.getChild(i)?.let(::visitar)
            }
            visitar(janela)
        }
    }

    private fun AccessibilityNodeInfo.diz(texto: String) = text?.toString() == texto || contentDescription?.toString() == texto
    private fun AccessibilityNodeInfo.linhagem() = generateSequence(this) { it.parent }
    private fun tem(texto: String) = nos().any { it.diz(texto) }
    private fun seletorAnuncia(valor: String) = nos().any { it.diz(valor) && it.linhagem().firstOrNull { n -> n.isClickable }?.let { alvo ->
        alvo.isFocusable && alvo.contentDescription == null && alvo.descendentes().any { n -> n.contentDescription?.toString() == "Qualidade do vídeo" }
    } == true }

    private fun AccessibilityNodeInfo.descendentes(): Sequence<AccessibilityNodeInfo> =
        (0 until childCount).asSequence().mapNotNull(::getChild).flatMap { sequenceOf(it) + it.descendentes() }

    /** Rola quando a fonte ou a tela deixam o texto fora da área visível. */
    private fun aguardar(texto: String) {
        val limite = SystemClock.uptimeMillis() + 1_500
        while (!tem(texto) && SystemClock.uptimeMillis() < limite) SystemClock.sleep(50)
        for (acao in listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            while (!tem(texto) && rolar(acao)) SystemClock.sleep(400)
        }
        esperar(texto) { tem(texto) }
    }

    private fun altura(texto: String) = nos().filter { it.text?.toString() == texto }.maxOf { Rect().apply(it::getBoundsInScreen).height() }

    private fun rolar(acao: Int) = nos().filter { it.isScrollable }
        .maxByOrNull { Rect().apply(it::getBoundsInScreen).height() }?.performAction(acao) == true

    private fun aguardarSem(texto: String) = esperar("saída de $texto") { nos().isNotEmpty() && !tem(texto) }
    private fun aguardarMarcado(texto: String) = esperar("seleção de $texto") {
        nos().any { it.diz(texto) && it.linhagem().any { n -> n.isSelected || n.isChecked } }
    }

    private fun tocar(texto: String) {
        aguardar(texto)
        esperar("toque em $texto") {
            nos().filter { it.diz(texto) }.any { no ->
                no.linhagem().firstOrNull { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
        }
        SystemClock.sleep(500)
    }

    private fun esperar(descricao: String, pronto: () -> Boolean) {
        val limite = SystemClock.uptimeMillis() + 10_000
        while (!pronto()) {
            check(SystemClock.uptimeMillis() < limite) { "Tempo esgotado aguardando $descricao: ${nos().mapNotNull { it.text }}" }
            SystemClock.sleep(50)
        }
    }

    /** Só com `-e capturas 1`; as imagens ficam no cache do app de ensaio. */
    private fun capturar(nome: String) {
        if (InstrumentationRegistry.getArguments().getString("capturas") != "1") return
        SystemClock.sleep(600)
        val pasta = File(app.cacheDir, "capturas-preferencia").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use { ins.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val Aviso = "Pode não ser reproduzido em outros aplicativos."
    }
}
