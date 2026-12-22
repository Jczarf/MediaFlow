package com.mediaflow.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.alternarSelecaoSecao
import com.mediaflow.android.biblioteca.audiosReproduziveis
import com.mediaflow.android.biblioteca.buscarBiblioteca
import com.mediaflow.android.biblioteca.semAcento
import com.mediaflow.android.biblioteca.trechosDaBusca
import com.mediaflow.android.biblioteca.palavras
import com.mediaflow.android.biblioteca.corresponde
import com.mediaflow.android.biblioteca.codificarRegistros
import com.mediaflow.android.biblioteca.contagemResultados
import com.mediaflow.android.biblioteca.decodificarRegistros
import com.mediaflow.android.biblioteca.itensDaSecao
import com.mediaflow.android.biblioteca.quantasMidias
import com.mediaflow.android.biblioteca.tempoTotal
import com.mediaflow.android.biblioteca.secoesBiblioteca
import com.mediaflow.android.motor.ErroMidia

class GruposBibliotecaTest {
    private val lote = UUID.randomUUID().toString()
    private fun midia(id: String = UUID.randomUUID().toString(), grupo: String = "", audio: Boolean = true) =
        Midia(id, "Faixa $id", "", Estado.Disponivel, audio = audio, grupo = grupo, grupoTitulo = "Música")

    @Test
    fun previasIndependentesComColecoesEPlaylists() {
        val videos = List(108) { midia(audio = false) }
        val audios = List(110) { midia() }
        val playlist = List(5) { midia(grupo = lote) }
        val todos = videos + audios + playlist
        val o = OrganizacaoBiblioteca().criar(todos, listOf(videos.first().id, audios.first().id), "Teste")
        val secoes = secoesBiblioteca(todos, o, ocultarAgrupados = true)
        assertEquals(videos.drop(1), secoes.videos)
        assertEquals(audios.drop(1), secoes.audios)
        assertEquals(4, itensDaSecao(secoes.videos, true, false).size)
        assertEquals(4, itensDaSecao(secoes.audios, true, false).size)
        assertEquals(107, itensDaSecao(secoes.videos, true, true).size)
        assertEquals(4, itensDaSecao(secoes.audios, true, false).size)
        assertEquals(4, itensDaSecao(secoes.videos, true, false).size)
        for (n in listOf(0, 4, 5)) assertEquals(n, itensDaSecao(videos.take(n), true, false).size)
        assertEquals(4, itensDaSecao(videos.take(6), true, false).size)
        assertEquals(108, itensDaSecao(videos, false, false).size)
        val desfeita = o.desagrupar(todos, o.colecao(videos.first())!!.id)
        assertEquals(videos, secoesBiblioteca(todos, desfeita, true).videos)
    }

    @Test
    fun selecionarSecaoIncluiRecolhidosSemSelecionarOutrosGrupos() {
        val videos = List(20) { midia(audio = false) }
        val audios = List(30) { midia() }
        val playlist = List(8) { midia(grupo = lote) }
        val todas = videos + audios + playlist
        val o = OrganizacaoBiblioteca().criar(todas, listOf(videos.first().id, audios.first().id), "Teste")
        val secoes = secoesBiblioteca(todas, o, true)
        val inicial = listOf(videos[1].id, audios[1].id)
        val marcados = alternarSelecaoSecao(inicial, secoes.videos)
        assertEquals(secoes.videos.map { it.id }.toSet() + audios[1].id, marcados.toSet())
        assertEquals(20, marcados.size)
        assertEquals(listOf(audios[1].id), alternarSelecaoSecao(marcados, secoes.videos))
        val grupo = o.membros(todas, o.colecao(videos.first())!!.id)
        val filtrados = secoesBiblioteca(grupo.filter { !it.audio }, o, false)
        assertEquals(listOf(videos.first().id), alternarSelecaoSecao(emptyList(), filtrados.videos))
        assertTrue(alternarSelecaoSecao(emptyList(), filtrados.audios).isEmpty())
        assertEquals(playlist.map { it.id }, alternarSelecaoSecao(emptyList(), secoesBiblioteca(playlist, o, false).audios))
    }

    @Test
    fun quantidadeETempoDizemOQueHaNaLista() {
        val a = midia().copy(duracao = 200); val v = midia(audio = false).copy(duracao = 3_500)
        assertEquals("1 áudio", quantasMidias(listOf(a)))
        assertEquals("2 vídeos", quantasMidias(listOf(v, v)))
        assertEquals("2 mídias", quantasMidias(listOf(a, v)))
        assertEquals("", tempoTotal(listOf(midia())))
        assertEquals("3 min", tempoTotal(listOf(a)))
        assertEquals("1 h 01 min", tempoTotal(listOf(a, v)))
        assertEquals("45 s", tempoTotal(listOf(a.copy(duracao = 45))))
    }

    @Test
    fun organizacaoEReproducaoComBibliotecaGrande() {
        for (n in listOf(100, 500, 1000)) {
            val automaticos = List(n / 2) { midia(grupo = lote) }
            val avulsos = List(n / 2) { midia() }
            val videos = List(3) { midia(audio = false) }
            val todas = automaticos + avulsos + videos
            val o = OrganizacaoBiblioteca().criar(todas, avulsos.map { it.id }, "Brega")
            val manual = o.grupos(todas).single { !it.automatica }
            assertEquals(avulsos, o.membros(todas, manual.id))
            assertEquals(automaticos, o.membros(todas, lote))
            assertEquals(n, audiosReproduziveis(todas + automaticos, emptyMap()).size)
            assertEquals(n - 1, audiosReproduziveis(todas, mapOf(avulsos.first().id to "sem acesso")).size)
            assertEquals(n / 2, audiosReproduziveis(o.membros(todas, manual.id), emptyMap()).size)
            assertEquals(todas, (decodificarRegistros(codificarRegistros(todas, organizacao = o)) as Registros.Leitura.Lida).midias)
        }
    }

    @Test
    fun moverRenomearEDesagruparPreservamProcedencia() {
        val a = midia(grupo = lote)
        val b = midia()
        val c = midia(grupo = lote)
        val todos = listOf(a, b, c)
        val o = OrganizacaoBiblioteca().criar(todos, listOf(a.id, b.id), "Brega")
        val manual = o.colecao(a)!!
        assertFalse(manual.automatica)
        val movida = o.mover(todos, listOf(c.id), manual.id).renomear(todos, manual.id, "Rock")
        assertEquals(todos, movida.membros(todos, manual.id))
        assertEquals("Rock", movida.colecao(c)?.nome)
        val desfeita = movida.desagrupar(todos, manual.id)
        assertTrue(desfeita.grupos(todos).isEmpty())
        assertEquals(lote, a.grupo)
        val relida = (decodificarRegistros(codificarRegistros(todos, organizacao = desfeita)) as Registros.Leitura.Lida).organizacao
        assertEquals(desfeita, relida)
        assertEquals("", relida.grupo(a))
        assertEquals("", relida.grupo(c))
    }

    @Test
    fun gruposHomonimosEExclusaoNaoMisturamLotes() {
        val a = midia(grupo = lote)
        val b = midia()
        val c = midia()
        val todos = listOf(a, b, c)
        val o = OrganizacaoBiblioteca().criar(todos, listOf(b.id), "Música").criar(todos, listOf(c.id), "Música")
        assertEquals(3, o.grupos(todos).size)
        assertEquals(3, o.grupos(todos).map { it.id }.toSet().size)
        val restante = o.limpar(listOf(a, c))
        assertEquals(2, restante.grupos(listOf(a, c)).size)
        assertFalse(restante.vinculos.containsKey(b.id))
        assertThrows(ErroMidia::class.java) { o.criar(todos, listOf("inexistente"), "x") }
        assertThrows(ErroMidia::class.java) { o.criar(todos, listOf(b.id), "  ") }
    }

    @Test
    fun adicionarAoGrupoAutomaticoPreservaNomeMesmoSemMembroOriginal() {
        val a = midia(grupo = lote)
        val b = midia()
        val o = OrganizacaoBiblioteca().mover(listOf(a,b), listOf(b.id), lote)
        val restante = o.limpar(listOf(b))
        assertEquals("Música", restante.colecao(b)?.nome)
        assertTrue(restante.colecao(b)!!.automatica)
        assertEquals("", b.grupo)
    }

    private val mix = UUID.randomUUID().toString()
    private val rock = UUID.randomUUID().toString()
    private fun faixa(titulo: String, grupo: String = "", grupoTitulo: String = "", audio: Boolean = true, plataforma: String = "youtube") =
        Midia(UUID.randomUUID().toString(), titulo, "", Estado.Disponivel, audio = audio, plataforma = plataforma, grupo = grupo, grupoTitulo = grupoTitulo)

    private val numb = faixa("Linkin Park - Numb", mix, "Linkin Park Mix")
    private val avril = faixa("Avril Lavigne - Complicated", mix, "Linkin Park Mix")
    private val clipe = faixa("Avril Lavigne - Girlfriend (clipe)", mix, "Linkin Park Mix", audio = false, plataforma = "instagram")
    private val faint = faixa("Linkin Park - Faint", rock, "Rock 2000")
    private val sk8er = faixa("Avril Lavigne - Sk8er Boi", rock, "Rock 2000")
    private val inTheEnd = faixa("Linkin Park - In the End")
    private val solta = faixa("Evanescence - Bring Me to Life")
    private val biblioteca = listOf(numb, avril, clipe, faint, sk8er, inTheEnd, solta)
    private val org = OrganizacaoBiblioteca()

    @Test
    fun buscaPorLinkinParkNaoTrazAvrilPeloNomeDaPlaylist() {
        val r = buscarBiblioteca(biblioteca, org, "  linkin park ", null, "", dentroDeGrupo = false)
        assertEquals(listOf(numb, faint, inTheEnd), r.midias)
        assertTrue(r.midias.none { it.titulo.startsWith("Avril") })
        assertEquals(r.midias.size, r.midias.distinctBy { it.id }.size)
        assertFalse(r.ocultarAgrupados)
        // A playlist aparece à parte: pelo nome resume os membros; a outra, só pelo título correspondente.
        assertEquals(listOf("Linkin Park Mix", "Rock 2000"), r.grupos.map { it.nome })
        assertEquals(listOf(numb, avril, clipe), r.membrosPorGrupo[mix])
        assertEquals(listOf(faint), r.membrosPorGrupo[rock])
        // A reprodução global não herda membros do cartão.
        assertEquals(listOf(numb, faint, inTheEnd), audiosReproduziveis(r.midias, emptyMap()))
        assertEquals("3 mídias · 2 coleções", contagemResultados(r.midias.size, r.grupos.size, true))
    }

    @Test
    fun cartaoSoPeloNomeNaoViraZeroResultadosNemReproducaoGlobal() {
        val r = buscarBiblioteca(biblioteca, org, "mix", null, "", dentroDeGrupo = false)
        assertTrue(r.midias.isEmpty())
        assertEquals(listOf(mix), r.grupos.map { it.id })
        assertEquals(listOf(numb, avril, clipe), r.membrosPorGrupo[mix])
        assertEquals("Nenhuma mídia · 1 coleção", contagemResultados(0, 1, true))
        assertEquals("1 mídia · 2 coleções", contagemResultados(1, 2, true))
        assertEquals("0 resultados", contagemResultados(0, 0, true))
        // Coleção manual também aparece pelo nome, sem levar os membros para as linhas.
        val manual = org.criar(biblioteca, listOf(solta.id), "Favoritas Linkin")
        val m = buscarBiblioteca(biblioteca, manual, "linkin", null, "", false)
        assertFalse(solta in m.midias)
        assertEquals(listOf(solta), m.membrosPorGrupo[manual.grupo(solta)])
    }

    @Test
    fun buscaRespeitaTipoEOrigemNasLinhasENosCartoes() {
        // Só vídeos: a playlist casa pelo nome e resume apenas o vídeo; nenhuma linha pelo nome.
        val videos = buscarBiblioteca(biblioteca, org, "linkin park", false, "", false)
        assertTrue(videos.midias.isEmpty())
        assertEquals(listOf(mix), videos.grupos.map { it.id })
        assertEquals(listOf(clipe), videos.membrosPorGrupo[mix])
        // Só áudios: o vídeo sai do cartão.
        assertEquals(listOf(numb, avril), buscarBiblioteca(biblioteca, org, "linkin park", true, "", false).membrosPorGrupo[mix])
        // Origem sem nenhum membro do grupo: cartão não aparece nem pelo nome.
        val insta = buscarBiblioteca(biblioteca, org, "rock", null, "instagram", false)
        assertTrue(insta.grupos.isEmpty())
        assertTrue(insta.midias.isEmpty())
        val local = buscarBiblioteca(biblioteca + faixa("Linkin Park - Local", plataforma = "").copy(vinculoRecuperado = true), org, "linkin", null, "local", false)
        assertEquals(listOf("Linkin Park - Local"), local.midias.map { it.titulo })
        assertTrue(local.grupos.isEmpty())
    }

    @Test
    fun dentroDoGrupoBuscaSoPeloTitulo() {
        val membros = org.membros(biblioteca, mix)
        val pelo = buscarBiblioteca(membros, org, "Linkin Park Mix", null, "", dentroDeGrupo = true)
        assertTrue(pelo.midias.isEmpty())
        assertTrue(pelo.grupos.isEmpty())
        assertEquals(listOf(avril, clipe), buscarBiblioteca(membros, org, "avril", null, "", true).midias)
        assertEquals(listOf(avril), buscarBiblioteca(membros, org, "avril", true, "", true).midias)
    }

    @Test
    fun cartaoDaBuscaReproduzSoAudiosDisponiveis() {
        val r = buscarBiblioteca(biblioteca, org, "linkin park", null, "", false)
        val indisponiveis = mapOf(avril.id to "sem acesso", faint.id to "sem acesso")
        assertEquals(listOf(numb), audiosReproduziveis(r.membrosPorGrupo.getValue(mix), indisponiveis))
        assertTrue(audiosReproduziveis(r.membrosPorGrupo.getValue(rock), indisponiveis).isEmpty())
        assertEquals(listOf(numb, inTheEnd), audiosReproduziveis(r.midias, indisponiveis))
    }

    @Test
    fun semBuscaPreservaCartoesESecoesAvulsas() {
        for (vazia in listOf("", "   ")) {
            val r = buscarBiblioteca(biblioteca, org, vazia, null, "", false)
            assertEquals(biblioteca, r.midias)
            assertEquals(listOf(mix, rock), r.grupos.map { it.id })
            assertTrue(r.ocultarAgrupados)
            val secoes = secoesBiblioteca(r.midias, org, r.ocultarAgrupados)
            assertEquals(listOf(inTheEnd, solta), secoes.audios)
            assertTrue(secoes.videos.isEmpty())
            assertEquals("7 resultados", contagemResultados(r.midias.size, r.grupos.size, false))
        }
        val audios = buscarBiblioteca(biblioteca, org, "", true, "", false)
        assertEquals(biblioteca.filter { it.audio }, audios.midias)
        assertEquals(listOf(numb, avril), audios.membrosPorGrupo[mix])
        val instagram = buscarBiblioteca(biblioteca, org, "", null, "instagram", false)
        assertEquals(listOf(clipe), instagram.midias)
        assertEquals(listOf(mix), instagram.grupos.map { it.id })
        val dentro = buscarBiblioteca(org.membros(biblioteca, rock), org, "", null, "", true)
        assertEquals(listOf(faint, sk8er), dentro.midias)
        assertFalse(dentro.ocultarAgrupados)
    }

    @Test
    fun descarteSoPermiteTarefasEncerradasSemDadosPreservados() {
        val m = midia("a", "g").copy(estado = Estado.Cancelado)
        assertTrue(m.podeDescartarTarefa)
        assertTrue(m.copy(estado = Estado.Falhou).podeDescartarTarefa)
        assertTrue(m.copy(estado = Estado.Interrompido).podeDescartarTarefa)
        for (estado in listOf(Estado.Disponivel, Estado.Pendente, Estado.Cancelando, Estado.Baixando)) {
            assertFalse(m.copy(estado = estado).podeDescartarTarefa)
        }
        assertFalse(m.copy(arquivo = "a.mp3").podeDescartarTarefa)
        assertFalse(m.copy(documento = "content://teste").podeDescartarTarefa)
        assertFalse(m.copy(pendente = "a.mp3").podeDescartarTarefa)
        assertFalse(m.copy(fonte = "inteiro.mp3").podeDescartarTarefa)
    }

    @Test fun buscaIgnoraAcentoMaiusculaEOrdemDasPalavras() {
        assertTrue(corresponde("Canção do Mar", palavras("cancao")))
        assertTrue(corresponde("cancao do mar", palavras("CANÇÃO")))
        assertTrue(corresponde("Spring - Blender Open Movie", palavras(" blender  spring ")))
        assertFalse(corresponde("Spring - Blender Open Movie", palavras("blender verão")))
        assertTrue(corresponde("日本語のタイトル", palavras("日本")))
        assertTrue(corresponde("qualquer nome", palavras("   ")))
    }

    @Test fun destaqueDaBuscaCaiNasLetrasCertasDoTitulo() {
        fun achados(nome: String, busca: String) = trechosDaBusca(nome, palavras(busca)).map(nome::substring)
        assertEquals(listOf("Canção"), achados("A Canção do Mar", "cancao"))
        assertEquals(listOf("Blender", "Spring"), achados("Spring - Blender Open Movie", "blender spring"))
        // O mesmo título com o acento escrito em dois sinais.
        assertEquals(listOf("Canc\u0327a\u0303o"), achados("Canc\u0327a\u0303o nova", "canção"))
        assertEquals(emptyList<String>(), achados("Canção", "verão"))
        assertEquals(emptyList<String>(), achados("Canção", "  "))
    }

    @Test fun ordemPorNomeNaoJogaAcentosParaOFim() {
        val nomes = listOf("Zebra", "Último", "ação", "Azul", "Água", "banana")
        assertEquals(listOf("ação", "Água", "Azul", "banana", "Último", "Zebra"), nomes.sortedBy(::semAcento))
    }
}
