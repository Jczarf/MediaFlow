package com.mediaflow.android.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mediaflow.android.BuildConfig
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.sistema.ApresentacaoLocal
import com.mediaflow.android.sistema.DocumentoTermos
import com.mediaflow.android.sistema.FalhaVerificacao
import com.mediaflow.android.sistema.SessaoAtualizacao
import com.mediaflow.android.sistema.Sessoes

private enum class Leitura { Termos, Licencas, Recuperacao }
private enum class AcessoInicial { Abertura, Termos, Sobre, Pronto }

/** Qual tela de apresentação está por cima do app (ou do fundo vazio, antes do aceite). */
private enum class TelaInicial { TermosObrigatorios, TermosLeitura, Licencas, Recuperacao, Sobre, Atualizacao }

/** Granada da marca, o mesmo fundo do ícone do app. */
private val Granada = Color(0xff8e1c2a)

@Composable
internal fun ApresentacaoMediaFlow(
    biblioteca: Biblioteca, sessoes: Sessoes, aberta: Boolean,
    sessaoAtualizacao: SessaoAtualizacao, janelaEmFoco: Boolean, sair: () -> Unit,
    conteudo: @Composable (abrirSobre: () -> Unit, abrirAtualizacao: () -> Unit) -> Unit,
) {
    val contexto = LocalContext.current
    val local = biblioteca.apresentacao
    val aceita by local.aceito.collectAsStateWithLifecycle()
    val oculta by local.ocultarSobre.collectAsStateWithLifecycle()
    val inicializada by biblioteca.inicializada.collectAsStateWithLifecycle()
    val sessao by sessoes.sessao.collectAsStateWithLifecycle()
    val emFluxoProprio by sessoes.emFluxoProprio.collectAsStateWithLifecycle()
    val estados = rememberSaveableStateHolder()
    val escopo = rememberCoroutineScope()
    var sobreConcluido by remember { mutableIntStateOf(sessoes.sobreConcluido) }
    var erro by rememberSaveable { mutableStateOf<String?>(null) }
    var gravando by remember { mutableStateOf(false) }
    var leitura by rememberSaveable { mutableStateOf<Leitura?>(null) }
    var sobreManual by rememberSaveable { mutableStateOf(false) }
    val atualizador = biblioteca.atualizador
    val atualizacao by atualizador.estado.collectAsStateWithLifecycle()
    var atualizacaoAberta by rememberSaveable { mutableStateOf(false) }
    var versaoAutomatica by rememberSaveable { mutableStateOf<String?>(null) }
    val candidata by sessaoAtualizacao.candidata.collectAsStateWithLifecycle()
    val automaticoAberto = sessaoAtualizacao.apresentada && versaoAutomatica != null &&
        versaoAutomatica == atualizacao.novidade?.versao
    var situacao by remember { mutableStateOf<SituacaoAtualizacao>(SituacaoAtualizacao.Nova) }
    var consulta by remember { mutableStateOf<Job?>(null) }

    fun grava(acao: () -> Unit, concluida: () -> Unit = {}) {
        if (gravando) return
        gravando = true
        erro = null
        escopo.launch {
            try {
                withContext(Dispatchers.IO) { acao() }
                concluida()
            } catch (_: IOException) {
                erro = "Não foi possível salvar neste dispositivo. Tente novamente."
            } catch (_: SecurityException) {
                erro = "Não foi possível salvar neste dispositivo. Tente novamente."
            } finally {
                gravando = false
            }
        }
    }

    val etapa = when {
        !aberta || !inicializada || sessao == 0 -> AcessoInicial.Abertura
        !aceita -> AcessoInicial.Termos
        !oculta && sessao != sobreConcluido && !sobreManual -> AcessoInicial.Sobre
        else -> AcessoInicial.Pronto
    }
    val sobreAutomatico = etapa == AcessoInicial.Sobre
    val sobreAberto = sobreAutomatico || (etapa == AcessoInicial.Pronto && sobreManual)

    fun fecharSobre() {
        sessoes.sobreConcluido = sessao
        sobreConcluido = sessao
        sobreManual = false
    }

    fun abrirOficial(url: String) {
        try {
            val navegador = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
            sessoes.abrindoFluxoProprio()
            contexto.startActivity(navegador)
        } catch (_: ActivityNotFoundException) {
            sessoes.fluxoProprioConcluido()
            erro = "Nenhum navegador disponível para abrir este endereço."
        }
    }

    LaunchedEffect(sessao, etapa == AcessoInicial.Pronto) {
        if (etapa == AcessoInicial.Pronto) atualizador.reavaliar()
    }
    LaunchedEffect(etapa, atualizacao.ativada) {
        if (etapa == AcessoInicial.Pronto && atualizacao.ativada && candidata == null) {
            sessaoAtualizacao.iniciar(atualizador)
        }
    }
    val podeApresentar = etapa == AcessoInicial.Pronto && sessoes.configuracaoApresentada == sessao &&
        janelaEmFoco && !emFluxoProprio && leitura == null && !sobreAberto && !atualizacaoAberta
    LaunchedEffect(candidata, podeApresentar, atualizacao) {
        val versao = candidata ?: return@LaunchedEffect
        if (podeApresentar && !sessaoAtualizacao.apresentada &&
            atualizador.estado.value.let { it.mostrar && it.novidade?.versao == versao }
        ) {
            sessaoAtualizacao.apresentada = true
            versaoAutomatica = versao
            erro = null
            situacao = SituacaoAtualizacao.Nova
        }
    }

    fun verificarVersao() {
        if (consulta?.isActive == true) return
        erro = null
        if (automaticoAberto) {
            atualizacaoAberta = true
            versaoAutomatica = null
        }
        situacao = SituacaoAtualizacao.Verificando
        consulta = escopo.launch {
            situacao = try {
                atualizador.verificar()
                SituacaoAtualizacao.Nova
            } catch (falha: FalhaVerificacao) {
                SituacaoAtualizacao.Erro(falha.message.orEmpty())
            }
        }
    }

    // Recriada no meio de uma verificação: refaz, em vez de dizer "em dia" sem saber.
    LaunchedEffect(Unit) { if (atualizacaoAberta && atualizador.estado.value.novidade == null) verificarVersao() }

    fun abrirAtualizacao() {
        if (atualizacaoAberta || automaticoAberto) return
        sessaoAtualizacao.apresentada = true
        versaoAutomatica = null
        erro = null
        atualizacaoAberta = true
        if (atualizador.estado.value.novidade != null) situacao = SituacaoAtualizacao.Nova else verificarVersao()
    }

    /** Fechar de qualquer jeito é adiar: ninguém fica preso na tela. */
    fun fecharAtualizacao(decisao: (() -> Unit)? = null) {
        consulta?.cancel()
        consulta = null
        atualizacaoAberta = false
        versaoAutomatica = null
        erro = null
        if (decisao != null) escopo.launch(Dispatchers.IO) { decisao() }
    }

    val tela = when {
        etapa == AcessoInicial.Abertura -> null
        leitura == Leitura.Recuperacao -> TelaInicial.Recuperacao
        etapa == AcessoInicial.Termos -> if (leitura == Leitura.Termos || leitura == null) TelaInicial.TermosObrigatorios else null
        leitura == Leitura.Termos -> TelaInicial.TermosLeitura
        leitura == Leitura.Licencas -> TelaInicial.Licencas
        sobreAberto -> TelaInicial.Sobre
        etapa == AcessoInicial.Pronto && (atualizacaoAberta || automaticoAberto) -> TelaInicial.Atualizacao
        else -> null
    }

    Box(Modifier.fillMaxSize()) {
        if (etapa == AcessoInicial.Pronto) {
            estados.SaveableStateProvider("aplicativo") { conteudo({ erro = null; sobreManual = true }, ::abrirAtualizacao) }
        } else {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        }
        // A sobreposição ocupa a mesma janela aberta ou fechada; não anima a partir de tamanho zero.
        AnimatedContent(
            tela, Modifier.matchParentSize(), label = "apresentacao",
            transitionSpec = {
                when {
                    initialState == null -> trocaProfunda(abrindo = true)
                    targetState == null -> trocaProfunda(abrindo = false)
                    else -> (fadeIn(tween(Movimento.Media)) + slideInVertically(tween(Movimento.Longa, easing = Movimento.Entrada)) { it / 14 })
                        .togetherWith(fadeOut(tween(Movimento.Curta)) + slideOutVertically(tween(Movimento.Curta, easing = Movimento.Saida)) { it / 20 })
                }
            },
        ) { atual ->
            when (atual) {
                null -> Box(Modifier.fillMaxSize())
                TelaInicial.Recuperacao -> ExportarArquivosExistentes(biblioteca, sessoes) { leitura = null }
                TelaInicial.TermosObrigatorios, TelaInicial.TermosLeitura -> {
                    val documento = local.termos
                    TelaTermos(
                        documento, obrigatoria = atual == TelaInicial.TermosObrigatorios, gravando, erro,
                        aceitar = { if (documento != null) grava({ local.aceitar(documento) }) },
                        sair = if (atual == TelaInicial.TermosObrigatorios) sair else ({ leitura = null }),
                        recuperar = { leitura = Leitura.Recuperacao },
                    )
                }
                TelaInicial.Licencas -> TelaLicencas(local) { leitura = null }
                TelaInicial.Atualizacao -> TelaAtualizacao(
                    atualizacao, situacao, erro,
                    baixar = {
                        val novidade = atualizacao.novidade
                        if (novidade != null) {
                            erro = null
                            abrirOficial(atualizador.arquivo(novidade) ?: atualizador.pagina(novidade))
                            // Sem navegador, não se registra tentativa de abrir o pacote.
                            if (erro == null) {
                                if (novidade.apk != null) situacao = SituacaoAtualizacao.Baixando
                                escopo.launch(Dispatchers.IO) { if (novidade.apk != null) atualizador.baixar() else atualizador.adiar() }
                            }
                        }
                    },
                    abrirPagina = { atualizacao.novidade?.let { erro = null; abrirOficial(atualizador.pagina(it)) } },
                    adiar = {
                        val adia = situacao == SituacaoAtualizacao.Nova && atualizacao.novidade != null && !atualizacao.ignorada
                        fecharAtualizacao(if (adia) atualizador::adiar else null)
                    },
                    ignorar = { fecharAtualizacao(atualizador::ignorar) },
                    tentar = ::verificarVersao,
                )
                TelaInicial.Sobre -> key(sessao, sobreAutomatico) {
                    TelaSobre(
                        local, sobreAutomatico, oculta, gravando, erro,
                        abrirTermos = { leitura = Leitura.Termos },
                        abrirLicencas = { leitura = Leitura.Licencas },
                        abrirOficial = ::abrirOficial,
                        reativar = { grava({ local.salvarSobre(false) }) },
                        fechar = { ocultar ->
                            if (!gravando) {
                                if (ocultar) grava({ local.salvarSobre(true) }, ::fecharSobre)
                                else fecharSobre()
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Tela cheia de apresentação, no estilo do app: fundo do tema, barra de topo
 * opcional, conteúdo rolável limitado à largura de leitura e, se houver,
 * um rodapé fixo com as ações. Em áreas pequenas, as ações integram a rolagem.
 */
@Composable
internal fun TelaApresentacao(
    voltar: () -> Unit,
    titulo: String? = null,
    iconeVoltar: ImageVector? = Simbolo.Voltar,
    rolagem: ScrollState = rememberScrollState(),
    progresso: Boolean = false,
    rodape: (@Composable ColumnScope.() -> Unit)? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    BackHandler(onBack = voltar)
    Surface(Modifier.fillMaxSize(), color = cores.background) {
        // O rodapé vai até a borda de baixo (atrás da barra de navegação); o resto respeita as barras do sistema.
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            val compacto = rodape != null && (maxHeight < 360.dp * LocalDensity.current.fontScale.coerceAtLeast(1f) || maxWidth < 360.dp)
            Column(Modifier.fillMaxSize()) {
                if (titulo != null || iconeVoltar != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (iconeVoltar != null) {
                            IconButton(onClick = voltar) {
                                Icon(iconeVoltar, if (iconeVoltar == Simbolo.Voltar) "Voltar" else "Fechar")
                            }
                        } else Spacer(Modifier.width(12.dp))
                        if (titulo != null) {
                            Text(titulo, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                // Quanto já foi lido: uma linha fina sob a barra, que enche ao rolar.
                if (progresso) {
                    val fracao = if (rolagem.maxValue > 0) rolagem.value.toFloat() / rolagem.maxValue else 1f
                    val suave = progressoSuave(fracao, intervaloMs = 120)
                    LinearProgressIndicator(
                        progress = { suave }, modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = cores.primary, trackColor = cores.primary.copy(alpha = .12f), drawStopIndicator = {}, gapSize = 0.dp,
                    )
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .then(if (rodape == null || compacto) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().verticalScroll(rolagem)
                            .padding(horizontal = Margem).padding(top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        conteudo()
                        if (compacto && rodape != null) {
                            HorizontalDivider(color = cores.outlineVariant)
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = rodape)
                        }
                    }
                }
                if (rodape != null && !compacto) {
                    Surface(color = cores.surface, shadowElevation = 12.dp, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
                        Box(
                            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Column(
                                Modifier.widthIn(max = LarguraMaxima).fillMaxWidth().padding(horizontal = Margem, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp), content = rodape,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A marca num quadrado granada, como o ícone do app. */
@Composable
internal fun MarcaMediaFlow(tamanho: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(tamanho).clip(RoundedCornerShape(tamanho * .3f)).background(Granada),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Simbolo.Marca, null, Modifier.fillMaxSize(.58f), tint = Color.White)
    }
}

/** Cápsula de informação ("Versão 1.0", "≈ 4 min de leitura"). */
@Composable
internal fun Pilula(texto: String, icone: ImageVector? = null) {
    val cores = MaterialTheme.colorScheme
    Row(
        Modifier.clip(FormaCapsula).background(cores.surface).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icone != null) Icon(icone, null, Modifier.size(16.dp), tint = cores.primary)
        Text(texto, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant)
    }
}

/** Declaração marcável numa superfície própria, que ganha o tom da marca quando marcada. */
@Composable
private fun CaixaDeclaracao(texto: String, marcada: Boolean, habilitada: Boolean = true, mudar: (Boolean) -> Unit) {
    val cores = MaterialTheme.colorScheme
    val fundo by animateColorAsState(if (marcada) cores.primaryContainer else cores.surfaceVariant, tween(Movimento.Curta), label = "declaracao")
    Surface(
        checked = marcada, onCheckedChange = mudar, enabled = habilitada,
        shape = RoundedCornerShape(16.dp), color = fundo, modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.heightIn(min = AlvoMinimo).padding(start = 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = marcada, enabled = habilitada, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = if (marcada) cores.onPrimaryContainer else cores.onSurface)
        }
    }
}

/** O texto dos termos ("## " seção, "### " subseção, parágrafos), num cartão de leitura. */
@Composable
private fun TextoTermos(texto: String) {
    val cores = MaterialTheme.colorScheme
    Surface(color = cores.surface, shape = FormaCartao, modifier = Modifier.fillMaxWidth().focusable()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
            texto.split("\n\n").forEachIndexed { i, bloco ->
                when {
                    bloco.startsWith("## ") -> {
                        if (i > 0) {
                            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 20.dp), color = cores.outlineVariant)
                        }
                        Text(bloco.removePrefix("## "), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                    }
                    bloco.startsWith("### ") -> {
                        Text(
                            bloco.removePrefix("### "), Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = cores.primary,
                        )
                    }
                    else -> Text(
                        bloco, Modifier.padding(bottom = 8.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp), color = cores.onSurface,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelaTermos(
    termos: DocumentoTermos?, obrigatoria: Boolean, gravando: Boolean, erro: String?,
    aceitar: () -> Unit, sair: () -> Unit, recuperar: () -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    var marcada by rememberSaveable { mutableStateOf(false) }
    val rolagem = rememberScrollState()
    // Estimativa de leitura: 200 palavras por minuto.
    val minutos = remember(termos) { termos?.texto?.split(Regex("\\s+"))?.size?.let { (it / 200.0).roundToInt().coerceAtLeast(1) } }
    TelaApresentacao(
        voltar = { if (!gravando) sair() },
        titulo = if (obrigatoria) null else "Termos de uso e privacidade",
        iconeVoltar = if (obrigatoria) null else Simbolo.Voltar,
        rolagem = rolagem, progresso = termos != null,
        rodape = if (obrigatoria) ({
            if (termos != null) {
                CaixaDeclaracao(
                    "Li os Termos de Uso e as informações de privacidade, estou ciente das condições apresentadas e concordo em utilizar o MediaFlow de forma responsável.",
                    marcada, !gravando,
                ) { marcada = it }
            }
            if (erro != null) Text(erro, style = MaterialTheme.typography.bodySmall, color = cores.error)
            BotaoPrincipal(
                "Aceitar e continuar", Simbolo.Confirmado, aceitar,
                habilitado = marcada && termos != null, carregando = gravando,
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = sair, enabled = !gravando) { Text("Não aceitar", color = cores.onSurfaceVariant) }
                TextButton(onClick = recuperar, enabled = !gravando) {
                    Icon(Simbolo.Baixar, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exportar arquivos existentes")
                }
            }
        }) else null,
    ) {
        if (obrigatoria) {
            Spacer(Modifier.height(16.dp))
            MarcaMediaFlow(56.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Boas-vindas ao MediaFlow", style = MaterialTheme.typography.labelLarge, color = cores.primary)
                Text("Termos de uso e privacidade", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Antes de começar, leia as condições de uso e como o MediaFlow trata seus dados. Você pode reler tudo depois em Configurações › Sobre.",
                    style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant,
                )
            }
        }
        if (termos == null) {
            AvisoAcao("Os termos não puderam ser carregados. Reabra o MediaFlow ou exporte seus arquivos existentes.")
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pilula("Versão ${termos.versao}", Simbolo.Documento)
                minutos?.let { Pilula("≈ $it min de leitura") }
            }
            TextoTermos(termos.texto)
        }
    }
}

/** Linha de destaque do Sobre: ícone num disco tonal, título e explicação. */
@Composable
private fun Destaque(icone: ImageVector, titulo: String, texto: String) {
    val cores = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(40.dp).clip(FormaCapsula).background(cores.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icone, null, Modifier.size(20.dp), tint = cores.onPrimaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant)
        }
    }
}

/** Atalho de uma lista segmentada (termos, licenças, repositório). */
@Composable
private fun LinhaAtalho(icone: ImageVector, rotulo: String, externo: Boolean, primeiro: Boolean, ultimo: Boolean, habilitado: Boolean, aoClicar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    Surface(
        onClick = aoClicar, enabled = habilitado, shape = formaSegmento(primeiro, ultimo),
        color = cores.surface, modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icone, null, Modifier.size(22.dp), tint = cores.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(if (externo) Simbolo.AbrirFora else Simbolo.Avancar, null, Modifier.size(20.dp), tint = cores.onSurfaceVariant)
        }
    }
}

@Composable
private fun TelaSobre(
    local: ApresentacaoLocal, automatico: Boolean, oculta: Boolean, gravando: Boolean, erro: String?,
    abrirTermos: () -> Unit, abrirLicencas: () -> Unit, abrirOficial: (String) -> Unit,
    reativar: () -> Unit, fechar: (Boolean) -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    var ocultar by rememberSaveable { mutableStateOf(false) }
    TelaApresentacao(
        voltar = { fechar(false) },
        titulo = if (automatico) null else "Sobre",
        iconeVoltar = if (automatico) null else Icons.Outlined.Close,
        rodape = {
            if (automatico) CaixaDeclaracao("Não mostrar novamente", ocultar, !gravando) { ocultar = it }
            if (erro != null) Text(erro, style = MaterialTheme.typography.bodySmall, color = cores.error)
            BotaoPrincipal(if (automatico) "Continuar" else "Fechar", if (automatico) Simbolo.Avancar else Icons.Outlined.Close, { fechar(automatico && ocultar) }, carregando = gravando)
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MarcaMediaFlow(84.dp)
            Text("MediaFlow", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Pilula("Versão ${BuildConfig.VERSION_NAME}")
            Text(
                "Software independente de código aberto para gerenciar e processar vídeos e áudios no seu dispositivo.",
                style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Surface(color = cores.surface, shape = FormaCartao, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Destaque(Simbolo.Escudo, "Sem anúncios, contas ou telemetria",
                    "A distribuição oficial é gratuita e não cobra por funcionalidades.")
                HorizontalDivider(Modifier.padding(start = 54.dp), color = cores.outlineVariant)
                Destaque(Simbolo.Codigo, "Código aberto",
                    "O código próprio usa a licença MIT. Os componentes de terceiros mantêm suas respectivas licenças.")
                HorizontalDivider(Modifier.padding(start = 54.dp), color = cores.outlineVariant)
                Destaque(Simbolo.Camadas, "Independente",
                    "O MediaFlow é independente das plataformas de origem.")
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val repositorio = local.repositorio
            LinhaAtalho(Simbolo.Documento, "Termos e privacidade", false, primeiro = true, ultimo = false, !gravando, abrirTermos)
            LinhaAtalho(Simbolo.Info, "Licenças", false, primeiro = false, ultimo = repositorio == null, !gravando, abrirLicencas)
            if (repositorio != null) {
                LinhaAtalho(Simbolo.Codigo, "Código no GitHub", true, primeiro = false, ultimo = false, !gravando) { abrirOficial(repositorio) }
                LinhaAtalho(Simbolo.Info, "Relatar um problema", true, primeiro = false, ultimo = true, !gravando) { abrirOficial("$repositorio/issues") }
            }
        }
        // Apoio: voluntário, num cartão tonal que não compete com o botão principal.
        Surface(color = cores.primaryContainer, shape = FormaCartao, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Simbolo.Coracao, null, Modifier.size(22.dp), tint = cores.onPrimaryContainer)
                    Text("Apoie o desenvolvedor", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, color = cores.onPrimaryContainer)
                }
                Text(
                    "Se o MediaFlow é útil para você, considere apoiar sua manutenção e a criação de novos softwares gratuitos. O apoio é voluntário e todas as funcionalidades permanecem gratuitas.",
                    style = MaterialTheme.typography.bodyMedium, color = cores.onPrimaryContainer,
                )
                local.desenvolvedor?.let { url ->
                    FilledTonalButton(
                        onClick = { abrirOficial(url) }, enabled = !gravando, shape = FormaCapsula,
                        modifier = Modifier.padding(top = 4.dp).heightIn(min = AlvoMinimo),
                    ) {
                        Icon(Simbolo.Codigo, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("GitHub do desenvolvedor")
                    }
                }
                local.apoio?.let { url ->
                    Button(
                        onClick = { abrirOficial(url) }, enabled = !gravando, shape = FormaCapsula,
                        modifier = Modifier.padding(top = 4.dp).heightIn(min = AlvoMinimo),
                    ) {
                        Icon(Simbolo.Coracao, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Apoiar o desenvolvimento")
                    }
                }
            }
        }
        if (!automatico && oculta) {
            TextButton(onClick = reativar, enabled = !gravando, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Mostrar o Sobre na abertura")
            }
        }
    }
}

@Composable
private fun TelaLicencas(local: ApresentacaoLocal, voltar: () -> Unit) {
    val licencas = remember(local) {
        listOf("documentos/MediaFlow-MIT.txt", "licencas/TERCEIROS.txt").mapNotNull { caminho ->
            runCatching { local.lerAsset(caminho) }.getOrNull()
        }
    }
    TelaApresentacao(voltar, titulo = "Licenças") {
        licencas.forEach { texto ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = FormaCartao, modifier = Modifier.fillMaxWidth()) {
                Text(
                    texto, Modifier.padding(18.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, lineHeight = 18.sp),
                )
            }
        }
    }
}

@Composable
private fun ExportarArquivosExistentes(biblioteca: Biblioteca, sessoes: Sessoes, voltar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val midias by biblioteca.midias.collectAsStateWithLifecycle()
    val indisponiveis by biblioteca.indisponibilidade.collectAsStateWithLifecycle()
    val escopo = rememberCoroutineScope()
    var escolhida by rememberSaveable { mutableStateOf<String?>(null) }
    var mensagem by rememberSaveable { mutableStateOf<String?>(null) }
    var pagina by rememberSaveable { mutableIntStateOf(1) }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        sessoes.fluxoProprioConcluido()
        val destino = resultado.data?.data
        val item = midias.firstOrNull { it.id == escolhida }
        escolhida = null
        if (destino != null && item != null) escopo.launch {
            mensagem = try {
                biblioteca.exportar(item, destino)
                "Cópia salva na pasta escolhida."
            } catch (erro: ErroMidia) {
                erro.message ?: "Não foi possível salvar a cópia."
            } catch (_: IOException) {
                "Não foi possível salvar a cópia."
            }
        }
    }
    TelaApresentacao(voltar, titulo = "Exportar arquivos existentes") {
        val disponiveis = midias.filter { it.estado == Estado.Disponivel && it.id !in indisponiveis }
        Text(
            "Exporte uma cópia dos arquivos ainda acessíveis na biblioteca, sem precisar aceitar os termos. Para reconstruir registros de uma instalação anterior, após aceitar os termos, acesse Configurações › Biblioteca › Importar e exportar. Os arquivos compartilhados também podem ser acessados pelo gerenciador de arquivos.",
            style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant,
        )
        mensagem?.let { AvisoAcao(it, grave = false) }
        if (disponiveis.isEmpty()) {
            MensagemVazia("Nenhum arquivo acessível", "Não há registros acessíveis nesta instalação. Se você reinstalou o MediaFlow, use Importar e exportar nas configurações ou abra os arquivos compartilhados pelo gerenciador de arquivos.", Simbolo.Pasta)
        }
        val mostrados = disponiveis.take(pagina * 20)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            mostrados.forEachIndexed { i, midia ->
                Surface(
                    onClick = {
                        escolhida = midia.id
                        sessoes.abrindoFluxoProprio()
                        salvar.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = midia.mime
                            putExtra(Intent.EXTRA_TITLE, midia.nomeArquivo)
                        })
                    },
                    shape = formaSegmento(i == 0, i == mostrados.lastIndex), color = cores.surface, modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Miniatura(null, 0, midia.audio, Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(midia.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            Text(midia.formatoQualidade, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
                        }
                        Icon(Simbolo.Baixar, "Exportar ${midia.titulo}", tint = cores.primary)
                    }
                }
            }
        }
        if (disponiveis.size > pagina * 20) {
            TextButton(onClick = { pagina++ }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Mostrar mais", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
