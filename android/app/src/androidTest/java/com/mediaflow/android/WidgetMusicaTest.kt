package com.mediaflow.android

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia

/** O Android monta o widget em outro processo: um recurso que ele não aceita só apareceria como "Problema ao carregar". */
@RunWith(AndroidJUnit4::class)
class WidgetMusicaTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val contexto = ins.targetContext

    private fun montar(faixa: FaixaDoWidget): View {
        var visao: View? = null
        ins.runOnMainSync { visao = desenharWidget(contexto, faixa).apply(contexto, FrameLayout(contexto)) }
        return visao!!
    }

    private fun View.texto(id: Int) = findViewById<TextView>(id).text.toString()
    private fun View.aparece(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    @Test
    fun semMusicaConvidaABaixarEComMusicaMostraOsBotoes() {
        val vazio = montar(FaixaDoWidget(null, tocando = false, temProxima = false))
        assertEquals("Baixar link copiado", vazio.texto(R.id.widget_autor))
        assertEquals("Baixar link copiado", vazio.findViewById<View>(R.id.widget_tocar).contentDescription)
        assertFalse(vazio.aparece(R.id.widget_proxima))

        val midia = Midia("sem-capa", "Faixa", "", Estado.Disponivel, audio = true, autor = "Artista")
        val tocando = montar(FaixaDoWidget(midia, tocando = true, temProxima = false))
        assertEquals("Faixa", tocando.texto(R.id.widget_titulo))
        assertEquals("Artista", tocando.texto(R.id.widget_autor))
        assertEquals("Pausar", tocando.findViewById<View>(R.id.widget_tocar).contentDescription)
        assertFalse(tocando.aparece(R.id.widget_proxima))
        assertTrue(montar(FaixaDoWidget(midia, tocando = false, temProxima = true)).aparece(R.id.widget_proxima))
    }

    @Test
    fun semFilaOfereceAsMusicasDaBiblioteca() {
        val musicas = List(3) { Midia("m$it", "Faixa $it", "", Estado.Disponivel, audio = true, duracao = 120) }
        val pronto = montar(FaixaDoWidget(null, tocando = false, temProxima = false, musicas = musicas))
        assertEquals("Suas músicas", pronto.texto(R.id.widget_titulo))
        assertEquals("3 faixas, 6 min", pronto.texto(R.id.widget_autor))
        assertEquals("Tocar suas músicas", pronto.findViewById<View>(R.id.widget_tocar).contentDescription)
        assertEquals("Tocar em ordem aleatória", pronto.findViewById<View>(R.id.widget_proxima).contentDescription)
        assertFalse(montar(FaixaDoWidget(null, tocando = false, temProxima = false, musicas = musicas.take(1))).aparece(R.id.widget_proxima))
    }
}
