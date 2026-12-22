package com.mediaflow.android.biblioteca

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.stateDescription
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.ItemMenu
import com.mediaflow.android.ui.MenuAcoes
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.alfaAnimado
import com.mediaflow.android.ui.CelularEstreito
import com.mediaflow.android.ui.doca
import com.mediaflow.android.ui.tamanhoDaJanela

internal fun rotuloExclusao(itens: List<Midia>): String = when {
    itens.all { it.vinculoRecuperado } -> "Remover vínculos da biblioteca"
    itens.any { it.vinculoRecuperado } -> "Excluir arquivos e remover vínculos"
    else -> "Excluir arquivos"
}

@Composable
internal fun SelecionarSecao(tipo: String, itens: List<Midia>, selecionados: Set<String>, aoAlternar: () -> Unit) {
    val quantidade = itens.count { it.id in selecionados }
    val estado = when (quantidade) {
        0 -> ToggleableState.Off
        itens.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    Row(
        Modifier.heightIn(min = AlvoMinimo).clip(FormaCapsula)
            .triStateToggleable(state = estado, role = Role.Checkbox, onClick = aoAlternar)
            .semantics {
            contentDescription = if (estado == ToggleableState.On) "Desmarcar todos os $tipo desta seção" else "Selecionar todos os $tipo desta seção"
            stateDescription = "$quantidade de ${itens.size} selecionados"
            }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TriStateCheckbox(estado, onClick = null)
        Text("Todos", style = MaterialTheme.typography.labelLarge)
    }
}

/** Barra flutuante da seleção: quantos, marcar todos, compartilhar, excluir e tocar os áudios marcados. */
@Composable
internal fun BarraSelecao(
    marcados: Int, todosSelecionados: Boolean, audios: Int, compartilhaveis: Int, filaAtiva: Boolean,
    aoTocarASeguir: () -> Unit, aoAdicionarAFila: () -> Unit,
    aoFechar: () -> Unit, aoAlternarTodos: (() -> Unit)?, aoTocar: () -> Unit, aoCompartilhar: () -> Unit, aoExcluir: () -> Unit,
    aoAgrupar: () -> Unit, aoEditar: () -> Unit, aoRetirar: (() -> Unit)?, todasFavoritas: Boolean, aoFavoritar: () -> Unit,
    rotuloExcluir: String,
    modifier: Modifier = Modifier,
) {
    val cores = MaterialTheme.colorScheme
    val estreito = tamanhoDaJanela().width < CelularEstreito
    Surface(
        modifier.widthIn(max = 560.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = cores.doca, contentColor = cores.onSurface, shadowElevation = 10.dp, border = BorderStroke(1.dp, cores.outlineVariant),
    ) {
        Row(Modifier.padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = aoFechar) { Icon(Simbolo.Fechar, "Encerrar seleção") }
            AnimatedContent(
                marcados, Modifier.weight(1f), label = "contagem-selecao",
                transitionSpec = {
                    val sobe = targetState > initialState
                    (slideInVertically(tween(Movimento.Curta)) { if (sobe) it else -it } + fadeIn(tween(Movimento.Curta)))
                        .togetherWith(slideOutVertically(tween(Movimento.Curta)) { if (sobe) -it else it } + fadeOut(tween(Movimento.Curta)))
                },
            ) { n ->
                Text(
                    (if (n == 1) "1 selecionado" else "$n selecionados").let { inteiro -> if (estreito) "$n" else inteiro },
                    Modifier.semantics { contentDescription = if (n == 1) "1 selecionado" else "$n selecionados" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                )
            }
            IconButton(onClick = aoCompartilhar, enabled = compartilhaveis > 0) {
                Icon(Simbolo.Compartilhar, "Compartilhar selecionados", Modifier.alpha(alfaAnimado(compartilhaveis > 0, .38f)))
            }
            IconButton(onClick = aoExcluir) { Icon(Simbolo.Excluir, rotuloExcluir) }
            // Menos usados no menu: marcar todos e, com uma fila tocando, as ações de fila.
            CompositionLocalProvider(LocalContentColor provides cores.onSurface) {
                MenuAcoes("Mais ações da seleção", listOfNotNull(
                    aoAlternarTodos?.let { ItemMenu(if (todosSelecionados) "Desmarcar tudo" else "Selecionar tudo", Simbolo.Selecionar, acao = it) },
                    ItemMenu(if (todasFavoritas) "Tirar das favoritas" else "Marcar como favoritas", if (todasFavoritas) Simbolo.CoracaoCheio else Simbolo.Coracao, acao = aoFavoritar),
                    ItemMenu(if (marcados == 1) "Editar nome e artista" else "Mudar o artista", Simbolo.Renomear, acao = aoEditar),
                    ItemMenu("Adicionar à coleção", Simbolo.Agrupar, acao = aoAgrupar),
                    aoRetirar?.let { ItemMenu("Tirar da coleção", Simbolo.Separar, acao = it) },
                    ItemMenu("Tocar a seguir", Simbolo.TocarASeguir, acao = aoTocarASeguir).takeIf { filaAtiva && audios > 0 },
                    ItemMenu("Adicionar à fila de reprodução", Simbolo.AdicionarFila, acao = aoAdicionarAFila).takeIf { filaAtiva && audios > 0 },
                ), corIcone = cores.onSurface)
            }
            Spacer(Modifier.width(4.dp))
            FilledIconButton(
                onClick = aoTocar, enabled = audios > 0,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = cores.primary, contentColor = cores.onPrimary,
                    disabledContainerColor = cores.onSurface.copy(alpha = .12f), disabledContentColor = cores.onSurface.copy(alpha = .38f),
                ),
            ) { Icon(Simbolo.Reproduzir, if (audios == 1) "Tocar o áudio selecionado" else "Tocar os $audios áudios selecionados") }
        }
    }
}
