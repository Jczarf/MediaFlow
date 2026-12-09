package com.mediaflow.android

import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.motor.DnsPublico
import com.mediaflow.android.motor.EnderecoBloqueado
import com.mediaflow.android.motor.ipPublico

class RedeTest {
    @Test
    fun enderecosForaDaInternetPublicaSaoRecusados() {
        listOf(
            "127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0",
            "224.0.0.1", "255.255.255.255", "198.18.0.1", "192.0.2.1", "::1", "::", "fe80::1", "fc00::1",
            "fd12::1", "ff02::1", "::ffff:192.168.1.1", "2002:c0a8:101::1", "64:ff9b::7f00:1",
            "2001:0:4136:e378:8000:63bf:3fff:fdd2", "2001:db8::1",
        ).forEach { assertFalse(it, ipPublico(InetAddress.getByName(it))) }
    }

    @Test
    fun enderecosPublicosSaoAceitos() {
        listOf("8.8.8.8", "157.240.12.35", "2a03:2880:f12f:83:face:b00c::25de", "::ffff:8.8.8.8", "64:ff9b::808:808")
            .forEach { assertTrue(it, ipPublico(InetAddress.getByName(it))) }
    }

    @Test
    fun nomeQueResolveParaLoopbackEhBloqueadoNoDns() {
        // O OkHttp conecta só aos endereços devolvidos pelo DnsPublico.
        assertThrows(EnderecoBloqueado::class.java) { DnsPublico.lookup("localhost") }
    }
}
