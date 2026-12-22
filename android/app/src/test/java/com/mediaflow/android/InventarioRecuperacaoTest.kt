package com.mediaflow.android

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.ArquivoConferido
import com.mediaflow.android.biblioteca.BuscaRecuperacao
import com.mediaflow.android.biblioteca.CandidatoRecuperacao
import com.mediaflow.android.biblioteca.EntradaRecuperacao
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.InventarioRecuperacao
import com.mediaflow.android.biblioteca.LimiteRecuperacao
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.SituacaoRecuperacao
import com.mediaflow.android.biblioteca.conferirArquivos
import com.mediaflow.android.biblioteca.descobrirMidias
import com.mediaflow.android.biblioteca.identidadeDocumento
import com.mediaflow.android.biblioteca.mesmoNome
import com.mediaflow.android.biblioteca.planejarRecuperacao
import com.mediaflow.android.biblioteca.prepararManifesto
import com.mediaflow.android.biblioteca.restaurarVinculos

class InventarioRecuperacaoTest {
    private val bytes = "conteúdo de ensaio".toByteArray()
    private val copia = bytes.inputStream().use(::hashDe)
    private val m = Midia("11111111-2222-4333-8444-555555555555", "t", "", Estado.Disponivel,
        formato = "mp3", audio = true, tamanho = copia.bytes, sha256 = copia.sha256)
    private val manifesto = prepararManifesto(listOf(m), OrganizacaoBiblioteca())
    private val local = Local("renomeada.mp3", "content://provedor/tree/a/document/x%3Ay")
    private val entrada = EntradaRecuperacao(local, copia.bytes)

    @Test fun resumoDaBuscaOmiteZerosEDistingueNovasDeVinculos() {
        val inventario = InventarioRecuperacao(emptyList(), 0, 0, 0)
        val nova = CandidatoRecuperacao(m, SituacaoRecuperacao.Recuperavel)
        val ambigua = CandidatoRecuperacao(m, SituacaoRecuperacao.Ambigua)
        fun resumo(vararg itens: CandidatoRecuperacao) = BuscaRecuperacao(inventario, itens.toList()).resumoBusca()
        assertTrue(resumo().startsWith("Nenhuma mídia"))
        assertEquals("1 correspondência ambígua", resumo(ambigua))
        assertEquals("1 mídia nova · 1 vínculo a restaurar · 2 correspondências ambíguas",
            resumo(nova, nova.copy(anterior = m), ambigua, ambigua))
        assertEquals("1 já na biblioteca", resumo(nova.copy(situacao = SituacaoRecuperacao.JaRegistrada)))
    }

    @Test fun pendenciasAparecemAntesDasMidiasJaRegistradas() {
        val registrado = CandidatoRecuperacao(m, SituacaoRecuperacao.JaRegistrada)
        val conflito = CandidatoRecuperacao(m.copy(id = "conflito"), SituacaoRecuperacao.Conflito)
        val recuperavel = CandidatoRecuperacao(m.copy(id = "recuperavel"), SituacaoRecuperacao.Recuperavel)
        val ausente = CandidatoRecuperacao(m.copy(id = "ausente"), SituacaoRecuperacao.Ausente)
        val ambiguo = CandidatoRecuperacao(m.copy(id = "ambiguo"), SituacaoRecuperacao.Ambigua)
        val outro = registrado.copy(midia = m.copy(id = "outro"))
        val original = listOf(registrado, conflito, recuperavel, ausente, outro, ambiguo)
        val busca = BuscaRecuperacao(InventarioRecuperacao(emptyList(), 0, 0, 0), original)
        assertEquals(listOf(conflito, ausente, ambiguo, registrado, outro), busca.foraDaSelecao())
        assertEquals(original, busca.candidatos)
    }

    @Test fun calculaHashRealEFiltraTamanhoAntesDaLeitura() {
        var leituras = 0
        val r = conferirArquivos(manifesto, sequenceOf(entrada.copy(tamanho = 1), entrada.copy(tamanho = null), entrada),
            { leituras++; bytes.inputStream() }, { _, _ -> true })
        assertEquals(2, leituras)
        assertEquals(3, r.examinados)
        assertEquals(2 * copia.bytes, r.bytesLidos)
        assertEquals(listOf(ArquivoConferido(local, copia), ArquivoConferido(local, copia)), r.arquivos)
    }

    @Test fun recusaBytesAlteradosETipoDeMidiaDivergente() {
        val alterados = bytes.copyOf().apply { this[0] = 0 }
        assertTrue(conferirArquivos(manifesto, sequenceOf(entrada), { alterados.inputStream() }, { _, _ -> true }).arquivos.isEmpty())
        val r = conferirArquivos(manifesto, sequenceOf(entrada), { bytes.inputStream() }, { _, _ -> false })
        assertTrue(r.arquivos.isEmpty()); assertEquals(1, r.inacessiveis)
    }

    @Test fun falhaDeLeituraNaoViraEvidencia() {
        val r = conferirArquivos(manifesto, sequenceOf(entrada), { throw IOException("sem acesso") }, { _, _ -> true })
        assertTrue(r.arquivos.isEmpty()); assertEquals(1, r.inacessiveis)
    }

    @Test fun limitesECancelamentoNaoRetornamPlanoParcial() {
        assertThrows(LimiteRecuperacao::class.java) {
            conferirArquivos(manifesto, sequenceOf(entrada, entrada), { bytes.inputStream() }, { _, _ -> true }, limiteItens = 1)
        }
        assertThrows(LimiteRecuperacao::class.java) {
            conferirArquivos(manifesto, sequenceOf(entrada), { bytes.inputStream() }, { _, _ -> true }, limiteBytes = copia.bytes - 1)
        }
        var chamadas = 0
        assertThrows(CancellationException::class.java) {
            conferirArquivos(manifesto, sequenceOf(entrada), { bytes.inputStream() }, { _, _ -> true }, { if (++chamadas > 1) throw CancellationException() })
        }
    }

    @Test fun descobertaNaoInventaOrigemERecusaCopiasAmbiguas() {
        val outra = entrada.copy(local = Local("copia.mp3", "content://provedor/tree/a/document/z"))
        val (novo, inventario) = descobrirMidias(sequenceOf(entrada, outra), { bytes.inputStream() }, { true })
        val registro = novo.midias.single()
        assertEquals("", registro.origem)
        assertEquals("", registro.grupo)
        assertEquals("", registro.documento)
        assertEquals("renomeada", registro.titulo)
        assertEquals(copia.sha256, registro.sha256)
        assertEquals(2, inventario.arquivos.size)
        assertEquals(SituacaoRecuperacao.Ambigua, planejarRecuperacao(novo, emptyList(), inventario.arquivos).single().situacao)
        val (unico, leitura) = descobrirMidias(sequenceOf(entrada), { bytes.inputStream() }, { true })
        assertEquals(registro.id, unico.midias.single().id)
        val plano = planejarRecuperacao(unico, emptyList(), leitura.arquivos)
        assertEquals(SituacaoRecuperacao.Recuperavel, plano.single().situacao)
        val restauradas = restaurarVinculos(emptyList(), OrganizacaoBiblioteca(), unico, plano).first
        assertTrue(restauradas.single().vinculoRecuperado)
        assertEquals(SituacaoRecuperacao.JaRegistrada, planejarRecuperacao(unico, restauradas, leitura.arquivos).single().situacao)
    }

    @Test fun descobertaRespeitaLimitesCancelamentoEValidacao() {
        assertThrows(LimiteRecuperacao::class.java) {
            descobrirMidias(sequenceOf(entrada), { bytes.inputStream() }, { true }, limiteBytes = copia.bytes - 1)
        }
        assertThrows(CancellationException::class.java) {
            descobrirMidias(sequenceOf(entrada), { bytes.inputStream() }, { true }, { throw CancellationException() })
        }
        val (m, i) = descobrirMidias(sequenceOf(entrada, entrada.copy(tamanho = 1)), { bytes.inputStream() }, { false })
        assertTrue(m.midias.isEmpty())
        assertEquals(2, i.inacessiveis)
    }

    @Test fun descobertaDePastaMistaExplicaIncompativeisEConservaMetadados() {
        val formatos = listOf("mp3", "mp4", "m4a", "webm", "ogg", "wav", "flac", "pdf", "mp3")
        val entradas = formatos.mapIndexed { i, formato ->
            EntradaRecuperacao(Local("arquivo-$i.$formato", "content://provedor/tree/a/document/$i"), null, listOf("Pasta", "Subpasta"))
        }
        val (m, inventario) = descobrirMidias(entradas.asSequence(),
            { arquivo -> arquivo.nome.toByteArray().inputStream() }, { error("deve usar metadados") },
            metadados = { arquivo ->
                if (arquivo.nome == "arquivo-8.mp3") throw com.mediaflow.android.motor.ErroMidia("Codec não suportado")
                com.mediaflow.android.biblioteca.MetadadosImportacao(
                    audio = arquivo.nome.substringAfterLast('.') !in setOf("mp4", "webm"), duracao = 12, qualidade = "qualidade")
            })
        assertEquals(6, m.midias.size)
        assertEquals(2, inventario.ignorados)
        assertEquals(1, inventario.inacessiveis)
        assertEquals(3, inventario.problemas.size)
        assertTrue(inventario.problemas.any { "Codec não suportado" in it })
        assertTrue(m.midias.all { it.duracao == 12L && it.qualidade == "qualidade" && it.origem.isEmpty() })
        assertTrue(inventario.pastas.values.all { it == listOf("Pasta", "Subpasta") })
        assertEquals(2, m.midias.count { !it.audio })
    }

    @Test fun organizacaoDaImportacaoReutilizaColecoesESomenteNovosItens() {
        val itens = listOf(m, m.copy(id = "21111111-2222-4333-8444-555555555555"),
            m.copy(id = "31111111-2222-4333-8444-555555555555"), m.copy(id = "41111111-2222-4333-8444-555555555555"))
        val novos = itens.drop(1).mapIndexed { i, midia ->
            com.mediaflow.android.biblioteca.CandidatoRecuperacao(midia, SituacaoRecuperacao.Recuperavel,
                Local("$i.mp3", "content://provedor/tree/a/document/$i"))
        }
        val inicial = OrganizacaoBiblioteca().criar(itens, listOf(m.id), "Existente")
        val pastas = novos.associate { requireNotNull(it.local) to if (it == novos.last()) emptyList() else listOf("Álbuns", "Rock") }
        val porPastas = com.mediaflow.android.biblioteca.organizarImportadas(inicial, itens, novos, pastas,
            com.mediaflow.android.biblioteca.OrganizacaoImportacao(com.mediaflow.android.biblioteca.ModoImportacao.Pastas))
        assertEquals("Existente", porPastas.colecao(m)?.nome)
        assertEquals("Álbuns › Rock", porPastas.colecao(itens[1])?.nome)
        assertEquals(porPastas.grupo(itens[1]), porPastas.grupo(itens[2]))
        assertEquals("", porPastas.grupo(itens[3]))
        val destino = inicial.grupo(m)
        val movida = com.mediaflow.android.biblioteca.organizarImportadas(inicial, itens, novos, pastas,
            com.mediaflow.android.biblioteca.OrganizacaoImportacao(com.mediaflow.android.biblioteca.ModoImportacao.Existente, destino))
        assertTrue(itens.all { movida.grupo(it) == destino })
        val criada = com.mediaflow.android.biblioteca.organizarImportadas(inicial, itens, novos, pastas,
            com.mediaflow.android.biblioteca.OrganizacaoImportacao(com.mediaflow.android.biblioteca.ModoImportacao.Nova, nome = "Importadas"))
        assertEquals("Importadas", criada.colecao(itens[1])?.nome)
        assertEquals("Existente", criada.colecao(m)?.nome)
    }

    @Test fun mesmaIdentidadeEmArvoresDistintasNaoReivindicaDocumentoDuasVezes() {
        val alias = local.copy(documento = "content://provedor/tree/b/document/x%3Ay")
        assertEquals(identidadeDocumento(local.documento), identidadeDocumento(alias.documento))
        assertNotEquals(identidadeDocumento(local.documento), identidadeDocumento(alias.documento.replace("provedor", "outro")))
        val r = planejarRecuperacao(manifesto, emptyList(), listOf(ArquivoConferido(local, copia), ArquivoConferido(alias, copia))).single()
        assertEquals(SituacaoRecuperacao.Recuperavel, r.situacao)
        val existente = m.copy(id = "21111111-2222-4333-8444-555555555555", documento = alias.documento, arquivo = "anterior.mp3", sha256 = "")
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(manifesto, listOf(existente), listOf(ArquivoConferido(local, copia))).single().situacao)
    }

    @Test fun nomeDoArquivoSoApareceQuandoDizAlgoAlemDoTitulo() {
        assertTrue(mesmoNome("Caminandes 3_ Llamigos.mp4", "Caminandes 3: Llamigos"))
        assertTrue(mesmoNome("Canção do dia....mp3", "Canção do dia..."))
        assertFalse(mesmoNome("trailer (1).mp4", "trailer"))
        assertFalse(mesmoNome("VID_2024.mp4", "Aniversário"))
    }
}
