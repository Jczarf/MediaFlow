package com.mediaflow.android

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalTime
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.transferencias.ErroTemporario
import com.mediaflow.android.transferencias.Esperas
import com.mediaflow.android.transferencias.MotivoTemporario
import com.mediaflow.android.transferencias.ReservaDesconhecida
import com.mediaflow.android.transferencias.avisoDeEspera
import com.mediaflow.android.transferencias.cabeMaisUma
import com.mediaflow.android.transferencias.cabeORestante
import com.mediaflow.android.transferencias.motivoTemporario
import com.mediaflow.android.transferencias.origemNaFila
import com.mediaflow.android.transferencias.reservaDe

class RegrasDaFilaTest {
    private var agora = 0L
    private val esperas = Esperas { agora }
    private val margem = 512L * 1024 * 1024
    private fun tarefa(plataforma: String = "youtube", origem: String = "https://exemplo.com/a.mp4") =
        Midia(UUID.randomUUID().toString(), "Faixa", origem, Estado.Pendente, plataforma = plataforma)

    @Test
    fun duasPorOrigemETresNoTotal() {
        val yt = List(4) { tarefa() }
        val tk = List(2) { tarefa("tiktok") }
        val fila = yt + tk
        val escolhidas = mutableListOf<Midia>()
        while (true) escolhidas += esperas.escolher(fila, escolhidas.mapTo(HashSet()) { it.id }, escolhidas.map(::origemNaFila)) ?: break
        assertEquals(listOf(yt[0], yt[1], tk[0]), escolhidas)
        // Links diretos contam por servidor.
        assertEquals("exemplo.com", origemNaFila(tarefa("")))
        assertNull(esperas.escolher(listOf(tarefa("")), emptySet(), List(2) { "exemplo.com" }))
    }

    @Test
    fun quedaDeRedeParaAOrigemEDepoisDaVezAQuemTentouMenos() {
        val a = tarefa(); val b = tarefa(); val outra = tarefa("tiktok")
        val fila = listOf(a, b, outra)
        assertEquals(4_000L, (esperas.falhou(a.id, "youtube", MotivoTemporario.Rede) as Esperas.Decisao.Esperar).ms)
        // A que caiu junto não alonga a espera.
        agora = 1_000
        assertEquals(3_000L, (esperas.falhou(b.id, "youtube", MotivoTemporario.Rede) as Esperas.Decisao.Esperar).ms)
        assertEquals(outra, esperas.escolher(fila, emptySet(), emptyList()))
        assertEquals(3_000L, esperas.falta(setOf("youtube", "tiktok")))
        agora = 4_000
        assertNull(esperas.falta(setOf("youtube")))
        assertEquals(15_000L, (esperas.falhou(a.id, "youtube", MotivoTemporario.Rede) as Esperas.Decisao.Esperar).ms)
        agora = 19_000
        assertEquals(b, esperas.escolher(listOf(a, b), emptySet(), emptyList()))
        // Uma que passa zera a contagem da origem.
        esperas.funcionou(b.id, "youtube")
        assertEquals(4_000L, (esperas.falhou(a.id, "youtube", MotivoTemporario.Rede) as Esperas.Decisao.Esperar).ms)
    }

    @Test
    fun origemQueNuncaRespondeDesisteDeTodasDeUmaVez() {
        val ids = List(5) { "t$it" }
        val decisoes = ids.map { id -> esperas.falhou(id, "youtube", MotivoTemporario.Limite).also { agora += 500_000 } }
        assertTrue(decisoes.take(3).all { it is Esperas.Decisao.Esperar })
        assertEquals(Esperas.Decisao.DesistirDaOrigem, decisoes[3])
        // Um pedido novo recomeça do zero.
        assertEquals(45_000L, (decisoes[4] as Esperas.Decisao.Esperar).ms)
    }

    @Test
    fun pedidoRecusadoTentaMaisDuasVezesSemDerrubarAOrigem() {
        val esperado = listOf(5_000L, 30_000L)
        esperado.forEach { ms ->
            assertEquals(ms, (esperas.falhou("a", "youtube", MotivoTemporario.Recusa) as Esperas.Decisao.Esperar).ms)
            agora += ms
        }
        assertEquals(Esperas.Decisao.Desistir, esperas.falhou("a", "youtube", MotivoTemporario.Recusa))
        // Várias recusadas em seguida não fazem a fila inteira desistir.
        assertTrue(List(5) { esperas.falhou("t$it", "youtube", MotivoTemporario.Recusa) }.all { it is Esperas.Decisao.Esperar })
    }

    @Test
    fun umaTarefaRuimNaoSeguraAsOutras() {
        repeat(4) {
            assertTrue(esperas.falhou("ruim", "youtube", MotivoTemporario.Rede) is Esperas.Decisao.Esperar)
            agora += 200_000
            esperas.funcionou("boa$it", "youtube")
        }
        assertEquals(Esperas.Decisao.Desistir, esperas.falhou("ruim", "youtube", MotivoTemporario.Rede))
    }

    @Test
    fun depoisDeUmLimiteAOrigemRecebeUmPorVez() {
        val fila = List(3) { tarefa() }
        esperas.falhou(fila[0].id, "youtube", MotivoTemporario.Limite)
        // A que já corria termina bem, mas a espera continua.
        esperas.funcionou(fila[1].id, "youtube")
        assertNull(esperas.escolher(fila, emptySet(), emptyList()))
        agora = 45_000
        assertEquals(fila[1], esperas.escolher(fila, emptySet(), emptyList()))
        assertNull(esperas.escolher(fila, setOf(fila[1].id), listOf("youtube")))
        esperas.funcionou(fila[1].id, "youtube")
        agora = 11 * 60_000
        assertNotNull(esperas.escolher(fila, setOf(fila[1].id), listOf("youtube")))
    }

    @Test
    fun voltarAoAppAdiantaARedeMasNaoOLimite() {
        esperas.falhou("a", "tiktok", MotivoTemporario.Rede)
        esperas.falhou("b", "youtube", MotivoTemporario.Limite)
        esperas.apressar()
        assertFalse(esperas.parada("tiktok"))
        assertTrue(esperas.parada("youtube"))
    }

    @Test
    fun espacoReservaConversaoSemEstouro() {
        assertTrue(cabeMaisUma(margem + ReservaDesconhecida, emptyList()))
        assertFalse(cabeMaisUma(margem + ReservaDesconhecida - 1, emptyList()))
        assertEquals(250L, reservaDe(100, 50))
        assertEquals(ReservaDesconhecida, reservaDe(0, 10))
        assertTrue(cabeMaisUma(margem + ReservaDesconhecida + 250, listOf(250)))
        assertFalse(cabeMaisUma(margem + ReservaDesconhecida + 249, listOf(250)))
        assertFalse(cabeMaisUma(Long.MAX_VALUE, listOf(Long.MAX_VALUE, Long.MAX_VALUE)))
        assertTrue(cabeORestante(margem + 100, listOf(60, 40)))
        assertFalse(cabeORestante(margem + 99, listOf(60, 40)))
    }

    @Test
    fun soVoltaParaAFilaOQueOTempoResolve() {
        assertEquals(MotivoTemporario.Limite, motivoTemporario(ErroTemporario("limitou", MotivoTemporario.Limite)))
        assertEquals(MotivoTemporario.Rede, motivoTemporario(java.io.IOException("x", UnknownHostException())))
        assertEquals(MotivoTemporario.Rede, motivoTemporario(SocketTimeoutException()))
        assertNull(motivoTemporario(ErroMidia("O conteúdo está indisponível.")))
        assertNull(motivoTemporario(java.io.IOException("disco")))
        val hora = LocalTime.of(14, 30)
        assertEquals("Sem resposta do TikTok. Nova tentativa em instantes.", avisoDeEspera("TikTok", MotivoTemporario.Rede, 15_000, hora))
        assertEquals("O YouTube recusou o pedido. Nova tentativa em instantes.", avisoDeEspera("YouTube", MotivoTemporario.Recusa, 5_000, hora))
        assertEquals("O YouTube limitou a conexão. Nova tentativa às 14:33.", avisoDeEspera("YouTube", MotivoTemporario.Limite, 180_000, hora))
    }
}
