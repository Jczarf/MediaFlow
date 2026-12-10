package com.mediaflow.android.biblioteca

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.FormaCampo

@Composable
internal fun EscolherColecaoDialogo(
    quantidade: Int, colecoes: List<ColecaoBiblioteca>, membros: Map<String, List<Midia>>,
    aoCriar: (String) -> Boolean, aoMover: (String) -> Boolean, aoFechar: () -> Unit,
) {
    var nome by rememberSaveable { mutableStateOf("") }
    var destino by rememberSaveable { mutableStateOf<String?>(null) }
    val existentes = remember(colecoes) { colecoes.sortedBy { it.nome.lowercase() } }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Adicionar à coleção") },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$quantidade ${if (quantidade == 1) "arquivo selecionado" else "arquivos selecionados"}. Os arquivos continuam no mesmo local.")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).selectable(destino == null, role = Role.RadioButton) { destino = null }) {
                    RadioButton(selected = destino == null, onClick = null)
                    Text("Criar coleção")
                }
                if (destino == null) OutlinedTextField(
                    nome, { nome = it.take(120) }, Modifier.fillMaxWidth(),
                    label = { Text("Nome da coleção") }, singleLine = true, shape = FormaCampo,
                )
                if (existentes.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Agrupamentos existentes", style = MaterialTheme.typography.titleSmall)
                    LazyColumn(Modifier.heightIn(max = 200.dp)) {
                        items(existentes, key = { it.id }) { c ->
                            Row(Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).selectable(destino == c.id, role = Role.RadioButton) { destino = c.id }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = destino == c.id, onClick = null)
                                Column(Modifier.weight(1f)) {
                                    Text(c.nome, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${membros[c.id].orEmpty().size} arquivos", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                shape = FormaBotao,
                enabled = destino?.let { id -> existentes.any { it.id == id } } ?: nome.isNotBlank(),
                onClick = { destino?.let(aoMover) ?: aoCriar(nome) },
            ) { Text(if (destino == null) "Criar" else "Mover") }
        },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}

@Composable
internal fun NomeColecaoDialogo(nomeAtual: String, aoConfirmar: (String) -> Unit, aoFechar: () -> Unit) {
    var nome by rememberSaveable(nomeAtual) { mutableStateOf(nomeAtual.take(120)) }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Renomear agrupamento") },
        text = { OutlinedTextField(nome, { nome = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true, shape = FormaCampo) },
        confirmButton = { Button(onClick = { aoConfirmar(nome) }, enabled = nome.isNotBlank(), shape = FormaBotao) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}

@Composable
internal fun AdicionarAColecaoDialogo(nome: String, candidatos: List<Midia>, aoConfirmar: (List<String>) -> Unit, aoFechar: () -> Unit) {
    var busca by rememberSaveable { mutableStateOf("") }
    var selecionados by rememberSaveable { mutableStateOf(listOf<String>()) }
    val disponiveis = remember(candidatos) { candidatos.mapTo(HashSet()) { it.id } }
    val marcados = remember(selecionados, disponiveis) { selecionados.filter { it in disponiveis }.toSet() }
    val encontrados = remember(candidatos, busca) {
        candidatos.filter { it.titulo.contains(busca.trim(), ignoreCase = true) }.sortedBy { it.titulo.lowercase() }
    }
    fun alternar(id: String) {
        selecionados = if (id in marcados) (marcados - id).toList() else (marcados + id).toList()
    }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Adicionar a $nome", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Selecione as mídias que entrarão neste agrupamento. Os arquivos permanecem no mesmo local.")
                OutlinedTextField(busca, { busca = it }, Modifier.fillMaxWidth(), label = { Text("Buscar arquivos") }, singleLine = true, shape = FormaCampo)
                if (encontrados.isEmpty()) Text("Nenhum arquivo encontrado.")
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(encontrados, key = { it.id }) { midia ->
                        Row(Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).toggleable(midia.id in marcados, role = Role.Checkbox) { alternar(midia.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = midia.id in marcados, onCheckedChange = null)
                            Column(Modifier.weight(1f)) {
                                Text(midia.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(midia.formatoQualidade, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text("${marcados.size} selecionados", style = MaterialTheme.typography.labelMedium)
            }
        },
        confirmButton = { Button(onClick = { aoConfirmar(marcados.toList()) }, enabled = marcados.isNotEmpty(), shape = FormaBotao) { Text("Mover") } },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    )
}
