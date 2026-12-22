package com.mediaflow.android.biblioteca

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.android.reproducao.Ponto
import com.mediaflow.android.ui.CabecalhoSecao
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.IconeDeBloco
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.MosaicoDeCapas
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.pressionavel

/** "Faltam 12 min", ou só segundos quando está no fim. */
internal fun faltam(ponto: Ponto): String {
    val s = ((ponto.duracao - ponto.ms) / 1_000).coerceAtLeast(1)
    return when {
        s < 60 -> if (s == 1L) "Falta 1 s" else "Faltam $s s"
        s < 3_600 -> ((s + 30) / 60).let { if (it == 1L) "Falta 1 min" else "Faltam $it min" }
        else -> "Faltam ${s / 3_600} h ${(s % 3_600) / 60} min"
    }
}

/** O que ficou pela metade: um toque e segue do mesmo ponto. */
@Composable
internal fun PrateleiraContinuar(itens: List<Midia>, pontos: Map<String, Ponto>, imagem: (Midia) -> Any?, modifier: Modifier, aoAbrir: (Midia) -> Unit) = Column(modifier) {
    CabecalhoSecao("Continuar", Modifier.padding(start = Margem, end = 8.dp, top = 8.dp))
    val unica = itens.singleOrNull()
    if (unica != null) CartaoContinuar(unica, pontos[unica.id] ?: return@Column, imagem) { aoAbrir(unica) }
    else LazyRow(contentPadding = PaddingValues(horizontal = Margem - 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(itens, key = { it.id }) { midia ->
            val ponto = pontos[midia.id] ?: return@items
            val interacao = remember { MutableInteractionSource() }
            Column(
                Modifier.animateItem().width(204.dp).pressionavel(interacao, .97f).clip(FormaCampo).clickable(interacao, ripple(), onClickLabel = "Continuar", role = Role.Button) { aoAbrir(midia) }.padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Miniatura(imagemDaLinha(midia, imagem), 0, midia.audio, Modifier.fillMaxWidth().aspectRatio(16f / 9), visto = ponto.fracao)
                Text(midia.titulo, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(faltam(ponto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Uma só coisa pela metade ocupa a linha inteira, em vez de deixar um vão ao lado. */
@Composable
private fun CartaoContinuar(midia: Midia, ponto: Ponto, imagem: (Midia) -> Any?, aoAbrir: () -> Unit) {
    val interacao = remember { MutableInteractionSource() }
    val cores = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Margem, vertical = 4.dp).pressionavel(interacao, .98f).clip(FormaBloco).background(cores.surfaceVariant)
            .clickable(interacao, ripple(), onClickLabel = "Continuar", role = Role.Button, onClick = aoAbrir).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Miniatura(imagemDaLinha(midia, imagem), 0, midia.audio, Modifier.width(132.dp).aspectRatio(16f / 9), visto = ponto.fracao)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(midia.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(faltam(ponto), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
        }
        Icon(Simbolo.Reproduzir, null, Modifier.padding(end = 6.dp).size(26.dp), tint = cores.primary)
    }
}

/** Favoritas e mais tocadas, lado a lado; sozinha, uma ocupa a linha. */
@Composable
internal fun AtalhosDaBiblioteca(listas: List<ListaPropria>, modifier: Modifier, aoMedir: (String, androidx.compose.ui.layout.LayoutCoordinates) -> Unit, aoAbrir: (String) -> Unit) = Row(
    modifier.fillMaxWidth().padding(horizontal = Margem).padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    listas.forEach { lista ->
        val interacao = remember { MutableInteractionSource() }
        Row(
            Modifier.weight(1f).onGloballyPositioned { aoMedir(lista.id, it) }.pressionavel(interacao, .97f).clip(FormaBloco).background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(interacao, ripple(), role = Role.Button) { aoAbrir(lista.id) }.heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconeDeBloco(lista.simbolo)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(lista.nome, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(quantasMidias(lista.midias.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

private val ListaPropria.simbolo: ImageVector get() = if (id == ListaFavoritas) Simbolo.CoracaoCheio else Simbolo.Onda

private fun quantasMidias(n: Int) = if (n == 1) "1 mídia" else "$n mídias"

@Composable
internal fun PrateleiraDeArtistas(lista: List<ListaPropria>, imagem: (Midia) -> Any?, modifier: Modifier, aoMedir: (String, androidx.compose.ui.layout.LayoutCoordinates) -> Unit, aoAbrir: (String) -> Unit) = Column(modifier) {
    CabecalhoSecao("Artistas", Modifier.padding(start = Margem, end = 8.dp, top = 8.dp), contagem = lista.size)
    LazyRow(contentPadding = PaddingValues(horizontal = Margem - 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(lista, key = { it.id }) { artista ->
            val interacao = remember { MutableInteractionSource() }
            Column(
                Modifier.animateItem().width(124.dp).pressionavel(interacao, .97f).clip(FormaCampo)
                    .clickable(interacao, ripple(), role = Role.Button) { aoAbrir(artista.id) }.semantics(mergeDescendants = true) { contentDescription = "Abrir ${artista.nome}" }.padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                MosaicoDeCapas(artista.midias, imagem, Modifier.fillMaxWidth().aspectRatio(1f).onGloballyPositioned { aoMedir(artista.id, it) })
                Text(artista.nome, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(quantasMidias(artista.midias.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
