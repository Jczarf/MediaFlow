package com.mediaflow.android.biblioteca

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.RectangleShape
import com.mediaflow.android.ui.FimDeBloco
import com.mediaflow.android.ui.InicioDeBloco
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.LinhaDeAcao
import com.mediaflow.android.ui.progressoSuave
import com.mediaflow.android.ui.TituloDaFolha
import com.mediaflow.android.ui.Folha
import com.mediaflow.android.ui.BotaoSecundario
import com.mediaflow.android.ui.sangrar
import com.mediaflow.android.ui.rememberTopo
import com.mediaflow.android.ui.parteDoTopo
import com.mediaflow.android.ui.faixaDoRelogio
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.LocalSangria
import com.mediaflow.android.ui.IconesDoRelogio
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.mediaflow.android.armazenamento.pastaSugerida
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.sistema.Sessoes
import androidx.compose.ui.semantics.liveRegion
import com.mediaflow.android.ui.Bloco
import com.mediaflow.android.ui.CabecalhoDeTela
import com.mediaflow.android.ui.Celula
import com.mediaflow.android.ui.LinhaDeBloco
import com.mediaflow.android.ui.PainelDeAbertura
import com.mediaflow.android.ui.Secao
import com.mediaflow.android.ui.abaEscolhida
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.BotaoPrincipal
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
    // A resposta aparece junto do que a pessoa tocou: a biblioteca completa tem o bloco dela.
    var ultima by rememberSaveable { mutableStateOf<OperacaoRecuperacao?>(null) }
    val respostaDaBiblioteca = busca == null && operacao == null && (ultima == OperacaoRecuperacao.Exportando || ultima == OperacaoRecuperacao.Lendo)

    fun limparResultado() { busca = null; escolhidos = emptySet(); confirmar = false; organizacaoImportacao = OrganizacaoImportacao(); mostrarProblemas = false }
    fun executar(tipo: OperacaoRecuperacao, bloco: suspend () -> Unit) {
        if (operacao != null) return
        mensagem = null; erro = false; operacao = tipo; ultima = tipo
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
                mensagem = "Biblioteca exportada: ${if (exportacao.total == 1) "1 mídia" else "${exportacao.total} mídias"} e os registros.\nPasta: ${exportacao.nome}"
            }
        }
    }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        sessoes.fluxoProprioConcluido(); seletorAberto = false
        if (uri != null) executar(OperacaoRecuperacao.Lendo) {
            val lido = biblioteca.abrirManifesto(uri)
            semManifesto = false; manifesto = lido; limparResultado()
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
    val novas = remember(elegiveis) { elegiveis.filterNot { it.relincagem } }
    val novasEscolhidas = novas.count { it.midia.id in escolhidos }
    val relincagens = escolhidos.size - novasEscolhidas
    val resumo = listOfNotNull(
        novasEscolhidas.takeIf { it > 0 }?.let { if (it == 1) "1 mídia nova" else "$it mídias novas" },
        relincagens.takeIf { it > 0 }?.let { if (it == 1) "1 vínculo a restaurar" else "$it vínculos a restaurar" },
    ).joinToString(" · ")
    val resumoBusca = remember(atuais) { atuais?.resumoBusca() }
    // Todas no mesmo lugar: ele aparece uma vez, no título, e não em cada linha.
    val pastaComum = remember(atuais) {
        atuais?.candidatos.orEmpty().mapNotNull { c -> c.local?.let { atuais?.inventario?.pastas?.get(it).orEmpty() } }.distinct().singleOrNull()
    }
    val indisponiveis = remember(atuais) { atuais?.foraDaSelecao().orEmpty() }
    val destino = when (organizacaoImportacao.modo) {
        ModoImportacao.Avulsas -> "Mídias avulsas"
        ModoImportacao.Pastas -> "Coleções por subpasta; mídias da pasta principal ficam avulsas"
        ModoImportacao.Existente -> colecoes.firstOrNull { it.id == organizacaoImportacao.destino }?.nome?.let { "Coleção: $it" } ?: "Escolher coleção"
        ModoImportacao.Nova -> "Nova coleção: ${organizacaoImportacao.nome.trim()}"
    }
    val podeAdicionar = !ocupado && escolhidos.isNotEmpty() &&
        (novasEscolhidas == 0 || !semManifesto || when (organizacaoImportacao.modo) {
            ModoImportacao.Nova -> runCatching { nomeColecao(organizacaoImportacao.nome) }.isSuccess
            ModoImportacao.Existente -> colecoes.any { it.id == organizacaoImportacao.destino }
            else -> true
        })
    val adicionar: @Composable () -> Unit = {
        BotaoPrincipal(
            "Revisar seleção (${escolhidos.size})",
            Simbolo.Avancar, { confirmar = true }, habilitado = podeAdicionar,
        )
    }
    Dialog(onDismissRequest = { if (!ocupado) voltar() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false, dismissOnBackPress = !ocupado)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val lista = rememberLazyListState()
            val topo = rememberTopo(lista)
            IconesDoRelogio(topo, lista)
            BoxWithConstraints(Modifier.fillMaxSize().faixaDoRelogio(topo)) {
                val lados = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
                val lateral = maxOf((maxWidth - LarguraMaxima) / 2, lados.calculateLeftPadding(LayoutDirection.Ltr), lados.calculateRightPadding(LayoutDirection.Ltr))
                val fixarAcao = atuais != null && elegiveis.isNotEmpty() &&
                    maxHeight >= 360.dp
                Column(Modifier.fillMaxSize()) {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(), state = lista,
                        contentPadding = PaddingValues(start = lateral + Margem, end = lateral + Margem, bottom = 12.dp + if (fixarAcao) 0.dp else WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item("topo") {
                            CompositionLocalProvider(LocalSangria provides lateral + Margem) { Column(Modifier.fillMaxWidth().parteDoTopo(topo).sangrar { drawRect(VermelhoMarca) }) {
                                CabecalhoDeTela(
                                    if (atuais == null) "Importar e exportar" else "Importar mídias", Simbolo.Voltar,
                                    if (estado.daBiblioteca) "Voltar à biblioteca" else "Voltar às configurações", habilitado = !ocupado, aoVoltar = voltar,
                                )
                                PainelDeAbertura(comMarca = false) {
                                    Text(
                                        if (atuais == null) "Adicione arquivos do aparelho ou transfira sua biblioteca." else resumoBusca ?: "Confira o que entra na biblioteca.",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } }
                        }
                        if (atuais == null && operacao != OperacaoRecuperacao.Buscando && operacao != OperacaoRecuperacao.Exportando) parte {
                            // Com os registros lidos, só resta um passo: mostrar onde estão as mídias deles.
                            val lidos = manifesto?.midias?.size
                            Secao(if (lidos == null) "Mídias do aparelho" else "Importar biblioteca", Modifier.offset(x = -Margem))
                            Bloco {
                                if (lidos != null) LinhaDeBloco(
                                    if (lidos == 1) "1 registro lido" else "$lidos registros lidos", "Agora falta a pasta onde estão as mídias deles", Simbolo.Confirmado,
                                )
                                LinhaDeBloco(
                                    if (lidos == null) "Escolher pasta" else "Escolher a pasta das mídias",
                                    if (lidos == null) "Encontra arquivos movidos ou de outros apps, mesmo em Download/MediaFlow" else "A que foi criada na exportação, ou aonde os arquivos foram levados",
                                    Simbolo.Pasta,
                                    habilitada = !ocupado && (semManifesto || pastas.size < 16),
                                ) {
                                    abrirSeletor {
                                        selecionar.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                                            if (android.os.Build.VERSION.SDK_INT >= 26 && pastas.isEmpty()) {
                                                putExtra(DocumentsContract.EXTRA_INITIAL_URI, pastaSugerida())
                                            }
                                        })
                                    }
                                }
                                LinhaDeBloco("Buscar na pasta do MediaFlow", "Procura só o que o próprio app salvou", Simbolo.Buscar, habilitada = !ocupado) { procurar(noProjeto = true) }
                                if (pastas.isNotEmpty()) LinhaDeBloco(
                                    if (pastas.size == 1) "Procurar na pasta autorizada" else "Procurar nas pastas autorizadas", null, Simbolo.Atualizar, habilitada = !ocupado,
                                ) { procurar(noProjeto = false) }
                                pastas.forEach { uri ->
                                    val nome = remember(uri) { descreverArvore(contexto, uri).second }
                                    Celula {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(nome, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                            TextButton(onClick = {
                                                biblioteca.retirarPastaRecuperacao(sessao, uri)
                                                pastas = pastas - uri
                                                limparResultado()
                                            }, enabled = !ocupado) { Text("Retirar") }
                                        }
                                    }
                                }
                                if (lidos != null) LinhaDeAcao("Deixar os registros de lado", Simbolo.Fechar, !ocupado) {
                                    semManifesto = true
                                    manifesto = null
                                    limparResultado()
                                    mensagem = null
                                }
                            }
                        }
                        if (operacao != null) parte {
                            val rotulo = when (operacao) {
                                OperacaoRecuperacao.Exportando -> "Exportando biblioteca…"
                                OperacaoRecuperacao.Lendo -> "Lendo registros…"
                                OperacaoRecuperacao.Buscando -> "Procurando mídias…"
                                else -> "Conferindo arquivos e adicionando à biblioteca…"
                            }
                            Bloco { Celula {
                                Text(rotulo, Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
                                val trilha = MaterialTheme.colorScheme.surfaceContainerHighest
                                val total = if (operacao == OperacaoRecuperacao.Exportando) bibliotecaAtual.count { it.estado == Estado.Disponivel } else 0
                                if (total > 0) {
                                    val feito = progressoSuave(examinados.toFloat() / total, intervaloMs = 200)
                                    LinearProgressIndicator({ feito.value }, Modifier.fillMaxWidth().padding(vertical = 12.dp), trackColor = trilha)
                                } else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp), trackColor = trilha)
                                if (operacao == OperacaoRecuperacao.Exportando) {
                                    Text("$examinados de $total copiadas e conferidas", style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { job?.cancel(); mensagem = "Exportação cancelada. Pode ter ficado uma pasta incompleta; os originais foram preservados." }, Modifier.offset(x = (-12).dp)) { Text("Cancelar exportação") }
                                }
                                if (operacao == OperacaoRecuperacao.Buscando) {
                                    Text("$examinados arquivos examinados · ${tamanho(bytes)} lidos", style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { job?.cancel(); limparResultado(); mensagem = "Busca cancelada. Nenhum registro alterado." }, Modifier.offset(x = (-12).dp)) { Text("Cancelar busca") }
                                }
                            } }
                        }
                        if (!respostaDaBiblioteca) mensagem?.let { texto -> parte { AvisoAcao(texto, grave = erro) } }
                        if (atuais == null && operacao == null && manifesto == null) parte {
                            Secao("Biblioteca completa", Modifier.offset(x = -Margem))
                            Bloco {
                                LinhaDeBloco(
                                    "Importar biblioteca", "Recupera títulos, coleções, favoritas e letras a partir dos registros exportados e da pasta das mídias", Simbolo.Baixar, habilitada = !ocupado,
                                ) { abrirSeletor { abrir.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } }
                                LinhaDeBloco(
                                    "Exportar biblioteca", "Copia e confere mídias e registros em uma nova pasta; os originais ficam intactos", Simbolo.Exportar, habilitada = !ocupado,
                                ) {
                                    abrirSeletor {
                                        exportar.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                                            if (android.os.Build.VERSION.SDK_INT >= 26) putExtra(DocumentsContract.EXTRA_INITIAL_URI, pastaSugerida())
                                        })
                                    }
                                }
                            }
                        }
                        if (respostaDaBiblioteca) mensagem?.let { texto -> parte { AvisoAcao(texto, grave = erro) } }
                        if (atuais != null) {
                            parte {
                                if (projeto) {
                                    Text("Pasta do projeto · Download/MediaFlow. Se faltarem arquivos, altere a busca e escolha a pasta.", style = MaterialTheme.typography.bodyMedium)
                                }
                                TextButton(onClick = { limparResultado() }, enabled = !ocupado, modifier = Modifier.offset(x = (-12).dp)) { Text("Alterar busca") }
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
                            if (novasEscolhidas > 0 && semManifesto) parte {
                                TituloSecao("Organização das novas mídias")
                                val opcoes = ModoImportacao.entries.filter { modo ->
                                    modo != ModoImportacao.Existente || colecoes.isNotEmpty()
                                }.filter { modo ->
                                    modo != ModoImportacao.Pastas || novas.any { atuais.inventario.pastas[it.local].orEmpty().isNotEmpty() }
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
                                parte {
                                    TituloSecao(if (permitido) "Mídias disponíveis" else if (candidatos.first().situacao == SituacaoRecuperacao.JaRegistrada) "Já na biblioteca" else "Fora da seleção")
                                    if (permitido && !pastaComum.isNullOrEmpty()) Text(
                                        "Em ${pastaComum.joinToString(" › ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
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
                                itemsIndexed(candidatos, key = { _, it -> it.midia.id }) { posicao, c ->
                                    val midia = c.anterior ?: c.midia
                                    val marcado = midia.id in escolhidos
                                    val cores = MaterialTheme.colorScheme
                                    val selecao = if (permitido) {
                                        Modifier.toggleable(marcado, enabled = !ocupado, role = Role.Checkbox) { selecionarMidia ->
                                            escolhidos = if (selecionarMidia) escolhidos + c.midia.id else escolhidos - c.midia.id
                                        }
                                    } else Modifier
                                    val forma = when {
                                        candidatos.size == 1 -> FormaBloco
                                        posicao == 0 -> InicioDeBloco
                                        posicao == candidatos.lastIndex -> FimDeBloco
                                        else -> RectangleShape
                                    }
                                    Surface(shape = forma, color = if (marcado && permitido) cores.abaEscolhida else cores.surfaceVariant) {
                                        Row(
                                            Modifier.fillMaxWidth().then(selecao).padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            if (permitido) Checkbox(marcado, onCheckedChange = null, enabled = !ocupado)
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    val origem = midia.origemConhecida
                                                    if (origem != null) IconeOrigem(origem, tamanho = 16.dp)
                                                    else Icon(if (midia.audio) Simbolo.Nota else Simbolo.Filme, null, Modifier.size(16.dp))
                                                    Text(midia.titulo, style = MaterialTheme.typography.titleSmall)
                                                }
                                                val motivo = c.motivo ?: when (c.situacao) {
                                                    // Só vale dizer quando há dos dois tipos: repetido em toda linha, vira ruído.
                                                    SituacaoRecuperacao.Recuperavel -> if (c.relincagem) "Restaurar vínculo existente" else "Adicionar nova mídia".takeIf { novas.size < elegiveis.size }
                                                    SituacaoRecuperacao.JaRegistrada -> "Já registrado"
                                                    SituacaoRecuperacao.Ausente -> "Sem correspondência"
                                                    SituacaoRecuperacao.Ambigua -> "Mais de uma correspondência possível"
                                                    SituacaoRecuperacao.Conflito -> "Conflito de registro ou documento"
                                                }
                                                Text(listOfNotNull(midia.formatoQualidade.ifBlank { null }, motivo).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                                                c.local?.let { local ->
                                                    val caminho = if (pastaComum == null) atuais.inventario.pastas[local].orEmpty() else emptyList()
                                                    val lugar = (caminho + listOfNotNull(local.nome.takeUnless { mesmoNome(it, midia.titulo) })).joinToString(" › ")
                                                    if (lugar.isNotEmpty()) Text(lugar, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (permitido && !fixarAcao) parte { adicionar() }
                            }
                        }
                    }
                    if (fixarAcao) Surface(color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(horizontal = lateral).padding(horizontal = Margem, vertical = 10.dp)) {
                            adicionar()
                        }
                    }
                }
            }
        }
        if (confirmar && atuais != null) Folha({ confirmar = false }) { sair ->
            val cores = MaterialTheme.colorScheme
            TituloDaFolha("Confirmar seleção?", "Os arquivos são conferidos de novo e continuam na pasta em que estão.")
            Bloco { Celula {
                Text(resumo, style = MaterialTheme.typography.titleSmall)
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val estilo = MaterialTheme.typography.bodySmall
                    if (novasEscolhidas > 0) Text(if (semManifesto) "Destino das novas mídias: $destino" else "Títulos, origens e coleções vêm dos registros.", style = estilo, color = cores.onSurfaceVariant)
                    if (relincagens > 0) Text("Os vínculos restaurados mantêm os dados e as coleções atuais. Arquivos antes gerenciados passam a ter vínculo externo.", style = estilo, color = cores.onSurfaceVariant)
                    Text("Remover o vínculo da biblioteca, depois, não apaga o arquivo.", style = estilo, color = cores.onSurfaceVariant)
                }
            } }
            Spacer(Modifier.height(18.dp))
            BotaoPrincipal("Confirmar", Simbolo.Visto, {
                sair {
                    val ids = escolhidos.toSet()
                    executar(OperacaoRecuperacao.Aplicando) { val n = biblioteca.aplicarRecuperacao(atuais, ids, organizacaoImportacao); limparResultado(); estado.totalRecuperado.value = n }
                }
            }, habilitado = podeAdicionar)
            BotaoSecundario("Voltar") { sair {} }
        }
    }
}

private fun LazyListScope.parte(conteudo: @Composable () -> Unit) = item { Column(Modifier.padding(top = 8.dp)) { conteudo() } }

/** O arquivo tem o nome da mídia, a menos dos sinais que o Android não aceita em nomes. */
internal fun mesmoNome(arquivo: String, titulo: String): Boolean {
    fun letras(texto: String) = texto.filter(Char::isLetterOrDigit).lowercase()
    return letras(arquivo.substringBeforeLast('.')) == letras(titulo)
}
