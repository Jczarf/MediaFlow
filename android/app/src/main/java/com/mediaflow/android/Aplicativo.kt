package com.mediaflow.android

import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Por quanto tempo uma exclusão pode ser desfeita. */
private const val JanelaDesfazer = 7_000L

/** Quanto tempo um download concluído fica em Downloads, com a confirmação, antes de sair. */
private const val ExibicaoConcluido = 4_500L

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
    abrirSobre: () -> Unit, abrirAtualizacao: () -> Unit, tocarPedido: String?, tocarConsumido: () -> Unit, destinoConsumido: () -> Unit,
) {
    val contexto = LocalContext.current
    val cores = MaterialTheme.colorScheme
    val midias by biblioteca.midias.collectAsStateWithLifecycle()
    val indisponibilidade by biblioteca.indisponibilidade.collectAsStateWithLifecycle()
    val pasta by biblioteca.pasta.collectAsStateWithLifecycle()
    val falhaGravacao by biblioteca.falhaGravacao.collectAsStateWithLifecycle()
    val atualizacao by biblioteca.atualizador.estado.collectAsStateWithLifecycle()
    val escopo = rememberCoroutineScope()
    val tato = lembrarTato()
    val avisos = remember { SnackbarHostState() }
    val filaAvisos = remember { Mutex() }
    val estados = rememberSaveableStateHolder()
    var tela by rememberSaveable { mutableStateOf(Tela.Consultar) }
    var configuracoes by rememberSaveable { mutableStateOf(false) }
    var endereco by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var consulta by rememberSaveable { mutableStateOf<Consulta?>(null) }
    var opcao by rememberSaveable { mutableStateOf<Opcao?>(null) }
    var ultimoEnvio by remember(consulta) { mutableStateOf<Pair<String, Trecho?>?>(null) }
    // Mídia inteira ou trecho: recomeça a cada consulta, com o fim na duração informada.
    var trecho by rememberSaveable(consulta) { mutableStateOf(PedidoTrecho.inicial(consulta?.duracao ?: 0)) }
    // Origem escolhida no seletor: sobrevive à recriação da atividade e fica gravada.
    var origem by rememberSaveable { mutableStateOf(biblioteca.origemPreferida()) }
    var playlist by rememberSaveable { mutableStateOf<ConsultaPlaylist?>(null) }
    var escolha by rememberSaveable { mutableStateOf<Resultado.Escolha?>(null) }
    var divergente by rememberSaveable { mutableStateOf<Origem?>(null) }
    var consultaJob by remember { mutableStateOf<Job?>(null) }
    var erroConsulta by rememberSaveable { mutableStateOf<String?>(null) }
    // Música: o player é do ServicoMusica; aqui só um controlador enquanto a tela está visível.
    val reprodutor = remember { Reprodutor(contexto.applicationContext) }
    LifecycleStartEffect(reprodutor) {
        reprodutor.conectar()
        onStopOrDispose { reprodutor.desconectar() }
    }
    val musica by reprodutor.estado.collectAsStateWithLifecycle()
    var playerAberto by rememberSaveable { mutableStateOf(false) }
    var alvo by rememberSaveable { mutableStateOf<String?>(null) }
    /** Itens da exclusão pedida (um, ou vários da seleção da biblioteca). */
    var alvos by rememberSaveable { mutableStateOf(listOf<String>()) }
    /** Excluídos à espera do "Desfazer": já fora da tela, arquivos ainda no lugar. */
    val ocultos = remember { mutableStateListOf<String>() }
    var acao by rememberSaveable { mutableStateOf<Acao?>(null) }
    var exportando by rememberSaveable { mutableStateOf<String?>(null) }

    fun avisar(mensagem: String) {
        escopo.launch { filaAvisos.withLock { avisos.showSnackbar(mensagem, withDismissAction = true) } }
    }

    LaunchedEffect(pedido) {
        if (pedido != null) {
            configuracoes = false
            tela = pedido
            destinoConsumido()
        }
    }
    // Voltar preditivo em Configurações: a tela encolhe e desliza para a direita acompanhando o gesto.
    var voltandoConfig by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(configuracoes) { if (configuracoes) voltandoConfig = 0f }
    PredictiveBackHandler(enabled = configuracoes) { progresso ->
        try {
            progresso.collect { voltandoConfig = it.progress }
            configuracoes = false
        } catch (erro: CancellationException) {
            androidx.compose.animation.core.animate(voltandoConfig, 0f, animationSpec = Movimento.mola()) { valor, _ -> voltandoConfig = valor }
            throw erro
        }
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
                avisar(bloqueio.mensagem)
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
        if (sessoes.configuracaoApresentada == sessao) return@LaunchedEffect
        sessoes.configuracaoApresentada = sessao
        when {
            notificacoesAtuais.pedirAoSistema -> notificacoesAtuais.executar()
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
                avisar("Cópia salva na pasta escolhida.")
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
        consultaJob?.cancel()
        consultaJob = null
        erroConsulta = null
        divergente = null
        consulta = null
        ultimoEnvio = null
        opcao = null
        playlist = null
        escolha = null
    }

    fun editar(valor: TextFieldValue) {
        if (valor.text.length > 4_096) return
        val alterado = valor.text != endereco.text
        endereco = valor
        if (!alterado) return
        descartarResultado()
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
        val pedida = origem
        endereco = endereco.copy(selection = TextRange.Zero)
        descartarResultado()
        consultaJob = escopo.launch {
            try {
                val resultado = biblioteca.consultar(entrada, null, modo)
                // Trocar de origem ou de endereço cancela a consulta; esta guarda cobre uma
                // resposta já a caminho, que não pode restabelecer um resultado descartado.
                if (pedida != origem || entrada != endereco.text) return@launch
                when (resultado) {
                    is Resultado.Unica -> {
                        Origem.porId(resultado.consulta.idOrigem)?.let { origem = it; biblioteca.lembrarOrigem(it) }
                        consulta = resultado.consulta
                        opcao = escolherOpcaoInicial(resultado.consulta.opcoes)
                    }
                    is Resultado.Lista -> { origem = Origem.YouTube; biblioteca.lembrarOrigem(origem); playlist = resultado.playlist }
                    is Resultado.Escolha -> { origem = Origem.YouTube; biblioteca.lembrarOrigem(origem); escolha = resultado }
                }
            } catch (erro: CancellationException) {
                throw erro
            } catch (erro: OrigemDivergente) {
                if (pedida != origem || entrada != endereco.text) return@launch
                divergente = erro.origem
                erroConsulta = erro.message
            } catch (erro: Exception) {
                if (pedida != origem || entrada != endereco.text) return@launch
                erroConsulta = if (erro is ErroMidia) erro.message else "Não foi possível consultar a mídia. Confira a conexão."
            } finally {
                if (consultaJob == currentCoroutineContext()[Job]) consultaJob = null
            }
        }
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
                        avisos.showSnackbar(
                            if (novos.size == 1) "Exclusão pendente" else "Exclusão pendente de ${novos.size} itens",
                            actionLabel = "Desfazer", duration = SnackbarDuration.Indefinite,
                        )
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
    val telaAtual by rememberUpdatedState(tela)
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
            if (telaAtual == Tela.Downloads || !visivel) return@collect
            val avulso = prontos.lastOrNull { it.grupo.isBlank() }
            val playlist = prontos.map { it.grupo }.filter { it.isNotBlank() }.distinct()
                .firstOrNull { grupo -> lista.filter { it.grupo == grupo }.none { it.estado == Estado.Pendente || it.estado.ativo } }
            val mensagem = when {
                avulso != null -> "Download concluído: “${avulso.titulo}”"
                playlist != null -> lista.filter { it.grupo == playlist }.let { itens ->
                    "Playlist concluída: ${itens.first().grupoTitulo.ifBlank { "Playlist" }} (${itens.count { it.estado == Estado.Disponivel }} de ${itens.size})"
                }
                else -> return@collect
            }
            escopo.launch {
                val resposta = filaAvisos.withLock { avisos.showSnackbar(
                    mensagem, actionLabel = if (avulso != null) (if (avulso.audio) "Tocar" else "Reproduzir") else "Ver",
                    withDismissAction = true, duration = SnackbarDuration.Long,
                ) }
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
        if (tela == Tela.Biblioteca) biblioteca.gerarMiniaturasFaltantes()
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
        biblioteca.midias.value.firstOrNull { it.id == id && it.estado == Estado.Disponivel }?.let(::reproduzir)
            ?: avisar("Este arquivo não está mais na biblioteca.")
    }
    fun avisarFila(n: Int, aSeguir: Boolean) = avisar(
        when {
            aSeguir && n == 1 -> "Toca a seguir."
            aSeguir -> "$n faixas tocam a seguir."
            n == 1 -> "Adicionada à fila de reprodução."
            else -> "$n faixas adicionadas à fila de reprodução."
        }
    )

    val consultaAtual = consulta
    val opcaoAtual = opcao
    // Teclado aberto: a navegação inferior e o miniplayer saem de cena (a música
    // continua) e o conteúdo recebe o recuo do teclado pelos WindowInsets.
    val tecladoAberto = WindowInsets.isImeVisible
    Scaffold(
        containerColor = cores.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = { CabecalhoGlobal(configuracoes) { configuracoes = !configuracoes } },
        // Mantém a ação em linha própria para telas estreitas e fontes ampliadas.
        snackbarHost = { SnackbarHost(avisos) { Snackbar(it, actionOnNewLine = it.visuals.actionLabel != null) } },
        bottomBar = {
            // Navegação e miniplayer descem com o teclado e com Configurações, e voltam do mesmo jeito.
            AnimatedVisibility(
                !configuracoes && !tecladoAberto,
                enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada), expandFrom = Alignment.Top) + fadeIn(tween(Movimento.Media)),
                exit = shrinkVertically(tween(Movimento.Curta, easing = Movimento.Saida), shrinkTowards = Alignment.Top) + fadeOut(tween(Movimento.Curta)),
            ) {
                Rodape(tela, novosNaBiblioteca, { tela = it }, {
                    // O miniplayer guarda a última faixa enquanto sai, para não sumir vazio.
                    var ultima by remember { mutableStateOf(musica) }
                    if (musica.ativa) ultima = musica
                    AnimatedVisibility(
                        musica.ativa,
                        enter = slideInVertically(tween(Movimento.Media, easing = Movimento.Entrada)) { it } + fadeIn(tween(Movimento.Media)) +
                            expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)),
                        exit = slideOutVertically(tween(Movimento.Curta, easing = Movimento.Saida)) { it } + fadeOut(tween(Movimento.Curta)) +
                            shrinkVertically(tween(Movimento.Media, easing = Movimento.Saida)),
                    ) { Miniplayer(reprodutor, ultima) { playerAberto = true } }
                }, if (tela == Tela.Consultar && consultaAtual != null && opcaoAtual != null) {
                    {
                        comArmazenamento {
                            // A consulta ou o formato mudaram enquanto a autorização era pedida: nada é enfileirado.
                            val avaliacao = trecho.takeIf { podeRecortar(consultaAtual, opcaoAtual) }?.avaliar(consultaAtual.duracao)
                            if (avaliacao != null && !avaliacao.valida) {
                                tato.recusar()
                                avisar("Corrija o trecho: ${avaliacao.erroInicio ?: avaliacao.erroFim}")
                            } else if (consulta == consultaAtual && opcao == opcaoAtual) {
                                try {
                                    val recorte = avaliacao?.trecho?.takeUnless { it.cobreTudo(consultaAtual.duracao) }
                                    val pedido = opcaoAtual.id to recorte
                                    if (ultimoEnvio == pedido) {
                                        avisar("Este formato e trecho já foram adicionados. Escolha outro ou consulte novamente para repetir.")
                                    } else {
                                        biblioteca.adicionar(consultaAtual, opcaoAtual, recorte)
                                        ultimoEnvio = pedido
                                        tato.confirmar()
                                        avisar("Adicionado à fila.")
                                    }
                                } catch (erro: Exception) {
                                    tato.recusar()
                                    avisar((erro as? ErroMidia)?.message ?: "Não foi possível adicionar a mídia à fila.")
                                }
                            }
                        }
                    }
                } else null)
            }
        },
    ) { entrada ->
        Box(
            Modifier.fillMaxSize().padding(entrada).consumeWindowInsets(entrada)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = LarguraMaxima).fillMaxSize()) {
                falhaGravacao?.let { AvisoGravacao(it) }
                // Versão nova conhecida: aviso discreto; volta, mesmo adiado, quando uma falha pede uma versão mais nova.
                val falhaAntiga = pedeVersaoNova(erroConsulta) || midias.any { it.estado == Estado.Falhou && pedeVersaoNova(it.erro) }
                atualizacao.novidade?.takeIf { !configuracoes && (atualizacao.mostrar || falhaAntiga) }?.let {
                    AvisoAcao(
                        if (falhaAntiga) "A falha pode ser da versão antiga. O MediaFlow ${it.versao} está disponível." else "MediaFlow ${it.versao} disponível.",
                        Modifier.padding(horizontal = Margem, vertical = 4.dp), acao = "Ver novidades", grave = false, aoAgir = abrirAtualizacao,
                    )
                }
                // A pasta de downloads escolhida ficou inacessível: os downloads esperam e nada volta sozinho para a pasta padrão.
                val bloqueio = pasta.bloqueio
                if (inicializada && (bloqueio == Bloqueio.AcessoRevogado || bloqueio == Bloqueio.Indisponivel) && !configuracoes) {
                    AvisoPasta(bloqueio.mensagem, midias.any { it.estado == Estado.Pendente }) { configuracoes = true }
                }
                // Uma chave por destino: Configurações abre por cima; entre abas, a tela desliza para o lado escolhido.
                val destinoVisivel: Any = if (configuracoes) "configuracoes" else tela
                AnimatedContent(
                    destinoVisivel, Modifier.weight(1f), label = "telas",
                    transitionSpec = {
                        val de = initialState
                        val para = targetState
                        when {
                            para == "configuracoes" -> trocaProfunda(abrindo = true)
                            de == "configuracoes" -> trocaProfunda(abrindo = false)
                            de is Tela && para is Tela -> trocaLateral(if (para.ordinal > de.ordinal) 1 else -1)
                            else -> trocaLateral(0)
                        }
                    },
                ) { alvo ->
                if (alvo == "configuracoes") {
                    Box(Modifier.graphicsLayer {
                        val escala = 1f - .08f * voltandoConfig
                        scaleX = escala; scaleY = escala
                        translationX = voltandoConfig * 24.dp.toPx()
                        alpha = 1f - .2f * voltandoConfig
                    }) {
                        ConfiguracoesTela(biblioteca, sessoes, aparencia, notificacoes, armazenamento, abrirSobre, abrirAtualizacao) { reprodutor.encerrar() }
                    }
                } else estados.SaveableStateProvider((alvo as Tela).name) {
                    when (alvo) {
                        Tela.Consultar -> playlist?.let { atual ->
                            PlaylistTela(
                                atual, biblioteca::existentes,
                                { itens, politica, ignorar ->
                                    comArmazenamento {
                                        if (playlist != atual) return@comArmazenamento
                                        try {
                                            val (criadas, puladas) = biblioteca.adicionarPlaylist(atual, itens, politica, ignorar)
                                            avisar(
                                                if (criadas == 0) "Todos os vídeos selecionados já estavam na biblioteca."
                                                else "$criadas ${if (criadas == 1) "vídeo adicionado" else "vídeos adicionados"} à fila" +
                                                    if (puladas > 0) " ($puladas já baixados pulados)." else "."
                                            )
                                            if (criadas > 0) {
                                                tato.confirmar()
                                                tela = Tela.Downloads
                                            }
                                        } catch (erro: ErroMidia) {
                                            avisar(erro.message.orEmpty())
                                        }
                                    }
                                },
                                { playlist = null },
                                motorPronto = true,
                            )
                        } ?: ConsultaTela(
                            origem, { nova -> mudarOrigem(nova) }, divergente, escolha, { modo -> consultar(modo) },
                            endereco, ::editar, {
                                val clipboard = contexto.getSystemService(ClipboardManager::class.java)
                                val clip = clipboard.primaryClip
                                val texto = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
                                if (texto.isNullOrBlank()) avisar("A área de transferência não contém um link.")
                                else editar(TextFieldValue(texto.take(4_096)))
                            }, { consultar() }, { descartarResultado(); erroConsulta = null; avisar("Consulta cancelada.") }, consultaJob != null, erroConsulta, consulta, opcao,
                            { opcao = it }, trecho, { trecho = it },
                            pasta.bloqueio.takeIf { inicializada }, { resolverArmazenamento(pasta.bloqueio) },
                        )
                        Tela.Downloads -> DownloadsTela(
                            midias.filter { it.id !in ocultos },
                            imagemDe, { tela = Tela.Consultar },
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
                                    try { biblioteca.repetirFalhasGrupo(grupo) } catch (erro: ErroMidia) { avisar(erro.message.orEmpty()) }
                                }
                            },
                            pasta.bloqueio.takeIf { inicializada }, { resolverArmazenamento(pasta.bloqueio) },
                            notificacoes.acao, notificacoes.executar,
                            concluidos.keys.toSet(), ::reproduzir,
                        )
                        Tela.Biblioteca -> BibliotecaTela(
                            midias.filter { it.estado == Estado.Disponivel && it.id !in ocultos },
                            imagemDe, indisponibilidade, musica.atual?.id, musica.tocando, { tela = Tela.Consultar },
                            ::abrirExterno,
                            { lista, inicio, acompanhar ->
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
                            filaAtiva = musica.ativa,
                            aoTocarASeguir = { lista -> if (lista.isNotEmpty()) { reprodutor.tocarASeguir(lista); avisarFila(lista.size, true) } },
                            aoAdicionarAFila = { lista -> if (lista.isNotEmpty()) { reprodutor.adicionarAFila(lista); avisarFila(lista.size, false) } },
                            novosDesde = novosDesde,
                        )
                    }
                }
                }
            }
        }
    }
    // Transição entre miniplayer e player expandido, com gesto de fechamento.
    var ultimaNoPlayer by remember { mutableStateOf(musica) }
    if (musica.ativa) ultimaNoPlayer = musica
    AnimatedVisibility(
        playerAberto && musica.ativa,
        enter = slideInVertically(tween(Movimento.Longa, easing = Movimento.Entrada)) { it } + fadeIn(tween(Movimento.Media)),
        exit = slideOutVertically(tween(Movimento.Media, easing = Movimento.Saida)) { it } + fadeOut(tween(Movimento.Media)),
    ) {
        PlayerExpandido(reprodutor, ultimaNoPlayer) { playerAberto = false }
    }

    val pendente = acao
    val item = midias.firstOrNull { it.id == alvo }
    // Ignora itens removidos durante a seleção.
    val varios = if (pendente == Acao.Excluir) midias.filter { it.id in alvos } else emptyList()
    if (pendente != null && (pendente == Acao.Limpar || item != null || varios.isNotEmpty())) {
        val fechar = { acao = null; alvo = null; alvos = emptyList() }
        AlertDialog(
            onDismissRequest = fechar,
            icon = if (pendente == Acao.Excluir) ({ Icon(Simbolo.Excluir, null) }) else null,
            title = { Text(if (pendente == Acao.Excluir && varios.size > 1) "Excluir ${varios.size} arquivos?" else pendente.titulo) },
            text = {
                when (pendente) {
                    Acao.Cancelar -> Text("A transferência de “${item?.titulo}” será cancelada.")
                    Acao.Excluir -> Text(
                        when {
                            varios.size > 1 -> "Os ${varios.size} itens selecionados serão removidos da biblioteca e do armazenamento do MediaFlow. " +
                                "Faixas na fila de reprodução também saem dela."
                            varios.any { m -> musica.fila.any { it.id == m.id } } -> "“${(varios.firstOrNull() ?: item)?.titulo}” será excluído e retirado da fila de reprodução. A reprodução poderá mudar ou parar após o prazo de desfazer."
                            item?.preservada == true -> "O arquivo preservado de “${item.titulo}” será apagado do armazenamento do MediaFlow."
                            else -> "“${(varios.firstOrNull() ?: item)?.titulo}” será removido da biblioteca e do armazenamento do MediaFlow."
                        }
                    )
                    Acao.Limpar -> Text("Remover as tarefas canceladas, interrompidas e com falha do histórico.")
                    Acao.Detalhes -> item?.let {
                        DetalhesMidia(it, biblioteca.descreverLocal(it), indisponibilidade[it.id])
                    }
                }
            },
            confirmButton = {
                val rotulo = when (pendente) {
                    Acao.Cancelar -> "Cancelar download"
                    Acao.Excluir -> if (varios.size > 1) "Excluir ${varios.size}" else "Excluir"
                    Acao.Limpar -> "Limpar histórico"
                    Acao.Detalhes -> "Fechar"
                }
                TextButton(onClick = {
                    val excluir = varios.map { it.id }
                    fechar()
                    try {
                        when (pendente) {
                            Acao.Cancelar -> item?.let { biblioteca.cancelar(it.id) }
                            Acao.Excluir -> excluirComDesfazer(excluir)
                            Acao.Limpar -> biblioteca.limparHistorico()
                            Acao.Detalhes -> Unit
                        }
                    } catch (erro: ErroMidia) {
                        avisar(erro.message.orEmpty())
                    }
                }) { Text(rotulo) }
            },
            dismissButton = if (pendente == Acao.Detalhes) null else ({ TextButton(onClick = fechar) { Text("Voltar") } }),
        )
    }
}

@Composable
private fun DetalhesMidia(item: Midia, local: String, indisponivel: String?) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Propriedade("Título", item.titulo)
        item.origemConhecida?.let { Propriedade("Origem", it.nome) } ?: run {
            if (item.origem.startsWith("https://")) Propriedade("Origem", "Link direto")
        }
        if (item.formato.isNotBlank()) Propriedade("Formato", item.formato.uppercase())
        if (item.qualidadeExibida.isNotBlank()) Propriedade(if (item.audio) "Bitrate" else "Qualidade", item.qualidadeExibida)
        if (item.duracao > 0) Propriedade("Duração", duracao(item.duracao))
        if (item.tamanho > 0) Propriedade("Tamanho", tamanho(item.tamanho))
        if (item.arquivo.isNotBlank()) Propriedade("Nome do arquivo", item.arquivo)
        if (local.isNotBlank()) Propriedade("Localização", local)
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
        mensagem + if (esperando) " Os downloads pendentes esperam na fila." else "",
        Modifier.padding(horizontal = Margem, vertical = 6.dp).surgir(), acao = "Resolver", aoAgir = aoResolver,
    )
}

/** Gravação dos registros falhou: fica visível até a próxima gravação dar certo. */
@Composable
private fun AvisoGravacao(mensagem: String) {
    AvisoAcao(mensagem, Modifier.padding(horizontal = Margem, vertical = 6.dp).surgir())
}
