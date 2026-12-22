package com.mediaflow.android.ui

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.CorrespondenciaDownload
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.VinculoDownload
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.transferencias.Trecho
import com.mediaflow.android.transferencias.relogio

internal data class ConfirmacaoDownload(val consulta: Consulta, val opcao: Opcao, val trecho: Trecho?, val correspondencias: List<CorrespondenciaDownload>)

/** O pedido repete algo que já existe: mostra o quê e oferece o próximo passo. */
@Composable
internal fun FolhaDeRepetida(
    correspondencias: List<CorrespondenciaDownload>, audio: Boolean, imagem: (Midia) -> Any?, colecaoDe: (Midia) -> String?,
    aoFechar: () -> Unit,
    /** Nulo leva à biblioteca; uma mídia, à tarefa dela. */
    aoVer: (Midia?) -> Unit, aoBaixar: () -> Unit,
) {
    val naFila = correspondencias.firstOrNull { it.vinculo == VinculoDownload.NaFila }?.midia
    val disponivel = correspondencias.any { it.vinculo == VinculoDownload.Disponivel }
    val naBiblioteca = disponivel || correspondencias.any { it.vinculo == VinculoDownload.Inacessivel }
    // Só o que explica o título: com uma cópia que abre, as que se perderam não interessam aqui.
    val mostradas = when {
        naFila != null -> correspondencias.filter { it.vinculo == VinculoDownload.NaFila }
        disponivel -> correspondencias.filter { it.vinculo == VinculoDownload.Disponivel }
        naBiblioteca -> correspondencias.filter { it.vinculo == VinculoDownload.Inacessivel }
        else -> correspondencias
    }.sortedByDescending { it.midia.concluido }
    Folha(aoFechar) { sair ->
        TituloDaFolha(
            when {
                naFila != null -> "Já está na fila"
                disponivel -> if (audio) "Você já tem este áudio" else "Você já tem este vídeo"
                naBiblioteca -> "O arquivo não foi encontrado"
                else -> "Você já tentou baixar isto"
            },
            when {
                naFila != null -> "Este download já foi pedido. Acompanhe por aqui."
                disponivel -> "Se baixar de novo, a cópia atual continua guardada."
                naBiblioteca -> "Ele está registrado na biblioteca, mas foi movido ou perdeu o acesso."
                else -> "A tentativa anterior não terminou. Você pode baixar de novo."
            },
        )
        Bloco {
            mostradas.take(3).forEach { c ->
                val situacao = when (c.vinculo) {
                    VinculoDownload.Disponivel -> "Na biblioteca"
                    VinculoDownload.Inacessivel -> "Arquivo não encontrado"
                    VinculoDownload.NaFila, VinculoDownload.Anterior -> c.midia.estado.rotulo
                }
                MidiaDaFolha(c.midia, imagem, listOfNotNull(c.midia.formatoQualidade.ifBlank { null }, situacao, colecaoDe(c.midia)).joinToString(" · "))
            }
            if (mostradas.size > 3) Celula { Text("E mais ${mostradas.size - 3}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.height(18.dp))
        when {
            naFila != null -> BotaoPrincipal("Acompanhar", Simbolo.Baixar, { sair { aoVer(naFila) } })
            disponivel -> {
                BotaoPrincipal("Ver na biblioteca", Simbolo.Biblioteca, { sair { aoVer(null) } })
                BotaoSecundario("Baixar de novo") { sair(aoBaixar) }
            }
            else -> {
                BotaoPrincipal("Baixar de novo", Simbolo.Baixar, { sair(aoBaixar) })
                BotaoSecundario(if (naBiblioteca) "Ver na biblioteca" else "Ver tentativa") { sair { aoVer(if (naBiblioteca) null else correspondencias.firstOrNull()?.midia) } }
            }
        }
    }
}

@Composable
internal fun DetalhesMidia(item: Midia, imagem: Any?, local: String, indisponivel: String?) {
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CapaDaMidia(imagem, 0, item.audio, Modifier.width(104.dp).aspectRatio(16f / 9))
            Text(item.titulo, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        if (item.autor.isNotBlank()) Propriedade("Autor", item.autor)
        item.origemConhecida?.let { Propriedade("Origem", it.nome) } ?: run {
            if (item.origem.startsWith("https://")) Propriedade("Origem", "Link direto")
        }
        if (item.formato.isNotBlank()) Propriedade("Formato", item.formato.uppercase())
        if (item.qualidadeExibida.isNotBlank()) Propriedade(if (item.audio) "Bitrate" else "Qualidade", item.qualidadeExibida)
        if (item.duracao > 0) Propriedade("Duração", duracao(item.duracao))
        if (item.tamanho > 0) Propriedade("Tamanho", tamanho(item.tamanho))
        if (item.arquivo.isNotBlank()) Propriedade("Arquivo", item.arquivo)
        if (local.isNotBlank()) Propriedade("Pasta", local)
        val situacao = when {
            item.estado == Estado.Disponivel && indisponivel == null -> "Disponível"
            item.estado == Estado.Disponivel -> "Indisponível: $indisponivel"
            else -> item.estado.rotulo
        }
        Propriedade("Situação", situacao)
        if (item.erro.isNotBlank()) Text(item.erro, color = MaterialTheme.colorScheme.error)
    }
}

/** O que a ação de baixar vai produzir: "1080p, ≈ 41 MB" ou "MP3, trecho de 0:40". */
internal fun resumoDaEscolha(opcao: Opcao, trecho: Trecho?): String = semQuebra(listOfNotNull(
    if (opcao.audio || opcao.altura <= 0) opcao.formato.uppercase() else opcao.qualidade,
    trecho?.let { "trecho de ${relogio(it.duracao)}" } ?: opcao.tamanho.takeIf { it > 0 }?.let { "≈ ${tamanho(it)}" },
).joinToString(", "))
