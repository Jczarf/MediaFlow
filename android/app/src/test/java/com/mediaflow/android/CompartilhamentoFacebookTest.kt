package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.identidadeOrigem
import com.mediaflow.android.biblioteca.resolverOrigemCurta
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.RespostaCompartilhamento
import com.mediaflow.android.motor.identificarOrigem
import com.mediaflow.android.motor.origemDoLink
import com.mediaflow.android.motor.resolverCompartilhamento

class CompartilhamentoFacebookTest {
    private val curto = "https://www.facebook.com/share/r/Abc123/"
    private val video = "https://www.facebook.com/reel/123456789"

    @Test fun aliasesEOrigemVisual() {
        listOf(curto, "https://m.facebook.com/share/v/Abc123/?mibextid=x", "https://fb.watch/Abc123/").forEach {
            val endereco = identificarOrigem(it)!!
            assertEquals(Origem.Facebook, endereco.origem)
            assertNull(endereco.idExterno)
            assertEquals(Origem.Facebook, origemDoLink(it))
        }
        assertEquals(Origem.TikTok, origemDoLink("https://vm.tiktok.com/Abc123/"))
        assertEquals(Origem.YouTube, origemDoLink("https://youtu.be/abcdefghijk"))
        assertNull(origemDoLink("https://facebook.com.evil.example/share/r/Abc123/"))
        assertNull(origemDoLink("https://usuario@facebook.com/share/r/Abc123/"))
    }

    @Test fun resolveSaltosAntesDeExtrairEUsaIdentidadeCanonica() {
        val vistos = mutableListOf<String>()
        val final = resolverCompartilhamento(identificarOrigem(curto)!!) {
            vistos += it
            RespostaCompartilhamento(302, if (vistos.size == 1) "/share/v/Def456/" else video + "?mibextid=x")
        }
        assertEquals(listOf(curto, "https://www.facebook.com/share/v/Def456/"), vistos)
        assertEquals(video, final.url)
        assertEquals("123456789", final.idExterno)
        assertEquals(identidadeOrigem(video, "facebook"), identidadeOrigem(final.url, "facebook"))
    }

    @Test fun preservaHostOficialDuranteRedirecionamentoMovel() {
        val vistos = mutableListOf<String>()
        val movel = "https://m.facebook.com/share/r/Abc123/"
        val final = resolverCompartilhamento(identificarOrigem(curto)!!) {
            vistos += it
            RespostaCompartilhamento(302, if (vistos.size == 1) movel
                else "https://m.facebook.com/reel/123456789/")
        }
        assertEquals(listOf(curto, movel), vistos)
        assertEquals(video, final.url)
    }

    @Test fun naoConectaEmDestinosInsegurosOuForaDaOrigem() {
        for (destino in listOf("http://facebook.com/reel/123456789", "https://127.0.0.1/a",
            "https://facebook.com.evil.example/a", "https://www.facebook.com:8443/reel/123456789",
            "https://u@facebook.com/reel/123456789", "https://www.facebook.com/l.php?u=https://evil.example",
            "https://www.facebook.com/perfil")) {
            var chamadas = 0
            assertThrows(destino, ErroMidia::class.java) {
                resolverCompartilhamento(identificarOrigem(curto)!!) {
                    chamadas++
                    RespostaCompartilhamento(302, destino)
                }
            }
            assertEquals(destino, 1, chamadas)
        }
    }

    @Test fun loginSemCookiesERespostaSemDestino() {
        val erro = assertThrows(ErroMidia::class.java) {
            resolverCompartilhamento(identificarOrigem(curto)!!) {
                RespostaCompartilhamento(302, "/login/?next=teste")
            }
        }
        assertTrue(erro.message!!.contains("login"))
        assertThrows(ErroMidia::class.java) {
            resolverCompartilhamento(identificarOrigem(curto)!!) {
                RespostaCompartilhamento(200, null)
            }
        }
    }

    @Test fun instagramCompartilhadoNaoConfundeTokenComIdDoReel() {
        for (caminho in listOf("share/reel/Abc123", "share/p/Abc123", "share/Abc123")) {
            val url = "https://www.instagram.com/$caminho/"
            val entrada = identificarOrigem(url)!!
            assertNull(entrada.idExterno)
            assertEquals(url, entrada.url)
            val destino = resolverCompartilhamento(entrada) {
                assertEquals(url, it)
                RespostaCompartilhamento(302, "/reel/Def456/?igsh=x")
            }
            assertEquals("https://www.instagram.com/reel/Def456/", destino.url)
            assertEquals("Def456", destino.idExterno)
        }
    }

    @Test fun instagramNaoSegueOutraOrigemNemLogin() {
        val entrada = identificarOrigem("https://www.instagram.com/share/reel/Abc123/")!!
        for (destino in listOf("https://www.facebook.com/reel/123456789", "/accounts/login/?next=x",
            "https://192.168.1.1/reel/Def456/")) {
            var chamadas = 0
            assertThrows(ErroMidia::class.java) {
                resolverCompartilhamento(entrada) { chamadas++; RespostaCompartilhamento(302, destino) }
            }
            assertEquals(1, chamadas)
        }
    }

    @Test fun tiktokAceitaFormatoTDoExtratorOficial() {
        val endereco = identificarOrigem("https://www.tiktok.com/t/ZTRC5xgJp/?_t=abc")!!
        assertEquals("https://www.tiktok.com/t/ZTRC5xgJp/", endereco.url)
        assertNull(endereco.idExterno)
        assertEquals("https://www.tiktok.com/@nasa/video/123456789",
            resolverOrigemCurta(endereco.url, "tiktok", "https://www.tiktok.com/@nasa/video/123456789"))
    }

    @Test fun limitaCiclosECadeias() {
        var chamadas = 0
        assertThrows(ErroMidia::class.java) {
            resolverCompartilhamento(identificarOrigem(curto)!!) {
                chamadas++
                RespostaCompartilhamento(302, curto)
            }
        }
        assertEquals(1, chamadas)
        chamadas = 0
        assertThrows(ErroMidia::class.java) {
            resolverCompartilhamento(identificarOrigem(curto)!!) {
                chamadas++
                RespostaCompartilhamento(302, "/share/r/Outro$chamadas/")
            }
        }
        assertEquals(5, chamadas)
    }
}
