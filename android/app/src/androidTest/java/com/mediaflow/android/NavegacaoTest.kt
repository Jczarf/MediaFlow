package com.mediaflow.android

import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros

/** Requer instalação isolada e descartável, sem mídias ou tarefas reais. */
@RunWith(AndroidJUnit4::class)
class NavegacaoTest {
    @Test
    fun voltarPreservaRascunhoERetornaPelaAbaDeOrigem() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("navegacao") == "1")
        val instrumentacao = InstrumentationRegistry.getInstrumentation()
        val packageName = instrumentacao.targetContext.packageName
        check(packageName != "com.mediaflow.android") { "Use somente o app isolado." }

        val app = instrumentacao.targetContext.applicationContext as MediaFlowApp
        check(!app.filesDir.resolve("registros.json").exists()) { "Use uma instalação limpa." }
        aceiteDeTeste(app, app.filesDir).salvarSobre(true)
        instrumentacao.runOnMainSync {
            // Evita pedidos de permissões na próxima abertura, sem conceder permissões.
            app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1
        }

        val ui = Interface(instrumentacao.uiAutomation, packageName)
        ActivityScenario.launch(MainActivity::class.java).use { atividade ->
            atividade.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            fun voltar() {
                atividade.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            }

            ui.preencherRascunho()
            ui.aguardarTela("Consultar")
            for (aba in listOf("Biblioteca", "Downloads")) {
                ui.abrir(aba)
                voltar()
                ui.aguardarTela("Consultar")
                ui.aguardarCampo("https://exemplo.invalid/navegacao")
            }

            ui.abrir("Biblioteca")
            ui.abrir("Configurações")
            voltar()
            ui.aguardarTela("Biblioteca")
            voltar()
            ui.aguardarTela("Consultar")
            ui.aguardarCampo("https://exemplo.invalid/navegacao")

            voltar()
            // O Android pode manter a atividade raiz parada em segundo plano.
            aguardar("saída da raiz") {
                atividade.state in setOf(Lifecycle.State.CREATED, Lifecycle.State.DESTROYED)
            }
        }
    }

    @Test
    fun voltarDaColecaoRestauraBuscaFiltroERolagem() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("navegacao_colecao") == "1")
        val ins = InstrumentationRegistry.getInstrumentation()
        val pacote = ins.targetContext.packageName
        check(pacote != "com.mediaflow.android") { "Use somente o app isolado." }
        val app = ins.targetContext.applicationContext as MediaFlowApp
        val registros = File(app.filesDir, "registros.json")
        check(!registros.exists()) { "Use uma instalação limpa." }
        val arquivos = mutableListOf<File>()
        val midias = mutableListOf<Midia>()
        var org = OrganizacaoBiblioteca()
        val audio = ins.context.assets.open("sintetico-20s.mp3").use { it.readBytes() }
        try {
            for (grupo in 1..12) {
                val faixas = (1..if (grupo == 1) 2 else 1).map { faixa ->
                    val id = UUID.randomUUID().toString()
                    val arquivo = File(app.filesDir, "midia/$id.mp3").apply { parentFile?.mkdirs() }
                    arquivos += arquivo
                    arquivo.writeBytes(audio + ByteArray(128).apply { "TAG$id".toByteArray().copyInto(this) })
                    val hash = arquivo.inputStream().use(::hashDe)
                    Midia(id, "Faixa $grupo-$faixa", "", Estado.Disponivel, arquivo = arquivo.name,
                        formato = "mp3", audio = true, tamanho = hash.bytes, sha256 = hash.sha256,
                        concluido = grupo.toLong())
                }
                midias.addAll(faixas)
                org = org.criar(midias, faixas.map { it.id }, "Coleção Ensaio $grupo")
            }
            Registros(registros).gravar(midias, emptyList(), org)
            aceiteDeTeste(app, app.filesDir).salvarSobre(true)
            ins.runOnMainSync { app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1 }
            val ui = Interface(ins.uiAutomation, pacote)
            ActivityScenario.launch(MainActivity::class.java).use { atividade ->
                atividade.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                fun voltar() { atividade.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
                ui.abrir("Biblioteca")
                ui.preencher("Ensaio")
                ui.tocar("Áudios")
                ui.aguardarSelecionado("Áudios")
                ui.aguardarTexto("Nenhuma mídia · 12 agrupamentos")
                val colecao = "Abrir agrupamento Coleção Ensaio 1"
                ui.rolarAte(colecao, paraFrente = true)
                val posicao = ui.posicao(colecao)
                ui.tocar(colecao)
                ui.aguardarDescricao("Voltar à biblioteca")
                ui.preencher("2")
                ui.aguardarTexto("Faixa 1-2")
                ui.segurar("Faixa 1-2")
                ui.aguardarDescricao("1 selecionado")
                voltar()
                ui.aguardarAusenciaDescricao("1 selecionado")
                ui.aguardarDescricao("Voltar à biblioteca")
                voltar()
                // O cartão volta à mesma posição da lista, sem trazer a busca feita no grupo.
                ui.aguardarPosicao(colecao, posicao)
                ui.rolarAteCampo()
                ui.aguardarCampo("Ensaio")
                ui.aguardarSelecionado("Áudios")

                ui.rolarAte(colecao, paraFrente = true)
                ui.tocar(colecao)
                ui.aguardarDescricao("Voltar à biblioteca")
                ui.preencher("2")
                ui.aguardarTexto("Faixa 1-2")
                ui.tocar("Faixa 1-2")
                ui.aguardarTexto("Reprodutor de áudio")
                ui.tocar("Pausar")
                ui.tocar("Fila de reprodução (1)")
                ui.aguardarTexto("Fila de reprodução")
                ui.voltarPeloSistema()
                ui.aguardarAusenciaTexto("Fila de reprodução")
                ui.aguardarTexto("Reprodutor de áudio")
                ui.voltarPeloSistema()
                ui.aguardarAusenciaTexto("Reprodutor de áudio")
                ui.aguardarDescricao("Voltar à biblioteca")
                ui.aguardarDescricao("Encerrar reprodução")
                voltar()
                ui.aguardarAusenciaDescricao("Voltar à biblioteca")
                voltar()
                ui.aguardarConsulta()
            }
        } finally {
            app.stopService(Intent(app, ServicoMusica::class.java))
            app.biblioteca.aguardarRecuperacao()
            app.biblioteca.removerVarios(midias.map { it.id })
            arquivos.forEach { if (it.exists()) it.delete() }
            if (app.biblioteca.midias.value.isEmpty()) registros.delete()
        }
    }

    private class Interface(private val automacao: UiAutomation, private val pacote: String) {
        private val rascunho = "https://exemplo.invalid/navegacao"

        fun preencherRascunho() = preencher(rascunho)

        fun preencher(texto: String) {
            val argumentos = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto)
            }
            aguardar("preencher campo de texto") {
                visiveis().any { it.isEditable && it.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, argumentos) }
            }
            aguardarCampo(texto)
        }

        fun tocar(rotulo: String) {
            val controle = esperarNo(rotulo) { no ->
                no.text?.toString() == rotulo || no.contentDescription?.toString() == rotulo
            }
            val botao = generateSequence(controle) { it.parent }.first { it.isClickable && it.isEnabled }
            check(botao.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Falha ao abrir $rotulo" }
        }

        fun abrir(destino: String) {
            tocar(destino)
            aguardarTela(destino)
        }

        fun segurar(texto: String) {
            val no = esperarNo(texto) { it.text?.toString() == texto }
            val alvo = generateSequence(no) { it.parent }.first { it.isLongClickable }
            check(alvo.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
        }

        fun voltarPeloSistema() {
            val inicio = SystemClock.uptimeMillis()
            for (acao in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                check(automacao.injectInputEvent(KeyEvent(inicio, SystemClock.uptimeMillis(), acao, KeyEvent.KEYCODE_BACK, 0), true))
            }
        }

        fun aguardarAusenciaTexto(texto: String) {
            aguardar("fechar $texto") { visiveis().none { it.text?.toString() == texto } }
        }

        fun aguardarAusenciaDescricao(texto: String) {
            aguardar("fechar $texto") { visiveis().none { it.contentDescription?.toString() == texto } }
        }

        fun aguardarTexto(texto: String) {
            esperarNo(texto) { it.text?.toString() == texto }
        }

        fun aguardarDescricao(texto: String) {
            esperarNo(texto) { it.contentDescription?.toString() == texto }
        }

        fun aguardarCampo(texto: String) {
            esperarNo(texto) { it.isEditable && it.text?.toString() == texto }
        }

        fun aguardarSelecionado(texto: String) {
            aguardar(texto) {
                visiveis().any { n ->
                    n.text?.toString() == texto && generateSequence(n) { it.parent }.any { it.isSelected || it.isChecked }
                }
            }
        }

        fun posicao(texto: String): Int {
            val no = esperarNo(texto) { (it.text?.toString() == texto || it.contentDescription?.toString() == texto) }
            return Rect().also(no::getBoundsInScreen).top
        }

        fun aguardarPosicao(texto: String, posicao: Int) {
            aguardar("posição de $texto") {
                visiveis().any { no ->
                    (no.text?.toString() == texto || no.contentDescription?.toString() == texto) && kotlin.math.abs(Rect().also(no::getBoundsInScreen).top - posicao) <= 12
                }
            }
        }

        fun rolarAte(texto: String, paraFrente: Boolean) = rolarAte(paraFrente) { it.text?.toString() == texto || it.contentDescription?.toString() == texto }
        fun rolarAteCampo() = rolarAte(false) { it.isEditable }

        private fun rolarAte(paraFrente: Boolean, alvo: (AccessibilityNodeInfo) -> Boolean) {
            repeat(10) {
                val nos = visiveis()
                if (nos.any(alvo)) return
                val area = nos.filter { it.isScrollable }
                    .map { Rect().also(it::getBoundsInScreen) }.maxByOrNull { it.height() }
                check(area != null && area.height() > 300) {
                    "Lista não rolável: " + nos.mapNotNull { it.text?.toString() ?: it.contentDescription?.toString() }
                }
                val x = area.exactCenterX()
                val de = area.top + area.height() * if (paraFrente) .78f else .30f
                val ate = area.top + area.height() * if (paraFrente) .30f else .78f
                val inicio = SystemClock.uptimeMillis()
                fun enviar(acao: Int, y: Float) {
                    val evento = MotionEvent.obtain(inicio, SystemClock.uptimeMillis(), acao, x, y, 0)
                    evento.source = InputDevice.SOURCE_TOUCHSCREEN
                    try { check(automacao.injectInputEvent(evento, true)) } finally { evento.recycle() }
                }
                enviar(MotionEvent.ACTION_DOWN, de)
                for (i in 1..12) {
                    SystemClock.sleep(30)
                    enviar(MotionEvent.ACTION_MOVE, de + (ate - de) * i / 12)
                }
                enviar(MotionEvent.ACTION_UP, ate)
                SystemClock.sleep(450)
            }
            error("Item não encontrado após rolar: " + visiveis().mapNotNull { it.text?.toString() ?: it.contentDescription?.toString() })
        }

        fun aguardarConsulta() {
            aguardarTexto("Cole o link de um vídeo, Short ou playlist.")
        }

        fun aguardarTela(destino: String) {
            // Os rótulos do rodapé continuam presentes em todas as abas. Durante a
            // transição, o Compose também pode expor os dois conteúdos simultaneamente.
            aguardar(destino) {
                val nos = visiveis()
                val telas = buildSet {
                    if (nos.any { it.text?.toString() == "Cole o link de um vídeo, Short ou playlist." ||
                        it.isEditable && it.text?.toString() == rascunho }) add("Consultar")
                    if (nos.any { it.contentDescription?.toString() == "Abrir pasta de downloads" }) add("Biblioteca")
                    if (nos.any { it.text?.toString() == "Acompanhe e gerencie suas transferências." }) add("Downloads")
                    if (nos.any { it.text?.toString() == "Armazenamento" }) add("Configurações")
                }
                val rodape = nos.any { it.text?.toString() == "Downloads" }
                val voltar = nos.any { it.contentDescription?.toString() == "Voltar" }
                val configuracoes = destino == "Configurações"
                telas == setOf(destino) && rodape != configuracoes && voltar == configuracoes
            }
        }

        private fun esperarNo(
            nome: String,
            corresponde: (AccessibilityNodeInfo) -> Boolean,
        ): AccessibilityNodeInfo {
            var encontrado: AccessibilityNodeInfo? = null
            aguardar(nome) {
                encontrado = visiveis().firstOrNull(corresponde)
                encontrado != null
            }
            return checkNotNull(encontrado)
        }

        private fun visiveis(): List<AccessibilityNodeInfo> {
            val raiz = automacao.rootInActiveWindow ?: return emptyList()
            if (raiz.packageName?.toString() != pacote) return emptyList()
            val nos = mutableListOf<AccessibilityNodeInfo>()
            fun visitar(no: AccessibilityNodeInfo) {
                if (no.isVisibleToUser) nos.add(no)
                for (indice in 0 until no.childCount) no.getChild(indice)?.let(::visitar)
            }
            visitar(raiz)
            return nos
        }
    }

    private companion object {
        fun aguardar(descricao: String, pronto: () -> Boolean) {
            val limite = SystemClock.uptimeMillis() + 15_000
            while (!pronto()) {
                check(SystemClock.uptimeMillis() < limite) { "Tempo esgotado aguardando $descricao" }
                SystemClock.sleep(50)
            }
        }
    }
}
