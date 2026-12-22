package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Test
import com.mediaflow.android.ui.dpiPadrao

class TamanhoPadraoTest {
    @Test fun ajusteDoAparelhoNaoMudaODpi() {
        // Mesmo celular com a exibição ampliada, reduzida e de fábrica.
        for (atual in listOf(560, 340, 420)) assertEquals(420, dpiPadrao(420, 1080, 1080, atual))
    }

    @Test fun resolucaoReduzidaMantemOTamanhoDasPecas() {
        // Tela de 1440 pontos a 600 dpi usada em 1080: os mesmos 384 dp de largura nos dois casos.
        assertEquals(600, dpiPadrao(600, 1440, 1440, 600))
        assertEquals(450, dpiPadrao(600, 1440, 1080, 450))
        assertEquals(450, dpiPadrao(600, 1440, 1080, 540))
    }

    @Test fun medidaImpossivelDeixaOSistemaDecidir() {
        assertEquals(420, dpiPadrao(0, 1080, 1080, 420))
        assertEquals(420, dpiPadrao(420, 0, 1080, 420))
        assertEquals(420, dpiPadrao(420, 1080, 0, 420))
        // Daria uma tela de 180 dp.
        assertEquals(320, dpiPadrao(640, 720, 720, 320))
    }
}
