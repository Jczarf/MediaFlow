package com.mediaflow.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.mediaflow.android.biblioteca.Midia

private val Vermelho = Color(0xffb4232c)
private val Pressionado = Color(0xff961d25)
private val TextoEscuro = Color(0xff20201e)

internal val Claro = lightColorScheme(
    primary = Vermelho,
    onPrimary = Color.White,
    primaryContainer = Color(0xfff5e1e3),
    onPrimaryContainer = Vermelho,
    secondary = Color(0xff5c5c57),
    onSecondary = Color.White,
    secondaryContainer = Color(0xfff1f1ef),
    onSecondaryContainer = TextoEscuro,
    background = Color(0xfff2f2f0),
    onBackground = TextoEscuro,
    surface = Color.White,
    onSurface = TextoEscuro,
    surfaceVariant = Color(0xfff1f1ef),
    onSurfaceVariant = Color(0xff5c5c57),
    surfaceContainer = Color(0xfff1f1ef),
    surfaceContainerLow = Color(0xfffafaf9),
    surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color(0xffeaeae7),
    surfaceContainerHighest = Color(0xffe1e1dd),
    surfaceBright = Color.White,
    surfaceDim = Color(0xffdeded9),
    surfaceTint = Vermelho,
    inverseSurface = Color(0xff30302d),
    inverseOnSurface = Color(0xfffafaf7),
    tertiary = Color(0xff5c5c57),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xffeaeae7),
    onTertiaryContainer = TextoEscuro,
    outline = Color(0xff8a8a83),
    outlineVariant = Color(0xffdadad5),
    error = Color(0xff982b21),
    onError = Color.White,
    errorContainer = Color(0xfffce5df),
    onErrorContainer = Color(0xff6f1b14),
    inversePrimary = Color(0xffffb3b8),
)

internal val Escuro = darkColorScheme(
    primary = Color(0xffffa2a8),
    onPrimary = Color(0xff630c15),
    primaryContainer = Color(0xff51262a),
    onPrimaryContainer = Color(0xffffb3b8),
    secondary = Color(0xffc8c8c2),
    onSecondary = Color(0xff272725),
    secondaryContainer = Color(0xff2b2b28),
    onSecondaryContainer = Color(0xffeaeae6),
    background = Color(0xff191918),
    onBackground = Color(0xffefefeb),
    surface = Color(0xff222220),
    onSurface = Color(0xffefefeb),
    surfaceVariant = Color(0xff2b2b28),
    onSurfaceVariant = Color(0xffc6c6be),
    surfaceContainer = Color(0xff2b2b28),
    surfaceContainerLow = Color(0xff252523),
    surfaceContainerLowest = Color(0xff191918),
    surfaceContainerHigh = Color(0xff343430),
    surfaceContainerHighest = Color(0xff40403b),
    surfaceBright = Color(0xff40403b),
    surfaceDim = Color(0xff191918),
    surfaceTint = Color(0xffffa2a8),
    inverseSurface = Color(0xffeaeae6),
    inverseOnSurface = Color(0xff272725),
    tertiary = Color(0xffc8c8c2),
    onTertiary = Color(0xff272725),
    tertiaryContainer = Color(0xff343430),
    onTertiaryContainer = Color(0xffefefeb),
    outline = Color(0xff98988f),
    outlineVariant = Color(0xff474742),
    error = Color(0xffffb4a8),
    onError = Color(0xff631c13),
    errorContainer = Color(0xff512b24),
    onErrorContainer = Color(0xffffdad2),
    inversePrimary = Vermelho,
)

/**
 * Escala tipográfica: título de página 26 sp (a principal hierarquia), seção
 * 17 sp, item 15 sp, apoio 14 sp e metadados 13/12 sp. A marca no cabeçalho
 * usa 16 sp para não competir com o título da página. Tudo em sp: a escala
 * de fonte do usuário é respeitada.
 */
internal val Tipografia = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

internal val FormaCampo = RoundedCornerShape(12.dp)
internal val FormaBotao = RoundedCornerShape(16.dp)
internal val FormaCartao = RoundedCornerShape(20.dp)
internal val FormaCapsula = RoundedCornerShape(percent = 50)
internal val FormaPainel = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
internal val Margem = 16.dp
/** Altura mínima de qualquer alvo de toque. */
internal val AlvoMinimo = 48.dp
/** Largura máxima do conteúdo em telas largas e na horizontal. */
internal val LarguraMaxima = 600.dp
/** Vermelho da marca, igual nos dois temas (capas de áudio e arte do player). */
internal val VermelhoMarca = Vermelho

/** Raio externo e interno das listas segmentadas (itens separados por 2 dp, cantos internos menores). */
internal val RaioSegmentoExterno = 20.dp
internal val RaioSegmentoInterno = 6.dp

/**
 * Forma de um item de lista segmentada: o primeiro e o último arredondam o
 * lado de fora do grupo; os do meio ficam quase retos. [destaque] (0 a 1)
 * arredonda tudo, para o item selecionado se soltar do grupo.
 */
internal fun formaSegmento(primeiro: Boolean, ultimo: Boolean, destaque: Float = 0f): RoundedCornerShape {
    fun raio(externo: Boolean) = androidx.compose.ui.unit.lerp(if (externo) RaioSegmentoExterno else RaioSegmentoInterno, RaioSegmentoExterno, destaque)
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

internal object Simbolo {
    /** Marca do MediaFlow: "m" de traço contínuo com a perna final em seta de download. */
    val Marca = ImageVector.Builder("Marca", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString("M2.5,18.426 V9.113 A3.912,3.912 0 0 1 10.324,9.113 V16.191 M10.324,9.113 A3.912,3.912 0 0 1 18.147,9.113 V18.799 M14.794,15.446 L18.147,18.799 L21.5,15.446").toNodes(),
        stroke = SolidColor(Color.Black), strokeLineWidth = 2.98f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
    val Link = vetor("Link", "M3.9,12c0,-1.71 1.39,-3.1 3.1,-3.1h4V7H7c-2.76,0 -5,2.24 -5,5s2.24,5 5,5h4v-1.9H7c-1.71,0 -3.1,-1.39 -3.1,-3.1zM8,13h8v-2H8zM17,7h-4v1.9h4c1.71,0 3.1,1.39 3.1,3.1s-1.39,3.1 -3.1,3.1h-4V17h4c2.76,0 5,-2.24 5,-5s-2.24,-5 -5,-5z")
    val Colar = vetor("Colar", "M19,3h-4.18C14.4,1.84 13.3,1 12,1S9.6,1.84 9.18,3H5C3.9,3 3,3.9 3,5v16c0,1.1 .9,2 2,2h14c1.1,0 2,-.9 2,-2V5c0,-1.1 -.9,-2 -2,-2zM12,3c.55,0 1,.45 1,1s-.45,1 -1,1 -1,-.45 -1,-1 .45,-1 1,-1zM19,21H5V5h2v3h10V5h2z")
    val Baixar = vetor("Baixar", "M11,3h2v9.17l2.59,-2.59L17,11l-5,5 -5,-5 1.41,-1.42L11,12.17zM5,15h2v4h10v-4h2v4c0,1.1 -.9,2 -2,2H7c-1.1,0 -2,-.9 -2,-2z")
    /** Tesoura (Material "content_cut"): baixar só um trecho. */
    val Recortar = vetor("Recortar", "M9.64,7.64c.23,-.5 .36,-1.05 .36,-1.64 0,-2.21 -1.79,-4 -4,-4S2,3.79 2,6s1.79,4 4,4c.59,0 1.14,-.13 1.64,-.36L10,12l-2.36,2.36C7.14,14.13 6.59,14 6,14c-2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4c0,-.59 -.13,-1.14 -.36,-1.64L12,14l7,7h3v-1L9.64,7.64zM6,8c-1.1,0 -2,-.89 -2,-2s.9,-2 2,-2 2,.89 2,2 -.9,2 -2,2zM6,20c-1.1,0 -2,-.89 -2,-2s.9,-2 2,-2 2,.89 2,2 -.9,2 -2,2zM12,12.5c-.28,0 -.5,-.22 -.5,-.5s.22,-.5 .5,-.5 .5,.22 .5,.5 -.22,.5 -.5,.5zM19,3l-6,6 2,2 7,-7V3z")
    val Pasta = vetor("Pasta", "M20,6h-8l-2,-2H4c-1.1,0 -2,.9 -2,2v12c0,1.1 .9,2 2,2h16c1.1,0 2,-.9 2,-2V8c0,-1.1 -.9,-2 -2,-2zM20,18H4V6h5.17l2,2H20z")
    val Filme = vetor("Filme", "M18,3v2h-2V3H8v2H6V3H4v18h2v-2h2v2h8v-2h2v2h2V3zM8,17H6v-2h2zM8,13H6v-2h2zM8,9H6V7h2zM14,19h-4V5h4zM18,17h-2v-2h2zM18,13h-2v-2h2zM18,9h-2V7h2z")
    val Nota = vetor("Nota", "M12,3v10.55c-.59,-.34 -1.27,-.55 -2,-.55 -2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4V7h4V3zM10,19c-1.1,0 -2,-.9 -2,-2s.9,-2 2,-2 2,.9 2,2 -.9,2 -2,2z")
    val Expandir = vetor("Expandir", "M7.41,8.59L12,13.17l4.59,-4.58L18,10l-6,6 -6,-6z")
    val Recolher = vetor("Recolher", "M7.41,15.41L12,10.83l4.59,4.58L18,14l-6,-6 -6,6z")
    val Avancar = vetor("Avancar", "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z")
    val Selecionar = vetor("Selecionar", "M3,5h2V3c-1.1,0 -2,.9 -2,2zM3,13h2v-2H3v2zM7,21h2v-2H7v2zM3,9h2V7H3v2zM13,3h-2v2h2V3zM19,3v2h2c0,-1.1 -.9,-2 -2,-2zM5,21v-2H3c0,1.1 .9,2 2,2zM3,17h2v-2H3v2zM9,3H7v2h2V3zM11,21h2v-2h-2v2zM19,13h2v-2h-2v2zM19,21c1.1,0 2,-.9 2,-2h-2v2zM19,9h2V7h-2v2zM19,17h2v-2h-2v2zM15,21h2v-2h-2v2zM15,5h2V3h-2v2zM7,17h10V7H7v10zM9,9h6v6H9V9z")
    val Camadas = vetor("Camadas", "M12,2 2,8l10,6 10,-6zM12,4.33 18.12,8 12,11.67 5.88,8zM2,12.7l10,6 10,-6 -1.72,-1.03L12,16.63l-8.28,-4.96zM2,17.4l10,6 10,-6 -1.72,-1.03L12,21.33l-8.28,-4.96z")
    val Voltar = vetor("Voltar", "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.42,-1.41L7.83,13H20z")
    val Mais = vetor("Mais", "M12,4a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM12,10a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM12,16a2,2 0,1 0,0 4a2,2 0,1 0,0 -4z")
    val Recolhido = vetor("Recolhido", "M10,17l5,-5 -5,-5z")
    val Info = vetor("Info", "M12,2a10,10 0,1 0,0 20a10,10 0,1 0,0 -20zM12,4a8,8 0,1 1,0 16a8,8 0,1 1,0 -16zM11,7h2v2h-2zM11,11h2v6h-2z")
    val Reproduzir = vetor("Reproduzir", "M8,5v14l11,-7z")
    val Pausa = vetor("Pausa", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
    val Proxima = vetor("Proxima", "M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z")
    val Anterior = vetor("Anterior", "M6,6h2v12H6zM9.5,12l8.5,6V6z")
    val Aleatorio = vetor("Aleatorio", "M10.59,9.17L5.41,4 4,5.41l5.17,5.17 1.42,-1.41zM14.5,4l2.04,2.04L4,18.59 5.41,20 17.96,7.46 20,9.5V4h-5.5zM14.83,13.41l-1.41,1.41 3.13,3.13L14.5,20H20v-5.5l-2.04,2.04 -3.13,-3.13z")
    val Repetir = vetor("Repetir", "M7,7h10v3l4,-4 -4,-4v3H5v6h2V7zM17,17H7v-3l-4,4 4,4v-3h12v-6h-2v4z")
    val RepetirUm = vetor("RepetirUm", "M7,7h10v3l4,-4 -4,-4v3H5v6h2V7zM17,17H7v-3l-4,4 4,4v-3h12v-6h-2v4zM13,15V9h-1l-2,1v1h1.5v4H13z")
    val Fila = vetor("Fila", "M15,6H3v2h12V6zM15,10H3v2h12v-2zM3,16h8v-2H3v2zM17,6v8.18c-0.31,-0.11 -0.65,-0.18 -1,-0.18 -1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3V8h3V6h-5z")
    val AbrirFora = vetor("AbrirFora", "M19,19H5V5h7V3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7zM14,3v2h3.59l-9.83,9.83 1.41,1.41L19,6.41V10h2V3h-7z")
    val Parar = vetor("Parar", "M6,6h12v12H6z")
    val Confirmado = vetor("Confirmado", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM10,17l-5,-5 1.41,-1.41L10,14.17l7.59,-7.59L19,8l-9,9z")
    val Excluir = vetor("Excluir", "M6,19c0,1.1 .9,2 2,2h8c1.1,0 2,-.9 2,-2V7H6v12zM8,9h8v10H8V9zM15.5,4l-1,-1h-5l-1,1H5v2h14V4z")
    val Compartilhar = vetor("Compartilhar", "M18,16.08c-.76,0 -1.44,.3 -1.96,.77L8.91,12.7c.05,-.23 .09,-.46 .09,-.7s-.04,-.47 -.09,-.7l7.05,-4.11c.54,.5 1.25,.81 2.04,.81 1.66,0 3,-1.34 3,-3s-1.34,-3 -3,-3 -3,1.34 -3,3c0,.24 .04,.47 .09,.7L8.04,9.81C7.5,9.31 6.79,9 6,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3c.79,0 1.5,-.31 2.04,-.81l7.12,4.16c-.05,.21 -.08,.43 -.08,.65 0,1.61 1.31,2.92 2.92,2.92s2.92,-1.31 2.92,-2.92 -1.31,-2.92 -2.92,-2.92z")
    val CirculoVazio = vetor("CirculoVazio", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8z")
    val Escudo = vetor("Escudo", "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4zM12,11.99h7c-.53,4.12 -3.28,7.79 -7,8.94V12H5V6.3l7,-3.11v8.8z")
    val Codigo = vetor("Codigo", "M9.4,16.6L4.8,12l4.6,-4.6L8,6l-6,6 6,6 1.4,-1.4zM14.6,16.6l4.6,-4.6 -4.6,-4.6L16,6l6,6 -6,6 -1.4,-1.4z")
    val Documento = vetor("Documento", "M14,2H6c-1.1,0 -1.99,.9 -1.99,2L4,20c0,1.1 .89,2 1.99,2H18c1.1,0 2,-.9 2,-2V8l-6,-6zM16,18H8v-2h8v2zM16,14H8v-2h8v2zM13,9V3.5L18.5,9H13z")
    val Coracao = vetor("Coracao", "M16.5,3c-1.74,0 -3.41,.81 -4.5,2.09C10.91,3.81 9.24,3 7.5,3 4.42,3 2,5.42 2,8.5c0,3.78 3.4,6.86 8.55,11.54L12,21.35l1.45,-1.32C18.6,15.36 22,12.28 22,8.5 22,5.42 19.58,3 16.5,3zM12.1,18.55l-.1,.1 -.1,-.1C7.14,14.24 4,11.39 4,8.5 4,6.5 5.5,5 7.5,5c1.54,0 3.04,.99 3.57,2.36h1.87C13.46,5.99 14.96,5 16.5,5c2,0 3.5,1.5 3.5,3.5 0,2.89 -3.14,5.74 -7.9,10.05z")
    val Arrastar = vetor("Arrastar", "M20,9H4v2h16V9zM4,15h16v-2H4v2z")
    val AdicionarFila = vetor("AdicionarFila", "M14,10H3v2h11V10zM14,6H3v2h11V6zM18,14v-4h-2v4h-4v2h4v4h2v-4h4v-2H18zM3,16h7v-2H3V16z")
    val TocarASeguir = vetor("TocarASeguir", "M21,3H3C1.89,3 1,3.89 1,5v12c0,1.1 .89,2 2,2h5v2h8v-2h2v-2H3V5h18v8h2V5C23,3.89 22.1,3 21,3zM13,10V7h-2v3H8v2h3v3h2v-3h3v-2H13zM24,18l-4.5,4.5L18,21l3,-3 -3,-3 1.5,-1.5L24,18z")
    val Topo = vetor("Topo", "M4,12l1.41,1.41L11,7.83V20h2V7.83l5.58,5.59L20,12l-8,-8 -8,8z")
    val Aviso = vetor("Aviso", "M1,21h22L12,2 1,21zM13,18h-2v-2h2v2zM13,14h-2v-4h2v4z")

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
) {
    val interacao = remember { MutableInteractionSource() }
    val pressionado by interacao.collectIsPressedAsState()
    Button(
        onClick = aoClicar, modifier = modifier.fillMaxWidth().heightIn(min = 52.dp).pressionavel(interacao, .98f),
        enabled = habilitado && !carregando, shape = FormaBotao, interactionSource = interacao,
        colors = ButtonDefaults.buttonColors(containerColor = if (pressionado) Pressionado else Vermelho, contentColor = Color.White),
    ) {
        // Ícone e indicador de carregamento trocam sem salto.
        androidx.compose.animation.Crossfade(carregando, label = "botao-carregando") { ocupado ->
            if (ocupado) {
                CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
            } else {
                Icon(icone, null, Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(rotulo, style = MaterialTheme.typography.labelLarge)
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
        val estreito = acao != null && maxWidth < larguraMinima * LocalDensity.current.fontScale.coerceAtLeast(1f)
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
    Surface(modifier.fillMaxWidth(), shape = FormaCartao, color = MaterialTheme.colorScheme.surface) {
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
 * Com espaço de sobra (tablet, horizontal), ícone, texto e ação ficam numa
 * linha; nos demais casos, o texto ocupa a largura toda e a ação vai para a
 * linha de baixo, alinhada à direita. O texto nunca é espremido pelo botão,
 * e a fonte do usuário não é reduzida.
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
    Surface(modifier.fillMaxWidth(), shape = FormaCampo, color = fundo) {
        BoxWithConstraints {
            val emLinha = acao == null || maxWidth >= 480.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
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
            onClick = { aberto = true }, shape = FormaCapsula, color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            // Visual compacto (36 dp); o alvo de toque continua com 48 dp pelo tamanho mínimo interativo do Surface.
            modifier = Modifier.heightIn(min = 36.dp).semantics { contentDescription = "$descricao: $rotulo" },
        ) {
            Row(Modifier.padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(rotulo, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(4.dp))
                Icon(Simbolo.Expandir, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
 * Arte para faixas sem capa: blocos geométricos no vermelho da marca e a nota
 * musical. Desenhada no próprio app, igual nos dois temas; nada é buscado fora.
 */
@Composable
internal fun ArteMusical(modifier: Modifier = Modifier, forma: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp)) {
    Box(
        modifier.clip(forma).drawBehind {
            drawRect(VermelhoMarca)
            drawRect(Color(0xff8e1a22), size = size.copy(width = size.width * .42f))
            drawCircle(Color(0xfff3cdc8), radius = size.minDimension * .42f, center = Offset(size.width * .2f, size.height * 1.02f))
            drawCircle(Color(0xffd6474f), radius = size.minDimension * .3f, center = Offset(size.width * .98f, size.height * .06f))
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Simbolo.Nota, null, Modifier.fillMaxSize(.46f), tint = Color.White)
    }
}

@Composable
internal fun Miniatura(imagem: Any?, duracao: Long, audio: Boolean, modifier: Modifier = Modifier, reproduzivel: Boolean = false) {
    val cores = MaterialTheme.colorScheme
    Box(
        modifier.clip(FormaCampo).background(if (audio) VermelhoMarca else cores.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (audio) {
            // Áudio: sempre o símbolo musical, mesmo que a publicação de origem tenha miniatura de vídeo.
            Icon(Simbolo.Nota, null, Modifier.fillMaxSize(.5f), tint = Color.White)
        } else {
            // Sem imagem, o filme marca o lugar; num vídeo reproduzível, o triângulo já faz esse papel.
            if (!reproduzivel) Icon(Simbolo.Filme, null, tint = cores.onSurfaceVariant)
            if (imagem != null) {
                AsyncImage(imagem, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
            // Vídeo que abre no player do aparelho: o triângulo sobre a imagem diz que ela toca.
            if (reproduzivel) {
                Box(
                    Modifier.size(26.dp).clip(FormaCapsula).background(Color.Black.copy(alpha = .5f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Simbolo.Reproduzir, null, Modifier.size(16.dp), tint = Color.White) }
            }
        }
        // No áudio, a duração vai na linha de detalhes, para não cobrir o símbolo.
        if (duracao > 0 && !audio) {
            Text(
                duracao(duracao), Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .76f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                color = Color.White, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Números e unidades ("320 kbps", "21,4 MB", "720p") não quebram entre linhas. */
internal fun semQuebra(texto: String): String = texto.replace(Regex("""(\d) (kbps|KB|MB|GB|B|min|s)\b"""), "$1\u00A0$2")

@Composable
internal fun MensagemVazia(
    titulo: String,
    descricao: String,
    icone: ImageVector,
    acao: String? = null,
    aoClicar: () -> Unit = {},
) {
    val cores = MaterialTheme.colorScheme
    Surface(color = cores.surface, shape = FormaCartao) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Ícone num disco tonal: o estado vazio tem um ponto de foco, sem ilustração externa.
            Box(Modifier.size(64.dp).clip(FormaCapsula).background(cores.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icone, null, Modifier.size(28.dp), tint = cores.onPrimaryContainer)
            }
            Spacer(Modifier.height(4.dp))
            Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(
                descricao, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (acao != null) {
                FilledTonalButton(onClick = aoClicar, modifier = Modifier.padding(top = 4.dp).heightIn(min = AlvoMinimo)) { Text(acao) }
            }
        }
    }
}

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
    Box(modifier) {
        IconButton(onClick = { aberto = true }) {
            Icon(Simbolo.Mais, descricao, tint = if (corIcone == Color.Unspecified) cores.onSurfaceVariant else corIcone)
        }
        DropdownMenu(
            expanded = aberto, onDismissRequest = { aberto = false },
            shape = RoundedCornerShape(16.dp), containerColor = cores.surface, shadowElevation = 8.dp,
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

@Composable
internal fun AcaoFechar(descricao: String, aoClicar: () -> Unit) {
    IconButton(onClick = aoClicar) { Icon(Icons.Outlined.Close, descricao) }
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


/** O acesso ao arquivo da miniatura fica fora da thread de composição. */
@Composable
internal fun imagemDaLinha(midia: Midia, imagem: (Midia) -> Any?): Any? {
    if (midia.audio) return null
    val valor by produceState<Any?>(null, midia.id, midia.miniatura, midia.estado, imagem) {
        value = withContext(Dispatchers.IO) { imagem(midia) }
    }
    return valor
}
