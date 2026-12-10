package com.mediaflow.android.biblioteca

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import com.mediaflow.android.armazenamento.descreverArvore
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.mediaflow.android.armazenamento.pastaSugerida
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.CabecalhoTela
import com.mediaflow.android.ui.FormaCartao
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.LarguraMaxima
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.MenuSelecao
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.tamanho

@Composable
internal fun RecuperacaoTela(biblioteca: Biblioteca, sessoes: Sessoes, estado: RecuperacaoSessao, voltar: () -> Unit, aoRecuperar: (Int) -> Unit) {
    val contexto = LocalContext.current
    val escopo = estado.escopo
    val sessao = estado.id
    var manifesto by estado.manifesto
    var fonte by estado.fonte
    var semManifesto by estado.semManifesto
    var pastas by estado.pastas
    var projeto by estado.projeto
    var busca by estado.busca
    var escolhidos by estado.escolhidos
    var operacao by estado.operacao
    var job by estado.job
    var mensagem by estado.mensagem
    var erro by estado.erro
    var examinados by estado.examinados
    var bytes by estado.bytes
    var confirmar by estado.confirmar
    var organizacaoImportacao by estado.organizacaoImportacao
    var mostrarProblemas by remember { mutableStateOf(false) }
    val bibliotecaAtual by biblioteca.midias.collectAsState()
    val organizacaoAtual by biblioteca.organizacao.collectAsState()
    val colecoes = remember(bibliotecaAtual, organizacaoAtual) { organizacaoAtual.grupos(bibliotecaAtual) }
    var seletorAberto by estado.seletorAberto
    val totalRecuperado by estado.totalRecuperado
    LaunchedEffect(totalRecuperado) {
        totalRecuperado?.let { total -> aoRecuperar(total) }
    }
    val ocupado = operacao != null || seletorAberto

    fun limparResultado() { busca = null; escolhidos = emptySet(); confirmar = false; organizacaoImportacao = OrganizacaoImportacao(); mostrarProblemas = false }
    fun executar(tipo: OperacaoRecuperacao, bloco: suspend () -> Unit) {
        if (operacao != null) return
        mensagem = null; erro = false; operacao = tipo
        job = escopo.launch {
            try { bloco() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                erro = true
                mensagem = (e as? ErroMidia)?.message ?: if (e is LimiteRecuperacao) e.message else "Não foi possível concluir. Confira o documento e as permissões."
            } finally { operacao = null }
        }
    }
    fun procurar(noProjeto: Boolean) {
        val backup = manifesto
        val semBackup = semManifesto
        val arvores = if (noProjeto) emptyList() else pastas
        if (operacao != null || (!noProjeto && arvores.isEmpty())) return
        if (!semBackup && backup?.midias.isNullOrEmpty()) {
            erro = true
            mensagem = "O documento selecionado não contém registros. Escolha outro ou importe somente mídias."
            return
        }
        projeto = noProjeto
        limparResultado()
        examinados = 0
        bytes = 0
        executar(OperacaoRecuperacao.Buscando) {
            val progresso: (Int, Long) -> Unit = { n, b -> examinados = n; bytes = b }
            val resultado = if (semBackup) biblioteca.buscarSemManifesto(arvores, noProjeto, progresso)
            else biblioteca.buscarRecuperacao(requireNotNull(backup), arvores, noProjeto, progresso)
            busca = resultado
            escolhidos = resultado.candidatos.filter { it.situacao == SituacaoRecuperacao.Recuperavel }.mapTo(hashSetOf()) { it.midia.id }
        }
    }
    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        val uri = resultado.data?.data
        if (resultado.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            examinados = 0
            executar(OperacaoRecuperacao.Exportando) {
                val exportacao = biblioteca.exportarBiblioteca(uri) { examinados = it }
                mensagem = "Biblioteca exportada: ${exportacao.total} mídia(s) e registros em ${exportacao.nome}."
            }
        }
    }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        if (uri != null) executar(OperacaoRecuperacao.Lendo) {
            val lido = biblioteca.abrirManifesto(uri)
            semManifesto = false; manifesto = lido; fonte = "Registros selecionados"; limparResultado()
            if (lido.midias.isEmpty()) mensagem = "Este documento não contém registros."
        }
    }
    val selecionar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        val uri = resultado.data?.data
        if (resultado.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            try {
                biblioteca.autorizarPastaRecuperacao(sessao, uri)
                if (semManifesto) {
                    pastas.filter { it != uri }.forEach { biblioteca.retirarPastaRecuperacao(sessao, it) }
                    pastas = listOf(uri)
                } else {
                    pastas = (pastas + uri).distinct()
                }
                procurar(noProjeto = false)
            } catch (e: Exception) { erro = true; mensagem = (e as? ErroMidia)?.message ?: "O Android não concedeu leitura permanente a esta pasta." }
        }
    }
    fun abrirSeletor(acao: () -> Unit) {
        if (ocupado) return
        seletorAberto = true; sessoes.abrindoFluxoProprio()
        try { acao() } catch (_: Exception) {
            seletorAberto = false; sessoes.fluxoProprioConcluido(); erro = true; mensagem = "O seletor de documentos não está disponível."
        }
    }
    val atuais = busca
    val elegiveis = remember(atuais) { atuais?.candidatos.orEmpty().filter { it.situacao == SituacaoRecuperacao.Recuperavel } }
    val contagens = remember(atuais) { atuais?.candidatos.orEmpty().groupingBy { it.situacao }.eachCount() }
    val indisponiveis = remember(atuais) {
        atuais?.candidatos.orEmpty().filter { it.situacao != SituacaoRecuperacao.Recuperavel }
    }
    val destino = if (!semManifesto) "Organização dos registros recuperados"
    else when (organizacaoImportacao.modo) {
        ModoImportacao.Avulsas -> "Mídias avulsas"
        ModoImportacao.Pastas -> "Coleções por subpasta; mídias da pasta principal ficam avulsas"
        ModoImportacao.Existente -> colecoes.firstOrNull { it.id == organizacaoImportacao.destino }?.nome?.let { "Coleção: $it" } ?: "Escolher coleção"
        ModoImportacao.Nova -> "Nova coleção: ${organizacaoImportacao.nome.trim()}"
    }
    val podeAdicionar = !ocupado && escolhidos.isNotEmpty() &&
        (!semManifesto || when (organizacaoImportacao.modo) {
            ModoImportacao.Nova -> runCatching { nomeColecao(organizacaoImportacao.nome) }.isSuccess
            ModoImportacao.Existente -> colecoes.any { it.id == organizacaoImportacao.destino }
            else -> true
        })
    val adicionar: @Composable () -> Unit = {
        BotaoPrincipal(
            "Adicionar ${escolhidos.size} ${if (escolhidos.size == 1) "mídia" else "mídias"}",
            Simbolo.Avancar, { confirmar = true }, habilitado = podeAdicionar,
        )
    }
    Dialog(onDismissRequest = { if (!ocupado) voltar() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, dismissOnBackPress = !ocupado)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val fixarAcao = atuais != null && elegiveis.isNotEmpty() &&
                    maxHeight >= 360.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                Column(Modifier.widthIn(max = LarguraMaxima).fillMaxSize()) {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = Margem, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (atuais == null) item {
                            TextButton(onClick = voltar, enabled = !ocupado) { Icon(Simbolo.Voltar, null); Spacer(Modifier.width(8.dp)); Text(if (estado.daBiblioteca) "Voltar à biblioteca" else "Voltar às configurações") }
                            CabecalhoTela("Importar e exportar", "Adicione arquivos do aparelho ou transfira sua biblioteca.")
                        } else item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IconButton(onClick = voltar, enabled = !ocupado, modifier = Modifier.size(AlvoMinimo)) {
                                    Icon(Simbolo.Voltar, if (estado.daBiblioteca) "Voltar à biblioteca" else "Voltar às configurações")
                                }
                                Text("Importar mídias", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        if (atuais == null && operacao != OperacaoRecuperacao.Buscando && operacao != OperacaoRecuperacao.Exportando) item {
                            manifesto?.let {
                                Text("$fonte · ${it.midias.size} registros", style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = {
                                    semManifesto = true
                                    manifesto = null
                                    limparResultado()
                                    mensagem = null
                                }, enabled = !ocupado) { Text("Importar somente mídias") }
                            }
                            Surface(shape = FormaCartao, color = MaterialTheme.colorScheme.surface) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Mídias do aparelho", style = MaterialTheme.typography.titleMedium)
                                    Text("Os arquivos permanecem na pasta original.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    BotaoPrincipal("Escolher pasta", Simbolo.Pasta, {
                                        abrirSeletor {
                                            selecionar.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                                                if (android.os.Build.VERSION.SDK_INT >= 26 && pastas.isEmpty()) {
                                                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, pastaSugerida())
                                                }
                                            })
                                        }
                                    }, habilitado = !ocupado && (semManifesto || pastas.size < 16))
                                    TextButton(onClick = { procurar(noProjeto = true) }, enabled = !ocupado) {
                                        Text("Buscar na pasta do MediaFlow")
                                    }
                                    if (pastas.isNotEmpty()) {
                                        TextButton(onClick = { procurar(noProjeto = false) }, enabled = !ocupado) {
                                            Text(if (pastas.size == 1) "Procurar na pasta autorizada" else "Procurar nas pastas autorizadas")
                                        }
                                    }
                                }
                            }
                        }
                        if (atuais == null) items(pastas, key = { it.toString() }) { uri ->
                            val nome = remember(uri) { descreverArvore(contexto, uri).second }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(nome, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = {
                                    biblioteca.retirarPastaRecuperacao(sessao, uri)
                                    pastas = pastas - uri
                                    limparResultado()
                                }, enabled = !ocupado) { Text("Retirar") }
                            }
                        }
                        if (operacao != null) item {
                            val rotulo = when (operacao) {
                                OperacaoRecuperacao.Exportando -> "Exportando biblioteca…"
                                OperacaoRecuperacao.Lendo -> "Lendo registros…"
                                OperacaoRecuperacao.Buscando -> "Procurando mídias…"
                                else -> "Conferindo arquivos e adicionando à biblioteca…"
                            }
                            Text(rotulo, style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (operacao == OperacaoRecuperacao.Exportando) {
                                Text("$examinados mídias copiadas e conferidas")
                                TextButton(onClick = { job?.cancel(); mensagem = "Exportação cancelada. Pode ter ficado uma pasta incompleta; os originais foram preservados." }) { Text("Cancelar exportação") }
                            }
                            if (operacao == OperacaoRecuperacao.Buscando) {
                                Text("$examinados arquivos examinados · ${tamanho(bytes)} lidos")
                                TextButton(onClick = { job?.cancel(); limparResultado(); mensagem = "Busca cancelada. Nenhum registro alterado." }) { Text("Cancelar busca") }
                            }
                        }
                        mensagem?.let { texto -> item { AvisoAcao(texto, grave = erro) } }
                        if (atuais == null && operacao == null) item {
                            Surface(shape = FormaCartao, color = MaterialTheme.colorScheme.surface) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Biblioteca completa", style = MaterialTheme.typography.titleMedium)
                                    OutlinedButton(onClick = { abrirSeletor { abrir.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } },
                                        enabled = !ocupado, modifier = Modifier.fillMaxWidth().heightIn(min = AlvoMinimo), shape = FormaBotao) { Text("Importar biblioteca") }
                                    Text("Selecione os registros exportados e a pasta das mídias para recuperar títulos, origens e coleções.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    OutlinedButton(onClick = { abrirSeletor {
                                        exportar.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                                            if (android.os.Build.VERSION.SDK_INT >= 26) putExtra(DocumentsContract.EXTRA_INITIAL_URI, pastaSugerida())
                                        })
                                    } }, enabled = !ocupado, modifier = Modifier.fillMaxWidth().heightIn(min = AlvoMinimo), shape = FormaBotao) { Text("Exportar biblioteca") }
                                    Text("Copia e confere as mídias e os registros em uma nova pasta. Os originais permanecem intactos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (atuais != null) {
                            item {
                                if (projeto) {
                                    Text("Pasta do projeto · Download/MediaFlow", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (atuais.candidatos.isEmpty()) {
                                    Text("Nenhuma mídia compatível encontrada. Confira a pasta e a permissão de leitura.")
                                } else if (elegiveis.isEmpty()) {
                                    Text("Nenhuma mídia nova disponível para adicionar.")
                                }
                                if (atuais.candidatos.isNotEmpty()) {
                                    Text("${elegiveis.size} ${if (elegiveis.size == 1) "mídia disponível" else "mídias disponíveis"} · ${contagens[SituacaoRecuperacao.JaRegistrada] ?: 0} já na biblioteca")
                                }
                                TextButton(onClick = { limparResultado() }, enabled = !ocupado) { Text("Alterar busca") }
                                contagens[SituacaoRecuperacao.Ausente]?.let { Text("$it sem correspondência") }
                                contagens[SituacaoRecuperacao.Ambigua]?.let { Text("$it com mais de uma cópia. Escolha uma pasta que contenha apenas a cópia desejada.") }
                                contagens[SituacaoRecuperacao.Conflito]?.let { Text("$it com conflito de registro ou documento") }
                                if (atuais.inventario.ignorados > 0) Text(if (atuais.inventario.ignorados == 1) "1 arquivo ignorado: formato não suportado." else "${atuais.inventario.ignorados} arquivos ignorados: formato não suportado.", style = MaterialTheme.typography.bodySmall)
                                if (atuais.inventario.inacessiveis > 0) Text(if (atuais.inventario.inacessiveis == 1) "1 arquivo não pôde ser validado." else "${atuais.inventario.inacessiveis} arquivos não puderam ser validados.", style = MaterialTheme.typography.bodySmall)
                                if (atuais.inventario.problemas.isNotEmpty()) {
                                    TextButton(onClick = { mostrarProblemas = !mostrarProblemas }) { Text(if (mostrarProblemas) "Ocultar detalhes" else "Ver arquivos não adicionados") }
                                    if (mostrarProblemas) {
                                        atuais.inventario.problemas.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                                        if (atuais.inventario.ignorados + atuais.inventario.inacessiveis > atuais.inventario.problemas.size)
                                            Text("Mostrando os primeiros ${atuais.inventario.problemas.size} arquivos.", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            if (elegiveis.isNotEmpty() && semManifesto) item {
                                TituloSecao("Organização")
                                val opcoes = ModoImportacao.entries.filter { modo ->
                                    modo != ModoImportacao.Existente || colecoes.isNotEmpty()
                                }.filter { modo ->
                                    modo != ModoImportacao.Pastas || elegiveis.any { atuais.inventario.pastas[it.local].orEmpty().isNotEmpty() }
                                }
                                MenuSelecao(organizacaoImportacao.modo.rotulo, "Destino", opcoes, { it.rotulo }, { modo ->
                                    organizacaoImportacao = OrganizacaoImportacao(modo, destino = if (modo == ModoImportacao.Existente) colecoes.firstOrNull()?.id.orEmpty() else "")
                                })
                                when (organizacaoImportacao.modo) {
                                    ModoImportacao.Existente -> MenuSelecao(
                                        colecoes.firstOrNull { it.id == organizacaoImportacao.destino }?.nome ?: "Escolher coleção",
                                        "Coleção", colecoes, { it.nome }, { organizacaoImportacao = organizacaoImportacao.copy(destino = it.id) })
                                    ModoImportacao.Nova -> OutlinedTextField(
                                        value = organizacaoImportacao.nome,
                                        onValueChange = { if (it.length <= 120) organizacaoImportacao = organizacaoImportacao.copy(nome = it) },
                                        label = { Text("Nome da coleção") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = FormaCampo)
                                    ModoImportacao.Pastas -> Text("Cria coleções para as subpastas; os arquivos da pasta principal ficam avulsos.", style = MaterialTheme.typography.bodySmall)
                                    else -> Unit
                                }
                            }
                            for ((permitido, candidatos) in listOf(true to elegiveis, false to indisponiveis)) {
                                if (candidatos.isEmpty()) continue
                                item {
                                    TituloSecao(if (permitido) "Mídias disponíveis" else "Registros indisponíveis")
                                    if (permitido && elegiveis.size > 1) {
                                        val estadoSelecao = when (escolhidos.size) {
                                            0 -> ToggleableState.Off
                                            elegiveis.size -> ToggleableState.On
                                            else -> ToggleableState.Indeterminate
                                        }
                                        Row(
                                            Modifier.fillMaxWidth().heightIn(min = AlvoMinimo)
                                                .triStateToggleable(estadoSelecao, enabled = !ocupado, role = Role.Checkbox) {
                                                    escolhidos = if (escolhidos.size == elegiveis.size) emptySet() else elegiveis.mapTo(hashSetOf()) { it.midia.id }
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            TriStateCheckbox(estadoSelecao, onClick = null, enabled = !ocupado)
                                            Text(if (estadoSelecao == ToggleableState.On) "Desmarcar todos" else "Selecionar todos", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                                items(candidatos, key = { it.midia.id }) { c ->
                                    val marcado = c.midia.id in escolhidos
                                    val cores = MaterialTheme.colorScheme
                                    val selecao = if (permitido) {
                                        Modifier.toggleable(marcado, enabled = !ocupado, role = Role.Checkbox) { selecionarMidia ->
                                            escolhidos = if (selecionarMidia) escolhidos + c.midia.id else escolhidos - c.midia.id
                                        }
                                    } else Modifier
                                    Surface(shape = FormaCartao, color = cores.surface) {
                                        Row(
                                            Modifier.fillMaxWidth().then(selecao).padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            if (permitido) Checkbox(marcado, onCheckedChange = null, enabled = !ocupado)
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    val origem = c.midia.origemConhecida
                                                    if (origem != null) IconeOrigem(origem, tamanho = 16.dp)
                                                    else Icon(if (c.midia.audio) Simbolo.Nota else Simbolo.Filme, null, Modifier.size(16.dp))
                                                    Text(c.midia.titulo, style = MaterialTheme.typography.titleSmall)
                                                }
                                                val motivo = when (c.situacao) {
                                                    SituacaoRecuperacao.Recuperavel -> "Pronto para importar"
                                                    SituacaoRecuperacao.JaRegistrada -> "Já registrado"
                                                    SituacaoRecuperacao.Ausente -> "Sem correspondência"
                                                    SituacaoRecuperacao.Ambigua -> "Mais de uma correspondência possível"
                                                    SituacaoRecuperacao.Conflito -> "Conflito de registro ou documento"
                                                }
                                                Text("${c.midia.formatoQualidade} · $motivo", style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                                                c.local?.let { local ->
                                                    Text((atuais.inventario.pastas[local].orEmpty() + local.nome).joinToString(" › "), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (permitido && !fixarAcao) item { adicionar() }
                            }
                        }
                    }
                    if (fixarAcao) Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = Margem, vertical = 10.dp)) {
                            adicionar()
                        }
                    }
                }
            }
        }
        if (confirmar && atuais != null) AlertDialog(onDismissRequest = { confirmar = false }, title = { Text("Adicionar ${escolhidos.size} ${if (escolhidos.size == 1) "mídia" else "mídias"}?") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Destino", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(destino, style = MaterialTheme.typography.titleSmall)
                Text("Os arquivos serão conferidos novamente. As mídias selecionadas serão vinculadas à biblioteca e os arquivos permanecerão na pasta original.")
            }
        }, confirmButton = {
            Button(shape = FormaBotao, enabled = podeAdicionar, onClick = {
                confirmar = false
                val ids = escolhidos.toSet()
                executar(OperacaoRecuperacao.Aplicando) { val n = biblioteca.aplicarRecuperacao(atuais, ids, organizacaoImportacao); limparResultado(); estado.totalRecuperado.value = n }
            }) { Text("Confirmar importação") }
        }, dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } })
    }
}
