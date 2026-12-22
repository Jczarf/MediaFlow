package com.mediaflow.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.armazenamento.Copia
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.biblioteca.ArquivoConferido
import com.mediaflow.android.biblioteca.ColecaoBiblioteca
import com.mediaflow.android.biblioteca.ErroArquivoAusente
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.LimiteManifesto
import com.mediaflow.android.biblioteca.ManifestoBiblioteca
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.Registros
import com.mediaflow.android.biblioteca.SituacaoRecuperacao
import com.mediaflow.android.biblioteca.chaveDocumentoPrimario
import com.mediaflow.android.biblioteca.codificarManifesto
import com.mediaflow.android.biblioteca.codificarRegistros
import com.mediaflow.android.biblioteca.decodificarRegistros
import com.mediaflow.android.biblioteca.lerManifesto
import com.mediaflow.android.biblioteca.planejarRecuperacao
import com.mediaflow.android.biblioteca.Acrescimos
import com.mediaflow.android.biblioteca.prepararManifesto
import com.mediaflow.android.biblioteca.prepararManifestoRecuperavel
import com.mediaflow.android.biblioteca.restaurarVinculos

class ManifestoBibliotecaTest {
    private val id = "11111111-2222-4333-8444-555555555555"
    private val outro = "21111111-2222-4333-8444-555555555555"
    private val hash = "a".repeat(64)
    private val midia = Midia(id, "Música", "https://youtu.be/abcdefghijk?si=segredo", Estado.Disponivel,
        arquivo = "antiga.mp3", formato = "mp3", tamanho = 100, audio = true, sha256 = hash,
        plataforma = "youtube", documento = "content://antigo/arquivo", miniatura = "https://cdn.example/?token=x", opcao = "mp3")
    private val novo = ArquivoConferido(Local("renomeada.mp3", "content://pasta/autorizada"), Copia(100, hash))
    private fun manifesto(vararg itens: Midia) = prepararManifesto(itens.toList(), OrganizacaoBiblioteca())

    @Test fun copiaPortavelPreservaMetadadosEOrganizacaoSemCaminhosOuTarefas() {
        val colecao = OrganizacaoBiblioteca().criar(listOf(midia), listOf(id), "Favoritas")
        val m = prepararManifesto(listOf(midia, midia.copy(id = outro, estado = Estado.Pendente)), colecao)
        val bytes = codificarManifesto(m)
        val lida = lerManifesto(bytes.inputStream())
        assertEquals(m, lida)
        assertEquals("Favoritas", lida.organizacao.colecao(lida.midias.single())!!.nome)
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", lida.midias.single().origem)
        assertFalse(bytes.decodeToString().contains("content://"))
        assertFalse(bytes.decodeToString().contains("segredo"))
        assertFalse(bytes.decodeToString().contains("token="))
        assertEquals("", prepararManifesto(listOf(midia.copy(origem = "https://exemplo.org/?token=privado", plataforma = "")), colecao).midias.single().origem)
    }

    @Test fun favoritasVaoNoBackupEUmAntigoContinuaValendo() {
        val m = prepararManifesto(listOf(midia, midia.copy(id = outro)), OrganizacaoBiblioteca(), Acrescimos(setOf(outro, "inexistente"), mapOf(id to "[00:01.00] verso", outro to " ", "inexistente" to "x")))
        assertEquals(Acrescimos(setOf(outro), mapOf(id to "[00:01.00] verso")), m.acrescimos)
        val texto = codificarManifesto(m).decodeToString()
        assertEquals(m, lerManifesto(texto.byteInputStream()))
        // Sem favoritas, o documento é igual ao das versões anteriores.
        assertFalse(codificarManifesto(manifesto(midia)).decodeToString().let { "favoritas" in it || "letras" in it })
        assertEquals(Acrescimos(), lerManifesto(codificarManifesto(manifesto(midia)).inputStream()).acrescimos)
        // Letras demais não estouram o documento: sobram as primeiras.
        val muitas = List(60) { i -> midia.copy(id = "%08d-2222-4333-8444-555555555555".format(i)) }
        val cheio = prepararManifesto(muitas, OrganizacaoBiblioteca(), Acrescimos(letras = muitas.associate { it.id to "a".repeat(60_000) }))
        assertEquals(34, cheio.acrescimos.letras.size)
        assertEquals(cheio, lerManifesto(codificarManifesto(cheio).inputStream()))
        // Um campo adulterado não impede a leitura nem inventa uma mídia.
        val torto = org.json.JSONObject(texto).put("favoritas", org.json.JSONArray(listOf(7, "x", outro))).put("letras", 3).toString()
        assertEquals(Acrescimos(setOf(outro)), lerManifesto(torto.byteInputStream()).acrescimos)
        assertEquals(emptySet<String>(), lerManifesto(org.json.JSONObject(texto).put("favoritas", "x").toString().byteInputStream()).acrescimos.favoritas)
    }

    @Test fun backupPreservaRegistroAusenteSemIncluirTarefasOuFalhasDeDownload() {
        val ausente = midia.copy(estado = Estado.Interrompido, erro = ErroArquivoAusente, arquivo = "", documento = "")
        val org = OrganizacaoBiblioteca().criar(listOf(midia), listOf(id), "Favoritas")
        val excluidos = listOf(
            ausente.copy(erro = "Falha de rede"), ausente.copy(pendente = "parcial.mp3"),
            ausente.copy(fonte = "origem-parcial"), ausente.copy(sha256 = ""),
            ausente.copy(estado = Estado.Pendente)
        )
        val m = prepararManifestoRecuperavel(listOf(ausente) + excluidos.mapIndexed { i, item ->
            item.copy(id = java.util.UUID(0, i.toLong() + 1).toString())
        }, org)
        assertEquals(listOf(id), m.midias.map { it.id })
        assertEquals(Estado.Disponivel, m.midias.single().estado)
        assertEquals("Favoritas", m.organizacao.colecao(m.midias.single())!!.nome)
        assertEquals(m, lerManifesto(codificarManifesto(m).inputStream()))
        assertEquals(SituacaoRecuperacao.Recuperavel, planejarRecuperacao(m, listOf(ausente), listOf(novo), setOf(id)).single().situacao)
    }

    @Test fun entradaInvalidaOuFuturaNaoViraBiblioteca() {
        val texto = codificarManifesto(manifesto(midia)).decodeToString()
        val raiz = JSONObject(texto)
        raiz.put("versao", 99)
        assertThrows(Exception::class.java) { lerManifesto(raiz.toString().byteInputStream()) }
        assertThrows(Exception::class.java) { lerManifesto("{incompleto".byteInputStream()) }
        assertThrows(Exception::class.java) { lerManifesto(ByteArray(LimiteManifesto + 1).inputStream()) }
        raiz.put("versao", 1)
        raiz.getJSONObject("biblioteca").getJSONArray("midias").getJSONObject(0).put("sha256", "inválido")
        assertThrows(Exception::class.java) { lerManifesto(raiz.toString().byteInputStream()) }
    }

    @Test fun recusaVersaoNaoInteiraEPlanosComLocalInvalido() {
        val original = codificarManifesto(manifesto(midia)).decodeToString()
        for (v in listOf<Any>("1", 1.9, 2)) {
            val raiz = JSONObject(original).put("versao", v)
            assertThrows(Exception::class.java) { lerManifesto(raiz.toString().byteInputStream()) }
        }
        for (local in listOf(Local("x.mp3"), Local("../x.mp3", novo.local.documento), Local("x.mp3", "https://example.org/x"))) {
            assertEquals(SituacaoRecuperacao.Conflito, planejarRecuperacao(manifesto(midia), emptyList(), listOf(novo.copy(local = local))).single().situacao)
        }
    }

    @Test fun nomeMudadoSoRecuperaComHashETamanhoCorrespondentes() {
        val m = manifesto(midia)
        val r = planejarRecuperacao(m, emptyList(), listOf(novo)).single()
        assertEquals(SituacaoRecuperacao.Recuperavel, r.situacao)
        assertEquals(novo.local, r.local)
        assertEquals(id, r.midia.id)
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(m, emptyList(), listOf(novo.copy(copia = Copia(101, hash)))).single().situacao)
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(m, emptyList(), listOf(novo.copy(copia = Copia(100, "b".repeat(64))))).single().situacao)
    }

    @Test fun seisParesLocaisEYoutubeNaoSaoFundidosNemRelincados() {
        val locais = (1..6).map {
            midia.copy(id = "$it" + id.drop(1), origem = "", plataforma = "", sha256 = "$it".repeat(64),
                documento = "", arquivo = "", estado = Estado.Interrompido)
        }
        val disponiveis = locais.mapIndexed { i, m ->
            midia.copy(id = java.util.UUID.randomUUID().toString(), sha256 = m.sha256, documento = "content://pasta/$i")
        }
        val arquivos = disponiveis.map { ArquivoConferido(it.local, Copia(it.tamanho, it.sha256)) }
        val backup = manifesto(*locais.map { it.copy(estado = Estado.Disponivel) }.toTypedArray())
        val atuais = locais + disponiveis
        for (descoberta in listOf(false, true)) {
            val plano = planejarRecuperacao(backup, atuais, arquivos, locais.map { it.id }.toSet(), descoberta)
            assertEquals(6, plano.size)
            assertTrue(plano.all { it.situacao == SituacaoRecuperacao.Conflito && it.local == null &&
                it.motivo?.contains("Duplicidade lógica") == true })
        }
    }

    @Test fun relincagemConfereTipoEIdentificaDocumentoReivindicado() {
        val backup = manifesto(midia)
        fun plano(vararg atuais: Midia) = planejarRecuperacao(backup, atuais.toList(), listOf(novo), setOf(id)).single()
        assertEquals(SituacaoRecuperacao.Conflito, plano(midia.copy(audio = false)).situacao)
        val previa = plano(midia)
        assertTrue(previa.relincagem)
        val alterada = midia.copy(vinculoRecuperado = true)
        assertNotEquals(previa, plano(alterada))
        assertThrows(IllegalArgumentException::class.java) {
            restaurarVinculos(listOf(alterada), OrganizacaoBiblioteca(), backup, listOf(previa))
        }
        assertFalse(plano().relincagem)
        val dono = midia.copy(id = outro, documento = novo.local.documento, sha256 = "")
        assertTrue(plano(midia, dono).motivo!!.contains("reivindicado"))
        assertNull(plano(midia, dono).local)
    }

    @Test fun repeticaoEConflitosNaoCriamOutraIdentidade() {
        val m = manifesto(midia)
        assertEquals(SituacaoRecuperacao.JaRegistrada, planejarRecuperacao(m, listOf(midia), listOf(novo)).single().situacao)
        assertEquals(SituacaoRecuperacao.Conflito, planejarRecuperacao(m, listOf(midia.copy(sha256 = "b".repeat(64))), listOf(novo)).single().situacao)
        assertEquals(SituacaoRecuperacao.Conflito, planejarRecuperacao(m, listOf(midia.copy(id = outro)), listOf(novo)).single().situacao)
        val descoberta = planejarRecuperacao(m, listOf(midia.copy(id = outro)), listOf(novo), semManifesto = true)
        assertEquals(SituacaoRecuperacao.JaRegistrada, descoberta.single().situacao)
        val reivindicado = midia.copy(id = outro, arquivo = novo.local.nome, documento = novo.local.documento, sha256 = "")
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(m, listOf(reivindicado), listOf(novo)).single().situacao)
    }

    @Test fun copiasIdenticasExigemRevisaoEmVezDeAtribuicaoArbitraria() {
        val copia = novo.copy(local = Local("copia.mp3", "content://outra/arquivo"))
        assertEquals(SituacaoRecuperacao.Ambigua, planejarRecuperacao(manifesto(midia), emptyList(), listOf(novo, copia)).single().situacao)
        assertTrue(planejarRecuperacao(manifesto(midia, midia.copy(id = outro)), emptyList(), listOf(novo)).all { it.situacao == SituacaoRecuperacao.Ambigua })
        assertEquals(SituacaoRecuperacao.Recuperavel, planejarRecuperacao(manifesto(midia), emptyList(), listOf(novo, novo)).single().situacao)
    }

    @Test fun documentoRenomeadoNaoPodeSerReivindicadoDuasVezes() {
        val renomeado = novo.copy(local = novo.local.copy(nome = "outro nome.mp3"))
        val m = manifesto(midia)
        assertEquals(SituacaoRecuperacao.Recuperavel, planejarRecuperacao(m, emptyList(), listOf(novo, renomeado)).single().situacao)
        val outroRegistro = midia.copy(id = outro, arquivo = "nome antigo.mp3", documento = novo.local.documento, sha256 = "")
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(m, listOf(outroRegistro), listOf(novo)).single().situacao)
        assertEquals(SituacaoRecuperacao.Conflito, planejarRecuperacao(m, emptyList(), listOf(novo, renomeado.copy(copia = Copia(100, "b".repeat(64))))).single().situacao)
    }

    @Test fun entradaProfundaOuUtf8InvalidoERecusada() {
        assertThrows(Exception::class.java) { lerManifesto(("[".repeat(1000) + "]".repeat(1000)).byteInputStream()) }
        assertThrows(Exception::class.java) { lerManifesto(byteArrayOf(0xC3.toByte(), 0x28).inputStream()) }
        val titulo = "Chaves { [ dentro de aspas } ]"
        val m = manifesto(midia.copy(titulo = titulo))
        assertEquals(titulo, lerManifesto(codificarManifesto(m).inputStream()).midias.single().titulo)
    }

    @Test fun planejadorNaoPropagaCaminhosDeclaradosNoManifestoBruto() {
        val bruto = ManifestoBiblioteca(listOf(midia), OrganizacaoBiblioteca())
        val r = planejarRecuperacao(bruto, emptyList(), listOf(novo)).single()
        assertEquals(SituacaoRecuperacao.Recuperavel, r.situacao)
        assertEquals("", r.midia.documento)
        assertEquals("", r.midia.arquivo)
        assertEquals(novo.local, r.local)
    }

    @Test fun registrosAtuaisComIdRepetidoNaoDependemDaOrdem() {
        val atuais = listOf(midia, midia.copy(sha256 = "b".repeat(64)))
        for (ordem in listOf(atuais, atuais.reversed())) {
            val r = planejarRecuperacao(manifesto(midia), ordem, listOf(novo)).single()
            assertEquals(SituacaoRecuperacao.Conflito, r.situacao)
            assertNull(r.local)
        }
    }

    @Test fun observacoesRepetidasSaoPercorridasEmTempoLinear() {
        fun visitas(n: Int): Int {
            var acessos = 0
            val lista = object : AbstractList<ArquivoConferido>() {
                override val size = n
                override fun get(index: Int): ArquivoConferido { acessos++; return novo }
            }
            assertEquals(SituacaoRecuperacao.Recuperavel, planejarRecuperacao(manifesto(midia), emptyList(), lista).single().situacao)
            return acessos
        }
        assertTrue(visitas(20_000) <= 2 * visitas(10_000) + 10)
    }

    @Test fun restauracaoMesclaColecaoSemAlterarOrganizacaoAtual() {
        val atual = midia.copy(id = outro, sha256 = "b".repeat(64), titulo = "Nome atual")
        val org = OrganizacaoBiblioteca().criar(listOf(atual), listOf(outro), "Coleção atual")
        val grupo = org.colecao(atual)!!.id
        val antiga = OrganizacaoBiblioteca(mapOf(grupo to ColecaoBiblioteca(grupo, "Nome antigo", false)), mapOf(id to grupo))
        val backup = prepararManifesto(listOf(midia), antiga)
        val candidatos = planejarRecuperacao(backup, listOf(atual), listOf(novo))
        val (lista, mesclada) = restaurarVinculos(listOf(atual), org, backup, candidatos)
        assertEquals(atual, lista.first())
        assertTrue(lista.last().vinculoRecuperado)
        assertEquals(novo.local, lista.last().local)
        assertEquals("Coleção atual", mesclada.colecao(lista.last())!!.nome)
        assertEquals(org.vinculos[outro], mesclada.vinculos[outro])
        assertEquals(SituacaoRecuperacao.JaRegistrada, planejarRecuperacao(backup, lista, listOf(novo)).single().situacao)
        val relida = decodificarRegistros(codificarRegistros(lista, organizacao = mesclada)) as Registros.Leitura.Lida
        assertTrue(relida.midias.last().vinculoRecuperado)
        assertFalse(prepararManifesto(relida.midias, relida.organizacao).midias.last().vinculoRecuperado)
    }

    @Test fun playlistAtualPendenteNaoTemNomeSubstituido() {
        val grupo = "31111111-2222-4333-8444-555555555555"
        val atual = midia.copy(id = outro, estado = Estado.Pendente, sha256 = "", grupo = grupo, grupoTitulo = "Atual", origem = "", arquivo = "", documento = "")
        val antiga = midia.copy(grupo = grupo, grupoTitulo = "Antiga")
        val backup = manifesto(antiga)
        val (lista, org) = restaurarVinculos(listOf(atual), OrganizacaoBiblioteca(), backup, planejarRecuperacao(backup, listOf(atual), listOf(novo)))
        assertEquals("Atual", org.colecao(lista.last())!!.nome)
        assertEquals("Atual", org.colecao(lista.first().copy(estado = Estado.Disponivel))!!.nome)
    }

    @Test fun aliasNaoConvertidoImpedeRestauracaoInsegura() {
        val legado = midia.copy(id = outro, sha256 = "", documento = "file:///sdcard/Download/MediaFlow/antiga.mp3")
        val saf = novo.copy(local = Local("antiga.mp3", "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FMediaFlow/document/primary%3ADownload%2FMediaFlow%2Fantiga.mp3"))
        val backup = manifesto(midia)
        assertEquals(SituacaoRecuperacao.Conflito, planejarRecuperacao(backup, listOf(legado), listOf(saf)).single().situacao)
        val chave = chaveDocumentoPrimario("Download/MediaFlow/antiga.mp3")!!
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(backup, listOf(legado), listOf(saf)) { true to chave }.single().situacao)
        assertNull(chaveDocumentoPrimario("Download/../Music/a.mp3"))
    }

    @Test fun relincagemConservaMetadadosAtuaisEAvulso() {
        val atual = midia.copy(titulo = "Nome atual", grupo = outro, grupoTitulo = "Playlist", estado = Estado.Interrompido, arquivo = "", documento = "", erro = ErroArquivoAusente)
        val org = OrganizacaoBiblioteca(vinculos = mapOf(id to ""))
        val backup = manifesto(midia)
        val candidatos = planejarRecuperacao(backup, listOf(atual), listOf(novo), setOf(id))
        val (lista, mesclada) = restaurarVinculos(listOf(atual), org, backup, candidatos)
        assertEquals("Nome atual", lista.single().titulo)
        assertEquals(Estado.Disponivel, lista.single().estado)
        assertEquals("", mesclada.grupo(lista.single()))
        assertFalse(lista.single().copy(estado = Estado.Interrompido).podeRepetir)
    }

    @Test fun relincarExigeAutorizacaoExplicitaERegistroNaoAtivo() {
        val m = manifesto(midia)
        assertEquals(SituacaoRecuperacao.Recuperavel, planejarRecuperacao(m, listOf(midia), listOf(novo), setOf(id)).single().situacao)
        assertEquals(SituacaoRecuperacao.JaRegistrada, planejarRecuperacao(m, listOf(midia.copy(estado = Estado.Pendente)), listOf(novo), setOf(id)).single().situacao)
        assertEquals(SituacaoRecuperacao.JaRegistrada, planejarRecuperacao(m, listOf(midia.copy(pendente = "pendente.mp3")), listOf(novo), setOf(id)).single().situacao)
    }
}
