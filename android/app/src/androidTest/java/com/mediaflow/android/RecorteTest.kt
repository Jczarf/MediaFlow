package com.mediaflow.android

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.duracaoMs
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.transferencias.SufixoInteiro
import com.mediaflow.android.transferencias.Trecho
import com.mediaflow.android.transferencias.planejarRecorte
import com.mediaflow.android.transferencias.recorteConfere

/**
 * Recorte de trecho com o FFmpeg do APK e as situações de interrupção.
 *
 * Mídias sintéticas de 20 s (`sintetico-20s.*`, quadro-chave a cada 2 s no
 * MP4). A biblioteca e as preferências são próprias, em `cache/`; o que é
 * publicado na pasta do MediaFlow é apagado pelo próprio teste.
 */
@RunWith(AndroidJUnit4::class)
class RecorteTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val ativos = InstrumentationRegistry.getInstrumentation().context.assets
    private lateinit var raiz: File
    private lateinit var nomePreferencias: String
    private lateinit var preferencias: SharedPreferences
    private val publicadas = mutableListOf<Midia>()

    @Before
    fun preparar() {
        raiz = File(app.cacheDir, "recorte-${System.nanoTime()}").apply { mkdirs() }
        nomePreferencias = "recorte-${System.nanoTime()}"
        preferencias = app.getSharedPreferences(nomePreferencias, Context.MODE_PRIVATE)
    }

    @After
    fun limpar() {
        // Só o que este teste publicou na pasta do MediaFlow.
        publicadas.forEach { midia -> runCatching { ArmazemProjeto(app.contentResolver).apagar(midia.local) } }
        raiz.deleteRecursively()
        app.deleteSharedPreferences(nomePreferencias)
    }

    private fun copiarAtivo(nome: String, destino: File): File {
        destino.parentFile?.mkdirs()
        ativos.open(nome).use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        return destino
    }

    private fun aguardar(condicao: () -> Boolean) {
        val limite = System.currentTimeMillis() + 15_000
        while (!condicao()) {
            check(System.currentTimeMillis() < limite) { "tempo esgotado" }
            Thread.sleep(50)
        }
    }

    private fun abrir(vararg midias: Midia): Biblioteca {
        Registros(File(raiz, "registros.json")).gravar(midias.toList(), emptyList())
        return Biblioteca(app, raiz, apresentacao = aceiteDeTeste(app, raiz), preferencias = preferencias).also { aguardar { it.inicializada.value } }
    }

    private fun tarefa(formato: String, trecho: Trecho, estado: Estado = Estado.Interrompido) = UUID.randomUUID().toString().let { id ->
        Midia(
            id = id, titulo = "Sintético", origem = "https://www.youtube.com/watch?v=abcdefghijk", estado = estado,
            formato = formato, opcao = if (formato == "mp3") "mp3" else "1080", audio = formato == "mp3", plataforma = "youtube",
            trechoInicio = trecho.inicio, trechoFim = trecho.fim, fonte = "$id$SufixoInteiro$formato",
        )
    }

    @Test
    fun mp3RecortaNoSegundoExato() = runBlocking {
        val fonte = copiarAtivo("sintetico-20s.mp3", File(raiz, "fonte.mp3"))
        val saida = File(raiz, "trecho.mp3")
        val plano = planejarRecorte(Trecho(5, 12), duracaoMs(fonte))
        Motor(app).recortar(fonte, saida, plano, "mp3", raiz, Diagnostico(File(raiz, "diag")))
        assertTrue(validarMidia(saida, Esperado.Audio))
        val obtido = duracaoMs(saida)
        assertTrue("duração $obtido", recorteConfere(plano, obtido, video = false))
        assertTrue(fonte.isFile)
    }

    @Test
    fun mp4RecortaDoQuadroChaveAnteriorSemFaltarNada() = runBlocking {
        val fonte = copiarAtivo("sintetico-20s.mp4", File(raiz, "fonte.mp4"))
        val saida = File(raiz, "trecho.mp4")
        // Início em 5 s: o quadro-chave anterior é o de 4 s; o trecho pedido (8 s) vem inteiro.
        val plano = planejarRecorte(Trecho(5, 13), duracaoMs(fonte))
        Motor(app).recortar(fonte, saida, plano, "mp4", raiz, Diagnostico(File(raiz, "diag")))
        assertFalse(validarMidia(saida, Esperado.VideoComAudio, exigirMp4H264 = true))
        val obtido = duracaoMs(saida)
        assertTrue("duração $obtido", obtido in 8_000L..10_500L)
        assertTrue(recorteConfere(plano, obtido, video = true))
    }

    @Test
    fun recorteInterrompidoRecomecaSemBaixarDeNovoEApagaOInteiro() = retomarRecorte("sintetico-20s.mp4")

    /** O VP9 vertical em 1080p passa pelo mesmo recorte, e a saída continua em VP9. */
    @Test
    fun recorteInterrompidoDeVp9TambemRecomeca() {
        assertEquals("1080x1920", primeiroQuadro(copiarAtivo("sintetico-20s-vp9.mp4", File(raiz, "fonte.mp4"))))
        retomarRecorte("sintetico-20s-vp9.mp4")
    }

    private fun retomarRecorte(ativo: String) {
        val midia = tarefa("mp4", Trecho(5, 13))
        copiarAtivo(ativo, File(raiz, "pendentes/${midia.fonte}"))
        val b = abrir(midia)
        // Ao abrir: a tarefa interrompida com o inteiro guardado volta para a fila.
        assertEquals(Estado.Pendente, b.midias.value.single().estado)
        runBlocking { b.executarFila() }
        val pronta = b.midias.value.single().also { publicadas += it }
        assertEquals(pronta.erro, Estado.Disponivel, pronta.estado)
        assertEquals("", pronta.fonte)
        assertFalse(File(raiz, "pendentes/${midia.fonte}").exists())
        assertTrue(pronta.arquivo.startsWith("Sintético (0m05s–0m13s)"))
        assertTrue(pronta.duracao in 8L..11L)
        assertTrue(b.acessivel(pronta))
    }

    @Test
    fun trechoForaDaMidiaFalhaComMotivoEApagaOInteiro() {
        // A origem anunciou mais duração do que o arquivo tem (20 s).
        val midia = tarefa("mp3", Trecho(25, 30))
        copiarAtivo("sintetico-20s.mp3", File(raiz, "pendentes/${midia.fonte}"))
        val b = abrir(midia)
        runBlocking { b.executarFila() }
        val falha = b.midias.value.single()
        assertEquals(Estado.Falhou, falha.estado)
        assertTrue(falha.erro, falha.erro.startsWith("A mídia baixada tem 0:20; o trecho começa em 0:25."))
        assertEquals("", falha.fonte)
        assertFalse(File(raiz, "pendentes/${midia.fonte}").exists())
        assertTrue(File(raiz, "pendentes").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aberturaApagaInteirosQueNaoServemMais() {
        // Concluída na pasta do MediaFlow (o app desligou entre publicar e apagar o inteiro).
        val concluida = tarefa("mp3", Trecho(1, 2), Estado.Disponivel).copy(arquivo = "a.mp3", documento = "content://media/external/downloads/999999999")
        val cancelada = tarefa("mp3", Trecho(1, 2), Estado.Cancelado)
        val semArquivo = tarefa("mp3", Trecho(1, 2), Estado.Falhou)
        val falhaPorEspaco = tarefa("mp3", Trecho(1, 2), Estado.Falhou)
        for (m in listOf(concluida, cancelada, falhaPorEspaco)) copiarAtivo("sintetico.mp3", File(raiz, "pendentes/${m.fonte}"))
        val orfao = copiarAtivo("sintetico.mp3", File(raiz, "pendentes/${UUID.randomUUID()}${SufixoInteiro}mp3"))
        val b = abrir(concluida, cancelada, semArquivo, falhaPorEspaco)
        val porId = b.midias.value.associateBy { it.id }
        assertEquals("", porId.getValue(concluida.id).fonte)
        assertEquals("", porId.getValue(cancelada.id).fonte)
        assertEquals("", porId.getValue(semArquivo.id).fonte)
        // Falhou com o inteiro guardado (ex.: falta de espaço): fica para "Tentar novamente".
        assertEquals(falhaPorEspaco.fonte, porId.getValue(falhaPorEspaco.id).fonte)
        assertEquals(setOf(falhaPorEspaco.fonte), File(raiz, "pendentes").list().orEmpty().toSet())
        assertFalse(orfao.exists())
        // Tirar a tarefa do histórico apaga o inteiro: nada fica para o usuário limpar.
        b.limparHistorico()
        assertTrue(File(raiz, "pendentes").list().orEmpty().isEmpty())
    }

    @Test
    fun cancelarGrupoLimpaInteiroGuardadoDasTarefasPendentes() {
        val midia = tarefa("mp3", Trecho(1, 2), Estado.Pendente).copy(grupo = UUID.randomUUID().toString())
        val inteiro = copiarAtivo("sintetico.mp3", File(raiz, "pendentes/${midia.fonte}"))
        val b = abrir(midia)

        b.cancelarGrupo(midia.grupo)

        assertEquals(Estado.Cancelado, b.midias.value.single().estado)
        assertEquals("", b.midias.value.single().fonte)
        assertFalse(inteiro.exists())
        assertEquals(1, b.descartarGrupo(midia.grupo))
    }

    @Test
    fun descartarPlaylistCanceladaPreservaMidiasConcluidasEOutrosLotes() {
        val grupo = UUID.randomUUID().toString()
        fun item(estado: Estado, lote: String = grupo) = Midia(
            UUID.randomUUID().toString(), "Sintético", "https://www.youtube.com/watch?v=abcdefghijk",
            estado, formato = "mp3", audio = true, grupo = lote, grupoTitulo = "Música", plataforma = "youtube",
        )
        val arquivo = copiarAtivo("sintetico.mp3", File(raiz, "midia/concluido.mp3"))
        val bytes = arquivo.readBytes()
        val concluida = item(Estado.Disponivel).copy(arquivo = arquivo.name, tamanho = arquivo.length())
        val canceladas = List(50) { item(Estado.Cancelado) }
        val outras = item(Estado.Cancelado, UUID.randomUUID().toString())
        val b = abrir(concluida, outras, *canceladas.toTypedArray())
        assertEquals(50, b.descartarGrupo(grupo))
        assertEquals(setOf(concluida.id, outras.id), b.midias.value.map { it.id }.toSet())
        assertTrue(arquivo.readBytes().contentEquals(bytes))
        val gravadas = (Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida).midias
        assertEquals(setOf(concluida.id, outras.id), gravadas.map { it.id }.toSet())
        assertEquals(0, b.descartarGrupo(grupo))
    }

    @Test
    fun organizacaoPersistidaNaoAlteraArquivosNemLoteOriginal() {
        val grupo = UUID.randomUUID().toString()
        val a = copiarAtivo("sintetico.mp3", File(raiz, "midia/a.mp3"))
        val b = copiarAtivo("sintetico.mp3", File(raiz, "midia/b.mp3"))
        val bytes = a.readBytes()
        fun item(f: File, g: String) = Midia(UUID.randomUUID().toString(), f.name, "", Estado.Disponivel,
            arquivo = f.name, formato = "mp3", audio = true, tamanho = f.length(), grupo = g, grupoTitulo = "Playlist")
        val primeira = item(a, grupo)
        val segunda = item(b, "")
        val biblioteca = abrir(primeira, segunda)
        biblioteca.criarColecao(listOf(primeira.id, segunda.id), "Brega")
        val colecao = biblioteca.organizacao.value.grupos(biblioteca.midias.value).single()
        biblioteca.renomearColecao(colecao.id, "Rock")
        val lida = Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida
        assertEquals("Rock", lida.organizacao.colecao(primeira)?.nome)
        assertEquals(grupo, lida.midias.first().grupo)
        biblioteca.moverColecao(listOf(primeira.id), "")
        biblioteca.desagruparColecao(colecao.id)
        val final = Registros(File(raiz, "registros.json")).ler() as Registros.Leitura.Lida
        assertTrue(final.organizacao.grupos(final.midias).isEmpty())
        assertTrue(a.readBytes().contentEquals(bytes))
        assertTrue(b.readBytes().contentEquals(bytes))
        assertEquals(grupo, final.midias.first().grupo)
    }

    @Test
    fun adicionarConfereOTrechoDeNovo() {
        val b = abrir()
        val video = Opcao("1080", "mp4", altura = 1080)
        val consulta = Consulta("https://www.youtube.com/watch?v=abcdefghijk", "A", "YouTube", duracao = 600, opcoes = listOf(video), idOrigem = "youtube")
        b.adicionar(consulta, video, Trecho(150, 540))
        val criada = b.midias.value.single()
        assertEquals(Trecho(150, 540), criada.trecho)
        assertEquals(390L, criada.duracao)
        // Do início ao fim é a mídia inteira; além da duração, recusado.
        b.adicionar(consulta, video, Trecho(0, 600))
        assertEquals(null, b.midias.value.last().trecho)
        val erro = runCatching { b.adicionar(consulta, video, Trecho(0, 601)) }.exceptionOrNull()
        assertTrue(erro is ErroMidia)
        val direto = Consulta("https://exemplo.org/a.mp4", "A", "Link direto", duracao = 60, opcoes = emptyList())
        assertTrue(runCatching { b.adicionar(direto, Opcao("original", "mp4"), Trecho(1, 2)) }.exceptionOrNull() is ErroMidia)
        assertEquals(2, b.midias.value.size)
    }
}
