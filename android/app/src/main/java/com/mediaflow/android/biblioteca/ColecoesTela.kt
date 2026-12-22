package com.mediaflow.android.biblioteca

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.Bloco
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.BotaoSecundario
import com.mediaflow.android.ui.CampoDaFolha
import com.mediaflow.android.ui.Falta
import com.mediaflow.android.ui.Folha
import com.mediaflow.android.ui.LinhaDeAcao
import com.mediaflow.android.ui.MidiaDaFolha
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.MosaicoDeCapas
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TituloDaFolha
import com.mediaflow.android.ui.VazioCurto
import com.mediaflow.android.ui.abaEscolhida
import com.mediaflow.android.ui.formaSegmento
import com.mediaflow.android.ui.imagemDaLinha

private const val MaximoDoNome = 120

private fun arquivos(n: Int) = if (n == 1) "1 arquivo" else "$n arquivos"

/** Para onde vão os arquivos: um toque numa coleção que já existe, ou o nome de uma nova. */
@Composable
internal fun FolhaDeColecoes(
    quantidade: Int, colecoes: List<ColecaoBiblioteca>, membros: Map<String, List<Midia>>, imagem: (Midia) -> Any?,
    aoCriar: (String) -> Unit, aoMover: (String) -> Unit, aoFechar: () -> Unit,
) = Folha(aoFechar) { sair ->
    var criando by rememberSaveable { mutableStateOf(colecoes.isEmpty()) }
    var nome by rememberSaveable { mutableStateOf("") }
    val existentes = remember(colecoes) { colecoes.sortedBy { semAcento(it.nome) } }
    TituloDaFolha(
        if (criando) "Nova coleção" else "Adicionar à coleção",
        if (quantidade == 1) "O arquivo continua na mesma pasta." else "Os $quantidade arquivos continuam na mesma pasta.",
    )
    if (criando) {
        val criar = { if (nome.isNotBlank()) sair { aoCriar(nome) } }
        CampoDaFolha(nome, { nome = it.take(MaximoDoNome) }, "Nome da coleção", focar = true, aoConcluir = criar)
        Spacer(Modifier.height(18.dp))
        BotaoPrincipal("Criar coleção", Simbolo.Visto, criar, habilitado = nome.isNotBlank())
        if (existentes.isNotEmpty()) BotaoSecundario("Escolher uma que já existe") { criando = false }
    } else Bloco {
        LinhaDeAcao("Nova coleção", Simbolo.Agrupar) { criando = true }
        existentes.forEach { colecao ->
            val itens = membros[colecao.id].orEmpty()
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button) { sair { aoMover(colecao.id) } }
                    .heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MosaicoDeCapas(itens, imagem, Modifier.size(48.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                    Text(colecao.nome, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(arquivos(itens.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun FolhaDeNome(nomeAtual: String, aoConfirmar: (String) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    var nome by rememberSaveable(nomeAtual) { mutableStateOf(nomeAtual.take(MaximoDoNome)) }
    val salvar = { if (nome.isNotBlank()) sair { if (nome.trim() != nomeAtual) aoConfirmar(nome) } }
    TituloDaFolha("Renomear")
    CampoDaFolha(nome, { nome = it.take(MaximoDoNome) }, "Nome", focar = true, aoConcluir = salvar)
    Spacer(Modifier.height(18.dp))
    BotaoPrincipal("Salvar nome", Simbolo.Visto, salvar, habilitado = nome.isNotBlank())
}

/** Nome e artista de uma mídia; de várias, só o artista, que passa a ser o mesmo. */
@Composable
internal fun FolhaDeEtiquetas(itens: List<Midia>, imagem: (Midia) -> Any?, aoConfirmar: (String?, String) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    val uma = itens.singleOrNull()
    val chave = itens.joinToString { it.id }
    val autorAtual = remember(chave) { itens.map { it.autor }.distinct().singleOrNull().orEmpty() }
    var titulo by rememberSaveable(chave) { mutableStateOf(uma?.titulo.orEmpty()) }
    var autor by rememberSaveable(chave) { mutableStateOf(autorAtual) }
    val valido = uma == null || titulo.isNotBlank()
    val salvar = { if (valido) sair { if (uma == null || titulo != uma.titulo || autor != uma.autor) aoConfirmar(uma?.let { titulo }, autor) } }
    TituloDaFolha(if (uma != null) "Editar nome e artista" else "Artista de ${arquivos(itens.size)}", "Vale na biblioteca, no player e nas cópias que você exportar. O arquivo na pasta continua igual.")
    if (uma != null) {
        Bloco { MidiaDaFolha(uma, imagem, uma.formatoQualidade) }
        Spacer(Modifier.height(14.dp))
        CampoDaFolha(titulo, { titulo = it.take(MaximoDoTitulo) }, "Nome", rotulado = true)
        Spacer(Modifier.height(10.dp))
    }
    CampoDaFolha(autor, { autor = it.take(MaximoDoAutor) }, "Artista ou canal", focar = uma == null, aoConcluir = salvar, rotulado = true)
    Spacer(Modifier.height(18.dp))
    BotaoPrincipal("Salvar", Simbolo.Visto, salvar, habilitado = valido)
}

/** Escolhe na biblioteca o que entra na coleção aberta. */
@Composable
internal fun FolhaDeArquivos(nome: String, candidatos: List<Midia>, imagem: (Midia) -> Any?, aoConfirmar: (List<String>) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar, rola = false) { sair ->
    var busca by rememberSaveable { mutableStateOf("") }
    var selecionados by rememberSaveable { mutableStateOf(listOf<String>()) }
    // Um arquivo pode sair da biblioteca com a folha aberta.
    val marcados = remember(selecionados, candidatos) { selecionados.toHashSet().apply { retainAll(candidatos.mapTo(HashSet()) { it.id }) } }
    val encontrados = remember(candidatos, busca) {
        val termo = palavras(busca)
        candidatos.filter { corresponde(it.titulo, termo) }.sortedBy { semAcento(it.titulo) }
    }
    val cores = MaterialTheme.colorScheme
    TituloDaFolha("Adicionar a $nome")
    if (candidatos.isEmpty()) {
        VazioCurto(Falta.Midia, "Nada mais para adicionar", "Tudo o que está na biblioteca já faz parte desta coleção.", Modifier.padding(bottom = 18.dp))
        BotaoPrincipal("Entendi", Simbolo.Visto, { sair {} })
        return@Folha
    }
    CampoDaFolha(busca, { busca = it }, "Buscar na biblioteca", icone = Simbolo.Buscar)
    Spacer(Modifier.height(12.dp))
    if (encontrados.isEmpty()) VazioCurto(Falta.Resultado, "Nada com “${busca.trim()}”", "Confira a grafia ou use menos palavras.")
    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(encontrados, key = { _, midia -> midia.id }) { i, midia ->
            val marcado = midia.id in marcados
            Row(
                Modifier.fillMaxWidth().clip(formaSegmento(i == 0, i == encontrados.lastIndex)).background(if (marcado) cores.abaEscolhida else cores.surfaceVariant)
                    .toggleable(marcado, role = Role.Checkbox) { selecionados = if (it) selecionados + midia.id else selecionados - midia.id }
                    .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(checked = marcado, onCheckedChange = null)
                Miniatura(imagemDaLinha(midia, imagem), 0, midia.audio, Modifier.size(44.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                    Text(midia.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (midia.formatoQualidade.isNotEmpty()) Text(midia.formatoQualidade, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    BotaoPrincipal(
        if (marcados.isEmpty()) "Escolha os arquivos" else "Adicionar ${arquivos(marcados.size)}", Simbolo.Agrupar,
        { sair { aoConfirmar(marcados.toList()) } }, habilitado = marcados.isNotEmpty(),
    )
}
