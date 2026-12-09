package com.mediaflow.android.motor

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.OkHttpClient

/**
 * Conexões do app só a IPs da internet pública.
 *
 * O cliente HTTP dos links diretos e das miniaturas usa [DnsPublico]: o OkHttp
 * conecta exatamente aos endereços devolvidos aqui, inclusive em cada
 * redirecionamento, então um nome que resolve para a rede local (ou que passa
 * a resolver, num DNS rebinding) é recusado antes da conexão. A inspeção de
 * codecs também busca os bytes por este cliente e entrega ao MediaExtractor um
 * arquivo local (`inspecionarRemoto`). O yt-dlp tem o bloqueio equivalente no
 * próprio Python (`motor_android.py`).
 */
internal class EnderecoBloqueado(host: String) : UnknownHostException("Endereço fora da internet pública: $host")

internal object DnsPublico : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val enderecos = Dns.SYSTEM.lookup(hostname)
        if (enderecos.isEmpty() || !enderecos.all(::ipPublico)) throw EnderecoBloqueado(hostname)
        return enderecos
    }
}

internal val clienteHttp: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .dns(DnsPublico)
        // Redirecionamento só entre endereços HTTPS; cada destino passa pelo DnsPublico.
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
}

// Limite total só para consulta de metadados; não interrompe downloads longos.
internal val clienteConsulta: OkHttpClient by lazy {
    clienteHttp.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
}

/** Loopback, redes privadas, link-local, CGNAT, reservados e IPv6 que embute um desses IPv4. */
internal fun ipPublico(endereco: InetAddress): Boolean {
    if (endereco.isAnyLocalAddress || endereco.isLoopbackAddress || endereco.isLinkLocalAddress ||
        endereco.isSiteLocalAddress || endereco.isMulticastAddress
    ) return false
    val b = endereco.address.map { it.toInt() and 0xFF }
    return when (endereco) {
        is Inet4Address -> ipv4Publico(b)
        is Inet6Address -> ipv6Publico(b)
        else -> false
    }
}

private fun ipv4Publico(b: List<Int>): Boolean {
    val (a, s) = b
    return !(a == 0 || a == 10 || a == 127 || a >= 224 ||
        (a == 100 && s in 64..127) || (a == 169 && s == 254) || (a == 172 && s in 16..31) ||
        (a == 192 && s == 168) || (a == 192 && s == 0 && b[2] in listOf(0, 2)) ||
        (a == 198 && s in 18..19) || (a == 198 && s == 51 && b[2] == 100) || (a == 203 && s == 0 && b[2] == 113))
}

private fun ipv6Publico(b: List<Int>): Boolean {
    val primeiro = (b[0] shl 8) or b[1]
    // Só o espaço global unicast 2000::/3 é público.
    if (primeiro !in 0x2000..0x3FFF) {
        // 64:ff9b::/96 (NAT64) traduz para o IPv4 dos últimos 4 bytes.
        val nat64 = b.take(12) == listOf(0, 0x64, 0xff, 0x9b, 0, 0, 0, 0, 0, 0, 0, 0)
        return nat64 && ipv4Publico(b.takeLast(4))
    }
    if (primeiro == 0x2002) return ipv4Publico(b.subList(2, 6))                    // 6to4
    if (primeiro == 0x2001 && b[2] == 0 && b[3] == 0) return false                  // Teredo
    if (primeiro == 0x2001 && b[2] == 0x0d && b[3] == 0xb8) return false            // documentação
    return true
}
