package com.mediaflow.android.ui

import com.mediaflow.android.reproducao.LigacaoDoPlayer
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.mediaflow.android.armazenamento.ArmazenamentoNaoAutorizado
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.avisoPastaDownloads
import com.mediaflow.android.armazenamento.Destino
import com.mediaflow.android.armazenamento.lembrarControleNotificacoes
import com.mediaflow.android.armazenamento.lembrarPermissaoArmazenamento
import com.mediaflow.android.biblioteca.Aparencia
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.BibliotecaTela
import com.mediaflow.android.biblioteca.ConflitoDownload
import com.mediaflow.android.biblioteca.CorrespondenciaDownload
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.RecuperacaoEstado
import com.mediaflow.android.biblioteca.VinculoDownload
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ConsultaPlaylist
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.OrigemDivergente
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.escolherOpcaoInicial
import com.mediaflow.android.motor.origemDoLink
import com.mediaflow.android.reproducao.Miniplayer
import com.mediaflow.android.reproducao.PlayerExpandido
import com.mediaflow.android.reproducao.Reprodutor
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.sistema.pedeVersaoNova
import com.mediaflow.android.transferencias.ConsultaTela
import com.mediaflow.android.transferencias.PedidoTrecho
import com.mediaflow.android.transferencias.PlaylistTela
import com.mediaflow.android.transferencias.Transferencias
import com.mediaflow.android.transferencias.Trecho
import com.mediaflow.android.transferencias.avaliar
import com.mediaflow.android.transferencias.chaveEmDownloads
import com.mediaflow.android.transferencias.cobreTudo
import com.mediaflow.android.transferencias.podeRecortar
import com.mediaflow.android.transferencias.relogio

/** Por quanto tempo uma exclusão pode ser desfeita. */
private const val JanelaDesfazer = 7_000L

/** Quanto tempo um download concluído fica em Downloads, com a confirmação, antes de sair. */
private const val ExibicaoConcluido = 4_500L

/** Quanto tempo a tarefa recém-adicionada fica destacada em Downloads. */
private const val DestaqueChegada = 2_200L

private data class ConfirmacaoDownload(val consulta: Consulta, val opcao: Opcao, val trecho: Trecho?, val correspondencias: List<CorrespondenciaDownload>)

private enum class Acao(val titulo: String) {
    Cancelar("Cancelar download?"),
    Excluir("Excluir arquivo?"),
    Limpar("Limpar histórico?"),
    Detalhes("Informações da mídia"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Aplicativo(
    biblioteca: Biblioteca, sessoes: Sessoes, aparencia: Aparencia, pedido: Tela?,
    estadoRecuperacao: RecuperacaoEstado, reprodutor: Reprodutor,
    abrirSobre: () -> Unit, abrirAtualizacao: () -> Unit, tocarPedido: String?, tocarConsumido: () -> Unit,
    /** Link recebido pelo menu Compartilhar; vazio quando o texto não tinha nenhum. */
    linkPedido: String?, linkConsumido: () -> Unit, destinoConsumido: () -> Unit,
) {
    val contexto = LocalContext.current
    val cores = MaterialTheme.colorScheme
    val midias by biblioteca.midias.collectAsStateWithLifecycle()
    val organizacao by biblioteca.organizacao.collectAsStateWithLifecycle()
    val indisponibilidade by biblioteca.indisponibilidade.collectAsStateWithLifecycle()
    val pasta by biblioteca.pasta.collectAsStateWithLifecycle()
    val falhaGravacao by biblioteca.falhaGravacao.collectAsStateWithLifecycle()
    val atualizacao by biblioteca.atualizador.estado.collectAsStateWithLifecycle()
    val escopo = rememberCoroutineScope()
    val tato = lembrarTato()
    val avisos = remember { SnackbarHostState() }
    val filaAvisos = remember { Mutex() }
    var tela by rememberSaveable { mutableStateOf(Tela.Consultar) }
    var configuracoes by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(configuracoes) { if (!configuracoes) estadoRecuperacao.fechar() }
    var endereco by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var consulta by rememberSaveable { mutableStateOf<Consulta?>(null) }
    var opcao by rememberSaveable { mutableStateOf<Opcao?>(null) }
    val preferenciaVideo by biblioteca.preferenciaVideo.collectAsStateWithLifecycle()
    // Mídia inteira ou trecho: recomeça a cada consulta, com o fim na duração informada.
    var trecho by rememberSaveable(consulta) { mutableStateOf(PedidoTrecho.inicial(consulta?.duracao ?: 0)) }
    // Origem escolhida no seletor: sobrevive à recriação da atividade e fica gravada.
    var origem by rememberSaveable { mutableStateOf(biblioteca.origemPreferida()) }
    var playlist by rememberSaveable { mutableStateOf<ConsultaPlaylist?>(null) }
    // Playlist deixada de lado para ver as transferências: continua consultada, com a seleção que tinha.
    var playlistRecolhida by rememberSaveable { mutableStateOf(false) }
    var escolha by rememberSaveable { mutableStateOf<Resultado.Escolha?>(null) }
    var divergente by rememberSaveable { mutableStateOf<Origem?>(null) }
    var consultaJob by remember { mutableStateOf<Job?>(null) }
    var erroConsulta by rememberSaveable { mutableStateOf<String?>(null) }
    // Último resultado que saiu da tela (enviado à fila ou limpo): pode voltar sem nova consulta.
    var consultaAnterior by rememberSaveable { mutableStateOf<Consulta?>(null) }
    // Linha recém-chegada a Downloads, para a tela mostrar onde ela entrou.
    var chegada by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chegada) {
        if (chegada != null) {
            kotlinx.coroutines.delay(DestaqueChegada)
            chegada = null
        }
    }
    var confirmacaoDownload by remember { mutableStateOf<ConfirmacaoDownload?>(null) }
    // Música: o player é do ServicoMusica; aqui só um controlador enquanto a tela está visível.
    LifecycleStartEffect(reprodutor) {
        reprodutor.conectar()
        onStopOrDispose { reprodutor.desligar() }
    }
    val musica by reprodutor.estado.collectAsStateWithLifecycle()
    var playerAberto by rememberSaveable { mutableStateOf(false) }
    val playerVisivel = playerAberto && musica.ativa
    // Encerrada por fora (notificação, último arquivo excluído): a próxima música não abre o player de surpresa.
    var houveMusica by remember { mutableStateOf(false) }
    LaunchedEffect(musica.ativa, musica.ligada) {
        if (musica.ativa) houveMusica = true else if (houveMusica || musica.ligada) playerAberto = false
    }
    var alvo by rememberSaveable { mutableStateOf<String?>(null) }
    /** Itens da exclusão pedida (um, ou vários da seleção da biblioteca). */
    var alvos by rememberSaveable { mutableStateOf(listOf<String>()) }
    /** Excluídos à espera do "Desfazer": já fora da tela, arquivos ainda no lugar. */
    val ocultos = remember { mutableStateListOf<String>() }
    val salvosVisiveis by remember {
        derivedStateOf {
            val excluidos = ocultos.toHashSet()
            midias.filter { it.estado == Estado.Disponivel && it.id !in excluidos }
        }
    }
    var acao by rememberSaveable { mutableStateOf<Acao?>(null) }
    var exportando by rememberSaveable { mutableStateOf<String?>(null) }

    /** O aviso novo toma o lugar do anterior, em vez de esperar e chegar tarde; só o prazo de desfazer é respeitado. */
    suspend fun mostrar(aviso: Aviso): SnackbarResult {
        avisos.currentSnackbarData?.takeIf { (it.visuals as? Aviso)?.prazo == null }?.dismiss()
        return filaAvisos.withLock { avisos.showSnackbar(aviso) }
    }

    /** Algo não aconteceu ou precisa de explicação. */
    fun avisar(mensagem: String) {
        escopo.launch { mostrar(Aviso(mensagem, TipoAviso.Explicacao)) }
    }

    /** Deu certo, e nada na tela mostra isso. */
    fun confirmar(mensagem: String) {
        escopo.launch { mostrar(Aviso(mensagem, TipoAviso.Confirmacao)) }
    }

    // O que a própria tela já mostra: só o leitor de tela precisa ouvir.
    var anuncio by remember { mutableStateOf("") }
    fun anunciar(mensagem: String) { anuncio = mensagem }

    fun alterarOrganizacao(acao: () -> Unit): Boolean = try {
        acao()
        anunciar("Organização atualizada.")
        true
    } catch (erro: ErroMidia) {
        avisar(erro.message.orEmpty())
        false
    }

    /** O que foi pedido de fora (notificação, Compartilhar) precisa aparecer: nada do app fica na frente. */
    fun liberarATela() {
        configuracoes = false
        playerAberto = false
        confirmacaoDownload = null
        acao = null
        alvo = null
        alvos = emptyList()
    }

    LaunchedEffect(pedido) {
        if (pedido != null) {
            liberarATela()
            if (pedido == Tela.Biblioteca) tela = pedido else {
                tela = Tela.Consultar
                playlistRecolhida = playlist != null
            }
            destinoConsumido()
        }
    }
    // As abas têm Consultar como raiz. A playlist é uma tela interna da consulta.
    BackHandler(enabled = !configuracoes && !playerVisivel && (tela != Tela.Consultar || (playlist != null && !playlistRecolhida))) {
        if (tela != Tela.Consultar) tela = Tela.Consultar else playlist = null
    }
    // As duas abas são páginas lado a lado, presas ao dedo. [tela] manda; arrastar também a escolhe.
    val paginas = rememberPagerState(Destinos.indexOf(tela).coerceAtLeast(0)) { Destinos.size }
    var arrastou by remember { mutableStateOf(false) }
    // A página anda porque [tela] mudou. Qualquer outro movimento (dedo, foco do teclado, leitor de tela) é escolha da pessoa.
    var levando by remember { mutableStateOf(false) }
    LaunchedEffect(paginas) { paginas.interactionSource.interactions.collect { if (it is DragInteraction.Start) arrastou = true } }
    LaunchedEffect(tela) {
        val pagina = Destinos.indexOf(tela).coerceAtLeast(0)
        if (paginas.currentPage != pagina || paginas.currentPageOffsetFraction != 0f) {
            arrastou = false
            levando = true
            try {
                paginas.animateScrollToPage(pagina, animationSpec = Movimento.pagina())
                // A mola para a menos de um pixel do lugar, e a página vizinha apareceria como um risco na borda.
                if (paginas.currentPageOffsetFraction != 0f) paginas.scrollToPage(pagina)
            } finally { levando = false }
        }
    }
    val foco = LocalFocusManager.current
    // Outra tela por cima encerra a digitação: o teclado não fica sobre ela nem esconde a doca na volta.
    LaunchedEffect(playerVisivel, configuracoes) { if (playerVisivel || configuracoes) foco.clearFocus() }
    LaunchedEffect(paginas) {
        snapshotFlow { Triple(paginas.isScrollInProgress, paginas.currentPage, levando) }.collectLatest { (andando, pagina, levada) ->
            if (andando) { if (arrastou) foco.clearFocus() } else if (arrastou || (!levada && Destinos[pagina] != tela)) {
                // Entre soltar e deslizar há um instante parado: só vale a página em que ela assentar.
                delay(48)
                arrastou = false
                if (Destinos[pagina] != tela) { tato.marcar(); tela = Destinos[pagina] }
            }
        }
    }
    // Enquanto o dedo decide, título e ícones já seguem a página que está ganhando.
    val telaAVista by remember { derivedStateOf { if (paginas.isScrollInProgress || arrastou) Destinos[paginas.targetPage] else tela } }
    val passagemConfig = rememberPassagem(configuracoes)
    val passagemDoPlayer = rememberPassagem(playerVisivel)
    val ligacaoDoPlayer = remember { LigacaoDoPlayer(passagemDoPlayer, escopo) { playerAberto = it } }
    val larguraDaJanela = LocalWindowInfo.current.containerSize.width.coerceAtLeast(1).toFloat()
    PredictiveBackHandler(enabled = configuracoes && !playerVisivel) { progresso ->
        passagemConfig.acompanharVoltar({ configuracoes = false }) { seguir -> progresso.collect { seguir(it.progress) } }
    }

    // Armazenamento: os downloads vão para a pasta do MediaFlow (Download/MediaFlow). Só o Android 8 e 9 têm
    // uma permissão de armazenamento a pedir; a operação que motivou o pedido continua uma única vez se concedida.
    val armazenamento = lembrarPermissaoArmazenamento(sessoes)
    val notificacoes = lembrarControleNotificacoes(sessoes)
    var continuarApos by remember { mutableStateOf<(() -> Unit)?>(null) }
    // A janela do Android 8 e 9 é translúcida: ao fechá-la o app não passa por onStart, então o estado da
    // pasta (avisos das telas) é reavaliado aqui sempre que a permissão muda.
    LaunchedEffect(armazenamento.concedida) { biblioteca.revalidarAcessos() }
    LaunchedEffect(armazenamento.respostas) {
        val continuar = continuarApos ?: return@LaunchedEffect
        if (armazenamento.respostas == 0) return@LaunchedEffect
        continuarApos = null
        if (biblioteca.bloqueioAtual() == null) {
            tato.confirmar()
            continuar()
        } else {
            tato.recusar()
            avisar(ArmazenamentoNaoAutorizado)
        }
    }

    /** Resolve o motivo do bloqueio pelo caminho certo: a janela do Android ou a tela de Configurações. */
    fun resolverArmazenamento(bloqueio: Bloqueio?) {
        when {
            bloqueio == Bloqueio.SemPermissao && armazenamento.acao != null -> armazenamento.executar()
            bloqueio != null -> configuracoes = true
        }
    }

    /** Executa [acao] já, se a política permite; senão pede a permissão nativa (Android 8 e 9) e a executa depois, uma vez. */
    fun comArmazenamento(acao: () -> Unit) {
        when (val bloqueio = biblioteca.bloqueioAtual()) {
            null -> acao()
            Bloqueio.SemPermissao -> if (armazenamento.pedirAoSistema) {
                continuarApos = acao
                armazenamento.executar()
            } else {
                tato.recusar()
                avisar(ArmazenamentoNaoAutorizado)
            }
            else -> {
                tato.recusar()
                resolverArmazenamento(bloqueio)
            }
        }
    }

    // Abertura (uma vez por sessão em primeiro plano): só janelas do Android. Notificações no Android 13+;
    // armazenamento no Android 8 e 9. Rotação, troca de tema e a volta das configurações não são nova sessão.
    val sessao by sessoes.sessao.collectAsStateWithLifecycle()
    val inicializada by biblioteca.inicializada.collectAsStateWithLifecycle()
    val notificacoesAtuais by rememberUpdatedState(notificacoes)
    val armazenamentoAtual by rememberUpdatedState(armazenamento)
    // As janelas do Android esperam a abertura sair, para não aparecerem por cima dela.
    LaunchedEffect(sessao, inicializada, armazenamento.concedida) {
        if (!inicializada || sessao == 0) return@LaunchedEffect
        biblioteca.aguardarRecuperacao()
        biblioteca.despertarFila()
        // Os últimos baixados já aparecem na primeira tela: as capas não esperam a visita à biblioteca.
        biblioteca.prepararCapas()
        if (sessoes.configuracaoApresentada == sessao) return@LaunchedEffect
        sessoes.configuracaoApresentada = sessao
        when {
            notificacoesAtuais.pedirNaAbertura -> notificacoesAtuais.executar()
            armazenamentoAtual.pedirAoSistema && biblioteca.destinoConfigurado() == Destino.Projeto -> armazenamentoAtual.executar()
        }
    }

    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        val destino = resultado.data?.data
        val item = biblioteca.midias.value.firstOrNull { it.id == exportando && it.estado == Estado.Disponivel }
        exportando = null
        if (destino != null && item != null) escopo.launch {
            try {
                biblioteca.exportar(item, destino)
                confirmar("Cópia salva na pasta escolhida.")
            } catch (erro: CancellationException) {
                throw erro
            } catch (erro: ErroMidia) {
                avisar(erro.message ?: "Não foi possível salvar a cópia.")
            } catch (_: Exception) {
                avisar("Não foi possível salvar a cópia.")
            }
        }
    }

    /** Resultado de outro endereço ou de outra origem não vale mais; a consulta em andamento é cancelada. */
    fun descartarResultado() {
        confirmacaoDownload = null
        consultaJob?.cancel()
        consultaJob = null
        erroConsulta = null
        divergente = null
        consulta?.let { consultaAnterior = it }
        consulta = null
        opcao = null
        playlist = null
        playlistRecolhida = false
        escolha = null
    }

    /** Traz de volta um resultado encerrado nesta sessão, com a escolha inicial de sempre. */
    fun retomarConsulta(anterior: Consulta) {
        descartarResultado()
        endereco = TextFieldValue(anterior.origem)
        Origem.porId(anterior.idOrigem)?.let { origem = it; biblioteca.lembrarOrigem(it) }
        consulta = anterior
        opcao = escolherOpcaoInicial(anterior.opcoes, preferencia = biblioteca.preferenciaVideo.value)
    }

    /** A tarefa já foi gravada; só agora encerra a consulta e a mostra na lista. [antes]: tarefas que já existiam. */
    fun acompanharDownload(mensagem: String?, antes: Set<String>, naoAdicionados: Int = 0) {
        chegada = biblioteca.midias.value.firstOrNull { it.id !in antes }?.let(::chaveEmDownloads)
        descartarResultado()
        endereco = TextFieldValue()
        trecho = PedidoTrecho.inicial(0)
        // O que acabou de entrar já está à vista, na linha dele: não é mais algo a retomar.
        consultaAnterior = null
        tela = Tela.Consultar
        tato.confirmar()
        if (naoAdicionados > 0) mensagem?.let(::confirmar) else mensagem?.let(::anunciar)
    }

    /**
     * Mostra a tarefa de um pedido repetido. O que está andando aparece junto do
     * resultado consultado; uma tentativa encerrada só aparece sem ele, que
     * então fica guardado para voltar.
     */
    fun mostrarTransferencia(midia: Midia?) {
        if (consulta != null && midia != null && midia.estado != Estado.Pendente && !midia.estado.ativo) {
            descartarResultado()
            endereco = TextFieldValue()
        }
        tela = Tela.Consultar
        playlistRecolhida = playlist != null
        chegada = midia?.let(::chaveEmDownloads)
    }

    fun enviarDownload(atual: Consulta, formato: Opcao, recorte: Trecho?, confirmados: Set<String> = emptySet()) {
        if (tela != Tela.Consultar || configuracoes || consulta !== atual || opcao != formato) return
        val pedidoAtual = trecho.takeIf { podeRecortar(atual, formato) }?.avaliar(atual.duracao)
        if (pedidoAtual != null && !pedidoAtual.valida) return
        if (pedidoAtual?.trecho?.takeUnless { it.cobreTudo(atual.duracao) } != recorte) return
        try {
            val antes = biblioteca.midias.value.mapTo(HashSet()) { it.id }
            biblioteca.adicionar(atual, formato, recorte, confirmados)
            acompanharDownload(null, antes)
        } catch (conflito: ConflitoDownload) {
            confirmacaoDownload = ConfirmacaoDownload(atual, formato, recorte, conflito.correspondencias)
        } catch (erro: Exception) {
            tato.recusar()
            avisar((erro as? ErroMidia)?.message ?: "Não foi possível adicionar a mídia à fila.")
        }
    }

    fun editar(valor: TextFieldValue) {
        if (valor.text.length > 4_096) return
        val alterado = valor.text != endereco.text
        endereco = valor
        if (!alterado) return
        descartarResultado()
        val identificada = origemDoLink(valor.text)
        if (identificada != null) biblioteca.prepararConsulta()
        identificada?.takeIf { it != origem }?.let {
            origem = it
            biblioteca.lembrarOrigem(it)
        }
    }

    fun mudarOrigem(nova: Origem) {
        if (nova == origem) return
        origem = nova
        biblioteca.lembrarOrigem(nova)
        descartarResultado()
    }

    fun consultar(modo: String? = null) {
        if (endereco.text.isBlank() || consultaJob != null) return
        val entrada = endereco.text
        origemDoLink(entrada)?.takeIf { it != origem }?.let {
            origem = it
            biblioteca.lembrarOrigem(it)
        }
        val pedida = origem
        endereco = endereco.copy(selection = TextRange.Zero)
        descartarResultado()
        consultaJob = escopo.launch(start = CoroutineStart.LAZY) {
            try {
                val resultado = biblioteca.consultar(entrada, null, modo)
                currentCoroutineContext().ensureActive()
                // Trocar de origem ou de endereço cancela a consulta; esta guarda cobre uma
                // resposta já a caminho, que não pode restabelecer um resultado descartado.
                if (pedida != origem || entrada != endereco.text) return@launch
                when (resultado) {
                    is Resultado.Unica -> {
                        Origem.porId(resultado.consulta.idOrigem)?.let { origem = it; biblioteca.lembrarOrigem(it) }
                        consulta = resultado.consulta
                        opcao = escolherOpcaoInicial(resultado.consulta.opcoes, preferencia = biblioteca.preferenciaVideo.value)
                    }
                    is Resultado.Lista -> { playlistRecolhida = false; origem = Origem.YouTube; biblioteca.lembrarOrigem(origem); playlist = resultado.playlist }
                    is Resultado.Escolha -> { origem = Origem.YouTube; biblioteca.lembrarOrigem(origem); escolha = resultado }
                }
            } catch (erro: CancellationException) {
                throw erro
            } catch (erro: OrigemDivergente) {
                currentCoroutineContext().ensureActive()
                if (pedida != origem || entrada != endereco.text) return@launch
                divergente = erro.origem
                erroConsulta = erro.message
            } catch (erro: Exception) {
                currentCoroutineContext().ensureActive()
                if (pedida != origem || entrada != endereco.text) return@launch
                erroConsulta = if (erro is ErroMidia) erro.message else "Não foi possível consultar a mídia. Confira a conexão."
            } finally {
                if (consultaJob == currentCoroutineContext()[Job]) consultaJob = null
            }
        }
        consultaJob?.start()
    }

    // Compartilhar já é o pedido: o link entra no campo e a consulta começa. Baixar ainda depende da pessoa.
    LaunchedEffect(linkPedido, inicializada) {
        val link = linkPedido ?: return@LaunchedEffect
        if (!inicializada) return@LaunchedEffect
        linkConsumido()
        liberarATela()
        tela = Tela.Consultar
        if (link.isBlank()) {
            avisar("O texto compartilhado não tem um link HTTPS.")
            return@LaunchedEffect
        }
        val jaNaTela = link == endereco.text && (consulta != null || playlist != null || escolha != null)
        editar(TextFieldValue(link))
        if (jaNaTela) playlistRecolhida = false else consultar()
    }

    fun abrirAcao(nova: Acao, item: Midia? = null) {
        alvo = item?.id
        alvos = listOfNotNull(item?.id)
        acao = nova
    }

    /** O prazo começa quando o aviso é apresentado; cancelar a tela preserva os arquivos. */
    fun excluirComDesfazer(ids: List<String>) {
        val novos = ids.distinct().filterNot { it in ocultos }
        if (novos.isEmpty()) return
        ocultos.addAll(novos)
        escopo.launch {
            try {
                val expirou = filaAvisos.withLock {
                    kotlinx.coroutines.withTimeoutOrNull(JanelaDesfazer) {
                        val unica = biblioteca.midias.value.firstOrNull { it.id == novos.first() }
                        avisos.showSnackbar(Aviso(
                            if (novos.size == 1) unica?.titulo.orEmpty() else "${novos.size} itens saem da biblioteca", TipoAviso.Confirmacao,
                            titulo = if (unica?.vinculoRecuperado == true && novos.size == 1) "Removendo vínculo" else "Excluindo",
                            midia = unica, prazo = JanelaDesfazer, actionLabel = "Desfazer", duration = SnackbarDuration.Indefinite,
                        ))
                    } == null
                }
                if (expirou) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        try {
                            val (_, falhas) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { biblioteca.removerVarios(novos) }
                            if (falhas > 0) avisar(
                                if (falhas == 1) "Um arquivo saiu da biblioteca, mas não pôde ser apagado da pasta (sem acesso ou já removido)."
                                else "$falhas arquivos saíram da biblioteca, mas não puderam ser apagados da pasta."
                            )
                        } catch (erro: ErroMidia) {
                            avisar(erro.message.orEmpty())
                        }
                    }
                }
            } finally {
                ocultos.removeAll(novos)
            }
        }
    }

    /** Exclusões individuais e em lote permitem desfazer; o lote exige confirmação prévia. */
    fun pedirExclusao(itens: List<Midia>) {
        if (itens.isEmpty()) return
        if (itens.size == 1 && musica.fila.none { it.id == itens.first().id }) {
            excluirComDesfazer(itens.map { it.id })
            return
        }
        alvo = itens.first().id
        alvos = itens.map { it.id }
        acao = Acao.Excluir
    }

    fun abrirExterno(item: Midia) = abrirMidiaExterna(contexto, biblioteca, item, ::avisar)

    fun abrirLocal(item: Midia?) = abrirPastaExterna(contexto, biblioteca, sessoes, pasta, item, ::avisar)

    fun compartilhar(itens: List<Midia>) = compartilharMidias(contexto, biblioteca, itens, ::avisar)

    /** Áudio toca no player do app; vídeo abre no player do aparelho. */
    fun reproduzir(item: Midia) {
        if (item.audio && biblioteca.acessivel(item)) {
            reprodutor.tocar(listOf(item))
            playerAberto = true
        } else abrirExterno(item)
    }

    // Confirmação tátil e visual de conclusão. Playlists notificam apenas ao concluir o grupo.
    val concluidos = remember { mutableStateMapOf<String, Long>() }
    val transferenciasAVista by rememberUpdatedState(tela == Tela.Consultar && !configuracoes && consulta == null && (playlist == null || playlistRecolhida))
    val ciclo = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(biblioteca) {
        var andamento: Set<String>? = null
        biblioteca.midias.collect { lista ->
            val agora = lista.filter { it.estado == Estado.Pendente || it.estado.ativo }.mapTo(HashSet()) { it.id }
            val antes = andamento
            andamento = agora
            if (antes == null) return@collect
            val prontos = lista.filter { it.id in antes && it.estado == Estado.Disponivel }
            if (prontos.isEmpty()) return@collect
            val instante = android.os.SystemClock.uptimeMillis()
            prontos.forEach { pronto ->
                concluidos[pronto.id] = instante
                launch {
                    kotlinx.coroutines.delay(ExibicaoConcluido)
                    if (concluidos[pronto.id] == instante) concluidos.remove(pronto.id)
                }
            }
            val visivel = ciclo.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            if (visivel) tato.confirmar()
            if (transferenciasAVista || !visivel) return@collect
            val avulso = prontos.lastOrNull { it.grupo.isBlank() }
            val playlist = prontos.map { it.grupo }.filter { it.isNotBlank() }.distinct()
                .firstOrNull { grupo -> lista.filter { it.grupo == grupo }.none { it.estado == Estado.Pendente || it.estado.ativo } }
            val aviso = when {
                avulso != null -> Aviso(avulso.titulo, TipoAviso.Confirmacao, "Download concluído", avulso, actionLabel = if (avulso.audio) "Tocar" else "Reproduzir")
                playlist != null -> lista.filter { it.grupo == playlist }.let { itens ->
                    Aviso(
                        "${itens.first().grupoTitulo.ifBlank { "Playlist" }}, ${itens.count { it.estado == Estado.Disponivel }} de ${itens.size}",
                        TipoAviso.Confirmacao, "Playlist concluída", itens.first(), actionLabel = "Ver",
                    )
                }
                else -> return@collect
            }
            escopo.launch {
                val resposta = mostrar(aviso)
                if (resposta == SnackbarResult.ActionPerformed) {
                    if (avulso != null) biblioteca.midias.value.firstOrNull { it.id == avulso.id }?.let(::reproduzir)
                    else tela = Tela.Biblioteca
                }
            }
        }
    }

    // "Novo" na Biblioteca: concluídos desde a última vez que ela foi aberta. A marca anda ao entrar e ao
    // sair dela; a lista usa o instante da entrada, para os pontos ficarem durante a visita.
    var vistoBiblioteca by remember { mutableLongStateOf(biblioteca.ultimaVisitaBiblioteca()) }
    var novosDesde by rememberSaveable { mutableLongStateOf(vistoBiblioteca) }
    var telaAnterior by remember { mutableStateOf(tela) }
    LaunchedEffect(tela) {
        if (tela == Tela.Biblioteca && telaAnterior != Tela.Biblioteca) novosDesde = vistoBiblioteca
        if (tela == Tela.Biblioteca || telaAnterior == Tela.Biblioteca) {
            vistoBiblioteca = System.currentTimeMillis()
            biblioteca.marcarVisitaBiblioteca(vistoBiblioteca)
        }
        if (tela == Tela.Biblioteca) biblioteca.prepararCapas()
        telaAnterior = tela
    }
    val novosNaBiblioteca = if (tela == Tela.Biblioteca) 0
        else midias.count { it.estado == Estado.Disponivel && it.concluido > vistoBiblioteca && it.id !in ocultos }
    // Miniatura gerada depois: a função de imagem muda e as linhas buscam a imagem de novo.
    val versaoMiniaturas by biblioteca.miniaturasGeradas.collectAsStateWithLifecycle()
    val imagemDe = remember(versaoMiniaturas) { { m: Midia -> biblioteca.imagem(m) } }
    // "Tocar"/"Reproduzir" na notificação de concluído.
    LaunchedEffect(tocarPedido, inicializada) {
        val id = tocarPedido ?: return@LaunchedEffect
        if (!inicializada) return@LaunchedEffect
        tocarConsumido()
        liberarATela()
        biblioteca.midias.value.firstOrNull { it.id == id && it.estado == Estado.Disponivel }?.let(::reproduzir)
            ?: avisar("Este arquivo não está mais na biblioteca.")
    }
    fun avisarFila(n: Int, aSeguir: Boolean) = confirmar(
        when {
            aSeguir && n == 1 -> "Toca a seguir."
            aSeguir -> "$n faixas tocam a seguir."
            n == 1 -> "Adicionada à fila de reprodução."
            else -> "$n faixas adicionadas à fila de reprodução."
        }
    )

    val capaDaFaixa: @Composable (String?) -> Any? = { id -> midias.firstOrNull { it.id == id }?.let { imagemDaLinha(it, imagemDe) } }
    val consultaAtual = consulta
    val opcaoAtual = opcao
    // Teclado aberto: a navegação inferior e o miniplayer saem de cena (a música
    // continua) e o conteúdo recebe o recuo do teclado pelos WindowInsets.
    // Só conta o teclado que toma a parte de baixo da tela. Antes de a janela informar as medidas, o Compose já o dá
    // como visível; e, com teclado físico, o Android mostra só uma barrinha flutuante.
    val medidaDoTeclado = WindowInsets.ime
    val medidaDaBarra = WindowInsets.navigationBars
    val densidadeDaTela = LocalDensity.current
    val tecladoOcupa by remember(medidaDoTeclado, medidaDaBarra, densidadeDaTela) {
        derivedStateOf { medidaDoTeclado.getBottom(densidadeDaTela) - medidaDaBarra.getBottom(densidadeDaTela) > with(densidadeDaTela) { 80.dp.roundToPx() } }
    }
    val tecladoAberto = WindowInsets.isImeVisible && tecladoOcupa
    // Tablet, dobrável aberto ou celular deitado: navegação ao lado e mais colunas na biblioteca.
    val largo = tamanhoDaJanela().width >= 600.dp
    val larguraConteudo = when {
        !largo -> LarguraMaxima
        telaAVista == Tela.Biblioteca -> 1080.dp
        else -> 760.dp
    }
    // Toda tela abre no painel vermelho; em Baixar, ele assume a cor da capa quando existe uma mídia.
    val comMidia = consulta != null && (playlist == null || playlistRecolhida)
    val tomDaMidia = tomDaCapa(consulta?.miniatura?.ifBlank { null })
    val corDeBaixar = animateColorAsState(if (comMidia) tomDaMidia else VermelhoMarca, tween(Movimento.Longa), label = "painel")
    val posicaoDaPagina = remember(paginas) { { paginas.currentPage + paginas.currentPageOffsetFraction } }
    val voltaAoTopo = remember { VoltaAoTopo() }
    fun escolherAba(destino: Tela) {
        if (destino == telaAVista) { voltaAoTopo.pedir(destino); return }
        // O toque vale mais que um deslize ainda em curso, também quando desiste dele.
        arrastou = false
        if (tela != destino) tela = destino
        else escopo.launch { paginas.animateScrollToPage(Destinos.indexOf(destino), animationSpec = Movimento.pagina()) }
    }
    CompositionLocalProvider(LocalVoltaAoTopo provides voltaAoTopo) {
    Box(Modifier.fillMaxSize().preferredFrameRate(FrameRateCategory.High)) {
    Row(
        Modifier.fillMaxSize().graphicsLayer {
            // Debaixo de Configurações, a tela recua um pouco e escurece: continua lá.
            translationX = -passagemConfig.fracao * size.width * .22f
        }.semFoco(configuracoes || playerVisivel).foraDaLeitura(coberta = configuracoes || playerVisivel)
            .drawWithContent { drawContent(); if (passagemConfig.fracao > 0f) drawRect(Color.Black, alpha = passagemConfig.fracao * .28f) }
            .background(cores.background),
    ) {
    if (largo) TrilhoLateral(telaAVista, novosNaBiblioteca, ::escolherAba)
    Scaffold(
        Modifier.weight(1f).then(if (largo) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier),
        containerColor = cores.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        // Com Configurações por cima, o aviso aparece nela.
        snackbarHost = { if (!configuracoes) SnackbarHost(avisos) { CartaoAviso(it, imagemDe) } },
        bottomBar = {
            // Navegação e miniplayer descem com o teclado e voltam do mesmo jeito.
            AnimatedVisibility(
                !tecladoAberto,
                enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada), expandFrom = Alignment.Top) + fadeIn(tween(Movimento.Media)),
                exit = shrinkVertically(tween(Movimento.Curta, easing = Movimento.Saida), shrinkTowards = Alignment.Top) + fadeOut(tween(Movimento.Curta)),
            ) {
                Column {
                    Doca(telaAVista, posicaoDaPagina, novosNaBiblioteca, ::escolherAba, musica.ativa, {
                        // O miniplayer guarda a última faixa enquanto sai, para não sumir vazio.
                        var ultima by remember { mutableStateOf(musica) }
                        if (musica.ativa) ultima = musica
                        AnimatedVisibility(
                            musica.ativa,
                            enter = slideInVertically(tween(Movimento.Media, easing = Movimento.Entrada)) { it } + fadeIn(tween(Movimento.Media)) +
                                expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)),
                            exit = slideOutVertically(tween(Movimento.Curta, easing = Movimento.Saida)) { it } + fadeOut(tween(Movimento.Curta)) +
                                shrinkVertically(tween(Movimento.Media, easing = Movimento.Saida)),
                        ) { Miniplayer(reprodutor, ultima, capaDaFaixa(ultima.atual?.id), ligacaoDoPlayer) { playerAberto = true } }
                    }, if (tela == Tela.Consultar && consultaAtual != null && opcaoAtual != null) {
                        val recorteEscolhido = trecho.takeIf { podeRecortar(consultaAtual, opcaoAtual) }?.avaliar(consultaAtual.duracao)?.trecho
                            ?.takeUnless { it.cobreTudo(consultaAtual.duracao) }
                        AcaoBaixar(if (opcaoAtual.audio) "Baixar áudio" else "Baixar vídeo", resumoDaEscolha(opcaoAtual, recorteEscolhido)) {
                            comArmazenamento {
                                // Um toque antigo ou autorização tardia não envia outra consulta nem troca a tela atual.
                                if (tela != Tela.Consultar || configuracoes || consulta !== consultaAtual || opcao != opcaoAtual) return@comArmazenamento
                                val avaliacao = trecho.takeIf { podeRecortar(consultaAtual, opcaoAtual) }?.avaliar(consultaAtual.duracao)
                                if (avaliacao != null && !avaliacao.valida) {
                                    tato.recusar()
                                    avisar("Corrija o trecho: ${avaliacao.erroInicio ?: avaliacao.erroFim}")
                                } else {
                                    val recorte = avaliacao?.trecho?.takeUnless { it.cobreTudo(consultaAtual.duracao) }
                                    enviarDownload(consultaAtual, opcaoAtual, recorte)
                                }
                            }
                        }
                    } else null, comAbas = !largo)
                }
            }
        },
    ) { entrada ->
        // As listas passam por baixo da doca; as telas com rodapé próprio terminam acima dela.
        val folga = entrada.calculateBottomPadding()
        val acimaDaDoca = Modifier.padding(bottom = folga).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
        Box(
            Modifier.fillMaxSize().padding(
                start = entrada.calculateStartPadding(LocalLayoutDirection.current), end = entrada.calculateEndPadding(LocalLayoutDirection.current),
            ).consumeWindowInsets(entrada),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Cada tela centraliza o próprio conteúdo, para o painel ir de borda a borda.
            Anuncio(anuncio)
            // Avisos gerais: parte do topo da página, logo abaixo da primeira linha.
            val avisosGerais: @Composable (Tela) -> Unit = { pagina ->
                MaterialTheme(colorScheme = cores, typography = MaterialTheme.typography) { Column(Modifier.fillMaxWidth()) {
                falhaGravacao?.let { AvisoGravacao(it) }
                // Versão nova conhecida: aviso discreto; volta, mesmo adiado, quando uma falha pede uma versão mais nova.
                val falhaAntiga = pedeVersaoNova(erroConsulta) || midias.any { it.estado == Estado.Falhou && pedeVersaoNova(it.erro) }
                atualizacao.novidade?.takeIf { (atualizacao.mostrar || falhaAntiga) }?.let {
                    AvisoAcao(
                        if (falhaAntiga) "A falha pode ser da versão antiga. O MediaFlow ${it.versao} está disponível." else "MediaFlow ${it.versao} disponível.",
                        Modifier.padding(horizontal = Margem, vertical = 4.dp), acao = "Ver novidades", grave = false, aoAgir = abrirAtualizacao,
                    )
                }
                // A pasta de downloads escolhida ficou inacessível: os downloads esperam e nada volta sozinho para a pasta padrão.
                val bloqueio = pasta.bloqueio
                val resultadoComAviso = pagina == Tela.Consultar && consulta != null && playlist == null
                if (inicializada && pagina != Tela.Biblioteca && !resultadoComAviso) {
                    bloqueio.avisoPastaDownloads?.let { mensagem ->
                        AvisoPasta(mensagem, midias.any { it.estado == Estado.Pendente }) { resolverArmazenamento(bloqueio) }
                    }
                }
                } }
            }
            val abrirConfiguracoes = { configuracoes = true }
            val topoDeBaixar: @Composable () -> Unit = { TopoDeBaixar(comMarca = !largo, abrirConfiguracoes); avisosGerais(Tela.Consultar) }
            val topoDaBiblioteca: @Composable () -> Unit = {
                TopoDaBiblioteca(
                    aoImportar = { configuracoes = true; estadoRecuperacao.abrir(biblioteca, sessoes, daBiblioteca = true) },
                    aoAbrirPasta = { abrirLocal(null) }, abrirConfiguracoes,
                )
                avisosGerais(Tela.Biblioteca)
            }
                // A outra aba fica pronta assim que a abertura termina: trocar não espera a tela ser montada.
                var vizinhaPronta by remember { mutableStateOf(false) }
                LaunchedEffect(inicializada) { if (inicializada) { delay(700); vizinhaPronta = true } }
                // O teclado físico entra sempre na página à vista; a outra está montada, mas escondida.
                val focoDaPagina = remember { Destinos.map { FocusRequester() } }
                HorizontalPager(
                    paginas, Modifier.fillMaxSize().focusProperties { onEnter = { focoDaPagina[Destinos.indexOf(telaAVista)].requestFocus() } }.focusGroup(), beyondViewportPageCount = if (vizinhaPronta) 1 else 0, key = { Destinos[it].name },
                    flingBehavior = PagerDefaults.flingBehavior(paginas, snapAnimationSpec = Movimento.pagina()),
                ) { pagina ->
                    val alvo = Destinos[pagina]
                    CompositionLocalProvider(LocalFolga provides folga, LocalLugaresFirmes provides vizinhaPronta, LocalLargura provides if (!largo) LarguraMaxima else if (alvo == Tela.Biblioteca) 1080.dp else 760.dp) { Box(Modifier.fillMaxSize().focusRequester(focoDaPagina[pagina]).semFoco(alvo != telaAVista).imePadding(), contentAlignment = Alignment.TopCenter) { when (alvo) {
                        Tela.Consultar, Tela.Downloads -> playlist?.takeUnless { playlistRecolhida }?.let { atual ->
                            Box(acimaDaDoca) { PlaylistTela(
                                atual, biblioteca::existentes,
                                { itens, politica, confirmados ->
                                    comArmazenamento {
                                        if (tela != Tela.Consultar || configuracoes || playlist !== atual) return@comArmazenamento
                                        try {
                                            val antes = biblioteca.midias.value.mapTo(HashSet()) { it.id }
                                            val (criadas, puladas) = biblioteca.adicionarPlaylist(atual, itens, politica, confirmados)
                                            if (criadas == 0) avisar("Nenhum novo download: os vídeos selecionados já têm registro ou estão na fila.")
                                            else acompanharDownload(
                                                "$criadas ${if (criadas == 1) "vídeo adicionado" else "vídeos adicionados"} à fila" +
                                                    if (puladas > 0) " ($puladas não adicionados)." else ".",
                                                antes, puladas,
                                            )
                                        } catch (erro: ErroMidia) {
                                            avisar(erro.message.orEmpty())
                                        }
                                    }
                                },
                                { playlist = null },
                                motorPronto = true,
                                limiteInicial = preferenciaVideo.limitePlaylist,
                            topo = topoDeBaixar, ativa = telaAVista != Tela.Biblioteca,
                        ) }
                        } ?: ConsultaTela(
                            origem, { nova -> mudarOrigem(nova) }, divergente, escolha, { modo -> consultar(modo) },
                            endereco, ::editar, {
                                val clipboard = contexto.getSystemService(ClipboardManager::class.java)
                                val clip = clipboard.primaryClip
                                val texto = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
                                if (texto.isNullOrBlank()) avisar("A área de transferência não contém um link.")
                                else editar(TextFieldValue(texto.take(4_096)))
                            }, { consultar() }, { descartarResultado(); erroConsulta = null; anunciar("Consulta cancelada.") }, consultaJob != null, erroConsulta, consulta, opcao,
                            { opcao = it }, trecho, { trecho = it },
                            pasta.bloqueio.takeIf { inicializada }, { resolverArmazenamento(pasta.bloqueio) },
                            preferencia = preferenciaVideo,
                            anterior = consultaAnterior, aoRetomar = ::retomarConsulta,
                            playlistAnterior = playlist?.titulo, aoRetomarPlaylist = { playlistRecolhida = false },
                            painel = { corDeBaixar.value }, aoAbrirPlataforma = { abrirPlataforma(contexto, sessoes, it, ::avisar) },
                            transferencias = Transferencias(
                                midias.filter { it.id !in ocultos },
                                imagemDe,
                                { abrirAcao(Acao.Cancelar, it) },
                                { abrirAcao(Acao.Detalhes, it) },
                                { item ->
                                    comArmazenamento {
                                        try {
                                            biblioteca.repetir(item.id)
                                        } catch (erro: ErroMidia) {
                                            avisar(erro.message.orEmpty())
                                        }
                                    }
                                },
                                { pedirExclusao(listOf(it)) },
                                { abrirAcao(Acao.Limpar) },
                                { grupo ->
                                    try { biblioteca.cancelarGrupo(grupo) } catch (erro: ErroMidia) { avisar(erro.message.orEmpty()) }
                                },
                                { grupo ->
                                    comArmazenamento {
                                        try {
                                            val n = biblioteca.repetirFalhasGrupo(grupo)
                                            if (n > 0) anunciar("$n tarefas devolvidas à fila.") else avisar("Nenhuma nova tentativa disponível; confira os pedidos que já estão na fila.")
                                        } catch (erro: ErroMidia) { avisar(erro.message.orEmpty()) }
                                    }
                                },
                                { grupo ->
                                    try {
                                        val n = biblioteca.descartarGrupo(grupo)
                                        if (n > 0) anunciar("$n tarefas removidas dos downloads.") else avisar("Nenhuma tarefa pode ser removida agora.")
                                    } catch (erro: ErroMidia) { avisar(erro.message.orEmpty()) }
                                },
                                pasta.bloqueio.takeIf { inicializada }, { resolverArmazenamento(pasta.bloqueio) },
                                notificacoes.acao, notificacoes.executar,
                                concluidos.keys.toSet(), ::reproduzir,
                                chegada = chegada,
                                recentes = remember(salvosVisiveis) { salvosVisiveis.sortedByDescending { it.concluido }.take(3) },
                                aoVerBiblioteca = { tela = Tela.Biblioteca },
                            ),
                            topo = topoDeBaixar, ativa = telaAVista != Tela.Biblioteca,
                        )
                        Tela.Biblioteca -> BibliotecaTela(
                            salvosVisiveis,
                            imagemDe, indisponibilidade, musica.atual?.id, musica.tocando, { tela = Tela.Consultar },
                            ::abrirExterno,
                            { lista, inicio, acompanhar ->
                                foco.clearFocus()
                                if (lista.isNotEmpty()) {
                                    reprodutor.tocar(lista, inicio, acompanhar)
                                    playerAberto = lista.size == 1
                                }
                            },
                            reprodutor::alternar,
                            ::compartilhar,
                            { abrirAcao(Acao.Detalhes, it) },
                            {
                                exportando = it.id
                                exportar.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = it.mime
                                    putExtra(Intent.EXTRA_TITLE, it.nomeArquivo)
                                })
                            },
                            ::pedirExclusao,
                            ::abrirLocal,
                            aoImportar = {
                                configuracoes = true
                                estadoRecuperacao.abrir(biblioteca, sessoes, daBiblioteca = true)
                            },
                            filaAtiva = musica.ativa,
                            aoTocarASeguir = { lista -> if (lista.isNotEmpty()) { reprodutor.tocarASeguir(lista); avisarFila(lista.size, true) } },
                            aoAdicionarAFila = { lista -> if (lista.isNotEmpty()) { reprodutor.adicionarAFila(lista); avisarFila(lista.size, false) } },
                            novosDesde = novosDesde,
                            organizacao = organizacao,
                            aoCriarColecao = { ids, nome -> alterarOrganizacao { biblioteca.criarColecao(ids, nome) } },
                            aoMoverColecao = { ids, destino -> alterarOrganizacao { biblioteca.moverColecao(ids, destino) } },
                            aoRenomearColecao = { id, nome -> alterarOrganizacao { biblioteca.renomearColecao(id, nome) } },
                            aoDesagruparColecao = { id -> alterarOrganizacao { biblioteca.desagruparColecao(id) } },
                            navegacaoAtiva = tela == Tela.Biblioteca && !configuracoes && !playerVisivel,
                            topo = topoDaBiblioteca, ativa = telaAVista == Tela.Biblioteca,
                        )
                    } } }
                }
        }
    }
    }
    // Configurações desliza por cima de tudo e segue o dedo de volta; a tela de baixo é a de verdade.
    if (configuracoes || !passagemConfig.fechada) Surface(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = (1f - passagemConfig.fracao) * size.width
            shadowElevation = if (passagemConfig.parada) 0f else 16.dp.toPx()
        }.draggable(
            rememberDraggableState { delta -> escopo.launch { passagemConfig.mover(-delta / larguraDaJanela) } }, Orientation.Horizontal,
            onDragStopped = { velocidade ->
                val abrir = passagemConfig.decidir(aberta = true, velocidade = -velocidade / larguraDaJanela)
                if (!abrir) configuracoes = false
                passagemConfig.levar(abrir, -velocidade / larguraDaJanela)
            },
        ),
        color = cores.background,
    ) {
        // A tela inteira já está em movimento: as peças vêm prontas dentro dela.
        CompositionLocalProvider(LocalLargura provides LarguraMaxima, LocalChegadaDasPecas provides false) {
            Box(Modifier.fillMaxSize()) {
                ConfiguracoesTela(
                            aoVoltar = { configuracoes = false }, ativa = configuracoes, aoConfirmar = ::confirmar, biblioteca, sessoes, aparencia, notificacoes, armazenamento, abrirSobre, abrirAtualizacao,
                            estadoRecuperacao = estadoRecuperacao,
                            aoRecuperar = { total ->
                                configuracoes = false
                                tela = Tela.Biblioteca
                                confirmar("$total ${if (total == 1) "mídia vinculada" else "mídias vinculadas"} à biblioteca.")
                            }, antesDeTransferir = { reprodutor.encerrar() },
                            voltarDaImportacao = { configuracoes = false },
                        )
                if (configuracoes) SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) { CartaoAviso(it, imagemDe) }
            }
        }
    }
    }
    }
    // Miniplayer e player são a mesma peça: abrir, fechar e arrastar andam pelo mesmo caminho.
    var ultimaNoPlayer by remember { mutableStateOf(musica) }
    if (musica.ativa) ultimaNoPlayer = musica
    if (playerVisivel || !ligacaoDoPlayer.passagem.fechada) {
        PlayerExpandido(
            reprodutor, ultimaNoPlayer, capaDaFaixa(ultimaNoPlayer.atual?.id), { capaDaFaixa(it) }, ligacaoDoPlayer, navegacaoAtiva = playerVisivel,
        ) { playerAberto = false }
    }

    confirmacaoDownload?.let { pedido ->
        val correspondencias = pedido.correspondencias
        FolhaDeRepetida(
            correspondencias, pedido.opcao.audio, imagemDe, { organizacao.colecao(it)?.nome },
            aoFechar = { confirmacaoDownload = null },
            aoVer = { destino -> if (destino == null) tela = Tela.Biblioteca else mostrarTransferencia(destino) },
            aoBaixar = {
                comArmazenamento {
                    enviarDownload(pedido.consulta, pedido.opcao, pedido.trecho, correspondencias.mapTo(mutableSetOf()) { it.midia.id })
                }
            },
        )
    }

    val pendente = acao
    val item = midias.firstOrNull { it.id == alvo }
    // Ignora itens removidos durante a seleção.
    val varios = if (pendente == Acao.Excluir) midias.filter { it.id in alvos } else emptyList()
    if (pendente != null && (pendente == Acao.Limpar || item != null || varios.isNotEmpty())) {
        val fechar = { acao = null; alvo = null; alvos = emptyList() }
        fun agir(executar: () -> Unit) = try { executar() } catch (erro: ErroMidia) { avisar(erro.message.orEmpty()) }
        when (pendente) {
            Acao.Detalhes -> item?.let { midia ->
                Folha(fechar) { DetalhesMidia(midia, imagemDaLinha(midia, imagemDe), biblioteca.descreverLocal(midia), indisponibilidade[midia.id]) }
            }
            Acao.Limpar -> FolhaDeConfirmacao(
                "Limpar o histórico?", "Saem da lista os downloads cancelados, interrompidos e com falha. Nenhum arquivo é apagado.",
                "Limpar histórico", Simbolo.Excluir, fechar,
            ) { agir { biblioteca.limparHistorico() } }
            Acao.Cancelar -> item?.let { midia ->
                FolhaDeConfirmacao(
                    "Cancelar este download?", "O que já foi baixado dele é descartado.", "Cancelar download", Simbolo.Fechar, fechar, "Continuar baixando",
                    { MidiaDaFolha(midia, imagemDe, midia.formatoQualidade) },
                ) { agir { biblioteca.cancelar(midia.id) } }
            }
            Acao.Excluir -> {
                val itens = varios.ifEmpty { listOfNotNull(item) }
                val vinculos = itens.count { it.vinculoRecuperado }
                val arquivos = itens.size - vinculos
                val um = itens.singleOrNull()
                FolhaDeConfirmacao(
                    when {
                        um?.vinculoRecuperado == true -> "Remover da biblioteca?"
                        um != null -> if (um.audio) "Excluir este áudio?" else "Excluir este vídeo?"
                        vinculos > 0 -> "Excluir ${itens.size} itens?"
                        else -> "Excluir ${itens.size} arquivos?"
                    },
                    listOfNotNull(
                        when {
                            vinculos == 0 -> if (um != null) "O arquivo será apagado do aparelho." else "Os arquivos serão apagados do aparelho."
                            arquivos == 0 -> if (um != null) "Só o registro sai; o arquivo original continua no aparelho." else "Só os registros saem; os arquivos originais continuam no aparelho."
                            else -> "$arquivos ${if (arquivos == 1) "arquivo será apagado" else "arquivos serão apagados"}. " +
                                "De $vinculos ${if (vinculos == 1) "item importado" else "itens importados"}, só o registro sai; o original continua no aparelho."
                        },
                        "Também sai da fila de reprodução.".takeIf { itens.any { m -> musica.fila.any { it.id == m.id } } },
                        "Você terá alguns segundos para desfazer.",
                    ).joinToString(" "),
                    if (um?.vinculoRecuperado == true) "Remover" else if (um != null) "Excluir" else "Excluir ${itens.size}", Simbolo.Excluir, fechar,
                    corpo = {
                        itens.take(3).forEach { MidiaDaFolha(it, imagemDe, listOf(it.formatoQualidade, tamanho(it.tamanho).takeIf { _ -> it.tamanho > 0 }.orEmpty()).filter(String::isNotBlank).joinToString(" · ")) }
                        if (itens.size > 3) Celula { Text("E mais ${itens.size - 3}", style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant) }
                    },
                ) { agir { excluirComDesfazer(itens.map { it.id }) } }
            }
        }
    }
}

/** O pedido repete algo que já existe: mostra o quê e oferece o próximo passo. */
@Composable
private fun FolhaDeRepetida(
    correspondencias: List<CorrespondenciaDownload>, audio: Boolean, imagem: (Midia) -> Any?, colecaoDe: (Midia) -> String?,
    aoFechar: () -> Unit,
    /** Nulo leva à biblioteca; uma mídia, à tarefa dela. */
    aoVer: (Midia?) -> Unit, aoBaixar: () -> Unit,
) {
    val naFila = correspondencias.firstOrNull { it.vinculo == VinculoDownload.NaFila }?.midia
    val disponivel = correspondencias.any { it.vinculo == VinculoDownload.Disponivel }
    val naBiblioteca = disponivel || correspondencias.any { it.vinculo == VinculoDownload.Inacessivel }
    // Só o que explica o título: com uma cópia que abre, as que se perderam não interessam aqui.
    val mostradas = when {
        naFila != null -> correspondencias.filter { it.vinculo == VinculoDownload.NaFila }
        disponivel -> correspondencias.filter { it.vinculo == VinculoDownload.Disponivel }
        naBiblioteca -> correspondencias.filter { it.vinculo == VinculoDownload.Inacessivel }
        else -> correspondencias
    }.sortedByDescending { it.midia.concluido }
    Folha(aoFechar) { sair ->
        TituloDaFolha(
            when {
                naFila != null -> "Já está na fila"
                disponivel -> if (audio) "Você já tem este áudio" else "Você já tem este vídeo"
                naBiblioteca -> "O arquivo não foi encontrado"
                else -> "Você já tentou baixar isto"
            },
            when {
                naFila != null -> "Este download já foi pedido. Acompanhe por aqui."
                disponivel -> "Se baixar de novo, a cópia atual continua guardada."
                naBiblioteca -> "Ele está registrado na biblioteca, mas foi movido ou perdeu o acesso."
                else -> "A tentativa anterior não terminou. Você pode baixar de novo."
            },
        )
        Bloco {
            mostradas.take(3).forEach { c ->
                val situacao = when (c.vinculo) {
                    VinculoDownload.Disponivel -> "Na biblioteca"
                    VinculoDownload.Inacessivel -> "Arquivo não encontrado"
                    VinculoDownload.NaFila, VinculoDownload.Anterior -> c.midia.estado.rotulo
                }
                MidiaDaFolha(c.midia, imagem, listOfNotNull(c.midia.formatoQualidade.ifBlank { null }, situacao, colecaoDe(c.midia)).joinToString(" · "))
            }
            if (mostradas.size > 3) Celula { Text("E mais ${mostradas.size - 3}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.height(18.dp))
        when {
            naFila != null -> BotaoPrincipal("Acompanhar", Simbolo.Baixar, { sair { aoVer(naFila) } })
            disponivel -> {
                BotaoPrincipal("Ver na biblioteca", Simbolo.Biblioteca, { sair { aoVer(null) } })
                BotaoSecundario("Baixar de novo") { sair(aoBaixar) }
            }
            else -> {
                BotaoPrincipal("Baixar de novo", Simbolo.Baixar, { sair(aoBaixar) })
                BotaoSecundario(if (naBiblioteca) "Ver na biblioteca" else "Ver tentativa") { sair { aoVer(if (naBiblioteca) null else correspondencias.firstOrNull()?.midia) } }
            }
        }
    }
}

@Composable
private fun DetalhesMidia(item: Midia, imagem: Any?, local: String, indisponivel: String?) {
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CapaDaMidia(imagem, 0, item.audio, Modifier.width(104.dp).aspectRatio(16f / 9))
            Text(item.titulo, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        if (item.autor.isNotBlank()) Propriedade("Autor", item.autor)
        item.origemConhecida?.let { Propriedade("Origem", it.nome) } ?: run {
            if (item.origem.startsWith("https://")) Propriedade("Origem", "Link direto")
        }
        if (item.formato.isNotBlank()) Propriedade("Formato", item.formato.uppercase())
        if (item.qualidadeExibida.isNotBlank()) Propriedade(if (item.audio) "Bitrate" else "Qualidade", item.qualidadeExibida)
        if (item.duracao > 0) Propriedade("Duração", duracao(item.duracao))
        if (item.tamanho > 0) Propriedade("Tamanho", tamanho(item.tamanho))
        if (item.arquivo.isNotBlank()) Propriedade("Arquivo", item.arquivo)
        if (local.isNotBlank()) Propriedade("Pasta", local)
        val situacao = when {
            item.estado == Estado.Disponivel && indisponivel == null -> "Disponível"
            item.estado == Estado.Disponivel -> "Indisponível: $indisponivel"
            else -> item.estado.rotulo
        }
        Propriedade("Situação", situacao)
        if (item.erro.isNotBlank()) Text(item.erro, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun AvisoPasta(mensagem: String, esperando: Boolean, aoResolver: () -> Unit) {
    AvisoAcao(
        mensagem + if (esperando) " Downloads aguardando." else " Novos downloads indisponíveis.",
        Modifier.padding(horizontal = Margem, vertical = 4.dp).surgir(), acao = "Restabelecer acesso", grave = esperando, aoAgir = aoResolver,
    )
}

/** Gravação dos registros falhou: fica visível até a próxima gravação dar certo. */
@Composable
private fun AvisoGravacao(mensagem: String) {
    AvisoAcao(mensagem, Modifier.padding(horizontal = Margem, vertical = 6.dp).surgir())
}

/** O que a ação de baixar vai produzir: "1080p, ≈ 41 MB" ou "MP3, trecho de 0:40". */
private fun resumoDaEscolha(opcao: Opcao, trecho: Trecho?): String = semQuebra(listOfNotNull(
    if (opcao.audio || opcao.altura <= 0) opcao.formato.uppercase() else opcao.qualidade,
    trecho?.let { "trecho de ${relogio(it.duracao)}" } ?: opcao.tamanho.takeIf { it > 0 }?.let { "≈ ${tamanho(it)}" },
).joinToString(", "))
