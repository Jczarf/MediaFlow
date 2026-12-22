package com.mediaflow.android.reproducao

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mediaflow.android.SonoNoFimDaFaixa
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.Bloco
import com.mediaflow.android.ui.Folha
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.LinhaDeAcao
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TituloDaFolha
import com.mediaflow.android.ui.lembrarTato
import kotlinx.coroutines.delay

/** Quanto falta para a música parar: "28 min", "na faixa" ou nada. */
internal fun restaDoSono(ate: Long, agora: Long): String? = when {
    ate == SonoNoFimDaFaixa -> "no fim"
    ate <= 0 -> null
    else -> "${((ate - agora + 59_999) / 60_000).coerceAtLeast(1)} min"
}

@Composable
internal fun lembrarSono(ate: Long): String? {
    val resta by produceState(restaDoSono(ate, SystemClock.elapsedRealtime()), ate) {
        value = restaDoSono(ate, SystemClock.elapsedRealtime())
        while (ate > 0) { delay(5_000); value = restaDoSono(ate, SystemClock.elapsedRealtime()) }
    }
    return resta
}

/** Velocidade e timer, ao lado da fila. Em uso, mostram o valor; fora disso, só o símbolo. */
@Composable
internal fun OpcoesDaMusica(estado: EstadoMusica, aoVelocidade: () -> Unit, aoSono: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val sono = lembrarSono(estado.sono)
    @Composable
    fun Opcao(descricao: String, ativa: Boolean, aoClicar: () -> Unit, conteudo: @Composable RowScope.() -> Unit) = Row(
        Modifier.clip(FormaCampo).then(if (ativa) Modifier.background(cores.primaryContainer) else Modifier).clickable(role = Role.Button, onClick = aoClicar)
            .semantics { contentDescription = descricao }.heightIn(min = AlvoMinimo).widthIn(min = AlvoMinimo).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), content = conteudo,
    )
    val lenta = estado.velocidade != 1f
    Opcao("Velocidade, ${rotuloDaVelocidade(estado.velocidade)}", lenta, aoVelocidade) {
        Text(rotuloDaVelocidade(estado.velocidade), style = MaterialTheme.typography.labelLarge, color = if (lenta) cores.onPrimaryContainer else cores.onSurface)
    }
    Spacer(Modifier.width(4.dp))
    Opcao(if (sono == null) "Timer para dormir" else "Timer para dormir, $sono", sono != null, aoSono) {
        Icon(Simbolo.Lua, null, Modifier.size(22.dp), tint = if (sono != null) cores.onPrimaryContainer else cores.onSurface)
        if (sono != null) Text(sono, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = cores.onPrimaryContainer)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FolhaDeVelocidade(atual: Float, aoEscolher: (Float) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    val cores = MaterialTheme.colorScheme
    val tato = lembrarTato()
    TituloDaFolha("Velocidade", "O tom da voz não muda.")
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).selectableGroup(), maxItemsInEachRow = 4,
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Velocidades.forEach { valor ->
            val escolhida = valor == atual
            Box(
                Modifier.weight(1f).clip(FormaBotao).background(if (escolhida) cores.primary else cores.surfaceVariant)
                    .selectable(escolhida, role = Role.RadioButton) { tato.marcar(); aoEscolher(valor); sair {} }.heightIn(min = 52.dp),
                contentAlignment = Alignment.Center,
            ) { Text(rotuloDaVelocidade(valor), style = MaterialTheme.typography.titleSmall, color = if (escolhida) cores.onPrimary else cores.onSurface) }
        }
        // Oito lugares, sete valores: o último fica do tamanho dos outros.
        Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun FolhaDeSono(sono: Long, aoEscolher: (Int) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    val resta = lembrarSono(sono)
    TituloDaFolha(
        "Timer para dormir",
        when {
            sono == SonoNoFimDaFaixa -> "A música para no fim desta faixa."
            resta != null -> "A música para daqui a $resta."
            else -> "O volume baixa aos poucos e a música para sozinha."
        },
    )
    Bloco {
        if (resta != null) LinhaDeAcao("Cancelar o timer", Simbolo.Fechar) { sair { aoEscolher(0) } }
        listOf(15 to "15 minutos", 30 to "30 minutos", 45 to "45 minutos", 60 to "1 hora", -1 to "No fim desta faixa").forEach { (minutos, rotulo) ->
            LinhaDeAcao(rotulo, if (minutos < 0) Simbolo.Nota else Simbolo.Lua) { sair { aoEscolher(minutos) } }
        }
    }
    Spacer(Modifier.height(8.dp))
}
