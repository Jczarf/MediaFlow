package com.mediaflow.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecuperacaoTest {
    private val a = "0b6f8e1e-3c55-4d7a-9a3e-2f1c7d9e8a10"
    private val b = "6a1d2c3b-4e5f-4a6b-8c7d-9e0f1a2b3c4d"
    private val novo = "11111111-2222-4333-8444-555555555555"

    private fun local(nome: String, tamanho: Long = 10) = ArquivoLocal(nome, tamanho, 5_000)
    private fun midia(id: String, estado: Estado, arquivo: String = "", formato: String = "mp4") =
        Midia(id = id, titulo = "Título $id", origem = "https://exemplo.org/$id", estado = estado, arquivo = arquivo, formato = formato)

    @Test
    fun `registros perdidos nao apagam as midias existentes`() {
        val resultado = reconciliar(emptyList(), listOf(local("$a.mp4"), local("$b.mp3")), listOf("$a.jpg"), { novo })

        assertEquals(listOf(a, b), resultado.midias.map { it.id })
        assertTrue(resultado.midias.all { it.estado == Estado.Disponivel && it.titulo == TituloRecuperado })
        assertEquals(listOf(false, true), resultado.midias.map { it.audio })
        assertEquals(emptyList<String>(), resultado.miniaturasDescartaveis)
    }

    @Test
    fun `arquivo publicado antes da gravacao do registro volta como disponivel`() {
        val registros = listOf(midia(a, Estado.Processando))

        val resultado = reconciliar(registros, listOf(local("$a.mp4", 77)), emptyList())

        val recuperada = resultado.midias.single()
        assertEquals(Estado.Disponivel, recuperada.estado)
        assertEquals("$a.mp4", recuperada.arquivo)
        assertEquals(77, recuperada.tamanho)
        assertEquals("Título $a", recuperada.titulo)
    }

    @Test
    fun `publicacao com nome alternativo tambem e reconhecida`() {
        val resultado = reconciliar(listOf(midia(a, Estado.Baixando)), listOf(local("$a-1.mp4")), null)
        assertEquals("$a-1.mp4", resultado.midias.single().arquivo)
    }

    @Test
    fun `tarefas em andamento ficam interrompidas e cancelamentos terminam cancelados`() {
        val resultado = reconciliar(
            listOf(midia(a, Estado.Baixando), midia(b, Estado.Cancelando), midia(novo, Estado.Pendente)),
            emptyList(), emptyList(),
        )
        assertEquals(listOf(Estado.Interrompido, Estado.Cancelado, Estado.Pendente), resultado.midias.map { it.estado })
    }

    @Test
    fun `registro concluido sem arquivo fica interrompido com o motivo`() {
        val resultado = reconciliar(listOf(midia(a, Estado.Disponivel, "$a.mp4")), emptyList(), emptyList())

        val item = resultado.midias.single()
        assertEquals(Estado.Interrompido, item.estado)
        assertEquals(ErroArquivoAusente, item.erro)
    }

    @Test
    fun `falha ao listar a pasta nao leva a conclusoes sobre arquivos`() {
        val registros = listOf(midia(a, Estado.Disponivel, "$a.mp4"))

        val resultado = reconciliar(registros, null, listOf("$b.jpg"))

        assertEquals(registros, resultado.midias)
        assertEquals(emptyList<String>(), resultado.miniaturasDescartaveis)
    }

    @Test
    fun `arquivo desconhecido que nao parece midia e mantido sem registro`() {
        val resultado = reconciliar(emptyList(), listOf(local("anotacao.txt")), emptyList())

        assertTrue(resultado.midias.isEmpty())
        assertEquals(listOf("anotacao.txt"), resultado.ignorados)
    }

    @Test
    fun `cada arquivo pertence a um unico registro`() {
        // Dois arquivos do mesmo id: um fica com o registro, o outro vira mídia recuperada.
        val resultado = reconciliar(
            listOf(midia(a, Estado.Disponivel, "$a.mp4")),
            listOf(local("$a.mp4"), local("$a.mp3")), emptyList(), { novo },
        )
        assertEquals(listOf("$a.mp4", "$a.mp3"), resultado.midias.map { it.arquivo })
        assertEquals(listOf(a, novo), resultado.midias.map { it.id })
    }

    @Test
    fun `so miniaturas sem nenhum registro sao descartaveis`() {
        val resultado = reconciliar(
            listOf(midia(a, Estado.Disponivel, "$a.mp4"), midia(b, Estado.Falhou)),
            listOf(local("$a.mp4")), listOf("$a.jpg", "$b.jpg", "$novo.jpg"),
        )
        assertEquals(listOf("$novo.jpg"), resultado.miniaturasDescartaveis)
    }

    @Test
    fun `promocoes ficam marcadas para validacao e preservadas nao sao promovidas`() {
        val preservada = midia(a, Estado.Falhou, "$a.mp4").copy(erro = ArquivoNaoConfirmado)
        val resultado = reconciliar(
            listOf(preservada, midia(b, Estado.Processando)),
            listOf(local("$a.mp4"), local("$b.mp4"), local("$novo.mp3")), emptyList(),
        )
        assertEquals(listOf(Estado.Falhou, Estado.Disponivel, Estado.Disponivel), resultado.midias.map { it.estado })
        assertEquals(setOf(b, novo), resultado.recuperadas)
        assertTrue(resultado.midias[0].preservada)
    }

    @Test
    fun `registro nao concluido perde a referencia a arquivo que sumiu`() {
        val resultado = reconciliar(listOf(midia(a, Estado.Falhou, "$a.mp4")), emptyList(), emptyList())
        assertEquals("", resultado.midias.single().arquivo)
    }

    @Test
    fun `estado consistente nao gera regravacao`() {
        val resultado = reconciliar(listOf(midia(a, Estado.Disponivel, "$a.mp4").copy(tamanho = 10)), listOf(local("$a.mp4")), listOf("$a.jpg"))
        assertEquals(false, resultado.alterada)
    }

    @Test
    fun `documento numa pasta escolhida nao e dado como ausente nem reivindica arquivos locais`() {
        val externa = midia(a, Estado.Disponivel, "Faixa.mp3", "mp3").copy(documento = "content://provedor/tree/x/document/y")
        val publicando = midia(b, Estado.Processando, "Outra.mp3", "mp3").copy(documento = "content://provedor/tree/x/document/z")
        val resultado = reconciliar(listOf(externa, publicando), listOf(local("Faixa.mp3")), emptyList()) { novo }
        val porId = resultado.midias.associateBy { it.id }
        assertEquals(externa, porId.getValue(a))
        // A publicação interrompida fica para a conferência pelo SHA-256, sem perder o documento.
        assertEquals(Estado.Interrompido, porId.getValue(b).estado)
        assertEquals(publicando.documento, porId.getValue(b).documento)
        // O arquivo local de mesmo nome não é atribuído ao documento externo: entra como recuperado.
        assertEquals(TituloRecuperado, porId.getValue(novo).titulo)
    }
}
