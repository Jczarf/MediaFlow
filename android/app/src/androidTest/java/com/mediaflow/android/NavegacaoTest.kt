package com.mediaflow.android

import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.pm.ShortcutManagerCompat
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
            ui.abrir("Biblioteca")
            voltar()
            ui.aguardarTela("Consultar")
            ui.aguardarCampo("https://exemplo.invalid/navegacao")

            // Um teclado físico não pode levar o foco para a aba escondida: a doca deixaria de responder.
            ui.abrir("Biblioteca")
            repeat(6) { instrumentacao.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
            ui.aguardarTela("Biblioteca")
            ui.tocar("Baixar")
            ui.aguardarTela("Consultar")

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

    /** O atalho Biblioteca só trazia para a frente o app que outro atalho tinha aberto, na tela em que ele estava. */
    @Test
    fun atalhosDoIconeChegamAoAppJaAberto() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("atalhos") == "1")
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext.applicationContext as MediaFlowApp
        check(app.packageName != "com.mediaflow.android") { "Use somente o app isolado." }
        aceiteDeTeste(app, app.filesDir).salvarSobre(true)
        ins.runOnMainSync { app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1 }
        publicarAtalhos(app)
        val atalhos = ShortcutManagerCompat.getDynamicShortcuts(app).associate { it.id to it.intent }
        val ui = Interface(ins.uiAutomation, app.packageName)
        fun segurarOIconeE(atalho: String) = app.startActivity(Intent(atalhos.getValue(atalho)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        app.startActivity(abrirApp(app).putExtra("destino", "Downloads"))
        ui.aguardarTela("Consultar")
        repeat(2) {
            segurarOIconeE("biblioteca")
            ui.aguardarTela("Biblioteca")
            app.startActivity(abrirApp(app).putExtra("destino", "Downloads"))
            ui.aguardarTela("Consultar")
        }
        // Sem música nenhuma, "Continuar a música" explica e leva à Biblioteca.
        segurarOIconeE("musica")
        ui.aguardarTexto("Ainda não há músicas na biblioteca.")
        ui.aguardarTela("Biblioteca")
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
                val faixas = (1..if (grupo == 1) 8 else 1).map { faixa ->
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
                ui.aguardarTexto("Nenhuma mídia · 12 coleções")
                val colecao = "Abrir coleção Coleção Ensaio 1"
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
                // Numa coleção curta, a busca só tomaria o lugar das faixas.
                val curta = "Abrir coleção Coleção Ensaio 12"
                ui.rolarAte(curta, paraFrente = false)
                ui.tocar(curta)
                ui.aguardarDescricao("Voltar à biblioteca")
                ui.aguardarTexto("Faixa 12-1")
                ui.aguardarAusenciaTexto("Buscar nesta coleção")
                voltar()
                ui.aguardarAusenciaDescricao("Voltar à biblioteca")
                // Voltar de novo com a coleção ainda recolhendo é o mesmo pedido: a outra volta espera o cartão no lugar.
                ui.aguardarDescricao(curta)
                SystemClock.sleep(600)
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

    @Test
    fun playerSobreviveARecriacaoEABarraFicaOndeFoiSolta() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("navegacao_player") == "1")
        val ins = InstrumentationRegistry.getInstrumentation()
        val pacote = ins.targetContext.packageName
        check(pacote != "com.mediaflow.android") { "Use somente o app isolado." }
        val app = ins.targetContext.applicationContext as MediaFlowApp
        val registros = File(app.filesDir, "registros.json")
        check(!registros.exists()) { "Use uma instalação limpa." }
        val id = UUID.randomUUID().toString()
        val arquivo = File(app.filesDir, "midia/$id.mp3").apply { parentFile?.mkdirs() }
        try {
            ins.context.assets.open("sintetico-20s.mp3").use { entrada -> arquivo.outputStream().use { entrada.copyTo(it) } }
            val hash = arquivo.inputStream().use(::hashDe)
            Registros(registros).gravar(
                listOf(Midia(id, "Faixa do ensaio", "", Estado.Disponivel, arquivo = arquivo.name, formato = "mp3", audio = true,
                    tamanho = hash.bytes, sha256 = hash.sha256, concluido = 1)), emptyList(),
            )
            aceiteDeTeste(app, app.filesDir).salvarSobre(true)
            ins.runOnMainSync { app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1 }
            val ui = Interface(ins.uiAutomation, pacote)
            ActivityScenario.launch(MainActivity::class.java).use { atividade ->
                atividade.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                ui.abrir("Biblioteca")
                ui.tocar("Faixa do ensaio")
                ui.aguardarTexto("Reprodutor de áudio")
                ui.tocar("Pausar")
                // Com a música parada, a barra e o tempo mostram a posição nova.
                ui.posicionar("Posição na faixa", .5f)
                ui.aguardarTexto("0:09")
                SystemClock.sleep(700)
                ui.aguardarTexto("0:09")
                ui.tocar("Faixa anterior")
                ui.aguardarTexto("0:00")
                ui.posicionar("Posição na faixa", .5f)
                ui.aguardarTexto("0:09")
                // Trocar o tema do aparelho recria a tela: o player volta aberto, na mesma posição, sem mostrar a Biblioteca antes.
                for (noite in listOf("yes", "no")) {
                    ins.uiAutomation.executeShellCommand("cmd uimode night $noite").close()
                    SystemClock.sleep(600)
                    ui.aguardarTextoSemPassarPor("Reprodutor de áudio", "Abrir pasta de downloads")
                    ui.aguardarTexto("0:09")
                }
                // Sair do app e voltar, também.
                atividade.moveToState(Lifecycle.State.CREATED)
                // A volta é outra sessão, e a janela de permissão dela cobriria o player.
                ins.runOnMainSync { app.sessoes.configuracaoApresentada = app.sessoes.sessao.value + 1 }
                atividade.moveToState(Lifecycle.State.RESUMED)
                ui.aguardarTextoSemPassarPor("Reprodutor de áudio", "Abrir pasta de downloads")
                ui.aguardarTexto("0:09")
                ui.voltarPeloSistema()
                ui.aguardarAusenciaTexto("Reprodutor de áudio")
                ui.aguardarDescricao("Encerrar reprodução")
            }
        } finally {
            ins.uiAutomation.executeShellCommand("cmd uimode night no").close()
            app.stopService(Intent(app, ServicoMusica::class.java))
            app.biblioteca.aguardarRecuperacao()
            app.biblioteca.removerVarios(listOf(id))
            if (arquivo.exists()) arquivo.delete()
            if (app.biblioteca.midias.value.isEmpty()) registros.delete()
        }
    }

    private class Interface(private val automacao: UiAutomation, private val pacote: String) {
        init { naTela = { visiveis().mapNotNull { it.text?.toString() ?: it.contentDescription?.toString() } } }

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
            // Enquanto uma página sai, o título dela pode ter o mesmo texto da aba: vale o que se toca.
            fun botaoDe(no: AccessibilityNodeInfo) = generateSequence(no) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
            // Um botão da página que ainda desliza muda de lugar e deixa de responder: só vale o que está parado.
            fun lugar(no: AccessibilityNodeInfo) = android.graphics.Rect().also(no::getBoundsInScreen)
            aguardar("toque em $rotulo") {
                val botao = visiveis().filter { it.text?.toString() == rotulo || it.contentDescription?.toString() == rotulo }.firstNotNullOfOrNull(::botaoDe)
                    ?: return@aguardar false
                val antes = lugar(botao)
                SystemClock.sleep(60)
                botao.refresh() && lugar(botao) == antes && botao.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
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

        /** Falha se [outro] aparecer na tela antes de [texto]. */
        fun aguardarTextoSemPassarPor(texto: String, outro: String) {
            aguardar(texto) {
                val nos = visiveis()
                val chegou = nos.any { it.text?.toString() == texto }
                check(chegou || nos.none { it.contentDescription?.toString() == outro }) { "$outro apareceu antes de $texto" }
                chegou
            }
        }

        fun posicionar(rotulo: String, valor: Float) {
            // O rótulo de um controle deslizante vem num nó filho dele.
            fun barraDe(no: AccessibilityNodeInfo) = generateSequence(no) { it.parent }.firstOrNull { it.rangeInfo != null }
            val barra = checkNotNull(barraDe(esperarNo(rotulo) { it.contentDescription?.toString() == rotulo && barraDe(it) != null }))
            val argumentos = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, valor) }
            check(barra.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, argumentos))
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
                    if (nos.any { it.text?.toString() == "Armazenamento" }) add("Configurações")
                }
                val rodape = nos.any { it.text?.toString() == "Baixar" }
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
            // O Android guarda os nós já lidos e às vezes perde o aviso de que um texto mudou: a tela diria uma coisa e o teste, outra.
            if (Build.VERSION.SDK_INT >= 34) automacao.clearCache()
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
        /** O que havia na tela quando a espera acabou: sem isto, a falha não diz onde o app parou. */
        var naTela: () -> List<String> = { emptyList() }

        fun aguardar(descricao: String, pronto: () -> Boolean) {
            val limite = SystemClock.uptimeMillis() + 15_000
            while (!pronto()) {
                check(SystemClock.uptimeMillis() < limite) { "Tempo esgotado aguardando $descricao; na tela: ${naTela()}" }
                SystemClock.sleep(50)
            }
        }
    }
}
