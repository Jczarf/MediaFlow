package com.mediaflow.android.biblioteca

import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.pressionavel
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.Equalizador
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.ItemMenu
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.abaEscolhida
import com.mediaflow.android.ui.duracao
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.FimDeBloco
import com.mediaflow.android.ui.FolhaDeAcoes
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.InicioDeBloco
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.tomDaCapa
import com.mediaflow.android.ui.FormaCapa
import com.mediaflow.android.ui.tamanho

/** Coleção ou playlist: as capas dela lado a lado, desfeitas no tom da primeira, onde fica o nome. */
@Composable
internal fun PecaColecao(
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
                Text(quantasMidias(itens), maxLines = 1, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
            }
            if (aoTocar != null) FilledIconButton(
                onClick = aoTocar, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = tom),
            ) { Icon(Simbolo.Reproduzir, "Reproduzir áudios disponíveis de ${colecao.nome}") }
        }
    }
}

/** Uma linha da lista dentro do bloco da seção; em telas largas, com mais de um item lado a lado. */
@Composable
internal fun LinhaDoBloco(itens: List<Midia>, colunas: Int, primeira: Boolean, ultima: Boolean, modifier: Modifier = Modifier, conteudo: @Composable (Midia) -> Unit) {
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

internal class ItemVisivel(
    val midia: Midia, val imagem: Any?, val acessivel: Boolean,
    /** Faixa atual do player (tocando ou pausada). */
    val atual: Boolean, val tocando: Boolean,
    val selecionando: Boolean, val selecionado: Boolean, val novo: Boolean, val termoBusca: String,
    /** Quanto do vídeo já foi visto, de 0 a 1. */
    val visto: Float,
    val favorita: Boolean,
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
        Modifier.clearAndSetSemantics { contentDescription = listOfNotNull("Favorita".takeIf { item.favorita }, origem?.nome ?: "Arquivo local".takeIf { local }, detalhes).joinToString(", ") },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Preso à primeira linha, mesmo quando os detalhes quebram com a fonte ampliada.
        val alinhado = Modifier.padding(top = with(LocalDensity.current) { ((MaterialTheme.typography.bodySmall.lineHeight.toDp() - 13.dp) / 2).coerceAtLeast(0.dp) })
        if (origem != null) IconeOrigem(origem, alinhado, tamanho = 13.dp)
        else if (local) Icon(Simbolo.Pasta, null, alinhado.size(13.dp), tint = cores.onSurfaceVariant)
        if (item.favorita) Icon(Simbolo.CoracaoCheio, null, alinhado.size(13.dp), tint = cores.primary)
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
internal fun ItemEmGrade(item: ItemVisivel, modifier: Modifier = Modifier) {
    val interacao = remember { MutableInteractionSource() }
    val cores = MaterialTheme.colorScheme
    val fundo by animateColorAsState(if (item.selecionado) cores.abaEscolhida else Color.Transparent, tween(Movimento.Curta), label = "fundo-item")
    Column(modifier.padding(4.dp).pressionavel(interacao, .96f).clip(FormaCampo).background(fundo).interagir(item, interacao).padding(4.dp)) {
        Box {
            Miniatura(
                item.imagem, item.midia.duracao, audio = false,
                Modifier.fillMaxWidth().aspectRatio(16f / 9).alpha(if (item.acessivel) 1f else .45f), visto = item.visto,
            )
            if (item.novo) PontoNovo(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp))
            if (item.selecionando) Box(Modifier.align(Alignment.TopStart).padding(6.dp).clip(FormaCapsula).background(cores.surface)) { Marcador(item.selecionado) }
        }
        Box(Modifier.padding(top = 7.dp)) {
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // O recuo dos três pontos fica também na seleção: o título não muda de linha quando eles somem.
                Box(Modifier.padding(end = 26.dp)) { TituloDoItem(item) }
                DetalhesDoItem(item, naGrade = true)
            }
            // O alvo de 48 dp invade o respiro do item, para o texto ficar com a largura.
            if (!item.selecionando) AcoesDoItem(item, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-12).dp))
        }
    }
}

/** Áudio, ou vídeo quando a grade não cabe. */
@Composable
internal fun ItemEmLista(item: ItemVisivel) {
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
            Miniatura(item.imagem, if (midia.audio) 0 else midia.duracao, midia.audio, Modifier.matchParentSize(), visto = if (midia.audio) 0f else item.visto)
            if (item.novo) PontoNovo(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp), fundo)
            // Faixa atual: o equalizador sobre a capa, parado quando pausada.
            androidx.compose.animation.AnimatedVisibility(visible = item.atual, modifier = Modifier.matchParentSize(), enter = fadeIn(tween(Movimento.Media)), exit = fadeOut(tween(Movimento.Curta))) {
                Box(Modifier.fillMaxSize().clip(FormaCapa).background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
                    Equalizador(item.tocando, Color.White, Modifier.size(20.dp, 18.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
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
