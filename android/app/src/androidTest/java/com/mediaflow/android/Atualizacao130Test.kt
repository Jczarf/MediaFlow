package com.mediaflow.android

import android.app.Application
import android.media.MediaMetadataRetriever
import androidx.core.content.pm.PackageInfoCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.motor.Origem

/**
 * Atualização 1.2.0 (24) → 1.3.0 (25) sobre os mesmos dados, somente no pacote isolado.
 *
 * Fase `-e atualizacao130 preparar`, com o app e o teste compilados na 1.2.0: grava
 * pelos [Registros] uma biblioteca com mídia local sintética, coleção, tarefa pendente e
 * registro não interpretado, e guarda os hashes. Depois, `adb install -r` do app 1.3.0
 * isolado, sem desinstalar. Fase `-e atualizacao130 verificar`, compilada na 1.3.0:
 * confere os bytes, abre a [Biblioteca], aguarda a recuperação e confere dados e roundtrip.
 */
@RunWith(AndroidJUnit4::class)
class Atualizacao130Test {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as Application
    private val nome = "ensaio-atualizacao-130"
    private val perfil get() = File(app.filesDir, nome)
    private val arquivoRegistros get() = File(perfil, "registros.json")
    private val referencia get() = File(app.filesDir, "$nome-referencia.json")

    private val idMidia = "a1300000-1300-4130-8130-000000000001"
    private val idPendente = "a1300000-1300-4130-8130-000000000002"
    private val tituloMidia = "Mídia local de atualização 1.3.0"
    private val tituloPendente = "Tarefa pendente de atualização 1.3.0"
    private val nomeColecao = "Coleção de atualização 1.3.0"
    private val concluido = 1_766_016_000_000L
    private val preservado =
        """{"id":"registro-nao-interpretado-130","titulo":"Registro de versão futura","campo_futuro":{"nivel":3,"itens":["a","b"]}}"""

    private data class Versao(val nome: String, val codigo: Long, val instalacao: Long, val atualizacao: Long)

    private fun versaoInstalada(): Versao {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        // As compilações isoladas acrescentam um sufixo ao nome da versão (ex.: 1.2.0-desempenho).
        return Versao(info.versionName.orEmpty().substringBefore('-'), PackageInfoCompat.getLongVersionCode(info), info.firstInstallTime, info.lastUpdateTime)
    }

    private fun exigirFase(esperada: String) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("atualizacao130") == esperada)
        check(app.packageName != "com.mediaflow.android") { "Use somente o pacote isolado; o APK oficial não pode ser usado." }
    }

    private fun hashArquivo(arquivo: File) = arquivo.inputStream().use(::hashDe)

    @Test fun preparar() = runBlocking {
        exigirFase("preparar")
        val versao = versaoInstalada()
        assertEquals("A fase preparar exige o app 1.2.0 isolado.", "1.2.0", versao.nome)
        assertEquals(24L, versao.codigo)

        perfil.deleteRecursively()
        referencia.delete()
        app.deleteSharedPreferences(nome)
        // Chaves e valores gravados pela 1.2.0; a conferência fica em PreferenciaVideoTest.
        assertTrue(app.getSharedPreferences(nome, 0).edit().putString("tema", "Escura").putString("origem", "tiktok")
            .putInt("notificacoes_pedidos", 1).putLong("biblioteca_vista", concluido).commit())
        val pasta = File(perfil, "midia").apply { check(mkdirs()) }

        val dados = ins.context.assets.open("sintetico.mp3").use { it.readBytes() }
        val arquivo = File(pasta, "$idMidia.mp3").apply { writeBytes(dados) }
        val copia = hashArquivo(arquivo)
        assertEquals(dados.size.toLong(), copia.bytes)
        val retriever = MediaMetadataRetriever()
        val duracao = try {
            retriever.setDataSource(arquivo.absolutePath)
            assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
            requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
        } finally {
            retriever.release()
        }
        assertTrue("Mídia sintética sem duração", duracao > 0)

        val midia = Midia(idMidia, tituloMidia, "", Estado.Disponivel,
            arquivo = arquivo.name, formato = "mp3", tamanho = copia.bytes, audio = true,
            duracao = duracao, concluido = concluido, sha256 = copia.sha256)
        val pendente = Midia(idPendente, tituloPendente, "https://www.youtube.com/watch?v=abcdefghijk", Estado.Pendente,
            formato = "mp3", opcao = "mp3", audio = true, plataforma = Origem.YouTube.id)
        val midias = listOf(midia, pendente)
        val org = OrganizacaoBiblioteca().criar(midias, listOf(idMidia), nomeColecao)
        val colecao = requireNotNull(org.colecao(midia))

        val registros = Registros(arquivoRegistros)
        registros.gravar(midias, listOf(preservado), org)
        val lida = registros.ler() as Registros.Leitura.Lida
        assertEquals(midias, lida.midias)
        assertEquals(org, lida.organizacao)
        assertTrue(equivalente(JSONObject(preservado), JSONObject(lida.preservados.single())))

        val hashRegistros = hashArquivo(arquivoRegistros)
        JSONObject()
            .put("versao_origem", versao.nome).put("codigo_origem", versao.codigo)
            .put("primeira_instalacao", versao.instalacao).put("ultima_atualizacao", versao.atualizacao)
            .put("registros_sha256", hashRegistros.sha256).put("registros_bytes", hashRegistros.bytes)
            .put("midia_sha256", copia.sha256).put("midia_bytes", copia.bytes).put("duracao", midia.duracao)
            .put("colecao_id", colecao.id).put("colecao_nome", colecao.nome)
            .let { referencia.writeText(it.toString()) }

        assertEquals(copia, hashArquivo(arquivo))
        println("ATUALIZACAO130_PREPARADA=${app.packageName} ${versao.nome}")
        println("ATUALIZACAO130_REGISTROS_SHA256=${hashRegistros.sha256}")
        println("ATUALIZACAO130_MIDIA_SHA256=${copia.sha256}")
    }

    @Test fun verificar() = runBlocking {
        exigirFase("verificar")
        assertTrue("Execute antes a fase preparar com a 1.2.0.", referencia.isFile)
        val ref = JSONObject(referencia.readText())
        val versao = versaoInstalada()
        assertEquals("A fase verificar exige o app 1.3.0 isolado.", "1.3.0", versao.nome)
        assertEquals(25L, versao.codigo)
        assertEquals("1.2.0", ref.getString("versao_origem"))
        assertEquals("O pacote foi reinstalado, não atualizado.", ref.getLong("primeira_instalacao"), versao.instalacao)
        assertTrue("O pacote não foi atualizado após a preparação.", versao.atualizacao > ref.getLong("ultima_atualizacao"))

        // A atualização não pode tocar nos dados.
        val arquivo = File(perfil, "midia/$idMidia.mp3")
        val registrosAntes = hashArquivo(arquivoRegistros)
        assertEquals(ref.getString("registros_sha256"), registrosAntes.sha256)
        assertEquals(ref.getLong("registros_bytes"), registrosAntes.bytes)
        val copia = hashArquivo(arquivo)
        assertEquals(ref.getString("midia_sha256"), copia.sha256)
        assertEquals(ref.getLong("midia_bytes"), copia.bytes)
        val textoOriginal = arquivoRegistros.readText()

        val registros = Registros(arquivoRegistros)
        val lida = registros.ler() as Registros.Leitura.Lida
        assertEquals(listOf(idMidia, idPendente), lida.midias.map { it.id })
        assertTrue(equivalente(JSONObject(preservado), JSONObject(lida.preservados.single())))

        val biblioteca = Biblioteca(app, perfil, preferencias = app.getSharedPreferences(nome, 0), apresentacao = aceiteDeTeste(app, perfil))
        biblioteca.aguardarRecuperacao()
        assertNull(biblioteca.falhaGravacao.value)

        val porId = biblioteca.midias.value.associateBy { it.id }
        assertEquals(setOf(idMidia, idPendente), porId.keys)
        assertEquals(lida.midias, biblioteca.midias.value)
        val midia = porId.getValue(idMidia)
        assertEquals(tituloMidia, midia.titulo)
        assertEquals(Estado.Disponivel, midia.estado)
        assertEquals(arquivo.name, midia.arquivo)
        assertEquals("mp3", midia.formato)
        assertTrue(midia.audio)
        assertEquals(copia.sha256, midia.sha256)
        assertEquals(copia.bytes, midia.tamanho)
        assertEquals(ref.getLong("duracao"), midia.duracao)
        assertEquals(concluido, midia.concluido)
        assertFalse(midia.externa)
        assertTrue(biblioteca.acessivel(midia))
        val pendente = porId.getValue(idPendente)
        assertEquals(tituloPendente, pendente.titulo)
        assertEquals(Estado.Pendente, pendente.estado)
        assertEquals(Origem.YouTube.id, pendente.plataforma)
        assertEquals("", pendente.arquivo)
        assertEquals("", pendente.erro)

        val organizacao = biblioteca.organizacao.value
        assertEquals(lida.organizacao, organizacao)
        val colecao = requireNotNull(organizacao.colecao(midia))
        assertEquals(ref.getString("colecao_id"), colecao.id)
        assertEquals(ref.getString("colecao_nome"), colecao.nome)
        assertEquals(nomeColecao, colecao.nome)
        assertFalse(colecao.automatica)
        assertNull(organizacao.colecao(pendente))
        assertEquals(listOf(idMidia), organizacao.membros(biblioteca.midias.value, colecao.id).map { it.id })

        // Após a recuperação: mídia intacta e registros coerentes com o estado aberto.
        assertEquals(copia, hashArquivo(arquivo))
        val relida = registros.ler() as Registros.Leitura.Lida
        assertEquals(biblioteca.midias.value, relida.midias)
        assertEquals(organizacao, relida.organizacao)
        assertTrue(equivalente(JSONObject(preservado), JSONObject(relida.preservados.single())))
        val registrosDepois = hashArquivo(arquivoRegistros)

        // Roundtrip pela codificação da 1.3.0.
        val copiaRoundtrip = File(app.cacheDir, "$nome-roundtrip.json")
        try {
            Registros(copiaRoundtrip).gravar(relida.midias, relida.preservados, relida.organizacao)
            assertEquals(relida, Registros(copiaRoundtrip).ler())
            assertTrue("A codificação da 1.3.0 diverge dos registros da 1.2.0.",
                equivalente(JSONObject(textoOriginal), JSONObject(copiaRoundtrip.readText())))
            println("ATUALIZACAO130_ROUNDTRIP_BYTES_IGUAIS=${copiaRoundtrip.readText() == textoOriginal}")
        } finally {
            copiaRoundtrip.delete()
        }

        assertEquals(copia, hashArquivo(arquivo))
        println("ATUALIZACAO130_VERIFICADA=${app.packageName} ${ref.getString("versao_origem")} -> ${versao.nome}")
        println("ATUALIZACAO130_REGISTROS_REGRAVADOS=${registrosDepois != registrosAntes}")
    }

    /** Igualdade estrutural de JSON, sem depender da ordem das chaves. */
    private fun equivalente(a: Any?, b: Any?): Boolean = when {
        a is JSONObject && b is JSONObject -> {
            val chaves = a.keys().asSequence().toSet()
            chaves == b.keys().asSequence().toSet() && chaves.all { equivalente(a.get(it), b.get(it)) }
        }
        a is JSONArray && b is JSONArray -> a.length() == b.length() && (0 until a.length()).all { equivalente(a.get(it), b.get(it)) }
        a is Number && b is Number -> a.toString() == b.toString() || a.toDouble() == b.toDouble()
        else -> a == b
    }
}
