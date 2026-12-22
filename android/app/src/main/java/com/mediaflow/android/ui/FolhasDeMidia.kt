package com.mediaflow.android.ui

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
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

/** O que se quer saber de relance fica em cima, lado a lado; onde o arquivo está, embaixo. */
@Composable
internal fun DetalhesMidia(item: Midia, imagem: Any?, local: String, indisponivel: String?) {
    val cores = MaterialTheme.colorScheme
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CapaDaMidia(imagem, 0, item.audio, Modifier.width(112.dp).aspectRatio(16f / 9))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                Text(item.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = cores.onSurface)
                if (item.autor.isNotBlank()) Text(item.autor, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
            }
        }
        val medidas = listOfNotNull(
            item.formato.takeIf { it.isNotBlank() }?.let { "Formato" to it.uppercase() },
            item.qualidadeExibida.takeIf { it.isNotBlank() }?.let { (if (item.audio) "Bitrate" else "Qualidade") to it },
            item.duracao.takeIf { it > 0 }?.let { "Duração" to duracao(it) },
            item.tamanho.takeIf { it > 0 }?.let { "Tamanho" to tamanho(it) },
        )
        if (medidas.isNotEmpty()) Bloco {
            Row(Modifier.fillMaxWidth().background(cores.surfaceVariant).padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                medidas.forEach { (nome, valor) ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                        Text(nome, style = MaterialTheme.typography.labelMedium, color = cores.onSurfaceVariant)
                        Text(valor, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        Bloco {
            val origem = item.origemConhecida?.nome ?: "Link direto".takeIf { item.origem.startsWith("https://") }
            if (origem != null) LinhaDeBloco("Origem", origem, Simbolo.Link)
            if (item.arquivo.isNotBlank()) LinhaDeBloco("Arquivo", item.arquivo, if (item.audio) Simbolo.Nota else Simbolo.Filme)
            if (local.isNotBlank()) LinhaDeBloco("Pasta", local, Simbolo.Pasta)
            val falta = item.estado != Estado.Disponivel || indisponivel != null
            LinhaDeBloco(
                if (item.estado != Estado.Disponivel) item.estado.rotulo else if (falta) "Indisponível" else "Disponível",
                item.erro.ifBlank { indisponivel ?: "O arquivo está no lugar e abre normalmente.".takeIf { !falta } }, if (falta) Simbolo.Aviso else Simbolo.Visto,
            )
        }
    }
}

/** O que a ação de baixar vai produzir: "1080p, ≈ 41 MB" ou "MP3, trecho de 0:40". */
internal fun resumoDaEscolha(opcao: Opcao, trecho: Trecho?): String = semQuebra(listOfNotNull(
    if (opcao.audio || opcao.altura <= 0) opcao.formato.uppercase() else opcao.qualidade,
    trecho?.let { "trecho de ${relogio(it.duracao)}" } ?: opcao.tamanho.takeIf { it > 0 }?.let { "≈ ${tamanho(it)}" },
).joinToString(", "))
