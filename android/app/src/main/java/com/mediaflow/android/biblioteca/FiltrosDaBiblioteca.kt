package com.mediaflow.android.biblioteca

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.sp
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.ui.AcaoFechar
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.lembrarTato
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.tamanho

internal enum class Filtro(val rotulo: String, val audio: Boolean?) {
    Todos("Todos", null), Videos("Vídeos", false), Audios("Áudios", true)
}

internal enum class Ordem(val rotulo: String) {
    Recentes("Mais recentes"), Nome("Nome (A–Z)"), Tamanho("Maior tamanho")
}

@Composable
internal fun CampoDeBusca(busca: String, dica: String, aoMudar: (String) -> Unit) {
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
 * Fim do painel vermelho: o tipo desliza numa peça só,
 * como a faixa de redes em Baixar, e origem e ordem abrem nos botões ao lado.
 */
@Composable
internal fun BarraFiltros(
    /** Cores da pessoa, para os menus que se abrem sobre a lista. */
    tema: ColorScheme,
    /** Quantas mídias cada tipo tem: a conta fica onde se escolhe. */
    contagens: Map<Filtro, Int>,
    filtro: Filtro, aoFiltro: (Filtro) -> Unit,
    /** Quantos arquivos há de cada origem presente. */
    origens: Map<String, Int>, origem: String, aoOrigem: (String) -> Unit,
    ordem: Ordem, aoOrdem: (Ordem) -> Unit,
) {
    val posicao = animateFloatAsState(filtro.ordinal.toFloat(), Movimento.molaViva(), label = "filtro")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Margem).padding(top = 14.dp, bottom = 20.dp),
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
                    val n = contagens[item] ?: 0
                    BasicText(
                        buildAnnotatedString {
                            append(item.rotulo)
                            append(' ')
                            withStyle(SpanStyle(color = cor.copy(alpha = .72f), fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.Normal)) { append("$n") }
                        },
                        // Para o leitor de tela, o nome é o filtro, e a quantidade é o estado dele.
                        Modifier.clearAndSetSemantics { text = AnnotatedString(item.rotulo); stateDescription = "$n" },
                        style = estilo.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(9.sp, estilo.fontSize, .5.sp),
                    )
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

/** Letra do índice: a inicial sem acento; números e símbolos vão para "#". */
internal fun inicial(titulo: String): String {
    val primeira = java.text.Normalizer.normalize(titulo.trim().take(1), java.text.Normalizer.Form.NFD)
        .firstOrNull()?.uppercaseChar() ?: return "#"
    return if (primeira in 'A'..'Z') primeira.toString() else "#"
}

/**
 * Trilho de letras à direita (ordem por nome). Tocar ou arrastar leva à
 * primeira mídia da letra; a letra atual aparece ampliada num balão.
 */
@Composable
internal fun IndiceLetras(letras: List<Pair<String, Int>>, modifier: Modifier = Modifier, aoIr: (Int) -> Unit) {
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
