package com.mediaflow.android.biblioteca

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.FormaCapsula
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.MosaicoDeCapas
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.alfaAnimado
import com.mediaflow.android.ui.Bloco
import com.mediaflow.android.ui.LinhaDeBloco
import com.mediaflow.android.ui.tamanho

/** Até aqui a lista cabe na tela, e buscar ou filtrar só tomaria o lugar dela. */
internal const val PoucosItens = 6

/** "4 vídeos", "13 áudios" ou, misturados, "17 mídias". */
internal fun quantasMidias(itens: List<Midia>): String {
    val n = itens.size
    val (um, varios) = when {
        itens.none { it.audio } -> "vídeo" to "vídeos"
        itens.all { it.audio } -> "áudio" to "áudios"
        else -> "mídia" to "mídias"
    }
    return if (n == 1) "1 $um" else "$n $varios"
}

/** "42 min", "3 h 05 min"; vazio quando nada informa a duração. */
internal fun tempoTotal(itens: List<Midia>): String {
    val s = itens.sumOf { it.duracao }
    return when {
        s <= 0 -> ""
        s < 60 -> "$s s"
        s < 3_600 -> "${(s + 30) / 60} min"
        else -> "${s / 3_600} h ${"%02d".format((s % 3_600) / 60)} min"
    }
}

/** Abertura de uma coleção: a capa, o nome e o que dá para fazer com ela, cada coisa com o seu espaço. */
@Composable
internal fun CabecalhoDaColecao(
    nome: String, itens: List<Midia>, imagem: (Midia) -> Any?, aoVoltar: () -> Unit, menu: @Composable () -> Unit,
    /** Nulo quando não há o que tocar. */
    aoTocar: (() -> Unit)?, rotuloTocar: String, aoAleatorio: (() -> Unit)?, habilitado: Boolean, aviso: String?,
) {
    val cores = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = aoVoltar, Modifier.offset(x = (-12).dp)) { Icon(Simbolo.Voltar, "Voltar à biblioteca") }
            menu()
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            MosaicoDeCapas(itens, imagem, Modifier.size(112.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(nome, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val resumo = remember(itens) { listOf(quantasMidias(itens), tempoTotal(itens).ifEmpty { tamanho(itens.sumOf { it.tamanho }) }).joinToString(", ") }
                Text(resumo, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
            }
        }
        if (aoTocar != null) Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Sozinho, ele fica do tamanho do que diz; em par, os dois dividem a linha.
            BotaoDoPainel(rotuloTocar, Simbolo.Reproduzir, principal = true, habilitado, if (aoAleatorio != null) Modifier.weight(1f) else Modifier.widthIn(min = 176.dp), aoTocar)
            if (aoAleatorio != null) BotaoDoPainel("Aleatório", Simbolo.Aleatorio, principal = false, habilitado, Modifier.weight(1f), aoAleatorio)
        }
        if (aviso != null) Text(aviso, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
    }
}

/** A biblioteca ainda sem nada: o painel diz para que ela serve e traz os dois jeitos de começar. */
@Composable
internal fun ConviteDaBiblioteca(aoBaixar: () -> Unit, aoImportar: (() -> Unit)?) = Column(Modifier.fillMaxWidth().padding(horizontal = Margem)) {
    Text(
        "Seus vídeos e músicas ficam aqui.", Modifier.padding(top = 14.dp, end = 72.dp, bottom = 22.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineLarge,
    )
    Row(Modifier.fillMaxWidth().padding(bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BotaoDoPainel("Baixar um link", Simbolo.Baixar, principal = true, habilitado = true, Modifier.weight(1.25f), aoBaixar)
        if (aoImportar != null) BotaoDoPainel("Importar", Simbolo.Importar, principal = false, habilitado = true, Modifier.weight(1f), aoImportar)
    }
}

/** O que a biblioteca vai fazer com o que chegar, no lugar onde as listas vão estar. */
@Composable
internal fun OQueABibliotecaFaz() = Bloco(Modifier.padding(start = Margem, end = Margem, top = 20.dp)) {
    LinhaDeBloco("Músicas", "Tocam com a tela apagada, com fila, letra e timer para dormir.", Simbolo.Nota)
    LinhaDeBloco("Vídeos", "Voltam de onde você parou, com legendas e janela flutuante.", Simbolo.Filme)
    LinhaDeBloco("Listas que se montam sozinhas", "Favoritas, mais tocadas e artistas aparecem conforme você usa.", Simbolo.Coracao)
}

@Composable
private fun BotaoDoPainel(rotulo: String, icone: ImageVector, principal: Boolean, habilitado: Boolean, modifier: Modifier, aoClicar: () -> Unit) = Button(
    onClick = aoClicar, enabled = habilitado, modifier = modifier.heightIn(min = AlvoMinimo).alpha(alfaAnimado(habilitado, .45f)), shape = FormaBotao, contentPadding = PaddingValues(horizontal = 14.dp),
    colors = ButtonDefaults.buttonColors(
        containerColor = if (principal) Color.White else Color.Black.copy(alpha = .18f), contentColor = if (principal) VermelhoMarca else Color.White,
        disabledContainerColor = if (principal) Color.White else Color.Black.copy(alpha = .18f), disabledContentColor = if (principal) VermelhoMarca else Color.White,
    ),
) {
    Icon(icone, null, Modifier.size(21.dp))
    Spacer(Modifier.width(8.dp))
    Text(rotulo, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Toca tudo o que a lista mostra, na ordem dela ou sorteado. */
@Composable
internal fun TocarTudo(titulo: String, faixas: List<Midia>, habilitado: Boolean, modifier: Modifier, aoTocar: () -> Unit, aoAleatorio: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(horizontal = Margem).padding(top = 20.dp).alpha(alfaAnimado(habilitado, .45f)).clip(FormaBloco).background(cores.surfaceVariant)
            .clickable(enabled = habilitado, role = Role.Button, onClick = aoTocar).padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(FormaCapsula).background(VermelhoMarca), contentAlignment = Alignment.Center) {
            Icon(Simbolo.Reproduzir, null, Modifier.size(24.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            val resumo = remember(faixas) { listOf(quantasMidias(faixas), tempoTotal(faixas)).filter { it.isNotEmpty() }.joinToString(", ") }
            Text(resumo, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
        }
        IconButton(onClick = aoAleatorio, enabled = habilitado) { Icon(Simbolo.Aleatorio, "Tocar em ordem aleatória", tint = cores.primary) }
    }
}

/** O que o filtro ou a busca encontrou, com a saída ao lado. */
@Composable
internal fun ResumoDosResultados(texto: String, aoLimpar: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = Margem, end = 6.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = aoLimpar) { Text("Limpar") }
}
