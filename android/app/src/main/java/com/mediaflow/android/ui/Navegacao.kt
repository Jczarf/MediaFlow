package com.mediaflow.android.ui

import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediaflow.android.biblioteca.Biblioteca

internal enum class Tela(val rotulo: String, val icone: ImageVector) {
    Consultar("Consultar", Icons.Outlined.Search),
    Downloads("Downloads", Simbolo.Baixar),
    Biblioteca("Biblioteca", Simbolo.Pasta),
}

@Composable
internal fun CabecalhoGlobal(configuracoes: Boolean, aoAbrir: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    Surface(color = cores.background) {
        Box(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().heightIn(min = 52.dp)
                    .padding(start = if (configuracoes) 4.dp else Margem, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (configuracoes) {
                    IconButton(onClick = aoAbrir) { Icon(Simbolo.Voltar, "Voltar") }
                    Text(
                        "Configurações", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                } else {
                    Icon(Simbolo.Marca, null, Modifier.size(20.dp), tint = cores.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "MediaFlow", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    )
                    IconButton(onClick = aoAbrir) { Icon(Icons.Outlined.Settings, "Configurações", tint = cores.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
internal fun Rodape(tela: Tela, novos: Int, aoSelecionar: (Tela) -> Unit, miniplayer: @Composable () -> Unit, enfileirar: (() -> Unit)?) {
    val cores = MaterialTheme.colorScheme
    // Base em surfaceContainer, sem divisor: a navegação se separa do conteúdo pelo tom.
    Surface(color = cores.surfaceContainerLow, shadowElevation = 6.dp) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            var ultimaAcao by remember { mutableStateOf(enfileirar) }
            if (enfileirar != null) ultimaAcao = enfileirar
            AnimatedVisibility(
                enfileirar != null,
                enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeIn(tween(Movimento.Media)),
                exit = shrinkVertically(tween(Movimento.Curta, easing = Movimento.Saida)) + fadeOut(tween(Movimento.Curta)),
            ) {
                Box(Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().padding(horizontal = Margem).padding(top = 4.dp, bottom = 8.dp)) {
                    BotaoPrincipal("Adicionar à fila", Simbolo.Baixar, { ultimaAcao?.invoke() })
                }
            }
            miniplayer()
            Row(
                Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().selectableGroup().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Tela.entries.forEach { destino ->
                    val selecionado = tela == destino
                    // Indicador em cápsula atrás do ícone (como na navegação do Material 3): cresce da largura do
                    // ícone até a cápsula inteira ao ser escolhido; o rótulo acompanha a cor e o peso.
                    val cor by animateColorAsState(if (selecionado) cores.onPrimaryContainer else cores.onSurfaceVariant, tween(Movimento.Media), label = "cor-aba")
                    val indicador by animateFloatAsState(if (selecionado) 1f else 0f, Movimento.mola(), label = "indicador-aba")
                    val escala by animateFloatAsState(if (selecionado) 1.08f else 1f, Movimento.molaToque(), label = "icone-aba")
                    val interacao = remember { MutableInteractionSource() }
                    Column(
                        Modifier.weight(1f).heightIn(min = 60.dp).pressionavel(interacao).clip(FormaCartao)
                            .selectable(selecionado, interactionSource = interacao, indication = ripple(bounded = false), role = Role.Tab, onClick = { aoSelecionar(destino) })
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.size(width = 60.dp, height = 32.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(width = 60.dp, height = 32.dp)
                                    .graphicsLayer { scaleX = .4f + .6f * indicador; alpha = indicador }
                                    .clip(FormaCapsula).background(cores.primaryContainer),
                            )
                            // Biblioteca com downloads novos desde a última visita: selo com a quantidade.
                            BadgedBox(badge = {
                                androidx.compose.animation.AnimatedVisibility(
                                    destino == Tela.Biblioteca && novos > 0,
                                    enter = scaleIn(Movimento.molaToque()) + fadeIn(), exit = scaleOut() + fadeOut(),
                                ) {
                                    var ultimo by remember { mutableIntStateOf(novos) }
                                    if (novos > 0) ultimo = novos
                                    Badge(containerColor = cores.primary, contentColor = cores.onPrimary) {
                                        Text(if (ultimo > 99) "99+" else "$ultimo", Modifier.semantics { contentDescription = "$ultimo novos" })
                                    }
                                }
                            }) {
                                Icon(destino.icone, null, Modifier.size(22.dp).graphicsLayer { scaleX = escala; scaleY = escala }, tint = cor)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        // Rótulo numa linha só: em telas estreitas ou fontes grandes, reduz até caber inteiro.
                        val estilo = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selecionado) FontWeight.SemiBold else FontWeight.Medium)
                        BasicText(
                            destino.rotulo, style = estilo.copy(color = if (selecionado) cores.onSurface else cores.onSurfaceVariant), maxLines = 1, softWrap = false,
                            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                        )
                    }
                }
            }
        }
    }
}
