package com.mediaflow.android

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.platform.app.InstrumentationRegistry
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.ObservadorTransferencia
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.duracaoMs
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.MedicaoDesempenho
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O TikTok entrega a fala dentro do vídeo e, à parte, a música associada ao post.
 * Usa o extrator instalado com metadados sintéticos e dois arquivos locais, sem rede.
 */
class AudioDoVideoInstrumentadoTest {
    @Test fun m4aCopiaAFaixaDoVideo() = baixar("m4a") { saida, video, musica ->
        assertTrue(validarMidia(saida, Esperado.M4a))
        assertNotEquals(amostras(musica), amostras(video))
        assertEquals(amostras(video), amostras(saida)) // mesmos quadros AAC: sem recodificar e sem perder trecho
    }

    @Test fun mp3ConverteAFaixaDoVideo() = baixar("mp3") { saida, video, musica ->
        assertTrue(validarMidia(saida, Esperado.Audio))
        assertEquals(duracaoMs(video).toDouble(), duracaoMs(saida).toDouble(), 200.0)
        assertTrue(duracaoMs(musica) < duracaoMs(video) / 2)
    }

    private fun baixar(id: String, conferir: (File, File, File) -> Unit) = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext
        val pasta = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val video = File(pasta, "video.mp4")
        val musica = File(pasta, "musica.m4a")
        for ((asset, destino) in listOf("sintetico-20s.mp4" to video, "importacao.m4a" to musica)) {
            ins.context.assets.open(asset).use { fonte -> destino.outputStream().use { fonte.copyTo(it) } }
        }
        val motor = Motor(app)
        motor.versao() // inicia o Python
        val modulo = Python.getInstance().getModule("motor_android")
        val original = modulo.getValue("YoutubeDL")
        try {
            modulo["YoutubeDL"] = extratorLocal(video, musica)
            val observador = ObservadorTransferencia { _, _, _ -> }
            val consulta = (motor.consultar("https://www.tiktok.com/@ensaio/video/1234567890123456789", null,
                observador = observador) as Resultado.Unica).consulta
            assertEquals(listOf("576", "mp3", "m4a"), consulta.opcoes.map { it.id })
            val opcao = consulta.opcoes.first { it.id == id }
            val midia = Midia(UUID.randomUUID().toString(), "Ensaio", consulta.origem,
                formato = opcao.formato, opcao = id, audio = true, plataforma = "tiktok")
            val saida = File(pasta, "saida")
            assertEquals(id, motor.transferir(midia, pasta, saida, observador, Diagnostico(File(pasta, "diag")),
                MedicaoDesempenho()) {}.opcao)
            conferir(saida, video, musica)
        } finally {
            modulo["YoutubeDL"] = original
            pasta.deleteRecursively()
        }
    }

    private fun extratorLocal(video: File, musica: File): PyObject {
        val python = Python.getInstance()
        val escopo = python.builtins.callAttr("dict")
        python.builtins.callAttr("exec", """
import shutil
from yt_dlp import YoutubeDL

CDN = "https://v16-webapp.tiktokcdn.com"
ARQUIVOS = {CDN + "/video/": "${video.path}", CDN + "/musica/?mime_type=audio_mp4": "${musica.path}"}

class Local(YoutubeDL):
    def extract_info(self, url, download=True, **_):
        formatos = self.get_info_extractor("TikTok")._extract_web_formats({
            "video": {"width": 576, "height": 1024, "bitrateInfo": [
                {"PlayAddr": {"UrlKey": "v09_h264_540p_900000", "UrlList": [CDN + "/video/"]}}]},
            "music": {"playUrl": CDN + "/musica/?mime_type=audio_mp4"},
        })
        assert "audio" in [f["format_id"] for f in formatos]
        return self.process_ie_result({"id": url.rsplit("/", 1)[1], "title": "Ensaio", "duration": 20,
            "formats": formatos, "extractor": "TikTok", "extractor_key": "TikTok", "webpage_url": url}, download=False)

    def dl(self, nome, info, *_, **__):
        shutil.copyfile(ARQUIVOS[info["url"]], nome)
        return True, True
""", escopo)
        return escopo.callAttr("get", "Local")
    }

    /** Resumo dos quadros da primeira faixa AAC, na ordem. */
    private fun amostras(arquivo: File): String {
        val extrator = MediaExtractor()
        try {
            extrator.setDataSource(arquivo.path)
            extrator.selectTrack((0 until extrator.trackCount).first {
                extrator.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
            })
            val resumo = MessageDigest.getInstance("SHA-256")
            val quadro = ByteBuffer.allocate(256 * 1024)
            var total = 0
            while (true) {
                quadro.clear()
                val lidos = extrator.readSampleData(quadro, 0)
                if (lidos < 0) break
                resumo.update(quadro.array(), 0, lidos)
                total++
                extrator.advance()
            }
            return "$total:" + resumo.digest().joinToString("") { "%02x".format(it) }
        } finally {
            extrator.release()
        }
    }
}
