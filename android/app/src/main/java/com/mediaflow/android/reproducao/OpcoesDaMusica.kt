package com.mediaflow.android.reproducao

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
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

/** Letra, velocidade e timer, ao lado da fila. Em uso, mostram o valor; fora disso, só o símbolo. */
@Composable
internal fun OpcoesDaMusica(estado: EstadoMusica, letraAberta: Boolean, aoLetra: () -> Unit, aoVelocidade: () -> Unit, aoSono: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val sono = lembrarSono(estado.sono)
    @Composable
    fun Opcao(descricao: String, ativa: Boolean, aoClicar: () -> Unit, conteudo: @Composable RowScope.() -> Unit) = Row(
        Modifier.clip(FormaCampo).then(if (ativa) Modifier.background(cores.primaryContainer) else Modifier).clickable(role = Role.Button, onClick = aoClicar)
            .semantics { contentDescription = descricao }.heightIn(min = AlvoMinimo).widthIn(min = AlvoMinimo).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), content = conteudo,
    )
    Opcao(if (letraAberta) "Fechar a letra" else "Letra da música", letraAberta, aoLetra) {
        Icon(Simbolo.Letra, null, Modifier.size(22.dp), tint = if (letraAberta) cores.onPrimaryContainer else cores.onSurface)
    }
    Spacer(Modifier.width(4.dp))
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

@Composable
internal fun FolhaDeVelocidade(atual: Float, aoEscolher: (Float) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    TituloDaFolha("Velocidade", "O tom da voz não muda.")
    Opcoes(Velocidades, atual, ::rotuloDaVelocidade) { aoEscolher(it); sair {} }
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
    Opcoes(listOf(15, 30, 45, 60), null, { if (it == 60) "1 h" else "$it min" }) { sair { aoEscolher(it) } }
    Bloco {
        LinhaDeAcao("No fim desta faixa", Simbolo.Nota) { sair { aoEscolher(-1) } }
        if (resta != null) LinhaDeAcao("Cancelar o timer", Simbolo.Fechar) { sair { aoEscolher(0) } }
    }
    Spacer(Modifier.height(8.dp))
}

/** Poucos valores, do mesmo tamanho e à vista de uma vez: quatro por linha. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Opcoes(valores: List<T>, atual: T?, rotulo: (T) -> String, aoEscolher: (T) -> Unit) {
    val cores = MaterialTheme.colorScheme
    val tato = lembrarTato()
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).selectableGroup(), maxItemsInEachRow = 4,
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        valores.forEach { valor ->
            val escolhida = valor == atual
            Box(
                Modifier.weight(1f).clip(FormaBotao).background(if (escolhida) cores.primary else cores.surfaceVariant)
                    .selectable(escolhida, role = Role.RadioButton) { tato.marcar(); aoEscolher(valor) }.heightIn(min = 52.dp),
                contentAlignment = Alignment.Center,
            ) { Text(rotulo(valor), style = MaterialTheme.typography.titleSmall, color = if (escolhida) cores.onPrimary else cores.onSurface) }
        }
        // A última linha incompleta mantém o tamanho das outras.
        repeat((4 - valores.size % 4) % 4) { Spacer(Modifier.weight(1f)) }
    }
}

/** Abre o equalizador que veio com o aparelho, já preso a esta música; nulo onde não há um. */
@Composable
internal fun lembrarEqualizador(sessaoDeSom: Int): (() -> Unit)? {
    val contexto = LocalContext.current
    // O Android exige esperar um resultado para aceitar o pedido.
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val pedido = remember(sessaoDeSom) {
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessaoDeSom)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, contexto.packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            .takeIf { sessaoDeSom > 0 && it.resolveActivity(contexto.packageManager) != null }
    } ?: return null
    return { runCatching { abrir.launch(pedido) } }
}
