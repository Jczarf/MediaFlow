package com.mediaflow.android

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.ArmazenamentoNaoAutorizado
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.Destino
import com.mediaflow.android.armazenamento.DownloadBloqueado
import com.mediaflow.android.armazenamento.acessoDaArvore
import com.mediaflow.android.armazenamento.acessoDoProjeto
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.ConflitoDownload
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.VinculoDownload
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ConsultaPlaylist
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.ItemPlaylist
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.transferencias.FalhaAoGravarAutorizacao

/**
 * Política de downloads na camada de execução, com chamadas diretas à
 * Biblioteca (sem interface). Biblioteca e preferências próprias em `cache/`;
 * os dados do app não são tocados. O teste do MediaStore grava e apaga só
 * arquivos sintéticos que ele mesmo cria em Download/MediaFlow.
 */
@RunWith(AndroidJUnit4::class)
class PoliticaDownloadTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private lateinit var raiz: File
    private lateinit var nomePreferencias: String
    private lateinit var preferencias: SharedPreferences
    private val consulta = Consulta("https://exemplo.invalid/a.mp4", "A", "Link direto", opcoes = emptyList())
    private val opcao = Opcao("original", "mp4")
    private val arvore = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FOutra"

    @Before
    fun preparar() {
        raiz = File(app.cacheDir, "politica-${System.nanoTime()}").apply { mkdirs() }
        nomePreferencias = "politica-${System.nanoTime()}"
        preferencias = app.getSharedPreferences(nomePreferencias, Context.MODE_PRIVATE)
    }

    @After
    fun limpar() {
        raiz.deleteRecursively()
        app.deleteSharedPreferences(nomePreferencias)
    }

    /** Só as consultas ao Android sobre acesso podem ser substituídas; o resto é a Biblioteca real. */
    private fun biblioteca(prefs: SharedPreferences = preferencias, pasta: Acesso? = null, projeto: Acesso? = null) =
        Biblioteca(
            app, raiz, preferencias = prefs, apresentacao = aceiteDeTeste(app, raiz),
            acessoDaPasta = pasta?.let { a -> { _: Uri -> a } } ?: { acessoDaArvore(app, it) },
            acessoAoProjeto = projeto?.let { a -> { a } } ?: { acessoDoProjeto(app) },
        )

    private fun semTransferencia() {
        listOf("trabalhos", "pendentes", "midia").forEach { assertTrue(it, File(raiz, it).listFiles().orEmpty().isEmpty()) }
    }

    private fun aguardar(condicao: () -> Boolean) {
        val limite = System.currentTimeMillis() + 10_000
        while (!condicao()) {
            check(System.currentTimeMillis() < limite) { "tempo esgotado" }
            Thread.sleep(50)
        }
    }

    @Test
    fun inclusoesConcorrentesNaoDuplicamPedidoNaFila() {
        val b = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { b.aguardarRecuperacao() }
        val inicio = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val resultados = List(4) { pool.submit<Boolean> {
                inicio.await()
                try { b.adicionar(consulta, opcao); true } catch (_: ConflitoDownload) { false }
            } }
            inicio.countDown()
            assertEquals(1, resultados.count { it.get(10, java.util.concurrent.TimeUnit.SECONDS) })
            assertEquals(1, b.midias.value.size)
            val existente = b.midias.value.single()
            val conflito = assertThrows(ConflitoDownload::class.java) { b.adicionar(consulta, opcao, confirmados = setOf(existente.id)) }
            assertEquals(VinculoDownload.NaFila, conflito.correspondencias.single().vinculo)
            assertEquals(1, (Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida).midias.size)
        } finally { pool.shutdownNow() }
    }

    @Test
    fun aliasesTikTokResolvidosBloqueiamDuplicataMesmoAposReleitura() {
        val b = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { b.aguardarRecuperacao() }
        val destino = "https://www.tiktok.com/@perfil/video/123456789"
        val curta = Consulta("https://vm.tiktok.com/ABCDE/", "t", "TikTok", opcoes = emptyList(),
            idOrigem = "tiktok", origemResolvida = destino)
        val video = Opcao("720", "mp4", altura = 720)
        b.adicionar(curta, video)
        val relida = (Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida).midias.single()
        assertEquals(curta.origem, relida.origem)
        assertEquals(destino, relida.origemResolvida)
        val outra = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { outra.aguardarRecuperacao() }
        assertThrows(ConflitoDownload::class.java) { outra.adicionar(curta.copy(origem = destino, origemResolvida = ""), video) }
        assertThrows(ConflitoDownload::class.java) { outra.adicionar(curta.copy(origem = "https://vt.tiktok.com/FGHIJ/"), video) }
        assertEquals(1, outra.midias.value.size)
        outra.adicionar(curta.copy(origemResolvida = destino.replace("123456789", "987654321")), video)
        assertEquals(2, outra.midias.value.size)
    }

    @Test
    fun copiaConfirmadaPreservaRegistroEArquivoAnterior() {
        val id = "81111111-2222-4333-8444-555555555555"
        val arquivo = File(raiz, "midia/$id.mp3").apply { parentFile?.mkdirs() }
        InstrumentationRegistry.getInstrumentation().context.assets.open("sintetico.mp3").use { entrada ->
            arquivo.outputStream().use { entrada.copyTo(it) }
        }
        val bytes = arquivo.readBytes()
        val anterior = Midia(id, "Nome antigo", "https://youtu.be/abcdefghijk", Estado.Disponivel,
            arquivo = arquivo.name, formato = "mp3", opcao = "mp3", audio = true,
            grupo = "91111111-2222-4333-8444-555555555555", grupoTitulo = "Playlist anterior")
        Registros(File(raiz, "registros.json")).gravar(listOf(anterior), emptyList())
        val b = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { b.aguardarRecuperacao() }
        val nova = Consulta("https://www.youtube.com/watch?v=abcdefghijk", "Nome novo", "YouTube", duracao = 20, opcoes = emptyList(), idOrigem = "youtube")
        val audio = Opcao("mp3", "mp3", audio = true)
        val conflito = assertThrows(ConflitoDownload::class.java) { b.adicionar(nova, audio) }
        assertEquals(VinculoDownload.Disponivel, conflito.correspondencias.single().vinculo)
        assertEquals(id, conflito.correspondencias.single().midia.id)
        assertEquals(1, b.midias.value.size)
        b.adicionar(nova, audio, confirmados = setOf(id))
        assertEquals(2, b.midias.value.size)
        assertEquals(id, b.midias.value.first().id)
        assertEquals(Estado.Disponivel, b.midias.value.first().estado)
        assertNotEquals(id, b.midias.value.last().id)
        assertArrayEquals(bytes, arquivo.readBytes())
        assertThrows(ConflitoDownload::class.java) { b.adicionar(nova, audio, confirmados = setOf(id)) }
        assertEquals(2, b.midias.value.size)
        val outra = Opcao("720", "mp4", altura = 720)
        b.adicionar(nova, outra)
        assertEquals(3, b.midias.value.size)
    }

    @Test
    fun playlistNaoAutorizaRegistroQueSurgiuDepoisDaConferencia() {
        val id = "a1111111-2222-4333-8444-555555555555"
        val antigo = Midia(id, "Anterior", "https://youtu.be/abcdefghijk", Estado.Falhou,
            formato = "mp3", opcao = "mp3", audio = true)
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(listOf(antigo), emptyList())
        val b = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { b.aguardarRecuperacao() }
        val a = ItemPlaylist(1, "abcdefghijk", "A", 10, "", true)
        val novo = ItemPlaylist(2, "lmnopqrstuv", "B", 10, "", true)
        val lista = listOf(a, novo)
        val playlist = ConsultaPlaylist("https://www.youtube.com/playlist?list=PLabcdefghijk", "Lista", "", 2, false, lista)
        val confirmados = b.existentes(lista, "mp3").registrosConfirmaveis
        assertEquals(setOf(id), confirmados)
        val mesma = Consulta(a.url, a.titulo, "YouTube", opcoes = emptyList(), idOrigem = "youtube")
        b.adicionar(mesma, Opcao("mp3", "mp3", audio = true), confirmados = setOf(id))
        b.cancelar(b.midias.value.last().id)
        val consultaNova = Consulta(novo.url, novo.titulo, "YouTube", opcoes = emptyList(), idOrigem = "youtube")
        b.adicionar(consultaNova, Opcao("mp3", "mp3", audio = true))
        val tarefa = b.midias.value.last()
        b.cancelar(tarefa.id)
        assertEquals(Estado.Cancelado, b.midias.value.last().estado)
        assertEquals(0 to 2, b.adicionarPlaylist(playlist, lista, "mp3", confirmados))
        assertEquals(3, b.midias.value.size)
    }

    @Test
    fun playlistIgnoraAtivasMesmoComRepeticaoAutorizada() {
        val url = "https://youtu.be/abcdefghijk"
        val ativa = Midia("71111111-2222-4333-8444-555555555555", "A", url, Estado.Pendente, formato = "mp3", opcao = "mp3", audio = true)
        Registros(File(raiz, "registros.json")).gravar(listOf(ativa), emptyList())
        val b = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { b.aguardarRecuperacao() }
        val a = ItemPlaylist(1, "abcdefghijk", "A", 10, "", true)
        val novo = ItemPlaylist(2, "lmnopqrstuv", "B", 10, "", true)
        val lista = listOf(a, novo, novo.copy(posicao = 3))
        val playlist = ConsultaPlaylist("https://www.youtube.com/playlist?list=PLabcdefghijk", "Lista", "", 3, false, lista)
        assertEquals(setOf(a.id), b.existentes(lista, "mp3").naFila)
        assertEquals(1 to 2, b.adicionarPlaylist(playlist, lista, "mp3", b.existentes(lista, "mp3").registrosConfirmaveis))
        assertEquals(2, b.midias.value.size)
        assertEquals(0 to 3, b.adicionarPlaylist(playlist, lista, "mp3", b.existentes(lista, "mp3").registrosConfirmaveis))
        assertEquals(2, b.midias.value.size)
    }

    @Test
    fun instalacaoNovaUsaAPastaDoMediaFlowSemPedirNada() {
        val b = biblioteca()
        aguardar { b.inicializada.value }
        assertEquals(Destino.Projeto, b.destinoConfigurado())
        assertEquals(null, b.bloqueioAtual())                 // Android 10+: não há permissão a pedir
        assertEquals("Pasta do MediaFlow", b.pasta.value.nome)
        b.adicionar(consulta, opcao)
        assertEquals(1, b.midias.value.size)
    }

    @Test
    fun android8e9SemPermissaoNaoCriamNemExecutamTarefas() {
        val pendente = Midia("11111111-2222-4333-8444-555555555555", "Pendente", "https://exemplo.invalid/p.mp4", Estado.Pendente, opcao = "original")
        val falha = Midia("21111111-2222-4333-8444-555555555555", "Falha", "https://exemplo.invalid/f.mp4", Estado.Falhou, opcao = "original", erro = "x")
        Registros(File(raiz, "registros.json")).gravar(listOf(pendente, falha), emptyList())
        val b = biblioteca(projeto = Acesso.NaoAutorizado)
        assertEquals(Bloqueio.SemPermissao, b.bloqueioAtual())

        val erro = assertThrows(DownloadBloqueado::class.java) { b.adicionar(consulta, opcao) }
        assertEquals(ArmazenamentoNaoAutorizado, erro.message)
        val item = ItemPlaylist(1, "v1", "Vídeo", 10, "", true)
        val playlist = ConsultaPlaylist("https://www.youtube.com/playlist?list=PL", "Lista", "", 1, false, listOf(item))
        assertThrows(DownloadBloqueado::class.java) { b.adicionarPlaylist(playlist, listOf(item), "mp3") }
        assertThrows(DownloadBloqueado::class.java) { b.repetir(falha.id) }
        runBlocking { b.executarFila() }
        assertEquals(Estado.Pendente, b.midias.value.first { it.id == pendente.id }.estado)
        assertEquals(2, b.midias.value.size)
        semTransferencia()

        // Com a permissão concedida, a fila volta a rodar: o servidor inexistente vira espera, com aviso.
        val liberada = biblioteca(projeto = Acesso.Autorizado)
        runBlocking {
            val fila = launch(Dispatchers.IO) { liberada.executarFila() }
            fun tarefa() = liberada.midias.value.first { it.id == pendente.id }
            withTimeout(20_000) { while ("Nova tentativa" !in tarefa().erro) delay(20) }
            assertEquals(Estado.Pendente, tarefa().estado)
            fila.cancelAndJoin()
            assertEquals(Estado.Pendente, tarefa().estado)
        }
    }

    @Test
    fun cancelamentoDuranteConferenciaDeAcessoNaoReativaATarefa() {
        val item = Midia("41111111-2222-4333-8444-555555555555", "Pendente", "", Estado.Pendente, opcao = "original")
        Registros(File(raiz, "registros.json")).gravar(listOf(item), emptyList())
        val acao = java.util.concurrent.atomic.AtomicReference<(() -> Unit)?>(null)
        val b = Biblioteca(app, raiz, preferencias = preferencias, apresentacao = aceiteDeTeste(app, raiz),
            acessoAoProjeto = { acao.getAndSet(null)?.invoke(); Acesso.Autorizado })
        runBlocking { b.aguardarRecuperacao() }
        acao.set { b.cancelar(item.id) }

        runBlocking { b.executarFila() }

        assertEquals(Estado.Cancelado, b.midias.value.single().estado)
        assertEquals(Estado.Cancelado, (Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida).midias.single().estado)
        semTransferencia()
    }

    @Test
    fun repetirIndividualEGrupoNaoDuplicamPedidosAtivos() {
        val grupo = "81111111-2222-4333-8444-555555555555"
        val ativa = Midia("91111111-2222-4333-8444-555555555555", "A", "https://youtu.be/abcdefghijk",
            Estado.Pendente, formato = "mp4", opcao = "720", plataforma = "youtube")
        val falha = ativa.copy(id = "a1111111-2222-4333-8444-555555555555", grupo = grupo, estado = Estado.Falhou, opcao = "ate-720")
        val outra = falha.copy(id = "b1111111-2222-4333-8444-555555555555", origem = "https://youtu.be/lmnopqrstuv")
        val repetida = outra.copy(id = "c1111111-2222-4333-8444-555555555555")
        Registros(File(raiz, "registros.json")).gravar(listOf(ativa, falha, outra, repetida), emptyList())
        val b = biblioteca(projeto = Acesso.Autorizado)
        runBlocking { b.aguardarRecuperacao() }
        assertThrows(ErroMidia::class.java) { b.repetir(falha.id) }
        assertEquals(1, b.repetirFalhasGrupo(grupo))
        assertEquals(2, b.midias.value.count { it.estado == Estado.Pendente })
        assertEquals(0, b.repetirFalhasGrupo(grupo))
        assertEquals(Estado.Falhou, b.midias.value.first { it.id == repetida.id }.estado)
    }

    @Test
    fun exclusaoDuranteConferenciaParaRepetirNaoRecriaATarefa() {
        val item = Midia("51111111-2222-4333-8444-555555555555", "Falha", "https://exemplo.invalid/a.mp4", Estado.Falhou, opcao = "original")
        val registros = Registros(File(raiz, "registros.json"))
        registros.gravar(listOf(item), emptyList())
        val acao = java.util.concurrent.atomic.AtomicReference<(() -> Unit)?>(null)
        val b = Biblioteca(app, raiz, preferencias = preferencias, apresentacao = aceiteDeTeste(app, raiz),
            acessoAoProjeto = { acao.getAndSet(null)?.invoke(); Acesso.Autorizado })
        runBlocking { b.aguardarRecuperacao() }
        acao.set { b.remover(item.id) }

        b.repetir(item.id)

        assertTrue(b.midias.value.isEmpty())
        assertTrue((registros.ler() as Registros.Leitura.Lida).midias.isEmpty())
        semTransferencia()
    }

    @Test
    fun pastaEscolhidaSemPermissaoPersistidaNaoLiberaNemVoltaSozinhaParaAPastaDoMediaFlow() {
        preferencias.edit().putString("pasta_downloads", arvore).commit()
        val b = biblioteca()
        assertEquals(Bloqueio.AcessoRevogado, b.bloqueioAtual())
        assertThrows(DownloadBloqueado::class.java) { b.adicionar(consulta, opcao) }
        assertEquals(arvore, preferencias.getString("pasta_downloads", null))
        assertEquals(Bloqueio.Indisponivel, biblioteca(pasta = Acesso.Indisponivel).bloqueioAtual())
        assertEquals(null, biblioteca(pasta = Acesso.Autorizado).bloqueioAtual())
    }

    @Test
    fun reautorizarPastaAtualNaoExigeMigracaoDaBiblioteca() {
        val id = "31111111-2222-4333-8444-555555555556"
        val arquivo = File(raiz, "midia/$id.mp3").apply { parentFile?.mkdirs() }
        InstrumentationRegistry.getInstrumentation().context.assets.open("sintetico.mp3").use { e ->
            arquivo.outputStream().use { e.copyTo(it) }
        }
        val antiga = Midia(id, "Áudio", "", Estado.Disponivel, arquivo = arquivo.name, formato = "mp3", audio = true)
        Registros(File(raiz, "registros.json")).gravar(listOf(antiga), emptyList())
        preferencias.edit().putString("pasta_downloads", arvore).commit()
        val acesso = java.util.concurrent.atomic.AtomicReference(Acesso.NaoAutorizado)
        val b = Biblioteca(app, raiz, preferencias = preferencias, apresentacao = aceiteDeTeste(app, raiz), acessoDaPasta = { acesso.get() })
        runBlocking { b.aguardarRecuperacao() }
        assertEquals(Bloqueio.AcessoRevogado, b.bloqueioAtual())
        acesso.set(Acesso.Autorizado)
        val destino = Destino.Pasta(Uri.parse(arvore))
        assertEquals(1, runBlocking { b.planejarMudanca(destino) }.arquivos)
        assertEquals(null, runBlocking { b.aplicarPastaSelecionada(destino) })
        assertEquals(Acesso.Autorizado, b.pasta.value.acesso)
        assertEquals(destino, b.destinoConfigurado())
        assertEquals(1, b.midias.value.size)
        assertTrue(arquivo.isFile)
        val outra = Destino.Pasta(Uri.parse(arvore + "2"))
        assertEquals(1, runBlocking { b.aplicarPastaSelecionada(outra) }?.arquivos)
        assertEquals(destino, b.destinoConfigurado())
    }

    @Test
    fun voltarParaAPastaDoMediaFlowETrocaExplicita() {
        preferencias.edit().putString("pasta_downloads", arvore).commit()
        val b = biblioteca(pasta = Acesso.Autorizado)
        runBlocking { b.mudarPasta(Destino.Projeto, transferir = false, removerOriginais = false) }
        assertEquals(Destino.Projeto, b.destinoConfigurado())
        assertFalse(preferencias.contains("pasta_downloads"))
    }

    @Test
    fun falhaAoGravarAPastaEscolhidaMantemAPastaAnterior() {
        val b = biblioteca(PreferenciasSemGravacao(preferencias), pasta = Acesso.Autorizado)
        val erro = assertThrows(ErroMidia::class.java) {
            runBlocking { b.mudarPasta(Destino.Pasta(Uri.parse(arvore)), transferir = false, removerOriginais = false) }
        }
        assertEquals(FalhaAoGravarAutorizacao, erro.message)
        assertEquals(Destino.Projeto, biblioteca().destinoConfigurado())
    }

    @Test
    fun atualizacaoDa053PassaAUsarAPastaDoMediaFlowEPreservaMidiasAntigas() {
        val id = "31111111-2222-4333-8444-555555555555"
        File(raiz, "midia").mkdirs()
        InstrumentationRegistry.getInstrumentation().context.assets.open("sintetico.mp3").use { e ->
            File(raiz, "midia/$id.mp3").outputStream().use { e.copyTo(it) }
        }
        val antiga = Midia(id, "Áudio", "https://exemplo.org/a.mp3", Estado.Disponivel, arquivo = "$id.mp3", formato = "mp3", audio = true)
        Registros(File(raiz, "registros.json")).gravar(listOf(antiga), emptyList())
        preferencias.edit().putString("destino_confirmado", "padrao").putInt("politica_destino", 1).commit()
        val b = biblioteca()
        aguardar { b.inicializada.value }
        assertEquals(Destino.Projeto, b.destinoConfigurado())
        assertEquals(null, b.bloqueioAtual())
        assertTrue(b.acessivel(b.midias.value.single()))
        assertTrue(File(raiz, "midia/$id.mp3").isFile)
        assertFalse(preferencias.contains("destino_confirmado"))
        // A mídia antiga está fora da pasta atual e pode ser trazida por escolha do usuário.
        assertEquals(1, runBlocking { b.arquivosForaDaPasta() })
    }

    @Test
    fun pastaDoMediaFlowGravaSemSobrescreverEmCadaVersaoDoAndroid() {
        val armazem = ArmazemProjeto(app.contentResolver)
        val nome = "mediaflow-teste-${System.nanoTime()}.mp3"
        val dados = ByteArray(4_096) { it.toByte() }
        val primeiro = armazem.criar(nome, "audio/mpeg")
        armazem.escrever(primeiro).use { it.write(dados) }
        val segundo = armazem.criar(nome, "audio/mpeg")
        armazem.escrever(segundo).use { it.write(byteArrayOf(1, 2, 3)) }
        try {
            val prefixo = if (Build.VERSION.SDK_INT >= 29) "content://media/" else "file://"
            assertTrue(primeiro.documento.startsWith(prefixo))
            assertTrue(segundo.documento.startsWith(prefixo))
            // O MediaStore ou a reserva de um nome livre preserva os dois arquivos.
            assertNotEquals(armazem.atualizado(primeiro).nome, armazem.atualizado(segundo).nome)
            assertArrayEquals(dados, armazem.ler(primeiro).use { it.readBytes() })
            assertArrayEquals(byteArrayOf(1, 2, 3), armazem.ler(segundo).use { it.readBytes() })
            assertTrue(armazem.existe(primeiro))
            assertTrue(armazem.contem(primeiro))
        } finally {
            assertTrue(armazem.apagar(primeiro))
            armazem.apagar(segundo)
        }
        assertFalse(armazem.existe(primeiro))
    }
}

/** Preferências em que toda gravação síncrona falha, como num disco cheio. */
private class PreferenciasSemGravacao(private val real: SharedPreferences) : SharedPreferences by real {
    override fun edit(): SharedPreferences.Editor = Editor(real.edit())

    private class Editor(private val real: SharedPreferences.Editor) : SharedPreferences.Editor by real {
        override fun putString(key: String?, value: String?) = apply { real.putString(key, value) }
        override fun putInt(key: String?, value: Int) = apply { real.putInt(key, value) }
        override fun putBoolean(key: String?, value: Boolean) = apply { real.putBoolean(key, value) }
        override fun remove(key: String?) = apply { real.remove(key) }
        override fun commit() = false
        override fun apply() = Unit
    }
}
