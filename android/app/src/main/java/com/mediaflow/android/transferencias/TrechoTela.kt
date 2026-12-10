package com.mediaflow.android.transferencias

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.io.Serializable
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.tamanho

/** O que o usuário escolheu na tela: mídia inteira ou um trecho, com os dígitos digitados. */
internal data class PedidoTrecho(val ativo: Boolean, val inicio: String, val fim: String) : Serializable {
    companion object {
        fun inicial(duracao: Long) = PedidoTrecho(false, "0", digitosDe(duracao.coerceAtLeast(0)))
    }
}

/** Avaliação do pedido; `null` quando é a mídia inteira. */
internal fun PedidoTrecho.avaliar(duracao: Long): AvaliacaoTrecho? = if (ativo) avaliarTrecho(inicio, fim, duracao) else null

/**
 * Escolha entre a mídia inteira e um trecho. Os campos usam máscara de
 * tempo preenchida da direita (230 vira 2:30), a barra acompanha os campos
 * e os atalhos preenchem o início e o fim. Os erros aparecem ao lado de cada
 * campo, com o motivo, enquanto se digita.
 */
@Composable
internal fun SeletorTrecho(
    consulta: Consulta,
    opcao: Opcao,
    pedido: PedidoTrecho,
    aoMudar: (PedidoTrecho) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cores = MaterialTheme.colorScheme
    val duracao = consulta.duracao
    val disponivel = podeRecortar(consulta, opcao)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("O que baixar", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().selectableGroup()) {
            listOf(if (opcao.audio) "Áudio inteiro" else "Vídeo inteiro", "Trecho").forEachIndexed { i, rotulo ->
                SegmentedButton(
                    selected = (i == 1) == (pedido.ativo && disponivel),
                    onClick = { aoMudar(pedido.copy(ativo = i == 1)) },
                    enabled = i == 0 || disponivel,
                    shape = SegmentedButtonDefaults.itemShape(i, 2, FormaCampo),
                    modifier = Modifier.heightIn(min = AlvoMinimo),
                    icon = { Icon(if (i == 0) Simbolo.Baixar else Simbolo.Recortar, null, Modifier.size(18.dp)) },
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = cores.primaryContainer,
                        activeContentColor = cores.onPrimaryContainer,
                        activeBorderColor = cores.primary,
                        inactiveContainerColor = cores.surface,
                        inactiveContentColor = cores.onSurface,
                        inactiveBorderColor = cores.outlineVariant,
                    ),
                ) { Text(rotulo, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
        }
        if (!disponivel) {
            Text(
                if (duracao <= 0) "Trecho indisponível: a origem não informou a duração." else "Trecho indisponível para este link.",
                style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            pedido.ativo && disponivel,
            enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeIn(tween(Movimento.Media)),
            exit = shrinkVertically(tween(Movimento.Curta, easing = Movimento.Saida)) + fadeOut(tween(Movimento.Curta)),
        ) {
            CamposTrecho(opcao, duracao, pedido, aoMudar)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CamposTrecho(opcao: Opcao, duracao: Long, pedido: PedidoTrecho, aoMudar: (PedidoTrecho) -> Unit) {
    val cores = MaterialTheme.colorScheme
    val foco = LocalFocusManager.current
    val avaliacao = avaliarTrecho(pedido.inicio, pedido.fim, duracao)
    val a = ((lerTempo(pedido.inicio) as? LeituraTempo.Valido)?.segundos ?: 0L).coerceIn(0L, duracao)
    val b = ((lerTempo(pedido.fim) as? LeituraTempo.Valido)?.segundos ?: duracao).coerceIn(0L, duracao)
    val trecho = avaliacao.trecho
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RangeSlider(
            value = a.toFloat()..maxOf(a, b).toFloat(),
            onValueChange = { faixa ->
                val inicio = faixa.start.toLong().coerceIn(0L, duracao)
                val fim = faixa.endInclusive.toLong().coerceIn(0L, duracao)
                aoMudar(pedido.copy(inicio = digitosDe(inicio), fim = digitosDe(fim)))
            },
            valueRange = 0f..duracao.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Trecho"
                stateDescription = if (trecho != null) {
                    "de ${relogio(trecho.inicio)} a ${relogio(trecho.fim)}"
                } else {
                    "Intervalo inválido. Verifique Início e Fim."
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CampoTempo(
                "Início", pedido.inicio, avaliacao.erroInicio, Modifier.weight(1f), ImeAction.Next,
                { aoMudar(pedido.copy(inicio = it)) }, { foco.moveFocus(androidx.compose.ui.focus.FocusDirection.Next) },
            )
            CampoTempo(
                "Fim", pedido.fim, avaliacao.erroFim, Modifier.weight(1f), ImeAction.Done,
                { aoMudar(pedido.copy(fim = it)) }, { foco.clearFocus() },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { aoMudar(pedido.copy(inicio = "0")) }, label = { Text("Do início") })
            AssistChip(onClick = { aoMudar(pedido.copy(fim = digitosDe(duracao))) }, label = { Text("Até o fim (${relogio(duracao)})") })
        }
        if (trecho != null) {
            if (trecho.cobreTudo(duracao)) {
                Text("A mídia inteira será baixada sem recorte.", style = MaterialTheme.typography.bodyMedium)
            } else {
                val estimado = if (opcao.tamanho > 0) " · ≈ ${tamanho(opcao.tamanho * trecho.duracao / duracao)}" else ""
                Text(
                    "${relogio(trecho.inicio)} a ${relogio(trecho.fim)} · ${relogio(trecho.duracao)} de duração$estimado",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
                Text(
                    buildString {
                        append("A mídia inteira é baixada para o recorte. Só o trecho é salvo.")
                        if (!opcao.audio) append(" O vídeo pode começar no quadro-chave anterior ao ponto escolhido.")
                    },
                    style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CampoTempo(
    rotulo: String,
    digitos: String,
    erro: String?,
    modifier: Modifier,
    acao: ImeAction,
    aoMudar: (String) -> Unit,
    aoConfirmar: () -> Unit,
) {
    val texto = mascararTempo(digitos)
    OutlinedTextField(
        // O cursor fica sempre no fim: a máscara é preenchida da direita, como num cronômetro.
        value = TextFieldValue(texto, TextRange(texto.length)),
        onValueChange = { novo -> aoMudar(digitosDeTempo(novo.text)) },
        label = { Text(rotulo) },
        placeholder = { Text("0:00") },
        isError = erro != null,
        supportingText = erro?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = acao),
        keyboardActions = KeyboardActions(onNext = { aoConfirmar() }, onDone = { aoConfirmar() }),
        shape = FormaCampo,
        colors = coresDoCampo(),
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
        modifier = modifier,
    )
}
