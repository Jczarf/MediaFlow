package com.mediaflow.android.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal val FormaBloco = RoundedCornerShape(18.dp)
/** As pontas de um bloco montado por várias linhas de uma lista. */
internal val InicioDeBloco = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
internal val FimDeBloco = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)

/** Assuntos ligados numa peça só: cantos grandes por fora e um fio do fundo separando as linhas. */
@Composable
internal fun Bloco(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) =
    Column(modifier.surgirEmOrdem().fillMaxWidth().clip(FormaBloco), verticalArrangement = Arrangement.spacedBy(2.dp), content = conteudo)

/** Uma linha livre do bloco. */
@Composable
internal fun Celula(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp), content = conteudo)

@Composable
internal fun IconeDeBloco(icone: ImageVector, cor: Color = MaterialTheme.colorScheme.primary) {
    Icon(icone, null, Modifier.size(26.dp), tint = cor)
}

/** Uma informação; com [aoClicar], abre outra tela e ganha a seta. */
@Composable
internal fun LinhaDeBloco(
    titulo: String, valor: String? = null, icone: ImageVector, habilitada: Boolean = true,
    /** Abre fora do app: a seta aponta para fora. */
    externa: Boolean = false, aoClicar: (() -> Unit)? = null,
) {
    val cores = MaterialTheme.colorScheme
    val alfa = if (habilitada) 1f else .45f
    val interacao = remember { MutableInteractionSource() }
    val pressionada by interacao.collectIsPressedAsState()
    // A seta adianta o caminho enquanto o dedo está na linha.
    val avanco = animateFloatAsState(if (pressionada) 1f else 0f, Movimento.molaToque(), label = "avanco")
    Row(
        Modifier.fillMaxWidth().background(cores.surfaceVariant)
            .then(if (aoClicar != null) Modifier.clickable(interacao, ripple(), enabled = habilitada, role = Role.Button, onClick = aoClicar) else Modifier.semantics(mergeDescendants = true) {})
            .alpha(alfa).heightIn(min = 72.dp).padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconeDeBloco(icone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            if (valor != null) Text(valor, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
        }
        if (aoClicar != null) Icon(if (externa) Simbolo.AbrirFora else Simbolo.Avancar, null, Modifier.size(if (externa) 20.dp else 24.dp).graphicsLayer {
            translationX = avanco.value * 4.dp.toPx()
            if (externa) translationY = -avanco.value * 3.dp.toPx()
        }, tint = cores.onSurfaceVariant)
    }
}

/** Algo que a pessoa pode fazer ali mesmo: na cor das ações, sem seta. */
@Composable
internal fun LinhaDeAcao(rotulo: String, icone: ImageVector, habilitada: Boolean = true, aoClicar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val cor = if (habilitada) cores.primary else cores.onSurface.copy(alpha = .38f)
    Row(
        Modifier.fillMaxWidth().background(cores.surfaceVariant).clickable(enabled = habilitada, role = Role.Button, onClick = aoClicar)
            .heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconeDeBloco(icone, cor)
        Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = cor)
    }
}

/** Uma preferência de ligar e desligar; a linha inteira responde. */
@Composable
internal fun LinhaDeChave(titulo: String, valor: String, icone: ImageVector, ligada: Boolean, aoMudar: (Boolean) -> Unit) {
    val cores = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(cores.surfaceVariant).toggleable(ligada, role = Role.Switch, onValueChange = aoMudar)
            .heightIn(min = 72.dp).padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconeDeBloco(icone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(valor, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
        }
        Switch(checked = ligada, onCheckedChange = null)
    }
}

internal class OpcaoDoSeletor(val rotulo: String, val icone: ImageVector? = null, val habilitada: Boolean = true)

/**
 * Escolha entre poucas opções à vista: um bloco suave desliza até a escolhida,
 * como na doca e na faixa de plataformas. Os rótulos quebram de linha com a
 * fonte ampliada, em vez de serem cortados.
 */
@Composable
internal fun Seletor(opcoes: List<OpcaoDoSeletor>, escolhida: Int, modifier: Modifier = Modifier, fundo: Color = MaterialTheme.colorScheme.surface, aoEscolher: (Int) -> Unit) {
    val cores = MaterialTheme.colorScheme
    val posicao = animateFloatAsState(escolhida.toFloat(), Movimento.molaViva(), label = "seletor")
    val bloco = cores.abaEscolhida
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(FormaSeletor).background(fundo).padding(4.dp).selectableGroup().drawBehind {
            val largura = size.width / opcoes.size
            drawRoundRect(bloco, Offset(largura * posicao.value, 0f), Size(largura, size.height), CornerRadius(10.dp.toPx()))
        },
    ) {
        opcoes.forEachIndexed { i, opcao ->
            val cor by animateColorAsState(
                when {
                    !opcao.habilitada -> cores.onSurface.copy(alpha = .38f)
                    i == escolhida -> cores.primary
                    else -> cores.onSurface
                },
                tween(Movimento.Media), label = "cor-seletor",
            )
            val interacao = remember { MutableInteractionSource() }
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(FormaCampo)
                    .selectable(i == escolhida, enabled = opcao.habilitada, role = Role.RadioButton, interactionSource = interacao, indication = ripple(), onClick = { aoEscolher(i) })
                    .heightIn(min = AlvoMinimo).padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                if (opcao.icone != null) {
                    Icon(opcao.icone, null, Modifier.size(18.dp), tint = cor)
                    Spacer(Modifier.width(7.dp))
                }
                Text(opcao.rotulo, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = cor, textAlign = TextAlign.Center)
            }
        }
    }
}

private val FormaSeletor = RoundedCornerShape(14.dp)

/** Quanto a lista recua de cada lado numa tela larga: o que deve ir de borda a borda volta esse tanto. */
internal val LocalSangria = staticCompositionLocalOf { 0.dp }

/** Ocupa também a [LocalSangria] dos dois lados e pinta [fundo] na largura toda. */
@Composable
internal fun Modifier.sangrar(fundo: DrawScope.() -> Unit): Modifier {
    val lateral = LocalSangria.current
    return layout { medida, limites ->
        val extra = lateral.roundToPx()
        val largura = limites.maxWidth + extra * 2
        val colocado = medida.measure(limites.copy(minWidth = largura, maxWidth = largura))
        layout(limites.maxWidth, colocado.height) { colocado.place(-extra, 0) }
    }.drawBehind(fundo)
}

/** Nome de um assunto, acima do bloco dele. */
@Composable
internal fun Secao(titulo: String, modifier: Modifier = Modifier) = Text(
    titulo, modifier.surgirEmOrdem().padding(start = Margem, end = Margem, top = 32.dp, bottom = 14.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

/** Primeira linha das telas que abrem por cima, no mesmo vermelho das principais e até o topo da tela. */
@Composable
internal fun CabecalhoDeTela(titulo: String?, icone: ImageVector?, descricaoVoltar: String, habilitado: Boolean = true, aoVoltar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(VermelhoMarca)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalArrangement = Arrangement.Center,
    ) {
        if (titulo != null || icone != null) Row(
            Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().heightIn(min = 60.dp).padding(start = if (icone != null) 4.dp else Margem, end = Margem),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icone != null) IconButton(onClick = aoVoltar, enabled = habilitado) {
                Icon(icone, descricaoVoltar, tint = Color.White.copy(alpha = if (habilitado) 1f else .5f))
            }
            if (titulo != null) Text(titulo, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = Color.White)
        }
    }
}

/** Continuação do cabeçalho com o que a tela tem a dizer primeiro. */
@Composable
internal fun PainelDeAbertura(comMarca: Boolean = true, conteudo: @Composable ColumnScope.() -> Unit) = TemaDaCapa(VermelhoMarca) {
    Box(Modifier.fillMaxWidth().background(VermelhoMarca).then(if (comMarca) Modifier.marcaAoFundo() else Modifier), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = LarguraMaxima).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = Margem, end = Margem, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = conteudo,
        )
    }
}
