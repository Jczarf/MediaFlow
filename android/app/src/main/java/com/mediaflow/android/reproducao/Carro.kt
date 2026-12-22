package com.mediaflow.android.reproducao

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Certificados com que o Google assina o Android Auto e o Assistente do carro
 * (os publicados no exemplo oficial, android/uamp). O nome do pacote sozinho
 * não basta: num aparelho sem o Auto, outro app poderia usá-lo.
 */
private val AssinaturasDoCarro = mapOf(
    "com.google.android.projection.gearhead" to setOf(
        "fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf",
        "1ca8dcc0bed3cbd872d2cb791200c0292ca9975768a82d676b8b424fb65b5295",
    ),
    "com.google.android.carassistant" to setOf("74b6fbf710e8d90d44d340125889b42306a62c4379d0e5a66220e3a68abf90e2"),
)

/** A chave de teste do Google, usada pelo Auto dos emuladores. Só vale na versão de depuração do MediaFlow. */
private const val AssinaturaDeTeste = "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00"

/** O app que pede acesso é mesmo o do carro. */
internal fun ehDoCarro(contexto: Context, pacote: String, depuracao: Boolean = contexto.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0): Boolean {
    val aceitas = AssinaturasDoCarro[pacote]?.let { if (depuracao) it + AssinaturaDeTeste else it } ?: return false
    val pacotes = contexto.packageManager
    return try {
        if (Build.VERSION.SDK_INT >= 28) aceitas.any { pacotes.hasSigningCertificate(pacote, bytesDe(it), PackageManager.CERT_INPUT_SHA256) }
        else @Suppress("DEPRECATION", "PackageManagerGetSignatures") pacotes.getPackageInfo(pacote, PackageManager.GET_SIGNATURES).signatures.orEmpty().let { assinaturas ->
            // Todas têm de ser conhecidas: antes do Android 9, uma verdadeira podia vir acompanhada de outra forjada.
            assinaturas.isNotEmpty() && assinaturas.all { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) in aceitas }
        }
    } catch (_: PackageManager.NameNotFoundException) { false }
}

private fun bytesDe(texto: String) = ByteArray(texto.length / 2) { texto.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
