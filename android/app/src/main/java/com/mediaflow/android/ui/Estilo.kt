package com.mediaflow.android.ui

import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalView
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import com.mediaflow.android.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.mediaflow.android.biblioteca.Midia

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
    titleSmall = TextStyle(fontFamily = Texto, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontFamily = Texto, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Texto, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Texto, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Texto, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = Texto, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
).let { t ->
    // Os estilos que só os componentes do Material usam também ficam na fonte do app.
    t.copy(displayLarge = t.displayLarge.copy(fontFamily = Condensada), displayMedium = t.displayMedium.copy(fontFamily = Condensada), displaySmall = t.displaySmall.copy(fontFamily = Condensada), headlineMedium = t.headlineMedium.copy(fontFamily = Condensada), labelSmall = t.labelSmall.copy(fontFamily = Texto))
}

internal val FormaCampo = RoundedCornerShape(10.dp)
private val RaioCapa = 10.dp
/** Capas: canto menor que o dos blocos que as contêm, para a imagem não perder as bordas. */
internal val FormaCapa = RoundedCornerShape(RaioCapa)
internal val FormaCapsula = RoundedCornerShape(percent = 50)
internal val FormaBotao = RoundedCornerShape(12.dp)
internal val FormaCartao = RoundedCornerShape(12.dp)
internal val FormaPainel = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
internal val Margem = 16.dp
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

internal object Simbolo {
    /** Marca do MediaFlow: "m" de traço contínuo com a perna final em seta de download. */
    val Marca = ImageVector.Builder("Marca", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(TracoDaMarca).toNodes(),
        stroke = SolidColor(Color.Black), strokeLineWidth = 2.98f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
    /** O mesmo traço, para desenhar grande ao fundo do painel de entrada. */
    const val TracoDaMarca = "M2.5,18.426 V9.113 A3.912,3.912 0 0 1 10.324,9.113 V16.191 M10.324,9.113 A3.912,3.912 0 0 1 18.147,9.113 V18.799 M14.794,15.446 L18.147,18.799 L21.5,15.446"
    val Link = traco("Link", "M10,14a4.2,4.2 0,0 0,6 .4l3,-3a4.2,4.2 0,0 0,-6 -6l-1.2,1.2M14,10a4.2,4.2 0,0 0,-6 -.4l-3,3a4.2,4.2 0,0 0,6 6l1.2,-1.2")
    val Colar = traco("Colar", "M8.5,5H8a3.2,3.2 0,0 0,-3.2 3.2v8.9a3.2,3.2 0,0 0,3.2 3.2h8a3.2,3.2 0,0 0,3.2 -3.2V8.2A3.2,3.2 0,0 0,16 5h-.5M9.8,3.4h4.4v3.2H9.8zM12,10.4v6M9.4,13.9l2.6,2.6 2.6,-2.6")
    val Baixar = traco("Baixar", "M12,3.5v11.4M7.8,10.9L12,15.1l4.2,-4.2M4.5,15.6v1.5a3.4,3.4 0,0 0,3.4 3.4h8.2a3.4,3.4 0,0 0,3.4 -3.4v-1.5")
    /** Tesoura: baixar só um trecho. */
    val Recortar = traco("Recortar", "M6.4,9.2a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4zM6.4,20.2a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4zM8.5,8.2L19.5,18.2M8.5,15.8L12,12.6M15,9.9L19.5,5.8")
    val Pasta = traco("Pasta", "M3.6,11.2V7.4a2.9,2.9 0,0 1,2.9 -2.9h2.6c.9,0 1.7,.4 2.2,1.1l.9,1.2h5.3a2.9,2.9 0,0 1,2.9 2.9v6.9a2.9,2.9 0,0 1,-2.9 2.9h-11a2.9,2.9 0,0 1,-2.9 -2.9v-1.4")
    val Filme = traco("Filme", "M20.4,12v3.4a3.4,3.4 0,0 1,-3.4 3.4H7a3.4,3.4 0,0 1,-3.4 -3.4V8.6A3.4,3.4 0,0 1,7 5.2h10a3.4,3.4 0,0 1,3.4 3.4", cheio = "M10.2,9.1v5.8l4.9,-2.9z")
    val Nota = traco("Nota", "M9.2,17.2V6.9l9.6,-2.3v10.3M9.2,17.2a2.7,2.7 0,1 1,-5.4 0,2.7 2.7,0 0,1 5.4,0zM18.8,14.9a2.7,2.7 0,1 1,-5.4 0,2.7 2.7,0 0,1 5.4,0z")
    /** O mosaico de capas, resumido em três peças. */
    val Biblioteca = traco("Biblioteca", "M6.3,4.4h2.6a2.3,2.3 0,0 1,2.3 2.3v10.6a2.3,2.3 0,0 1,-2.3 2.3H6.3A2.3,2.3 0,0 1,4 17.3V6.7A2.3,2.3 0,0 1,6.3 4.4zM16.7,4.4h1.6a2.1,2.1 0,0 1,2.1 2.1v1.8a2.1,2.1 0,0 1,-2.1 2.1h-1.6a2.1,2.1 0,0 1,-2.1 -2.1V6.5a2.1,2.1 0,0 1,2.1 -2.1zM16.7,13.6h1.6a2.1,2.1 0,0 1,2.1 2.1v1.8a2.1,2.1 0,0 1,-2.1 2.1h-1.6a2.1,2.1 0,0 1,-2.1 -2.1v-1.8a2.1,2.1 0,0 1,2.1 -2.1z")
    /** Levar e trazer a biblioteca: importar e exportar. */
    val Transferir = traco("Transferir", "M8,19.5V5M4.3,8.7L8,5l3.7,3.7M16,4.5V19M12.3,15.3L16,19l3.7,-3.7")
    val Renomear = traco("Renomear", "M4.6,19.4l.9,-4.1L15.6,5.2a2.25,2.25 0,0 1,3.2 3.2L8.7,18.5zM13.2,7.6l3.2,3.2")
    /** As camadas ganham ou perdem uma peça: pôr na coleção, tirar dela. */
    val Agrupar = traco("Agrupar", "M10.8,20H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-3.6a2.8,2.8 0,0 1,2.8 -2.8h9.6a2.8,2.8 0,0 1,2.6 1.8M6.6,7.3h10.8M8.9,3.9h6.2M17.4,15v6M14.4,18h6")
    val Separar = traco("Separar", "M10.8,20H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-3.6a2.8,2.8 0,0 1,2.8 -2.8h9.6a2.8,2.8 0,0 1,2.6 1.8M6.6,7.3h10.8M8.9,3.9h6.2M14.4,17.6h6")
    val Exportar = traco("Exportar", "M12,15V3.8M7.8,8L12,3.8l4.2,4.2M4.5,15.6v1.5a3.4,3.4 0,0 0,3.4 3.4h8.2a3.4,3.4 0,0 0,3.4 -3.4v-1.5")
    val Expandir = traco("Expandir", "M6.5,9.5l5.5,5.5 5.5,-5.5")
    val Recolher = traco("Recolher", "M6.5,14.5L12,9l5.5,5.5")
    val Avancar = traco("Avancar", "M9.5,6.5L15,12l-5.5,5.5")
    val Voltar = traco("Voltar", "M19.5,12H4.8M10.6,6.2L4.8,12l5.8,5.8")
    val Topo = traco("Topo", "M12,19.5V4.8M6.2,10.6L12,4.8l5.8,5.8")
    /** Trazer para o app o que já está no aparelho. */
    val Importar = traco("Importar", "M12,5v14M5,12h14")
    val Fechar = traco("Fechar", "M6.5,6.5l11,11M17.5,6.5l-11,11")
    val Visto = traco("Visto", "M5,12.8l4.4,4.4L19,7.4", espessura = 2.2f)
    val Arrastar = traco("Arrastar", "M5,9.5h14M5,14.5h14")
    val Mais = traco("Mais", "M12,5.6v.01M12,12v.01M12,18.4v.01", espessura = 3.2f)
    val Buscar = traco("Buscar", "M17.6,11a6.6,6.6 0,1 1,-3.6 -5.9M15.8,15.8l4.4,4.4")
    /** Do maior para o menor, com o sentido ao lado. */
    val Ordenar = traco("Ordenar", "M4.2,6.8h9.4M4.2,12h6.4M4.2,17.2h3.6M17.2,6.4v11.4M13.6,14.4l3.6,3.6 3.6,-3.6")
    val Ajustes = traco("Ajustes", "M4,8h6.3M15.7,8H20M13,10.7a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4zM4,16h2.8M12.2,16H20M9.5,18.7a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4z")
    val Sino = traco("Sino", "M6.4,10.1a5.6,5.6 0,0 1,11.2 0v2.6l1.7,3.3H4.7l1.7,-3.3zM9.8,19.3a2.5,2.5 0,0 0,4.4 0")
    val Atualizar = traco("Atualizar", "M19.6,12a7.6,7.6 0,1 1,-2.3 -5.4l2.3,2.3M19.6,4.4v4.5h-4.5")
    val Selecionar = traco("Selecionar", "M4.4,8.4V7.2a2.8,2.8 0,0 1,2.8 -2.8h1.2M15.6,4.4h1.2a2.8,2.8 0,0 1,2.8 2.8v1.2M19.6,15.6v1.2a2.8,2.8 0,0 1,-2.8 2.8h-1.2M8.4,19.6H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-1.2M8.4,12.2l2.5,2.5 4.7,-5")
    val Camadas = traco("Camadas", "M7.2,10.8h9.6a2.8,2.8 0,0 1,2.8 2.8v3.6a2.8,2.8 0,0 1,-2.8 2.8H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-3.6a2.8,2.8 0,0 1,2.8 -2.8zM6.6,7.3h10.8M8.9,3.9h6.2")
    val Info = traco("Info", "M12,3.7a8.3,8.3 0,1 1,-6.4 3M12,11.4v4.8M12,7.9v.01")
    val Aviso = traco("Aviso", "M10.2,4.9L3.6,16.5a2.1,2.1 0,0 0,1.8 3.1h13.2a2.1,2.1 0,0 0,1.8 -3.1L13.8,4.9a2.1,2.1 0,0 0,-3.6 0zM12,9.6v3.6M12,16.3v.01")
    val Reproduzir = traco("Reproduzir", "M8.4,6v12l9.6,-6z", espessura = 2.2f, cheio = "M8.4,6v12l9.6,-6z")
    val Pausa = traco("Pausa", "M8.4,6.6v10.8M15.6,6.6v10.8", espessura = 3.6f)
    val Proxima = traco("Proxima", "M6.6,6.6v10.8l8.2,-5.4zM18,6.4v11.2", cheio = "M6.6,6.6v10.8l8.2,-5.4z")
    val Anterior = traco("Anterior", "M17.4,6.6v10.8l-8.2,-5.4zM6,6.4v11.2", cheio = "M17.4,6.6v10.8l-8.2,-5.4z")
    val Aleatorio = traco("Aleatorio", "M3.8,7h2.3c1.7,0 3.3,.9 4.1,2.4l2.9,5.2A4.7,4.7 0,0 0,17.2 17H20M17.2,14.2L20,17l-2.8,2.8M3.8,17h2.3c1.3,0 2.5,-.5 3.4,-1.4M13.9,8.4A4.7,4.7 0,0 1,17.2 7H20M17.2,4.2L20,7l-2.8,2.8")
    val Repetir = traco("Repetir", "M4.4,11.4V10.2A3.6,3.6 0,0 1,8 6.6h11.2M16.4,3.8l2.8,2.8 -2.8,2.8M19.6,12.6v1.2a3.6,3.6 0,0 1,-3.6 3.6H4.8M7.6,14.6l-2.8,2.8 2.8,2.8")
    val RepetirUm = traco("RepetirUm", "M4.4,11.4V10.2A3.6,3.6 0,0 1,8 6.6h11.2M16.4,3.8l2.8,2.8 -2.8,2.8M19.6,12.6v1.2a3.6,3.6 0,0 1,-3.6 3.6H4.8M7.6,14.6l-2.8,2.8 2.8,2.8M11.2,10.8l1.3,-.9v4.2", espessura = 1.9f)
    val Fila = traco("Fila", "M4.4,6.4h15.2M4.4,12h8.2M4.4,17.6h6", cheio = "M15.4,12.6v6.8l5.2,-3.4z")
    val AdicionarFila = traco("AdicionarFila", "M4.4,6.4h15.2M4.4,12h7.2M4.4,17.6h5M16.8,13.4v7M13.3,16.9h7")
    val TocarASeguir = traco("TocarASeguir", "M4.4,4.6v4.9a3.6,3.6 0,0 0,3.6 3.6h3.4M8.8,10.2l2.9,2.9 -2.9,2.9M15.4,7h4.2M15.4,13.1h4.2M8.8,19.4h10.8")
    val AbrirFora = traco("AbrirFora", "M13.6,4.4h6v6M19.4,4.6L11.4,12.6M9.8,5.4H7.6a3.2,3.2 0,0 0,-3.2 3.2v7.8a3.2,3.2 0,0 0,3.2 3.2h7.8a3.2,3.2 0,0 0,3.2 -3.2v-2.2")
    val Excluir = traco("Excluir", "M4.4,7h15.2M9,6.8V5.8a2.2,2.2 0,0 1,2.2 -2.2h1.6A2.2,2.2 0,0 1,15 5.8v1M6.2,7.2l.8,10.4a2.9,2.9 0,0 0,2.9 2.7h4.2a2.9,2.9 0,0 0,2.9 -2.7l.8,-10.4")
    val Compartilhar = traco("Compartilhar", "M8.3,10.7l7.2,-3.9M8.3,13.3l7.2,3.9M8.6,12a2.5,2.5 0,1 1,-5 0,2.5 2.5,0 0,1 5,0zM20.4,5.6a2.5,2.5 0,1 1,-5 0,2.5 2.5,0 0,1 5,0zM20.4,18.4a2.5,2.5 0,1 1,-5 0,2.5 2.5,0 0,1 5,0z")
    val CirculoVazio = traco("CirculoVazio", "M21,12a9,9 0,1 1,-18 0,9 9,0 0,1 18,0z")
    val Confirmado = vetor("Confirmado", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM10,17l-5,-5 1.41,-1.41L10,14.17l7.59,-7.59L19,8l-9,9z")
    val Escudo = traco("Escudo", "M12,3.5l6.8,2.5v5.1c0,4.3 -2.8,7.8 -6.8,9.5 -4,-1.7 -6.8,-5.2 -6.8,-9.5V6zM9,11.9l2.2,2.2 3.9,-4.2")
    val Codigo = traco("Codigo", "M8.4,7l-4.8,5 4.8,5M15.6,7l4.8,5 -4.8,5M13.5,4.8l-3,14.4")
    val Documento = traco("Documento", "M13.4,3.7H8.2A3.2,3.2 0,0 0,5 6.9v10.2a3.2,3.2 0,0 0,3.2 3.2h7.6a3.2,3.2 0,0 0,3.2 -3.2V9.3zM13.4,3.9v3.2a2.2,2.2 0,0 0,2.2 2.2h3.2M8.8,13.2h6.4M8.8,16.6h3.6")
    val Coracao = traco("Coracao", "M12,19.8C7,16.4 3.6,13.2 3.6,9.2A4.5,4.5 0,0 1,12 7a4.5,4.5 0,0 1,8.4 2.2c0,4 -3.4,7.2 -8.4,10.6z")

    /**
     * O gesto da logo em todos os ícones: linha única de pontas redondas, com uma
     * abertura no contorno. [cheio] é a parte maciça (o triângulo de reproduzir).
     */
    private fun traco(nome: String, caminho: String, espessura: Float = 2f, cheio: String? = null) =
        ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f).apply {
            if (cheio != null) addPath(PathParser().parsePathString(cheio).toNodes(), fill = SolidColor(Color.Black))
            addPath(
                PathParser().parsePathString(caminho).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = espessura,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
            )
        }.build()

    private fun vetor(nome: String, caminho: String) = ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(caminho).toNodes(), fill = SolidColor(Color.Black))
        .build()
}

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
 * A capa ocupa o lugar que lhe dão e não opina no tamanho dele. Se a consulta prévia de medida chegasse
 * a ela, a altura ainda indefinida faria a imagem ser lida pequena e aparecer borrada.
 */
private object OcupaOLugar : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val peca = measurable.measure(constraints)
        return layout(peca.width, peca.height) { peca.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = 0
}

/** Capas mais altas que largas, já vistas: na volta à lista, elas aparecem direto na moldura certa. */
private val capasEmPe = android.util.LruCache<String, Boolean>(512)

/**
 * Preenche o lugar, cortando o que sobra. Um vídeo em pé num quadro deitado
 * perderia quase tudo: ele aparece inteiro, sobre ele mesmo desfocado.
 */
@Composable
private fun BoxScope.ImagemDaCapa(imagem: Any) {
    val chave = imagem.toString()
    var emPe by remember(chave) { mutableStateOf(capasEmPe.get(chave) == true) }
    var deitado by remember { mutableStateOf(false) }
    val emoldurada = emPe && deitado
    val lugar = Modifier.matchParentSize().then(OcupaOLugar)
    if (emoldurada) {
        val contexto = LocalContext.current
        // Lida com 16 pontos de largura e esticada: já sai desfocada, em qualquer Android e sem custo.
        val fundo = remember(chave) { ImageRequest.Builder(contexto).data(imagem).size(16).memoryCacheKey("fundo:$chave").build() }
        AsyncImage(
            fundo, contentDescription = null, modifier = lugar, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High,
            colorFilter = ColorFilter.tint(Color.Black.copy(alpha = .34f), BlendMode.SrcAtop),
        )
    }
    AsyncImage(
        imagem, contentDescription = null, modifier = lugar.onSizeChanged { deitado = it.width > it.height * 1.3f },
        contentScale = if (emoldurada) ContentScale.Fit else ContentScale.Crop,
        onSuccess = { val medida = it.painter.intrinsicSize; emPe = medida.width < medida.height * .8f; capasEmPe.put(chave, emPe) },
    )
}

/** Capa de uma mídia. Enquanto a imagem não chega, ou se não existe, o símbolo do tipo marca o lugar. */
@Composable
internal fun Miniatura(
    imagem: Any?, duracao: Long, audio: Boolean, modifier: Modifier = Modifier, forma: androidx.compose.ui.graphics.Shape = FormaCapa,
    /** Onde fica o símbolo quando não há imagem: com um nome escrito por cima, ele sobe. */
    simbolo: Alignment = Alignment.Center,
) {
    val cores = MaterialTheme.colorScheme
    val contorno = cores.onSurface.copy(alpha = .1f)
    Box(
        modifier.clip(forma).background(cores.surfaceVariant)
            // Contorno neutro por cima da imagem: capas claras não se dissolvem no fundo.
            .drawWithContent {
                drawContent()
                if (forma == FormaCapa) drawRoundRect(contorno, cornerRadius = CornerRadius(RaioCapa.toPx()), style = Stroke(1.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (audio) Simbolo.Nota else Simbolo.Filme, null, Modifier.align(simbolo), tint = cores.onSurfaceVariant)
        if (imagem != null) ImagemDaCapa(imagem)
        if (duracao > 0) {
            Text(
                duracao(duracao), Modifier.align(Alignment.BottomEnd).padding(5.dp)
                    .clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .78f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Capa que acompanha a mídia da consulta até o fim do download. Pedir só o
 * áudio não troca a imagem: ela ganha a marca da nota, e a mídia continua
 * reconhecível.
 */
@Composable
internal fun CapaDaMidia(
    imagem: Any?, duracao: Long, audio: Boolean, modifier: Modifier = Modifier, forma: androidx.compose.ui.graphics.Shape = FormaCapa,
) {
    Box(modifier) {
        Miniatura(imagem, duracao, audio, Modifier.matchParentSize(), forma)
        androidx.compose.animation.AnimatedVisibility(
            audio && imagem != null, Modifier.align(Alignment.BottomStart).padding(5.dp),
            enter = androidx.compose.animation.scaleIn(Movimento.molaToque()) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut(),
        ) {
            Box(Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .78f)), contentAlignment = Alignment.Center) {
                Icon(Simbolo.Nota, null, Modifier.size(15.dp), tint = Color.White)
            }
        }
    }
}

/** Números e o que eles contam ("320 kbps", "21,4 MB", "3 vídeos") não quebram entre linhas. */
internal fun semQuebra(texto: String): String = texto.replace(Quantidade, "$1\u00A0$2")
private val Quantidade = Regex("""(\d) (kbps|KB|MB|GB|B|min|s|vídeos?|áudios?)(?![\p{L}\d])""")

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
) {
    val cores = MaterialTheme.colorScheme
    val foco = remember { FocusRequester() }
    if (focar) LaunchedEffect(Unit) { foco.requestFocus() }
    TextField(
        valor, aoMudar, modifier.fillMaxWidth().focusRequester(foco), singleLine = true, shape = FormaBotao, textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(rotulo, style = MaterialTheme.typography.bodyLarge) }, leadingIcon = icone?.let { { Icon(it, null) } },
        trailingIcon = if (valor.isNotEmpty()) ({ AcaoFechar("Limpar") { aoMudar("") } }) else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { aoConcluir() }),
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
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), content = cabecalho)
    opcoes.partition { !it.destrutivo }.toList().filter { it.isNotEmpty() }.forEach { grupo ->
        Spacer(Modifier.height(10.dp))
        Bloco {
            grupo.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().background(cores.surfaceVariant).clickable(role = Role.Button) { sair(item.acao) }
                        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (item.icone != null) Icon(item.icone, null, Modifier.size(22.dp), tint = if (item.destrutivo) cores.error else cores.primary)
                    Text(item.rotulo, style = MaterialTheme.typography.titleSmall, color = if (item.destrutivo) cores.error else cores.onSurface)
                }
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

private val PtBr = Locale.forLanguageTag("pt-BR")
private fun numero(valor: Number, decimais: Int) = NumberFormat.getNumberInstance(PtBr).apply {
    maximumFractionDigits = decimais
}.format(valor)

internal fun tamanho(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "${numero(bytes / 1_000_000_000.0, 1)} GB"
    bytes >= 1_000_000 -> "${numero(bytes / 1_000_000.0, 1)} MB"
    bytes >= 1_000 -> "${numero(bytes / 1_000.0, 1)} KB"
    else -> "${numero(bytes.coerceAtLeast(0), 0)} B"
}

internal fun duracao(segundos: Long): String {
    val horas = segundos / 3600
    val minutos = (segundos / 60 % 60).toString().padStart(if (horas > 0) 2 else 1, '0')
    val segundosDia = (segundos % 60).toString().padStart(2, '0')
    return if (horas > 0) "$horas:$minutos:$segundosDia" else "$minutos:$segundosDia"
}

internal fun restante(segundos: Long): String = when {
    segundos >= 3600 -> "${segundos / 3600} h ${segundos / 60 % 60} min"
    segundos >= 60 -> "${segundos / 60} min ${segundos % 60} s"
    else -> "$segundos s"
}

/** "agora", "há 5 min", "há 3 h", "ontem", "há 4 dias"; depois de um mês, a data. */
internal fun haQuanto(instante: Long, agora: Long): String {
    val minutos = ((agora - instante) / 60_000).coerceAtLeast(0)
    val horas = minutos / 60
    val dias = horas / 24
    return when {
        minutos < 1 -> "agora"
        minutos < 60 -> "há $minutos min"
        horas < 24 -> "há $horas h"
        dias == 1L -> "ontem"
        dias < 31 -> "há $dias dias"
        else -> java.time.Instant.ofEpochMilli(instante).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .format(DateTimeFormatter.ofPattern("d 'de' MMM", PtBr))
    }
}

internal fun visualizacoes(quantidade: Long): String = when {
    quantidade >= 1_000_000 -> "${numero(quantidade / 1_000_000.0, 1)} mi de visualizações"
    quantidade >= 1_000 -> "${numero(quantidade / 1_000.0, 1)} mil visualizações"
    quantidade == 1L -> "1 visualização"
    else -> "$quantidade visualizações"
}

internal fun dataPublicacao(valor: String): String = runCatching {
    LocalDate.parse(valor, DateTimeFormatter.BASIC_ISO_DATE)
        .format(DateTimeFormatter.ofPattern("d 'de' MMM 'de' uuuu", PtBr))
}.getOrDefault("")


/** Última imagem conhecida de cada mídia: ao voltar para uma lista, as capas já estão no primeiro quadro. */
private val imagensConhecidas = android.util.LruCache<String, Any>(512)

/** Até quatro capas do agrupamento num quadrado; com menos de quatro, só a primeira. */
@Composable
internal fun MosaicoDeCapas(itens: List<Midia>, imagem: (Midia) -> Any?, modifier: Modifier) {
    val capas = remember(itens) { itens.distinctBy { it.miniatura.ifBlank { it.id } }.let { if (it.size >= 4) it.take(4) else it.take(1) } }
    if (capas.size < 4) {
        val primeira = capas.firstOrNull()
        Miniatura(primeira?.let { imagemDaLinha(it, imagem) }, 0, primeira?.audio == true, modifier)
        return
    }
    Column(modifier.clip(FormaCapa), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        capas.chunked(2).forEach { par ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                par.forEach { Miniatura(imagemDaLinha(it, imagem), 0, it.audio, Modifier.weight(1f).fillMaxHeight(), androidx.compose.ui.graphics.RectangleShape) }
            }
        }
    }
}

/** Uma playlist: as capas dela com as pontas de outras duas atrás, como um maço. */
@Composable
internal fun PilhaDeCapas(itens: List<Midia>, imagem: (Midia) -> Any?, modifier: Modifier = Modifier) {
    val atras = MaterialTheme.colorScheme.onSurface
    Column(modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.size(32.dp, 3.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(atras.copy(alpha = .14f)))
        Box(Modifier.size(44.dp, 3.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(atras.copy(alpha = .26f)))
        MosaicoDeCapas(itens, imagem, Modifier.size(56.dp))
    }
}

/** O acesso ao arquivo da miniatura fica fora da thread de composição. Vale também para áudios. */
@Composable
internal fun imagemDaLinha(midia: Midia, imagem: (Midia) -> Any?): Any? {
    val valor by produceState(imagensConhecidas.get(midia.id), midia.id, midia.miniatura, midia.estado, imagem) {
        value = withContext(Dispatchers.IO) { imagem(midia) }?.also { imagensConhecidas.put(midia.id, it) }
    }
    return valor
}
