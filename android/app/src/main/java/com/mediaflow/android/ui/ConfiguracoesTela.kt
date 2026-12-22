package com.mediaflow.android.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.mediaflow.android.armazenamento.EstadoPasta
import com.mediaflow.android.biblioteca.Estado
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.PreferenciaVideo
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.sistema.configuracoesDoApp

@Composable
internal fun ConfiguracoesTela(
    aoVoltar: () -> Unit, ativa: Boolean,
    /** Deu certo, e nada nesta tela mostra isso. */
    aoConfirmar: (String) -> Unit,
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
    val armazenamento = lembrarControleArmazenamento(biblioteca, sessoes, antesDeTransferir, aoTransferir = aoConfirmar) { resultado ->
        // Só confirma quando a pasta mudou; transferências mostram o próprio resumo quando há algo a dizer.
        val agora = biblioteca.destinoConfigurado()
        if (resultado == ResultadoAutorizacao.Liberado && agora != destinoConhecido) {
            aoConfirmar("Os próximos downloads vão para ${biblioteca.pasta.value.nome}.")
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

    // Arquivos fora da pasta atual (área interna antiga, pasta anterior): podem ser trazidos com um toque.
    val foraDaPasta by produceState(0, pasta, migracao) { value = biblioteca.arquivosForaDaPasta() }
    val midias by biblioteca.midias.collectAsStateWithLifecycle()
    val emMidias = remember(midias) { midias.filter { it.estado == Estado.Disponivel }.sumOf { it.tamanho } }
    PaginaComTopo("Configurações", Simbolo.Voltar, "Voltar", aoVoltar, ativa = ativa, abertura = { PainelDaPasta(pasta, emMidias) }) {
        Column(Modifier.widthIn(max = LarguraMaxima).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(bottom = 12.dp)) {
        Bloco(Modifier.padding(start = Margem, end = Margem, top = Margem)) {
            pasta.bloqueio?.let { bloqueio ->
                LinhaDeBloco(
                    if (bloqueio == Bloqueio.SemPermissao) "Permita o acesso ao armazenamento para baixar nesta pasta." else bloqueio.avisoPastaDownloads ?: bloqueio.mensagem,
                    icone = Simbolo.Aviso,
                )
            }
            val livre = migracao == null && !armazenamento.ocupado
            if (!pasta.projeto && pasta.bloqueio in setOf(Bloqueio.AcessoRevogado, Bloqueio.Indisponivel)) {
                LinhaDeAcao("Restabelecer acesso", Simbolo.Escudo, livre, aoClicar = armazenamento.reautorizarPasta)
            }
            LinhaDeAcao(if (pasta.projeto) "Escolher outra pasta" else "Trocar de pasta", Simbolo.Pasta, livre, aoClicar = armazenamento.escolherPasta)
            if (!pasta.projeto) LinhaDeAcao("Usar a pasta do MediaFlow", Simbolo.Marca, livre, aoClicar = armazenamento.usarPastaDoProjeto)
            if (foraDaPasta > 0 && pasta.liberada) {
                LinhaDeAcao(if (foraDaPasta == 1) "Trazer 1 arquivo para esta pasta" else "Trazer $foraDaPasta arquivos para esta pasta", Simbolo.Baixar, livre, aoClicar = armazenamento.trazerArquivos)
            }
        }
        migracao?.let { progresso ->
            Surface(Modifier.padding(horizontal = Margem, vertical = 6.dp), shape = FormaCartao, color = cores.secondaryContainer) {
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
            Surface(Modifier.padding(horizontal = Margem, vertical = 6.dp), shape = FormaCartao, color = cores.errorContainer) {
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
        Secao("Qualidade de vídeo")
        Bloco(Modifier.padding(horizontal = Margem).selectableGroup()) {
            PreferenciaVideo.entries.forEachIndexed { i, opcao ->
                Row(
                    Modifier.fillMaxWidth().background(cores.surfaceVariant).selectable(
                        selected = preferenciaVideo == opcao, role = Role.RadioButton,
                        onClick = { biblioteca.selecionarPreferenciaVideo(opcao) },
                    ).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    RadioButton(selected = preferenciaVideo == opcao, onClick = null)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(opcao.rotulo, style = MaterialTheme.typography.titleSmall)
                        Text(opcao.descricao, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                    }
                }
            }
        }
        Nota("Você pode mudar a resolução antes de baixar. Em playlists, a preferência define só o limite inicial.")

        Secao("Aparência")
        Seletor(
            listOf(OpcaoDoSeletor("Sistema"), OpcaoDoSeletor("Claro"), OpcaoDoSeletor("Escuro")), Aparencia.entries.indexOf(aparencia),
            Modifier.padding(horizontal = Margem), fundo = cores.surfaceVariant,
        ) { biblioteca.selecionarTema(Aparencia.entries[it]) }

        Secao("Biblioteca")
        Bloco(Modifier.padding(horizontal = Margem)) {
            LinhaDeBloco("Importar e exportar", "Vincular mídias ou exportar a biblioteca completa", icone = Simbolo.Transferir) { estadoRecuperacao.abrir(biblioteca, sessoes) }
        }

        Secao("Permissões e acessos")
        Bloco(Modifier.padding(horizontal = Margem)) {
            // No Android 10 em diante a pasta do MediaFlow não pede nada: sem o que decidir, sem linha.
            if (!(pasta.projeto && pasta.acesso == Acesso.NaoNecessario)) LinhaDeBloco(
                "Acesso ao armazenamento",
                pasta.acesso.rotulo + when {
                    pasta.projeto -> ". O Android 8 e 9 pedem esta permissão para gravar em Download/MediaFlow."
                    pasta.acesso == Acesso.Autorizado -> ", só para a pasta escolhida."
                    else -> ". Consulte a pasta de downloads acima."
                },
                icone = Simbolo.Escudo,
            )
            permissaoArmazenamento.acao?.takeIf { pasta.projeto }?.let { rotulo ->
                LinhaDeAcao(rotulo, Simbolo.Escudo, aoClicar = permissaoArmazenamento.executar)
            }
            if (!pasta.projeto && pasta.acesso == Acesso.Autorizado) {
                LinhaDeAcao("Retirar autorização", Simbolo.Fechar) { retirar = true }
            }
            LinhaDeBloco(
                "Notificações de downloads", "${notificacoes.estado.rotulo}. Mostram o progresso fora do app; os controles de música não dependem delas.",
                icone = Simbolo.Sino,
            )
            notificacoes.acao?.let { rotulo ->
                LinhaDeAcao(rotulo, Simbolo.Sino, aoClicar = notificacoes.executar)
            }
            LinhaDeBloco("Configurações do app no Android", "Permissões, notificações e armazenamento", icone = Simbolo.Ajustes) { abrirConfiguracoesDoApp() }
        }

        val atualizacao by biblioteca.atualizador.estado.collectAsStateWithLifecycle()
        Secao("Atualizações")
        Bloco(Modifier.padding(horizontal = Margem)) {
            LinhaDeBloco(
                if (atualizacao.novidade != null) "Ver novidades" else "Verificar agora",
                atualizacao.novidade?.let { "MediaFlow ${it.versao} disponível" } ?: "Você usa a ${BuildConfig.VERSION_NAME}",
                icone = Simbolo.Atualizar, aoClicar = abrirAtualizacao,
            )
            Row(
                Modifier.fillMaxWidth().background(cores.surfaceVariant).toggleable(
                    value = atualizacao.ativada, role = Role.Switch,
                    onValueChange = { ativada ->
                        escopo.launch {
                            val gravou = withContext(Dispatchers.IO) { biblioteca.atualizador.ativar(ativada) }
                            if (!gravou) aviso = "Não foi possível salvar a preferência neste dispositivo. Ela vale até o MediaFlow ser encerrado."
                        }
                    },
                ).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                IconeDeBloco(Simbolo.Sino)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Avisar quando houver uma versão nova", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Consulta o GitHub até uma vez por sessão, sem conta nem identificador. Nada é instalado sozinho.",
                        style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                    )
                }
                Switch(checked = atualizacao.ativada, onCheckedChange = null)
            }
        }

        Secao("Sobre")
        Bloco(Modifier.padding(horizontal = Margem)) {
            LinhaDeBloco("Sobre o MediaFlow", BuildConfig.VERSION_NAME, icone = Simbolo.Marca, aoClicar = abrirSobre)
            LinhaDeBloco("Como usar", "Origens, playlists, biblioteca e músicas", icone = Simbolo.Info) { informacao = "Como usar" }
            LinhaDeBloco(
                "Motor de download",
                when {
                    situacao == null -> "Verificando…"
                    situacao?.operacional != true -> "Dependências indisponíveis"
                    else -> listOfNotNull("Operacional", situacao?.extrator?.takeIf { it.isNotBlank() }?.let { "yt-dlp $it" }).joinToString(", ")
                },
                icone = if (situacao?.operacional == false) Simbolo.Aviso else Simbolo.Codigo,
            )
            LinhaDeBloco("Diagnóstico", "Desempenho e registro de falhas", icone = Simbolo.Documento) { informacao = "Diagnóstico" }
        }
        Spacer(Modifier.height(12.dp))
        }
    }

    if (retirar) {
        FolhaDeConfirmacao(
            "Retirar a autorização?",
            "Os arquivos desta pasta deixam de abrir no app, mas nada é apagado. Novos downloads esperam até você escolher uma pasta.",
            "Retirar acesso", Simbolo.Fechar, { retirar = false },
        ) { try { biblioteca.retirarAutorizacao() } catch (erro: ErroMidia) { aviso = erro.message } }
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
        FolhaDeAviso(texto) { aviso = null }
    }

    when (informacao) {
        "Diagnóstico" -> DiagnosticoTela(biblioteca, situacao) { informacao = null }
        "Como usar" -> ComoUsarTela { informacao = null }
    }
}

/** Rótulo e valor em colunas alinhadas. */
@Composable
internal fun Propriedade(rotulo: String, valor: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(rotulo, Modifier.width(82.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Abertura da tela, no vermelho da marca: para onde vão os downloads e quanto ainda cabe. */
@Composable
private fun PainelDaPasta(pasta: EstadoPasta, emMidias: Long) = TemaDaCapa(VermelhoMarca) {
    val cores = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().background(VermelhoMarca).marcaAoFundo(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).semantics(mergeDescendants = true) {}.padding(start = Margem, end = Margem, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text("Armazenamento", Modifier.semantics { heading() }, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
            Text(pasta.nome, style = MaterialTheme.typography.headlineSmall)
            Text(pasta.local, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
            val livre = pasta.espaco
            if (livre != null) {
                val parte = if (emMidias + livre > 0) emMidias.toFloat() / (emMidias + livre) else 0f
                Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(8.dp).clip(FormaCapsula).background(Color.White.copy(alpha = .26f))) {
                    // Um mínimo visível: poucos megabytes ainda aparecem como um começo.
                    if (emMidias > 0) Box(Modifier.fillMaxHeight().fillMaxWidth(parte.coerceIn(.025f, 1f)).background(Color.White))
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val estilo = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                    Text("${tamanho(emMidias)} em mídias", Modifier.weight(1f), style = estilo)
                    Text("${tamanho(livre)} livres", style = estilo)
                }
            } else {
                Text("Esta pasta não informa o espaço livre", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Nota(texto: String) = Text(
    texto, Modifier.padding(start = Margem + 4.dp, end = Margem, top = 8.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
)
