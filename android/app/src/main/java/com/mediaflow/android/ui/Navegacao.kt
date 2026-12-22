package com.mediaflow.android.ui

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** [Consultar] reúne o link, a mídia encontrada e as transferências: tudo o que acontece até o arquivo existir. */
internal enum class Tela(val rotulo: String, val icone: ImageVector) {
    Consultar("Baixar", Simbolo.Baixar),
    /** Sem aba própria: é [Consultar]. Continua aqui porque o estado salvo por versões anteriores pode citá-la. */
    Downloads("Baixar", Simbolo.Baixar),
    Biblioteca("Biblioteca", Simbolo.Biblioteca),
}

/** As abas, na ordem em que as páginas ficam lado a lado. */
internal val Destinos = listOf(Tela.Consultar, Tela.Biblioteca)

/** Pedido de volta ao começo: a pessoa tocou na aba em que já estava. */
@Stable
internal class VoltaAoTopo {
    var pedido by mutableStateOf<Pair<Tela, Int>?>(null)
        private set
    fun pedir(tela: Tela) { pedido = tela to (pedido?.second ?: 0) + 1 }
}

internal val LocalVoltaAoTopo = staticCompositionLocalOf { VoltaAoTopo() }

@Composable
internal fun AtenderVoltaAoTopo(lista: LazyListState, tela: Tela) {
    val pedido = LocalVoltaAoTopo.current.pedido?.takeIf { it.first == tela }
    // Um pedido já atendido não volta a valer quando a tela é montada de novo.
    val anterior = remember { pedido }
    LaunchedEffect(pedido) { if (pedido != null && pedido != anterior) lista.animateScrollToItem(0) }
}

/** Rolar com o dedo é ler, não digitar: o teclado sai e devolve a tela à lista. */
@Composable
internal fun RecolherTecladoAoRolar(lista: LazyListState) {
    val foco = LocalFocusManager.current
    LaunchedEffect(lista) { lista.interactionSource.interactions.collect { if (it is DragInteraction.Start) foco.clearFocus() } }
}

/** Primeira linha de Baixar. Com o trilho ao lado, a marca já está nele. */
@Composable
internal fun TopoDeBaixar(comMarca: Boolean, aoAbrirConfiguracoes: () -> Unit) = LinhaDoTopo {
    if (comMarca) {
        Icon(Simbolo.Marca, null, Modifier.size(26.dp))
        Spacer(Modifier.width(9.dp))
    }
    Text("MediaFlow", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
    IconButton(onClick = aoAbrirConfiguracoes) { Icon(Simbolo.Ajustes, "Configurações") }
}

/** Primeira linha da Biblioteca: o que se traz, onde fica e os ajustes. */
@Composable
internal fun TopoDaBiblioteca(aoImportar: (() -> Unit)?, aoAbrirPasta: () -> Unit, aoAbrirConfiguracoes: () -> Unit) = LinhaDoTopo {
    Text("Biblioteca", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    // Com a biblioteca vazia, importar é um dos botões do convite, logo abaixo.
    if (aoImportar != null) IconButton(onClick = aoImportar) { Icon(Simbolo.Importar, "Importar mídias") }
    IconButton(onClick = aoAbrirPasta) { Icon(Simbolo.Pasta, "Abrir pasta de downloads") }
    IconButton(onClick = aoAbrirConfiguracoes) { Icon(Simbolo.Ajustes, "Configurações") }
}

/** A mídia escolhida, pronta para baixar: a ação e o que vai sair dela. */
internal class AcaoBaixar(val rotulo: String, val detalhe: String, val executar: () -> Unit)

/**
 * Doca flutuante: abas, faixa que está tocando e a ação de baixar numa peça
 * só, que cresce conforme o momento. Com a navegação ao lado ([comAbas]
 * falso), ela existe apenas enquanto há música ou uma mídia escolhida.
 */
@Composable
internal fun Doca(
    tela: Tela, posicao: () -> Float, novos: Int, aoSelecionar: (Tela) -> Unit, musicaAtiva: Boolean, miniplayer: @Composable () -> Unit, baixar: AcaoBaixar?, comAbas: Boolean,
) {
    if (!comAbas && !musicaAtiva && baixar == null) return
    val cores = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(), shape = FormaDoca, color = cores.doca, contentColor = cores.onSurface,
            shadowElevation = 10.dp, border = BorderStroke(1.dp, cores.outlineVariant),
        ) {
            Column {
                var ultima by remember { mutableStateOf(baixar) }
                if (baixar != null) ultima = baixar
                AnimatedVisibility(
                    baixar != null,
                    enter = expandVertically(Movimento.mola()) + fadeIn(tween(Movimento.Media)),
                    exit = shrinkVertically(Movimento.mola()) + fadeOut(tween(Movimento.Curta)),
                ) {
                    Box(Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = if (comAbas && !musicaAtiva) 0.dp else 6.dp)) {
                        BotaoPrincipal(ultima?.rotulo.orEmpty(), Simbolo.Baixar, { ultima?.executar?.invoke() }, detalhe = ultima?.detalhe, forma = FormaBloco)
                    }
                }
                miniplayer()
                if (comAbas) Abas(tela, posicao, novos, aoSelecionar)
            }
        }
    }
}

private val FormaDoca = RoundedCornerShape(24.dp)

/** O bloco anda preso à página: vai junto com o dedo e para onde ela parar. */
@Composable
private fun Abas(tela: Tela, posicao: () -> Float, novos: Int, aoSelecionar: (Tela) -> Unit) {
    val cor = MaterialTheme.colorScheme.abaEscolhida
    Row(
        Modifier.fillMaxWidth().padding(6.dp).selectableGroup().drawBehind {
            val largura = size.width / Destinos.size
            drawRoundRect(cor, Offset(largura * posicao(), 0f), Size(largura, size.height), CornerRadius(18.dp.toPx()))
        },
    ) {
        Destinos.forEach { destino ->
            Aba(destino, tela == destino, if (destino == Tela.Biblioteca) novos else 0, Modifier.weight(1f)) { aoSelecionar(destino) }
        }
    }
}

@Composable
private fun Aba(destino: Tela, selecionada: Boolean, novos: Int, modifier: Modifier, aoClicar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val cor by animateColorAsState(if (selecionada) cores.primary else cores.onSurfaceVariant, tween(Movimento.Media), label = "cor-aba")
    val interacao = remember { MutableInteractionSource() }
    Row(
        modifier.clip(FormaBloco).selectable(selecionada, interactionSource = interacao, indication = ripple(), role = Role.Tab, onClick = aoClicar)
            .heightIn(min = 50.dp).pressionavel(interacao).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(destino.icone, null, Modifier.size(22.dp).saltarAoEscolher(selecionada), tint = cor)
        Spacer(Modifier.width(8.dp))
        // Rótulo numa linha só: em telas estreitas ou fontes grandes, reduz até caber inteiro.
        val estilo = MaterialTheme.typography.labelLarge.copy(color = cor)
        BasicText(
            destino.rotulo, Modifier.weight(1f, fill = false), style = estilo, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
        )
        // Biblioteca com downloads novos desde a última visita: a quantidade ao lado do nome.
        AnimatedVisibility(novos > 0, enter = scaleIn(Movimento.molaToque()) + fadeIn(), exit = scaleOut() + fadeOut()) {
            var ultimo by remember { mutableIntStateOf(novos) }
            if (novos > 0) ultimo = novos
            Selo(ultimo, Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun Selo(quantidade: Int, modifier: Modifier = Modifier) = Badge(modifier, containerColor = VermelhoMarca, contentColor = Color.White) {
    Text(if (quantidade > 99) "99+" else "$quantidade", Modifier.semantics { contentDescription = "$quantidade novos" })
}

/** A doca em pé, para tablet e tela na horizontal: devolve a altura ao conteúdo. */
@Composable
internal fun TrilhoLateral(tela: Tela, novos: Int, aoSelecionar: (Tela) -> Unit) {
    val cores = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
        shape = FormaDoca, color = cores.doca, contentColor = cores.onSurfaceVariant, shadowElevation = 6.dp, border = BorderStroke(1.dp, cores.outlineVariant),
    ) {
        Column(
            Modifier.width(92.dp).fillMaxHeight().verticalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 6.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Simbolo.Marca, null, Modifier.size(28.dp), tint = cores.primary)
            Spacer(Modifier.height(10.dp))
            Destinos.forEach { destino ->
                val selecionada = tela == destino
                val fundo by animateColorAsState(if (selecionada) cores.abaEscolhida else Color.Transparent, tween(Movimento.Media), label = "fundo-aba")
                Column(
                    Modifier.fillMaxWidth().clip(FormaBloco).background(fundo)
                        .selectable(selecionada, role = Role.Tab) { aoSelecionar(destino) }
                        .heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    BadgedBox(badge = { if (destino == Tela.Biblioteca && novos > 0) Selo(novos) }) { Icon(destino.icone, null, Modifier.size(24.dp).saltarAoEscolher(selecionada), tint = if (selecionada) cores.primary else cores.onSurfaceVariant) }
                    Text(destino.rotulo, style = MaterialTheme.typography.labelMedium, color = if (selecionada) cores.primary else cores.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}
