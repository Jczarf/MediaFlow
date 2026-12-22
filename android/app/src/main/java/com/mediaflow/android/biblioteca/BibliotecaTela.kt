package com.mediaflow.android.biblioteca

import com.mediaflow.android.ui.lugarNaLista
import com.mediaflow.android.ui.RecolherTecladoAoRolar
import com.mediaflow.android.ui.rememberTopo
import com.mediaflow.android.ui.parteDoTopo
import com.mediaflow.android.ui.faixaDoRelogio
import com.mediaflow.android.ui.alturaDoRelogio
import com.mediaflow.android.ui.IconesDoRelogio
import kotlinx.coroutines.CancellationException
import com.mediaflow.android.ui.entre
import com.mediaflow.android.ui.RecorteDaPassagem
import com.mediaflow.android.ui.Passagem
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import com.mediaflow.android.ui.JanelaDaLista
import com.mediaflow.android.ui.LinhaDeAcao
import com.mediaflow.android.ui.Tela
import com.mediaflow.android.ui.Vazio
import com.mediaflow.android.ui.FolhaDeConfirmacao
import com.mediaflow.android.ui.AtenderVoltaAoTopo
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.selection.selectable
import com.mediaflow.android.ui.pressionavel
import com.mediaflow.android.ui.SetaDeAbrir
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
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
import com.mediaflow.android.ui.AcaoFechar
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.CabecalhoSecao
import com.mediaflow.android.ui.Equalizador
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.ItemMenu
import com.mediaflow.android.ui.LocalFolga
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.MenuAcoes
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.MosaicoDeCapas
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.alfaAnimado
import com.mediaflow.android.ui.abaEscolhida
import com.mediaflow.android.ui.doca
import com.mediaflow.android.ui.duracao
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.FimDeBloco
import com.mediaflow.android.ui.FolhaDeAcoes
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.InicioDeBloco
import com.mediaflow.android.ui.LocalLargura
import com.mediaflow.android.ui.LocalSangria
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.sangrar
import com.mediaflow.android.ui.tomDaCapa
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.FormaCapa
import com.mediaflow.android.ui.surgir
import com.mediaflow.android.ui.tamanho
import com.mediaflow.android.ui.tamanhoDaJanela

private enum class Filtro(val rotulo: String, val audio: Boolean?) {
    Todos("Todos", null), Videos("Vídeos", false), Audios("Áudios", true)
}

private val Saida.simbolo get() = when (this) {
    Saida.TirarFiltros -> Simbolo.Biblioteca
    Saida.LimparBusca -> Simbolo.Fechar
    Saida.BuscarEmTudo -> Simbolo.Buscar
    Saida.AdicionarArquivos -> Simbolo.Agrupar
    Saida.Importar -> Simbolo.Pasta
    Saida.Baixar -> Simbolo.Baixar
}

private enum class Ordem(val rotulo: String) {
    Recentes("Mais recentes"), Nome("Nome (A–Z)"), Tamanho("Maior tamanho")
}

/**
 * Biblioteca: busca, filtros presos ao topo ao rolar, vídeos em grade de
 * capas e áudios em lista. Tocar num item reproduz (áudio no player do app, vídeo no player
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
    navegacaoAtiva: Boolean = true,
    /** A primeira linha da página e os avisos gerais: rolam com ela. */
    topo: @Composable () -> Unit = {},
    /** Esta é a página à vista: a cor do relógio segue o topo dela. */
    ativa: Boolean = true,
) {
    val buscaRaiz = rememberSaveable { mutableStateOf("") }
    val filtroRaiz = rememberSaveable { mutableStateOf(Filtro.Todos) }
    val ordemRaiz = rememberSaveable { mutableStateOf(Ordem.Recentes) }
    val origemRaiz = rememberSaveable { mutableStateOf("") }
    val buscaGrupo = rememberSaveable { mutableStateOf("") }
    val filtroGrupo = rememberSaveable { mutableStateOf(Filtro.Todos) }
    val ordemGrupo = rememberSaveable { mutableStateOf(Ordem.Recentes) }
    val origemGrupo = rememberSaveable { mutableStateOf("") }
    var selecionados by rememberSaveable { mutableStateOf(listOf<String>()) }
    var grupoAberto by rememberSaveable { mutableStateOf<String?>(null) }
    var pedidoAgrupar by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var renomeando by rememberSaveable { mutableStateOf(false) }
    var adicionando by rememberSaveable { mutableStateOf(false) }
    var desagrupando by rememberSaveable { mutableStateOf(false) }
    val tato = lembrarTato()
    val listaRaiz = rememberLazyListState(cacheWindow = JanelaDaLista)
    val listaGrupo = rememberLazyListState(cacheWindow = JanelaDaLista)
    val escopo = rememberCoroutineScope()
    val gruposTodos = remember(salvos, organizacao) { organizacao.grupos(salvos).associateBy { it.id } }
    val membros = remember(salvos, organizacao) { salvos.filter { organizacao.grupo(it).isNotBlank() }.groupBy(organizacao::grupo) }
    val grupoAtual = gruposTodos[grupoAberto]
    val naRaiz = grupoAtual == null
    // Cada visão mantém a própria busca, filtros e posição da lista.
    var busca by (if (naRaiz) buscaRaiz else buscaGrupo)
    var filtro by (if (naRaiz) filtroRaiz else filtroGrupo)
    var ordem by (if (naRaiz) ordemRaiz else ordemGrupo)
    var origemFiltro by (if (naRaiz) origemRaiz else origemGrupo)
    val lista = if (naRaiz) listaRaiz else listaGrupo
    val salvosContexto = if (grupoAtual == null) salvos else membros[grupoAtual.id].orEmpty()
    // A coleção se abre a partir do próprio cartão e volta para ele.
    val abertura = remember { AberturaDaColecao() }
    fun trocarGrupo(id: String?) {
        if (id != null) {
            buscaGrupo.value = ""
            filtroGrupo.value = Filtro.Todos
            origemGrupo.value = ""
            ordemGrupo.value = ordemRaiz.value
            listaGrupo.requestScrollToItem(0)
        }
        grupoAberto = id
        selecionados = emptyList()
    }
    fun abrirGrupo(id: String?) {
        val area = abertura.areas[id ?: grupoAberto]
        if (area == null || !navegacaoAtiva) trocarGrupo(id) else abertura.passar(escopo, area, abrindo = id != null) { trocarGrupo(id) }
    }
    LaunchedEffect(grupoAberto, grupoAtual) {
        if (grupoAberto != null && grupoAtual == null) trocarGrupo(null)
    }
    BackHandler(enabled = navegacaoAtiva && grupoAtual != null) { abrirGrupo(null) }

    fun ordenar(itens: List<Midia>) = when (ordem) {
        Ordem.Recentes -> itens.sortedByDescending { it.concluido }
        Ordem.Nome -> itens.sortedBy { semAcento(it.titulo.trim()) }
        Ordem.Tamanho -> itens.sortedByDescending { it.tamanho }
    }
    // Linhas e reprodução global seguem só o título; agrupamentos correspondentes vêm à parte, em cartões.
    val resultado = remember(salvosContexto, busca, filtro, ordem, origemFiltro, organizacao, grupoAtual != null) {
        buscarBiblioteca(ordenar(salvosContexto.asReversed()), organizacao, busca, filtro.audio, origemFiltro, grupoAtual != null)
    }
    val encontrados = resultado.midias
    val gruposApresentados = resultado.grupos
    val secoes = remember(resultado, organizacao) {
        secoesBiblioteca(encontrados, organizacao, resultado.ocultarAgrupados)
    }
    val videos = secoes.videos
    val todosAudios = secoes.audios
    val audios = remember(encontrados, indisponiveis) { audiosReproduziveis(encontrados, indisponiveis) }
    val origensPresentes = remember(salvosContexto) { contarOrigens(salvosContexto) }
    val filtrando = busca.isNotBlank() || filtro != Filtro.Todos || origemFiltro.isNotEmpty()
    val acompanhar = grupoAtual == null && !filtrando
    val temGrupos = gruposApresentados.isNotEmpty()
    val resultadosPorGrupo = if (filtrando && temGrupos) resultado.membrosPorGrupo else emptyMap()
    val semResultados = encontrados.isEmpty() && gruposApresentados.isEmpty()
    val previa = !filtrando
    val videosRaiz = rememberSaveable(buscaRaiz.value, filtroRaiz.value, origemRaiz.value) { mutableStateOf(false) }
    val audiosRaiz = rememberSaveable(buscaRaiz.value, filtroRaiz.value, origemRaiz.value) { mutableStateOf(false) }
    val videosGrupo = rememberSaveable(grupoAberto, buscaGrupo.value, filtroGrupo.value, origemGrupo.value) { mutableStateOf(false) }
    val audiosGrupo = rememberSaveable(grupoAberto, buscaGrupo.value, filtroGrupo.value, origemGrupo.value) { mutableStateOf(false) }
    var videosAbertos by (if (naRaiz) videosRaiz else videosGrupo)
    var audiosAbertos by (if (naRaiz) audiosRaiz else audiosGrupo)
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
    BackHandler(enabled = navegacaoAtiva && selecionando) { selecionados = emptyList() }

    fun alternarSelecao(midia: Midia) {
        tato.marcar()
        selecionados = if (midia.id in marcados) marcados - midia.id else marcados + midia.id
    }

    fun alternarSecao(itens: List<Midia>) {
        tato.marcar()
        selecionados = alternarSelecaoSecao(marcados, itens)
    }

    // Quantas capas cabem lado a lado. Com pouca largura, uma por linha.
    val larguraTela = tamanhoDaJanela().width.value.toInt().let { if (it >= 600) minOf(it - 108, 1080) else it }
    val colunas = if (larguraTela < 340) 1 else (larguraTela / 205).coerceIn(2, 5)
    val colunasAudio = if (larguraTela >= 700) 2 else 1
    val colunasGrupo = when {
        gruposApresentados.size < 2 || colunas == 1 -> 1
        larguraTela >= 600 -> 3
        else -> 2
    }
    val linhasDeGrupo = remember(gruposApresentados, colunasGrupo) { gruposApresentados.chunked(colunasGrupo) }
    val linhasDeVideo = remember(videosVisiveis, colunas) { videosVisiveis.chunked(colunas) }
    val linhasDeAudio = remember(audiosVisiveis, colunasAudio) { audiosVisiveis.chunked(colunasAudio) }

    // Mesmas chaves e condições da LazyColumn para os saltos de seção e de letra.
    val mostrarContagem = filtrando && !semResultados && (temGrupos || origemFiltro.isNotEmpty() ||
        (videos.isNotEmpty() && todosAudios.isNotEmpty()))
    val chavesOrdem = remember(linhasDeGrupo, mostrarContagem, semResultados, linhasDeVideo, linhasDeAudio, videosExpansiveis, audiosExpansiveis) {
        buildList {
            add("cabecalho")
            if (mostrarContagem) add("contagem")
            if (semResultados) add("vazio")
            if (gruposApresentados.isNotEmpty()) {
                add("agrupamentos")
                linhasDeGrupo.forEach { add("colecao-${it.first().id}") }
            }
            if (videosVisiveis.isNotEmpty()) {
                add("videos")
                linhasDeVideo.forEach { add(it.first().id) }
                if (videosExpansiveis) add("videos-mais")
            }
            if (audiosVisiveis.isNotEmpty()) {
                add("audios")
                linhasDeAudio.forEach { add(it.first().id) }
                if (audiosExpansiveis) add("audios-mais")
            }
        }
    }
    val indicesDaLista = remember(chavesOrdem) {
        val porChave = chavesOrdem.withIndex().associateTo(HashMap()) { it.value to it.index }
        // Os vizinhos de linha apontam para a linha em que estão.
        (linhasDeVideo + linhasDeAudio).forEach { linha -> porChave[linha.first().id]?.let { i -> linha.forEach { porChave[it.id] = i } } }
        porChave
    }
    val alturaDoRelogio = alturaDoRelogio()
    fun levarAte(indice: Int) = lista.requestScrollToItem(indice, -alturaDoRelogio)
    fun ancorarAoRecolher(chave: String) = indicesDaLista[chave]?.let(::levarAte)
    fun alternarVideos() {
        if (videosAbertos) ancorarAoRecolher("videos")
        videosAbertos = !videosAbertos
    }
    fun alternarAudios() {
        if (audiosAbertos) ancorarAoRecolher("audios")
        audiosAbertos = !audiosAbertos
    }

    // Ids na ordem da tela, para a seleção por arraste.
    val idsNaTela = remember(visiveisAgora) { visiveisAgora.map { it.id } }
    val termo = busca.trim()

    /** Estado e ações de um item, iguais na grade e na lista. */
    @Composable
    fun item(midia: Midia): ItemVisivel {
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
        return ItemVisivel(
            midia, imagemDaLinha(midia, imagem), acessivel, atual, atual && reproduzindo,
            selecionando, midia.id in marcadosSet, novo = midia.concluido > novosDesde, termo,
            aoTocar = tocarEste,
            aoSelecionar = { alternarSelecao(midia) },
            aoSegurar = {
                if (midia.id !in marcadosSet) {
                    tato.segurar()
                    selecionados = marcados + midia.id
                }
            },
            menu = listOfNotNull(
                (if (midia.audio) ItemMenu("Tocar", Simbolo.Reproduzir) { tocarEste() }
                else ItemMenu("Reproduzir", Simbolo.Reproduzir) { aoAbrir(midia) }).takeIf { acessivel },
                ItemMenu("Tocar a seguir", Simbolo.TocarASeguir) { aoTocarASeguir(listOf(midia)) }.takeIf { midia.audio && acessivel && filaAtiva && !atual },
                ItemMenu("Adicionar à fila de reprodução", Simbolo.AdicionarFila) { aoAdicionarAFila(listOf(midia)) }.takeIf { midia.audio && acessivel && filaAtiva && !atual },
                ItemMenu("Selecionar", Simbolo.Selecionar) { tato.segurar(); selecionados = marcados + midia.id },
                ItemMenu("Adicionar à coleção", Simbolo.Agrupar) { pedidoAgrupar = listOf(midia.id) },
                ItemMenu("Tirar da coleção", Simbolo.Separar) {
                    aoMoverColecao(listOf(midia.id), "")
                }.takeIf { organizacao.grupo(midia).isNotBlank() },
                ItemMenu("Compartilhar", Simbolo.Compartilhar) { aoCompartilhar(listOf(midia)) }.takeIf { acessivel },
                ItemMenu("Abrir local do arquivo", Simbolo.Pasta) { aoAbrirLocal(midia) }.takeIf { acessivel },
                ItemMenu("Informações do arquivo", Simbolo.Info) { aoDetalhar(midia) },
                ItemMenu("Exportar para outra pasta", Simbolo.Exportar) { aoExportar(midia) }.takeIf { acessivel },
                ItemMenu(
                    if (midia.vinculoRecuperado) "Remover vínculo da biblioteca" else "Excluir arquivo",
                    Simbolo.Excluir, destrutivo = true,
                ) { aoExcluir(listOf(midia)) },
            ),
        )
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
    val folgaAtual by rememberUpdatedState(LocalFolga.current)
    var ultimoX by remember { mutableFloatStateOf(0f) }
    var larguraLista by remember { mutableIntStateOf(1) }
    var recuoLista by remember { mutableFloatStateOf(0f) }
    val vizinhos by rememberUpdatedState(remember(linhasDeVideo, linhasDeAudio) { (linhasDeVideo + linhasDeAudio).associateBy { it.first().id } })
    /** A linha vem do y; na grade, a coluna vem do x. */
    fun idEm(x: Float, y: Float): String? {
        val chave = lista.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }?.key as? String ?: return null
        val linha = vizinhos[chave] ?: return null
        val n = if (linha.first().audio) colunasAudio else colunas
        return linha.getOrNull(((x - recuoLista) / (larguraLista - 2 * recuoLista) * n).toInt().coerceIn(0, n - 1))?.id
    }
    fun aplicarFaixa(x: Float, y: Float) {
        val id = idEm(x, y) ?: return
        val i = indicesNaSelecao[id] ?: return
        if (ancora !in idsAtuais.indices || i == ultimoAlvo) return
        ultimoAlvo = i
        tato.marcar()
        selecionados = (base + idsAtuais.subList(minOf(ancora, i), maxOf(ancora, i) + 1)).toList()
    }
    LaunchedEffect(lista, autoRolagem != 0f) {
        var antes = withFrameNanos { it }
        while (autoRolagem != 0f) {
            val agora = withFrameNanos { it }
            // Pelo tempo, e não por quadro: a 120 Hz a lista não corre duas vezes mais.
            lista.scrollBy(autoRolagem * (agora - antes) / 1_000_000_000f)
            antes = agora
            aplicarFaixa(ultimoX, ultimoY)
        }
    }
    val arrastarParaSelecionar = Modifier.onSizeChanged { larguraLista = it.width.coerceAtLeast(1) }.pointerInput(lista, idsNaTela, colunas, colunasAudio) {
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
            val id = idEm(toque.position.x, toque.position.y) ?: return@awaitEachGesture
            ancora = indicesNaSelecao[id] ?: return@awaitEachGesture
            ultimoAlvo = ancora
            base = selecionados.toSet() + id
            try {
                while (true) {
                    val mudanca = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == toque.id } ?: break
                    if (!mudanca.pressed) break
                    if (mudanca.positionChanged()) {
                        mudanca.consume()
                        ultimoX = mudanca.position.x
                        ultimoY = mudanca.position.y
                        aplicarFaixa(ultimoX, ultimoY)
                        val borda = 72.dp.toPx()
                        val fim = size.height - folgaAtual.toPx()
                        autoRolagem = when {
                            ultimoY < borda -> -(borda - ultimoY) / borda * 1_700f
                            ultimoY > fim - borda -> ((ultimoY - (fim - borda)) / borda).coerceAtMost(1f) * 1_700f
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

    AtenderVoltaAoTopo(lista, Tela.Biblioteca)
    RecolherTecladoAoRolar(lista)
    val topoDaPagina = rememberTopo(lista)
    if (ativa) IconesDoRelogio(topoDaPagina, lista)
    // Um filtro que encurta a lista deixaria a busca cortada ao meio: sem o que rolar, ela volta ao começo.
    LaunchedEffect(filtro, origemFiltro) {
        withFrameNanos { }
        if (lista.canScrollBackward && !lista.canScrollForward && lista.firstVisibleItemIndex == 0) lista.animateScrollToItem(0)
    }
    val densidade = LocalDensity.current
    var alturaSelecao by remember { mutableStateOf(96.dp) }
    val folgaTopo = if (chavesOrdem.size > 9) 48.dp else 0.dp
    val tema = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().faixaDoRelogio(topoDaPagina).then(abertura.moldura())) {
        // Em tela larga o conteúdo fica na coluna central; o painel continua de borda a borda.
        val lateral = ((maxWidth - LocalLargura.current) / 2).coerceAtLeast(0.dp)
        val recuo = with(densidade) { lateral.toPx() }
        SideEffect { recuoLista = recuo }
        val folga = LocalFolga.current
        val inferior by animateDpAsState(
            folga + if (selecionando) alturaSelecao + 24.dp else Margem,
            tween(Movimento.Media), label = "espaco-selecao",
        )
        CompositionLocalProvider(LocalSangria provides lateral) { LazyColumn(
            Modifier.fillMaxSize().then(abertura.conteudo(tema.background)).then(arrastarParaSelecionar), state = lista,
            contentPadding = PaddingValues(start = lateral, end = lateral, bottom = inferior + folgaTopo),
        ) {
            item("cabecalho") {
                // Mesma abertura das outras telas: painel vermelho com o campo branco.
                TemaDaCapa(VermelhoMarca) { Column(Modifier.fillMaxWidth().parteDoTopo(topoDaPagina).sangrar { drawRect(VermelhoMarca) }.padding(horizontal = LocalSangria.current)) {
                    // Dentro de uma coleção, quem abre a página é o nome dela.
                    if (grupoAtual == null) topo() else Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing).padding(top = 8.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = Margem, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val rotulo = rotuloReproducao(encontrados, audios, filtrando)
                    if (grupoAtual != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { abrirGrupo(null) }, Modifier.offset(x = (-12).dp)) { Icon(Simbolo.Voltar, "Voltar à biblioteca") }
                            MosaicoDeCapas(salvosContexto, imagem, Modifier.size(76.dp))
                            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(grupoAtual.nome, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(resumirBiblioteca(salvosContexto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            // O menu abre sobre a lista, com as cores do tema da pessoa.
                            MaterialTheme(colorScheme = tema, typography = MaterialTheme.typography) {
                                MenuAcoes("Ações da coleção", listOf(
                                    ItemMenu("Renomear", Simbolo.Renomear) { renomeando = true },
                                    ItemMenu("Adicionar arquivos", Simbolo.Agrupar) { adicionando = true },
                                    ItemMenu("Selecionar tudo", Simbolo.Selecionar) { selecionados = elegiveis.map { it.id } },
                                    ItemMenu("Desfazer coleção", Simbolo.Separar) { desagrupando = true },
                                    ItemMenu(rotuloExclusao(salvosContexto), Simbolo.Excluir, destrutivo = true) { aoExcluir(salvosContexto) },
                                ), Modifier.offset(x = 12.dp), corIcone = Color.White)
                            }
                        }
                        if (rotulo != null && !selecionando) Button(
                            onClick = { aoTocarAudios(audios, 0, acompanhar) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = FormaBotao,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = VermelhoMarca),
                        ) {
                            Icon(Simbolo.Reproduzir, null, Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(rotulo, style = MaterialTheme.typography.labelLarge)
                        }
                        if (encontrados.isNotEmpty() && !selecionando) {
                            val detalhe = when {
                                // Só vídeos: a grade já diz o que há e como abrir.
                                encontrados.none { it.audio } -> null
                                audios.isEmpty() -> "Não há áudios acessíveis neste resultado."
                                encontrados.any { !it.audio } -> "A reprodução contínua inclui apenas os áudios disponíveis."
                                else -> null
                            }
                            detalhe?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    if (salvos.isNotEmpty()) MaterialTheme(colorScheme = tema, typography = MaterialTheme.typography) { CampoDeBusca(busca, if (grupoAtual == null) "Buscar na biblioteca" else "Buscar nesta coleção") { selecionados = emptyList(); busca = it } }
                    if (grupoAtual == null && salvos.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().heightIn(min = AlvoMinimo), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                remember(salvosContexto) { resumirBiblioteca(salvosContexto) }, Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (rotulo != null && !selecionando) TextButton(
                                onClick = { aoTocarAudios(audios, 0, acompanhar) },
                                modifier = Modifier.offset(x = 12.dp).semantics { contentDescription = rotulo },
                            ) {
                                Icon(Simbolo.Reproduzir, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tocar áudios")
                            }
                        }
                    }
                    }
                    // Sem nada salvo não há o que buscar nem filtrar.
                    if (salvos.isEmpty()) Spacer(Modifier.height(10.dp)) else BarraFiltros(
                        tema, filtro, { selecionados = emptyList(); filtro = it }, origensPresentes, origemFiltro, { selecionados = emptyList(); origemFiltro = it },
                        ordem, { selecionados = emptyList(); ordem = it },
                    )
                } }
            }
            if (mostrarContagem) {
                item("contagem") {
                    Text(
                        buildString {
                            append(contagemResultados(encontrados.size, gruposApresentados.size, busca.isNotBlank()))
                            if (origemFiltro.isNotEmpty()) {
                                val nomeOrigem = nomeDaOrigem(origemFiltro)
                                if (nomeOrigem.isNotBlank()) append(" · $nomeOrigem")
                            }
                        },
                        Modifier.padding(horizontal = Margem, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (semResultados) {
                item("vazio") {
                    // Outro motivo é outro aviso: a prateleira volta a entrar.
                    val motivo = remember(salvos, salvosContexto, organizacao, busca, filtro, origemFiltro) {
                        explicarVazio(salvos, salvosContexto, organizacao, busca, filtro.audio, origemFiltro, grupoAtual != null, aoImportar != null)
                    }
                    Box(Modifier.padding(start = Margem, end = Margem, top = 16.dp).surgir()) {
                        key(motivo.falta) {
                            Vazio(motivo.falta, motivo.titulo, motivo.texto) {
                                motivo.saidas.forEach { (saida, rotulo) ->
                                    LinhaDeAcao(rotulo, saida.simbolo) {
                                        selecionados = emptyList()
                                        when (saida) {
                                            Saida.TirarFiltros -> { filtro = Filtro.Todos; origemFiltro = "" }
                                            Saida.LimparBusca -> busca = ""
                                            Saida.BuscarEmTudo -> {
                                                buscaRaiz.value = busca
                                                filtroRaiz.value = Filtro.Todos
                                                origemRaiz.value = ""
                                                listaRaiz.requestScrollToItem(0)
                                                abrirGrupo(null)
                                            }
                                            Saida.AdicionarArquivos -> adicionando = true
                                            Saida.Importar -> aoImportar?.invoke()
                                            Saida.Baixar -> aoConsultar()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (gruposApresentados.isNotEmpty()) {
                item("agrupamentos") {
                    CabecalhoSecao("Coleções", Modifier.padding(start = Margem, end = 8.dp, top = 8.dp), contagem = gruposApresentados.size)
                }
                items(linhasDeGrupo, key = { "colecao-${it.first().id}" }, contentType = { "colecoes-$colunasGrupo" }) { linha ->
                    Row(lugarNaLista().fillMaxWidth().padding(horizontal = Margem, vertical = 4.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        linha.forEach { c ->
                            key(c.id) {
                                val resultados = (if (filtrando) resultadosPorGrupo else membros)[c.id].orEmpty()
                                val faixas = remember(resultados, indisponiveis, ordem) { audiosReproduziveis(if (filtrando) resultados else ordenar(resultados.asReversed()), indisponiveis) }
                                PecaColecao(c, resultados, imagem, Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { abertura.medir(c.id, it) }, { abrirGrupo(c.id) },
                                    if (faixas.isNotEmpty() && !selecionando) ({ aoTocarAudios(faixas, 0, false) }) else null)
                            }
                        }
                        repeat(colunasGrupo - linha.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (videos.isNotEmpty()) {
                item("videos") {
                    CabecalhoSecao(if (resultado.ocultarAgrupados) "Vídeos avulsos" else "Vídeos", Modifier.padding(start = Margem, end = 8.dp, top = 8.dp), contagem = videos.size, larguraMinima = if (!selecionando) 0.dp else if (resultado.ocultarAgrupados) 360.dp else 300.dp,
                        acao = if (selecionando) ({ SelecionarSecao("vídeos", videos, marcadosSet) { alternarSecao(videos) } }) else if (recolherVideos) ({ RecolherSecao("vídeos", ::alternarVideos) }) else null)
                }
                items(linhasDeVideo, key = { it.first().id }, contentType = { "videos-$colunas" }) { linha ->
                    if (colunas == 1) LinhaDoBloco(linha, 1, linha === linhasDeVideo.first(), linha === linhasDeVideo.last() && !videosExpansiveis, lugarNaLista()) { ItemEmLista(item(it)) }
                    else Row(lugarNaLista().fillMaxWidth().padding(horizontal = 8.dp)) {
                        linha.forEach { midia -> key(midia.id) { ItemEmGrade(item(midia), Modifier.weight(1f)) } }
                        repeat(colunas - linha.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (videosExpansiveis) item("videos-mais", contentType = "ver-todos") {
                    VerTodos(
                        if (videosAbertos) "Recolher vídeos" else "Ver todos os ${videos.size} vídeos",
                        videosAbertos, fechaBloco = colunas == 1, ::alternarVideos,
                    )
                }
            }
            if (todosAudios.isNotEmpty()) {
                item("audios") {
                    CabecalhoSecao(
                        if (resultado.ocultarAgrupados) "Áudios avulsos" else "Áudios",
                        Modifier.padding(start = Margem, end = 8.dp, top = if (videos.isNotEmpty()) 16.dp else 8.dp),
                        contagem = todosAudios.size, larguraMinima = if (!selecionando) 0.dp else if (resultado.ocultarAgrupados) 360.dp else 300.dp,
                        acao = if (selecionando) ({ SelecionarSecao("áudios", todosAudios, marcadosSet) { alternarSecao(todosAudios) } }) else if (recolherAudios) ({ RecolherSecao("áudios", ::alternarAudios) }) else null,
                    )
                }
                items(linhasDeAudio, key = { it.first().id }, contentType = { "audios-$colunasAudio" }) { linha ->
                    LinhaDoBloco(linha, colunasAudio, linha === linhasDeAudio.first(), linha === linhasDeAudio.last() && !audiosExpansiveis, lugarNaLista()) { ItemEmLista(item(it)) }
                }
                if (audiosExpansiveis) item("audios-mais", contentType = "ver-todos") {
                    VerTodos(
                        if (audiosAbertos) "Recolher áudios" else "Ver todos os ${todosAudios.size} áudios",
                        audiosAbertos, fechaBloco = true, ::alternarAudios,
                    )
                }
            }
        } }

        // Índice de letras na ordem por nome, com listas longas: tocar ou arrastar leva à letra.
        if (ordem == Ordem.Nome && idsNaTela.size >= 20 && (!temGrupos || busca.isNotBlank())) {
            val letras = remember(visiveisAgora, indicesDaLista) {
                visiveisAgora.distinctBy { inicial(it.titulo) }
                    .mapNotNull { midia -> indicesDaLista[midia.id]?.let { inicial(midia.titulo) to it } }
            }
            IndiceLetras(letras, Modifier.align(Alignment.CenterEnd).padding(bottom = inferior / 2), ::levarAte)
        }

        // Voltar ao topo aparece depois de algumas telas de rolagem; sobe acima da barra de seleção.
        val longe by remember(lista) { derivedStateOf { lista.firstVisibleItemIndex > 8 } }
        AnimatedVisibility(
            longe, Modifier.align(Alignment.BottomEnd).padding(end = Margem, bottom = inferior),
            enter = scaleIn(tween(Movimento.Media, easing = Movimento.Entrada), initialScale = .6f) + fadeIn(tween(Movimento.Media)),
            exit = scaleOut(tween(Movimento.Curta, easing = Movimento.Saida), targetScale = .6f) + fadeOut(tween(Movimento.Curta)),
        ) {
            SmallFloatingActionButton(
                onClick = { escopo.launch { lista.animateScrollToItem(0) } },
                containerColor = MaterialTheme.colorScheme.doca, contentColor = MaterialTheme.colorScheme.onSurface,
                shape = FormaCapsula,
            ) { Icon(Simbolo.Topo, "Voltar ao topo") }
        }

        var ultimas by remember { mutableStateOf(marcadasMidias) }
        if (selecionando) ultimas = marcadasMidias
        AnimatedVisibility(
            selecionando, Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = folga + 4.dp),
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
        FolhaDeColecoes(pedidos.size, gruposTodos.values.toList(), membros, imagem,
            aoCriar = { nome -> if (aoCriarColecao(pedidos, nome)) selecionados = emptyList() },
            aoMover = { destino -> if (aoMoverColecao(pedidos, destino)) selecionados = emptyList() },
            aoFechar = { pedidoAgrupar = null })
    }
    if (grupoAtual != null && renomeando) FolhaDeNome(grupoAtual.nome,
        { nome -> aoRenomearColecao(grupoAtual.id, nome) },
        { renomeando = false })
    if (grupoAtual != null && adicionando) FolhaDeArquivos(
        grupoAtual.nome, remember(salvos, organizacao, grupoAtual.id) { salvos.filter { organizacao.grupo(it) != grupoAtual.id } }, imagem,
        { pedidos -> aoMoverColecao(pedidos, grupoAtual.id) },
        { adicionando = false })
    if (grupoAtual != null && desagrupando) FolhaDeConfirmacao(
        "Desfazer ${grupoAtual.nome}?", "Os arquivos continuam na biblioteca, cada um por si.", "Desfazer coleção", Simbolo.Separar, { desagrupando = false },
    ) { if (aoDesagruparColecao(grupoAtual.id)) abrirGrupo(null) }
}

@Composable
private fun CampoDeBusca(busca: String, dica: String, aoMudar: (String) -> Unit) {
    val cores = MaterialTheme.colorScheme
    TextField(
        value = busca, onValueChange = aoMudar, modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(dica, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(Simbolo.Buscar, null) },
        trailingIcon = if (busca.isNotBlank()) ({ AcaoFechar("Limpar busca") { aoMudar("") } }) else null,
        singleLine = true, shape = FormaBotao, textStyle = MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cores.surface, unfocusedContainerColor = cores.surface,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = cores.onSurface,
        ),
    )
}

/**
 * Passagem entre a biblioteca e uma coleção, que dividem a mesma lista: a tela
 * de antes fica como imagem, e a coleção cresce do cartão tocado até ocupar
 * tudo. Na volta, é a imagem da coleção que encolhe até o cartão.
 */
@Stable
private class AberturaDaColecao {
    /** Onde está o cartão de cada coleção, em relação à lista. */
    val areas = mutableMapOf<String?, Rect>()
    private var moldura: LayoutCoordinates? = null
    private var camada: GraphicsLayer? = null
    private var gravando by mutableStateOf(false)
    private var imagem by mutableStateOf<ImageBitmap?>(null)
    private var area by mutableStateOf(Rect.Zero)
    private var abrindo by mutableStateOf(true)
    private val passagem = Passagem(true)
    private var trabalho: Job? = null
    private var rumoAColecao = false

    fun medir(id: String, peca: LayoutCoordinates) {
        moldura?.takeIf { it.isAttached && peca.isAttached }?.let { areas[id] = it.localBoundingBoxOf(peca, clipBounds = false) }
    }

    /** Uma passagem por vez. Voltar com a coleção ainda abrindo a recolhe dali mesmo, sem esperar que ela termine. */
    fun passar(escopo: CoroutineScope, area: Rect, abrindo: Boolean, trocar: () -> Unit) {
        val anterior = trabalho?.takeIf { it.isActive }
        // Toque ou voltar repetido: já está a caminho.
        if (anterior != null && abrindo == rumoAColecao) return
        val desfazer = anterior != null && !abrindo && imagem != null
        rumoAColecao = abrindo
        trabalho = escopo.launch {
            anterior?.cancelAndJoin()
            if (desfazer) passagem.levar(false) else imagem = null
            if (desfazer) trocar() else animar(area, abrindo, trocar)
            // Sem a imagem, o conteúdo está no lugar dele: é o fim de qualquer passagem.
            imagem = null
        }
    }

    private suspend fun animar(area: Rect, abrindo: Boolean, trocar: () -> Unit) {
        gravando = true
        val foto = try {
            // Um quadro para gravar a tela como está; sem a imagem, a troca acontece do mesmo jeito.
            withFrameNanos { }
            withFrameNanos { }
            camada?.toImageBitmap()
        } catch (erro: CancellationException) {
            throw erro
        } catch (_: RuntimeException) {
            null
        } finally {
            gravando = false
        }
        passagem.fixar(aberta = !abrindo)
        this.area = area
        this.abrindo = abrindo
        imagem = foto
        trocar()
        if (foto == null) return
        withFrameNanos { }
        passagem.levar(abrindo, velocidade = 0f)
    }

    @Composable
    fun moldura(): Modifier {
        val gravadora = rememberGraphicsLayer().also { camada = it }
        return Modifier.onGloballyPositioned { moldura = it }.drawWithContent {
            val foto = imagem
            when {
                gravando -> {
                    gravadora.record { this@drawWithContent.drawContent() }
                    drawLayer(gravadora)
                }
                foto != null && abrindo -> { drawImage(foto); drawContent() }
                foto != null -> {
                    drawContent()
                    val fracao = passagem.fracao
                    val agora = entre(area, Rect(0f, 0f, size.width, size.height), fracao)
                    val escala = agora.width / size.width
                    val recorte = Path().apply { addRoundRect(RoundRect(agora, CornerRadius(18.dp.toPx() * (1f - fracao * fracao * fracao)))) }
                    clipPath(recorte) {
                        withTransform({ translate(agora.left, agora.top); scale(escala, escala, Offset.Zero) }) { drawImage(foto, alpha = (fracao * 7f).coerceAtMost(1f)) }
                    }
                }
                else -> drawContent()
            }
        }
    }

    fun conteudo(fundo: Color): Modifier = Modifier.graphicsLayer {
        val fracao = passagem.fracao
        if (imagem == null || !abrindo || fracao >= 1f) return@graphicsLayer
        val agora = entre(area, Rect(0f, 0f, size.width, size.height), fracao)
        val escala = agora.width / size.width
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = escala
        scaleY = escala
        translationX = agora.left
        translationY = agora.top
        alpha = (fracao * 7f).coerceIn(0f, 1f)
        clip = true
        shape = RecorteDaPassagem(Rect(0f, 0f, size.width, agora.height / escala), 18.dp.toPx() * (1f - fracao * fracao * fracao) / escala)
    }.pointerInput(Unit) {
        // Enquanto uma tela cobre a outra, o segundo toque de um toque duplo cairia num item que ainda nem se vê.
        awaitPointerEventScope {
            while (true) {
                val evento = awaitPointerEvent(PointerEventPass.Initial)
                val coberta = imagem != null && if (abrindo) passagem.fracao < .9f else passagem.fracao > .1f
                if (coberta) evento.changes.forEach { it.consume() }
            }
        }
    }.background(fundo)
}

/** Coleção ou playlist: as capas dela lado a lado, desfeitas no tom da primeira, onde fica o nome. */
@Composable
private fun PecaColecao(
    colecao: ColecaoBiblioteca, itens: List<Midia>, imagem: (Midia) -> Any?, modifier: Modifier, aoAbrir: () -> Unit, aoTocar: (() -> Unit)?,
) {
    val capas = remember(itens) { itens.distinctBy { it.miniatura.ifBlank { it.id } }.take(4) }
    val imagens = capas.map { key(it.id) { imagemDaLinha(it, imagem) } }
    val tom = tomDaCapa(imagens.firstOrNull())
    val interacao = remember { MutableInteractionSource() }
    TemaDaCapa(tom) {
        val cores = MaterialTheme.colorScheme
        Box(modifier.pressionavel(interacao, .97f).heightIn(min = 144.dp).clip(FormaBloco).background(tom)) {
            Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                capas.forEachIndexed { i, midia -> Miniatura(imagens[i], 0, midia.audio, Modifier.weight(1f).fillMaxHeight(), RectangleShape, simbolo = BiasAlignment(0f, -.6f)) }
            }
            Column(
                Modifier.fillMaxSize().background(Brush.verticalGradient(.12f to tom.copy(alpha = 0f), .62f to tom.copy(alpha = .9f), 1f to tom))
                    .clickable(interacao, ripple(), onClick = aoAbrir).semantics { contentDescription = "Abrir coleção ${colecao.nome}" }
                    .padding(start = 14.dp, end = if (aoTocar != null) 58.dp else 14.dp, top = 56.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
            ) {
                Text(colecao.nome, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val resumo = remember(itens) { resumirBiblioteca(itens) }
                Text("${if (colecao.automatica) "Playlist" else "Coleção"}, $resumo", style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
            }
            if (aoTocar != null) FilledIconButton(
                onClick = aoTocar, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = tom),
            ) { Icon(Simbolo.Reproduzir, "Reproduzir áudios disponíveis de ${colecao.nome}") }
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

/** Uma linha da lista dentro do bloco da seção; em telas largas, com mais de um item lado a lado. */
@Composable
private fun LinhaDoBloco(itens: List<Midia>, colunas: Int, primeira: Boolean, ultima: Boolean, modifier: Modifier = Modifier, conteudo: @Composable (Midia) -> Unit) {
    val forma = when {
        primeira && ultima -> FormaBloco
        primeira -> InicioDeBloco
        ultima -> FimDeBloco
        else -> RectangleShape
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = Margem).padding(top = if (primeira) 0.dp else 2.dp).clip(forma).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itens.forEach { midia -> key(midia.id) { Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { conteudo(midia) } } }
        if (itens.size < colunas) Spacer(Modifier.weight((colunas - itens.size).toFloat()).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

/** Fim da seção, na prévia ou na lista completa: a última linha do bloco ou, depois da grade, uma peça própria. */
@Composable
private fun VerTodos(rotulo: String, aberta: Boolean, fechaBloco: Boolean, aoClicar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = Margem, end = Margem, top = if (fechaBloco) 2.dp else 6.dp)
            .clip(if (fechaBloco) FimDeBloco else FormaBloco).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = aoClicar).heightIn(min = 52.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        SetaDeAbrir(aberta, cor = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Fim do painel vermelho: o tipo desliza numa peça só,
 * como a faixa de redes em Baixar, e origem e ordem abrem nos botões ao lado.
 */
@Composable
private fun BarraFiltros(
    /** Cores da pessoa, para os menus que se abrem sobre a lista. */
    tema: ColorScheme,
    filtro: Filtro, aoFiltro: (Filtro) -> Unit,
    /** Quantos arquivos há de cada origem presente. */
    origens: Map<String, Int>, origem: String, aoOrigem: (String) -> Unit,
    ordem: Ordem, aoOrdem: (Ordem) -> Unit,
) {
    val posicao = animateFloatAsState(filtro.ordinal.toFloat(), Movimento.molaViva(), label = "filtro")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Margem).padding(top = 6.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f).clip(FormaBotao).background(FundoDoFiltro).padding(3.dp).selectableGroup().drawBehind {
                val largura = size.width / Filtro.entries.size
                drawRoundRect(Color.White, Offset(largura * posicao.value, 0f), Size(largura, size.height), CornerRadius(9.dp.toPx()))
            },
        ) {
            Filtro.entries.forEach { item ->
                val cor by animateColorAsState(if (item == filtro) VermelhoMarca else Color.White, tween(Movimento.Media), label = "cor-filtro")
                val estilo = MaterialTheme.typography.labelLarge.copy(color = cor)
                Box(
                    Modifier.weight(1f).clip(FormaCampo).selectable(item == filtro, role = Role.RadioButton) { aoFiltro(item) }.heightIn(min = 42.dp).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(item.rotulo, style = estilo, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(9.sp, estilo.fontSize, .5.sp))
                }
            }
        }
        val icone: @Composable (String, Color?) -> Unit = { id, cor ->
            val plataforma = Origem.porId(id)
            if (plataforma != null) IconeOrigem(plataforma, tamanho = 20.dp, cor = cor)
            else Icon(when (id) { OrigemLocal -> Simbolo.Pasta; OrigemDireta -> Simbolo.Link; else -> Simbolo.Camadas }, null, Modifier.size(20.dp), tint = cor ?: LocalContentColor.current)
        }
        // Só entram origens com algo para mostrar; com uma só, não há o que escolher.
        val opcoes = OrigensDoFiltro.filter { it in origens || it == origem }
        if (opcoes.size > 1 || origem.isNotEmpty()) BotaoDeFiltro(
            "Filtrar por origem: ${nomeDaOrigem(origem)}", origem.isNotEmpty(), tema, listOf("") + opcoes, origem, ::nomeDaOrigem, aoOrigem, { icone(it, null) },
            { if (it.isEmpty()) null else origens[it] ?: 0 },
        ) { icone(origem, it) }
        BotaoDeFiltro("Ordenar biblioteca: ${ordem.rotulo}", ordem != Ordem.entries.first(), tema, Ordem.entries, ordem, { it.rotulo }, aoOrdem, null, { null }) { Icon(Simbolo.Ordenar, null, Modifier.size(20.dp), tint = it) }
    }
}

private val FundoDoFiltro = Color.Black.copy(alpha = .16f)

/** Um critério a mais: branco quando está em uso. O menu abre com as cores do tema da pessoa. */
@Composable
private fun <T> BotaoDeFiltro(
    descricao: String, ativo: Boolean, tema: ColorScheme, opcoes: List<T>, escolhida: T, rotuloDe: (T) -> String, aoEscolher: (T) -> Unit,
    iconeDaOpcao: (@Composable (T) -> Unit)?, quantos: (T) -> Int?, icone: @Composable (Color) -> Unit,
) {
    var aberto by remember { mutableStateOf(false) }
    val fundo by animateColorAsState(if (ativo) Color.White else FundoDoFiltro, tween(Movimento.Media), label = "fundo-filtro")
    Box {
        Box(
            Modifier.size(AlvoMinimo).clip(FormaBotao).background(fundo).clickable(role = Role.DropdownList) { aberto = true }.semantics { contentDescription = descricao },
            contentAlignment = Alignment.Center,
        ) { icone(if (ativo) VermelhoMarca else Color.White) }
        MaterialTheme(colorScheme = tema, typography = MaterialTheme.typography) {
            DropdownMenu(aberto, { aberto = false }, shape = RoundedCornerShape(16.dp), containerColor = tema.surface, shadowElevation = 8.dp) {
                opcoes.forEach { item ->
                    val atual = item == escolhida
                    DropdownMenuItem(
                        text = { Text(rotuloDe(item), color = if (atual) tema.primary else tema.onSurface) },
                        onClick = { aberto = false; aoEscolher(item) },
                        modifier = Modifier.semantics { selected = atual },
                        leadingIcon = iconeDaOpcao?.let { { CompositionLocalProvider(LocalContentColor provides tema.onSurfaceVariant) { it(item) } } },
                        trailingIcon = if (atual) ({ Icon(Simbolo.Visto, null, Modifier.size(20.dp), tint = tema.primary) }) else quantos(item)?.let { n ->
                            { Text("$n", Modifier.widthIn(min = 20.dp), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = tema.onSurfaceVariant, textAlign = TextAlign.End) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecolherSecao(nome: String, aoRecolher: () -> Unit) = IconButton(onClick = aoRecolher) { SetaDeAbrir(true, "Recolher $nome", cor = MaterialTheme.colorScheme.primary) }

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
                    if (n == 1) "1 selecionado" else "$n selecionados", maxLines = 1, overflow = TextOverflow.Ellipsis,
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

private class ItemVisivel(
    val midia: Midia, val imagem: Any?, val acessivel: Boolean,
    /** Faixa atual do player (tocando ou pausada). */
    val atual: Boolean, val tocando: Boolean,
    val selecionando: Boolean, val selecionado: Boolean, val novo: Boolean, val termoBusca: String,
    val aoTocar: () -> Unit, val aoSelecionar: () -> Unit, val aoSegurar: () -> Unit, val menu: List<ItemMenu>,
)

/** Toque reproduz (ou marca, durante a seleção), toque longo seleciona; o menu também vai para o leitor de tela. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.interagir(item: ItemVisivel, interacao: MutableInteractionSource) = combinedClickable(
    interacao, ripple(),
    onClickLabel = when {
        item.selecionando -> if (item.selecionado) "Desmarcar" else "Marcar"
        item.midia.audio -> "Tocar"
        else -> "Reproduzir no player de vídeo"
    },
    onLongClickLabel = "Selecionar",
    onLongClick = item.aoSegurar,
    onClick = if (item.selecionando) item.aoSelecionar else item.aoTocar,
).semantics {
    if (item.selecionando) selected = item.selecionado
    customActions = item.menu.map { acao -> CustomAccessibilityAction(acao.rotulo) { acao.acao(); true } }
    if (item.novo) stateDescription = "Novo"
}

@Composable
private fun DetalhesDoItem(item: ItemVisivel, naGrade: Boolean) {
    val cores = MaterialTheme.colorScheme
    val midia = item.midia
    // Numa música, de quem ela é diz mais que o formato, igual em quase todas e presente nas informações do arquivo.
    val detalhes = if (midia.audio && midia.autor.isNotBlank()) listOf(midia.autor, duracao(midia.duracao).takeIf { midia.duracao > 0 }.orEmpty())
        .filter { it.isNotBlank() }.joinToString(" · ")
    else semQuebra(listOf(
        // Na grade falta largura e todo vídeo é MP4, salvo exceção: a qualidade diz mais.
        midia.formatoQualidade.let { if (naGrade) it.removePrefix("MP4 · ") else it },
        duracao(midia.duracao).takeIf { midia.audio && midia.duracao > 0 }.orEmpty(),
        tamanho(midia.tamanho).takeIf { midia.tamanho > 0 }.orEmpty(),
    ).filter { it.isNotBlank() }.joinToString(" · "))
    val origem = midia.origemConhecida
    val local = origem == null && midia.vinculoRecuperado
    Row(
        // O símbolo da origem não tem texto: o nome vai na leitura de tela.
        Modifier.clearAndSetSemantics { contentDescription = listOfNotNull(origem?.nome ?: "Arquivo local".takeIf { local }, detalhes).joinToString(", ") },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Preso à primeira linha, mesmo quando os detalhes quebram com a fonte ampliada.
        val alinhado = Modifier.padding(top = with(LocalDensity.current) { ((MaterialTheme.typography.bodySmall.lineHeight.toDp() - 13.dp) / 2).coerceAtLeast(0.dp) })
        if (origem != null) IconeOrigem(origem, alinhado, tamanho = 13.dp)
        else if (local) Icon(Simbolo.Pasta, null, alinhado.size(13.dp), tint = cores.onSurfaceVariant)
        Text(
            detalhes, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = cores.onSurfaceVariant, maxLines = if (naGrade) 1 else 2, overflow = TextOverflow.Ellipsis,
        )
    }
    when {
        !item.acessivel -> Text("Indisponível", style = MaterialTheme.typography.labelMedium, color = cores.error)
        item.atual -> Text(if (item.tocando) "Tocando agora" else "Pausado", style = MaterialTheme.typography.labelMedium, color = cores.primary)
    }
}

@Composable
private fun TituloDoItem(item: ItemVisivel) {
    val cores = MaterialTheme.colorScheme
    val titulo = realcar(item.midia.titulo, item.termoBusca, cores.primary.copy(alpha = .2f))
    Text(titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = if (item.atual) cores.primary else cores.onSurface)
}

/** Novo desde a última visita: um ponto no canto da capa, com anel da cor do fundo. */
@Composable
private fun PontoNovo(modifier: Modifier, fundo: Color = MaterialTheme.colorScheme.surface) {
    val cores = MaterialTheme.colorScheme
    Box(modifier.size(14.dp).clip(FormaCapsula).background(fundo).padding(2.5.dp).clip(FormaCapsula).background(cores.primary))
}

@Composable
private fun Marcador(selecionado: Boolean, modifier: Modifier = Modifier) {
    val cores = MaterialTheme.colorScheme
    AnimatedContent(
        selecionado, modifier, label = "marcador",
        transitionSpec = { (scaleIn(Movimento.molaToque(), initialScale = .5f) + fadeIn(tween(Movimento.Curta))).togetherWith(fadeOut(tween(Movimento.Curta))) },
    ) { marcado ->
        if (marcado) Icon(Simbolo.Confirmado, null, Modifier.size(26.dp).clip(FormaCapsula).background(cores.surface), tint = cores.primary)
        else Icon(Simbolo.CirculoVazio, null, Modifier.size(26.dp), tint = cores.outline)
    }
}

/** Vídeo na grade: a capa é o item. */
@Composable
private fun ItemEmGrade(item: ItemVisivel, modifier: Modifier = Modifier) {
    val interacao = remember { MutableInteractionSource() }
    val cores = MaterialTheme.colorScheme
    val fundo by animateColorAsState(if (item.selecionado) cores.abaEscolhida else Color.Transparent, tween(Movimento.Curta), label = "fundo-item")
    Column(modifier.padding(4.dp).pressionavel(interacao, .96f).clip(FormaCampo).background(fundo).interagir(item, interacao).padding(4.dp)) {
        Box {
            Miniatura(
                item.imagem, item.midia.duracao, audio = false,
                Modifier.fillMaxWidth().aspectRatio(16f / 9).alpha(if (item.acessivel) 1f else .45f),
            )
            if (item.novo) PontoNovo(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp))
            if (item.selecionando) Box(Modifier.align(Alignment.TopStart).padding(6.dp).clip(FormaCapsula).background(cores.surface)) { Marcador(item.selecionado) }
        }
        Row(Modifier.padding(top = 7.dp)) {
            Column(Modifier.weight(1f).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                TituloDoItem(item)
                DetalhesDoItem(item, naGrade = true)
            }
            // O alvo de 48 dp invade o respiro do item, para o título ficar com a largura.
            if (!item.selecionando) AcoesDoItem(item, Modifier.offset(x = 10.dp, y = (-12).dp))
        }
    }
}

/** Áudio, ou vídeo quando a grade não cabe. */
@Composable
private fun ItemEmLista(item: ItemVisivel) {
    val cores = MaterialTheme.colorScheme
    val midia = item.midia
    val fundo by animateColorAsState(if (item.selecionado) cores.abaEscolhida else cores.surfaceVariant, tween(Movimento.Curta), label = "fundo-item")
    Row(
        Modifier.fillMaxWidth().background(fundo).interagir(item, remember { MutableInteractionSource() }).heightIn(min = 68.dp)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val capa = if (midia.audio) Modifier.size(52.dp) else Modifier.width(96.dp).aspectRatio(16f / 9)
        Box(capa.alpha(if (item.acessivel) 1f else .45f)) {
            Miniatura(item.imagem, if (midia.audio) 0 else midia.duracao, midia.audio, Modifier.matchParentSize())
            if (item.novo) PontoNovo(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp), fundo)
            // Faixa atual: o equalizador sobre a capa, parado quando pausada.
            androidx.compose.animation.AnimatedVisibility(visible = item.atual, modifier = Modifier.matchParentSize(), enter = fadeIn(tween(Movimento.Media)), exit = fadeOut(tween(Movimento.Curta))) {
                Box(Modifier.fillMaxSize().clip(FormaCapa).background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
                    Equalizador(item.tocando, Color.White, Modifier.size(20.dp, 18.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TituloDoItem(item)
            DetalhesDoItem(item, naGrade = false)
        }
        if (item.selecionando) Box(Modifier.size(AlvoMinimo), contentAlignment = Alignment.Center) { Marcador(item.selecionado) }
        else AcoesDoItem(item)
    }
}

/** O que dá para fazer com a mídia, numa folha que diz qual é ela. */
@Composable
private fun AcoesDoItem(item: ItemVisivel, modifier: Modifier = Modifier) {
    var aberta by remember { mutableStateOf(false) }
    IconButton(onClick = { aberta = true }, modifier) { Icon(Simbolo.Mais, "Ações de ${item.midia.titulo}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (aberta) FolhaDeAcoes(item.menu, aoFechar = { aberta = false }) {
        val capa = if (item.midia.audio) Modifier.size(56.dp) else Modifier.width(100.dp).aspectRatio(16f / 9)
        Miniatura(item.imagem, 0, item.midia.audio, capa)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.midia.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DetalhesDoItem(item, naGrade = false)
        }
    }
}

/** O que casa com a busca no título ganha um fundo discreto. */
private fun realcar(titulo: String, termo: String, fundo: Color): AnnotatedString {
    val trechos = trechosDaBusca(titulo, palavras(termo))
    if (trechos.isEmpty()) return AnnotatedString(titulo)
    return buildAnnotatedString {
        append(titulo)
        trechos.forEach { addStyle(SpanStyle(background = fundo), it.first, it.last + 1) }
    }
}

@Composable
internal fun TituloSecao(titulo: String, modifier: Modifier = Modifier) {
    Text(titulo, modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
