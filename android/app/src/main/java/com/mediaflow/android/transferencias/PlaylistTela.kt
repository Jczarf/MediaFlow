package com.mediaflow.android.transferencias

import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.formaSegmento
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.itemsIndexed
import com.mediaflow.android.ui.TituloDaFolha
import com.mediaflow.android.ui.MarcarNaFolha
import com.mediaflow.android.ui.Folha
import com.mediaflow.android.ui.BotaoSecundario
import com.mediaflow.android.ui.sangrar
import com.mediaflow.android.ui.rememberTopo
import com.mediaflow.android.ui.parteDoTopo
import com.mediaflow.android.ui.faixaDoRelogio
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.Tela
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.LocalSangria
import com.mediaflow.android.ui.LocalLargura
import com.mediaflow.android.ui.IconesDoRelogio
import com.mediaflow.android.ui.AtenderVoltaAoTopo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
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
import com.mediaflow.android.ui.Bloco
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.Celula
import com.mediaflow.android.ui.OpcaoDoSeletor
import com.mediaflow.android.ui.Seletor
import com.mediaflow.android.ui.CapaDaMidia
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.abaEscolhida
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
    /** A primeira linha da página e os avisos gerais: rolam com ela. */
    topo: @Composable () -> Unit = {},
    /** Esta é a página à vista: a cor do relógio segue o topo dela. */
    ativa: Boolean = true,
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
    // Uma playlist chega a mil itens: a busca de cada marcado não pode percorrer a lista inteira.
    val marcados = remember(selecionados) { selecionados.toHashSet() }
    val escolhidos = remember(principais, marcados) { principais.filter { it.posicao in marcados } }

    val lista = rememberLazyListState()
    AtenderVoltaAoTopo(lista, Tela.Consultar)
    val topoDaPagina = rememberTopo(lista)
    if (ativa) IconesDoRelogio(topoDaPagina, lista)
    BoxWithConstraints(Modifier.fillMaxSize().faixaDoRelogio(topoDaPagina)) {
    // Em tela larga a lista fica na coluna central; o painel continua de borda a borda.
    val lateral = ((maxWidth - LocalLargura.current) / 2).coerceAtLeast(0.dp)
    CompositionLocalProvider(LocalSangria provides lateral) { Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f), state = lista,
            contentPadding = PaddingValues(start = lateral, end = lateral, bottom = 12.dp),
        ) {
            item("cabecalho", contentType = "cabecalho") {
                TemaDaCapa(VermelhoMarca) { Column(Modifier.fillMaxWidth().parteDoTopo(topoDaPagina).sangrar { drawRect(VermelhoMarca) }.padding(horizontal = LocalSangria.current)) {
                val cores = MaterialTheme.colorScheme
                topo()
                Column(Modifier.padding(start = Margem, end = Margem, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconeOrigem(Origem.YouTube, tamanho = 18.dp, cor = cores.onSurfaceVariant)
                            Text("Playlist do YouTube", style = MaterialTheme.typography.labelLarge, color = cores.onSurfaceVariant)
                        }
                        TextButton(onClick = aoFechar) { Text("Fechar") }
                    }
                    Text(playlist.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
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
                }
                } }
                Column(Modifier.padding(start = Margem, end = Margem, top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Bloco {
                    Celula {
                    Text("Formato", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    Seletor(listOf(OpcaoDoSeletor("Vídeo (MP4)", Simbolo.Filme), OpcaoDoSeletor("Áudio", Simbolo.Nota)), if (audio) 1 else 0) { audio = it == 1 }
                    }
                    Celula {
                    Text(
                        if (audio) "Formato do áudio" else "Qualidade máxima do vídeo", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (audio) {
                        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("mp3" to "MP3 · 320 kbps", "m4a" to "M4A · AAC original").forEach { (id, nome) ->
                                FilterChip(
                                    selected = formatoAudio == id,
                                    onClick = { formatoAudio = id },
                                    label = { Text(nome) },
                                    modifier = Modifier.heightIn(min = AlvoMinimo),
                                    border = null, shape = FormaCampo,
                                    colors = FilterChipDefaults.filterChipColors(containerColor = cores.surface, selectedContainerColor = cores.abaEscolhida, selectedLabelColor = cores.primary),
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
                        // Uma linha só: desliza de borda a borda, da maior para a menor.
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Limites.forEach { valor ->
                                FilterChip(
                                    selected = limite == valor,
                                    onClick = { limite = valor },
                                    label = { Text("Até ${valor}p") },
                                    modifier = Modifier.heightIn(min = AlvoMinimo),
                                    border = null, shape = FormaCampo,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = cores.surface,
                                        selectedContainerColor = cores.abaEscolhida,
                                        selectedLabelColor = cores.primary,
                                    ),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Cada vídeo sai na maior qualidade compatível até o limite; um vídeo sem essa qualidade não é ampliado. " +
                                "Alguns podem não ser reproduzidos em outros aplicativos.",
                            style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                        )
                    }
                    }
                    }
                    Spacer(Modifier.height(8.dp))
                    val todos = when {
                        selecionados.isEmpty() -> ToggleableState.Off
                        escolhidos.size == principais.size -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).triStateToggleable(
                            state = todos, role = Role.Checkbox,
                            onClick = {
                                selecionados = if (todos == ToggleableState.On) emptyList() else principais.map { it.posicao }
                            },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TriStateCheckbox(state = todos, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (repeticoes.isEmpty() && indisponiveis == 0) "Selecionar todos" else "Selecionar todos os disponíveis, sem repetir",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
            itemsIndexed(playlist.itens, key = { _, item -> item.posicao }, contentType = { _, _ -> "item" }) { indice, item ->
                val selecionavel = item.disponivel && item.posicao !in repeticoes
                val marcado = selecionavel && item.posicao in marcados
                Row(
                    // O marcador já diz o que entra; o que fica de fora só recua.
                    Modifier.fillMaxWidth().padding(horizontal = Margem).padding(top = if (indice == 0) 0.dp else 2.dp)
                        .clip(formaSegmento(indice == 0, indice == playlist.itens.lastIndex)).background(cores.surfaceVariant).toggleable(
                        value = marcado, enabled = selecionavel, role = Role.Checkbox,
                        onValueChange = { selecionados = if (it) selecionados + item.posicao else selecionados - item.posicao },
                    ).heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = marcado, onCheckedChange = null, enabled = selecionavel)
                    // A mesma capa que o item terá em Downloads; a duração já vem escrita ao lado.
                    CapaDaMidia(item.miniatura.ifBlank { null }, 0, audio, Modifier.width(92.dp).aspectRatio(16f / 9).alpha(if (marcado) 1f else .5f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                        Text(
                            item.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            color = when {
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
                        Text(listOfNotNull("${item.posicao}", detalhe).joinToString(" · "), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant)
                    }
                }
            }
        }
        val n = escolhidos.size
        Box(Modifier.fillMaxWidth().background(cores.background).padding(horizontal = lateral).padding(start = Margem, end = Margem, top = 8.dp, bottom = 4.dp)) {
            BotaoPrincipal(
                "Adicionar ${if (audio) "como ${formatoAudio.uppercase()}" else "como MP4"} à fila", Simbolo.Baixar,
                { confirmar = true }, habilitado = n > 0 && motorPronto, detalhe = if (n == 1) "1 item" else "$n itens",
            )
        }
    } }
    }

    if (confirmar) {
        val resumo = remember(escolhidos, politica) { existentes(escolhidos, politica) }
        val jaRegistrados = resumo.registrados.size
        var baixarDeNovo by remember { mutableStateOf(false) }
        Folha(aoFechar = { confirmar = false }) { sair ->
            val n = escolhidos.size
            TituloDaFolha(
                if (n == 1) "Adicionar 1 vídeo à fila?" else "Adicionar $n vídeos à fila?",
                "${descreverPolitica(politica)}. O tamanho de cada um só é conhecido no download.",
            )
            Bloco {
                Celula {
                    Text(playlist.titulo, style = MaterialTheme.typography.titleSmall)
                    // Só o que muda a decisão: o que já existe e o que fica de fora.
                    val notas = listOfNotNull(
                        resumo.disponiveis.size.takeIf { it > 0 }?.let { "$it já ${if (it == 1) "está" else "estão"} na biblioteca" },
                        resumo.naFila.size.takeIf { it > 0 }?.let { "$it já ${if (it == 1) "está" else "estão"} na fila e não ${if (it == 1) "será repetido" else "serão repetidos"}" },
                        resumo.inacessiveis.size.takeIf { it > 0 }?.let { "$it com arquivo que não foi encontrado" },
                        resumo.anteriores.size.takeIf { it > 0 }?.let { "$it com tentativa anterior" },
                        indisponiveis.takeIf { it > 0 }?.let { "$it ${if (it == 1) "indisponível" else "indisponíveis"} na playlist" },
                    )
                    notas.forEach { Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant) }
                }
                if (jaRegistrados > 0) MarcarNaFolha(
                    if (jaRegistrados == 1) "Baixar de novo o que já tem registro" else "Baixar de novo os $jaRegistrados que já têm registro", baixarDeNovo,
                ) { baixarDeNovo = it }
            }
            Spacer(Modifier.height(18.dp))
            BotaoPrincipal("Adicionar à fila", Simbolo.Baixar, {
                sair { aoAdicionar(escolhidos, politica, if (baixarDeNovo) resumo.registrosConfirmaveis else emptySet()) }
            })
            BotaoSecundario("Voltar") { sair {} }
        }
    }
}
