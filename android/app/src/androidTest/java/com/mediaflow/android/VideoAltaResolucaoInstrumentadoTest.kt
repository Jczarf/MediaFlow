package com.mediaflow.android

import android.media.MediaCodecList
import android.media.MediaFormat
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.ObservadorTransferencia
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.SondadorFluxos
import com.mediaflow.android.motor.VideoAltaResolucao
import com.mediaflow.android.motor.inspecionarLocal
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.MedicaoDesempenho
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoAltaResolucaoInstrumentadoTest {
    @Test fun vp9ComAac() = juntar("vp9", "webm")
    @Test fun av1ComAac() = juntar("av1", "mp4")
    /** O DASH do Facebook e do Instagram entrega VP9 em MP4. */
    @Test fun vp9EmMp4ComAac() = juntar("vp9", "webm", emMp4 = true)

    /**
     * VP9 e AAC no mesmo MP4, como o `hd` do Facebook: consulta, transferência e
     * validação pelo motor, sem rede. O formato traz o que a inspeção local leu.
     */
    @Test fun vp9CombinadoComAacEBaixadoSemRecodificar() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext
        val pasta = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val fonte = File(pasta, "hd.mp4")
        val motor = Motor(app)
        motor.versao() // inicia o Python
        val python = Python.getInstance()
        val modulo = python.getModule("motor_android")
        val original = modulo.getValue("YoutubeDL")
        try {
            ins.context.assets.open("sintetico-20s-vp9.mp4").use { de -> fonte.outputStream().use { de.copyTo(it) } }
            val lido = requireNotNull(inspecionarLocal(fonte) { _, _ -> error("remontagem desnecessária") })
            assertEquals("vp9 aac 1080 1920", listOf("vcodec", "acodec", "width", "height").joinToString(" ") { lido.getString(it) })
            val escopo = python.builtins.callAttr("dict")
            python.builtins.callAttr("exec", """
import json, shutil
from yt_dlp import YoutubeDL

class Local(YoutubeDL):
    def extract_info(self, url, download=True, **_):
        return self.process_ie_result({"id": "1", "title": "Ensaio", "extractor": "facebook", "extractor_key": "Facebook",
            "webpage_url": url, "formats": [{"format_id": "hd", "quality": 1, "url": "https://video.fna.fbcdn.net/hd.mp4",
            **json.loads('$lido')}]}, download=False)

    def dl(self, nome, info, *_, **__):
        shutil.copyfile("${fonte.path}", nome)
        return True, True
""", escopo)
            modulo["YoutubeDL"] = escopo.callAttr("get", "Local")
            val observador = ObservadorTransferencia { _, _, _ -> }
            val consulta = (motor.consultar("https://www.facebook.com/reel/1234567890123456", null,
                observador = observador) as Resultado.Unica).consulta
            assertEquals(listOf("1080", "mp3"), consulta.opcoes.map { it.id })
            assertFalse(consulta.opcoes.first().semAudio)
            val midia = Midia(UUID.randomUUID().toString(), "Ensaio", consulta.origem,
                formato = "mp4", opcao = "1080", plataforma = "facebook")
            val saida = File(pasta, "saida")
            val produzido = motor.transferir(midia, pasta, saida, observador, Diagnostico(File(pasta, "diag")), MedicaoDesempenho()) {}
            assertEquals(VideoAltaResolucao("vp9", 1080, 1920), produzido.altaResolucao)
            assertFalse(produzido.semAudio)
            assertFalse(validarMidia(saida, Esperado.VideoComAudio, altaResolucao = produzido.altaResolucao))
            assertEquals("1080x1920", primeiroQuadro(saida))
            // O arquivo da origem é mantido byte a byte.
            assertArrayEquals(ins.context.assets.open("sintetico-20s-vp9.mp4").use { it.readBytes() }, saida.readBytes())
        } finally {
            modulo["YoutubeDL"] = original
            pasta.deleteRecursively()
        }
    }

    /** O resultado é comparado com as capacidades que o próprio aparelho declara. */
    @Test fun taxaDeQuadrosSegueCapacidadesDoAparelho() {
        for ((codec, mime) in listOf("vp9" to MediaFormat.MIMETYPE_VIDEO_VP9, "av1" to MediaFormat.MIMETYPE_VIDEO_AV1, "h264" to MediaFormat.MIMETYPE_VIDEO_AVC)) {
            val capacidades = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder && mime in it.supportedTypes }
                .mapNotNull { info -> info.getCapabilitiesForType(mime).videoCapabilities?.let { info.name to it } }
            for ((largura, altura) in listOf(2560 to 1440, 3840 to 2160)) {
                val video = VideoAltaResolucao(codec, largura, altura)
                val porTamanho = capacidades.filter { it.second.isSizeSupported(largura, altura) }
                // Taxa desconhecida: mantém a conferência só por dimensões.
                assertEquals("$video", porTamanho.isNotEmpty(), video.compativel())
                val taxas = porTamanho.map { (nome, c) -> nome to c.getSupportedFrameRatesFor(largura, altura).upper }
                Log.i("MF-Codec", "$codec ${largura}x$altura maximos=$taxas 30=${video.compativel(30.0)} 60=${video.compativel(60.0)}")
                for (fps in listOf(24.0, 30.0, 60.0)) {
                    assertEquals("$video $fps", taxas.any { fps <= it.second }, video.compativel(fps))
                }
                assertFalse(video.compativel(100_000.0))
            }
        }
    }

    /** O Python entrega a taxa ao Kotlin e, se 60 fps não couber, usa a versão de 30 fps da mesma resolução. */
    @Test fun catalogoUsaTaxaCompativelDaMesmaResolucao() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        synchronized(Python::class.java) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(contexto))
        }
        val python = Python.getInstance()
        val json = python.getModule("json")
        val motor = python.getModule("motor_android")
        fun video(id: String, fps: Int) = """{"format_id":"$id","url":"https://ensaio.googlevideo.com/$id","protocol":"https","ext":"webm",
            "vcodec":"vp09.00.51.08","acodec":"none","width":3840,"height":2160,"fps":$fps}"""
        val aac = """{"format_id":"a","url":"https://ensaio.googlevideo.com/a","protocol":"https","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2"}"""
        fun escolhido(vararg videos: String): String? {
            val info = json.callAttr("loads", """{"formats":[$aac,${videos.joinToString(",")}]}""")
            val compativel = python.getModule("builtins").callAttr("getattr", SondadorFluxos { "{}" }, "compativel")
            val catalogo = motor.callAttr("_catalogo", info, "youtube", null, compativel)
            return catalogo.callAttr("get", "2160")?.asList()?.get(1)?.asList()?.get(0)?.callAttr("get", "format_id")?.toString()
        }
        val uhd = VideoAltaResolucao("vp9", 3840, 2160)
        val em30 = if (uhd.compativel(30.0)) "v30" else null
        val em60 = if (uhd.compativel(60.0)) "v60" else null
        assertEquals(em60, escolhido(video("v60", 60)))
        assertEquals(em30, escolhido(video("v30", 30)))
        assertEquals(em60 ?: em30, escolhido(video("v60", 60), video("v30", 30)))
    }

    // Um MP4 com a configuração VP9 vazia pode sair com código zero do FFmpeg.
    private fun juntar(codec: String, extensao: String, emMp4: Boolean = false) {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext
        val pasta = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val ffmpeg = File(app.applicationInfo.nativeLibraryDir, "libmf_ffmpeg.so")
        val video = "sintetico-$codec.$extensao"
        val audio = "importacao.m4a"
        try {
            for (nome in listOf(video, audio)) {
                ins.context.assets.open(nome).use { fonte ->
                    File(pasta, nome).outputStream().use { fonte.copyTo(it) }
                }
            }
            fun executar(vararg argumentos: String) {
                val processo = ProcessBuilder(ffmpeg.path, "-loglevel", "error", *argumentos)
                    .directory(pasta).redirectErrorStream(true).redirectOutput(File(pasta, "log")).start()
                try {
                    assertTrue(processo.waitFor(20, TimeUnit.SECONDS))
                    assertEquals(File(pasta, "log").readText(), 0, processo.exitValue())
                } finally {
                    if (processo.isAlive) processo.destroyForcibly()
                }
            }
            val entrada = if (emMp4) "video.mp4" else video
            if (emMp4) executar("-i", video, "-map", "0:v:0", "-c", "copy", "-f", "mp4", entrada)
            executar("-i", entrada, "-i", audio, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy",
                "-movflags", "+faststart", "-f", "mp4", "saida.mp4")
            assertFalse(validarMidia(File(pasta, "saida.mp4"), Esperado.VideoComAudio,
                altaResolucao = VideoAltaResolucao(codec, 3840, 2160)))
        } finally {
            pasta.deleteRecursively()
        }
    }
}
