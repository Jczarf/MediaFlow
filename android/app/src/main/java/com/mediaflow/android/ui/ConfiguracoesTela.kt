package com.mediaflow.android.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mediaflow.android.BuildConfig
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.avisoPastaDownloads
import com.mediaflow.android.armazenamento.ControleNotificacoes
import com.mediaflow.android.armazenamento.ControlePermissaoArmazenamento
import com.mediaflow.android.armazenamento.DiarioMigracao
import com.mediaflow.android.armazenamento.ResultadoAutorizacao
import com.mediaflow.android.armazenamento.lembrarControleArmazenamento
import com.mediaflow.android.armazenamento.resumoMigracao
import com.mediaflow.android.biblioteca.Aparencia
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.RecuperacaoEstado
import com.mediaflow.android.biblioteca.RecuperacaoTela
import com.mediaflow.android.biblioteca.TituloSecao
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.PreferenciaVideo
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.sistema.configuracoesDoApp

@Composable
internal fun ConfiguracoesTela(
    biblioteca: Biblioteca,
    sessoes: Sessoes,
    aparencia: Aparencia,
    notificacoes: ControleNotificacoes,
    permissaoArmazenamento: ControlePermissaoArmazenamento,
    abrirSobre: () -> Unit,
    abrirAtualizacao: () -> Unit,
    estadoRecuperacao: RecuperacaoEstado,
    aoRecuperar: (Int) -> Unit,
    /** Chamado antes de transferir a biblioteca: a reprodução de áudio é encerrada. */
    antesDeTransferir: () -> Unit = {},
    voltarDaImportacao: () -> Unit = {},
) {
    val cores = MaterialTheme.colorScheme
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val pasta by biblioteca.pasta.collectAsStateWithLifecycle()
    val migracao by biblioteca.migracao.collectAsStateWithLifecycle()
    val interrompida by biblioteca.migracaoInterrompida.collectAsStateWithLifecycle()
    val situacao by produceState<Motor.Situacao?>(null, biblioteca) {
        value = withContext(Dispatchers.IO) { biblioteca.motor.diagnosticar() }
    }
    var informacao by remember { mutableStateOf<String?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var retirar by remember { mutableStateOf(false) }
    val recuperacao by estadoRecuperacao.sessao
    // Destino conhecido antes da ação, para saber se a escolha mudou a pasta.
    var destinoConhecido by remember { mutableStateOf(biblioteca.destinoConfigurado()) }
    val armazenamento = lembrarControleArmazenamento(biblioteca, sessoes, antesDeTransferir) { resultado ->
        // Só confirma quando a pasta mudou; transferências mostram o próprio resumo quando há algo a dizer.
        val agora = biblioteca.destinoConfigurado()
        if (resultado == ResultadoAutorizacao.Liberado && agora != destinoConhecido) {
            aviso = "Pronto. Os próximos downloads vão para ${biblioteca.pasta.value.nome}."
        }
        destinoConhecido = agora
    }

    // Ao voltar das configurações do Android ou de outro app, os estados são lidos de novo.
    LifecycleResumeEffect(Unit) {
        biblioteca.revalidarAcessos()
        onPauseOrDispose { }
    }

    fun abrirConfiguracoesDoApp() {
        sessoes.abrindoFluxoProprio()
        contexto.startActivity(configuracoesDoApp(contexto))
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Margem, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TituloSecao("Armazenamento")
        // Arquivos fora da pasta atual (área interna antiga, pasta anterior): podem ser trazidos com um toque.
        val foraDaPasta by produceState(0, pasta, migracao) { value = biblioteca.arquivosForaDaPasta() }
        GrupoConfiguracao {
            LinhaConfiguracao("Pasta de downloads", pasta.nome, detalhe = pasta.local)
            if (pasta.espaco != null || !pasta.projeto) {
                Divisor()
                LinhaConfiguracao("Espaço disponível", pasta.espaco?.let(::tamanho) ?: "Esta pasta não informa o espaço livre")
            }
            pasta.bloqueio?.let { bloqueio ->
                Divisor()
                Text(
                    if (bloqueio == Bloqueio.SemPermissao) "Permita o acesso ao armazenamento para baixar nesta pasta." else bloqueio.avisoPastaDownloads ?: bloqueio.mensagem,
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = cores.error,
                )
            }
            Divisor()
            Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                val ocupado = migracao != null || armazenamento.ocupado
                if (!pasta.projeto && pasta.bloqueio in setOf(Bloqueio.AcessoRevogado, Bloqueio.Indisponivel)) {
                    TextButton(onClick = armazenamento.reautorizarPasta, enabled = !ocupado, modifier = Modifier.heightIn(min = AlvoMinimo)) {
                        Icon(Simbolo.Pasta, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Restabelecer acesso")
                    }
                }
                TextButton(onClick = armazenamento.escolherPasta, enabled = !ocupado, modifier = Modifier.heightIn(min = AlvoMinimo)) {
                    Icon(Simbolo.Pasta, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (pasta.projeto) "Escolher outra pasta" else "Trocar de pasta")
                }
                if (!pasta.projeto) {
                    TextButton(onClick = armazenamento.usarPastaDoProjeto, enabled = !ocupado, modifier = Modifier.heightIn(min = AlvoMinimo)) {
                        Icon(Simbolo.Pasta, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Usar a pasta do MediaFlow")
                    }
                }
                if (foraDaPasta > 0 && pasta.liberada) {
                    TextButton(onClick = armazenamento.trazerArquivos, enabled = !ocupado, modifier = Modifier.heightIn(min = AlvoMinimo)) {
                        Icon(Simbolo.Baixar, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (foraDaPasta == 1) "Trazer 1 arquivo para esta pasta" else "Trazer $foraDaPasta arquivos para esta pasta")
                    }
                }
            }
        }
        migracao?.let { progresso ->
            Surface(shape = FormaCartao, color = cores.secondaryContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Transferindo a biblioteca para a nova pasta", style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(
                        progress = { if (progresso.total > 0) progresso.feitos.toFloat() / progresso.total else 0f },
                        modifier = Modifier.fillMaxWidth(), drawStopIndicator = {},
                    )
                    Text(
                        "${progresso.feitos} de ${progresso.total} arquivos conferidos. Os downloads esperam a transferência terminar.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        interrompida?.takeIf { migracao == null }?.let { anterior ->
            Surface(shape = FormaCartao, color = cores.errorContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val feitos = anterior.itens.count { it.passo != DiarioMigracao.Passo.Copiando }
                    Text("Transferência interrompida", style = MaterialTheme.typography.titleSmall, color = cores.onErrorContainer)
                    Text(
                        "$feitos de ${anterior.total} arquivos chegaram à nova pasta e já valem lá. Os demais continuam na pasta anterior, " +
                            "que segue sendo a pasta de downloads.",
                        style = MaterialTheme.typography.bodySmall, color = cores.onErrorContainer,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            antesDeTransferir()
                            escopo.launch {
                                try {
                                    biblioteca.retomarMigracao()?.let { aviso = resumoMigracao(it) }
                                } catch (erro: CancellationException) {
                                    throw erro
                                } catch (erro: Exception) {
                                    aviso = (erro as? ErroMidia)?.message ?: "Não foi possível retomar a transferência."
                                }
                            }
                        }) { Text("Retomar") }
                        TextButton(onClick = { biblioteca.descartarMigracaoInterrompida() }) { Text("Deixar como está") }
                    }
                }
            }
        }

        val preferenciaVideo by biblioteca.preferenciaVideo.collectAsStateWithLifecycle()
        TituloSecao("Qualidade de vídeo")
        GrupoConfiguracao(Modifier.selectableGroup()) {
            PreferenciaVideo.entries.forEachIndexed { i, opcao ->
                if (i > 0) Divisor()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(
                        selected = preferenciaVideo == opcao, role = Role.RadioButton,
                        onClick = { biblioteca.selecionarPreferenciaVideo(opcao) },
                    ).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioButton(selected = preferenciaVideo == opcao, onClick = null)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(opcao.rotulo, style = MaterialTheme.typography.bodyLarge)
                        Text(opcao.descricao, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                    }
                }
            }
            Divisor()
            Text(
                "Você pode mudar a resolução antes de baixar. Em playlists, a preferência define só o limite inicial.",
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
            )
        }

        TituloSecao("Biblioteca")
        GrupoConfiguracao {
            LinhaConfiguracao("Importar e exportar", "Vincular mídias ou exportar a biblioteca completa") { estadoRecuperacao.abrir(biblioteca, sessoes) }
        }

        TituloSecao("Permissões e acessos")
        GrupoConfiguracao {
            LinhaConfiguracao(
                "Acesso ao armazenamento",
                when {
                    pasta.projeto && pasta.acesso == Acesso.NaoNecessario -> "Não necessário"
                    else -> pasta.acesso.rotulo
                },
                detalhe = when {
                    pasta.projeto && pasta.acesso == Acesso.NaoNecessario ->
                        "O Android permite ao MediaFlow salvar na pasta Download/MediaFlow sem pedir permissão."
                    pasta.projeto -> "No Android 8 e 9, gravar em Download/MediaFlow depende desta permissão."
                    pasta.acesso == Acesso.Autorizado -> "Concedido pelo seletor de pastas do Android, só para a pasta escolhida."
                    else -> "Consulte a pasta de downloads acima."
                },
            )
            permissaoArmazenamento.acao?.takeIf { pasta.projeto }?.let { rotulo ->
                TextButton(onClick = permissaoArmazenamento.executar, modifier = Modifier.padding(start = 6.dp)) { Text(rotulo) }
            }
            if (!pasta.projeto && pasta.acesso == Acesso.Autorizado) {
                TextButton(onClick = { retirar = true }, modifier = Modifier.padding(start = 6.dp), colors = ButtonDefaults.textButtonColors(contentColor = cores.error)) { Text("Retirar autorização") }
            }
            if (pasta.bloqueio == null) {
                Divisor()
                LinhaConfiguracao("Disponibilidade da pasta", if (pasta.utilizavel) "Disponível para gravação" else "Indisponível")
            }
            Divisor()
            LinhaConfiguracao(
                "Notificações de downloads", notificacoes.estado.rotulo,
                detalhe = "Mostram o progresso enquanto você usa outros apps; sem elas, acompanhe pela tela Downloads. " +
                    "Os controles de música aparecem pela sessão de mídia do Android, que não depende desta permissão.",
            )
            notificacoes.acao?.let { rotulo ->
                TextButton(onClick = notificacoes.executar, modifier = Modifier.padding(start = 6.dp)) { Text(rotulo) }
            }
            Divisor()
            LinhaConfiguracao("Configurações do app no Android", "Permissões, notificações e armazenamento") { abrirConfiguracoesDoApp() }
        }

        TituloSecao("Motor de download")
        GrupoConfiguracao {
            val estado = when {
                situacao == null -> "Verificando…"
                situacao?.operacional != true -> "Dependências indisponíveis"
                else -> "Operacional"
            }
            LinhaConfiguracao("Estado operacional", estado)
            Divisor()
            LinhaConfiguracao("Versão do extrator", situacao?.extrator?.takeIf { it.isNotBlank() }?.let { "yt-dlp $it" } ?: estado)
            Divisor()
            LinhaConfiguracao("Diagnóstico", "Dependências, desempenho e registro de falhas") { informacao = "Diagnóstico" }
        }

        TituloSecao("Aparência")
        GrupoConfiguracao(Modifier.selectableGroup()) {
            Aparencia.entries.forEachIndexed { i, tema ->
                if (i > 0) Divisor()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(
                        selected = aparencia == tema, role = Role.RadioButton,
                        onClick = { biblioteca.selecionarTema(tema) },
                    ).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioButton(selected = aparencia == tema, onClick = null)
                    Text(tema.rotulo, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        val atualizacao by biblioteca.atualizador.estado.collectAsStateWithLifecycle()
        TituloSecao("Atualizações")
        GrupoConfiguracao {
            LinhaConfiguracao(
                if (atualizacao.novidade != null) "Ver novidades" else "Verificar agora",
                atualizacao.novidade?.let { "MediaFlow ${it.versao} disponível" } ?: "Você usa a ${BuildConfig.VERSION_NAME}",
                aoClicar = abrirAtualizacao,
            )
            Divisor()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
                    value = atualizacao.ativada, role = Role.Switch,
                    onValueChange = { ativada ->
                        escopo.launch {
                            val gravou = withContext(Dispatchers.IO) { biblioteca.atualizador.ativar(ativada) }
                            if (!gravou) aviso = "Não foi possível salvar a preferência neste dispositivo. Ela vale até o MediaFlow ser encerrado."
                        }
                    },
                ).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Avisar quando houver uma versão nova", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Consulta o GitHub até uma vez por sessão, sem conta nem identificador. Você pode verificar manualmente a qualquer momento. Nada é instalado automaticamente.",
                        style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                    )
                }
                Switch(checked = atualizacao.ativada, onCheckedChange = null)
            }
        }

        TituloSecao("Sobre")
        GrupoConfiguracao {
            LinhaConfiguracao("Sobre o MediaFlow", BuildConfig.VERSION_NAME, aoClicar = abrirSobre)
            Divisor()
            LinhaConfiguracao("Como usar", "Origens, playlists, biblioteca e músicas") { informacao = "Como usar" }

        }
        Spacer(Modifier.height(12.dp))
    }

    if (retirar) {
        AlertDialog(
            onDismissRequest = { retirar = false },
            title = { Text("Retirar a autorização?") },
            text = {
                Text(
                    "O MediaFlow devolve ao Android o acesso a esta pasta. Os arquivos dela deixam de abrir no app (nada é " +
                        "apagado) e novos downloads esperam até você escolher uma pasta de novo ou voltar para a pasta do MediaFlow.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    retirar = false
                    try { biblioteca.retirarAutorizacao() } catch (erro: ErroMidia) { aviso = erro.message }
                }, colors = ButtonDefaults.textButtonColors(contentColor = cores.error)) { Text("Retirar acesso") }
            },
            dismissButton = { TextButton(onClick = { retirar = false }) { Text("Cancelar") } },
        )
    }

    recuperacao?.let { sessao ->
        RecuperacaoTela(biblioteca, sessoes, sessao, voltar = {
            estadoRecuperacao.fechar()
            if (sessao.daBiblioteca) voltarDaImportacao()
        }, aoRecuperar = { total ->
            estadoRecuperacao.fechar()
            aoRecuperar(total)
        })
    }

    aviso?.let { texto ->
        AlertDialog(
            onDismissRequest = { aviso = null }, text = { Text(texto) },
            confirmButton = { TextButton(onClick = { aviso = null }) { Text("Fechar") } },
        )
    }

    informacao?.let { titulo ->
        AlertDialog(
            onDismissRequest = { informacao = null }, title = { Text(titulo) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (titulo) {
                        "Diagnóstico" -> {
                            val atual = situacao
                            fun resultado(ok: Boolean) = if (atual == null) "verificando…" else if (ok) "executado com sucesso" else "indisponível"
                            Text("yt-dlp · ${atual?.extrator?.ifBlank { null } ?: if (atual == null) "verificando…" else "indisponível"}")
                            Text("QuickJS-NG · ${resultado(atual?.quickJs == true)}")
                            Text("FFmpeg e LAME · ${resultado(atual?.ffmpeg == true)}")
                            Text(
                                "O registro de falhas e tempos de processamento fica só neste aparelho. Os tempos não incluem links nem nomes dos arquivos.",
                                style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                            )
                            TextButton(onClick = {
                                val uri = biblioteca.registroDiagnostico()
                                if (uri == null) {
                                    Toast.makeText(contexto, "Nenhum diagnóstico registrado.", Toast.LENGTH_SHORT).show()
                                } else {
                                    val envio = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        clipData = ClipData.newRawUri("MediaFlow-diagnostico.txt", uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    contexto.startActivity(Intent.createChooser(envio, "Compartilhar registro"))
                                }
                            }) { Text("Compartilhar diagnóstico") }
                        }
                        "Como usar" -> {
                            Text("Em Consultar, escolha a origem (YouTube, Instagram, TikTok, Facebook ou X), cole o link de um vídeo, Short, Reel, publicação ou playlist do YouTube e escolha vídeo (MP4) ou áudio (MP3 ou M4A, quando disponível).")
                            Text("Links HTTPS diretos para arquivos de mídia também funcionam. Os downloads são feitos um por vez, na ordem da fila.")
                            Text("Na Biblioteca, vídeos abrem no player que você usa no Android; áudios tocam no próprio MediaFlow, um a um ou em sequência, com controles na tela de bloqueio.")
                            Text("Os downloads usam a pasta padrão do MediaFlow. Em Armazenamento, você pode escolher outra pasta pelo seletor do Android.")
                            Text("As notificações são opcionais: sem elas, o progresso aparece na tela Downloads. Mídias privadas, que exigem login ou protegidas por DRM não são baixadas.")
                        }

                    }
                }
            },
            confirmButton = { TextButton(onClick = { informacao = null }) { Text("Fechar") } },
        )
    }
}

@Composable
internal fun Propriedade(rotulo: String, valor: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(rotulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun GrupoConfiguracao(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    GrupoLista(modifier, conteudo)
}

@Composable
private fun LinhaConfiguracao(titulo: String, subtitulo: String? = null, detalhe: String? = null, aoClicar: (() -> Unit)? = null) {
    val linha: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                if (subtitulo != null) {
                    Text(subtitulo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                if (detalhe != null) {
                    Text(detalhe, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (aoClicar != null) Icon(Simbolo.Avancar, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (aoClicar == null) linha() else Surface(onClick = aoClicar, content = linha)
}

@Composable
private fun Divisor() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
