package com.mediaflow.android.biblioteca

import com.mediaflow.android.ui.lugarNaLista
import com.mediaflow.android.ui.RecolherTecladoAoRolar
import com.mediaflow.android.ui.rememberTopo
import com.mediaflow.android.ui.parteDoTopo
import com.mediaflow.android.ui.faixaDoRelogio
import com.mediaflow.android.ui.alturaDoRelogio
import com.mediaflow.android.ui.IconesDoRelogio
import com.mediaflow.android.ui.entre
import androidx.compose.ui.layout.onGloballyPositioned
import com.mediaflow.android.ui.JanelaDaLista
import com.mediaflow.android.reproducao.Ponto
import com.mediaflow.android.ui.LinhaDeAcao
import com.mediaflow.android.ui.Tela
import com.mediaflow.android.ui.Vazio
import com.mediaflow.android.ui.FolhaDeConfirmacao
import com.mediaflow.android.ui.AtenderVoltaAoTopo
import com.mediaflow.android.ui.SetaDeAbrir
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.CabecalhoSecao
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.ItemMenu
import com.mediaflow.android.ui.LocalFolga
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.MenuAcoes
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.MosaicoDeCapas
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.doca
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.FimDeBloco
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.LocalLargura
import com.mediaflow.android.ui.LocalSangria
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.sangrar
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.surgir
import com.mediaflow.android.ui.tamanho
import com.mediaflow.android.ui.tamanhoDaJanela

internal val Saida.simbolo get() = when (this) {
    Saida.TirarFiltros -> Simbolo.Biblioteca
    Saida.LimparBusca -> Simbolo.Fechar
    Saida.BuscarEmTudo -> Simbolo.Buscar
    Saida.AdicionarArquivos -> Simbolo.Agrupar
    Saida.Importar -> Simbolo.Pasta
    Saida.Baixar -> Simbolo.Baixar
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
    /** O vídeo, os que estão na tela com ele e se um puxa o outro. */
    aoAbrir: (Midia, List<Midia>, Boolean) -> Unit,
    aoAbrirFora: (Midia) -> Unit,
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
    /** Onde cada vídeo parou. */
    pontos: Map<String, Ponto> = emptyMap(),
    gostos: Map<String, Gosto> = emptyMap(),
    aoFavoritar: (Collection<String>, Boolean) -> Unit = { _, _ -> },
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
    // Listas que a Biblioteca monta sozinha: abrem como coleções, sem se misturar a elas.
    val listasProprias = remember(salvos, gostos) { listOf(favoritas(salvos, gostos), maisTocadas(salvos, gostos)).filter { it.midias.isNotEmpty() } }
    val porArtista = remember(salvos) { artistas(salvos) }
    val porContinuar = remember(salvos, pontos) { paraContinuar(salvos, pontos) }
    val listaAberta = if (ehListaPropria(grupoAberto)) (listasProprias + porArtista).firstOrNull { it.id == grupoAberto } else null
    val grupoAtual = listaAberta?.colecao ?: gruposTodos[grupoAberto]
    val naRaiz = grupoAtual == null
    // Cada visão mantém a própria busca, filtros e posição da lista.
    var busca by (if (naRaiz) buscaRaiz else buscaGrupo)
    var filtro by (if (naRaiz) filtroRaiz else filtroGrupo)
    var ordem by (if (naRaiz) ordemRaiz else ordemGrupo)
    var origemFiltro by (if (naRaiz) origemRaiz else origemGrupo)
    val lista = if (naRaiz) listaRaiz else listaGrupo
    val salvosContexto = listaAberta?.midias ?: if (grupoAtual == null) salvos else membros[grupoAtual.id].orEmpty()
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
        // "Mais tocadas" já vem na ordem que lhe dá nome.
        val ordenadas = if (grupoAtual?.id == ListaMaisTocadas && ordem == Ordem.Recentes) salvosContexto else ordenar(salvosContexto.asReversed())
        buscarBiblioteca(ordenadas, organizacao, busca, filtro.audio, origemFiltro, grupoAtual != null)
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
    val comPrateleiras = naRaiz && previa
    val chavesOrdem = remember(comPrateleiras, listasProprias.isEmpty(), porArtista.isEmpty(), porContinuar.isEmpty(), linhasDeGrupo, mostrarContagem, semResultados, linhasDeVideo, linhasDeAudio, videosExpansiveis, audiosExpansiveis) {
        buildList {
            add("cabecalho")
            if (mostrarContagem) add("contagem")
            if (semResultados) add("vazio")
            if (comPrateleiras) {
                if (porContinuar.isNotEmpty()) add("continuar")
                if (listasProprias.isNotEmpty()) add("listas")
                if (porArtista.isNotEmpty()) add("artistas")
            }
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

    fun abrir(midia: Midia) = aoAbrir(midia, videos.filter { it.id !in indisponiveis }, grupoAtual != null)

    /** Estado e ações de um item, iguais na grade e na lista. */
    @Composable
    fun item(midia: Midia): ItemVisivel {
        val acessivel = midia.id !in indisponiveis
        val atual = midia.id == tocandoId
        val tocarEste = {
            when {
                !acessivel -> abrir(midia)
                midia.audio && atual -> aoAlternarReproducao()
                midia.audio -> aoTocarAudios(audios, audios.indexOfFirst { it.id == midia.id }.coerceAtLeast(0), acompanhar)
                else -> abrir(midia)
            }
        }
        return ItemVisivel(
            midia, imagemDaLinha(midia, imagem), acessivel, atual, atual && reproduzindo,
            selecionando, midia.id in marcadosSet, novo = midia.concluido > novosDesde, termo, pontos[midia.id]?.fracao ?: 0f, gostos[midia.id]?.favorita == true,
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
                else ItemMenu("Reproduzir", Simbolo.Reproduzir) { abrir(midia) }).takeIf { acessivel },
                ItemMenu("Abrir em outro app", Simbolo.AbrirFora) { aoAbrirFora(midia) }.takeIf { acessivel },
                ItemMenu("Tocar a seguir", Simbolo.TocarASeguir) { aoTocarASeguir(listOf(midia)) }.takeIf { midia.audio && acessivel && filaAtiva && !atual },
                ItemMenu("Adicionar à fila de reprodução", Simbolo.AdicionarFila) { aoAdicionarAFila(listOf(midia)) }.takeIf { midia.audio && acessivel && filaAtiva && !atual },
                (gostos[midia.id]?.favorita == true).let { sim ->
                    ItemMenu(if (sim) "Tirar das favoritas" else "Marcar como favorita", if (sim) Simbolo.CoracaoCheio else Simbolo.Coracao) { tato.marcar(); aoFavoritar(listOf(midia.id), !sim) }
                },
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
                                MenuAcoes(if (listaAberta != null) "Ações da lista" else "Ações da coleção", if (listaAberta != null) listOf(
                                    ItemMenu("Selecionar tudo", Simbolo.Selecionar) { selecionados = elegiveis.map { it.id } },
                                ) else listOf(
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
                        if (!selecionando && audios.isEmpty() && encontrados.any { it.audio }) Text(
                            "Os áudios daqui estão sem acesso agora.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (salvos.isNotEmpty()) MaterialTheme(colorScheme = tema, typography = MaterialTheme.typography) { CampoDeBusca(busca, if (grupoAtual == null) "Buscar na biblioteca" else if (listaAberta != null) "Buscar nesta lista" else "Buscar nesta coleção") { selecionados = emptyList(); busca = it } }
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
                        explicarVazio(salvos, salvosContexto, organizacao, busca, filtro.audio, origemFiltro, grupoAtual != null, aoImportar != null, editavel = listaAberta == null)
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
            if (comPrateleiras) {
                if (porContinuar.isNotEmpty()) item("continuar") {
                    PrateleiraContinuar(porContinuar, pontos, imagem, lugarNaLista()) { midia -> if (midia.audio) aoTocarAudios(listOf(midia), 0, false) else aoAbrir(midia, listOf(midia), false) }
                }
                if (listasProprias.isNotEmpty()) item("listas") { AtalhosDaBiblioteca(listasProprias, lugarNaLista(), abertura::medir, ::abrirGrupo) }
                if (porArtista.isNotEmpty()) item("artistas") { PrateleiraDeArtistas(porArtista, imagem, lugarNaLista(), abertura::medir, ::abrirGrupo) }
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
                todasFavoritas = marcadasMidias.isNotEmpty() && marcadasMidias.all { gostos[it.id]?.favorita == true },
                aoFavoritar = {
                    aoFavoritar(marcadasMidias.map { it.id }, !marcadasMidias.all { gostos[it.id]?.favorita == true })
                    selecionados = emptyList()
                },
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

/** "12 vídeos · 150 áudios · 1,4 GB" */
internal fun resumirBiblioteca(salvos: List<Midia>): String {
    if (salvos.isEmpty()) return "Suas mídias baixadas no dispositivo."
    val videos = salvos.count { !it.audio }
    val audios = salvos.size - videos
    return semQuebra(listOfNotNull(
        videos.takeIf { it > 0 }?.let { if (it == 1) "1 vídeo" else "$it vídeos" },
        audios.takeIf { it > 0 }?.let { if (it == 1) "1 áudio" else "$it áudios" },
        salvos.sumOf { it.tamanho }.takeIf { it > 0 }?.let(::tamanho),
    ).joinToString(" · "))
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

@Composable
private fun RecolherSecao(nome: String, aoRecolher: () -> Unit) = IconButton(onClick = aoRecolher) { SetaDeAbrir(true, "Recolher $nome", cor = MaterialTheme.colorScheme.primary) }

@Composable
internal fun TituloSecao(titulo: String, modifier: Modifier = Modifier) {
    Text(titulo, modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
