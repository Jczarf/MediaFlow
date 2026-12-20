package com.mediaflow.android

import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.VideoAltaResolucao
import com.mediaflow.android.motor.planoVp9
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoAltaResolucaoTest {
    private val vp9 = VideoAltaResolucao("vp9", 3840, 2160)
    private val aac = "audio/mp4a-latm"

    @Test fun consultaDecodificadorComDimensoesReais() {
        assertTrue(vp9.compativel { tipo, largura, altura ->
            assertEquals("video/x-vnd.on2.vp9", tipo)
            largura == 3840 && altura == 2160
        })
        assertFalse(vp9.compativel { _, _, _ -> false })
        assertTrue(VideoAltaResolucao("av1", 1440, 2560).compativel { tipo, largura, altura ->
            tipo == "video/av01" && largura == 1440 && altura == 2560
        })
        assertTrue(VideoAltaResolucao("h264", 3840, 2160).compativel { tipo, _, _ -> tipo == "video/avc" })
    }

    @Test fun ignoraCodecOuResolucaoForaDaFaixa() {
        for (video in listOf(vp9.copy(codec = "hevc"), vp9.copy(altura = 0), VideoAltaResolucao("av1", 1920, 1080), vp9.copy(largura = 7680, altura = 4320))) {
            assertFalse(video.compativel { _, _, _ -> error("Decodificador não deveria ser consultado") })
        }
    }

    @Test fun vp9Ate1080DependeDoDecodificador() {
        val vertical = VideoAltaResolucao("vp9", 1080, 1920)
        assertTrue(vertical.compativel { tipo, largura, altura ->
            tipo == "video/x-vnd.on2.vp9" && largura == 1080 && altura == 1920
        })
        assertFalse(vertical.compativel { _, _, _ -> false })
        vertical.conferir(listOf("video/x-vnd.on2.vp9", aac), 1080, 1920, false)
        vertical.conferir(listOf("video/x-vnd.on2.vp9"), 1080, 1920, true)
        assertThrows(ErroMidia::class.java) { vertical.conferir(listOf("video/avc", aac), 1080, 1920, false) }
        assertThrows(ErroMidia::class.java) { vertical.conferir(listOf("video/x-vnd.on2.vp9"), 1080, 1920, false) }
    }

    @Test fun recorteReconheceSoVp9() {
        val audio = Triple(aac, 0, 0)
        assertEquals(VideoAltaResolucao("vp9", 1080, 1920), planoVp9(listOf(audio, Triple("video/x-vnd.on2.vp9", 1080, 1920))))
        for (mime in listOf("video/avc", "video/av01", "video/hevc")) assertNull(planoVp9(listOf(Triple(mime, 1080, 1920), audio)))
        assertNull(planoVp9(listOf(audio)))
    }

    @Test fun confereCodecResolucaoEAudioDaSaida() {
        val tipos = listOf("video/x-vnd.on2.vp9", aac)
        vp9.conferir(tipos, 3840, 2160, false)
        assertThrows(ErroMidia::class.java) { vp9.conferir(tipos, 1920, 1080, false) }
        assertThrows(ErroMidia::class.java) { vp9.conferir(listOf("video/av01", aac), 3840, 2160, false) }
        assertThrows(ErroMidia::class.java) { vp9.conferir(tipos.dropLast(1), 3840, 2160, false) }
        assertThrows(ErroMidia::class.java) { vp9.conferir(tipos + "audio/opus", 3840, 2160, false) }
    }
}
