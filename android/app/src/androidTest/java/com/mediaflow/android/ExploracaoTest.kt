package com.mediaflow.android

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros

/**
 * Usa o app ao acaso, como quem mexe sem ler, e confere regras simples depois de cada ação. A semente
 * (`-e exploracao 7`) repete o mesmo caminho. Requer instalação isolada e descartável.
 */
@RunWith(AndroidJUnit4::class)
class ExploracaoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val pacote = ins.targetContext.packageName
    private val tela = ins.targetContext.resources.displayMetrics
    private val historico = ArrayDeque<String>()
    private val problemas = linkedMapOf<String, String>()

    @Test
    fun acoesAoAcasoNaoQuebramAInterface() {
        val semente = InstrumentationRegistry.getArguments().getString("exploracao")?.toLongOrNull()
        assumeTrue(semente != null)
        val passos = InstrumentationRegistry.getArguments().getString("passos")?.toIntOrNull() ?: 120
        check(pacote != "com.mediaflow.android") { "Use somente o app isolado." }
        val app = ins.targetContext.applicationContext as MediaFlowApp
        check(!File(app.filesDir, "registros.json").exists()) { "Use uma instalação limpa." }
        val acaso = Random(semente!!)
        // Sem isto, o Android não diz que janelas (menu, folha, teclado) estão abertas.
        ins.uiAutomation.serviceInfo = ins.uiAutomation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val ids = semear(app)
        aceiteDeTeste(app, app.filesDir).salvarSobre(true)
        comando("pm grant $pacote android.permission.POST_NOTIFICATIONS")
        ActivityScenario.launch(MainActivity::class.java).use {
            SystemClock.sleep(1_500)
            repeat(passos) { passo ->
                voltarAoApp()
                val acao = agir(acaso, ids)
                historico += "$passo $acao"
                if (historico.size > 8) historico.removeFirst()
                Log.i(Marca, "$passo $acao")
                SystemClock.sleep(if (acaso.nextInt(4) == 0) 60 else 420)
                medirTravamento()
                if (acaso.nextInt(3) == 0) { SystemClock.sleep(900); conferir() }
            }
            comando("cmd uimode night no")
        }
        assertTrue("${problemas.size} problemas:\n" + problemas.entries.joinToString("\n") { "${it.key}\n   ${it.value}" }, problemas.isEmpty())
    }

    private fun semear(app: MediaFlowApp): List<String> {
        val titulos = listOf(
            "Curta", "Um título bem comprido que passa de duas linhas para ver se os botões continuam no lugar certo da linha",
            "Ação & emoção 😍🔥 #música", "Palavraenormesemnenhumespaçoparaquebraralinhaemlugarnenhumdatela", "عنوان من اليمين إلى اليسار",
            "日本語のタイトル", "a", "Título com \"aspas\" e <sinais>", "100% de desconto", "Canção nº 1", "canção nº 2", "Zebra", "...", "Show ao vivo (parte 2)",
            "  espaços  ", "Último",
        )
        val origens = listOf("youtube", "tiktok", "instagram", "facebook", "x", "")
        val midias = titulos.mapIndexed { i, titulo ->
            val audio = i % 5 != 1
            val id = UUID.nameUUIDFromBytes("m$i".toByteArray()).toString()
            val arquivo = File(app.filesDir, "midia/$id.${if (audio) "mp3" else "mp4"}").apply { parentFile?.mkdirs() }
            ins.context.assets.open(if (audio) "sintetico.mp3" else "sintetico.mp4").use { e -> arquivo.outputStream().use { e.copyTo(it); if (audio) it.write(ByteArray(128).apply { "TAG$i".toByteArray().copyInto(this) }) } }
            val hash = arquivo.inputStream().use(::hashDe)
            Midia(id, titulo, "https://exemplo.invalid/$i", Estado.Disponivel, arquivo = arquivo.name, formato = arquivo.extension, audio = audio,
                tamanho = hash.bytes, sha256 = hash.sha256, duracao = 3, concluido = 1_700_000_000_000 + i * 86_400_000L, plataforma = origens[i % origens.size],
                autor = listOf("Céu", "", "ceu", "Artista de nome comprido que não cabe na capa", "Marina", "")[i % 6])
        }
        val paradas = listOf(Estado.Falhou to "Não foi possível conectar.", Estado.Cancelado to "", Estado.Interrompido to "O Android encerrou o MediaFlow.", Estado.Falhou to "O vídeo é privado.")
            .mapIndexed { i, (estado, erro) -> Midia(UUID.nameUUIDFromBytes("p$i".toByteArray()).toString(), "Parada $i", "https://exemplo.invalid/p$i", estado, erro = erro, opcao = "mp3", audio = i % 2 == 0) }
        val playlist = (0..5).map { i ->
            Midia(UUID.nameUUIDFromBytes("g$i".toByteArray()).toString(), "Faixa ${i + 1} da playlist", "https://exemplo.invalid/g$i", if (i % 2 == 0) Estado.Falhou else Estado.Cancelado,
                erro = "Sem conexão.", opcao = "mp3", audio = true, grupo = UUID.nameUUIDFromBytes("playlist".toByteArray()).toString(), grupoTitulo = "Playlist de ensaio", posicao = i + 1)
        }
        val org = OrganizacaoBiblioteca().criar(midias, midias.take(5).map { it.id }, "Coleção A").criar(midias, midias.drop(5).take(2).map { it.id }, "Coleção com um nome comprido demais para uma linha só")
        Registros(File(app.filesDir, "registros.json")).gravar(midias + paradas + playlist, emptyList(), org)
        // Favoritas, mais tocadas e coisas pela metade, para as prateleiras da Biblioteca aparecerem.
        File(app.filesDir, "gostos.json").writeText(midias.withIndex().joinToString(",", "{", "}") { (i, m) -> "\"${m.id}\":[${if (i % 4 == 0) 1 else 0},${i % 5},$i]" })
        File(app.filesDir, "posicoes.json").writeText(midias.filterIndexed { i, _ -> i % 5 == 1 }.joinToString(",", "{", "}") { "\"${it.id}\":[90000,600000,1700000000000]" })
        return midias.map { it.id }
    }

    /** A área de transferência do emulador é a do computador: "Colar" leria o que a pessoa copiou. */
    private fun proibidos(nos: List<AccessibilityNodeInfo>) = nos.filter { rotulo(it).startsWith("Colar") }
        .map { no -> android.graphics.Rect().also(no::getBoundsInScreen).apply { inset(-60, -60) } }

    private fun agir(acaso: Random, ids: List<String>): String {
        val nos = visiveis()
        val proibidos = proibidos(nos)
        fun proibido(x: Float, y: Float) = proibidos.any { it.contains(x.toInt(), y.toInt()) }
        val tocaveis = nos.filter { it.isClickable && it.isEnabled && !centro(it).let { (x, y) -> proibido(x, y) } && (foraDoApp.none { r -> rotulo(it).contains(r) } || acaso.nextInt(6) == 0) }
        return when (acaso.nextInt(100)) {
            in 0..51 -> tocaveis.randomOrNull(acaso)?.let { no -> toque(centro(no)); "toca '${rotulo(no)}'" } ?: "nada a tocar"
            in 52..56 -> tocaveis.randomOrNull(acaso)?.let { no -> centro(no).let { toque(it); toque(it) }; "toca duas vezes '${rotulo(no)}'" } ?: "nada a tocar"
            in 57..61 -> nos.filter { it.isLongClickable }.randomOrNull(acaso)?.let { no -> centro(no).let { (x, y) -> arraste(x, y, x, y, 700) }; "segura '${rotulo(no)}'" } ?: "nada a segurar"
            in 62..71 -> { val cima = acaso.nextInt(3) > 0; val x = tela.widthPixels * .5f; val y = tela.heightPixels; arraste(x, y * if (cima) .7f else .35f, x, y * if (cima) .25f else .8f, acaso.nextLong(60, 350)); if (cima) "rola para baixo" else "rola para cima" }
            in 72..77 -> { val esquerda = acaso.nextBoolean(); val y = tela.heightPixels * acaso.nextDouble(.3, .75).toFloat(); val l = tela.widthPixels; arraste(l * if (esquerda) .85f else .15f, y, l * if (esquerda) .15f else .85f, y, acaso.nextLong(50, 300)); if (esquerda) "desliza para a esquerda" else "desliza para a direita" }
            in 78..86 -> { tecla(KeyEvent.KEYCODE_BACK); "volta" }
            in 87..91 -> nos.filter { it.isEditable }.randomOrNull(acaso)?.let { no ->
                val texto = listOf("a", "canção", "zzz", "https://exemplo.invalid/v", "\"", "   ", "x".repeat(300), "2", "😍").random(acaso)
                no.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto) })
                "escreve '${texto.take(12)}' em '${rotulo(no)}'"
            } ?: "nada a escrever"
            92, 93 -> { tecla(KeyEvent.KEYCODE_HOME); SystemClock.sleep(500); abrir(); "sai e volta" }
            94 -> { comando("cmd uimode night ${if (acaso.nextBoolean()) "yes" else "no"}"); "troca o tema" }
            95 -> { abrir("link" to "https://exemplo.invalid/${acaso.nextInt(9)}"); "recebe um link" }
            96 -> { abrir("destino" to listOf("Downloads", "Biblioteca").random(acaso)); "toca na notificação" }
            97 -> { abrir("reproduzir" to ids.random(acaso)); "toca em Reproduzir na notificação" }
            else -> { val x = acaso.nextInt(tela.widthPixels).toFloat(); val y = acaso.nextInt(200, tela.heightPixels - 80).toFloat(); if (proibido(x, y)) "desvia de Colar" else { toque(x to y); "toca em ${x.toInt()},${y.toInt()}" } }
        }
    }

    /** Só vale o que continua errado numa segunda leitura: no meio de uma troca de tela, tudo é provisório. */
    private fun conferir() {
        val primeira = achados()
        if (primeira.isEmpty()) return
        SystemClock.sleep(700)
        achados().filterKeys { it in primeira }.forEach { (qual, detalhe) -> anotar(qual, detalhe) }
    }

    private fun achados(): Map<String, String> = buildMap {
        fun achar(qual: String, detalhe: String = "") { put(qual, detalhe) }
        val nos = visiveis()
        // Um menu ou uma folha por cima tem a própria janela, às vezes menor que a tela, e o próprio jeito de sair.
        val janelas = ins.uiAutomation.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == pacote }
        val porCima = janelas.size > 1 || nos.firstOrNull()?.let(::area)?.let { it.width() < tela.widthPixels || it.height() < tela.heightPixels * .7f } == true
        if (nos.isEmpty()) return@buildMap
        val textos = nos.mapNotNull { it.text?.toString()?.trim() ?: it.contentDescription?.toString() }.filter { it.isNotEmpty() }
        if (textos.size < 2 && !porCima) achar("tela vazia", textos.toString())
        textos.firstOrNull { t -> estranhos.any { it.containsMatchIn(t) } }?.let { achar("texto estranho: ${it.take(60)}") }
        nos.filter { it.isClickable && it.isEnabled && !it.isEditable && rotulo(it).isBlank() && area(it).let { a -> a.width() > 60 && a.height() > 60 } }
            .forEach { achar("controle sem rótulo em ${area(it).toShortString()}", textos.take(4).toString()) }
        val abas = nos.count { it.text?.toString() == "Biblioteca" || it.text?.toString() == "Baixar" }
        val saida = nos.any { n -> rotulo(n).let { r -> saidas.any(r::startsWith) } }
        val teclado = ins.uiAutomation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        // Numa página que rola, o topo com o voltar vai embora junto: a saída é o gesto do Android.
        if (abas == 0 && !saida && !teclado && !porCima && nos.none { it.isScrollable }) achar("sem navegação nem saída", textos.take(6).toString())
        if (textos.any { it == "Abrir pasta de downloads" } && textos.any { it.startsWith("Cole o link de um vídeo") }) achar("duas abas na tela ao mesmo tempo")
    }

    private fun medirTravamento() {
        val feito = CountDownLatch(1)
        val inicio = SystemClock.uptimeMillis()
        Handler(Looper.getMainLooper()).post { feito.countDown() }
        if (!feito.await(6, TimeUnit.SECONDS)) anotar("linha principal parada por mais de 6 s")
        val espera = SystemClock.uptimeMillis() - inicio
        if (espera > 700) anotar("linha principal ocupada por ${espera / 100 * 100} ms")
    }

    private fun anotar(qual: String, detalhe: String = "") {
        if (qual in problemas) return
        ins.uiAutomation.takeScreenshot()?.let { foto ->
            File(ins.targetContext.getExternalFilesDir(null), "problema-${problemas.size + 1}.jpg").outputStream().use { foto.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        }
        problemas[qual] = (listOf(detalhe) + historico.takeLast(6)).filter { it.isNotEmpty() }.joinToString(" › ")
        Log.w(Marca, "PROBLEMA $qual | ${problemas[qual]}")
    }

    private fun voltarAoApp() {
        repeat(4) { i ->
            if (ins.uiAutomation.rootInActiveWindow?.packageName?.toString() == pacote) return
            if (i < 2) tecla(KeyEvent.KEYCODE_BACK) else abrir()
            SystemClock.sleep(500)
        }
    }

    private fun abrir(vararg extras: Pair<String, String>) {
        ins.targetContext.startActivity(Intent(ins.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply { extras.forEach { putExtra(it.first, it.second) } })
    }

    private fun comando(texto: String) { ins.uiAutomation.executeShellCommand(texto).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() } }

    private fun tecla(codigo: Int) = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { ins.uiAutomation.injectInputEvent(KeyEvent(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), it, codigo, 0), true) }

    private fun toque(onde: Pair<Float, Float>) = arraste(onde.first, onde.second, onde.first, onde.second, 40)

    private fun arraste(x: Float, y: Float, x2: Float, y2: Float, ms: Long) {
        val inicio = SystemClock.uptimeMillis()
        fun enviar(acao: Int, parte: Float) = MotionEvent.obtain(inicio, SystemClock.uptimeMillis(), acao, x + (x2 - x) * parte, y + (y2 - y) * parte, 0).let {
            it.source = InputDevice.SOURCE_TOUCHSCREEN
            ins.uiAutomation.injectInputEvent(it, true); it.recycle()
        }
        enviar(MotionEvent.ACTION_DOWN, 0f)
        val n = (ms / 12).coerceAtLeast(1)
        for (i in 1..n) { SystemClock.sleep(ms / n); if (x != x2 || y != y2) enviar(MotionEvent.ACTION_MOVE, i.toFloat() / n) }
        enviar(MotionEvent.ACTION_UP, 1f)
    }

    private fun area(no: AccessibilityNodeInfo) = Rect().also(no::getBoundsInScreen)
    private fun centro(no: AccessibilityNodeInfo) = area(no).let { it.exactCenterX() to it.exactCenterY() }

    /** O que o leitor de tela diria: o próprio rótulo ou os textos de dentro. */
    private fun rotulo(no: AccessibilityNodeInfo): String = no.contentDescription?.toString() ?: no.text?.toString()
        ?: (0 until no.childCount).mapNotNull { no.getChild(it) }.map(::rotulo).filter { it.isNotBlank() }.joinToString(", ")

    private fun visiveis(): List<AccessibilityNodeInfo> {
        val raiz = ins.uiAutomation.rootInActiveWindow?.takeIf { it.packageName?.toString() == pacote } ?: return emptyList()
        val nos = mutableListOf<AccessibilityNodeInfo>()
        fun visitar(no: AccessibilityNodeInfo) {
            if (no.isVisibleToUser) nos += no
            for (i in 0 until no.childCount) no.getChild(i)?.let(::visitar)
        }
        visitar(raiz)
        return nos
    }

    private companion object {
        const val Marca = "EXPLORA"
        /** Levam a outro app: valem de vez em quando, não a cada passo. */
        val foraDoApp = listOf("GitHub", "problema", "Apoi", "Compartilhar", "Exportar", "Importar biblioteca", "Escolher", "Abrir pasta", "Abrir local", "Abrir em outro app", "Diagnóstico", "Baixar atualização")
        val saidas = listOf("Voltar", "Fechar", "Recolher", "Close sheet", "Fechar planilha", "Encerrar seleção", "Cancelar")
        val estranhos = listOf(Regex("\\bnull\\b"), Regex("\\bNaN\\b"), Regex("Exception"), Regex("%[sd]"), Regex("\\$\\{"), Regex("\\b1 (vídeos|áudios|mídias|itens|faixas|arquivos|selecionados)\\b"))
    }
}
