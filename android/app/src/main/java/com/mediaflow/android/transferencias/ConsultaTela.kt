package com.mediaflow.android.transferencias

import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.RecolherTecladoAoRolar
import com.mediaflow.android.ui.rememberTopo
import com.mediaflow.android.ui.parteDoTopo
import com.mediaflow.android.ui.faixaDoRelogio
import com.mediaflow.android.ui.IconesDoRelogio
import com.mediaflow.android.ui.JanelaDaLista
import com.mediaflow.android.ui.Tela
import com.mediaflow.android.ui.AtenderVoltaAoTopo
import com.mediaflow.android.ui.MarcaFluindo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.avisoPastaDownloads
import com.mediaflow.android.biblioteca.FormatosAceitos
import com.mediaflow.android.motor.Compatibilidade
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.PreferenciaVideo
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.TipoEndereco
import com.mediaflow.android.motor.escolherOpcaoInicial
import com.mediaflow.android.motor.identificarOrigem
import com.mediaflow.android.motor.origemDoLink
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.Bloco
import com.mediaflow.android.ui.abaEscolhida
import com.mediaflow.android.ui.Celula
import com.mediaflow.android.ui.LinhaDeBloco
import com.mediaflow.android.ui.OpcaoDoSeletor
import com.mediaflow.android.ui.Seletor
import com.mediaflow.android.ui.CapaDaMidia
import com.mediaflow.android.ui.CelularEstreito
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.LinhaDeAcao
import com.mediaflow.android.ui.FormaCampo
import com.mediaflow.android.ui.FormaPainel
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.LocalFolga
import com.mediaflow.android.ui.LocalLargura
import com.mediaflow.android.ui.LocalSangria
import com.mediaflow.android.ui.sangrar
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.TrocaVertical
import com.mediaflow.android.ui.VermelhoMarca
import com.mediaflow.android.ui.marcaAoFundo
import com.mediaflow.android.ui.pressionavel
import com.mediaflow.android.ui.dataPublicacao
import com.mediaflow.android.ui.formaSegmento
import com.mediaflow.android.ui.tamanho
import com.mediaflow.android.ui.tamanhoDaJanela
import com.mediaflow.android.ui.tomDaCapa
import com.mediaflow.android.ui.visualizacoes

/** O que ocupa a tela abaixo do campo. Cada fase leva os próprios dados, para sair de cena inteira. */
private sealed interface Fase {
    /** Sem link: a consulta anterior e os links aceitos. */
    data object Inicio : Fase
    /** Link digitado, ainda não consultado: só o campo e a ação importam. */
    data object LinkPronto : Fase
    data object Consultando : Fase
    data class Falha(val mensagem: String, val divergente: Origem?) : Fase
    data object VideoOuPlaylist : Fase
    data class Encontrada(val consulta: Consulta) : Fase
}

/**
 * Do link ao arquivo, numa tela só. A mídia encontrada entra em cartaz, com o
 * tom da própria capa; ao confirmar, ela vira a linha de transferência logo
 * abaixo do campo, que já está livre para o próximo link.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ConsultaTela(
    /** Última origem usada: só orienta o exemplo do campo; o link é reconhecido sozinho. */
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
    preferencia: PreferenciaVideo = PreferenciaVideo.Compatibilidade,
    /** Último resultado encerrado nesta sessão: volta sem uma nova consulta. */
    anterior: Consulta? = null,
    aoRetomar: (Consulta) -> Unit = {},
    /** Playlist consultada e deixada de lado: volta com a seleção que tinha. */
    playlistAnterior: String? = null,
    aoRetomarPlaylist: () -> Unit = {},
    transferencias: Transferencias? = null,
    /** Abre o app ou o site da plataforma, para achar o vídeo e voltar com o link. */
    aoAbrirPlataforma: (Origem) -> Unit = {},
    /** Fundo do campo: o vermelho da marca ou o tom da mídia encontrada. */
    painel: () -> Color = { VermelhoMarca },
    /** A primeira linha da página e os avisos gerais: rolam com ela. */
    topo: @Composable () -> Unit = {},
    /** Esta é a página à vista: a cor do relógio segue o topo dela. */
    ativa: Boolean = true,
) {
    val teclado = LocalSoftwareKeyboardController.current
    val foco = LocalFocusManager.current
    val cores = MaterialTheme.colorScheme
    // Dentro do painel colorido, o campo continua com as cores do tema da pessoa.
    val tema = cores
    var qualidades by remember(consulta) { mutableStateOf(false) }
    var ultimoVideo by rememberSaveable(consulta) { mutableStateOf<String?>(null) }
    var ultimoAudio by rememberSaveable(consulta) { mutableStateOf<String?>(null) }

    val focoDaAcao = remember { FocusRequester() }
    val iniciar = {
        foco.clearFocus()
        // Com teclado físico o foco voltaria ao campo, e o teclado da tela cobriria o resultado: ele vai para a ação.
        focoDaAcao.requestFocus()
        teclado?.hide()
        aoConsultar()
    }
    val fase = when {
        escolha != null -> Fase.VideoOuPlaylist
        consulta != null && opcao != null -> Fase.Encontrada(consulta)
        consultando -> Fase.Consultando
        erro != null -> Fase.Falha(erro, divergente)
        endereco.text.isEmpty() -> Fase.Inicio
        else -> Fase.LinkPronto
    }
    // Com algo encontrado, a ação de consultar cede o espaço.
    val respondida = fase is Fase.Encontrada || fase == Fase.VideoOuPlaylist
    val lista = rememberLazyListState(cacheWindow = JanelaDaLista)
    // Com uma mídia em cena, só o que está andando continua na tela; o que já parou espera.
    val entradas = lembrarEntradas(transferencias, focada = fase != Fase.Inicio && fase != Fase.LinkPronto && fase !is Fase.Falha)
    AtenderVoltaAoTopo(lista, Tela.Consultar)
    RecolherTecladoAoRolar(lista)
    val topoDaPagina = rememberTopo(lista)
    if (ativa) IconesDoRelogio(topoDaPagina, lista)
    // A marca ao fundo precisa de espaço: só aparece junto do convite.
    val convite = fase == Fase.Inicio && entradas.nadaEmCurso
    AcompanharChegada(transferencias?.chegada, entradas.linhas, lista, linhasAntes = 1 + (transferencias?.avisos ?: 0))
    BoxWithConstraints(Modifier.fillMaxSize().faixaDoRelogio(topoDaPagina, painel)) {
    // Em tela larga a lista fica na coluna central; painel e cartaz continuam de borda a borda.
    val lateral = ((maxWidth - LocalLargura.current) / 2).coerceAtLeast(0.dp)
    CompositionLocalProvider(LocalSangria provides lateral) {
    LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(start = lateral, end = lateral, bottom = LocalFolga.current + 24.dp)) {
        item("consulta", contentType = "consulta") {
            Column(Modifier.fillMaxWidth()) {
                TemaDaCapa(VermelhoMarca) {
                    Column(Modifier.fillMaxWidth().parteDoTopo(topoDaPagina).sangrar { drawRect(painel()) }.then(if (convite) Modifier.marcaAoFundo() else Modifier).padding(horizontal = LocalSangria.current)) {
                        topo()
                        // Sem nada em andamento, o convite ocupa o topo; com transferências, o campo basta.
                        AnimatedVisibility(convite, enter = abrir(), exit = recolher()) {
                            Text(
                                "Cole o link de um vídeo, Short ou playlist.",
                                // A primeira linha termina na vírgula nas larguras mais comuns, de 360 a 430 dp.
                                Modifier.padding(start = Margem, end = if (this@BoxWithConstraints.maxWidth < CelularEstreito) 32.dp else 72.dp, top = 14.dp, bottom = 20.dp).semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                            )
                        }
                        MaterialTheme(colorScheme = tema, typography = MaterialTheme.typography) {
                            CaixaConsulta(
                                endereco, aoDigitar, aoColar, iniciar, aoCancelarConsulta, consultando,
                                comErro = erro != null, respondida = respondida, exemplo = exemploCurto(origem), focoDaAcao = focoDaAcao,
                            )
                        }
                        PlataformasAceitas(reconhecer(endereco.text), aoAbrirPlataforma)
                    }
                }
                AnimatedContent(
                    fase, Modifier.fillMaxWidth(), label = "fase-consulta",
                    contentKey = { (it as? Fase.Encontrada)?.consulta ?: it::class },
                    // O esqueleto tem a geometria do cartaz: a troca é só de opacidade, no mesmo lugar.
                    transitionSpec = {
                        fadeIn(tween(Movimento.Media, easing = Movimento.Entrada))
                            .togetherWith(fadeOut(tween(Movimento.Curta)))
                            .using(SizeTransform(clip = true) { _, _ -> tween(Movimento.Longa, easing = Movimento.Entrada) })
                    },
                ) { atual ->
                    when (atual) {
                        Fase.Inicio -> Inicio(anterior, aoRetomar, playlistAnterior, aoRetomarPlaylist, primeiroUso = entradas.semTarefas)
                        Fase.LinkPronto -> Spacer(Modifier.fillMaxWidth())
                        Fase.Consultando -> Consultando(painel, Modifier.parteDoTopo(topoDaPagina, "espera"))
                        is Fase.Falha -> Falha(atual.mensagem, atual.divergente, iniciar.takeIf { reconhecer(endereco.text) != null }) { nova -> aoMudarOrigem(nova); iniciar() }
                        Fase.VideoOuPlaylist -> VideoOuPlaylist(aoEscolher)
                        is Fase.Encontrada -> {
                            // Ao sair, a escolha já foi descartada; a última segue visível até a transição acabar.
                            var ultimaOpcao by remember { mutableStateOf(opcao) }
                            if (opcao != null && consulta === atual.consulta) ultimaOpcao = opcao
                            ultimaOpcao?.let { selecionada ->
                                Encontrada(
                                    atual.consulta, Modifier.parteDoTopo(topoDaPagina, "cartaz"), selecionada, trecho, aoMudarTrecho, bloqueio, aoAutorizar,
                                    aoAbrirQualidades = { qualidades = true },
                                    aoTrocarTipo = { audio ->
                                        if (selecionada.audio) ultimoAudio = selecionada.id else ultimoVideo = selecionada.id
                                        escolherOpcaoInicial(atual.consulta.opcoes, audio, if (audio) ultimoAudio else ultimoVideo, preferencia)
                                            ?.takeIf { consulta === atual.consulta }?.let(aoSelecionar)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (transferencias != null) listaDeTransferencias(transferencias, entradas)
    }
    }
    }

    if (qualidades && consulta != null && opcao != null) {
        ModalBottomSheet(
            onDismissRequest = { qualidades = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = FormaPainel,
            containerColor = cores.surface,
            contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        ) {
            Text(
                if (opcao.audio) "Qualidade do áudio" else "Qualidade do vídeo",
                Modifier.padding(horizontal = Margem, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Column(
                Modifier.verticalScroll(rememberScrollState()).selectableGroup().padding(start = Margem, end = Margem, top = 4.dp, bottom = 12.dp).clip(FormaBloco),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                consulta.opcoes.filter { it.audio == opcao.audio }.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (opcao.id == item.id) cores.abaEscolhida else cores.surfaceVariant)
                            .selectable(
                            selected = opcao.id == item.id, role = Role.RadioButton,
                            onClick = {
                                if (item.audio) ultimoAudio = item.id else ultimoVideo = item.id
                                aoSelecionar(item); qualidades = false
                            },
                        ).heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = opcao.id == item.id, onClick = null)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                            Text(item.rotulo, style = MaterialTheme.typography.titleSmall)
                            DetalhesOpcao(item)
                        }
                    }
                }
            }
        }
    }
}

private fun abrir() = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeIn(tween(Movimento.Media))
private fun recolher() = shrinkVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeOut(tween(Movimento.Curta))

private fun exemploCurto(origem: Origem): String = when (origem) {
    Origem.YouTube -> "https://youtu.be/…"
    Origem.TikTok -> "https://vm.tiktok.com/…"
    Origem.Facebook -> "https://fb.watch/…"
    Origem.Instagram, Origem.X -> origem.exemplo.replace("https://www.", "https://")
}

/** O que se sabe do link antes da rede; [origem] nula é um arquivo em HTTPS. */
private data class Reconhecimento(val origem: Origem?, val rotulo: String)

private fun reconhecer(texto: String): Reconhecimento? {
    val lido = runCatching { identificarOrigem(texto) }
    val origem = origemDoLink(texto)
    if (origem != null) {
        return Reconhecimento(
            origem,
            when (lido.getOrNull()?.tipo) {
                TipoEndereco.Playlist -> "Link de playlist do ${origem.nome}"
                TipoEndereco.VideoEmPlaylist -> "Link de vídeo em playlist do ${origem.nome}"
                else -> "Link do ${origem.nome}"
            },
        )
    }
    // Só afirma que é um arquivo quando o endereço diz isso; os demais são conferidos na consulta.
    val extensao = texto.trim().substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
    return if (lido.isSuccess && extensao in FormatosAceitos) Reconhecimento(null, "Link direto de arquivo") else null
}

/** Canto do campo do link: o raio da ação interna mais o respiro entre os dois. */
private val FormaCampoGrande = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)

/**
 * Campo e ação num bloco só. A ação ocupa sempre o mesmo lugar e é o próximo
 * passo possível: colar, consultar ou cancelar. Com a consulta [respondida],
 * a ação vira colar outro link; tocar no campo traz a consulta de volta.
 */
@Composable
private fun CaixaConsulta(
    endereco: TextFieldValue,
    aoDigitar: (TextFieldValue) -> Unit,
    aoColar: () -> Unit,
    aoConsultar: () -> Unit,
    aoCancelar: () -> Unit,
    consultando: Boolean,
    comErro: Boolean,
    respondida: Boolean,
    exemplo: String,
    focoDaAcao: FocusRequester,
) {
    val cores = MaterialTheme.colorScheme
    val campo = remember { FocusRequester() }
    var focado by remember { mutableStateOf(false) }
    val vazio = endereco.text.isEmpty()
    val reconhecimento = remember(endereco.text) { reconhecer(endereco.text) }
    val borda by animateColorAsState(
        when {
            comErro -> cores.error
            focado -> cores.onSurface
            else -> Color.Transparent
        },
        tween(Movimento.Curta), label = "borda-consulta",
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = Margem)) {
        val acao: @Composable () -> Unit = {
            val colar = vazio || (respondida && !focado)
            AcaoDoCampo(
                rotulo = when { consultando -> "Cancelar"; colar -> "Colar"; else -> "Consultar" },
                descricao = when { consultando -> "Cancelar consulta"; colar -> "Colar link"; else -> "Consultar" },
                destacada = !consultando && !(respondida && colar), habilitada = consultando || colar || endereco.text.isNotBlank(),
                modifier = Modifier.focusRequester(focoDaAcao), aoClicar = when { consultando -> aoCancelar; colar -> aoColar; else -> aoConsultar },
            )
        }
        Surface(Modifier.fillMaxWidth(), shape = FormaCampoGrande, color = cores.surface, contentColor = cores.onSurface, border = BorderStroke(2.dp, borda)) {
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = endereco,
                    onValueChange = aoDigitar,
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp).focusRequester(campo).onFocusChanged { focado = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    label = {
                        val origem = reconhecimento?.origem?.nome
                        Text(
                            if (consultando) (if (origem != null) "Consultando no $origem…" else "Consultando…") else reconhecimento?.rotulo ?: "Link da publicação",
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    placeholder = { Text(exemplo, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Crossfade(reconhecimento?.origem, animationSpec = tween(Movimento.Curta), label = "origem-do-link") { origem ->
                            if (origem != null) IconeOrigem(origem, tamanho = 22.dp)
                            else Icon(Simbolo.Link, null, Modifier.size(22.dp))
                        }
                    },
                    trailingIcon = if (vazio || consultando) null else ({
                        IconButton(onClick = {
                            aoDigitar(TextFieldValue(""))
                            campo.requestFocus()
                        }) { Icon(Simbolo.Fechar, "Limpar link") }
                    }),
                    isError = comErro,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (!consultando && endereco.text.isNotBlank()) aoConsultar() }),
                    // A moldura é da superfície; o campo não desenha a sua.
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        errorContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        errorIndicatorColor = Color.Transparent,
                        cursorColor = cores.onSurface,
                        focusedLabelColor = cores.onSurface,
                        errorTrailingIconColor = cores.onSurfaceVariant,
                    ),
                )
                acao()
            }
        }
    }
}

/** A ação dentro do campo: vermelha quando é o próximo passo, neutra quando é só um atalho. */
@Composable
private fun AcaoDoCampo(rotulo: String, descricao: String, destacada: Boolean, habilitada: Boolean, modifier: Modifier, aoClicar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val (base, texto) = if (destacada) VermelhoMarca to Color.White else cores.surfaceContainerHighest to cores.onSurface
    val fundo by animateColorAsState(base, tween(Movimento.Curta), label = "acao-do-campo")
    val interacao = remember { MutableInteractionSource() }
    Button(
        onClick = aoClicar, enabled = habilitada, interactionSource = interacao, shape = FormaCampo,
        modifier = modifier.heightIn(min = AlvoMinimo).pressionavel(interacao).semantics { contentDescription = descricao },
        colors = ButtonDefaults.buttonColors(containerColor = fundo, contentColor = texto),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) { Text(rotulo, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge) }
}

/**
 * O que o campo aceita, sempre à vista e presa a ele: cada rede com símbolo e
 * nome. Tocar numa abre a rede, para buscar o vídeo. Com um link reconhecido,
 * o bloco branco desliza até a origem dele, como o da doca.
 */
@Composable
private fun PlataformasAceitas(reconhecido: Reconhecimento?, aoAbrir: (Origem) -> Unit) {
    val itens: List<Origem?> = Origem.entries + listOf(null)
    val indice = reconhecido?.let { itens.indexOf(it.origem) } ?: -1
    // O bloco surge já no lugar certo e só desliza quando troca de uma rede para outra.
    var ultimo by remember { mutableIntStateOf(indice.coerceAtLeast(0)) }
    var visivelAntes by remember { mutableStateOf(indice >= 0) }
    val posicao = remember { Animatable(ultimo.toFloat()) }
    LaunchedEffect(indice) {
        if (indice >= 0) {
            ultimo = indice
            if (visivelAntes) posicao.animateTo(indice.toFloat(), Movimento.molaViva()) else posicao.snapTo(indice.toFloat())
        }
        visivelAntes = indice >= 0
    }
    val presenca = animateFloatAsState(if (indice >= 0) 1f else 0f, tween(Movimento.Media), label = "plataforma-reconhecida")
    Row(
        Modifier.fillMaxWidth().padding(start = Margem, end = Margem, top = 10.dp, bottom = 16.dp)
            .clip(FormaCampoGrande).background(Color.Black.copy(alpha = .16f)).padding(4.dp)
            .drawBehind {
                val largura = size.width / itens.size
                if (presenca.value > 0f) drawRoundRect(Color.White, Offset(largura * posicao.value, 0f), Size(largura, size.height), CornerRadius(12.dp.toPx()), alpha = presenca.value)
            },
    ) {
        itens.forEachIndexed { i, origem ->
            val escolhida = i == indice
            val cor by animateColorAsState(
                if (escolhida) VermelhoMarca else Color.White.copy(alpha = if (indice >= 0) .6f else 1f), tween(Movimento.Media), label = "cor-plataforma",
            )
            val nome = origem?.nome ?: "Link"
            Column(
                Modifier.weight(1f).clip(FormaCampo)
                    .then(if (origem != null) Modifier.clickable(onClickLabel = "Abrir $nome", role = Role.Button) { aoAbrir(origem) } else Modifier)
                    .clearAndSetSemantics {
                        contentDescription = when {
                            origem == null -> "Aceita link direto de arquivo"
                            escolhida -> "$nome, link reconhecido"
                            else -> "Aceita links do $nome"
                        }
                        if (origem != null) { role = Role.Button; onClick("Abrir $nome") { aoAbrir(origem); true } }
                    }.heightIn(min = 52.dp).padding(vertical = 7.dp, horizontal = 1.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                if (origem != null) IconeOrigem(origem, tamanho = 20.dp, cor = cor) else Icon(Simbolo.Link, null, Modifier.size(20.dp), tint = cor)
                val estilo = MaterialTheme.typography.titleMedium.copy(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = cor)
                BasicText(nome, style = estilo, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 12.sp, stepSize = .5.sp))
            }
        }
    }
}

/** Antes do link: o que dá para retomar e, com o app ainda vazio, como se começa. */
@Composable
private fun Inicio(
    anterior: Consulta?, aoRetomar: (Consulta) -> Unit, playlistAnterior: String?, aoRetomarPlaylist: () -> Unit, primeiroUso: Boolean,
) {
    val cores = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        if (playlistAnterior != null) {
            LinhaParaRetomar("Continuar a playlist", playlistAnterior, aoRetomarPlaylist) {
                Icon(Simbolo.Camadas, null, tint = cores.onSurfaceVariant)
            }
        } else if (anterior != null) {
            LinhaParaRetomar("Voltar à última consulta", anterior.titulo, { aoRetomar(anterior) }) {
                CapaDaMidia(anterior.miniatura.ifBlank { null }, 0, audio = false, Modifier.fillMaxSize())
            }
        }
        if (primeiroUso) Bloco(Modifier.padding(start = Margem, end = Margem, top = 20.dp)) {
            LinhaDeBloco("Copie o link e cole aqui", "Funciona com vídeo, Short, Reel, publicação e playlist.", Simbolo.Colar)
            LinhaDeBloco("Ou compartilhe com o MediaFlow", "No app da rede, toque em Compartilhar. A consulta começa sozinha.", Simbolo.Compartilhar)
            LinhaDeBloco("Escolha vídeo ou áudio", "Nada é baixado até você confirmar.", Simbolo.Baixar)
        }
    }
}

@Composable
private fun LinhaParaRetomar(acao: String, titulo: String, aoClicar: () -> Unit, capa: @Composable () -> Unit) {
    val cores = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clickable(role = Role.Button, onClick = aoClicar)
            .heightIn(min = 64.dp).padding(horizontal = Margem, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(76.dp).aspectRatio(16f / 9), contentAlignment = Alignment.Center) { capa() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
            Text(acao, style = MaterialTheme.typography.titleSmall)
            Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant)
        }
        Icon(Simbolo.Avancar, null, tint = cores.onSurfaceVariant)
    }
}

/** O motivo e, no mesmo bloco, o que fazer com ele. Link que o app não reconhece não ganha outra tentativa. */
@Composable
private fun Falha(mensagem: String, divergente: Origem?, aoTentar: (() -> Unit)?, aoConsultarEm: (Origem) -> Unit) {
    val cores = MaterialTheme.colorScheme
    val texto = if (divergente != null) cores.onSecondaryContainer else cores.onErrorContainer
    Bloco(Modifier.padding(start = Margem, end = Margem, top = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().background(if (divergente != null) cores.secondaryContainer else cores.errorContainer).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(if (divergente != null) Simbolo.Info else Simbolo.Aviso, null, Modifier.size(26.dp), tint = texto)
            Text(
                mensagem, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleSmall, color = texto,
            )
        }
        if (divergente != null) LinhaDeAcao("Consultar no ${divergente.nome}", Simbolo.Buscar) { aoConsultarEm(divergente) }
        else if (aoTentar != null) LinhaDeAcao("Tentar de novo", Simbolo.Atualizar, aoClicar = aoTentar)
    }
}

@Composable
private fun VideoOuPlaylist(aoEscolher: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = Margem, end = Margem, top = 24.dp)) {
        Text(
            "Este link tem um vídeo e uma playlist",
            Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Escolha o que consultar. Nada é baixado até você confirmar.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        LinhaEscolha("Consultar somente este vídeo", Simbolo.Filme, primeira = true) { aoEscolher("video") }
        Spacer(Modifier.height(2.dp))
        LinhaEscolha("Consultar a playlist completa", Simbolo.Camadas, primeira = false) { aoEscolher("playlist") }
    }
}

@Composable
private fun LinhaEscolha(rotulo: String, icone: ImageVector, primeira: Boolean, aoClicar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    Surface(
        onClick = aoClicar, modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = formaSegmento(primeira, !primeira), color = cores.surfaceVariant,
    ) {
        Row(
            Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icone, null)
            Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(Simbolo.Avancar, null, tint = cores.onSurfaceVariant)
        }
    }
}

/** Tela baixa (aparelho pequeno ou na horizontal): a capa vai para o lado, para as opções não saírem da vista. */
@Composable
private fun telaBaixa() = tamanhoDaJanela().height < 700.dp

/** Enquanto a origem responde, o painel já abre o lugar do cartaz e a luz corre pelo traço da logo. */
@Composable
private fun Consultando(painel: () -> Color, modifier: Modifier) {
    Box(
        modifier.fillMaxWidth().sangrar { drawRect(painel()) }.height(if (telaBaixa()) 104.dp else 208.dp)
            .semantics { contentDescription = "Consultando o link"; liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) { MarcaFluindo(Color.White, Modifier.size(if (telaBaixa()) 64.dp else 104.dp)) }
}

/** A mídia encontrada e, abaixo dela, o que pode ser ajustado antes de ir para a fila. */
@Composable
private fun Encontrada(
    consulta: Consulta,
    /** O cartaz continua o topo colorido da página. */
    partePainel: Modifier,
    opcao: Opcao,
    trecho: PedidoTrecho,
    aoMudarTrecho: (PedidoTrecho) -> Unit,
    bloqueio: Bloqueio?,
    aoAutorizar: () -> Unit,
    aoAbrirQualidades: () -> Unit,
    aoTrocarTipo: (Boolean) -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    val grupoQualidade = remember { BringIntoViewRequester() }
    LaunchedEffect(opcao.id) {
        if (opcao.audio && opcao.id != "original") grupoQualidade.bringIntoView()
    }
    Column(Modifier.fillMaxWidth()) {
        Cartaz(consulta, opcao.audio, partePainel)
        Column(Modifier.fillMaxWidth().padding(horizontal = Margem)) {
        Spacer(Modifier.height(16.dp))
        Bloco {
        Celula {
            Text("Formato", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(if (opcao.id == "original") EntreTextos else 12.dp))
            if (opcao.id == "original") {
                Text("Arquivo original · ${opcao.formato.uppercase()}", style = MaterialTheme.typography.bodyLarge)
                DetalhesOpcao(opcao)
            } else Seletor(
                listOf(
                    OpcaoDoSeletor("Vídeo (MP4)", Simbolo.Filme, consulta.opcoes.any { !it.audio }),
                    OpcaoDoSeletor("Áudio", Simbolo.Nota, consulta.opcoes.any { it.audio }),
                ),
                if (opcao.audio) 1 else 0,
            ) { if (opcao.audio != (it == 1)) aoTrocarTipo(it == 1) }
        }
        if (opcao.id != "original") {
            Column(
                Modifier.bringIntoViewRequester(grupoQualidade)
                    .animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada)),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val rotuloQualidade = if (opcao.audio) "Qualidade do áudio" else "Qualidade do vídeo"
                Surface(
                    onClick = aoAbrirQualidades,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                        .semantics {
                            contentDescription = rotuloQualidade
                            role = Role.Button
                        },
                    shape = RectangleShape, color = cores.surfaceVariant,
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                            // O leitor de tela já recebe este rótulo pela descrição do controle.
                            Text(
                                rotuloQualidade, Modifier.clearAndSetSemantics {},
                                style = MaterialTheme.typography.titleSmall,
                            )
                            TrocaVertical(opcao) { atual -> DetalhesOpcao(atual) }
                        }
                        // O que está escolhido fica na ponta, junto da seta que o troca.
                        TrocaVertical(opcao.rotulo) { rotulo -> Text(rotulo, style = MaterialTheme.typography.titleSmall, color = cores.primary) }
                        Icon(Simbolo.Expandir, null, tint = cores.onSurfaceVariant)
                    }
                }
                val observacao = when {
                    opcao.id == "mp3" -> "O bitrate de saída não aumenta a qualidade original."
                    opcao.id == "m4a" -> "Preserva a faixa AAC da origem, sem conversão. Disponível para o áudio inteiro."
                    opcao.compatibilidade == Compatibilidade.Restrita -> "Pode não ser reproduzido em outros aplicativos."
                    !opcao.codecsConfirmados -> "A origem não informou o codec; o arquivo é conferido depois do download."
                    else -> null
                }
                if (observacao != null) {
                    Text(
                        observacao, Modifier.fillMaxWidth().background(cores.surfaceVariant).padding(horizontal = 14.dp, vertical = 11.dp),
                        style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant,
                    )
                }
            }
        }
        Celula { SeletorTrecho(consulta, opcao, trecho, aoMudarTrecho) }
        }
        if (bloqueio != null) {
            Spacer(Modifier.height(12.dp))
            AvisoAcao(
                if (bloqueio == Bloqueio.SemPermissao) "Para baixar, permita o acesso ao armazenamento." else bloqueio.avisoPastaDownloads ?: bloqueio.mensagem,
                acao = if (bloqueio == Bloqueio.SemPermissao) "Permitir" else "Restabelecer acesso",
                grave = false, aoAgir = aoAutorizar,
            )
        }
        }
    }
}

/**
 * A mídia em cartaz: capa de borda a borda e, na mesma peça, o título sobre o
 * tom dela. Vídeo vertical, tela baixa ou falta de imagem põem o texto ao lado.
 */
@Composable
private fun Cartaz(consulta: Consulta, audio: Boolean, modifier: Modifier) {
    val baixa = telaBaixa()
    val semImagem = consulta.miniatura.isBlank()
    val alvo = tomDaCapa(consulta.miniatura.ifBlank { null })
    val tom by animateColorAsState(alvo, tween(Movimento.Longa), label = "tom-do-cartaz")
    TemaDaCapa(alvo) {
        BoxWithConstraints(modifier.fillMaxWidth().sangrar { drawRect(tom) }.padding(horizontal = LocalSangria.current)) {
            val proporcao = if (consulta.vertical) 9f / 16 else 16f / 9
            if (consulta.vertical || semImagem || baixa || maxWidth >= 480.dp) {
                val largura = when {
                    consulta.vertical -> minOf(maxWidth * .32f, if (baixa) 88.dp else 112.dp)
                    semImagem -> 96.dp
                    else -> minOf(maxWidth * .42f, 240.dp)
                }
                Row(Modifier.padding(horizontal = Margem, vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    CapaDaMidia(consulta.miniatura.ifBlank { null }, consulta.duracao, audio, Modifier.width(largura).aspectRatio(proporcao))
                    IdentidadeDaConsulta(consulta, MaterialTheme.typography.titleLarge, Modifier.weight(1f))
                }
            } else {
                Column {
                    CapaDaMidia(consulta.miniatura, consulta.duracao, audio, Modifier.fillMaxWidth().aspectRatio(proporcao), RectangleShape)
                    IdentidadeDaConsulta(
                        consulta, MaterialTheme.typography.headlineSmall,
                        Modifier.fillMaxWidth().padding(start = Margem, end = Margem, top = 18.dp, bottom = 22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun IdentidadeDaConsulta(consulta: Consulta, estiloTitulo: TextStyle, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(consulta.titulo, Modifier.semantics { heading() }, style = estiloTitulo)
        if (consulta.autor.isNotBlank()) {
            Text(consulta.autor, style = MaterialTheme.typography.bodyMedium)
        }
        LinhaDeOrigem(
            consulta.idOrigem,
            listOfNotNull(
                consulta.plataforma, consulta.visualizacoes.takeIf { it >= 0 }?.let(::visualizacoes),
                dataPublicacao(consulta.publicacao).ifBlank { null },
            ),
        )
    }
}

/** Origem, visualizações e data: cada dado desce inteiro para a linha seguinte quando não cabe. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinhaDeOrigem(idOrigem: String, dados: List<String>) {
    FlowRow(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        dados.forEachIndexed { i, dado ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (i == 0) Origem.porId(idOrigem)?.let { IconeOrigem(it, tamanho = 14.dp) }
                Text(dado, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DetalhesOpcao(opcao: Opcao) {
    val dados = buildList {
        if (opcao.larguraPixels > 0 && opcao.alturaPixels > 0) add("${opcao.larguraPixels} × ${opcao.alturaPixels}")
        if (opcao.tamanho > 0) add("${if (opcao.id == "original") "" else "≈ "}${tamanho(opcao.tamanho)}")
    }
    if (dados.isNotEmpty()) {
        Text(
            dados.joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
internal fun coresDoCampo(focusedBorderColor: Color = Color.Unspecified): TextFieldColors {
    val cores = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = cores.surface,
        unfocusedContainerColor = cores.surface,
        errorContainerColor = cores.surface,
        focusedBorderColor = focusedBorderColor,
        unfocusedBorderColor = cores.outlineVariant,
        focusedLeadingIconColor = cores.primary,
        unfocusedLeadingIconColor = cores.onSurfaceVariant,
    )
}
