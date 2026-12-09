package com.mediaflow.android

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.biblioteca.ArquivoConferido
import com.mediaflow.android.biblioteca.EntradaRecuperacao
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.LimiteRecuperacao
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.SituacaoRecuperacao
import com.mediaflow.android.biblioteca.conferirArquivos
import com.mediaflow.android.biblioteca.descobrirMidias
import com.mediaflow.android.biblioteca.identidadeDocumento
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

    @Test fun mesmaIdentidadeEmArvoresDistintasNaoReivindicaDocumentoDuasVezes() {
        val alias = local.copy(documento = "content://provedor/tree/b/document/x%3Ay")
        assertEquals(identidadeDocumento(local.documento), identidadeDocumento(alias.documento))
        assertNotEquals(identidadeDocumento(local.documento), identidadeDocumento(alias.documento.replace("provedor", "outro")))
        val r = planejarRecuperacao(manifesto, emptyList(), listOf(ArquivoConferido(local, copia), ArquivoConferido(alias, copia))).single()
        assertEquals(SituacaoRecuperacao.Recuperavel, r.situacao)
        val existente = m.copy(id = "21111111-2222-4333-8444-555555555555", documento = alias.documento, arquivo = "anterior.mp3", sha256 = "")
        assertEquals(SituacaoRecuperacao.Ausente, planejarRecuperacao(manifesto, listOf(existente), listOf(ArquivoConferido(local, copia))).single().situacao)
    }
}
