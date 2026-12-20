package com.mediaflow.android

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import com.mediaflow.android.biblioteca.CodificadorRegistros
import com.mediaflow.android.biblioteca.ColecaoBiblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.OrganizacaoBiblioteca
import com.mediaflow.android.biblioteca.codificarRegistros
import com.mediaflow.android.biblioteca.decodificarRegistros

class CodificadorRegistrosTest {
    @Test
    fun `reordena substitui e remove sem reutilizar campos antigos do mesmo id`() {
        val codificador = CodificadorRegistros()
        val primeira = Midia(UUID.randomUUID().toString(), "Música \"A\"\n", "")
        val segunda = Midia(UUID.randomUUID().toString(), "B", "")
        val colecao = ColecaoBiblioteca(UUID.randomUUID().toString(), "Coleção", false)
        val organizacao = OrganizacaoBiblioteca(mapOf(colecao.id to colecao), mapOf(segunda.id to colecao.id))
        val preservados = listOf("""{"id":"inválido"}""", "texto \"solto\"")
        fun conferir(lista: List<Midia>, grupos: OrganizacaoBiblioteca = OrganizacaoBiblioteca()) {
            val esperado = codificarRegistros(lista, preservados, grupos)
            val obtido = codificador.codificar(lista, preservados, grupos)
            assertEquals(esperado, obtido)
            assertEquals(decodificarRegistros(esperado), decodificarRegistros(obtido))
        }
        conferir(listOf(primeira, segunda))
        conferir(listOf(segunda, primeira.copy(estado = Estado.Cancelado)), organizacao)
        conferir(listOf(segunda))
        conferir(emptyList())
        conferir(listOf(primeira))
    }

    @Test
    fun `mede a codificacao de uma alteracao na fila com bibliotecas crescentes`() {
        val organizacao = OrganizacaoBiblioteca()
        for (quantidade in listOf(100, 500, 1000)) {
            val lista = MutableList(quantidade) { Midia(UUID(0, it.toLong()).toString(), "Faixa $it", "") }
            val codificador = CodificadorRegistros()
            codificador.codificar(lista, emptyList(), organizacao)
            val integral = mutableListOf<Long>()
            val parcial = mutableListOf<Long>()
            repeat(10) { rodada ->
                lista[0] = lista[0].copy(tamanho = rodada.toLong())
                val inicio = System.nanoTime()
                val esperado = codificarRegistros(lista)
                val meio = System.nanoTime()
                val obtido = codificador.codificar(lista, emptyList(), organizacao)
                val fim = System.nanoTime()
                assertEquals(esperado, obtido)
                if (rodada >= 3) {
                    integral += meio - inicio
                    parcial += fim - meio
                }
            }
            println("$quantidade mídias, mediana em µs: integral=${integral.sorted()[3] / 1000}, parcial=${parcial.sorted()[3] / 1000}")
        }
    }
}
