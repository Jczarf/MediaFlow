package com.mediaflow.android.transferencias

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.ui.Acoes
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.BarraDownload
import com.mediaflow.android.ui.CabecalhoSecao
import com.mediaflow.android.ui.CabecalhoTela
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCartao
import com.mediaflow.android.ui.GrupoLista
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.MarcaConcluido
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.MensagemVazia
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.formaSegmento
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.restante
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.sucesso
import com.mediaflow.android.ui.sucessoContainer
import com.mediaflow.android.ui.tamanho

@Composable
internal fun DownloadsTela(
    midias: List<Midia>,
    imagem: (Midia) -> Any?,
    aoConsultar: () -> Unit,
    aoCancelar: (Midia) -> Unit,
    aoDetalhar: (Midia) -> Unit,
    aoRepetir: (Midia) -> Unit,
    aoExcluir: (Midia) -> Unit,
    aoLimpar: () -> Unit,
    aoCancelarGrupo: (String) -> Unit = {},
    aoRepetirGrupo: (String) -> Unit = {},
    aoDescartarGrupo: (String) -> Unit = {},
    /** Motivo que impede os downloads de começar, com a ação que resolve. */
    bloqueio: Bloqueio? = null,
    aoAutorizar: () -> Unit = {},
    /** Rótulo da ação de notificações quando elas não estão autorizadas. */
    acaoNotificacoes: String? = null,
    aoNotificacoes: () -> Unit = {},
    /** Downloads que acabaram de terminar: ficam alguns segundos no lugar, com a confirmação, antes de sair. */
    concluidos: Set<String> = emptySet(),
    aoAbrirConcluido: (Midia) -> Unit = {},
) {
    // Recebe todas as tarefas: as concluídas só contam no resumo das playlists.
    val ativas = midias.filter { it.estado.ativo || (it.estado == Estado.Disponivel && it.id in concluidos) }
    val emAndamento = ativas.count { it.estado.ativo }
    val fila = midias.filter { it.estado == Estado.Pendente && it.grupo.isBlank() }
    val historico = midias.filter { it.estado.repetir && it.grupo.isBlank() }.asReversed()
    val grupos = midias.filter { it.grupo.isNotBlank() }.groupBy { it.grupo }
        .filterValues { itens -> itens.any { it.estado != Estado.Disponivel } }
    var expandidos by rememberSaveable { mutableStateOf(listOf<String>()) }
    val vazia = midias.none { it.estado != Estado.Disponivel } && ativas.isEmpty()
    val pendentes = midias.count { it.estado == Estado.Pendente }
    val entrada = tween<Float>(Movimento.Media, easing = Movimento.Entrada)
    val saida = tween<Float>(Movimento.Longa, easing = Movimento.Saida)
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Margem, end = Margem, top = 8.dp, bottom = Margem),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("cabecalho") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CabecalhoTela("Downloads", "Acompanhe e gerencie suas transferências.")
                if (!vazia) {
                    Text(
                        "$emAndamento em andamento · $pendentes na fila",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // Acesso perdido ou pasta indisponível já têm o aviso geral no topo do app; aqui, só a falta de autorização.
        if (bloqueio == Bloqueio.SemPermissao && pendentes > 0) {
            item("bloqueio") {
                AvisoAcao("Os downloads aguardam o acesso ao armazenamento.", Modifier.animateItem(), acao = "Permitir", aoAgir = aoAutorizar)
            }
        }
        if (acaoNotificacoes != null && (emAndamento > 0 || pendentes > 0)) {
            item("notificacoes") {
                AvisoAcao(
                    "Notificações desativadas. Acompanhe o progresso nesta tela.", Modifier.animateItem(),
                    acao = acaoNotificacoes, grave = false, aoAgir = aoNotificacoes,
                )
            }
        }
        if (vazia) {
            item("vazio") {
                Box(Modifier.animateItem(fadeInSpec = entrada)) {
                    MensagemVazia("Nenhum download", "Os arquivos adicionados aparecem aqui durante o download.", Simbolo.Baixar, "Consultar mídia", aoConsultar)
                }
            }
        }
        if (ativas.isNotEmpty()) {
            item("ativas") {
                CabecalhoSecao(if (emAndamento > 0) "Em andamento" else "Concluído", Modifier.animateItem())
            }
        }
        items(ativas, key = { it.id }) { midia ->
            LinhaAtiva(
                midia, imagemDaLinha(midia, imagem), aoCancelar, aoDetalhar, aoAbrirConcluido,
                Modifier.animateItem(fadeInSpec = entrada, fadeOutSpec = saida),
            )
        }
        if (fila.isNotEmpty()) {
            item("fila") { CabecalhoSecao("Na fila", Modifier.animateItem(), contagem = fila.size) }
            itemsIndexed(fila, key = { _, midia -> "fila-${midia.id}" }) { i, midia ->
                Surface(Modifier.animateItem().fillMaxWidth(), shape = formaSegmento(i == 0, i == fila.lastIndex)) {
                    LinhaDaFila(midia, imagemDaLinha(midia, imagem), aoCancelar, aoDetalhar, aoRepetir, aoExcluir)
                }
            }
        }
        if (grupos.isNotEmpty()) item("playlists") { CabecalhoSecao("Playlists", Modifier.animateItem(), icone = Simbolo.Camadas) }
        grupos.forEach { (grupo, itens) ->
            val aberto = grupo in expandidos
            item("grupo-$grupo") {
                GrupoLista(Modifier.animateItem()) {
                    CabecalhoGrupo(
                        itens, aberto, { expandidos = if (aberto) expandidos - grupo else expandidos + grupo },
                        { aoCancelarGrupo(grupo) }, { aoRepetirGrupo(grupo) }, { aoDescartarGrupo(grupo) },
                    )
                }
            }
            if (aberto) {
                val detalhes = itens.filterNot { it.estado.ativo || it.id in concluidos }.sortedBy { it.posicao }
                itemsIndexed(detalhes, key = { _, midia -> "grupo-item-${midia.id}" }) { i, midia ->
                    Surface(Modifier.animateItem().fillMaxWidth(), shape = formaSegmento(i == 0, i == detalhes.lastIndex)) {
                        LinhaDaFila(midia, imagemDaLinha(midia, imagem), aoCancelar, aoDetalhar, aoRepetir, aoExcluir)
                    }
                }
            }
        }
        if (historico.isNotEmpty()) {
            item("historico") {
                CabecalhoSecao("Histórico", Modifier.animateItem(), contagem = historico.size) { TextButton(onClick = aoLimpar) { Text("Limpar") } }
            }
            itemsIndexed(historico, key = { _, midia -> "historico-${midia.id}" }) { i, midia ->
                Surface(Modifier.animateItem().fillMaxWidth(), shape = formaSegmento(i == 0, i == historico.lastIndex)) {
                    LinhaDaFila(midia, imagemDaLinha(midia, imagem), aoCancelar, aoDetalhar, aoRepetir, aoExcluir)
                }
            }
        }
    }
}

/**
 * Transferência ativa: progresso, recebido, velocidade e tempo restante só
 * quando informados. Ao terminar, o mesmo cartão vira a confirmação: a barra
 * enche e fica verde, o visto se desenha sobre a miniatura e aparece a ação
 * de tocar ou reproduzir; alguns segundos depois o cartão sai esmaecendo.
 */
@Composable
private fun LinhaAtiva(
    midia: Midia, imagem: Any?, aoCancelar: (Midia) -> Unit, aoDetalhar: (Midia) -> Unit, aoAbrir: (Midia) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cores = MaterialTheme.colorScheme
    val concluida = midia.estado == Estado.Disponivel
    val fundo by animateColorAsState(if (concluida) cores.sucessoContainer else cores.surface, tween(Movimento.Longa), label = "fundo-download")
    Surface(modifier.fillMaxWidth(), shape = FormaCartao, color = fundo) {
        Column(
            Modifier.fillMaxWidth().animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada))
                .padding(start = 12.dp, top = 12.dp, bottom = 14.dp, end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(80.dp).aspectRatio(16f / 10), contentAlignment = Alignment.Center) {
                    Miniatura(if (midia.audio) null else imagem, midia.duracao, midia.audio, Modifier.matchParentSize())
                    androidx.compose.animation.AnimatedVisibility(visible = concluida, modifier = Modifier.matchParentSize(), enter = fadeIn(tween(Movimento.Media)), exit = fadeOut()) {
                        Box(Modifier.fillMaxSize().clip(FormaCampo).background(Color.Black.copy(alpha = .38f)), contentAlignment = Alignment.Center) {
                            MarcaConcluido(cores.sucesso, tamanho = 30.dp, corVisto = cores.sucessoContainer)
                        }
                    }
                }
                ResumoDaMidia(midia, Modifier.weight(1f))
                if (!concluida) {
                    IconButton(onClick = { aoCancelar(midia) }, enabled = midia.estado != Estado.Cancelando) {
                        Icon(Icons.Outlined.Close, "Cancelar ${midia.titulo}")
                    }
                }
            }
            val dados = midia.transferencia
            val progresso = dados.progresso.takeIf { midia.estado == Estado.Baixando }
            Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // O progresso chega a cada 200 ms; a barra desliza entre as leituras em vez de saltar.
                BarraDownload(progresso, concluida = concluida, corConcluida = cores.sucesso)
                if (concluida) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            semQuebra(listOf("Salvo na biblioteca", tamanho(midia.tamanho).takeIf { midia.tamanho > 0 }.orEmpty())
                                .filter { it.isNotBlank() }.joinToString(" · ")),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = cores.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = { aoAbrir(midia) }, modifier = Modifier.heightIn(min = 40.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = cores.surface, contentColor = cores.sucesso),
                        ) {
                            Icon(Simbolo.Reproduzir, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (midia.audio) "Tocar" else "Reproduzir")
                        }
                    }
                } else {
                    // Só números informados pela transferência; o estado já aparece no resumo.
                    val esquerda = listOfNotNull(
                        progresso?.let { "${(it * 100).roundToInt().coerceAtMost(99)}%" },
                        dados.restante?.let { "≈ ${restante(it)} restantes" },
                    )
                    if (esquerda.isNotEmpty() || dados.velocidade > 0) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Medida(esquerda.joinToString(" · "), Modifier.weight(1f))
                            if (dados.velocidade > 0) Medida("${tamanho(dados.velocidade)}/s")
                        }
                    }
                    if (dados.recebido > 0) {
                        Medida(
                            when {
                                dados.total <= 0 -> "${tamanho(dados.recebido)} recebidos"
                                dados.estimado -> "${tamanho(dados.recebido)} de ≈ ${tamanho(dados.total)}"
                                else -> "${tamanho(dados.recebido)} de ${tamanho(dados.total)}"
                            },
                        )
                    }
                }
            }
        }
    }
}

/** "8 de 24 concluídos · 1 em andamento · 2 com falha · 13 aguardando": itens, não bytes. */
internal fun resumirGrupo(itens: List<Midia>): String {
    val concluidos = itens.count { it.estado == Estado.Disponivel }
    val partes = mutableListOf("$concluidos de ${itens.size} concluídos")
    itens.count { it.estado.ativo }.takeIf { it > 0 }?.let { partes += "$it em andamento" }
    itens.count { it.estado == Estado.Falhou || it.estado == Estado.Interrompido }.takeIf { it > 0 }?.let { partes += "$it com falha" }
    itens.count { it.estado == Estado.Cancelado }.takeIf { it > 0 }?.let { partes += "$it ${if (it == 1) "cancelado" else "cancelados"}" }
    itens.count { it.estado == Estado.Pendente }.takeIf { it > 0 }?.let { partes += "$it aguardando" }
    return partes.joinToString(" · ")
}

@Composable
private fun CabecalhoGrupo(
    itens: List<Midia>, aberto: Boolean, aoAlternar: () -> Unit, aoCancelar: () -> Unit, aoRepetir: () -> Unit, aoDescartar: () -> Unit,
) {
    val titulo = itens.first().grupoTitulo.ifBlank { "Playlist" }
    val restantes = itens.any { it.estado == Estado.Pendente || (it.estado.ativo && it.estado != Estado.Cancelando) }
    val falhas = itens.any { it.podeRepetir }
    val descartar = itens.none { it.estado.ativo || it.estado == Estado.Pendente } && itens.any { it.podeDescartarTarefa }
    var confirmarDescarte by remember { mutableStateOf(false) }
    if (confirmarDescarte) {
        AlertDialog(
            onDismissRequest = { confirmarDescarte = false },
            title = { Text("Remover dos downloads?") },
            text = { Text("As tarefas encerradas sem arquivos sairão da lista. Os arquivos baixados e preservados continuam intactos.") },
            confirmButton = { TextButton(onClick = { confirmarDescarte = false; aoDescartar() }) { Text("Remover") } },
            dismissButton = { TextButton(onClick = { confirmarDescarte = false }) { Text("Voltar") } },
        )
    }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = AlvoMinimo),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Simbolo.Camadas, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Playlist: $titulo", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Medida(resumirGrupo(itens))
                val concluidos = itens.count { it.estado == Estado.Disponivel }
                LinearProgressIndicator(progress = { concluidos.toFloat() / itens.size }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = MaterialTheme.colorScheme.sucesso)
            }
            IconButton(onClick = aoAlternar) {
                Icon(
                    if (aberto) Simbolo.Recolher else Simbolo.Expandir,
                    if (aberto) "Recolher a playlist $titulo" else "Expandir a playlist $titulo",
                )
            }
        }
        if (restantes || falhas || descartar) {
            FlowRow(Modifier.fillMaxWidth().padding(start = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (restantes) TextButton(onClick = aoCancelar, Modifier.heightIn(min = AlvoMinimo)) { Text("Cancelar restantes") }
                if (falhas) TextButton(onClick = aoRepetir, Modifier.heightIn(min = AlvoMinimo)) { Text("Repetir itens") }
                if (descartar) TextButton(onClick = { confirmarDescarte = true }, Modifier.heightIn(min = AlvoMinimo)) { Text("Remover") }
            }
        }
    }
}

@Composable
private fun LinhaDaFila(
    midia: Midia, imagem: Any?, aoCancelar: (Midia) -> Unit, aoDetalhar: (Midia) -> Unit, aoRepetir: (Midia) -> Unit,
    aoExcluir: (Midia) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Miniatura(if (midia.audio) null else imagem, midia.duracao, midia.audio, Modifier.width(72.dp).aspectRatio(16f / 10))
        ResumoDaMidia(midia, Modifier.weight(1f))
        if (midia.estado == Estado.Pendente) {
            IconButton(onClick = { aoCancelar(midia) }) { Icon(Icons.Outlined.Close, "Cancelar ${midia.titulo}") }
        } else {
            Acoes(
                "Ações de ${midia.titulo}", listOfNotNull(
                    ("Tentar novamente" to { aoRepetir(midia) }).takeIf { midia.podeRepetir },
                    "Detalhes da tarefa" to { aoDetalhar(midia) },
                    ("Excluir arquivo preservado" to { aoExcluir(midia) }).takeIf { midia.preservada },
                ),
            )
        }
    }
}

@Composable
private fun ResumoDaMidia(midia: Midia, modifier: Modifier) {
    val cores = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(midia.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        if (midia.formatoQualidade.isNotEmpty() || midia.origemConhecida != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                midia.origemConhecida?.let { IconeOrigem(it, tamanho = 14.dp) }
                Medida(midia.formatoQualidade.ifEmpty { midia.origemConhecida?.nome.orEmpty() })
            }
        }
        if (midia.grupo.isNotBlank() && !midia.estado.ativo) Medida("Item ${midia.posicao} da playlist")
        // Reserva a cor de erro para estados que exigem atenção.
        val estado = when {
            midia.estado == Estado.Pendente && midia.pendente.isNotBlank() -> "Baixado; aguardando a pasta de downloads"
            midia.estado == Estado.Pendente && midia.fonte.isNotBlank() -> "Baixado; aguardando o recorte"
            midia.estado == Estado.Pendente -> "Na fila"
            midia.estado.ativo && midia.estado != Estado.Cancelando && midia.fonte.isNotBlank() -> "Recortando o trecho"
            else -> midia.estado.rotulo
        }
        if (midia.estado == Estado.Falhou) {
            Surface(shape = FormaCampo, color = cores.errorContainer) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Simbolo.Info, null, Modifier.size(14.dp), tint = cores.onErrorContainer)
                    Text(estado, style = MaterialTheme.typography.labelMedium, color = cores.onErrorContainer)
                }
            }
        } else {
            Text(
                estado, style = MaterialTheme.typography.labelMedium,
                color = when {
                    midia.estado == Estado.Disponivel -> cores.sucesso
                    midia.estado.ativo -> cores.primary
                    else -> cores.onSurfaceVariant
                },
            )
        }
        if (midia.erro.isNotBlank() && midia.estado != Estado.Pendente) {
            Text(midia.erro, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Medida(texto: String, modifier: Modifier = Modifier) = Text(
    semQuebra(texto), modifier, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
