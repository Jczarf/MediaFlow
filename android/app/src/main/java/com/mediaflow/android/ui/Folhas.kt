package com.mediaflow.android.ui

import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Midia

/**
 * Folha que sobe de baixo, para decidir sem sair da tela. [conteudo] recebe
 * como sair: ela desce e só então a ação acontece, uma única vez. [aoFechar]
 * só tira a folha da tela; quando desistir também desfaz algo, isso vai em
 * [aoDesistir].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Folha(
    aoFechar: () -> Unit, aoDesistir: () -> Unit = aoFechar,
    /** Falso quando a folha tem a própria lista, que já rola. */
    rola: Boolean = true, conteudo: @Composable ColumnScope.(sair: (acao: () -> Unit) -> Unit) -> Unit,
) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val escopo = rememberCoroutineScope()
    var escolhida by remember { mutableStateOf(false) }
    val fechar by rememberUpdatedState(aoFechar)
    ModalBottomSheet(
        onDismissRequest = aoDesistir, sheetState = estado, shape = FormaPainel, containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
    ) {
        Column((if (rola) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(start = Margem, end = Margem, bottom = 12.dp)) {
            conteudo { acao ->
                if (!escolhida) {
                    escolhida = true
                    escopo.launch { estado.hide() }.invokeOnCompletion { fechar(); acao() }
                }
            }
        }
    }
}

/** O que a folha pergunta ou diz, e o que isso significa. */
@Composable
internal fun TituloDaFolha(titulo: String, texto: String? = null) {
    Text(titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    if (texto != null) Text(texto, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
}

/** Campo de texto de uma folha. Com [focar], o teclado já chega aberto; "Concluir" nele vale como a ação principal. */
@Composable
internal fun CampoDaFolha(
    valor: String, aoMudar: (String) -> Unit, rotulo: String, modifier: Modifier = Modifier, icone: ImageVector? = null, focar: Boolean = false, aoConcluir: () -> Unit = {},
    /** Com mais de um campo na folha, o nome de cada um fica à vista também depois de preenchido. */
    rotulado: Boolean = false,
    /** Mais de uma: texto longo, que rola dentro do campo. */
    linhas: Int = 1,
) {
    val cores = MaterialTheme.colorScheme
    val foco = remember { FocusRequester() }
    if (focar) LaunchedEffect(Unit) { foco.requestFocus() }
    TextField(
        valor, aoMudar, modifier.fillMaxWidth().focusRequester(foco), singleLine = linhas == 1, minLines = linhas, maxLines = linhas, shape = FormaBotao, textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = if (rotulado) null else ({ Text(rotulo, style = MaterialTheme.typography.bodyLarge) }), label = if (rotulado) ({ Text(rotulo) }) else null, leadingIcon = icone?.let { { Icon(it, null) } },
        trailingIcon = if (valor.isNotEmpty() && linhas == 1) ({ AcaoFechar("Limpar") { aoMudar("") } }) else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (linhas == 1) ImeAction.Done else ImeAction.Default), keyboardActions = KeyboardActions(onDone = { aoConcluir() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cores.surfaceVariant, unfocusedContainerColor = cores.surfaceVariant,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = cores.onSurface,
        ),
    )
}

/** A mídia de que a folha trata: capa, nome e uma linha de detalhe. */
@Composable
internal fun MidiaDaFolha(midia: Midia, imagem: (Midia) -> Any?, detalhe: String) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CapaDaMidia(imagemDaLinha(midia, imagem), midia.duracao, midia.audio, Modifier.width(104.dp).aspectRatio(16f / 9))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
            Text(midia.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detalhe.isNotEmpty()) Text(semQuebra(detalhe), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A saída que não é a principal, na largura toda e sem peso. */
@Composable
internal fun BotaoSecundario(rotulo: String, aoClicar: () -> Unit) = TextButton(
    aoClicar, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 52.dp), shape = FormaBotao,
) { Text(rotulo, style = MaterialTheme.typography.labelLarge) }

/** Algo que a pessoa precisa saber antes de seguir, sem nada a escolher. */
@Composable
internal fun FolhaDeAviso(texto: String, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    Text(
        texto, Modifier.padding(top = 4.dp, bottom = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
    )
    BotaoPrincipal("Entendi", Simbolo.Visto, { sair {} })
}

/** Escolha de sim ou não dentro de uma folha; a linha inteira é o alvo. */
@Composable
internal fun MarcarNaFolha(rotulo: String, marcado: Boolean, aoMudar: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
        .toggleable(marcado, role = Role.Checkbox, onValueChange = aoMudar).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Checkbox(checked = marcado, onCheckedChange = null)
    Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
}

/** Pergunta com uma ação e uma saída. [corpo] mostra sobre o que ela é. */
@Composable
internal fun FolhaDeConfirmacao(
    titulo: String, texto: String, acao: String, icone: ImageVector, aoFechar: () -> Unit, voltar: String = "Voltar",
    corpo: (@Composable ColumnScope.() -> Unit)? = null, aoAgir: () -> Unit,
) = Folha(aoFechar) { sair ->
    TituloDaFolha(titulo, texto)
    if (corpo != null) {
        Bloco(conteudo = corpo)
        Spacer(Modifier.height(18.dp))
    }
    BotaoPrincipal(acao, icone, { sair(aoAgir) })
    BotaoSecundario(voltar) { sair {} }
}

/** Ações de um item numa folha: em cima, o que ele é ([cabecalho]); o que apaga fica num bloco à parte. */
@Composable
internal fun FolhaDeAcoes(opcoes: List<ItemMenu>, aoFechar: () -> Unit, cabecalho: @Composable RowScope.() -> Unit) = Folha(aoFechar) { sair ->
    val cores = MaterialTheme.colorScheme
    // Num celular mais baixo as linhas encolhem um pouco: sem isso o bloco do que apaga ficaria todo abaixo da dobra, sem nenhum sinal dele.
    val altura = if (tamanhoDaJanela().height < 830.dp) AlvoMinimo else 52.dp
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), content = cabecalho)
    opcoes.partition { !it.destrutivo }.toList().filter { it.isNotEmpty() }.forEach { grupo ->
        Spacer(Modifier.height(10.dp))
        Bloco {
            grupo.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().background(cores.surfaceVariant).clickable(role = Role.Button) { sair(item.acao) }
                        .heightIn(min = altura).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (item.icone != null) Icon(item.icone, null, Modifier.size(22.dp), tint = if (item.destrutivo) cores.error else cores.primary)
                    Text(item.rotulo, style = MaterialTheme.typography.titleSmall, color = if (item.destrutivo) cores.error else cores.onSurface)
                }
            }
        }
    }
}
