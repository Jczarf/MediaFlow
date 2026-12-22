package com.mediaflow.android.ui

import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mediaflow.android.biblioteca.Midia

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
    /** Quanto já foi visto, de 0 a 1: uma linha no pé da capa. */
    visto: Float = 0f,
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
                duracao(duracao), Modifier.align(Alignment.BottomEnd).padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = if (visto > 0f) 9.dp else 5.dp)
                    .clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .78f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (visto > 0f) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = .55f)).drawBehind {
            drawRect(VermelhoMarca, size = size.copy(width = size.width * visto.coerceIn(.03f, 1f)))
        })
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
