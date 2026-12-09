package com.mediaflow.android

import java.io.File
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.codificarRegistros
import com.mediaflow.android.biblioteca.decodificarListaLegada
import com.mediaflow.android.biblioteca.decodificarRegistros
import com.mediaflow.android.biblioteca.gravarAtomicamente

class RegistrosTest {
    private val id = "0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10"
    private val outro = "6a1d2c3b-4e5f-4a6b-8c7d-9e0f1a2b3c4d"

    @Test
    fun `grava e le os registros sem perder campos`() {
        val pasta = Files.createTempDirectory("registros").toFile()
        val registros = Registros(File(pasta, "registros.json"))
        val midia = Midia(
            id = id, titulo = "Aula", origem = "https://www.youtube.com/watch?v=abcdefghijk",
            estado = Estado.Disponivel, arquivo = "$id.mp4", formato = "mp4", tamanho = 42,
            opcao = "720", qualidade = "720p", duracao = 61, concluido = 1_700_000_000_000, plataforma = "youtube",
        )

        registros.gravar(listOf(midia), listOf("""{"id":"quebrado"}"""))
        val lida = registros.ler() as Registros.Leitura.Lida

        assertEquals(listOf(midia), lida.midias)
        assertEquals(listOf("""{"id":"quebrado"}"""), lida.preservados)
        assertFalse(File(pasta, "registros.json.tmp").exists())
    }

    @Test
    fun `destino resolvido e opcional e validado ao reler registros`() {
        val destino = "https://www.tiktok.com/@perfil/video/123456789"
        val midia = Midia(id, "t", "https://vm.tiktok.com/ABCDE/", plataforma = "tiktok", origemResolvida = destino)
        fun ler(texto: String) = (decodificarRegistros(texto) as Registros.Leitura.Lida).midias.single()
        val texto = codificarRegistros(listOf(midia))
        assertEquals(midia, ler(texto))
        val json = JSONObject(texto)
        val item = json.getJSONArray("midias").getJSONObject(0)
        item.remove("origem_resolvida")
        assertEquals(midia.copy(origemResolvida = ""), ler(json.toString()))
        item.put("origem_resolvida", "https://evil.example/video/123456789")
        assertEquals(midia.copy(origemResolvida = ""), ler(json.toString()))
    }

    @Test
    fun `arquivo ausente e arquivo corrompido sao situacoes distintas`() {
        val pasta = Files.createTempDirectory("registros").toFile()
        val arquivo = File(pasta, "registros.json")
        assertEquals(Registros.Leitura.Ausente, Registros(arquivo).ler())

        arquivo.writeText("""{"versao":1,"midias":[{"id":""")
        assertTrue(Registros(arquivo).ler() is Registros.Leitura.Ilegivel)
    }

    @Test
    fun `arquivo ilegivel e isolado sem ser apagado`() {
        val pasta = Files.createTempDirectory("registros").toFile()
        val arquivo = File(pasta, "registros.json").apply { writeText("lixo") }

        val isolado = Registros(arquivo).isolar("1")

        assertEquals("lixo", isolado!!.readText())
        assertFalse(arquivo.exists())
    }

    @Test
    fun `registros de versao futura nao sao reinterpretados`() {
        val leitura = decodificarRegistros("""{"versao":99,"midias":[]}""")
        assertTrue(leitura is Registros.Leitura.Ilegivel)
    }

    @Test
    fun `registro invalido e preservado e os demais continuam legiveis`() {
        val texto = JSONObject().put("versao", 1).put("midias", JSONArray()
            .put(JSONObject().put("id", id).put("titulo", "Bom").put("origem", "x").put("estado", "Disponivel")
                .put("arquivo", "$id.mp3").put("formato", "mp3"))
            .put(JSONObject().put("id", "nao-e-uuid").put("titulo", "Ruim"))
            .put("texto solto")
            .put(JSONObject().put("id", id).put("titulo", "Duplicado")),
        ).toString()

        val lida = decodificarRegistros(texto) as Registros.Leitura.Lida

        assertEquals(listOf("Bom"), lida.midias.map { it.titulo })
        assertEquals(3, lida.preservados.size)
        assertTrue(lida.preservados.any { "nao-e-uuid" in it })
    }

    @Test
    fun `estado desconhecido e campos ausentes tem valores seguros`() {
        val lida = decodificarListaLegada("""[{"id":"$id","estado":"Futuro"}]""") as Registros.Leitura.Lida
        val midia = lida.midias.single()

        assertEquals(Estado.Interrompido, midia.estado)
        assertEquals("Mídia", midia.titulo)
        assertEquals("", midia.arquivo)
    }

    @Test
    fun `nome de arquivo com caminho e descartado do registro`() {
        val lida = decodificarListaLegada(
            """[{"id":"$id","titulo":"t","origem":"o","estado":"Disponivel","arquivo":"../../shared_prefs/x.xml"}]""",
        ) as Registros.Leitura.Lida
        assertEquals("", lida.midias.single().arquivo)
    }

    @Test
    fun `le a lista da versao 0_3_0 gravada em SharedPreferences`() {
        // Formato exato produzido por Biblioteca.salvar() na versão 0.3.0.
        val antigo = JSONArray()
            .put(JSONObject().put("id", id).put("titulo", "Big Buck Bunny").put("origem", "https://exemplo.org/bbb.mp4")
                .put("estado", "Disponivel").put("arquivo", "$id.mp4").put("formato", "mp4").put("tamanho", 1234)
                .put("erro", "").put("opcao", "original").put("qualidade", "").put("audio", false)
                .put("miniatura", "").put("duracao", 10).put("concluido", 99))
            .put(JSONObject().put("id", outro).put("titulo", "Em andamento").put("origem", "o")
                .put("estado", "Salvando").put("arquivo", "").put("formato", "mp3"))
            .toString()

        val lida = decodificarListaLegada(antigo) as Registros.Leitura.Lida

        assertEquals(listOf(Estado.Disponivel, Estado.Interrompido), lida.midias.map { it.estado })
        assertEquals("$id.mp4", lida.midias[0].arquivo)
        assertTrue(lida.midias[1].audio)
        assertTrue(lida.preservados.isEmpty())
    }

    @Test
    fun `gravacao atomica preserva o conteudo anterior quando falha`() {
        val pasta = Files.createTempDirectory("registros").toFile()
        val destino = File(pasta, "registros.json").apply { writeText("anterior") }
        File(pasta, "registros.json.tmp").mkdirs() // impede a criação do temporário

        runCatching { gravarAtomicamente(destino, "novo".toByteArray()) }

        assertEquals("anterior", destino.readText())
    }

    @Test
    fun `enospc do kernel conserva o registro anterior e permite nova gravacao`() {
        val dispositivo = File("/dev/full")
        org.junit.Assume.assumeTrue(dispositivo.exists() && dispositivo.canWrite())
        val pasta = Files.createTempDirectory("registros-enospc").toFile()
        try {
            val destino = File(pasta, "registros.json").apply { writeText("anterior") }
            val temporario = File(pasta, "registros.json.tmp")
            Files.createSymbolicLink(temporario.toPath(), dispositivo.toPath())
            org.junit.Assert.assertThrows(java.io.IOException::class.java) {
                gravarAtomicamente(destino, "novo".toByteArray())
            }
            assertEquals("anterior", destino.readText())
            assertTrue(!Files.exists(temporario.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
            gravarAtomicamente(destino, "novo".toByteArray())
            assertEquals("novo", destino.readText())
        } finally {
            pasta.deleteRecursively()
        }
    }

    @Test
    fun `campos de armazenamento da 0_5_0 e registros antigos`() {
        val id = "0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10"
        val sha = "a".repeat(64)
        val externa = Midia(
            id, "Faixa", "https://x.com/i/status/1", Estado.Disponivel, arquivo = "Faixa.mp3", formato = "mp3",
            documento = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FFaixa.mp3",
            sha256 = sha, pendente = "", plataforma = "twitter",
        )
        val lida = (decodificarRegistros(codificarRegistros(listOf(externa))) as Registros.Leitura.Lida).midias.single()
        assertEquals(externa, lida)
        assertTrue(lida.externa)
        // Registro da 0.4.1: sem os campos novos, continua na pasta padrão.
        val antigo = JSONObject().put("versao", 1).put("midias", JSONArray().put(
            JSONObject().put("id", id).put("titulo", "A").put("origem", "").put("estado", "Disponivel")
                .put("arquivo", "$id.mp4").put("formato", "mp4"),
        )).toString()
        val legado = (decodificarRegistros(antigo) as Registros.Leitura.Lida).midias.single()
        assertEquals(Local("$id.mp4", ""), legado.local)
        assertEquals("", legado.sha256)
        // Valores inválidos não viram caminhos: documento só content://, pendente só nome simples.
        val invalido = JSONObject().put("versao", 1).put("midias", JSONArray().put(
            JSONObject().put("id", id).put("documento", "file:///sdcard/x.mp3").put("sha256", "123")
                .put("pendente", "../registros.json"),
        )).toString()
        val limpo = (decodificarRegistros(invalido) as Registros.Leitura.Lida).midias.single()
        assertEquals(Triple("", "", ""), Triple(limpo.documento, limpo.sha256, limpo.pendente))
    }

    @Test
    fun `trecho e download inteiro guardado sobrevivem a gravacao`() {
        val pasta = Files.createTempDirectory("registros").toFile()
        val registros = Registros(File(pasta, "registros.json"))
        val midia = Midia(
            id = id, titulo = "Aula", origem = "https://www.youtube.com/watch?v=abcdefghijk", estado = Estado.Interrompido,
            formato = "mp3", opcao = "mp3", plataforma = "youtube", trechoInicio = 150, trechoFim = 540, fonte = "$id.inteiro.mp3",
        )
        registros.gravar(listOf(midia), emptyList())
        assertEquals(listOf(midia), (registros.ler() as Registros.Leitura.Lida).midias)
        // Registros anteriores à 0.5.6 e valores incoerentes: mídia inteira, sem fonte.
        val estranho = JSONObject().put("versao", 1).put("midias", JSONArray().put(
            JSONObject().put("id", id).put("trecho_inicio", 90).put("trecho_fim", 30).put("fonte", "../x"),
        )).toString()
        val lido = (decodificarRegistros(estranho) as Registros.Leitura.Lida).midias.single()
        assertEquals(Triple(-1L, -1L, ""), Triple(lido.trechoInicio, lido.trechoFim, lido.fonte))
    }
}
