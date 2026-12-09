package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.escolherOpcaoInicial

class SelecaoFormatoTest {
    private fun video(pixels: Int) = Opcao("mp4-$pixels", "mp4", altura = pixels)
    private val mp3 = Opcao("mp3", "mp3", audio = true)

    @Test
    fun `sugere a melhor qualidade ate 1080 sem depender da ordem`() {
        val opcoes = listOf(video(2160), mp3, video(360), video(1080), video(720))
        assertEquals(video(1080), escolherOpcaoInicial(opcoes))
        assertEquals(video(1080), escolherOpcaoInicial(opcoes.reversed()))
        assertEquals(video(720), escolherOpcaoInicial(listOf(video(2160), video(720))))
        assertEquals(video(1440), escolherOpcaoInicial(listOf(video(2160), video(1440))))
    }

    @Test
    fun `preserva escolha anterior quando alterna formato`() {
        val opcoes = listOf(video(1080), video(480), mp3)
        assertEquals(video(480), escolherOpcaoInicial(opcoes, false, "mp4-480"))
        assertEquals(video(1080), escolherOpcaoInicial(opcoes, false, "mp4-2160"))
        assertEquals(mp3, escolherOpcaoInicial(opcoes, true, "mp4-480"))
        assertNull(escolherOpcaoInicial(listOf(mp3), false))
    }

    @Test
    fun `mantem arquivo direto e audio sem video`() {
        val original = Opcao("original", "webm")
        assertEquals(original, escolherOpcaoInicial(listOf(original)))
        assertEquals(mp3, escolherOpcaoInicial(listOf(mp3)))
        assertNull(escolherOpcaoInicial(emptyList()))
    }
}
