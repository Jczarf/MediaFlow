package com.mediaflow.android.transferencias

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.escolherOpcaoInicial
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.CabecalhoTela
import com.mediaflow.android.ui.Esqueleto
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaCartao
import com.mediaflow.android.ui.FormaPainel
import com.mediaflow.android.ui.GrupoLista
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.SeletorOrigens
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TrocaVertical
import com.mediaflow.android.ui.dataPublicacao
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.surgir
import com.mediaflow.android.ui.tamanho
import com.mediaflow.android.ui.visualizacoes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConsultaTela(
    origem: Origem,
    aoMudarOrigem: (Origem) -> Unit,
    divergente: Origem?,
    escolha: Resultado.Escolha?,
    aoEscolher: (String) -> Unit,
    endereco: TextFieldValue,
    aoDigitar: (TextFieldValue) -> Unit,
    aoColar: () -> Unit,
    aoConsultar: () -> Unit,
    aoCancelarConsulta: () -> Unit,
    consultando: Boolean,
    erro: String?,
    consulta: Consulta?,
    opcao: Opcao?,
    aoSelecionar: (Opcao) -> Unit,
    /** Mídia inteira ou um trecho dela. */
    trecho: PedidoTrecho,
    aoMudarTrecho: (PedidoTrecho) -> Unit,
    /** Motivo pelo qual um download não começaria agora; a consulta funciona de qualquer forma. */
    bloqueio: Bloqueio? = null,
    aoAutorizar: () -> Unit = {},
) {
    val teclado = LocalSoftwareKeyboardController.current
    val foco = LocalFocusManager.current
    val cores = MaterialTheme.colorScheme
    var qualidades by remember(consulta) { mutableStateOf(false) }
    var ultimoVideo by androidx.compose.runtime.saveable.rememberSaveable(consulta) { mutableStateOf<String?>(null) }
    var ultimoAudio by androidx.compose.runtime.saveable.rememberSaveable(consulta) { mutableStateOf<String?>(null) }
    val grupoQualidade = remember { BringIntoViewRequester() }
    val campo = remember { FocusRequester() }
    LaunchedEffect(opcao?.id) {
        if (opcao?.id == "mp3") grupoQualidade.bringIntoView()
    }

    val iniciar = {
        foco.clearFocus()
        teclado?.hide()
        aoConsultar()
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Margem)
            .padding(top = 8.dp, bottom = 8.dp),
    ) {
        // Depois de uma consulta bem-sucedida, a orientação sai: o resultado ocupa o espaço.
        CabecalhoTela("Consultar", origem.instrucao.takeIf { consulta == null && escolha == null })
        Spacer(Modifier.height(12.dp))
        SeletorOrigens(origem, aoMudarOrigem)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = endereco,
            onValueChange = aoDigitar,
            modifier = Modifier.fillMaxWidth().heightIn(min = AlvoMinimo + 4.dp).focusRequester(campo),
            textStyle = MaterialTheme.typography.bodyMedium,
            placeholder = { Text(origem.exemplo, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(Simbolo.Link, null) },
            trailingIcon = {
                // Vazio: só colar. Preenchido: limpar e colar outro endereço.
                Row {
                    if (endereco.text.isNotEmpty()) {
                        IconButton(onClick = {
                            aoDigitar(TextFieldValue(""))
                            campo.requestFocus()
                        }) { Icon(Icons.Outlined.Close, "Limpar link") }
                    }
                    IconButton(onClick = aoColar) { Icon(Simbolo.Colar, "Colar link") }
                }
            },
            shape = FormaCampo,
            colors = coresDoCampo(),
            singleLine = true,
            isError = erro != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (!consultando && endereco.text.isNotBlank()) iniciar() }),
        )
        Spacer(Modifier.height(8.dp))
        BotaoPrincipal(
            if (consultando) "Consultando…" else "Consultar", Icons.Outlined.Search, iniciar,
            habilitado = endereco.text.isNotBlank(), carregando = consultando,
        )

        if (consultando) {
            TextButton(onClick = aoCancelarConsulta, modifier = Modifier.fillMaxWidth()) { Text("Cancelar consulta") }
        }

        // Enquanto consulta, um esqueleto no formato do resultado mostra onde ele vai aparecer.
        if (consultando && consulta == null && escolha == null) {
            Spacer(Modifier.height(12.dp))
            GrupoLista(Modifier.surgir()) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Esqueleto(Modifier.width(128.dp).aspectRatio(16f / 9))
                    Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Esqueleto(Modifier.fillMaxWidth().height(14.dp))
                        Esqueleto(Modifier.fillMaxWidth(.7f).height(14.dp))
                        Esqueleto(Modifier.fillMaxWidth(.45f).height(12.dp))
                    }
                }
            }
        }

        if (divergente != null && erro != null) {
            Spacer(Modifier.height(12.dp))
            Surface(Modifier.surgir(), color = cores.secondaryContainer, shape = FormaCampo) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(erro, style = MaterialTheme.typography.bodyMedium, color = cores.onSecondaryContainer)
                    FilledTonalButton(onClick = { aoMudarOrigem(divergente); iniciar() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        IconeOrigem(divergente, tamanho = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Consultar no ${divergente.nome}")
                    }
                }
            }
        } else if (erro != null) {
            Spacer(Modifier.height(12.dp))
            Surface(Modifier.surgir(), color = cores.errorContainer, shape = FormaCampo) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Simbolo.Info, null, tint = cores.onErrorContainer)
                    Text(erro, style = MaterialTheme.typography.bodyMedium, color = cores.onErrorContainer)
                }
            }
        }

        if (escolha != null) {
            Spacer(Modifier.height(14.dp))
            Surface(Modifier.surgir(), color = cores.surface, shape = FormaCartao, border = BorderStroke(1.dp, cores.outlineVariant)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Este link tem um vídeo e uma playlist", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Escolha o que consultar. Nada é baixado até você confirmar.",
                        style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                    )
                    Button(onClick = { aoEscolher("video") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Consultar somente este vídeo")
                    }
                    OutlinedButton(onClick = { aoEscolher("playlist") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Consultar a playlist completa")
                    }
                }
            }
        } else if (consulta != null && opcao != null) {
            // A prévia identifica a publicação consultada: mostra a miniatura mesmo quando o pedido é só o áudio.
            Spacer(Modifier.height(12.dp))
            GrupoLista(Modifier.surgir()) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Shorts, Reels e TikTok na proporção real, sem ocupar a tela toda.
                    val forma = if (consulta.vertical) Modifier.width(76.dp).aspectRatio(9f / 16) else Modifier.width(128.dp).aspectRatio(16f / 9)
                    Miniatura(consulta.miniatura.ifBlank { null }, consulta.duracao, audio = false, forma)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            consulta.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                        if (consulta.autor.isNotBlank()) {
                            Text(consulta.autor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Origem.porId(consulta.idOrigem)?.let { IconeOrigem(it, tamanho = 14.dp) }
                            Text(
                                semQuebra(listOfNotNull(
                                    consulta.plataforma, consulta.visualizacoes.takeIf { it >= 0 }?.let(::visualizacoes),
                                    dataPublicacao(consulta.publicacao).ifBlank { null },
                                ).joinToString(" · ")),
                                style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // Formato e qualidade chegam logo depois da prévia, em cascata.
            Text("Formato", Modifier.surgir(atraso = 60), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            if (opcao.id == "original") {
                Text("Arquivo original · ${opcao.formato.uppercase()}", style = MaterialTheme.typography.bodyLarge)
                DetalhesOpcao(opcao)
            } else {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().selectableGroup().surgir(atraso = 60)) {
                    listOf("Vídeo (MP4)" to Simbolo.Filme, "Áudio (MP3)" to Simbolo.Nota).forEachIndexed { i, (rotulo, icone) ->
                        val audio = i == 1
                        val primeira = escolherOpcaoInicial(consulta.opcoes, audio, if (audio) ultimoAudio else ultimoVideo)
                        SegmentedButton(
                            selected = opcao.audio == audio,
                            onClick = {
                                if (opcao.audio != audio) {
                                    if (opcao.audio) ultimoAudio = opcao.id else ultimoVideo = opcao.id
                                    primeira?.let(aoSelecionar)
                                }
                            },
                            enabled = primeira != null,
                            shape = SegmentedButtonDefaults.itemShape(i, 2, FormaCampo),
                            modifier = Modifier.heightIn(min = AlvoMinimo),
                            icon = { Icon(icone, null, Modifier.size(18.dp)) },
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = cores.primaryContainer,
                                activeContentColor = cores.onPrimaryContainer,
                                activeBorderColor = cores.primary,
                                inactiveContainerColor = cores.surface,
                                inactiveContentColor = cores.onSurface,
                                inactiveBorderColor = cores.outlineVariant,
                            ),
                        ) { Text(rotulo, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier.bringIntoViewRequester(grupoQualidade).surgir(atraso = 120)
                        .animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada)),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (opcao.audio) "Qualidade do áudio" else "Qualidade do vídeo",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Surface(
                        onClick = { qualidades = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = AlvoMinimo + 4.dp),
                        shape = FormaCampo, color = cores.surface, border = BorderStroke(1.dp, cores.outlineVariant),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TrocaVertical(opcao, Modifier.weight(1f)) { atual ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(atual.rotulo, style = MaterialTheme.typography.bodyLarge)
                                    DetalhesOpcao(atual)
                                }
                            }
                            Icon(Simbolo.Expandir, "Escolher qualidade", tint = cores.onSurfaceVariant)
                        }
                    }
                    if (opcao.id == "mp3") {
                        Text(
                            "O bitrate de saída não aumenta a qualidade original.",
                            style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                        )
                    } else if (!opcao.codecsConfirmados) {
                        Text(
                            "A origem não informou o codec; o arquivo é conferido depois do download.",
                            style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SeletorTrecho(consulta, opcao, trecho, aoMudarTrecho, Modifier.surgir(atraso = 150))
            if (bloqueio != null) {
                Spacer(Modifier.height(12.dp))
                AvisoAcao(
                    if (bloqueio == Bloqueio.SemPermissao) "Para baixar, permita o acesso ao armazenamento." else bloqueio.mensagem,
                    Modifier.surgir(atraso = 180), acao = if (bloqueio == Bloqueio.SemPermissao) "Permitir" else "Resolver",
                    grave = bloqueio != Bloqueio.SemPermissao, aoAgir = aoAutorizar,
                )
            }
        }
    }

    if (qualidades && consulta != null && opcao != null) {
        ModalBottomSheet(
            onDismissRequest = { qualidades = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = FormaPainel,
            containerColor = cores.surface,
            contentWindowInsets = { WindowInsets.safeDrawing },
        ) {
            Text(
                if (opcao.audio) "Qualidade do áudio" else "Qualidade do vídeo",
                Modifier.padding(horizontal = Margem, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Column(
                Modifier.verticalScroll(rememberScrollState()).selectableGroup().padding(bottom = 16.dp),
            ) {
                consulta.opcoes.filter { it.audio == opcao.audio }.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = opcao.id == item.id, role = Role.RadioButton,
                            onClick = {
                                if (item.audio) ultimoAudio = item.id else ultimoVideo = item.id
                                aoSelecionar(item); qualidades = false
                            },
                        ).padding(horizontal = Margem, vertical = 4.dp).heightIn(min = 54.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = opcao.id == item.id, onClick = null)
                        Column {
                            Text(item.rotulo, style = MaterialTheme.typography.bodyLarge)
                            DetalhesOpcao(item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetalhesOpcao(opcao: Opcao) {
    val dados = buildList {
        if (opcao.larguraPixels > 0 && opcao.alturaPixels > 0) add("${opcao.larguraPixels} × ${opcao.alturaPixels}")
        if (opcao.rotulo != opcao.formato.uppercase() && opcao.id != "mp3") add(opcao.formato.uppercase())
        if (opcao.tamanho > 0) add("${if (opcao.id == "original") "" else "≈ "}${tamanho(opcao.tamanho)}")
    }
    if (dados.isNotEmpty()) {
        Text(
            dados.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
internal fun coresDoCampo(): TextFieldColors {
    val cores = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = cores.surface,
        unfocusedContainerColor = cores.surface,
        errorContainerColor = cores.surface,
        unfocusedBorderColor = cores.outlineVariant,
        focusedLeadingIconColor = cores.primary,
        unfocusedLeadingIconColor = cores.onSurfaceVariant,
    )
}
