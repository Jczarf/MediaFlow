package com.mediaflow.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.SondadorFluxos

@RunWith(AndroidJUnit4::class)
class SondadorFluxosTest {
    @Test
    fun motorNativoExecutaNoTamanhoDePaginaDoSistema() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val situacao = Motor(contexto).diagnosticar()
        org.junit.Assert.assertTrue("Extrator Python, QuickJS e FFmpeg: $situacao", situacao.operacional)
        val pagina = android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)
        val python = Python.getInstance()
        val mmap = python.getModule("mmap")
        assertEquals(pagina, mmap.get("PAGESIZE")!!.toLong())
        val builtins = python.getModule("builtins")
        val resultado = builtins.callAttr("eval", "__import__('hashlib').sha256(b'mediaflow').hexdigest()", builtins.callAttr("dict"))
        assertEquals(java.security.MessageDigest.getInstance("SHA-256").digest("mediaflow".toByteArray()).joinToString("") { "%02x".format(it) }, resultado.toString())
    }

    @Test
    fun pythonChamaSondadorKotlinSincrono() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        synchronized(Python::class.java) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(contexto))
        }
        var chamadas = 0
        val sondador = SondadorFluxos { fluxos ->
            chamadas++
            assertEquals("[]", fluxos)
            """{"sd":{"vcodec":"h264"}}"""
        }
        val builtins = Python.getInstance().getModule("builtins")
        val funcao = builtins.callAttr("eval", "lambda s: __import__('json').loads(s.sondar('[]'))['sd']['vcodec']", builtins.callAttr("dict"))
        assertEquals("h264", funcao.call(sondador).toString())
        assertEquals(1, chamadas)
    }
}
