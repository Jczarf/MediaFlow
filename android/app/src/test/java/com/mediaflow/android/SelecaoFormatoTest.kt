package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.mediaflow.android.motor.Compatibilidade
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.PreferenciaVideo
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
    fun `mantem mp3 como sugestao e respeita escolha de m4a`() {
        val m4a = Opcao("m4a", "m4a", audio = true)
        val opcoes = listOf(m4a, mp3, video(720))
        assertEquals(mp3, escolherOpcaoInicial(opcoes, audio = true))
        assertEquals(m4a, escolherOpcaoInicial(opcoes, audio = true, preferida = "m4a"))
        assertEquals(video(720), escolherOpcaoInicial(opcoes))
        assertEquals(m4a, escolherOpcaoInicial(listOf(m4a)))
    }

    @Test
    fun `mantem arquivo direto e audio sem video`() {
        val original = Opcao("original", "webm")
        assertEquals(original, escolherOpcaoInicial(listOf(original)))
        assertEquals(mp3, escolherOpcaoInicial(listOf(mp3)))
        assertNull(escolherOpcaoInicial(emptyList()))
    }

    private fun h264(pixels: Int) = video(pixels).copy(compatibilidade = Compatibilidade.Ampla)
    private fun vp9(pixels: Int) = video(pixels).copy(compatibilidade = Compatibilidade.Restrita)
    private fun compativel(vararg opcoes: Opcao) = escolherOpcaoInicial(opcoes.toList())
    private fun maior(vararg opcoes: Opcao) = escolherOpcaoInicial(opcoes.toList(), preferencia = PreferenciaVideo.Qualidade)

    @Test
    fun `maior compatibilidade prefere o formato mais aceito ate 1080`() {
        assertEquals(h264(720), compativel(vp9(1080), h264(720), h264(360), mp3))
        assertEquals(h264(1080), compativel(vp9(2160), h264(1440), h264(1080)))
        assertEquals(h264(720), compativel(video(1080), h264(720)))
        // Sem esse formato até 1080p, nenhuma mídia deixa de ter sugestão.
        assertEquals(vp9(1080), compativel(vp9(1080), vp9(720)))
        assertEquals(vp9(720), compativel(h264(1440), vp9(720)))
        assertEquals(vp9(1440), compativel(vp9(2160), vp9(1440)))
        assertEquals(mp3, compativel(mp3))
    }

    @Test
    fun `maior qualidade sugere a maior resolucao disponivel`() {
        assertEquals(vp9(1080), maior(h264(720), vp9(1080), mp3))
        assertEquals(vp9(2160), maior(h264(1080), vp9(2160), vp9(1440)))
        assertEquals(h264(1080), maior(h264(1080), h264(720)))
        assertEquals(video(1080), maior(h264(720), video(1080)))
        assertEquals(mp3, maior(mp3))
    }

    @Test
    fun `preferencia nao troca escolha manual nem audio`() {
        val m4a = Opcao("m4a", "m4a", audio = true)
        val opcoes = listOf(vp9(2160), h264(720), h264(480), m4a, mp3)
        for (preferencia in PreferenciaVideo.entries) {
            assertEquals(h264(480), escolherOpcaoInicial(opcoes, false, "mp4-480", preferencia))
            assertEquals(vp9(2160), escolherOpcaoInicial(opcoes, false, "mp4-2160", preferencia))
            assertEquals(mp3, escolherOpcaoInicial(opcoes, true, preferencia = preferencia))
            assertEquals(m4a, escolherOpcaoInicial(opcoes, true, "m4a", preferencia))
        }
    }

    @Test
    fun `dados ausentes ou desconhecidos usam o padrao`() {
        assertEquals(Compatibilidade.Desconhecida, Opcao("720", "mp4", altura = 720).compatibilidade)
        assertEquals(Compatibilidade.Desconhecida, Compatibilidade.de(""))
        assertEquals(Compatibilidade.Desconhecida, Compatibilidade.de("futura"))
        assertEquals(Compatibilidade.Restrita, Compatibilidade.de("restrita"))
        assertEquals(Compatibilidade.Ampla, Compatibilidade.de("ampla"))
        assertEquals(PreferenciaVideo.Compatibilidade, PreferenciaVideo.de(null))
        assertEquals(PreferenciaVideo.Compatibilidade, PreferenciaVideo.de("Outra"))
        assertEquals(PreferenciaVideo.Qualidade, PreferenciaVideo.de("Qualidade"))
    }
}
