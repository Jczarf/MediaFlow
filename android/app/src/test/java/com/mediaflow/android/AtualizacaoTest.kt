package com.mediaflow.android

import java.io.IOException
import java.net.UnknownHostException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mediaflow.android.sistema.Atualizador
import com.mediaflow.android.sistema.FalhaVerificacao
import com.mediaflow.android.sistema.RespostaRecusada
import com.mediaflow.android.sistema.SessaoAtualizacao
import com.mediaflow.android.sistema.maisNova
import com.mediaflow.android.sistema.pedeVersaoNova

class AtualizacaoTest {
    @get:Rule val pasta = TemporaryFolder()
    private var instante = Instant.parse("2027-01-10T12:00:00Z")
    private var resposta: () -> String = { lista(release("0.9.0")) }
    private var pedidos = mutableListOf<String>()
    private val base = "https://github.com/Jczarf/MediaFlow"

    private fun release(versao: String, tag: String = "android-v$versao", rascunho: Boolean = false, previa: Boolean = false, apk: Boolean = true) =
        JSONObject().put("tag_name", tag).put("draft", rascunho).put("prerelease", previa).put("published_at", "2027-01-09T10:00:00Z")
            .put("body", "Texto.\r\n\r\n## Destaques\r\n\r\n- **Um:** com [link](https://exemplo.invalid).\r\n- Dois\r\n  continua\r\n\r\n<details>\r\n- fora")
            .put("assets", JSONArray().apply {
                if (apk) put(JSONObject().put("name", "MediaFlow-$versao-android.apk").put("state", "uploaded").put("size", 43_000_000))
            })

    private fun lista(vararg releases: Any) = JSONArray(releases.toList()).toString()

    private fun abrir(atual: String = "0.8.0", raiz: java.io.File = pasta.root) =
        Atualizador(raiz, base, atual, { pedidos += it; resposta() }, { instante })

    private fun passar(horas: Long) { instante = instante.plus(Duration.ofHours(horas)) }

    private fun Atualizador.checar(manual: Boolean = false) = runBlocking {
        if (manual) verificar() else {
            verificarAutomaticamente(SessaoAtualizacao())
            estado.value
        }
    }

    private fun Atualizador.automatica(sessao: SessaoAtualizacao) = runBlocking { verificarAutomaticamente(sessao) }

    @Test
    fun `escolhe a maior versao do Android e ignora o resto`() {
        val texto = lista(release("0.9.0"), release("0.10.0"), release("3.0.0", tag = "computador-v3.0.0"), release("4.0.0", rascunho = true),
            release("5.0.0", previa = true), release("6.0.0", tag = "android-v6.0"), JSONObject(), "lixo")
        assertEquals("0.10.0", maisNova(texto, "0.8.0")?.versao)
        assertNull(maisNova(texto, "0.10.0"))
        assertNull(maisNova(texto, "desenvolvimento"))
        assertEquals(listOf("Um: com link.", "Dois continua"), maisNova(texto, "0.8.0")?.destaques)
        assertThrows(FalhaVerificacao::class.java) { maisNova("""{"message":"Not Found"}""", "0.8.0") }
        assertThrows(FalhaVerificacao::class.java) { maisNova("<html>", "0.8.0") }
    }

    @Test
    fun `consulta uma vez por sessao so a API do GitHub e monta enderecos oficiais`() {
        val a = abrir()
        val sessao = SessaoAtualizacao()
        assertEquals("0.9.0", a.automatica(sessao))
        val novidade = a.estado.value.novidade!!
        assertTrue(a.estado.value.mostrar)
        assertEquals("$base/releases/download/android-v0.9.0/MediaFlow-0.9.0-android.apk", a.arquivo(novidade))
        assertEquals("$base/releases/tag/android-v0.9.0", a.pagina(novidade))
        passar(25)
        assertNull(a.automatica(sessao))
        assertEquals(listOf("https://api.github.com/repos/Jczarf/MediaFlow/releases?per_page=30"), pedidos)
        resposta = { lista(release("0.9.0", apk = false)) }
        assertNull(a.arquivo(a.checar().novidade!!))
        assertEquals(2, pedidos.size)
    }

    @Test
    fun `adiar volta em sete dias, ignorar so na proxima versao`() {
        val a = abrir()
        a.checar()
        a.adiar()
        passar(24 * 7 - 1)
        assertFalse(abrir().estado.value.mostrar)
        passar(2)
        a.reavaliar()
        assertTrue(a.estado.value.mostrar)
        a.ignorar()
        passar(24 * 90)
        assertFalse(a.checar().mostrar)
        resposta = { lista(release("0.9.1")) }
        passar(48)
        assertTrue(a.checar().mostrar)
    }

    @Test
    fun `baixar e nao instalar lembra no dia seguinte e instalar encerra`() {
        val a = abrir()
        a.checar()
        a.ignorar()
        a.baixar()
        assertTrue(a.estado.value.baixada)
        assertFalse(a.estado.value.mostrar)
        passar(25)
        assertTrue(abrir().estado.value.mostrar)
        assertNull(abrir(atual = "0.9.0").estado.value.novidade)
    }

    @Test
    fun `falha automatica e silenciosa e a pedida explica`() {
        val a = abrir()
        a.checar()
        for ((erro, trecho) in listOf(
            UnknownHostException("x") to "internet", IOException("x") to "internet", SecurityException("x") to "internet",
            RespostaRecusada(403) to "limitou", RespostaRecusada(429) to "limitou", RespostaRecusada(404) to "não está disponível", RespostaRecusada(500) to "problemas",
        )) {
            passar(48)
            resposta = { throw erro }
            assertNull(a.automatica(SessaoAtualizacao()))
            assertEquals("0.9.0", a.estado.value.novidade?.versao)
            val falha = assertThrows(FalhaVerificacao::class.java) { a.checar(manual = true) }
            assertTrue(falha.message!!.contains(trecho))
        }
    }

    @Test
    fun `falha consome a tentativa e nova abertura pode tentar imediatamente`() {
        val a = abrir()
        val sessao = SessaoAtualizacao()
        resposta = { throw IOException("sem rede") }
        assertNull(a.automatica(sessao))
        resposta = { lista(release("0.9.0")) }
        assertNull(a.automatica(sessao))
        assertEquals(1, pedidos.size)
        // O mesmo Atualizador pode sobreviver ao encerramento da Activity.
        assertEquals("0.9.0", a.automatica(SessaoAtualizacao()))
        assertEquals(2, pedidos.size)
        assertEquals("0.9.0", abrir().automatica(SessaoAtualizacao()))
        assertEquals(3, pedidos.size)
    }

    @Test
    fun `consulta automatica funciona sem gravacao`() {
        val a = abrir(raiz = pasta.root.resolve("inexistente"))
        val sessao = SessaoAtualizacao()
        assertEquals("0.9.0", a.automatica(sessao))
        assertNull(a.automatica(sessao))
        assertEquals(1, pedidos.size)
    }

    @Test
    fun `desativada nao consulta nem mostra`() {
        val a = abrir()
        assertTrue(a.ativar(false))
        assertFalse(abrir().checar().mostrar)
        assertTrue(pedidos.isEmpty())
        assertEquals("0.9.0", a.checar(manual = true).novidade?.versao)
        assertFalse(a.estado.value.mostrar)
    }

    @Test
    fun `release retirada e arquivo adulterado nao quebram`() {
        val a = abrir()
        a.checar()
        passar(48)
        resposta = { "[]" }
        assertNull(a.checar().novidade)
        for (texto in listOf("{", "[]", """{"novidade":3,"ativada":"x"}""", """{"novidade":{"versao":"9.0.0/../x"}}""", """{"lembrar_em":7}""")) {
            pasta.root.resolve("atualizacao.json").writeText(texto)
            assertNull(abrir().estado.value.novidade)
            assertTrue(abrir().estado.value.ativada)
        }
    }

    @Test
    fun `sem gravacao a decisao vale na memoria e a preferencia informa`() {
        val a = abrir(raiz = pasta.root.resolve("inexistente"))
        a.checar()
        a.adiar()
        assertFalse(a.estado.value.mostrar)
        assertFalse(a.ativar(false))
    }

    @Test
    fun `so a falha de extrator pede versao nova`() {
        assertTrue(pedeVersaoNova("Falha ao processar o conteúdo do YouTube. Tente novamente; se persistir, o extrator pode estar desatualizado."))
        assertFalse(pedeVersaoNova("Vídeo privado."))
        assertFalse(pedeVersaoNova(null))
    }
}
