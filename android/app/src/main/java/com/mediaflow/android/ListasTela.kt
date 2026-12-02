package com.mediaflow.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.sp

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
    // Itens entram aparecendo e saem esmaecendo; os de baixo deslizam para o lugar.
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
                midia, imagem(midia), aoCancelar, aoDetalhar, aoAbrirConcluido,
                Modifier.animateItem(fadeInSpec = entrada, fadeOutSpec = saida),
            )
        }
        if (fila.isNotEmpty()) {
            item("fila") { CabecalhoSecao("Na fila", Modifier.animateItem(), contagem = fila.size) }
            item("fila-itens") {
                // Um item que entra ou sai da fila faz o grupo crescer ou encolher suavemente.
                ListaSegmentada(fila, { it.id }, Modifier.animateItem().animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada))) { midia ->
                    LinhaDaFila(midia, imagem(midia), aoCancelar, aoDetalhar, aoRepetir, aoExcluir)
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
                        { aoCancelarGrupo(grupo) }, { aoRepetirGrupo(grupo) },
                    )
                    // Os itens da playlist se desdobram a partir do cabeçalho.
                    AnimatedVisibility(
                        aberto,
                        enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeIn(tween(Movimento.Media)),
                        exit = shrinkVertically(tween(Movimento.Curta, easing = Movimento.Saida)) + fadeOut(tween(Movimento.Curta)),
                    ) {
                        Column {
                            itens.sortedBy { it.posicao }.filterNot { it.estado.ativo || it.id in concluidos }.forEach { midia ->
                                DivisorLista(recuo = 96.dp)
                                LinhaDaFila(midia, imagem(midia), aoCancelar, aoDetalhar, aoRepetir, aoExcluir)
                            }
                        }
                    }
                }
            }
        }
        if (historico.isNotEmpty()) {
            item("historico") {
                CabecalhoSecao("Histórico", Modifier.animateItem(), contagem = historico.size) { TextButton(onClick = aoLimpar) { Text("Limpar") } }
            }
            item("historico-itens") {
                ListaSegmentada(historico, { it.id }, Modifier.animateItem().animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada))) { midia ->
                    LinhaDaFila(midia, imagem(midia), aoCancelar, aoDetalhar, aoRepetir, aoExcluir)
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
                    // A confirmação nasce sobre a miniatura, com um véu que escurece a imagem.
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
    itens: List<Midia>, aberto: Boolean, aoAlternar: () -> Unit, aoCancelar: () -> Unit, aoRepetir: () -> Unit,
) {
    val titulo = itens.first().grupoTitulo.ifBlank { "Playlist" }
    val restantes = itens.any { it.estado == Estado.Pendente || it.estado.ativo }
    val falhas = itens.any { it.podeRepetir }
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
            }
            IconButton(onClick = aoAlternar) {
                Icon(
                    if (aberto) Simbolo.Recolher else Simbolo.Expandir,
                    if (aberto) "Recolher a playlist $titulo" else "Expandir a playlist $titulo",
                )
            }
        }
        if (restantes || falhas) {
            Row(Modifier.padding(start = 24.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (restantes) TextButton(onClick = aoCancelar, Modifier.heightIn(min = AlvoMinimo)) { Text("Cancelar restantes") }
                if (falhas) TextButton(onClick = aoRepetir, Modifier.heightIn(min = AlvoMinimo)) { Text("Repetir falhas") }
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
        // Estado: em vermelho só o que pede atenção; a saída guardada aguardando a pasta é dita como tal.
        val estado = when {
            midia.estado == Estado.Pendente && midia.pendente.isNotBlank() -> "Baixado; aguardando a pasta de downloads"
            midia.estado == Estado.Pendente && midia.fonte.isNotBlank() -> "Baixado; aguardando o recorte"
            midia.estado == Estado.Pendente -> "Na fila"
            midia.estado.ativo && midia.estado != Estado.Cancelando && midia.fonte.isNotBlank() -> "Recortando o trecho"
            else -> midia.estado.rotulo
        }
        Text(
            estado, style = MaterialTheme.typography.labelMedium,
            color = when {
                midia.estado == Estado.Disponivel -> cores.sucesso
                midia.estado == Estado.Falhou -> cores.error
                midia.estado.ativo -> cores.primary
                else -> cores.onSurfaceVariant
            },
        )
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

private enum class Filtro(val rotulo: String) {
    Todos("Todos"), Videos("Vídeos"), Audios("Áudios")
}

private enum class Ordem(val rotulo: String) {
    Recentes("Mais recentes"), Nome("Nome (A–Z)"), Tamanho("Maior tamanho")
}

/** Na visualização Todos, cada seção mostra só os primeiros itens e um atalho "Ver todos". */
private const val ItensNaPrevia = 4

/**
 * Biblioteca: busca, filtros presos ao topo ao rolar, vídeos e áudios em
 * seções. Tocar numa linha reproduz (áudio no player do app, vídeo no player
 * do aparelho); segurar seleciona, e a seleção ganha uma barra flutuante com
 * tocar, compartilhar e excluir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BibliotecaTela(
    salvos: List<Midia>,
    imagem: (Midia) -> Any?,
    indisponiveis: Map<String, String>,
    tocandoId: String?,
    /** O player está tocando agora (e não pausado). */
    reproduzindo: Boolean,
    aoConsultar: () -> Unit,
    /** Abre no app do aparelho: o player de vídeo, para vídeos. */
    aoAbrir: (Midia) -> Unit,
    /** Toca a lista a partir do índice; com `acompanhar`, downloads novos entram no fim da fila. */
    aoTocarAudios: (List<Midia>, Int, Boolean) -> Unit,
    aoAlternarReproducao: () -> Unit,
    aoCompartilhar: (List<Midia>) -> Unit,
    aoDetalhar: (Midia) -> Unit,
    aoExportar: (Midia) -> Unit,
    aoExcluir: (List<Midia>) -> Unit,
    /** Abre a pasta de downloads (sem mídia) ou a pasta de um arquivo no gerenciador de arquivos do aparelho. */
    aoAbrirLocal: (Midia?) -> Unit = {},
    /** Há uma fila de reprodução: aparecem "Tocar a seguir" e "Adicionar à fila de reprodução". */
    filaAtiva: Boolean = false,
    aoTocarASeguir: (List<Midia>) -> Unit = {},
    aoAdicionarAFila: (List<Midia>) -> Unit = {},
    /** Concluídos depois deste instante ganham o ponto de "novo". */
    novosDesde: Long = Long.MAX_VALUE,
) {
    var busca by rememberSaveable { mutableStateOf("") }
    var filtro by rememberSaveable { mutableStateOf(Filtro.Todos) }
    var ordem by rememberSaveable { mutableStateOf(Ordem.Recentes) }
    // Uma biblioteca só: a origem é propriedade de cada mídia, não outro armazenamento.
    var origemFiltro by rememberSaveable { mutableStateOf("") }
    var selecionados by rememberSaveable { mutableStateOf(listOf<String>()) }
    val tato = lembrarTato()
    val lista = rememberLazyListState()
    val escopo = rememberCoroutineScope()
    val encontrados = remember(salvos, busca, filtro, ordem, origemFiltro) {
        val filtrados = salvos.asReversed().filter {
            it.titulo.contains(busca.trim(), ignoreCase = true) &&
                (filtro == Filtro.Todos || it.audio == (filtro == Filtro.Audios)) &&
                (origemFiltro.isEmpty() || it.plataforma == origemFiltro)
        }
        when (ordem) {
            Ordem.Recentes -> filtrados.sortedByDescending { it.concluido }
            Ordem.Nome -> filtrados.sortedBy { it.titulo.lowercase() }
            Ordem.Tamanho -> filtrados.sortedByDescending { it.tamanho }
        }
    }
    // Vídeos e áudios em seções próprias, cada uma na ordem escolhida.
    val videos = encontrados.filterNot { it.audio }
    val todosAudios = encontrados.filter { it.audio }
    // Fila musical: só áudios acessíveis, na ordem e com os filtros que estão na tela.
    val audios = todosAudios.filter { it.id !in indisponiveis }
    val filtrando = busca.isNotBlank() || filtro != Filtro.Todos || origemFiltro.isNotEmpty()
    // A fila acompanha a biblioteca (downloads novos entram no fim) só quando toca a biblioteca inteira.
    val acompanhar = busca.isBlank() && origemFiltro.isEmpty()
    // Prévia: com vídeos e áudios juntos e sem busca, cada seção mostra os primeiros e um "Ver todos".
    val previa = filtro == Filtro.Todos && busca.isBlank() && videos.isNotEmpty() && todosAudios.isNotEmpty()
    fun visiveis(itens: List<Midia>) = if (previa && itens.size > ItensNaPrevia + 1) itens.take(ItensNaPrevia) else itens
    val videosVisiveis = visiveis(videos)
    val audiosVisiveis = visiveis(todosAudios)

    // Seleção: só ids que ainda existem; sem nenhum marcado, a seleção termina.
    val ids = remember(salvos) { salvos.mapTo(HashSet()) { it.id } }
    val marcados = selecionados.filter { it in ids }
    val selecionando = marcados.isNotEmpty()
    val marcadasMidias = remember(marcados, encontrados, salvos) {
        val porId = salvos.associateBy { it.id }
        // Na ordem da tela; marcados fora do filtro atual vêm depois.
        (encontrados.filter { it.id in marcados } + marcados.mapNotNull(porId::get)).distinctBy { it.id }
    }
    BackHandler(enabled = selecionando) { selecionados = emptyList() }

    fun alternarSelecao(midia: Midia) {
        tato.marcar()
        selecionados = if (midia.id in marcados) marcados - midia.id else marcados + midia.id
    }

    fun verTodos(novo: Filtro) {
        filtro = novo
        escopo.launch { lista.animateScrollToItem(0) }
    }

    // Ordem das chaves exatamente como a lista as emite: índice de letras e seção atual dependem dela.
    val chavesOrdem = buildList {
        add("cabecalho"); add("filtros")
        if (filtrando && encontrados.isNotEmpty()) add("contagem")
        if (encontrados.isEmpty()) add("vazio")
        if (videos.isNotEmpty()) {
            add("videos"); videosVisiveis.forEach { add(it.id) }
            if (videosVisiveis.size < videos.size) add("videos-mais")
        }
        if (todosAudios.isNotEmpty()) {
            add("audios"); audiosVisiveis.forEach { add(it.id) }
            if (audiosVisiveis.size < todosAudios.size) add("audios-mais")
        }
    }
    val indiceAudios = chavesOrdem.indexOf("audios")
    val indiceVideos = chavesOrdem.indexOf("videos")
    // Ids na ordem da tela, para a seleção por arraste.
    val idsNaTela = videosVisiveis.map { it.id } + audiosVisiveis.map { it.id }
    val termo = busca.trim()
    // Ao abrir a tela, as primeiras linhas chegam em cascata; as que entram rolando, não.
    val abertura = remember { android.os.SystemClock.uptimeMillis() }

    fun linhas(itens: List<Midia>, temMais: Boolean, escopoLista: LazyListScope) = with(escopoLista) {
        itemsIndexed(itens, key = { _, item -> item.id }) { i, midia ->
            val acessivel = midia.id !in indisponiveis
            val atual = midia.id == tocandoId
            val tocarEste = {
                when {
                    !acessivel -> aoAbrir(midia)
                    midia.audio && atual -> aoAlternarReproducao()
                    midia.audio -> aoTocarAudios(audios, audios.indexOfFirst { it.id == midia.id }.coerceAtLeast(0), acompanhar)
                    else -> aoAbrir(midia)
                }
            }
            ItemDaBiblioteca(
                midia, imagem(midia), indisponiveis[midia.id], atual, atual && reproduzindo,
                primeiro = i == 0, ultimo = i == itens.lastIndex && !temMais,
                selecionando = selecionando, selecionado = midia.id in marcados,
                aoTocar = tocarEste,
                aoSelecionar = { alternarSelecao(midia) },
                aoSegurar = {
                    if (midia.id !in marcados) {
                        tato.segurar()
                        selecionados = marcados + midia.id
                    }
                },
                novo = midia.concluido > novosDesde, termoBusca = termo,
                menu = listOfNotNull(
                    (if (midia.audio) ItemMenu("Tocar", Simbolo.Reproduzir) { tocarEste() }
                    else ItemMenu("Reproduzir no player de vídeo", Simbolo.Reproduzir) { aoAbrir(midia) }).takeIf { acessivel },
                    ItemMenu("Tocar a seguir", Simbolo.TocarASeguir) { aoTocarASeguir(listOf(midia)) }.takeIf { midia.audio && acessivel && filaAtiva && !atual },
                    ItemMenu("Adicionar à fila de reprodução", Simbolo.AdicionarFila) { aoAdicionarAFila(listOf(midia)) }.takeIf { midia.audio && acessivel && filaAtiva && !atual },
                    ItemMenu("Selecionar", Simbolo.Selecionar) { tato.segurar(); selecionados = marcados + midia.id },
                    ItemMenu("Compartilhar", Simbolo.Compartilhar) { aoCompartilhar(listOf(midia)) }.takeIf { acessivel },
                    ItemMenu("Abrir local do arquivo", Simbolo.Pasta) { aoAbrirLocal(midia) }.takeIf { acessivel },
                    ItemMenu("Informações do arquivo", Simbolo.Info) { aoDetalhar(midia) },
                    ItemMenu("Exportar para pasta…", Simbolo.Baixar) { aoExportar(midia) }.takeIf { acessivel },
                    ItemMenu("Excluir", Simbolo.Excluir, destrutivo = true) { aoExcluir(listOf(midia)) },
                ),
                modifier = Modifier.animateItem().padding(bottom = if (i == itens.lastIndex && !temMais) 0.dp else 2.dp)
                    .then(if (i < 10 && android.os.SystemClock.uptimeMillis() - abertura < 400) Modifier.surgir(atraso = i * 35) else Modifier),
            )
        }
    }

    // Seleção por arraste (como no Google Fotos): depois do toque longo, arrastar marca a faixa entre o
    // item de partida e o que está sob o dedo; perto das bordas, a lista rola sozinha.
    val idsAtuais by rememberUpdatedState(idsNaTela)
    var autoRolagem by remember { mutableFloatStateOf(0f) }
    var ultimoY by remember { mutableFloatStateOf(0f) }
    var ancora by remember { mutableIntStateOf(-1) }
    var ultimoAlvo by remember { mutableIntStateOf(-1) }
    var base by remember { mutableStateOf(emptySet<String>()) }
    fun idEm(y: Float): String? = lista.layoutInfo.visibleItemsInfo
        .firstOrNull { y >= it.offset && y < it.offset + it.size }?.key?.let { it as? String }?.takeIf { it in idsAtuais }
    fun aplicarFaixa(y: Float) {
        val id = idEm(y) ?: return
        val i = idsAtuais.indexOf(id)
        if (i < 0 || ancora < 0 || i == ultimoAlvo) return
        ultimoAlvo = i
        tato.marcar()
        selecionados = (base + idsAtuais.subList(minOf(ancora, i), maxOf(ancora, i) + 1)).toList()
    }
    LaunchedEffect(autoRolagem != 0f) {
        while (autoRolagem != 0f) {
            lista.scrollBy(autoRolagem)
            aplicarFaixa(ultimoY)
            withFrameNanos { }
        }
    }
    val arrastarParaSelecionar = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val toque = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Antes do toque longo, mover ou soltar é rolagem ou toque comum: nada a fazer aqui.
            val encerrou = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val mudanca = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == toque.id } ?: return@withTimeoutOrNull true
                    if (!mudanca.pressed || (mudanca.position - toque.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull true
                }
                @Suppress("UNREACHABLE_CODE") true
            }
            if (encerrou != null) return@awaitEachGesture
            val id = idEm(toque.position.y) ?: return@awaitEachGesture
            ancora = idsAtuais.indexOf(id)
            ultimoAlvo = ancora
            base = selecionados.toSet() + id
            try {
                while (true) {
                    val mudanca = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == toque.id } ?: break
                    if (!mudanca.pressed) break
                    if (mudanca.positionChanged()) {
                        mudanca.consume()
                        ultimoY = mudanca.position.y
                        aplicarFaixa(ultimoY)
                        val borda = 72.dp.toPx()
                        autoRolagem = when {
                            ultimoY < borda -> -(borda - ultimoY) / borda * 28f
                            ultimoY > size.height - borda -> (ultimoY - (size.height - borda)) / borda * 28f
                            else -> 0f
                        }
                    }
                }
            } finally {
                autoRolagem = 0f
                ancora = -1
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val inferior by animateDpAsState(if (selecionando) 96.dp else Margem, tween(Movimento.Media), label = "espaco-selecao")
        LazyColumn(
            Modifier.fillMaxSize().then(arrastarParaSelecionar), state = lista,
            contentPadding = PaddingValues(start = Margem, end = Margem, top = 8.dp, bottom = inferior),
        ) {
            item("cabecalho") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { CabecalhoTela("Biblioteca", resumirBiblioteca(salvos)) }
                        // Atalho para quem não sabe onde os arquivos ficam: abre a pasta no gerenciador de arquivos do aparelho.
                        FilledTonalIconButton(
                            onClick = { aoAbrirLocal(null) },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Icon(Simbolo.Pasta, "Abrir pasta de downloads", Modifier.size(20.dp))
                        }
                    }
                    OutlinedTextField(
                        value = busca, onValueChange = { busca = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Buscar na biblioteca…", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = if (busca.isNotBlank()) ({ AcaoFechar("Limpar busca") { busca = "" } }) else null,
                        singleLine = true, shape = FormaCapsula, colors = coresDoCampo(), textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            // Filtros presos ao topo: com listas longas, mudar de seção não exige voltar ao começo.
            stickyHeader("filtros") {
                val solto by remember { derivedStateOf { lista.firstVisibleItemIndex > 0 } }
                // Seção sob a barra: com a lista rolada, a barra diz onde se está (Vídeos ou Áudios).
                val primeiro by remember { derivedStateOf { lista.firstVisibleItemIndex } }
                val secao = when {
                    !solto -> null
                    indiceAudios in 0..primeiro -> Filtro.Audios
                    indiceVideos in 0..primeiro -> Filtro.Videos
                    else -> null
                }
                BarraFiltros(
                    filtro, { filtro = it }, Origem.porId(origemFiltro), { origemFiltro = it?.id.orEmpty() },
                    ordem, { ordem = it }, elevada = solto,
                    secao = secao, contagem = if (secao == Filtro.Audios) todosAudios.size else videos.size,
                    aoReproduzirTudo = if (secao == Filtro.Audios && audios.isNotEmpty() && !selecionando) ({ aoTocarAudios(audios, 0, acompanhar) }) else null,
                )
            }
            if (filtrando && encontrados.isNotEmpty()) {
                item("contagem") {
                    Text(
                        if (encontrados.size == 1) "1 resultado" else "${encontrados.size} resultados",
                        Modifier.animateItem().padding(bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (encontrados.isEmpty()) {
                item("vazio") {
                    Box(Modifier.animateItem().padding(top = 8.dp).surgir()) {
                        if (salvos.isEmpty()) {
                            MensagemVazia("Biblioteca vazia", "Vídeos e áudios concluídos ficam disponíveis aqui.", Simbolo.Pasta, "Consultar mídia", aoConsultar)
                        } else {
                            MensagemVazia("Nenhum arquivo encontrado", "Tente buscar outro nome ou mudar o filtro.", Icons.Outlined.Search)
                        }
                    }
                }
            }
            if (videos.isNotEmpty()) {
                item("videos") {
                    CabecalhoSecao("Vídeos", Modifier.animateItem().padding(top = 4.dp, bottom = 4.dp), icone = Simbolo.Filme, contagem = videos.size)
                }
                val mais = videosVisiveis.size < videos.size
                linhas(videosVisiveis, mais, this)
                if (mais) item("videos-mais") { VerTodos("Ver todos os ${videos.size} vídeos", Modifier.animateItem()) { verTodos(Filtro.Videos) } }
            }
            if (todosAudios.isNotEmpty()) {
                item("audios") {
                    Column(Modifier.animateItem().padding(top = if (videos.isNotEmpty()) 16.dp else 4.dp, bottom = 4.dp)) {
                        CabecalhoSecao("Áudios", icone = Simbolo.Nota, contagem = todosAudios.size) {
                            // Em seleção, a barra flutuante toca o que foi marcado; o atalho sai de cena.
                            androidx.compose.animation.AnimatedVisibility(audios.isNotEmpty() && !selecionando, enter = fadeIn(), exit = fadeOut()) {
                                FilledTonalButton(
                                    onClick = { aoTocarAudios(audios, 0, acompanhar) },
                                    modifier = Modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                ) {
                                    Icon(Simbolo.Reproduzir, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reproduzir tudo")
                                }
                            }
                        }
                        if (filtrando && audios.isNotEmpty()) {
                            Text(
                                "Reproduzir tudo segue a busca e os filtros atuais, nesta ordem.",
                                Modifier.padding(bottom = 6.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                val mais = audiosVisiveis.size < todosAudios.size
                linhas(audiosVisiveis, mais, this)
                if (mais) item("audios-mais") { VerTodos("Ver todos os ${todosAudios.size} áudios", Modifier.animateItem()) { verTodos(Filtro.Audios) } }
            }
        }

        // Índice de letras na ordem por nome, com listas longas: tocar ou arrastar leva à letra.
        if (ordem == Ordem.Nome && idsNaTela.size >= 20) {
            val porId = remember(encontrados) { encontrados.associateBy { it.id } }
            val letras = remember(idsNaTela, chavesOrdem) {
                idsNaTela.groupBy { inicial(porId[it]?.titulo.orEmpty()) }.mapValues { (_, ids) -> chavesOrdem.indexOf(ids.first()) }
                    .toList()
            }
            IndiceLetras(letras, Modifier.align(Alignment.CenterEnd).padding(bottom = inferior / 2)) { indice ->
                // A primeira mídia da letra fica logo abaixo da barra presa, não escondida atrás dela.
                val barra = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "filtros" }?.size ?: 0
                escopo.launch { lista.scrollToItem(indice, -barra) }
            }
        }

        // Voltar ao topo aparece depois de algumas telas de rolagem; sobe acima da barra de seleção.
        val longe by remember { derivedStateOf { lista.firstVisibleItemIndex > 8 } }
        AnimatedVisibility(
            longe, Modifier.align(Alignment.BottomEnd).padding(end = Margem, bottom = inferior),
            enter = scaleIn(tween(Movimento.Media, easing = Movimento.Entrada), initialScale = .6f) + fadeIn(tween(Movimento.Media)),
            exit = scaleOut(tween(Movimento.Curta, easing = Movimento.Saida), targetScale = .6f) + fadeOut(tween(Movimento.Curta)),
        ) {
            SmallFloatingActionButton(
                onClick = { escopo.launch { lista.animateScrollToItem(0) } },
                containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = FormaCapsula,
            ) { Icon(Simbolo.Topo, "Voltar ao topo") }
        }

        var ultimas by remember { mutableStateOf(marcadasMidias) }
        if (selecionando) ultimas = marcadasMidias
        AnimatedVisibility(
            selecionando, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp),
            enter = slideInVertically(tween(Movimento.Media, easing = Movimento.Entrada)) { it } + fadeIn(tween(Movimento.Media)),
            exit = slideOutVertically(tween(Movimento.Curta, easing = Movimento.Saida)) { it } + fadeOut(tween(Movimento.Curta)),
        ) {
            val audiosMarcados = ultimas.filter { it.audio && it.id !in indisponiveis }
            val acessiveis = ultimas.filter { it.id !in indisponiveis }
            BarraSelecao(
                ultimas.size, todosSelecionados = encontrados.isNotEmpty() && encontrados.all { it.id in marcados },
                audios = audiosMarcados.size, compartilhaveis = acessiveis.size, filaAtiva = filaAtiva,
                aoTocarASeguir = { aoTocarASeguir(audiosMarcados); selecionados = emptyList() },
                aoAdicionarAFila = { aoAdicionarAFila(audiosMarcados); selecionados = emptyList() },
                aoFechar = { selecionados = emptyList() },
                aoAlternarTodos = {
                    selecionados = if (encontrados.all { it.id in marcados }) emptyList() else (marcados + encontrados.map { it.id }).distinct()
                },
                aoTocar = {
                    aoTocarAudios(audiosMarcados, 0, false)
                    selecionados = emptyList()
                },
                aoCompartilhar = { aoCompartilhar(acessiveis) },
                aoExcluir = { aoExcluir(ultimas) },
            )
        }
    }
}

/** "12 vídeos · 150 áudios · 1,4 GB" */
private fun resumirBiblioteca(salvos: List<Midia>): String {
    if (salvos.isEmpty()) return "Suas mídias baixadas no dispositivo."
    val videos = salvos.count { !it.audio }
    val audios = salvos.size - videos
    return semQuebra(listOfNotNull(
        videos.takeIf { it > 0 }?.let { if (it == 1) "1 vídeo" else "$it vídeos" },
        audios.takeIf { it > 0 }?.let { if (it == 1) "1 áudio" else "$it áudios" },
        salvos.sumOf { it.tamanho }.takeIf { it > 0 }?.let(::tamanho),
    ).joinToString(" · "))
}

/** Último segmento de uma seção em prévia: leva à lista completa daquele tipo. */
@Composable
private fun VerTodos(rotulo: String, modifier: Modifier = Modifier, aoClicar: () -> Unit) {
    Surface(
        onClick = aoClicar, modifier = modifier.fillMaxWidth(), shape = formaSegmento(primeiro = false, ultimo = true),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Simbolo.Avancar, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * Filtros numa linha só, rolável na horizontal: tipo, origem e ordem. Fica
 * presa ao topo da lista e ganha sombra quando há conteúdo passando por baixo.
 */
@Composable
private fun BarraFiltros(
    filtro: Filtro, aoFiltro: (Filtro) -> Unit,
    origem: Origem?, aoOrigem: (Origem?) -> Unit,
    ordem: Ordem, aoOrdem: (Ordem) -> Unit,
    elevada: Boolean,
    secao: Filtro? = null, contagem: Int = 0, aoReproduzirTudo: (() -> Unit)? = null,
) {
    val cores = MaterialTheme.colorScheme
    val sombra by animateDpAsState(if (elevada) 3.dp else 0.dp, tween(Movimento.Curta), label = "sombra-filtros")
    // A barra vai de borda a borda da tela, apesar da margem da lista: os chips rolam por baixo das bordas.
    Surface(Modifier.sangrar(Margem), color = cores.background, shadowElevation = sombra) { Column {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
                .padding(horizontal = Margem, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Filtro.entries.forEach { item ->
                val icone = when (item) {
                    Filtro.Todos -> Simbolo.Camadas
                    Filtro.Videos -> Simbolo.Filme
                    Filtro.Audios -> Simbolo.Nota
                }
                val marcado = item == filtro
                FilterChip(
                    selected = marcado,
                    onClick = { aoFiltro(item) },
                    label = { Text(item.rotulo, style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { Icon(icone, null, Modifier.size(18.dp)) },
                    shape = FormaCapsula,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = cores.primary,
                        selectedLabelColor = cores.onPrimary,
                        selectedLeadingIconColor = cores.onPrimary,
                        containerColor = cores.surface,
                        iconColor = cores.onSurfaceVariant,
                    ),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = marcado, borderColor = cores.outlineVariant),
                )
            }
            Box(Modifier.width(1.dp).height(24.dp).background(cores.outlineVariant))
            MenuSelecao(
                origem?.nome ?: "Todas as origens", "Filtrar por origem", listOf<Origem?>(null) + Origem.entries,
                { it?.nome ?: "Todas as origens" }, aoOrigem,
                icone = { item -> if (item != null) IconeOrigem(item, tamanho = 18.dp) else Icon(Simbolo.Camadas, null, Modifier.size(18.dp)) },
            )
            MenuSelecao(ordem.rotulo, "Ordenar biblioteca", Ordem.entries, { it.rotulo }, aoOrdem)
        }
        // Cabeçalho da seção preso junto com os filtros, só com a lista rolada.
        AnimatedVisibility(
            secao != null,
            enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeIn(tween(Movimento.Media)),
            exit = shrinkVertically(tween(Movimento.Curta, easing = Movimento.Saida)) + fadeOut(tween(Movimento.Curta)),
        ) {
            var ultima by remember { mutableStateOf(secao ?: Filtro.Videos) }
            if (secao != null) ultima = secao
            TrocaVertical(ultima) { atual ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = Margem, end = Margem - 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (atual == Filtro.Audios) Simbolo.Nota else Simbolo.Filme, null, Modifier.size(16.dp), tint = cores.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${atual.rotulo} · $contagem", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant,
                    )
                    if (atual == Filtro.Audios && aoReproduzirTudo != null) {
                        TextButton(onClick = aoReproduzirTudo, contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Icon(Simbolo.Reproduzir, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reproduzir tudo", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    } }
}

/** Letra do índice: a inicial sem acento; números e símbolos vão para "#". */
private fun inicial(titulo: String): String {
    val primeira = java.text.Normalizer.normalize(titulo.trim().take(1), java.text.Normalizer.Form.NFD)
        .firstOrNull()?.uppercaseChar() ?: return "#"
    return if (primeira in 'A'..'Z') primeira.toString() else "#"
}

/**
 * Trilho de letras à direita (ordem por nome). Tocar ou arrastar leva à
 * primeira mídia da letra; a letra atual aparece ampliada num balão.
 */
@Composable
private fun IndiceLetras(letras: List<Pair<String, Int>>, modifier: Modifier = Modifier, aoIr: (Int) -> Unit) {
    if (letras.size < 2) return
    val cores = MaterialTheme.colorScheme
    val tato = lembrarTato()
    var atual by remember { mutableStateOf<String?>(null) }
    var altura by remember { mutableIntStateOf(1) }
    fun escolher(y: Float) {
        val i = (y / altura * letras.size).toInt().coerceIn(0, letras.lastIndex)
        val (letra, indice) = letras[i]
        if (letra != atual) {
            atual = letra
            tato.marcar()
            aoIr(indice)
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(atual != null, enter = scaleIn(tween(Movimento.Curta)) + fadeIn(), exit = scaleOut(tween(Movimento.Curta)) + fadeOut()) {
            var mostrada by remember { mutableStateOf("") }
            atual?.let { mostrada = it }
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 28.dp, bottomEnd = 6.dp))
                    .background(cores.primary),
                contentAlignment = Alignment.Center,
            ) { Text(mostrada, style = MaterialTheme.typography.headlineSmall, color = cores.onPrimary) }
        }
        Column(
            Modifier.padding(start = 4.dp, end = 2.dp).clip(FormaCapsula)
                .background(if (atual != null) cores.surface.copy(alpha = .9f) else Color.Transparent)
                .onSizeChanged { altura = it.height.coerceAtLeast(1) }
                .pointerInput(letras) {
                    awaitEachGesture {
                        val toque = awaitFirstDown()
                        toque.consume()
                        escolher(toque.position.y)
                        while (true) {
                            val mudanca = awaitPointerEvent().changes.firstOrNull { it.id == toque.id } ?: break
                            if (!mudanca.pressed) break
                            mudanca.consume()
                            escolher(mudanca.position.y)
                        }
                        atual = null
                    }
                }
                .semantics { contentDescription = "Índice por letra" }
                .padding(vertical = 6.dp, horizontal = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letras.forEach { (letra, _) ->
                Text(
                    letra, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 17.sp),
                    color = if (letra == atual) cores.primary else cores.onSurfaceVariant,
                )
            }
        }
    }
}

/** Ocupa também a [margem] dos dois lados, desfazendo o recuo horizontal da lista. */
private fun Modifier.sangrar(margem: androidx.compose.ui.unit.Dp) = layout { medida, limites ->
    val extra = margem.roundToPx() * 2
    val largura = limites.maxWidth + extra
    val colocado = medida.measure(limites.copy(minWidth = largura, maxWidth = largura))
    layout(limites.maxWidth, colocado.height) { colocado.place(-extra / 2, 0) }
}

/** Barra flutuante da seleção: quantos, marcar todos, compartilhar, excluir e tocar os áudios marcados. */
@Composable
private fun BarraSelecao(
    marcados: Int, todosSelecionados: Boolean, audios: Int, compartilhaveis: Int, filaAtiva: Boolean,
    aoTocarASeguir: () -> Unit, aoAdicionarAFila: () -> Unit,
    aoFechar: () -> Unit, aoAlternarTodos: () -> Unit, aoTocar: () -> Unit, aoCompartilhar: () -> Unit, aoExcluir: () -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    Surface(
        Modifier.widthIn(max = LarguraMaxima).fillMaxWidth(), shape = RoundedCornerShape(28.dp),
        color = cores.inverseSurface, contentColor = cores.inverseOnSurface, shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = aoFechar) { Icon(Icons.Outlined.Close, "Encerrar seleção") }
            AnimatedContent(
                marcados, Modifier.weight(1f), label = "contagem-selecao",
                transitionSpec = {
                    val sobe = targetState > initialState
                    (slideInVertically(tween(Movimento.Curta)) { if (sobe) it else -it } + fadeIn(tween(Movimento.Curta)))
                        .togetherWith(slideOutVertically(tween(Movimento.Curta)) { if (sobe) -it else it } + fadeOut(tween(Movimento.Curta)))
                },
            ) { n ->
                Text(
                    if (n == 1) "1 selecionado" else "$n selecionados",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = aoCompartilhar, enabled = compartilhaveis > 0) {
                Icon(Simbolo.Compartilhar, "Compartilhar selecionados", Modifier.alpha(alfaAnimado(compartilhaveis > 0, .38f)))
            }
            IconButton(onClick = aoExcluir) { Icon(Simbolo.Excluir, "Excluir selecionados") }
            // Menos usados no menu: marcar todos e, com uma fila tocando, as ações de fila.
            CompositionLocalProvider(LocalContentColor provides cores.inverseOnSurface) {
                MenuAcoes("Mais ações da seleção", listOfNotNull(
                    ItemMenu(if (todosSelecionados) "Desmarcar todos" else "Selecionar todos", Simbolo.Selecionar, acao = aoAlternarTodos),
                    ItemMenu("Tocar a seguir", Simbolo.TocarASeguir, acao = aoTocarASeguir).takeIf { filaAtiva && audios > 0 },
                    ItemMenu("Adicionar à fila de reprodução", Simbolo.AdicionarFila, acao = aoAdicionarAFila).takeIf { filaAtiva && audios > 0 },
                ), corIcone = cores.inverseOnSurface)
            }
            Spacer(Modifier.width(4.dp))
            FilledIconButton(
                onClick = aoTocar, enabled = audios > 0,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = cores.primary, contentColor = cores.onPrimary,
                    disabledContainerColor = cores.inverseOnSurface.copy(alpha = .12f), disabledContentColor = cores.inverseOnSurface.copy(alpha = .38f),
                ),
            ) { Icon(Simbolo.Reproduzir, if (audios == 1) "Tocar o áudio selecionado" else "Tocar os $audios áudios selecionados") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemDaBiblioteca(
    midia: Midia, imagem: Any?, indisponivel: String?,
    /** Faixa atual do player (tocando ou pausada). */
    atual: Boolean, tocando: Boolean,
    primeiro: Boolean, ultimo: Boolean,
    selecionando: Boolean, selecionado: Boolean,
    aoTocar: () -> Unit, aoSelecionar: () -> Unit, aoSegurar: () -> Unit,
    menu: List<ItemMenu>,
    modifier: Modifier = Modifier,
    novo: Boolean = false,
    termoBusca: String = "",
) {
    val cores = MaterialTheme.colorScheme
    val acessivel = indisponivel == null
    // Selecionado: o item se solta do grupo (cantos todos arredondados) e ganha o tom da marca.
    val destaque by animateFloatAsState(if (selecionado) 1f else 0f, tween(Movimento.Media, easing = Movimento.Entrada), label = "destaque")
    val fundo by animateColorAsState(if (selecionado) cores.primaryContainer else cores.surface, tween(Movimento.Media), label = "fundo-item")
    val escala by animateFloatAsState(if (selecionado) .97f else 1f, Movimento.mola(), label = "escala-item")
    Surface(
        modifier.fillMaxWidth().graphicsLayer { scaleX = escala; scaleY = escala },
        shape = formaSegmento(primeiro, ultimo, destaque), color = fundo,
    ) {
        // Em telas estreitas ou com fonte grande, a linha cede espaço ao título: miniatura menor.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compacto = maxWidth < 340.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Row(
                Modifier.fillMaxWidth()
                    .combinedClickable(
                        onClickLabel = when {
                            selecionando -> if (selecionado) "Desmarcar" else "Marcar"
                            midia.audio -> "Tocar"
                            else -> "Reproduzir no player de vídeo"
                        },
                        onLongClickLabel = "Selecionar",
                        onLongClick = aoSegurar,
                        onClick = if (selecionando) aoSelecionar else aoTocar,
                    )
                    .semantics {
                        if (selecionando) selected = selecionado
                        // Leitor de tela: as ações do menu ⋮ também como ações da linha (o toque longo não aparece bem).
                        customActions = menu.map { item -> CustomAccessibilityAction(item.rotulo) { item.acao(); true } }
                        if (novo) stateDescription = "Novo"
                    }
                    .heightIn(min = 68.dp).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (midia.audio) {
                        // Áudio: capa musical própria, nunca a miniatura do vídeo de origem.
                        Miniatura(null, 0, audio = true, Modifier.size(if (compacto) 44.dp else 48.dp))
                        // A faixa atual troca a nota pelo equalizador, parado quando pausada.
                        androidx.compose.animation.AnimatedVisibility(visible = atual, modifier = Modifier.matchParentSize(), enter = fadeIn(tween(Movimento.Media)), exit = fadeOut(tween(Movimento.Curta))) {
                            Box(Modifier.fillMaxSize().clip(FormaCampo).background(VermelhoMarca), contentAlignment = Alignment.Center) {
                                Equalizador(tocando, Color.White, Modifier.size(20.dp, 18.dp))
                            }
                        }
                    } else {
                        Miniatura(
                            imagem, midia.duracao, audio = false, Modifier.width(if (compacto) 72.dp else 96.dp).aspectRatio(16f / 9),
                            reproduzivel = acessivel && !selecionando,
                        )
                    }
                    // Novo desde a última visita: um ponto no canto da capa, com anel da cor do item.
                    if (novo) {
                        Box(
                            Modifier.align(Alignment.TopStart).offset((-3).dp, (-3).dp).size(12.dp)
                                .clip(FormaCapsula).background(cores.surface).padding(2.dp).clip(FormaCapsula).background(cores.primary),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        realcar(midia.titulo, termoBusca, cores.primary.copy(alpha = .16f)), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall, color = if (atual) cores.primary else cores.onSurface,
                    )
                    val detalhes = semQuebra(listOf(
                        midia.formatoQualidade,
                        duracao(midia.duracao).takeIf { midia.audio && midia.duracao > 0 }.orEmpty(),
                        tamanho(midia.tamanho).takeIf { midia.tamanho > 0 }.orEmpty(),
                    ).filter { it.isNotBlank() }.joinToString(" · "))
                    val origem = midia.origemConhecida
                    Row(
                        // O símbolo da origem não tem texto: o nome vai na leitura de tela.
                        Modifier.clearAndSetSemantics { contentDescription = listOfNotNull(origem?.nome, detalhes).joinToString(", ") },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        origem?.let { IconeOrigem(it, tamanho = 14.dp) }
                        Text(
                            detalhes, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = cores.onSurfaceVariant, maxLines = 2,
                        )
                    }
                    when {
                        !acessivel -> Text("Indisponível", style = MaterialTheme.typography.labelMedium, color = cores.error)
                        atual -> Text(if (tocando) "Tocando agora" else "Pausado", style = MaterialTheme.typography.labelMedium, color = cores.primary)
                    }
                }
                // Em seleção, as ações dão lugar ao marcador; fora dela, reproduzir e o menu ⋮.
                AnimatedContent(
                    selecionando, label = "acoes-item",
                    transitionSpec = {
                        (fadeIn(tween(Movimento.Media)) + scaleIn(tween(Movimento.Media, easing = Movimento.Entrada), initialScale = .8f))
                            .togetherWith(fadeOut(tween(Movimento.Curta)))
                    },
                ) { emSelecao ->
                    if (emSelecao) {
                        Box(Modifier.size(AlvoMinimo), contentAlignment = Alignment.Center) {
                            Crossfade(selecionado, label = "marcador") { marcado ->
                                if (marcado) Icon(Simbolo.Confirmado, null, Modifier.size(26.dp), tint = cores.primary)
                                else Icon(Simbolo.CirculoVazio, null, Modifier.size(26.dp), tint = cores.outline)
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(4.dp))
                            // Mesmo botão para áudio e vídeo: o áudio toca no player do app; o vídeo abre o player do aparelho.
                            FilledTonalIconButton(
                                onClick = aoTocar, enabled = acessivel, modifier = Modifier.size(40.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = cores.primaryContainer, contentColor = cores.onPrimaryContainer,
                                ),
                            ) {
                                if (atual) IconeReproducao(tocando, Modifier.size(20.dp))
                                else Icon(
                                    Simbolo.Reproduzir,
                                    if (midia.audio) "Tocar ${midia.titulo}" else "Reproduzir ${midia.titulo} no player de vídeo",
                                    Modifier.size(22.dp),
                                )
                            }
                            MenuAcoes("Ações de ${midia.titulo}", menu)
                        }
                    }
                }
            }
        }
    }
}

/** O trecho do título que casa com a busca ganha um fundo discreto. */
private fun realcar(titulo: String, termo: String, fundo: Color): AnnotatedString {
    if (termo.isBlank()) return AnnotatedString(titulo)
    val inicio = titulo.indexOf(termo, ignoreCase = true)
    if (inicio < 0) return AnnotatedString(titulo)
    return buildAnnotatedString {
        append(titulo)
        addStyle(SpanStyle(background = fundo), inicio, inicio + termo.length)
    }
}

@Composable
internal fun TituloSecao(titulo: String) {
    Text(titulo, Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
