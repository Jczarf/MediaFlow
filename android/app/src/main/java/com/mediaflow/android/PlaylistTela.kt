package com.mediaflow.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val Limites = listOf(1080, 720, 480, 360)

/** Posição da primeira ocorrência de cada vídeo repetido na playlist. */
internal fun repetidos(itens: List<ItemPlaylist>): Map<Int, Int> {
    val primeira = mutableMapOf<String, Int>()
    return buildMap {
        for (item in itens) {
            val anterior = primeira.putIfAbsent(item.id, item.posicao)
            if (anterior != null) put(item.posicao, anterior)
        }
    }
}

internal fun descreverPolitica(politica: String) =
    if (politica == "mp3") "MP3, 320 kbps" else "MP4, melhor qualidade até ${politica.removePrefix("ate-")}p"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistTela(
    playlist: ConsultaPlaylist,
    existentes: (List<ItemPlaylist>, String) -> Set<String>,
    aoAdicionar: (List<ItemPlaylist>, String, Boolean) -> Unit,
    aoFechar: () -> Unit,
    motorPronto: Boolean,
) {
    val cores = MaterialTheme.colorScheme
    val repeticoes = remember(playlist) { repetidos(playlist.itens) }
    val principais = remember(playlist) { playlist.itens.filter { it.disponivel && it.posicao !in repeticoes } }
    var selecionados by rememberSaveable(playlist.url) { mutableStateOf(principais.map { it.posicao }) }
    var audio by rememberSaveable(playlist.url) { mutableStateOf(false) }
    var limite by rememberSaveable(playlist.url) { mutableIntStateOf(1080) }
    var confirmar by remember { mutableStateOf(false) }
    val politica = if (audio) "mp3" else "ate-$limite"
    val indisponiveis = playlist.itens.count { !it.disponivel }
    val escolhidos = playlist.itens.filter { it.posicao in selecionados }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = Margem, end = Margem, top = 12.dp, bottom = 12.dp),
        ) {
            item("cabecalho") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconeOrigem(Origem.YouTube, tamanho = 18.dp)
                        Text("Playlist do YouTube", style = MaterialTheme.typography.labelLarge, color = cores.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = aoFechar) { Text("Fechar") }
                    }
                    Text(playlist.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    val resumo = listOfNotNull(
                        playlist.autor.ifBlank { null },
                        playlist.total.takeIf { it >= 0 }?.let { "$it ${if (it == 1) "vídeo" else "vídeos"}" },
                        if (playlist.parcial) "${playlist.itens.size} carregados" else null,
                        indisponiveis.takeIf { it > 0 }?.let { "$it ${if (it == 1) "indisponível" else "indisponíveis"}" },
                    )
                    Text(resumo.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                    if (playlist.parcial) {
                        Text(
                            "A consulta não trouxe todos os itens da playlist.",
                            style = MaterialTheme.typography.bodySmall, color = cores.error,
                        )
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 6.dp).selectableGroup()) {
                        listOf("Vídeo (MP4)" to false, "Áudio (MP3)" to true).forEachIndexed { i, (rotulo, valor) ->
                            SegmentedButton(
                                selected = audio == valor, onClick = { audio = valor },
                                shape = SegmentedButtonDefaults.itemShape(i, 2, FormaCampo),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text(rotulo) }
                        }
                    }
                    if (!audio) {
                        Text("Qualidade máxima", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Limites.forEach { valor ->
                                FilterChip(
                                    selected = limite == valor, onClick = { limite = valor },
                                    label = { Text("${valor}p") }, modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                        Text(
                            "Cada vídeo sai na maior qualidade compatível até o limite; um vídeo sem essa qualidade não é ampliado.",
                            style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                        )
                    }
                    val todos = when {
                        selecionados.isEmpty() -> ToggleableState.Off
                        principais.all { it.posicao in selecionados } -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                            value = todos == ToggleableState.On, role = Role.Checkbox,
                            onValueChange = { marcar -> selecionados = if (marcar) principais.map { it.posicao } else emptyList() },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TriStateCheckbox(state = todos, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Selecionar disponíveis (sem repetições)", style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = cores.outlineVariant)
                }
            }
            items(playlist.itens, key = { it.posicao }) { item ->
                val marcado = item.posicao in selecionados
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
                        value = marcado, enabled = item.disponivel, role = Role.Checkbox,
                        onValueChange = { selecionados = if (it) selecionados + item.posicao else selecionados - item.posicao },
                    ).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = marcado, onCheckedChange = null, enabled = item.disponivel)
                    Text(
                        "${item.posicao}", Modifier.widthIn(min = 24.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (item.disponivel) cores.onSurface else cores.onSurfaceVariant,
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
            Column(Modifier.fillMaxWidth().padding(horizontal = Margem, vertical = 8.dp)) {
                HorizontalDivider(color = cores.outlineVariant)
                Spacer(Modifier.height(8.dp))
                val n = escolhidos.size
                BotaoPrincipal(
                    if (n == 1) "Adicionar 1 vídeo à fila" else "Adicionar $n vídeos à fila", Simbolo.Baixar,
                    { confirmar = true }, habilitado = n > 0 && motorPronto,
                )
            }
        }
    }

    if (confirmar) {
        val jaBaixados = remember(escolhidos, politica) {
            val ids = existentes(escolhidos, politica)
            escolhidos.count { it.id in ids }
        }
        var baixarDeNovo by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("Adicionar playlist à fila?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(playlist.titulo, style = MaterialTheme.typography.titleSmall)
                    Text("Vídeos na playlist: ${playlist.total.takeIf { it >= 0 } ?: "não informado"}")
                    Text("Selecionados: ${escolhidos.size}")
                    Text("Indisponíveis: $indisponiveis")
                    Text("Formato: ${descreverPolitica(politica)}")
                    Text(
                        "Tamanho: não estimado; os formatos de cada vídeo só são consultados no download.",
                        style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                    )
                    if (jaBaixados > 0) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                value = baixarDeNovo, role = Role.Checkbox, onValueChange = { baixarDeNovo = it },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = baixarDeNovo, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text("$jaBaixados já ${if (jaBaixados == 1) "está" else "estão"} na biblioteca neste formato. Baixar de novo.")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = false
                    aoAdicionar(escolhidos, politica, !baixarDeNovo)
                }) { Text("Adicionar à fila") }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Voltar") } },
        )
    }
}
