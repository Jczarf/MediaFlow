package com.mediaflow.android

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.reproducao.MedidorDeVolume
import com.mediaflow.android.reproducao.ganhoPara

class VolumeParelhoTest {
    private fun medir(taxa: Int, canais: Int, segundos: Int, amplitude: (Int, Double) -> Double): Double? {
        val m = MedidorDeVolume(taxa, canais)
        for (i in 0 until taxa * segundos) { val t = i.toDouble() / taxa; val v = sin(2 * PI * 997 * t); m.amostra { c -> amplitude(c, t) * v } }
        return m.lufs()
    }

    /** Referência da norma: 997 Hz em plena escala, num canal só, mede -3,01 LUFS. */
    @Test
    fun conferComAReferenciaDaNorma() {
        assertEquals(-3.01, medir(48_000, 2, 5) { c, _ -> if (c == 0) 1.0 else 0.0 }!!, .05)
        assertEquals(-23.0, medir(44_100, 2, 5) { _, _ -> Math.pow(10.0, -23.0 / 20) }!!, .1)
    }

    @Test
    fun silencioNaoPuxaAMediaParaBaixo() {
        val cheio = medir(48_000, 1, 10) { _, _ -> .5 }!!
        assertEquals(cheio, medir(48_000, 1, 10) { _, t -> if (t < 5) .5 else 0.0 }!!, .3)
        assertNull(medir(48_000, 1, 3) { _, _ -> 0.0 })
    }

    @Test
    fun soBaixaOQueEstaAlto() {
        assertEquals(1f, ganhoPara(null))
        assertEquals(1f, ganhoPara(-20.0))
        assertEquals(.501f, ganhoPara(-8.0), .001f)
        assertEquals(.15f, ganhoPara(20.0))
    }
}
