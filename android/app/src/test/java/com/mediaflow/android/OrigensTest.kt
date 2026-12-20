package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.codificarRegistros
import com.mediaflow.android.biblioteca.decodificarListaLegada
import com.mediaflow.android.biblioteca.decodificarRegistros
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.ItemPlaylist
import com.mediaflow.android.motor.MensagemCanal
import com.mediaflow.android.motor.MensagemListaPessoal
import com.mediaflow.android.motor.MensagemMix
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.OrigemDivergente
import com.mediaflow.android.motor.TipoEndereco
import com.mediaflow.android.motor.codecDoMime
import com.mediaflow.android.motor.descreverTrilhas
import com.mediaflow.android.motor.enderecoHttps
import com.mediaflow.android.motor.enderecoLocal
import com.mediaflow.android.motor.exigirH264
import com.mediaflow.android.motor.identificarOrigem
import com.mediaflow.android.motor.mensagemPerfil
import com.mediaflow.android.transferencias.atendePolitica
import com.mediaflow.android.transferencias.repetidos
import com.mediaflow.android.transferencias.resumirGrupo

class OrigensTest {
    private val v = "aqz-KE-bpKQ"
    private val lista = "PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"

    private fun canonico(url: String) = identificarOrigem(url)!!.let { Triple(it.origem, it.tipo, it.url) }

    @Test
    fun `enderecos das cinco origens viram a forma canonica`() {
        assertEquals(Triple(Origem.YouTube, TipoEndereco.Video, "https://www.youtube.com/watch?v=$v"), canonico("https://youtu.be/$v?si=x"))
        assertEquals(Triple(Origem.YouTube, TipoEndereco.Video, "https://www.youtube.com/watch?v=$v"), canonico("https://www.youtube.com/shorts/$v"))
        assertEquals(Triple(Origem.YouTube, TipoEndereco.Playlist, "https://www.youtube.com/playlist?list=$lista"),
            canonico("https://www.youtube.com/playlist?list=$lista"))
        assertEquals(Triple(Origem.Instagram, TipoEndereco.Video, "https://www.instagram.com/reel/Chunk8-jurw/"),
            canonico("https://www.instagram.com/reels/Chunk8-jurw/?igsh=x"))
        assertEquals(Triple(Origem.TikTok, TipoEndereco.Video, "https://www.tiktok.com/@nasa/video/7709957996436131086"),
            canonico("https://www.tiktok.com/@nasa/video/7709957996436131086?lang=pt"))
        assertEquals(Triple(Origem.TikTok, TipoEndereco.Video, "https://vm.tiktok.com/ZMabc123/"), canonico("https://vm.tiktok.com/ZMabc123/"))
        assertEquals(Triple(Origem.Facebook, TipoEndereco.Video, "https://www.facebook.com/watch/?v=2948042888853925"),
            canonico("https://m.facebook.com/nasa/videos/2948042888853925/"))
        assertEquals(Triple(Origem.Facebook, TipoEndereco.Video, "https://www.facebook.com/reel/1195289147628387"),
            canonico("https://www.facebook.com/reel/1195289147628387"))
        assertEquals(Triple(Origem.X, TipoEndereco.Video, "https://x.com/i/status/791691872846680065"),
            canonico("https://twitter.com/NASA/status/791691872846680065/video/1"))
    }

    @Test
    fun `video com playlist pede escolha e listas automaticas sao ignoradas`() {
        val misto = identificarOrigem("https://www.youtube.com/watch?v=$v&list=$lista")!!
        assertEquals(TipoEndereco.VideoEmPlaylist, misto.tipo)
        assertEquals("https://www.youtube.com/playlist?list=$lista", misto.urlPlaylist)
        assertEquals(TipoEndereco.Video, identificarOrigem("https://www.youtube.com/watch?v=$v&list=RD$v")!!.tipo)
    }

    @Test
    fun `enderecos invalidos ou fora do escopo sao recusados`() {
        listOf(
            "http://www.youtube.com/watch?v=$v", "https://www.youtube.com:8443/watch?v=$v",
            "https://u:s@www.youtube.com/watch?v=$v", "https://www.youtube.com/@canal",
            "https://www.instagram.com/perfil/", "https://www.tiktok.com/@perfil",
            "https://www.tiktok.com/@a/photo/7059698374567611694", "https://www.facebook.com/share/p/1ABC/",
            "https://fb.watch/abc/def/", "https://t.co/abc", "https://x.com/perfil", "javascript:alert(1)",
        ).forEach { url -> assertThrows(url, ErroMidia::class.java) { identificarOrigem(url) } }
    }

    @Test
    fun `conteudo fora do escopo tem mensagem propria`() {
        fun mensagem(url: String) = assertThrows(ErroMidia::class.java) { identificarOrigem(url) }.message!!
        // Endereço do relato: Mix automático aberto pelo app do YouTube.
        assertEquals(MensagemMix, mensagem("https://youtube.com/playlist?list=RDVOuhmflRyto&playnext=1&si=XFdbC9DRxX4vS05q"))
        assertEquals(
            "Este link corresponde a um Mix automático do YouTube. Esse tipo de coleção ainda não é suportado pelo " +
                "MediaFlow. Utilize uma playlist convencional ou o link de um vídeo individual.",
            MensagemMix,
        )
        assertEquals(MensagemListaPessoal, mensagem("https://www.youtube.com/playlist?list=LL"))
        assertEquals(MensagemListaPessoal, mensagem("https://www.youtube.com/playlist?list=WL"))
        assertEquals(MensagemCanal, mensagem("https://www.youtube.com/playlist?list=UUxxxxxxxxxxxxxxxxxxxxxx"))
        assertEquals(MensagemCanal, mensagem("https://www.youtube.com/@canal/videos"))
        assertEquals(MensagemCanal, mensagem("https://www.youtube.com/channel/UCxxxxxxxxxxxxxxxxxxxxxx"))
        assertEquals(mensagemPerfil(Origem.Instagram), mensagem("https://www.instagram.com/perfil/"))
        assertEquals(mensagemPerfil(Origem.TikTok), mensagem("https://www.tiktok.com/@perfil"))
        assertEquals(mensagemPerfil(Origem.X), mensagem("https://x.com/perfil"))
        assertTrue(mensagemPerfil(Origem.X).startsWith("Este link corresponde a um perfil do X."))
        // Endereços não reconhecidos continuam com a orientação genérica.
        assertEquals("Informe o link de um vídeo, Short ou playlist do YouTube.", mensagem("https://www.youtube.com/playlist?list=RD"))
        assertEquals("Informe o link de um vídeo, Short ou playlist do YouTube.", mensagem("https://www.youtube.com/feed/history"))
        assertEquals("Informe o link de uma publicação do X (x.com/perfil/status/…).", mensagem("https://x.com/home"))
        // Mix dentro de um link de vídeo: só o vídeo, como antes.
        assertEquals(TipoEndereco.Video, identificarOrigem("https://www.youtube.com/watch?v=$v&list=RDVOuhmflRyto")!!.tipo)
    }

    @Test
    fun `host fora das origens segue como link direto`() {
        assertNull(identificarOrigem("https://download.blender.org/a.mp4"))
        assertNull(identificarOrigem("https://www.youtube.com.evil.example/watch?v=$v"))
    }

    @Test
    fun `link de outra origem nomeia a origem real`() {
        val erro = assertThrows(OrigemDivergente::class.java) {
            identificarOrigem("https://www.tiktok.com/@nasa/video/7709957996436131086", Origem.Instagram)
        }
        assertEquals(Origem.TikTok, erro.origem)
        assertEquals("Este link pertence ao TikTok.", erro.message)
    }

    @Test
    fun `link direto para a rede local e recusado`() {
        listOf("127.0.0.1", "10.0.0.2", "192.168.1.10", "172.20.0.1", "169.254.1.1", "[::1]", "[fd00::1]", "localhost", "nas.local")
            .forEach { assertTrue(it, enderecoLocal(it)) }
        listOf("8.8.8.8", "download.blender.org", "172.32.0.1").forEach { assertFalse(it, enderecoLocal(it)) }
        assertThrows(ErroMidia::class.java) { enderecoHttps("https://192.168.0.5/video.mp4") }
    }

    @Test
    fun `cinco origens na ordem do seletor`() {
        assertEquals(listOf("youtube", "instagram", "tiktok", "facebook", "twitter"), Origem.entries.map { it.id })
        assertEquals(listOf(Origem.YouTube), Origem.entries.filter { it.playlists })
    }
}

class PlaylistsTest {
    private fun midia(formato: String, opcao: String, efetiva: String = "") =
        Midia("0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10", "t", "o", Estado.Disponivel, formato = formato, opcao = opcao, opcaoEfetiva = efetiva)

    @Test
    fun `politica ate N reconhece downloads equivalentes`() {
        assertTrue(atendePolitica(midia("mp4", "ate-1080", "720"), "ate-720"))
        assertTrue(atendePolitica(midia("mp4", "480"), "ate-720"))
        assertFalse(atendePolitica(midia("mp4", "1080"), "ate-720"))
        assertFalse(atendePolitica(midia("mp4", "ate-1080"), "ate-1080"))
        assertTrue(atendePolitica(midia("mp3", "mp3"), "mp3"))
        assertTrue(atendePolitica(midia("m4a", "m4a"), "m4a"))
        assertFalse(atendePolitica(midia("mp3", "mp3"), "m4a"))
        assertTrue(atendePolitica(midia("mp4", "ate-2160", "2160"), "ate-2160"))
        assertFalse(atendePolitica(midia("mp4", "2160"), "ate-1080"))
        assertFalse(atendePolitica(midia("mp4", "720"), "mp3"))
        assertFalse(atendePolitica(midia("mp3", "mp3").copy(trechoInicio = 0, trechoFim = 10), "mp3"))
    }

    @Test
    fun `repeticoes apontam para a primeira ocorrencia`() {
        val itens = listOf(1 to "a", 2 to "b", 3 to "a").map { (p, id) -> ItemPlaylist(p, id, "t", 0, "", true) }
        assertEquals(mapOf(3 to 1), repetidos(itens))
    }

    @Test
    fun `ocorrencia indisponivel nao impede selecionar a primeira disponivel`() {
        val itens = listOf(ItemPlaylist(1, "a", "A", 0, "", false),
            ItemPlaylist(2, "a", "A", 0, "", true), ItemPlaylist(3, "a", "A", 0, "", true))
        assertEquals(mapOf(3 to 2), repetidos(itens))
    }

    @Test
    fun `resumo do grupo conta itens`() {
        val base = Midia("0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10", "t", "o", grupo = "g")
        val itens = listOf(Estado.Disponivel, Estado.Baixando, Estado.Falhou, Estado.Pendente, Estado.Pendente).map { base.copy(estado = it) }
        assertEquals("1 de 5 concluídos · 1 em andamento · 1 com falha · 2 aguardando", resumirGrupo(itens))
    }

    @Test
    fun `qualidade exibida usa a produzida quando conhecida`() {
        assertEquals("até 720p", midia("mp4", "ate-720").qualidadeExibida)
        assertEquals("480p", midia("mp4", "ate-720", "480").qualidadeExibida)
    }
}

class InspecaoTest {
    @Test
    fun `mime do android vira o nome de codec do adaptador`() {
        val json = descreverTrilhas(listOf(Triple("video/avc", 400, 224), Triple("audio/mp4a-latm", 0, 0)))!!
        assertEquals("h264", json.getString("vcodec"))
        assertEquals("aac", json.getString("acodec"))
        assertEquals(224, json.getInt("height"))
        assertEquals("vp9", codecDoMime("video/x-vnd.on2.vp9"))
        assertNull(descreverTrilhas(listOf(Triple("text/vtt", 0, 0))))
    }

    @Test
    fun `mp4 das origens precisa ser h264 com aac`() {
        exigirH264(listOf("video/avc", "audio/mp4a-latm"), semAudio = false)
        exigirH264(listOf("video/avc"), semAudio = true)
        assertThrows(ErroMidia::class.java) { exigirH264(listOf("video/x-vnd.on2.vp9", "audio/mp4a-latm"), false) }
        assertThrows(ErroMidia::class.java) { exigirH264(listOf("video/avc", "audio/opus"), false) }
    }

    @Test
    fun `registro antigo ganha a origem do proprio endereco`() {
        val lida = decodificarListaLegada(
            """[{"id":"0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10","titulo":"t","origem":"https://www.youtube.com/watch?v=aqz-KE-bpKQ","estado":"Falhou"},
                {"id":"6a1d2c3b-4e5f-4a6b-8c7d-9e0f1a2b3c4d","titulo":"t","origem":"https://exemplo.org/a.mp4","estado":"Falhou"}]""",
        ) as Registros.Leitura.Lida
        assertEquals(listOf("youtube", ""), lida.midias.map { it.plataforma })
        assertEquals(listOf("", ""), lida.midias.map { it.grupo })
    }

    @Test
    fun `campos novos sobrevivem a gravacao e leitura`() {
        val midia = Midia(
            "0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10", "Aula", "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            plataforma = "youtube", grupo = "6a1d2c3b-4e5f-4a6b-8c7d-9e0f1a2b3c4d", grupoTitulo = "Curso", posicao = 3,
            opcao = "ate-720", opcaoEfetiva = "720", semAudio = false, formato = "mp4",
        )
        val lida = decodificarRegistros(codificarRegistros(listOf(midia))) as Registros.Leitura.Lida
        assertEquals(midia, lida.midias.single())
    }
}
