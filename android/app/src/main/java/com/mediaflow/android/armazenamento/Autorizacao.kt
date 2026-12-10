package com.mediaflow.android.armazenamento

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.sistema.configuracoesDeNotificacoes
import com.mediaflow.android.sistema.configuracoesDoApp
import com.mediaflow.android.sistema.estadoNotificacoes
import com.mediaflow.android.sistema.pedidoBloqueadoPeloSistema
import com.mediaflow.android.sistema.pedirNotificacoesNaAbertura
import com.mediaflow.android.ui.Propriedade
import com.mediaflow.android.ui.tamanho

internal enum class ResultadoAutorizacao {
    /** Pasta autorizada pelo Android, acessível e disponível: downloads liberados. */
    Liberado,
    /** Seletor cancelado: nada mudou. */
    Cancelado,
    /** A escolha foi feita, mas a política ainda bloqueia (permissão não persistida, transferência parcial, gravação). */
    AindaBloqueado,
}

internal val Bloqueio?.avisoPastaDownloads: String?
    get() = when (this) {
        Bloqueio.AcessoRevogado -> "O MediaFlow perdeu o acesso à pasta de downloads."
        Bloqueio.Indisponivel -> "A pasta de downloads está indisponível."
        else -> null
    }

/** Ações sobre a pasta de downloads em Configurações. */
internal class ControleArmazenamento(
    /** Abre o seletor de pastas do Android para escolher outra pasta. */
    val escolherPasta: () -> Unit,
    val reautorizarPasta: () -> Unit,
    /** Volta a gravar na pasta do MediaFlow (Download/MediaFlow). */
    val usarPastaDoProjeto: () -> Unit,
    /** Traz para a pasta atual as mídias que estão em outro lugar (área interna antiga, pasta anterior). */
    val trazerArquivos: () -> Unit,
    val ocupado: Boolean,
)

/**
 * Pasta de downloads: a do MediaFlow (Download/MediaFlow) por padrão, sem
 * seletor; outra pasta só quando o usuário pede, pelo seletor do Android
 * (`ACTION_OPEN_DOCUMENT_TREE`, permissão persistida só daquela pasta). Com
 * mídias fora do destino, a confirmação de transferência aparece e deixa
 * escolher entre transferir ou usar a pasta só para novos downloads.
 */
@Composable
internal fun lembrarControleArmazenamento(
    biblioteca: Biblioteca,
    sessoes: Sessoes,
    antesDeTransferir: () -> Unit = {},
    aoTerminar: (ResultadoAutorizacao) -> Unit,
): ControleArmazenamento {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val terminar by rememberUpdatedState(aoTerminar)
    var plano by remember { mutableStateOf<PlanoMigracao?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var seletorAberto by rememberSaveable { mutableStateOf(false) }
    var pastaParaReautorizar by rememberSaveable { mutableStateOf<Uri?>(null) }

    fun concluir() = terminar(if (biblioteca.bloqueioAtual() == null) ResultadoAutorizacao.Liberado else ResultadoAutorizacao.AindaBloqueado)

    fun falhar(erro: Exception) {
        aviso = (erro as? ErroMidia)?.message ?: "Não foi possível usar a pasta escolhida."
        terminar(ResultadoAutorizacao.AindaBloqueado)
    }

    fun aplicar(destino: Destino) {
        escopo.launch {
            ocupado = true
            try {
                val novo = biblioteca.aplicarPastaSelecionada(destino)
                if (novo == null) concluir() else plano = novo
            } catch (erro: CancellationException) {
                throw erro
            } catch (erro: Exception) {
                falhar(erro)
            } finally {
                ocupado = false
            }
        }
    }

    val seletor = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { arvore ->
        sessoes.fluxoProprioConcluido()
        val esperada = pastaParaReautorizar
        pastaParaReautorizar = null
        seletorAberto = false
        if (arvore == null) {
            terminar(ResultadoAutorizacao.Cancelado)
        } else if (esperada != null && (arvore != esperada || biblioteca.destinoConfigurado() != Destino.Pasta(esperada))) {
            aviso = "Selecione a pasta de downloads atual para restabelecer o acesso."
            terminar(ResultadoAutorizacao.AindaBloqueado)
        } else try {
            // A autorização vale só se o Android a persistir com leitura e escrita; isso é conferido em aplicar().
            persistirArvore(contexto, arvore)
            aplicar(Destino.Pasta(arvore))
        } catch (_: SecurityException) {
            aviso = "O Android não concedeu acesso permanente a esta pasta."
            terminar(ResultadoAutorizacao.AindaBloqueado)
        }
    }

    plano?.let { atual ->
        DialogoMudanca(
            atual,
            aoConfirmar = { transferir, remover ->
                plano = null
                if (transferir) antesDeTransferir()
                escopo.launch {
                    ocupado = true
                    try {
                        biblioteca.mudarPasta(atual.destino, transferir, remover)?.let { resultado ->
                            if (!resultado.completa || resultado.originaisMantidos > 0) aviso = resumoMigracao(resultado)
                        }
                        concluir()
                    } catch (erro: CancellationException) {
                        throw erro
                    } catch (erro: Exception) {
                        falhar(erro)
                    } finally {
                        ocupado = false
                    }
                }
            },
            aoCancelar = {
                plano = null
                biblioteca.esquecerPastasSemUso()
                terminar(ResultadoAutorizacao.Cancelado)
            },
        )
    }
    aviso?.let { texto ->
        AlertDialog(
            onDismissRequest = { aviso = null }, text = { Text(texto) },
            confirmButton = { TextButton(onClick = { aviso = null }) { Text("Fechar") } },
        )
    }

    fun planejarTransferencia() {
        escopo.launch {
            ocupado = true
            try {
                val novo = biblioteca.planejarMudanca(biblioteca.destinoConfigurado())
                if (novo.arquivos > 0) plano = novo else aviso = "Todos os arquivos acessíveis já estão nesta pasta."
            } finally {
                ocupado = false
            }
        }
    }

    fun abrirSeletor(reautorizar: Boolean) {
        if (ocupado || seletorAberto) return
        val atual = (biblioteca.destinoConfigurado() as? Destino.Pasta)?.arvore
        if (reautorizar && atual == null) return
        val inicial = atual?.let {
            DocumentsContract.buildDocumentUri(it.authority, DocumentsContract.getTreeDocumentId(it))
        } ?: pastaSugerida()
        pastaParaReautorizar = atual.takeIf { reautorizar }
        seletorAberto = true
        sessoes.abrindoFluxoProprio()
        try {
            seletor.launch(inicial)
        } catch (_: ActivityNotFoundException) {
            seletorAberto = false
            pastaParaReautorizar = null
            sessoes.fluxoProprioConcluido()
            aviso = "O seletor de pastas do Android não está disponível."
            terminar(ResultadoAutorizacao.AindaBloqueado)
        }
    }

    return ControleArmazenamento(
        usarPastaDoProjeto = { if (!ocupado) aplicar(Destino.Projeto) },
        trazerArquivos = { if (!ocupado) planejarTransferencia() },
        escolherPasta = { abrirSeletor(reautorizar = false) },
        reautorizarPasta = { abrirSeletor(reautorizar = true) },
        ocupado = ocupado || seletorAberto,
    )
}

/** Estado e próxima ação possível das notificações de downloads. */
internal class ControleNotificacoes(
    val estado: Acesso,
    /** O Android ainda pode mostrar a janela de permissão (Android 13+, não bloqueada). */
    val pedirAoSistema: Boolean,
    val pedirNaAbertura: Boolean,
    /** Rótulo da ação disponível, ou `null` quando já estão autorizadas. */
    val acao: String?,
    val executar: () -> Unit,
    /** Conta as respostas da janela do Android, para o fluxo de abertura seguir depois dela. */
    val respostas: Int,
)

/**
 * Android 13+: pede `POST_NOTIFICATIONS` pela janela do sistema enquanto ela
 * puder aparecer; quando o Android não a mostra mais, a ação passa a abrir as
 * configurações de notificações. Android 8 a 12: não há permissão a pedir, só
 * as configurações quando as notificações estão desligadas. O estado é lido de
 * novo sempre que a tela volta ao primeiro plano.
 */
@Composable
internal fun lembrarControleNotificacoes(sessoes: Sessoes): ControleNotificacoes {
    val contexto = LocalContext.current
    val preferencias = remember { contexto.getSharedPreferences("mediaflow", Context.MODE_PRIVATE) }
    var estado by remember { mutableStateOf(estadoNotificacoes(contexto)) }
    var bloqueado by remember { mutableStateOf(preferencias.getBoolean("notificacoes_bloqueadas", false)) }
    var pedidos by remember { mutableIntStateOf(preferencias.getInt("notificacoes_pedidos", 0)) }
    var justificativaAntes by remember { mutableStateOf(false) }
    var respostas by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        estado = estadoNotificacoes(contexto)
        if (estado == Acesso.Autorizado && bloqueado) {
            bloqueado = false
            preferencias.edit().remove("notificacoes_bloqueadas").apply()
        }
        onPauseOrDispose { }
    }
    val pedido = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedida ->
        sessoes.fluxoProprioConcluido()
        val atividade = contexto as? Activity
        val depois = Build.VERSION.SDK_INT >= 33 && atividade != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(atividade, Manifest.permission.POST_NOTIFICATIONS)
        bloqueado = pedidoBloqueadoPeloSistema(concedida, justificativaAntes, depois, preferencias.getInt("notificacoes_pedidos", 0))
        preferencias.edit().putBoolean("notificacoes_bloqueadas", bloqueado).apply()
        estado = estadoNotificacoes(contexto)
        respostas++
    }
    val pedirAoSistema = Build.VERSION.SDK_INT >= 33 && estado == Acesso.NaoAutorizado && !bloqueado
    return ControleNotificacoes(
        estado = estado,
        pedirAoSistema = pedirAoSistema,
        pedirNaAbertura = pedirNotificacoesNaAbertura(pedirAoSistema, pedidos),
        acao = when {
            estado == Acesso.Autorizado -> null
            pedirAoSistema -> "Permitir notificações"
            else -> "Abrir configurações"
        },
        executar = {
            if (pedirAoSistema) {
                val atividade = contexto as? Activity
                justificativaAntes = atividade != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(atividade, Manifest.permission.POST_NOTIFICATIONS)
                pedidos++
                preferencias.edit().putInt("notificacoes_pedidos", pedidos).apply()
                sessoes.abrindoFluxoProprio()
                pedido.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (estado != Acesso.Autorizado) {
                sessoes.abrindoFluxoProprio()
                try {
                    contexto.startActivity(configuracoesDeNotificacoes(contexto))
                } catch (_: ActivityNotFoundException) {
                    contexto.startActivity(configuracoesDoApp(contexto))
                }
            }
        },
        respostas = respostas,
    )
}

/** Estado da permissão nativa de armazenamento (só existe no Android 8 e 9). */
internal class ControlePermissaoArmazenamento(
    /** O aparelho precisa da permissão e ela não está concedida. */
    val falta: Boolean,
    /** O Android ainda pode mostrar a janela de permissão. */
    val pedirAoSistema: Boolean,
    val acao: String?,
    val executar: () -> Unit,
    /** Conta as respostas da janela, para continuar a operação que motivou o pedido. */
    val respostas: Int,
    val concedida: Boolean,
)

/**
 * Android 8 e 9: `WRITE_EXTERNAL_STORAGE` pela janela do Android, para gravar
 * em Download/MediaFlow; depois de duas recusas, o Android não mostra mais a
 * janela e a ação vira abrir as configurações do app. Android 10+: não há
 * permissão a pedir (o MediaStore grava na pasta do app sem ela).
 */
@Composable
internal fun lembrarPermissaoArmazenamento(sessoes: Sessoes): ControlePermissaoArmazenamento {
    val contexto = LocalContext.current
    val aplicavel = Build.VERSION.SDK_INT < 29
    val preferencias = remember { contexto.getSharedPreferences("mediaflow", Context.MODE_PRIVATE) }
    fun concedidaAgora() = !aplicavel || androidx.core.content.ContextCompat.checkSelfPermission(
        contexto, Manifest.permission.WRITE_EXTERNAL_STORAGE,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    var concedida by remember { mutableStateOf(concedidaAgora()) }
    var bloqueado by remember { mutableStateOf(preferencias.getBoolean("armazenamento_bloqueado", false)) }
    var justificativaAntes by remember { mutableStateOf(false) }
    var respostas by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        concedida = concedidaAgora()
        onPauseOrDispose { }
    }
    val pedido = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        sessoes.fluxoProprioConcluido()
        val atividade = contexto as? Activity
        val depois = atividade != null && ActivityCompat.shouldShowRequestPermissionRationale(atividade, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        bloqueado = pedidoBloqueadoPeloSistema(ok, justificativaAntes, depois, preferencias.getInt("armazenamento_pedidos", 0))
        preferencias.edit().putBoolean("armazenamento_bloqueado", bloqueado).apply()
        concedida = concedidaAgora()
        respostas++
    }
    val pedirAoSistema = aplicavel && !concedida && !bloqueado
    return ControlePermissaoArmazenamento(
        falta = aplicavel && !concedida,
        pedirAoSistema = pedirAoSistema,
        acao = when {
            !aplicavel || concedida -> null
            pedirAoSistema -> "Permitir armazenamento"
            else -> "Abrir configurações"
        },
        executar = {
            if (pedirAoSistema) {
                val atividade = contexto as? Activity
                justificativaAntes = atividade != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(atividade, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                preferencias.edit().putInt("armazenamento_pedidos", preferencias.getInt("armazenamento_pedidos", 0) + 1).apply()
                sessoes.abrindoFluxoProprio()
                pedido.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else if (aplicavel && !concedida) {
                sessoes.abrindoFluxoProprio()
                contexto.startActivity(configuracoesDoApp(contexto))
            }
        },
        respostas = respostas,
        concedida = concedida,
    )
}

internal fun resumoMigracao(resultado: ResultadoMigracao): String = when {
    resultado.completa && resultado.total == 0 -> "A pasta de downloads foi alterada."
    resultado.completa -> "${resultado.transferidos} ${if (resultado.transferidos == 1) "arquivo transferido e conferido" else "arquivos transferidos e conferidos"}. " +
        "A pasta de downloads foi alterada." +
        if (resultado.originaisMantidos > 0) " ${resultado.originaisMantidos} original(is) não puderam ser apagados e continuam na pasta anterior." else ""
    else -> "A transferência parou: ${resultado.falha}. ${resultado.transferidos} de ${resultado.total} arquivos chegaram à nova pasta e já valem lá; " +
        "os demais continuam na pasta anterior, que segue sendo a pasta de downloads."
}

@Composable
internal fun DialogoMudanca(plano: PlanoMigracao, aoConfirmar: (transferir: Boolean, removerOriginais: Boolean) -> Unit, aoCancelar: () -> Unit) {
    // Apagar originais exige marcação explícita a cada transferência.
    var remover by remember { mutableStateOf(false) }
    val mesmaPasta = plano.destino == plano.atual.destino
    AlertDialog(
        onDismissRequest = aoCancelar,
        title = {
            Text(
                when {
                    mesmaPasta -> "Trazer os arquivos para esta pasta?"
                    plano.destino == Destino.Projeto -> "Voltar para a pasta do MediaFlow?"
                    else -> "Usar esta pasta para os downloads?"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!mesmaPasta) Propriedade("Pasta atual", plano.atual.local)
                Propriedade(if (mesmaPasta) "Pasta de downloads" else "Nova pasta", plano.nova.local)
                if (plano.arquivos > 0) {
                    Propriedade("Arquivos a transferir", "${plano.arquivos} · ${tamanho(plano.bytes)}")
                    Text(
                        "Cada arquivo é copiado, relido e conferido (tamanho e SHA-256) antes de valer na nova pasta. " +
                            "Se já existir um arquivo com o mesmo nome, a cópia recebe outro nome; nada é substituído. " +
                            "Os downloads esperam a transferência terminar, e a música em reprodução é encerrada.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = remover, role = Role.Checkbox, onValueChange = { remover = it }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = remover, onCheckedChange = null)
                        Text("Apagar cada original depois que a cópia for conferida", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (!remover) {
                        Text(
                            "Sem marcar, os originais ficam onde estão e ocupam espaço nas duas pastas; a biblioteca passa a usar as cópias.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (plano.inacessiveis > 0) {
                    Text(
                        "${plano.inacessiveis} arquivo(s) estão inacessíveis agora e ficam onde estão.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        // Botões empilhados: os rótulos ficam inteiros em telas estreitas e fontes grandes.
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (plano.arquivos > 0) {
                    TextButton(onClick = { aoConfirmar(true, remover) }) { Text("Transferir arquivos") }
                    if (!mesmaPasta) TextButton(onClick = { aoConfirmar(false, false) }) { Text("Usar só para novos downloads") }
                } else {
                    TextButton(onClick = { aoConfirmar(false, false) }) { Text("Usar esta pasta") }
                }
                TextButton(onClick = aoCancelar) { Text("Cancelar") }
            }
        },
    )
}

