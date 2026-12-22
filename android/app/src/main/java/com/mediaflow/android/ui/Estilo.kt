package com.mediaflow.android.ui

import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalView
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import com.mediaflow.android.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

private val Vermelho = Color(0xffb4232c)

private val Pressionado = Color(0xff961d25)

private val Tinta = Color(0xff1f1819)

/**
 * Cores: o vermelho da logo abre o app e marca o que está escolhido, ativo ou
 * é a ação principal. Os neutros têm um toque mínimo desse vermelho, para tudo
 * parecer da mesma família sem disputar com as capas. Fundo e superfície são
 * iguais; os blocos usam surfaceVariant.
 */
internal val Claro = lightColorScheme(
    primary = Vermelho,
    onPrimary = Color.White,
    primaryContainer = Color(0xfff3e9e9),
    onPrimaryContainer = Tinta,
    secondary = Color(0xff6a5d5f),
    onSecondary = Color.White,
    secondaryContainer = Color(0xfff9f4f4),
    onSecondaryContainer = Tinta,
    background = Color.White,
    onBackground = Tinta,
    surface = Color.White,
    onSurface = Tinta,
    surfaceVariant = Color(0xfff9f4f4),
    onSurfaceVariant = Color(0xff6a5d5f),
    surfaceContainer = Color(0xfff9f4f4),
    surfaceContainerLow = Color(0xfffcf9f9),
    surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color(0xfffbf6f6),
    surfaceContainerHighest = Color(0xffeee3e3),
    surfaceBright = Color.White,
    surfaceDim = Color(0xffe6dada),
    surfaceTint = Vermelho,
    inverseSurface = Color(0xff2c2324),
    inverseOnSurface = Color(0xfffcf9f9),
    tertiary = Color(0xff6a5d5f),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xfff3e9e9),
    onTertiaryContainer = Tinta,
    outline = Color(0xff918384),
    outlineVariant = Color(0xffede3e3),
    error = Color(0xff9c1c28),
    onError = Color.White,
    errorContainer = Color(0xfffbe6e7),
    onErrorContainer = Color(0xff74141e),
    inversePrimary = Color(0xffff8f94),
)

internal val Escuro = darkColorScheme(
    primary = Color(0xffff7378),
    onPrimary = Color(0xff3d0408),
    primaryContainer = Color(0xff393031),
    onPrimaryContainer = Color(0xfff5efef),
    secondary = Color(0xffc9bcbd),
    onSecondary = Color(0xff2a2324),
    secondaryContainer = Color(0xff2a2324),
    onSecondaryContainer = Color(0xfff5efef),
    background = Color(0xff171313),
    onBackground = Color(0xfff5efef),
    surface = Color(0xff171313),
    onSurface = Color(0xfff5efef),
    surfaceVariant = Color(0xff2a2324),
    onSurfaceVariant = Color(0xffc4b7b8),
    surfaceContainer = Color(0xff2a2324),
    surfaceContainerLow = Color(0xff1e1919),
    surfaceContainerLowest = Color(0xff0f0c0c),
    surfaceContainerHigh = Color(0xff241e1f),
    surfaceContainerHighest = Color(0xff443a3b),
    surfaceBright = Color(0xff443a3b),
    surfaceDim = Color(0xff171313),
    surfaceTint = Color(0xffff7378),
    inverseSurface = Color(0xfff0e8e8),
    inverseOnSurface = Color(0xff241e1f),
    tertiary = Color(0xffc9bcbd),
    onTertiary = Color(0xff2a2324),
    tertiaryContainer = Color(0xff393031),
    onTertiaryContainer = Color(0xfff5efef),
    outline = Color(0xff9a8d8e),
    outlineVariant = Color(0xff3b3233),
    error = Color(0xffffb3b7),
    onError = Color(0xff631c13),
    errorContainer = Color(0xff47272b),
    onErrorContainer = Color(0xffffdadc),
    inversePrimary = Vermelho,
)

/**
 * A Roboto vem no app: a fonte que a pessoa ou o fabricante põe no aparelho não
 * muda o desenho das telas. Um arquivo por peso, e não o variável, que em
 * alguns Androids sai todo em negrito.
 */
private val Texto = FontFamily(
    Font(R.font.roboto_normal, FontWeight.Normal), Font(R.font.roboto_media, FontWeight.Medium),
    Font(R.font.roboto_seminegrito, FontWeight.SemiBold), Font(R.font.roboto_negrito, FontWeight.Bold),
)

/** Nomes de publicações são longos: a condensada põe mais texto por linha num corpo maior. */
private val Condensada = FontFamily(Font(R.font.roboto_condensada_media, FontWeight.Medium), Font(R.font.roboto_condensada_negrito, FontWeight.Bold))

/**
 * Escala: títulos (30, 26, 21 e 18 sp) em condensada, texto corrido e
 * controles na largura normal. O tamanho é o mesmo em todo aparelho
 * ([comTamanhoPadrao]).
 */
internal val Tipografia = Typography(
    headlineLarge = TextStyle(fontFamily = Condensada, fontSize = 30.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = Condensada, fontSize = 26.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = Condensada, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontFamily = Condensada, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontFamily = Texto, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontFamily = Texto, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Texto, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Texto, fontSize = 14.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = Texto, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = Texto, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
).let { t ->
    // Os estilos que só os componentes do Material usam também ficam na fonte do app.
    t.copy(displayLarge = t.displayLarge.copy(fontFamily = Condensada), displayMedium = t.displayMedium.copy(fontFamily = Condensada), displaySmall = t.displaySmall.copy(fontFamily = Condensada), headlineMedium = t.headlineMedium.copy(fontFamily = Condensada), labelSmall = t.labelSmall.copy(fontFamily = Texto))
}

internal val FormaCampo = RoundedCornerShape(10.dp)

internal val RaioCapa = 10.dp

/** Capas: canto menor que o dos blocos que as contêm, para a imagem não perder as bordas. */
internal val FormaCapa = RoundedCornerShape(RaioCapa)

internal val FormaCapsula = RoundedCornerShape(percent = 50)

internal val FormaBotao = RoundedCornerShape(12.dp)

internal val FormaCartao = RoundedCornerShape(12.dp)

internal val FormaPainel = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

internal val Margem = 16.dp
/** Entre um título e o que o explica: perto o bastante para ser um par, longe o bastante para não colar. */
internal val EntreTextos = 4.dp

/** Tamanho da janela do app (não da tela física): vale também em tela dividida e janela livre. */
@Composable
internal fun tamanhoDaJanela(): androidx.compose.ui.unit.DpSize {
    val janela = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { androidx.compose.ui.unit.DpSize(janela.width.toDp(), janela.height.toDp()) }
}

/** Diálogos no mesmo raio dos blocos do app. */
internal val Formas = Shapes(extraLarge = RoundedCornerShape(20.dp))

/** As listas deixam meia tela pronta à frente e atrás: a rolagem não espera um item ser montado. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal val JanelaDaLista = androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(aheadFraction = .5f, behindFraction = .5f)

/** Altura mínima de qualquer alvo de toque. */
internal val AlvoMinimo = 48.dp

/** Largura máxima do conteúdo em telas largas e na horizontal. */
internal val LarguraMaxima = 600.dp

/** Altura coberta pela doca: as listas rolam por baixo dela e terminam acima. */
internal val LocalFolga = staticCompositionLocalOf { 0.dp }

/** Largura útil da tela aberta: maior na biblioteca de um tablet, que mostra mais colunas. */
internal val LocalLargura = staticCompositionLocalOf { LarguraMaxima }

/** Vermelho da marca, igual nos dois temas (capas de áudio e arte do player). */
internal val VermelhoMarca = Vermelho

/** Raio externo e interno das listas segmentadas (itens separados por 2 dp, cantos internos menores). */
internal val RaioSegmentoExterno = 18.dp

internal val RaioSegmentoInterno = 2.dp

/**
 * Forma de um item de lista segmentada: o primeiro e o último arredondam o
 * lado de fora do grupo; os do meio ficam quase retos.
 */
internal fun formaSegmento(primeiro: Boolean, ultimo: Boolean): RoundedCornerShape {
    fun raio(externo: Boolean) = if (externo) RaioSegmentoExterno else RaioSegmentoInterno
    return RoundedCornerShape(raio(primeiro), raio(primeiro), raio(ultimo), raio(ultimo))
}

/**
 * Verde de "concluído", só para a confirmação de um download pronto. Não há
 * verde no Material do app; ele segue o tema pela luminância do fundo.
 */
internal val ColorScheme.sucesso: Color
    get() = if (background.luminance() < .5f) Color(0xff86d9a8) else Color(0xff1d7a4b)

internal val ColorScheme.sucessoContainer: Color
    get() = if (background.luminance() < .5f) Color(0xff1f3a2b) else Color(0xffdcf2e4)

/** Base da doca: um degrau acima do fundo, para ela flutuar sem pesar. */
internal val ColorScheme.doca: Color
    get() = if (background.luminance() < .5f) Color(0xff2a2324) else Color.White

/** Aba escolhida: o vermelho da logo bem diluído, com o ícone e o rótulo nele por inteiro. */
internal val ColorScheme.abaEscolhida: Color
    get() = if (background.luminance() < .5f) Color(0xff47272b) else Color(0xfffbe6e7)

@Composable
internal fun BotaoPrincipal(
    rotulo: String,
    icone: ImageVector,
    aoClicar: () -> Unit,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    carregando: Boolean = false,
    /** O que a ação vai produzir ("1080p, ≈ 41 MB"), do lado oposto ao rótulo. */
    detalhe: String? = null,
    forma: androidx.compose.ui.graphics.Shape = FormaBotao,
) {
    val interacao = remember { MutableInteractionSource() }
    val pressionado by interacao.collectIsPressedAsState()
    Button(
        onClick = aoClicar, modifier = modifier.fillMaxWidth().heightIn(min = 54.dp).pressionavel(interacao, .98f),
        enabled = habilitado && !carregando, shape = forma, interactionSource = interacao,
        colors = ButtonDefaults.buttonColors(containerColor = if (pressionado) Pressionado else Vermelho, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
    ) {
        // Ícone e indicador de carregamento trocam sem salto.
        androidx.compose.animation.Crossfade(carregando, label = "botao-carregando") { ocupado ->
            if (ocupado) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(icone, null, Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        if (detalhe.isNullOrBlank()) Text(rotulo, style = MaterialTheme.typography.labelLarge)
        else {
            Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Text(detalhe, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = Color.White.copy(alpha = .86f))
        }
    }
}

@Composable
internal fun CabecalhoTela(titulo: String, descricao: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        if (descricao != null) {
            Text(descricao, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Cabeçalho de seção de lista: "Vídeos (2)", "Na fila (3)", com ação opcional
 * à direita. Sem espaço (tela estreita ou fonte grande), a ação vai para a
 * linha de baixo em vez de espremer o título.
 */
@Composable
internal fun CabecalhoSecao(
    titulo: String,
    modifier: Modifier = Modifier,
    icone: ImageVector? = null,
    /** Quantidade ao lado do título, numa cápsula tonal ("Áudios  150"). */
    contagem: Int? = null,
    larguraMinima: Dp = 360.dp,
    acao: (@Composable RowScope.() -> Unit)? = null,
) {
    val rotulo: @Composable RowScope.() -> Unit = {
        if (icone != null) {
            Icon(icone, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
        }
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(titulo, style = MaterialTheme.typography.titleMedium)
            if (contagem != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "$contagem", Modifier.clip(FormaCapsula).background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val estreito = acao != null && maxWidth < larguraMinima
        if (estreito) {
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, content = rotulo)
                Row(verticalAlignment = Alignment.CenterVertically) { acao?.invoke(this) }
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = AlvoMinimo), verticalAlignment = Alignment.CenterVertically) {
                rotulo()
                acao?.invoke(this)
            }
        }
    }
}

/** Itens relacionados numa superfície só, separados por divisores discretos (sem cartão dentro de cartão). */
@Composable
internal fun GrupoLista(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Column(content = conteudo)
    }
}

/**
 * Lista segmentada: cada item numa superfície própria, separados por 2 dp,
 * com cantos externos arredondados no primeiro e no último.
 */
@Composable
internal fun <T> ListaSegmentada(
    itens: List<T>,
    chave: (T) -> Any,
    modifier: Modifier = Modifier,
    conteudo: @Composable (T) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itens.forEachIndexed { i, item ->
            key(chave(item)) {
                Surface(Modifier.fillMaxWidth(), shape = formaSegmento(i == 0, i == itens.lastIndex), color = MaterialTheme.colorScheme.surface) {
                    conteudo(item)
                }
            }
        }
    }
}

@Composable
internal fun DivisorLista(recuo: Dp = 0.dp) =
    HorizontalDivider(Modifier.padding(start = recuo), color = MaterialTheme.colorScheme.outlineVariant)

/**
 * Aviso com ação para resolver (acesso, autorização, gravação, notificações).
 * Quando cabem, ou com espaço de sobra (tablet, horizontal), ícone, texto e ação
 * ficam numa linha; nos demais casos, o texto ocupa a largura toda e a ação vai para a
 * linha de baixo, alinhada à direita. O texto nunca é espremido pelo botão.
 */
@Composable
internal fun AvisoAcao(
    mensagem: String,
    modifier: Modifier = Modifier,
    acao: String? = null,
    grave: Boolean = true,
    aoAgir: () -> Unit = {},
) {
    val cores = MaterialTheme.colorScheme
    val fundo = if (grave) cores.errorContainer else cores.secondaryContainer
    val texto = if (grave) cores.onErrorContainer else cores.onSecondaryContainer
    val corAcao = if (grave) cores.onErrorContainer else cores.primary
    Surface(modifier.fillMaxWidth(), shape = FormaBloco, color = fundo) {
        BoxWithConstraints {
            val densidade = LocalDensity.current
            val medidor = rememberTextMeasurer()
            val estilo = MaterialTheme.typography.bodyMedium
            val estiloDaAcao = MaterialTheme.typography.labelLarge
            // Ícone, vãos e a borda do botão somam 88 dp.
            val cabe = remember(mensagem, acao, maxWidth, densidade, estilo) {
                val largura = medidor.measure(mensagem, estilo, softWrap = false).size.width + medidor.measure(acao.orEmpty(), estiloDaAcao, softWrap = false).size.width
                with(densidade) { largura.toDp() } + 88.dp <= maxWidth
            }
            val emLinha = acao == null || cabe || maxWidth >= 480.dp
            val corpo: @Composable RowScope.() -> Unit = {
                Icon(if (grave) Simbolo.Aviso else Simbolo.Info, null, Modifier.size(20.dp), tint = texto)
                Spacer(Modifier.width(12.dp))
                Text(mensagem, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = texto)
            }
            if (emLinha) {
                Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    corpo()
                    if (acao != null) {
                        TextButton(onClick = aoAgir, modifier = Modifier.heightIn(min = AlvoMinimo)) { Text(acao, color = corAcao) }
                    }
                }
            } else {
                Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 4.dp, bottom = 2.dp)) {
                    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.Top, content = corpo)
                    TextButton(
                        onClick = aoAgir, modifier = Modifier.align(Alignment.End).heightIn(min = AlvoMinimo),
                    ) { Text(acao.orEmpty(), color = corAcao) }
                }
            }
        }
    }
}

/** Seletor compacto em menu ("Todas as origens ▾", "Mais recentes ▾"). */
@Composable
internal fun <T> MenuSelecao(
    rotulo: String,
    descricao: String,
    opcoes: List<T>,
    rotuloDe: (T) -> String,
    aoSelecionar: (T) -> Unit,
    modifier: Modifier = Modifier,
    icone: (@Composable (T) -> Unit)? = null,
) {
    var aberto by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            onClick = { aberto = true }, shape = FormaCampo, color = MaterialTheme.colorScheme.surfaceVariant,
            // Visual compacto (32 dp, como os filtros); o alvo de toque continua com 48 dp pelo tamanho mínimo interativo do Surface.
            modifier = Modifier.heightIn(min = 32.dp).semantics { contentDescription = "$descricao: $rotulo" },
        ) {
            Row(Modifier.padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(rotulo, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(4.dp))
                SetaDeAbrir(aberto, modifier = Modifier.size(20.dp), cor = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(
            expanded = aberto, onDismissRequest = { aberto = false },
            shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp,
        ) {
            opcoes.forEach { item ->
                DropdownMenuItem(
                    text = { Text(rotuloDe(item)) }, onClick = { aberto = false; aoSelecionar(item) },
                    leadingIcon = icone?.let { { it(item) } },
                )
            }
        }
    }
}

/**
 * Coberta por outra tela, a de baixo some para o leitor de tela. Quando ela volta a aparecer, ele é avisado: se a
 * troca aconteceu com o app fora de vista, o Compose não avisa, e o leitor continuaria com a versão vazia.
 */
@Composable
internal fun Modifier.foraDaLeitura(coberta: Boolean): Modifier {
    val vista = LocalView.current
    LifecycleResumeEffect(coberta, vista) {
        val aviso = Runnable { vista.parent?.notifySubtreeAccessibilityStateChanged(vista, vista, AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE) }
        vista.postDelayed(aviso, 300)
        onPauseOrDispose { vista.removeCallbacks(aviso) }
    }
    return if (coberta) clearAndSetSemantics { } else this
}

/** Montada, mas fora de vista ou coberta: o teclado físico não entra nela. */
internal fun Modifier.semFoco(oculta: Boolean): Modifier =
    focusProperties { onEnter = { if (oculta) cancelFocusChange() } }.focusGroup()

/** Item do menu ⋮: rótulo, ícone opcional e, para apagar algo, a cor de erro. */
internal class ItemMenu(val rotulo: String, val icone: ImageVector? = null, val destrutivo: Boolean = false, val acao: () -> Unit)

@Composable
internal fun Acoes(
    descricao: String,
    opcoes: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
) = MenuAcoes(descricao, opcoes.map { (rotulo, acao) -> ItemMenu(rotulo, acao = acao) }, modifier)

@Composable
internal fun MenuAcoes(descricao: String, opcoes: List<ItemMenu>, modifier: Modifier = Modifier, corIcone: Color = Color.Unspecified) {
    var aberto by remember { mutableStateOf(false) }
    val cores = MaterialTheme.colorScheme
    // Um menu de uma opção só é um toque a mais: a ação aparece no lugar dos três pontos.
    val unica = opcoes.singleOrNull()?.takeIf { it.icone != null && !it.destrutivo }
    Box(modifier) {
        IconButton(onClick = { if (unica != null) unica.acao() else aberto = true }) {
            Icon(unica?.icone ?: Simbolo.Mais, unica?.rotulo ?: descricao, tint = if (corIcone == Color.Unspecified) cores.onSurfaceVariant else corIcone)
        }
        DropdownMenu(
            expanded = aberto, onDismissRequest = { aberto = false },
            shape = RoundedCornerShape(16.dp), containerColor = cores.doca, shadowElevation = 8.dp, border = BorderStroke(1.dp, cores.outlineVariant),
        ) {
            opcoes.forEach { item ->
                val cor = if (item.destrutivo) cores.error else cores.onSurface
                DropdownMenuItem(
                    text = { Text(item.rotulo, color = cor) },
                    onClick = { aberto = false; item.acao() },
                    leadingIcon = item.icone?.let { { Icon(it, null, Modifier.size(20.dp), tint = if (item.destrutivo) cores.error else cores.onSurfaceVariant) } },
                )
            }
        }
    }
}

/** Pino redondo dos controles deslizantes; cresce sob o dedo. */
@Composable
internal fun PinoDeslizante(interacao: MutableInteractionSource, habilitado: Boolean = true) {
    val cores = MaterialTheme.colorScheme
    val arrastando by interacao.collectIsDraggedAsState()
    val pressionado by interacao.collectIsPressedAsState()
    val escala by animateFloatAsState(if (arrastando || pressionado) 1.35f else 1f, Movimento.molaToque(), label = "pino")
    Box(
        Modifier.size(16.dp).graphicsLayer { scaleX = escala; scaleY = escala }.clip(FormaCapsula)
            .background(if (habilitado) cores.primary else cores.onSurface.copy(alpha = .38f)),
    )
}

/** Trilha fina, preenchida de [inicio] a [fim] (0 a 1). */
@Composable
internal fun TrilhaDeslizante(inicio: Float, fim: Float, habilitada: Boolean = true) {
    val cores = MaterialTheme.colorScheme
    val cheia = if (habilitada) cores.primary else cores.onSurface.copy(alpha = .38f)
    val vazia = cores.onSurface.copy(alpha = .2f)
    // Desenhada da direita para a esquerda nos idiomas que leem assim, como o próprio controle.
    val invertida = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val canto = CornerRadius(size.height / 2)
        drawRoundRect(vazia, cornerRadius = canto)
        val (a, b) = if (invertida) 1f - fim to 1f - inicio else inicio to fim
        if (b > a) drawRoundRect(cheia, Offset(size.width * a, 0f), Size(size.width * (b - a), size.height), canto)
    }
}

@Composable
internal fun AcaoFechar(descricao: String, aoClicar: () -> Unit) {
    IconButton(onClick = aoClicar) { Icon(Simbolo.Fechar, descricao) }
}
