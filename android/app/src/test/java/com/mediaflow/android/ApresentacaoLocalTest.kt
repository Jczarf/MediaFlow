package com.mediaflow.android

import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.sistema.DocumentoTermos

class ApresentacaoLocalTest {
    @Test
    fun versaoHashEDataPrecisamCorresponderAoDocumentoVigente() {
        val texto = "## Termos\n\nTexto exibido."
        val sha = MessageDigest.getInstance("SHA-256").digest(texto.toByteArray()).joinToString("") { "%02x".format(it) }
        val dados = JSONObject().put("texto", texto).put("sha256", sha).put("versao", "1.0")
        val documento = DocumentoTermos.ler(dados.toString())
        val registro = JSONObject().put("sha256", sha).put("versao", "1.0").put("aceito_em", "2026-12-01T14:00:00Z")
        assertTrue(documento.registroValido(registro.toString()))
        assertFalse(documento.registroValido("{"))
        assertFalse(documento.registroValido(registro.put("aceito_em", "2026-12-01T14:00:00").toString()))
        registro.put("aceito_em", "2026-12-01T14:00:00Z")
        assertFalse(documento.copy(versao = "1.1").registroValido(registro.toString()))
        assertFalse(documento.copy(sha256 = "f".repeat(64)).registroValido(registro.toString()))
        assertThrows(IllegalArgumentException::class.java) { DocumentoTermos.ler(dados.put("texto", "Outro texto").toString()) }
    }
}
