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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.CabecalhoTela
import com.mediaflow.android.ui.FormaCartao
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.tamanho

@Composable
internal fun RecuperacaoTela(biblioteca: Biblioteca, sessoes: Sessoes, estado: RecuperacaoSessao, voltar: () -> Unit, aoRecuperar: (Int) -> Unit) {
    val escopo = estado.escopo
    val automatico by biblioteca.backupAutomatico.collectAsState()
    val estadoAutomatico by biblioteca.estadoBackupAutomatico.collectAsState()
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
    var seletorAberto by estado.seletorAberto
    val totalRecuperado by estado.totalRecuperado
    LaunchedEffect(totalRecuperado) {
        totalRecuperado?.let { total -> aoRecuperar(total) }
    }
    val ocupado = operacao != null || seletorAberto

    fun limparResultado() { busca = null; escolhidos = emptySet(); confirmar = false }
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
    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        if (uri != null) executar(OperacaoRecuperacao.Exportando) {
            val total = biblioteca.exportarManifesto(uri)
            mensagem = "Backup conferido: $total registro(s). Guarde o documento fora dos dados do aplicativo."
        }
    }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        if (uri != null) executar(OperacaoRecuperacao.Lendo) {
            val lido = biblioteca.abrirManifesto(uri)
            semManifesto = false; manifesto = lido; fonte = "Backup selecionado"; limparResultado()
        }
    }
    val selecionar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        val uri = resultado.data?.data
        if (resultado.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            try {
                biblioteca.autorizarPastaRecuperacao(sessao, uri)
                pastas = (pastas + uri).distinct(); limparResultado(); mensagem = null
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
    Dialog(onDismissRequest = { if (!ocupado) voltar() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, dismissOnBackPress = !ocupado)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Margem, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    TextButton(onClick = voltar, enabled = !ocupado) { Icon(Simbolo.Voltar, null); Spacer(Modifier.width(8.dp)); Text("Voltar às configurações") }
                    CabecalhoTela("Backup e recuperação", "Recupere os vínculos da biblioteca. Os arquivos permanecem onde estão.")
                }
                item {
                    TituloSecao("Backup dos registros")
                    Text("O backup contém títulos, origens conhecidas, hashes e agrupamentos. Não contém os arquivos de mídia nem substitui uma cópia deles.")
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        Row(Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).toggleable(automatico, enabled = !ocupado, role = Role.Switch) {
                            biblioteca.definirBackupAutomatico(it)
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Backup automático", style = MaterialTheme.typography.titleSmall)
                                Text("Ao ativar e ao abrir o app, salva uma cópia se os registros mudaram e passaram 24 horas desde a última cópia automática. As cópias antigas não são apagadas.", style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = automatico, onCheckedChange = null, enabled = !ocupado)
                        }
                        if (automatico) estadoAutomatico?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

                        OutlinedButton(onClick = { executar(OperacaoRecuperacao.Exportando) {
                            val nome = biblioteca.salvarBackupNaPastaDoProjeto()
                            mensagem = "Backup conferido em Download/MediaFlow/Backups: $nome"
                        } }, enabled = !ocupado, modifier = Modifier.fillMaxWidth()) { Text("Salvar cópia em Backups") }
                        Text("Cada cópia fica no armazenamento compartilhado, fora dos dados privados do aplicativo. Ela pode conter títulos e links públicos das mídias.", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { abrirSeletor { exportar.launch("MediaFlow-biblioteca.json") } }, enabled = !ocupado, modifier = Modifier.fillMaxWidth()) { Text("Salvar backup em outro local") }
                    OutlinedButton(onClick = { abrirSeletor { abrir.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } }, enabled = !ocupado, modifier = Modifier.fillMaxWidth()) { Text("Abrir backup existente") }
                    TextButton(onClick = { executar(OperacaoRecuperacao.Lendo) { semManifesto = false; manifesto = biblioteca.manifestoAtual(); fonte = "Registros atuais"; limparResultado() } }, enabled = !ocupado) { Text("Usar registros da biblioteca atual") }
                    manifesto?.let { Text("$fonte · ${it.midias.size} registros", style = MaterialTheme.typography.bodyMedium) }
                    TextButton(onClick = { semManifesto = true; manifesto = null; limparResultado() }, enabled = !ocupado) { Text("Procurar sem backup") }
                    if (semManifesto) Text("Busca sem backup: cria novos registros com nome do arquivo e dados verificáveis. Links e agrupamentos perdidos não serão reconstruídos. Selecione os arquivos que deseja vincular.", style = MaterialTheme.typography.bodyMedium)

                }
                item {
                    TituloSecao("Onde procurar")
                    Row(Modifier.fillMaxWidth().heightIn(min = AlvoMinimo).toggleable(projeto, enabled = !ocupado, role = Role.Checkbox) { projeto = it; limparResultado() }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(projeto, null, enabled = !ocupado); Text("Pasta Download/MediaFlow", Modifier.weight(1f))
                    }
                    Text("Escolha outras pastas se os arquivos foram movidos. A busca usa somente leitura.", style = MaterialTheme.typography.bodySmall)
                }
                items(pastas, key = { it.toString() }) { uri ->
                    val nome = remember(uri) { runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrDefault("Pasta autorizada") }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(nome, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { biblioteca.retirarPastaRecuperacao(sessao, uri); pastas = pastas - uri; limparResultado() }, enabled = !ocupado) { Text("Retirar") }
                    }
                }
                item {
                    OutlinedButton(onClick = { abrirSeletor { selecionar.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)) } }, enabled = !ocupado && pastas.size < 16, modifier = Modifier.fillMaxWidth()) { Text("Escolher pasta para busca") }
                    BotaoPrincipal("Procurar mídias", Simbolo.Pasta, {
                        val m = manifesto
                        if (m == null && !semManifesto) return@BotaoPrincipal
                        limparResultado(); examinados = 0; bytes = 0
                        executar(OperacaoRecuperacao.Buscando) {
                            val r = if (semManifesto) biblioteca.buscarSemManifesto(pastas, projeto) { n, b -> examinados = n; bytes = b }
                            else biblioteca.buscarRecuperacao(requireNotNull(m), pastas, projeto) { n, b -> examinados = n; bytes = b }
                            busca = r; escolhidos = if (semManifesto) emptySet() else r.candidatos.filter { it.situacao == SituacaoRecuperacao.Recuperavel }.mapTo(hashSetOf()) { it.midia.id }
                        }
                    }, habilitado = !ocupado && (semManifesto || manifesto?.midias?.isNotEmpty() == true) && (projeto || pastas.isNotEmpty()))
                    if (manifesto == null && !semManifesto) Text("Abra um backup, use os registros atuais ou escolha procurar sem backup.", style = MaterialTheme.typography.bodySmall)
                }
                if (operacao != null) item {
                    val rotulo = when (operacao) {
                        OperacaoRecuperacao.Exportando -> "Salvando backup…"
                        OperacaoRecuperacao.Lendo -> "Lendo backup…"
                        OperacaoRecuperacao.Buscando -> "Procurando mídias…"
                        else -> "Conferindo novamente e recuperando…"
                    }
                    Text(rotulo, style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (operacao == OperacaoRecuperacao.Buscando) {
                        Text("$examinados arquivos examinados · ${tamanho(bytes)} lidos")
                        TextButton(onClick = { job?.cancel(); limparResultado(); mensagem = "Busca cancelada. Nenhum registro alterado." }) { Text("Cancelar busca") }
                    }
                }
                mensagem?.let { texto -> item { AvisoAcao(texto, grave = erro) } }
                if (atuais != null) {
                    item {
                        TituloSecao("Resultado da busca")
                        Text("${elegiveis.size} recuperáveis · ${contagens[SituacaoRecuperacao.JaRegistrada] ?: 0} já registrados")
                        Text("${contagens[SituacaoRecuperacao.Ausente] ?: 0} sem correspondência · ${contagens[SituacaoRecuperacao.Ambigua] ?: 0} com correspondência ambígua · ${contagens[SituacaoRecuperacao.Conflito] ?: 0} conflitos")
                        if (atuais.inventario.inacessiveis > 0) Text("${atuais.inventario.inacessiveis} leituras ou validações falharam. Não é possível concluir que os arquivos estejam ausentes.")
                        if (elegiveis.isNotEmpty()) {
                            TextButton(onClick = { escolhidos = if (escolhidos.size == elegiveis.size) emptySet() else elegiveis.mapTo(hashSetOf()) { it.midia.id } }, enabled = !ocupado) { Text(if (escolhidos.size == elegiveis.size) "Desmarcar todos" else "Selecionar todos") }
                            BotaoPrincipal("Recuperar ${escolhidos.size} ${if (escolhidos.size == 1) "mídia" else "mídias"}", Simbolo.Avancar, { confirmar = true }, habilitado = !ocupado && escolhidos.isNotEmpty())
                        }
                        Text("Cópias ambíguas e conflitos não serão vinculados automaticamente. Para investigar cópias, restrinja a busca à pasta desejada.", style = MaterialTheme.typography.bodySmall)
                    }
                    items(atuais.candidatos, key = { it.midia.id }) { c ->
                        val permitido = c.situacao == SituacaoRecuperacao.Recuperavel
                        val marcado = c.midia.id in escolhidos
                        Surface(shape = FormaCartao, color = MaterialTheme.colorScheme.surface) {
                            Row(Modifier.fillMaxWidth().then(if (permitido) Modifier.toggleable(marcado, enabled = !ocupado, role = Role.Checkbox) { escolhidos = if (it) escolhidos + c.midia.id else escolhidos - c.midia.id } else Modifier).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (permitido) Checkbox(marcado, null, enabled = !ocupado)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(c.midia.titulo, style = MaterialTheme.typography.titleSmall)
                                    Text(listOf(c.midia.formatoQualidade, when (c.situacao) {
                                        SituacaoRecuperacao.Recuperavel -> "Correspondência confirmada"
                                        SituacaoRecuperacao.JaRegistrada -> "Já registrado"
                                        SituacaoRecuperacao.Ausente -> "Sem correspondência"
                                        SituacaoRecuperacao.Ambigua -> "Mais de uma correspondência possível"
                                        SituacaoRecuperacao.Conflito -> "Conflito de registro ou documento"
                                    }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                    c.local?.let { Text(it.nome, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (confirmar && atuais != null) AlertDialog(onDismissRequest = { confirmar = false }, title = { Text("Recuperar ${escolhidos.size} ${if (escolhidos.size == 1) "mídia" else "mídias"}?") }, text = { Text("Os arquivos serão conferidos novamente. Somente os vínculos selecionados serão adicionados ou restaurados. Os originais não serão movidos nem apagados.") }, confirmButton = {
            TextButton(onClick = {
                confirmar = false
                val ids = escolhidos.toSet()
                executar(OperacaoRecuperacao.Aplicando) { val n = biblioteca.aplicarRecuperacao(atuais, ids); limparResultado(); estado.totalRecuperado.value = n }
            }) { Text("Confirmar recuperação") }
        }, dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Voltar") } })
    }
}
