package com.mediaflow.android.biblioteca

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.transferencias.coresDoCampo
import com.mediaflow.android.ui.AcaoFechar
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.CabecalhoSecao
import com.mediaflow.android.ui.CabecalhoTela
import com.mediaflow.android.ui.Equalizador
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.FormaCartao
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.IconeReproducao
import com.mediaflow.android.ui.ItemMenu
import com.mediaflow.android.ui.LarguraMaxima
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.MensagemVazia
import com.mediaflow.android.ui.MenuAcoes
import com.mediaflow.android.ui.MenuSelecao
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.alfaAnimado
import com.mediaflow.android.ui.duracao
import com.mediaflow.android.ui.formaSegmento
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.surgir
import com.mediaflow.android.ui.tamanho

private enum class Filtro(val rotulo: String) {
    Todos("Todos"), Videos("Vídeos"), Audios("Áudios")
}

private enum class Ordem(val rotulo: String) {
    Recentes("Mais recentes"), Nome("Nome (A–Z)"), Tamanho("Maior tamanho")
}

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
    organizacao: OrganizacaoBiblioteca = OrganizacaoBiblioteca(),
    aoCriarColecao: (List<String>, String) -> Boolean = { _, _ -> false },
    aoMoverColecao: (List<String>, String) -> Boolean = { _, _ -> false },
    aoRenomearColecao: (String, String) -> Boolean = { _, _ -> false },
    aoDesagruparColecao: (String) -> Boolean = { false },
    aoImportar: (() -> Unit)? = null,
) {
    var busca by rememberSaveable { mutableStateOf("") }
    var filtro by rememberSaveable { mutableStateOf(Filtro.Todos) }
    var ordem by rememberSaveable { mutableStateOf(Ordem.Recentes) }
    // Uma biblioteca só: a origem é propriedade de cada mídia, não outro armazenamento.
    var origemFiltro by rememberSaveable { mutableStateOf("") }
    var selecionados by rememberSaveable { mutableStateOf(listOf<String>()) }
    var grupoAberto by rememberSaveable { mutableStateOf<String?>(null) }
    var pedidoAgrupar by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var renomeando by rememberSaveable { mutableStateOf(false) }
    var adicionando by rememberSaveable { mutableStateOf(false) }
    var desagrupando by rememberSaveable { mutableStateOf(false) }
    val tato = lembrarTato()
    val lista = rememberLazyListState()
    val escopo = rememberCoroutineScope()
    val gruposTodos = remember(salvos, organizacao) { organizacao.grupos(salvos).associateBy { it.id } }
    val membros = remember(salvos, organizacao) { salvos.filter { organizacao.grupo(it).isNotBlank() }.groupBy(organizacao::grupo) }
    val grupoAtual = gruposTodos[grupoAberto]
    val salvosContexto = if (grupoAtual == null) salvos else membros[grupoAtual.id].orEmpty()
    fun abrirGrupo(id: String?) {
        grupoAberto = id
        busca = ""
        filtro = Filtro.Todos
        origemFiltro = ""
        selecionados = emptyList()
        lista.requestScrollToItem(0)
    }
    LaunchedEffect(grupoAberto, grupoAtual) {
        if (grupoAberto != null && grupoAtual == null) abrirGrupo(null)
    }
    BackHandler(enabled = grupoAtual != null) { abrirGrupo(null) }

    fun ordenar(itens: List<Midia>) = when (ordem) {
        Ordem.Recentes -> itens.sortedByDescending { it.concluido }
        Ordem.Nome -> itens.sortedBy { it.titulo.lowercase() }
        Ordem.Tamanho -> itens.sortedByDescending { it.tamanho }
    }
    val encontrados = remember(salvosContexto, busca, filtro, ordem, origemFiltro, organizacao) {
        val termo = busca.trim()
        ordenar(salvosContexto.asReversed().filter {
            (it.titulo.contains(termo, ignoreCase = true) || organizacao.colecao(it)?.nome?.contains(termo, ignoreCase = true) == true) &&
                (filtro == Filtro.Todos || it.audio == (filtro == Filtro.Audios)) &&
                (origemFiltro.isEmpty() || if (origemFiltro == "local") it.vinculoRecuperado && it.origemConhecida == null else it.plataforma == origemFiltro)
        })
    }
    val gruposApresentados = remember(encontrados, organizacao, grupoAtual, busca.isBlank()) {
        if (grupoAtual == null && busca.isBlank())
            encontrados.mapNotNull(organizacao::colecao).distinctBy { it.id }
        else emptyList()
    }
    val secoes = remember(encontrados, gruposApresentados, organizacao) {
        secoesBiblioteca(encontrados, organizacao, gruposApresentados.isNotEmpty())
    }
    val videos = secoes.videos
    val todosAudios = secoes.audios
    val audios = remember(encontrados, indisponiveis) { audiosReproduziveis(encontrados, indisponiveis) }
    val filtrando = busca.isNotBlank() || filtro != Filtro.Todos || origemFiltro.isNotEmpty()
    val acompanhar = grupoAtual == null && !filtrando
    val temGrupos = gruposApresentados.isNotEmpty()
    val resultadosPorGrupo = remember(filtrando, temGrupos, encontrados, organizacao) {
        if (filtrando && temGrupos) encontrados.groupBy(organizacao::grupo) else emptyMap()
    }
    val previa = !filtrando
    var videosAbertos by rememberSaveable(grupoAberto, busca, filtro, origemFiltro) { mutableStateOf(false) }
    var audiosAbertos by rememberSaveable(grupoAberto, busca, filtro, origemFiltro) { mutableStateOf(false) }
    val videosExpansiveis = previa && videos.size > ItensNaPrevia + 1
    val audiosExpansiveis = previa && todosAudios.size > ItensNaPrevia + 1
    val recolherVideos = videosExpansiveis && videosAbertos
    val recolherAudios = audiosExpansiveis && audiosAbertos
    val videosVisiveis = remember(videos, previa, videosAbertos) { itensDaSecao(videos, previa, videosAbertos) }
    val audiosVisiveis = remember(todosAudios, previa, audiosAbertos) { itensDaSecao(todosAudios, previa, audiosAbertos) }
    val visiveisAgora = remember(videosVisiveis, audiosVisiveis) { videosVisiveis + audiosVisiveis }
    val elegiveis = remember(secoes) { secoes.videos + secoes.audios }
    val ids = remember(elegiveis) { elegiveis.mapTo(HashSet()) { it.id } }
    val marcados = remember(selecionados, ids) { selecionados.filter { it in ids } }
    val marcadosSet = remember(marcados) { marcados.toHashSet() }
    val selecionando = marcados.isNotEmpty()
    val marcadasMidias = remember(marcadosSet, elegiveis) {
        elegiveis.filter { it.id in marcadosSet }
    }
    LaunchedEffect(ids) { selecionados = selecionados.filter { it in ids } }
    BackHandler(enabled = selecionando) { selecionados = emptyList() }

    fun alternarSelecao(midia: Midia) {
        tato.marcar()
        selecionados = if (midia.id in marcados) marcados - midia.id else marcados + midia.id
    }

    fun alternarSecao(itens: List<Midia>) {
        tato.marcar()
        selecionados = alternarSelecaoSecao(marcados, itens)
    }

    // Mesmas chaves e condições da LazyColumn para os saltos de seção e de letra.
    val chavesOrdem = remember(gruposApresentados, filtrando, encontrados.isEmpty(), videosVisiveis, audiosVisiveis, videosExpansiveis, audiosExpansiveis) {
        buildList {
            add("cabecalho")
            add("filtros")
            if (filtrando) add("contagem")
            if (encontrados.isEmpty()) add("vazio")
            if (gruposApresentados.isNotEmpty()) {
                add("agrupamentos")
                gruposApresentados.forEach { add("colecao-${it.id}") }
            }
            if (videosVisiveis.isNotEmpty()) {
                add("videos")
                videosVisiveis.forEach { add(it.id) }
                if (videosExpansiveis) add("videos-mais")
            }
            if (audiosVisiveis.isNotEmpty()) {
                add("audios")
                audiosVisiveis.forEach { add(it.id) }
                if (audiosExpansiveis) add("audios-mais")
            }
        }
    }
    val indicesDaLista = remember(chavesOrdem) { chavesOrdem.withIndex().associate { it.value to it.index } }
    var alturaFiltros by remember { mutableIntStateOf(0) }
    var alturaLinhaFiltros by remember { mutableIntStateOf(0) }
    fun irAbaixoDosFiltros(indice: Int) {
        lista.requestScrollToItem(indice, -alturaFiltros)
    }
    fun ancorarAoRecolher(chave: String, outraSecaoAberta: Boolean) {
        val indice = indicesDaLista[chave] ?: return
        // Ao fechar a última seção, a linha de recolher sai da barra fixa.
        val altura = if (outraSecaoAberta) alturaFiltros else alturaLinhaFiltros
        lista.requestScrollToItem(indice, -altura)
    }
    fun alternarVideos() {
        if (videosAbertos) ancorarAoRecolher("videos", recolherAudios)
        videosAbertos = !videosAbertos
    }
    fun alternarAudios() {
        if (audiosAbertos) ancorarAoRecolher("audios", recolherVideos)
        audiosAbertos = !audiosAbertos
    }

    // Ids na ordem da tela, para a seleção por arraste.
    val idsNaTela = remember(visiveisAgora) { visiveisAgora.map { it.id } }
    val termo = busca.trim()

    fun linhas(itens: List<Midia>, temRodape: Boolean, escopoLista: LazyListScope) = with(escopoLista) {
        itemsIndexed(itens, key = { _, item -> item.id }, contentType = { _, item -> if (item.audio) "audio" else "video" }) { i, midia ->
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
                midia, imagemDaLinha(midia, imagem), indisponiveis[midia.id], atual, atual && reproduzindo,
                primeiro = i == 0, ultimo = i == itens.lastIndex && !temRodape,
                selecionando = selecionando, selecionado = midia.id in marcadosSet,
                aoTocar = tocarEste,
                aoSelecionar = { alternarSelecao(midia) },
                aoSegurar = {
                    if (midia.id !in marcadosSet) {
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
                    ItemMenu("Adicionar à coleção", Simbolo.Pasta) { pedidoAgrupar = listOf(midia.id) },
                    ItemMenu("Remover do agrupamento", Simbolo.Camadas) {
                        aoMoverColecao(listOf(midia.id), "")
                    }.takeIf { organizacao.grupo(midia).isNotBlank() },
                    ItemMenu("Compartilhar", Simbolo.Compartilhar) { aoCompartilhar(listOf(midia)) }.takeIf { acessivel },
                    ItemMenu("Abrir local do arquivo", Simbolo.Pasta) { aoAbrirLocal(midia) }.takeIf { acessivel },
                    ItemMenu("Informações do arquivo", Simbolo.Info) { aoDetalhar(midia) },
                    ItemMenu("Exportar para pasta…", Simbolo.Baixar) { aoExportar(midia) }.takeIf { acessivel },
                    ItemMenu(
                        if (midia.vinculoRecuperado) "Remover vínculo da biblioteca" else "Excluir arquivo",
                        Simbolo.Excluir, destrutivo = true,
                    ) { aoExcluir(listOf(midia)) },
                ),
                modifier = Modifier.padding(bottom = if (i == itens.lastIndex && !temRodape) 4.dp else 2.dp),
            )
        }
    }

    // Seleção por arraste (como no Google Fotos): depois do toque longo, arrastar marca a faixa entre o
    // item de partida e o que está sob o dedo; perto das bordas, a lista rola sozinha.
    val idsAtuais by rememberUpdatedState(idsNaTela)
    val indicesNaSelecao by rememberUpdatedState(remember(idsNaTela) { idsNaTela.withIndex().associate { it.value to it.index } })
    var autoRolagem by remember { mutableFloatStateOf(0f) }
    var ultimoY by remember { mutableFloatStateOf(0f) }
    var ancora by remember { mutableIntStateOf(-1) }
    var ultimoAlvo by remember { mutableIntStateOf(-1) }
    var base by remember { mutableStateOf(emptySet<String>()) }
    fun idEm(y: Float): String? = lista.layoutInfo.visibleItemsInfo
        .firstOrNull { y >= it.offset && y < it.offset + it.size }?.key?.let { it as? String }?.takeIf { it in indicesNaSelecao }
    fun aplicarFaixa(y: Float) {
        val id = idEm(y) ?: return
        val i = indicesNaSelecao[id] ?: return
        if (ancora !in idsAtuais.indices || i == ultimoAlvo) return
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
    val arrastarParaSelecionar = Modifier.pointerInput(idsNaTela) {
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
            ancora = indicesNaSelecao[id] ?: return@awaitEachGesture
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

    val densidade = LocalDensity.current
    var alturaSelecao by remember { mutableStateOf(96.dp) }
    val folgaTopo = if (chavesOrdem.size > 9) 48.dp else 0.dp
    Box(Modifier.fillMaxSize()) {
        val inferior by animateDpAsState(
            if (selecionando) alturaSelecao + 24.dp else Margem,
            tween(Movimento.Media), label = "espaco-selecao",
        )
        LazyColumn(
            Modifier.fillMaxSize().then(arrastarParaSelecionar), state = lista,
            contentPadding = PaddingValues(start = Margem, end = Margem, top = 8.dp, bottom = inferior + folgaTopo),
        ) {
            item("cabecalho") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (grupoAtual != null) IconButton(onClick = { abrirGrupo(null) }) {
                            Icon(Simbolo.Voltar, "Voltar à biblioteca")
                        }
                        Box(Modifier.weight(1f)) {
                            CabecalhoTela(grupoAtual?.nome ?: "Biblioteca", remember(salvosContexto) { resumirBiblioteca(salvosContexto) })
                        }
                        if (grupoAtual == null) {
                            FilledTonalIconButton(
                                onClick = { aoAbrirLocal(null) },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) { Icon(Simbolo.Pasta, "Abrir pasta de downloads", Modifier.size(20.dp)) }
                        } else MenuAcoes("Ações do agrupamento", listOf(
                            ItemMenu("Renomear", Simbolo.Pasta) { renomeando = true },
                            ItemMenu("Adicionar arquivos", Simbolo.AdicionarFila) { adicionando = true },
                            ItemMenu("Selecionar resultados do agrupamento", Simbolo.Selecionar) { selecionados = elegiveis.map { it.id } },
                            ItemMenu("Desagrupar", Simbolo.Camadas) { desagrupando = true },
                            ItemMenu(rotuloExclusao(salvosContexto), Simbolo.Excluir, destrutivo = true) { aoExcluir(salvosContexto) },
                        ))
                    }
                    if (grupoAtual == null && salvos.isNotEmpty() && aoImportar != null && !selecionando) {
                        TextButton(onClick = aoImportar) {
                            Icon(Simbolo.AdicionarFila, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Importar mídias")
                        }
                    }
                    val rotulo = rotuloReproducao(encontrados, audios, filtrando)
                    if (rotulo != null && !selecionando) {
                        Button(
                            onClick = { aoTocarAudios(audios, 0, acompanhar) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Simbolo.Reproduzir, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(rotulo, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    if (grupoAtual != null && encontrados.isNotEmpty() && !selecionando) {
                        val detalhe = when {
                            encontrados.none { it.audio } -> "Este agrupamento contém vídeos. Abra cada vídeo para reproduzir."
                            audios.isEmpty() -> "Não há áudios acessíveis neste resultado."
                            encontrados.any { !it.audio } -> "A reprodução contínua inclui apenas os áudios disponíveis."
                            else -> null
                        }
                        detalhe?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    OutlinedTextField(
                        value = busca, onValueChange = { selecionados = emptyList(); busca = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (grupoAtual == null) "Buscar na biblioteca…" else "Buscar neste agrupamento…", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = if (busca.isNotBlank()) ({ AcaoFechar("Limpar busca") { selecionados = emptyList(); busca = "" } }) else null,
                        singleLine = true, shape = FormaCapsula, colors = coresDoCampo(), textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            stickyHeader("filtros") {
                val solto by remember { derivedStateOf { lista.firstVisibleItemIndex > 0 } }
                BarraFiltros(
                    filtro, { selecionados = emptyList(); filtro = it }, origemFiltro, { selecionados = emptyList(); origemFiltro = it },
                    ordem, { selecionados = emptyList(); ordem = it }, elevada = solto,
                    modifier = Modifier.onSizeChanged { alturaFiltros = it.height },
                    aoMedirLinhaFiltros = { alturaLinhaFiltros = it },
                    aoRecolherVideos = if (recolherVideos) ::alternarVideos else null,
                    aoRecolherAudios = if (recolherAudios) ::alternarAudios else null,
                )
            }
            if (filtrando) {
                item("contagem") {
                    Text(
                        buildString {
                            append(if (encontrados.size == 1) "1 resultado" else "${encontrados.size} resultados")
                            if (origemFiltro.isNotEmpty()) {
                                val nomeOrigem = if (origemFiltro == "local") "Arquivos locais" else Origem.porId(origemFiltro)?.nome.orEmpty()
                                if (nomeOrigem.isNotBlank()) append(" · $nomeOrigem")
                            }
                        },
                        Modifier.padding(bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (encontrados.isEmpty()) {
                item("vazio") {
                    Box(Modifier.padding(top = 8.dp).surgir()) {
                        if (salvos.isEmpty()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                MensagemVazia(
                                    "Biblioteca vazia",
                                    "Importe vídeos e áudios que já estão no aparelho.",
                                    Simbolo.Pasta,
                                    if (aoImportar != null) "Importar mídias" else "Consultar mídia",
                                    aoImportar ?: aoConsultar,
                                )
                                if (aoImportar != null) TextButton(onClick = aoConsultar) { Text("Consultar mídia") }
                            }
                        } else {
                            MensagemVazia("Nenhum arquivo encontrado", "Tente buscar outro nome ou mudar o filtro.", Icons.Outlined.Search)
                        }
                    }
                }
            }
            if (gruposApresentados.isNotEmpty()) {
                item("agrupamentos") {
                    CabecalhoSecao("Agrupamentos", Modifier.padding(top = 4.dp, bottom = 4.dp), icone = Simbolo.Camadas, contagem = gruposApresentados.size)
                }
                itemsIndexed(gruposApresentados, key = { _, c -> "colecao-${c.id}" }, contentType = { _, _ -> "colecao" }) { _, c ->
                    val resultados = (if (filtrando) resultadosPorGrupo else membros)[c.id].orEmpty()
                    val faixas = remember(resultados, indisponiveis, ordem) { audiosReproduziveis(ordenar(resultados.asReversed()), indisponiveis) }
                    CartaoColecao(c, resultados, { abrirGrupo(c.id) },
                        if (faixas.isNotEmpty() && !selecionando) ({ aoTocarAudios(faixas, 0, false) }) else null)
                }
            }
            if (videos.isNotEmpty()) {
                item("videos") {
                    CabecalhoSecao(if (grupoAtual == null && temGrupos) "Vídeos avulsos" else "Vídeos", Modifier.padding(top = 4.dp, bottom = 4.dp), icone = Simbolo.Filme, contagem = videos.size) {
                        SelecionarSecao("vídeos", videos, marcadosSet) { alternarSecao(videos) }
                    }
                }
                linhas(videosVisiveis, videosExpansiveis, this)
                if (videosExpansiveis) item("videos-mais", contentType = "ver-todos") {
                    VerTodos(
                        if (videosAbertos) "Recolher vídeos" else "Ver todos os ${videos.size} vídeos",
                        videosAbertos, ::alternarVideos,
                    )
                }
            }
            if (todosAudios.isNotEmpty()) {
                item("audios") {
                    Column(Modifier.padding(top = if (videos.isNotEmpty()) 16.dp else 4.dp, bottom = 4.dp)) {
                        CabecalhoSecao(if (grupoAtual == null && temGrupos) "Áudios avulsos" else "Áudios", icone = Simbolo.Nota, contagem = todosAudios.size) {
                            Column(horizontalAlignment = Alignment.End) {
                                SelecionarSecao("áudios", todosAudios, marcadosSet) { alternarSecao(todosAudios) }
                                // Na seleção, a reprodução fica a cargo da barra flutuante.
                                androidx.compose.animation.AnimatedVisibility(filtrando && audios.isNotEmpty() && !selecionando, enter = fadeIn(), exit = fadeOut()) {
                                    FilledTonalButton(
                                        onClick = { aoTocarAudios(audios, 0, false) },
                                        modifier = Modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                    ) {
                                        Icon(Simbolo.Reproduzir, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Reproduzir resultados")
                                    }
                                }
                            }
                        }
                        if (filtrando && audios.isNotEmpty()) {
                            Text(
                                "Reproduzir resultados segue a busca e os filtros atuais.",
                                Modifier.padding(bottom = 6.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                linhas(audiosVisiveis, audiosExpansiveis, this)
                if (audiosExpansiveis) item("audios-mais", contentType = "ver-todos") {
                    VerTodos(
                        if (audiosAbertos) "Recolher áudios" else "Ver todos os ${todosAudios.size} áudios",
                        audiosAbertos, ::alternarAudios,
                    )
                }
            }
        }

        // Índice de letras na ordem por nome, com listas longas: tocar ou arrastar leva à letra.
        if (ordem == Ordem.Nome && idsNaTela.size >= 20 && (!temGrupos || busca.isNotBlank())) {
            val letras = remember(visiveisAgora, indicesDaLista) {
                visiveisAgora.distinctBy { inicial(it.titulo) }
                    .mapNotNull { midia -> indicesDaLista[midia.id]?.let { inicial(midia.titulo) to it } }
            }
            IndiceLetras(letras, Modifier.align(Alignment.CenterEnd).padding(bottom = inferior / 2), ::irAbaixoDosFiltros)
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
            val audiosMarcados = marcadasMidias.filter { it.audio && it.id !in indisponiveis }
            val acessiveis = marcadasMidias.filter { it.id !in indisponiveis }
            BarraSelecao(
                ultimas.size, todosSelecionados = elegiveis.isNotEmpty() && elegiveis.all { it.id in marcadosSet },
                audios = audiosMarcados.size, compartilhaveis = acessiveis.size, filaAtiva = filaAtiva,
                aoTocarASeguir = { aoTocarASeguir(audiosMarcados); selecionados = emptyList() },
                aoAdicionarAFila = { aoAdicionarAFila(audiosMarcados); selecionados = emptyList() },
                aoFechar = { selecionados = emptyList() },
                aoAlternarTodos = if (grupoAtual != null) ({
                    selecionados = alternarSelecaoSecao(marcados, elegiveis)
                }) else null,
                aoAgrupar = { pedidoAgrupar = marcadasMidias.map { it.id } },
                aoRetirar = if (marcadasMidias.any { organizacao.grupo(it).isNotBlank() }) ({
                    if (aoMoverColecao(marcadasMidias.map { it.id }, "")) selecionados = emptyList()
                }) else null,
                aoTocar = {
                    aoTocarAudios(audiosMarcados, 0, false)
                    selecionados = emptyList()
                },
                aoCompartilhar = { aoCompartilhar(acessiveis) },
                aoExcluir = { if (marcadasMidias.isNotEmpty()) aoExcluir(marcadasMidias) },
                rotuloExcluir = rotuloExclusao(ultimas),
                modifier = Modifier.onSizeChanged { alturaSelecao = with(densidade) { it.height.toDp() } },
            )
        }
    }
    pedidoAgrupar?.let { pedidos ->
        EscolherColecaoDialogo(pedidos.size, gruposTodos.values.toList(), membros,
            aoCriar = { nome -> aoCriarColecao(pedidos, nome).also { if (it) { pedidoAgrupar = null; selecionados = emptyList() } } },
            aoMover = { destino -> aoMoverColecao(pedidos, destino).also { if (it) { pedidoAgrupar = null; selecionados = emptyList() } } },
            aoFechar = { pedidoAgrupar = null })
    }
    if (grupoAtual != null && renomeando) NomeColecaoDialogo(grupoAtual.nome,
        { nome -> if (aoRenomearColecao(grupoAtual.id, nome)) renomeando = false },
        { renomeando = false })
    if (grupoAtual != null && adicionando) AdicionarAColecaoDialogo(
        grupoAtual.nome, salvos.filter { organizacao.grupo(it) != grupoAtual.id },
        { pedidos -> if (aoMoverColecao(pedidos, grupoAtual.id)) adicionando = false },
        { adicionando = false })
    if (grupoAtual != null && desagrupando) AlertDialog(
        onDismissRequest = { desagrupando = false },
        title = { Text("Desagrupar ${grupoAtual.nome}?") },
        text = { Text("Os arquivos continuarão na biblioteca, sem agrupamento.") },
        confirmButton = { TextButton(onClick = { if (aoDesagruparColecao(grupoAtual.id)) { desagrupando = false; abrirGrupo(null) } }) { Text("Desagrupar") } },
        dismissButton = { TextButton(onClick = { desagrupando = false }) { Text("Voltar") } },
    )
}

@Composable
private fun CartaoColecao(
    colecao: ColecaoBiblioteca, itens: List<Midia>, aoAbrir: () -> Unit,
    aoTocar: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    val cores = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth().padding(bottom = 4.dp), color = cores.surface, shape = FormaCartao) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = aoAbrir, modifier = Modifier.weight(1f).semantics { contentDescription = "Abrir agrupamento ${colecao.nome}" }, color = cores.surface) {
                Row(
                    Modifier.heightIn(min = 64.dp).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(if (colecao.automatica) Simbolo.Camadas else Simbolo.Pasta, null, Modifier.size(20.dp), tint = cores.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(colecao.nome, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val resumo = remember(itens) { resumirBiblioteca(itens) }
                        Text("${if (colecao.automatica) "Playlist" else "Coleção"} · $resumo",
                            style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                    }
                    Icon(Simbolo.Avancar, null, Modifier.size(18.dp), tint = cores.onSurfaceVariant)
                }
            }
            if (aoTocar != null) IconButton(onClick = aoTocar) {
                Icon(Simbolo.Reproduzir, "Reproduzir áudios disponíveis de ${colecao.nome}", tint = cores.primary)
            }
        }
    }
}

private fun rotuloExclusao(itens: List<Midia>): String = when {
    itens.all { it.vinculoRecuperado } -> "Remover vínculos da biblioteca"
    itens.any { it.vinculoRecuperado } -> "Excluir arquivos e remover vínculos"
    else -> "Excluir arquivos"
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

@Composable
private fun SelecionarSecao(tipo: String, itens: List<Midia>, selecionados: Set<String>, aoAlternar: () -> Unit) {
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

/** Último segmento da seção, na prévia ou na lista completa. */
@Composable
private fun VerTodos(rotulo: String, aberta: Boolean, aoClicar: () -> Unit) {
    Surface(
        onClick = aoClicar, modifier = Modifier.fillMaxWidth(), shape = formaSegmento(primeiro = false, ultimo = true),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(if (aberta) Simbolo.Recolher else Simbolo.Expandir, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * Linha rolável de filtros e ação de recolher quando há seção expandida.
 * A barra fica presa ao topo e ganha sombra quando o conteúdo passa por baixo.
 */
@Composable
private fun BarraFiltros(
    filtro: Filtro, aoFiltro: (Filtro) -> Unit,
    origem: String, aoOrigem: (String) -> Unit,
    ordem: Ordem, aoOrdem: (Ordem) -> Unit,
    elevada: Boolean,
    aoMedirLinhaFiltros: (Int) -> Unit,
    modifier: Modifier = Modifier,
    aoRecolherVideos: (() -> Unit)? = null,
    aoRecolherAudios: (() -> Unit)? = null,
) {
    val cores = MaterialTheme.colorScheme
    val sombra by animateDpAsState(if (elevada) 3.dp else 0.dp, tween(Movimento.Curta), label = "sombra-filtros")
    // A barra vai de borda a borda da tela, apesar da margem da lista: os chips rolam por baixo das bordas.
    Surface(modifier.sangrar(Margem), color = cores.background, shadowElevation = sombra) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).onSizeChanged { aoMedirLinhaFiltros(it.height) }
                    .horizontalScroll(rememberScrollState()).selectableGroup()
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
                fun rotuloOrigem(id: String) = when (id) {
                    "" -> "Todas as origens"
                    "local" -> "Arquivos locais"
                    else -> Origem.porId(id)?.nome.orEmpty()
                }
                MenuSelecao(
                    rotuloOrigem(origem), "Filtrar por origem", listOf("") + Origem.entries.map { it.id } + "local",
                    ::rotuloOrigem, aoOrigem,
                    icone = { item ->
                        val plataforma = Origem.porId(item)
                        if (plataforma != null) IconeOrigem(plataforma, tamanho = 18.dp)
                        else Icon(if (item == "local") Simbolo.Pasta else Simbolo.Camadas, null, Modifier.size(18.dp))
                    },
                )
                MenuSelecao(ordem.rotulo, "Ordenar biblioteca", Ordem.entries, { it.rotulo }, aoOrdem)
            }
            if (aoRecolherVideos != null || aoRecolherAudios != null) {
                AcaoRecolherSecoes(
                    aoRecolherVideos, aoRecolherAudios,
                    Modifier.align(Alignment.CenterHorizontally).padding(horizontal = Margem),
                )
            }
        }
    }
}

@Composable
private fun AcaoRecolherSecoes(
    aoRecolherVideos: (() -> Unit)?, aoRecolherAudios: (() -> Unit)?, modifier: Modifier,
) {
    val ambasAbertas = aoRecolherVideos != null && aoRecolherAudios != null
    var menuAberto by remember(ambasAbertas) { mutableStateOf(false) }
    val rotulo = when {
        ambasAbertas -> "Recolher"
        aoRecolherVideos != null -> "Recolher vídeos"
        else -> "Recolher áudios"
    }
    Box(modifier) {
        TextButton(
            onClick = {
                if (ambasAbertas) menuAberto = true
                else (aoRecolherVideos ?: aoRecolherAudios)?.invoke()
            },
            modifier = Modifier.heightIn(min = AlvoMinimo),
        ) {
            Icon(if (ambasAbertas) Simbolo.Expandir else Simbolo.Recolher, null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(rotulo)
        }
        if (aoRecolherVideos != null && aoRecolherAudios != null) {
            DropdownMenu(
                expanded = menuAberto, onDismissRequest = { menuAberto = false },
                shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp,
            ) {
                DropdownMenuItem(
                    text = { Text("Recolher vídeos") },
                    leadingIcon = { Icon(Simbolo.Filme, null, Modifier.size(20.dp)) },
                    onClick = { menuAberto = false; aoRecolherVideos() },
                )
                DropdownMenuItem(
                    text = { Text("Recolher áudios") },
                    leadingIcon = { Icon(Simbolo.Nota, null, Modifier.size(20.dp)) },
                    onClick = { menuAberto = false; aoRecolherAudios() },
                )
            }
        }
    }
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
    aoFechar: () -> Unit, aoAlternarTodos: (() -> Unit)?, aoTocar: () -> Unit, aoCompartilhar: () -> Unit, aoExcluir: () -> Unit,
    aoAgrupar: () -> Unit, aoRetirar: (() -> Unit)?,
    rotuloExcluir: String,
    modifier: Modifier = Modifier,
) {
    val cores = MaterialTheme.colorScheme
    Surface(
        modifier.widthIn(max = LarguraMaxima).fillMaxWidth(), shape = RoundedCornerShape(28.dp),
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
                    "$n",
                    Modifier.clearAndSetSemantics { contentDescription = if (n == 1) "1 selecionado" else "$n selecionados" },
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                )
            }
            IconButton(onClick = aoCompartilhar, enabled = compartilhaveis > 0) {
                Icon(Simbolo.Compartilhar, "Compartilhar selecionados", Modifier.alpha(alfaAnimado(compartilhaveis > 0, .38f)))
            }
            IconButton(onClick = aoExcluir) { Icon(Simbolo.Excluir, rotuloExcluir) }
            // Menos usados no menu: marcar todos e, com uma fila tocando, as ações de fila.
            CompositionLocalProvider(LocalContentColor provides cores.inverseOnSurface) {
                MenuAcoes("Mais ações da seleção", listOfNotNull(
                    aoAlternarTodos?.let { ItemMenu(if (todosSelecionados) "Desmarcar todos" else "Selecionar todos os resultados do agrupamento", Simbolo.Selecionar, acao = it) },
                    ItemMenu("Adicionar à coleção", Simbolo.Pasta, acao = aoAgrupar),
                    aoRetirar?.let { ItemMenu("Retirar do agrupamento", Simbolo.Camadas, acao = it) },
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
                    val local = origem == null && midia.vinculoRecuperado
                    Row(
                        // O símbolo da origem não tem texto: o nome vai na leitura de tela.
                        Modifier.clearAndSetSemantics { contentDescription = listOfNotNull(origem?.nome ?: "Arquivo local".takeIf { local }, detalhes).joinToString(", ") },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (origem != null) IconeOrigem(origem, tamanho = 14.dp)
                        else if (local) Icon(Simbolo.Pasta, null, Modifier.size(14.dp), tint = cores.onSurfaceVariant)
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
