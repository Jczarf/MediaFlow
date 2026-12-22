package com.mediaflow.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** O que faltou, no símbolo que essa coisa tem no resto do app. */
internal enum class Falta(val simbolo: ImageVector) {
    Musica(Simbolo.Nota), Video(Simbolo.Filme), Resultado(Simbolo.Buscar), Midia(Simbolo.Biblioteca), Arquivo(Simbolo.Pasta)
}

/**
 * Lugar sem nada para mostrar: a primeira linha diz o motivo, e as de [saidas]
 * levam adiante. São as linhas de sempre, sem desenho no lugar do que falta:
 * capas vazias parecem capas que não carregaram.
 */
@Composable
internal fun Vazio(falta: Falta, titulo: String, texto: String, modifier: Modifier = Modifier, saidas: @Composable ColumnScope.() -> Unit = {}) {
    val cores = MaterialTheme.colorScheme
    Bloco(modifier) {
        Row(
            Modifier.fillMaxWidth().background(cores.surfaceVariant).padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 18.dp)
                .semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // O motivo fica em cinza: a cor é das ações, logo abaixo.
            Icon(falta.simbolo, null, Modifier.size(24.dp), tint = cores.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium)
                Text(texto, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
            }
        }
        saidas()
    }
}
