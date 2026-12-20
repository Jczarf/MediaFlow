package com.mediaflow.android

import androidx.test.platform.app.InstrumentationRegistry
import com.chaquo.python.Python
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.*
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.MedicaoDesempenho
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * O MP4 dos GIFs do X grava `ctts` versão 0 com flags 1. O FFmpeg ignora as
 * flags; o MediaExtractor recusa a trilha. Aqui o defeito é aplicado a uma
 * mídia sintética e lido pelo MediaExtractor real, sem rede.
 */
class Mp4IlegivelInstrumentadoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext
    private val motor = Motor(app)

    @Test fun gifSemAudioELidoNaAmostraRemontada() = naPasta { pasta ->
        val gif = File(pasta, "gif.mp4").apply { writeBytes(comoGif(asset("sintetico.mp4"))) }
        assertEquals("o leitor do aparelho passou a aceitar este arquivo", emptyList<Any>(), lerTrilhas(gif))
        assertNull("sem a remontagem, nada é conhecido", descreverTrilhas(lerTrilhas(gif)))
        assertEquals(TrilhasMp4(video = 1, audio = 0), trilhasIlegiveis(gif))
        val lido = inspecionarLocal(gif, ::remontar)!!
        assertEquals("h264", lido.getString("vcodec"))
        assertEquals("none", lido.getString("acodec"))
        assertTrue(lido.getInt("width") > 0 && lido.getInt("height") > 0)
        assertEquals(listOf("gif.mp4"), pasta.list()!!.toList())
    }

    @Test fun audioNaoLidoNuncaViraMudo() = naPasta { pasta ->
        val arquivo = File(pasta, "com-audio.mp4").apply { writeBytes(comCttsInvalida(asset("sintetico.mp4"))) }
        assertEquals(TrilhasMp4(video = 1, audio = 1), trilhasIlegiveis(arquivo))
        val lido = inspecionarLocal(arquivo, ::remontar)!!
        assertEquals("h264 aac", lido.getString("vcodec") + " " + lido.getString("acodec"))
        // Se a remontagem falhar, o áudio fica desconhecido.
        assertNotEquals("none", inspecionarLocal(arquivo) { _, _ -> false }?.optString("acodec"))
    }

    @Test fun arquivoComumNaoERemontado() = naPasta { pasta ->
        val arquivo = File(pasta, "comum.mp4").apply { writeBytes(asset("sintetico.mp4")) }
        assertNull(trilhasIlegiveis(arquivo))
        val lido = inspecionarLocal(arquivo) { _, _ -> error("remontagem desnecessária") }!!
        assertEquals("h264 aac", lido.getString("vcodec") + " " + lido.getString("acodec"))
    }

    @Test fun invalidoECanceladoNaoSaoAceitos() = naPasta { pasta ->
        val invalido = File(pasta, "invalido.mp4").apply { writeText("#EXTM3U\nhttps://exemplo.invalid/a.ts\n") }
        assertNull(trilhasIlegiveis(invalido))
        assertNull(inspecionarLocal(invalido) { _, _ -> error("não é MP4") })
        assertFalse(remontar(invalido, File(pasta, "saida")))
        val gif = File(pasta, "gif.mp4").apply { writeBytes(comoGif(asset("sintetico.mp4"))) }
        assertFalse(motor.remontarAmostra(gif, File(pasta, "saida")) { true })
    }

    @Test fun gifEBaixadoEmMp4LegivelSemRecodificar() = naPasta { pasta ->
        val gif = File(pasta, "gif.mp4").apply { writeBytes(comoGif(asset("sintetico.mp4"))) }
        motor.versao() // inicia o Python
        val python = Python.getInstance()
        val modulo = python.getModule("motor_android")
        val original = modulo.getValue("YoutubeDL")
        val lido = inspecionarLocal(gif, ::remontar)!!
        val altura = minOf(lido.getInt("width"), lido.getInt("height"))
        try {
            val escopo = python.builtins.callAttr("dict")
            // A rede é substituída: a inspeção remota não responde e o formato já traz o que ela leria.
            python.builtins.callAttr("exec", """
import shutil
from yt_dlp import YoutubeDL

class Local(YoutubeDL):
    def extract_info(self, url, download=True, **_):
        return self.process_ie_result({"id": "1", "title": "GIF", "extractor": "twitter", "extractor_key": "Twitter",
            "webpage_url": url, "formats": [{"format_id": "http", "ext": "mp4", "vcodec": "h264", "acodec": "none",
            "width": ${lido.getInt("width")}, "height": ${lido.getInt("height")},
            "url": "https://video.twimg.com/tweet_video/ensaio.mp4"}]}, download=False)

    def dl(self, nome, info, *_, **__):
        shutil.copyfile("${gif.path}", nome)
        return True, True
""", escopo)
            modulo["YoutubeDL"] = escopo.callAttr("get", "Local")
            val observador = ObservadorTransferencia { _, _, _ -> }
            val consulta = (motor.consultar("https://x.com/ensaio/status/1234567890123456789", null,
                observador = observador) as Resultado.Unica).consulta
            assertEquals(listOf("$altura"), consulta.opcoes.map { it.id })
            assertTrue(consulta.opcoes.single().semAudio)
            val midia = Midia(UUID.randomUUID().toString(), "Ensaio", consulta.origem,
                formato = "mp4", opcao = "$altura", plataforma = "twitter")
            val saida = File(pasta, "saida")
            val produzido = runBlocking {
                motor.transferir(midia, pasta, saida, observador, Diagnostico(File(pasta, "diag")), MedicaoDesempenho()) {}
            }
            assertTrue(produzido.semAudio)
            assertFalse(validarMidia(saida, Esperado.VideoComAudio, exigirMp4H264 = true, semAudio = true))
            assertEquals(listOf("video/avc"), lerTrilhas(saida).map { it.first })
            assertTrue(duracaoMs(saida) > 0)
        } finally {
            modulo["YoutubeDL"] = original
        }
    }

    private fun remontar(de: File, para: File) = motor.remontarAmostra(de, para) { false }

    private fun asset(nome: String) = ins.context.assets.open(nome).use { it.readBytes() }

    private fun naPasta(ensaio: (File) -> Unit) {
        val pasta = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        try { ensaio(pasta) } finally { pasta.deleteRecursively() }
    }

    /** Sem a trilha de áudio e com a `ctts` fora do padrão. */
    private fun comoGif(mp4: ByteArray): ByteArray {
        val bytes = comCttsInvalida(mp4)
        val audio = trilhas(bytes).single { (inicio, _) -> tipoDaTrilha(bytes, inicio) == "soun" }.first
        "free".toByteArray().copyInto(bytes, audio + 4)
        return bytes
    }

    /** Insere na trilha de vídeo uma `ctts` de versão 0, flags 1 e deslocamento zero. */
    private fun comCttsInvalida(mp4: ByteArray): ByteArray {
        val moov = caixas(mp4, 0, mp4.size).single { it.third == "moov" }
        val video = trilhas(mp4).single { (inicio, _) -> tipoDaTrilha(mp4, inicio) == "vide" }.first
        val caminho = mutableListOf(moov.first, video)
        for (tipo in listOf("mdia", "minf", "stbl")) caminho += filha(mp4, caminho.last(), tipo)
        val stts = filha(mp4, caminho.last(), "stts")
        val amostras = ByteBuffer.wrap(mp4).getInt(filha(mp4, caminho.last(), "stsz") + 16)
        val ctts = ByteBuffer.allocate(24).putInt(24).put("ctts".toByteArray()).putInt(1).putInt(1).putInt(amostras).putInt(0).array()
        val copia = mp4.copyOf()
        val dados = ByteBuffer.wrap(copia)
        caminho.forEach { dados.putInt(it, dados.getInt(it) + ctts.size) }
        if (caixas(mp4, 0, mp4.size).single { it.third == "mdat" }.first > moov.first) {
            for ((trilha, _) in trilhas(mp4)) {
                val stco = listOf("mdia", "minf", "stbl", "stco").fold(trilha) { pai, tipo -> filha(mp4, pai, tipo) }
                repeat(dados.getInt(stco + 12)) { i -> (stco + 16 + 4 * i).let { dados.putInt(it, dados.getInt(it) + ctts.size) } }
            }
        }
        val corte = stts + ByteBuffer.wrap(mp4).getInt(stts)
        return copia.copyOfRange(0, corte) + ctts + copia.copyOfRange(corte, copia.size)
    }

    private fun caixas(b: ByteArray, inicio: Int, fim: Int) = buildList {
        var i = inicio
        while (i < fim) {
            val n = ByteBuffer.wrap(b).getInt(i)
            add(Triple(i, i + n, String(b, i + 4, 4, Charsets.ISO_8859_1)))
            i += n
        }
    }

    private fun filha(b: ByteArray, pai: Int, tipo: String) =
        caixas(b, pai + 8, pai + ByteBuffer.wrap(b).getInt(pai)).first { it.third == tipo }.first

    private fun trilhas(b: ByteArray): List<Pair<Int, Int>> {
        val (inicio, fim) = caixas(b, 0, b.size).single { it.third == "moov" }
        return caixas(b, inicio + 8, fim).filter { it.third == "trak" }.map { it.first to it.second }
    }

    private fun tipoDaTrilha(b: ByteArray, trilha: Int) =
        String(b, filha(b, filha(b, trilha, "mdia"), "hdlr") + 16, 4, Charsets.ISO_8859_1)
}
