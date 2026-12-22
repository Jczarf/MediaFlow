package com.mediaflow.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.FimDaBusca
import com.mediaflow.android.biblioteca.podeTerAutor

/** O que mudou para quem vem da 1.3.0: primeiro o que saiu do lugar, depois o que chegou. */
@Composable
internal fun FolhaDeNovidades(biblioteca: Biblioteca, aoConfirmar: (String) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    TituloDaFolha("O que mudou", "Sua biblioteca, a fila e as configurações continuam como estavam.")
    Bloco {
        LinhaDeBloco("Uma aba só para baixar", "O link, o resultado e a fila na mesma tela.", Simbolo.Baixar)
        LinhaDeBloco("Vídeos no próprio app", "Com legendas, janela flutuante e volta ao ponto em que parou.", Simbolo.Filme)
        LinhaDeBloco("Mais para as músicas", "Letra, timer para dormir e volume igual entre as faixas.", Simbolo.Nota)
        LinhaDeBloco("Até três downloads juntos", "Se a conexão cair, a fila tenta de novo sozinha.", Simbolo.Atualizar)
        LinhaDeBloco("No carro e por voz", "Suas listas no Android Auto e no Assistente.", Simbolo.Carro)
        LinhaDosAutores(biblioteca, aoConfirmar)
    }
    Spacer(Modifier.height(18.dp))
    BotaoPrincipal("Entendi", Simbolo.Visto, { sair {} })
}

/** Só existe enquanto houver mídia de versões antigas sem o nome de quem a publicou. */
@Composable
internal fun LinhaDosAutores(biblioteca: Biblioteca, aoConfirmar: (String) -> Unit) {
    val midias by biblioteca.midias.collectAsStateWithLifecycle()
    val busca by biblioteca.buscaDeAutores.collectAsStateWithLifecycle()
    val semResposta by biblioteca.semAutorConhecido.collectAsStateWithLifecycle()
    val faltam = remember(midias, semResposta) { midias.count { podeTerAutor(it) && it.id !in semResposta } }
    // O aviso comum fica por baixo da folha: o resultado aparece na própria linha.
    var fim by remember { mutableStateOf<FimDaBusca?>(null) }
    val andamento = busca
    val ultima = fim
    if (andamento != null) LinhaDeBloco("Completando os artistas", "${andamento.feitas} de ${andamento.total}. Toque para parar.", Simbolo.Atualizar, aoClicar = biblioteca::pararAutores)
    else if (faltam > 0) LinhaDeBloco(
        "Completar os artistas",
        ultima?.let(::resumoDaBusca) ?: ((if (faltam == 1) "1 mídia antiga está sem artista." else "$faltam mídias antigas estão sem artista.") + " Toque para buscar no YouTube."),
        Simbolo.Pessoa,
    ) { biblioteca.completarAutores { fim = it; aoConfirmar(resumoDaBusca(it)) } }
    else if (ultima != null) LinhaDeBloco("Artistas completados", resumoDaBusca(ultima), Simbolo.Visto)
}

internal fun resumoDaBusca(fim: FimDaBusca): String = listOfNotNull(
    when {
        fim.completadas == 1 -> "1 mídia ganhou o nome do artista."
        fim.completadas > 1 -> "${fim.completadas} mídias ganharam o nome do artista."
        fim.motivo == null -> "Nenhum nome novo foi encontrado."
        else -> null
    }, fim.motivo,
).joinToString(" ")
