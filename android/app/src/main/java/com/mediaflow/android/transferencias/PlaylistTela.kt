package com.mediaflow.android.transferencias

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.android.biblioteca.ResumoDuplicadosPlaylist
import com.mediaflow.android.motor.ConsultaPlaylist
import com.mediaflow.android.motor.ItemPlaylist
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.duracao

private val Limites = listOf(2160, 1440, 1080, 720, 480, 360)

/** Primeira ocorrência disponível de cada vídeo; uma ocorrência indisponível não bloqueia outra válida. */
internal fun repetidos(itens: List<ItemPlaylist>): Map<Int, Int> {
    val primeira = mutableMapOf<String, Int>()
    return buildMap {
        for (item in itens.filter { it.disponivel }.sortedBy { it.posicao }) {
            val anterior = primeira.putIfAbsent(item.id, item.posicao)
            if (anterior != null) put(item.posicao, anterior)
        }
    }
}

internal fun descreverPolitica(politica: String) =
    when (politica) {
        "mp3" -> "MP3, 320 kbps"
        "m4a" -> "M4A, áudio AAC original"
        else -> "MP4, melhor qualidade até ${politica.removePrefix("ate-")}p"
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlaylistTela(
    playlist: ConsultaPlaylist,
    existentes: (List<ItemPlaylist>, String) -> ResumoDuplicadosPlaylist,
    aoAdicionar: (List<ItemPlaylist>, String, Set<String>) -> Unit,
    aoFechar: () -> Unit,
    motorPronto: Boolean,
    /** Limite sugerido ao abrir; depois vale a escolha da pessoa. */
    limiteInicial: Int = 1080,
) {
    val cores = MaterialTheme.colorScheme
    val repeticoes = remember(playlist) { repetidos(playlist.itens) }
    val principais = remember(playlist) { playlist.itens.filter { it.disponivel && it.posicao !in repeticoes } }
    var selecionados by rememberSaveable(playlist.url) { mutableStateOf(principais.map { it.posicao }) }
    var audio by rememberSaveable(playlist.url) { mutableStateOf(false) }
    var limite by rememberSaveable(playlist.url) { mutableIntStateOf(limiteInicial) }
    var confirmar by remember { mutableStateOf(false) }
    var formatoAudio by rememberSaveable(playlist.url) { mutableStateOf("mp3") }
    val politica = if (audio) formatoAudio else "ate-$limite"
    val indisponiveis = playlist.itens.count { !it.disponivel }
    val escolhidos = principais.filter { it.posicao in selecionados }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = Margem, end = Margem, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item("cabecalho") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconeOrigem(Origem.YouTube, tamanho = 18.dp)
                            Text("Playlist do YouTube", style = MaterialTheme.typography.labelLarge, color = cores.onSurfaceVariant)
                        }
                        TextButton(onClick = aoFechar) { Text("Fechar") }
                    }
                    Text(playlist.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    val resumo = listOfNotNull(
                        playlist.autor.ifBlank { null },
                        playlist.total.takeIf { it >= 0 }?.let { "$it ${if (it == 1) "vídeo" else "vídeos"}" },
                        if (playlist.parcial) "${playlist.itens.size} carregados" else null,
                        indisponiveis.takeIf { it > 0 }?.let { "$it ${if (it == 1) "indisponível" else "indisponíveis"}" },
                    )
                    if (resumo.isNotEmpty()) {
                        Text(resumo.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                    }
                    if (playlist.parcial) {
                        Text(
                            "A consulta não trouxe todos os itens da playlist.",
                            style = MaterialTheme.typography.bodySmall, color = cores.error,
                        )
                    }
                    Text(
                        "Formato", Modifier.padding(top = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().selectableGroup()) {
                        listOf("Vídeo (MP4)" to false, "Áudio" to true).forEachIndexed { i, (rotulo, valor) ->
                            SegmentedButton(
                                selected = audio == valor, onClick = { audio = valor },
                                shape = SegmentedButtonDefaults.itemShape(i, 2, FormaCampo),
                                modifier = Modifier.heightIn(min = AlvoMinimo),
                                icon = { Icon(if (valor) Simbolo.Nota else Simbolo.Filme, null, Modifier.size(18.dp)) },
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = cores.primaryContainer,
                                    activeContentColor = cores.onPrimaryContainer,
                                    activeBorderColor = cores.primary,
                                    inactiveContainerColor = cores.surface,
                                    inactiveContentColor = cores.onSurface,
                                    inactiveBorderColor = cores.outlineVariant,
                                ),
                            ) { Text(rotulo, style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                    Text(
                        if (audio) "Formato do áudio" else "Qualidade máxima do vídeo",
                        Modifier.padding(top = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (audio) {
                        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("mp3" to "MP3 · 320 kbps", "m4a" to "M4A · AAC original").forEach { (id, nome) ->
                                FilterChip(
                                    selected = formatoAudio == id,
                                    onClick = { formatoAudio = id },
                                    label = { Text(nome) },
                                    modifier = Modifier.heightIn(min = AlvoMinimo),
                                )
                            }
                        }
                        if (formatoAudio == "m4a") {
                            Text(
                                "Só serão baixados os itens que oferecem uma faixa AAC em M4A.",
                                style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                            )
                        }
                    } else {
                        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Limites.forEach { valor ->
                                FilterChip(
                                    selected = limite == valor,
                                    onClick = { limite = valor },
                                    label = { Text("Até ${valor}p") },
                                    modifier = Modifier.heightIn(min = AlvoMinimo),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = cores.surface,
                                        selectedContainerColor = cores.primaryContainer,
                                        selectedLabelColor = cores.onPrimaryContainer,
                                    ),
                                )
                            }
                        }
                        Text(
                            "Cada vídeo sai na maior qualidade compatível até o limite; um vídeo sem essa qualidade não é ampliado. " +
                                "Alguns podem não ser reproduzidos em outros aplicativos.",
                            style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider(Modifier.padding(top = 6.dp), color = cores.outlineVariant)
                    val todos = when {
                        selecionados.isEmpty() -> ToggleableState.Off
                        principais.all { it.posicao in selecionados } -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).triStateToggleable(
                            state = todos, role = Role.Checkbox,
                            onClick = {
                                selecionados = if (todos == ToggleableState.On) emptyList() else principais.map { it.posicao }
                            },
                        ).padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TriStateCheckbox(state = todos, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Selecionar disponíveis (sem repetições)", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(playlist.itens, key = { it.posicao }) { item ->
                val selecionavel = item.disponivel && item.posicao !in repeticoes
                val marcado = selecionavel && item.posicao in selecionados
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(FormaCampo)
                        .background(if (marcado) cores.primaryContainer else cores.surface)
                        .toggleable(
                        value = marcado, enabled = selecionavel, role = Role.Checkbox,
                        onValueChange = { selecionados = if (it) selecionados + item.posicao else selecionados - item.posicao },
                    ).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = marcado, onCheckedChange = null, enabled = selecionavel)
                    Text(
                        "${item.posicao}", Modifier.widthIn(min = 24.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            item.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            color = when {
                                marcado -> cores.onPrimaryContainer
                                selecionavel -> cores.onSurface
                                else -> cores.onSurfaceVariant
                            },
                        )
                        val detalhe = when {
                            !item.disponivel -> "Indisponível"
                            item.posicao in repeticoes -> "Repetido (posição ${repeticoes.getValue(item.posicao)})"
                            item.duracao > 0 -> duracao(item.duracao)
                            else -> null
                        }
                        detalhe?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant) }
                    }
                }
            }
        }
        Surface(color = cores.background) {
            HorizontalDivider(color = cores.outlineVariant)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Margem, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val n = escolhidos.size
                val selecao = if (n == 1) "1 item selecionado" else "$n itens selecionados"
                Text(selecao, style = MaterialTheme.typography.labelLarge, color = cores.onSurfaceVariant)
                BotaoPrincipal(
                    "Adicionar ${if (audio) "como ${formatoAudio.uppercase()}" else "como MP4"} à fila", Simbolo.Baixar,
                    { confirmar = true }, habilitado = n > 0 && motorPronto,
                )
            }
        }
    }

    if (confirmar) {
        val resumo = remember(escolhidos, politica) { existentes(escolhidos, politica) }
        val jaRegistrados = resumo.registrados.size
        var baixarDeNovo by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("Adicionar playlist à fila?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(playlist.titulo, style = MaterialTheme.typography.titleSmall)
                    Text("Vídeos na playlist: ${playlist.total.takeIf { it >= 0 } ?: "não informado"}")
                    Text("Itens selecionados: ${escolhidos.size}")
                    Text("Indisponíveis: $indisponiveis")
                    Text("Formato: ${descreverPolitica(politica)}")
                    Text(
                        "Tamanho: não estimado; os formatos de cada vídeo só são consultados no download.",
                        style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                    )
                    if (resumo.naFila.isNotEmpty()) Text("${resumo.naFila.size} com pedidos iguais ou potencialmente compatíveis na fila; não serão adicionados novamente.")
                    if (resumo.disponiveis.isNotEmpty()) Text("${resumo.disponiveis.size} já disponíveis na biblioteca.")
                    if (resumo.inacessiveis.isNotEmpty()) Text("${resumo.inacessiveis.size} com arquivo indisponível.")
                    if (resumo.anteriores.isNotEmpty()) Text("${resumo.anteriores.size} com tentativa anterior no histórico.")
                    if (jaRegistrados > 0) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                value = baixarDeNovo, role = Role.Checkbox, onValueChange = { baixarDeNovo = it },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = baixarDeNovo, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Baixar novamente os itens com registro anterior ($jaRegistrados).")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = false
                    aoAdicionar(escolhidos, politica, if (baixarDeNovo) resumo.registrosConfirmaveis else emptySet())
                }) { Text("Adicionar à fila") }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Voltar") } },
        )
    }
}
