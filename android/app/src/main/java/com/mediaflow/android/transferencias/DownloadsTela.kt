package com.mediaflow.android.transferencias

import com.mediaflow.android.ui.EntreTextos
import com.mediaflow.android.ui.lugarNaLista
import com.mediaflow.android.ui.FolhaDeConfirmacao
import com.mediaflow.android.ui.pressionavel
import com.mediaflow.android.ui.SetaDeAbrir
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.ui.Acoes
import com.mediaflow.android.ui.AlvoMinimo
import com.mediaflow.android.ui.AvisoAcao
import com.mediaflow.android.ui.BarraDownload
import com.mediaflow.android.ui.CabecalhoSecao
import com.mediaflow.android.ui.CapaDaMidia
import com.mediaflow.android.ui.FimDeBloco
import com.mediaflow.android.ui.FormaBloco
import com.mediaflow.android.ui.InicioDeBloco
import com.mediaflow.android.ui.FormaCapa
import com.mediaflow.android.ui.PilhaDeCapas
import com.mediaflow.android.ui.IconeOrigem
import com.mediaflow.android.ui.MarcaConcluido
import com.mediaflow.android.ui.LocalFolga
import com.mediaflow.android.ui.Margem
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.Miniatura
import com.mediaflow.android.ui.TemaDaCapa
import com.mediaflow.android.ui.haQuanto
import com.mediaflow.android.ui.imagemDaLinha
import com.mediaflow.android.ui.restante
import com.mediaflow.android.ui.semQuebra
import com.mediaflow.android.ui.sucesso
import com.mediaflow.android.ui.sucessoContainer
import com.mediaflow.android.ui.tamanho
import com.mediaflow.android.ui.tomDaCapa

/** O que a tela Baixar mostra e faz com as tarefas: na fila, em andamento, playlists e histórico. */
internal class Transferencias(
    /** Todas as tarefas: as concluídas só contam no resumo das playlists. */
    val midias: List<Midia>,
    val imagem: (Midia) -> Any?,
    val aoCancelar: (Midia) -> Unit,
    val aoDetalhar: (Midia) -> Unit,
    val aoRepetir: (Midia) -> Unit,
    val aoExcluir: (Midia) -> Unit,
    val aoLimpar: () -> Unit,
    val aoCancelarGrupo: (String) -> Unit,
    val aoRepetirGrupo: (String) -> Unit,
    val aoDescartarGrupo: (String) -> Unit,
    /** Motivo que impede os downloads de começar, com a ação que resolve. */
    val bloqueio: Bloqueio?,
    val aoAutorizar: () -> Unit,
    /** Rótulo da ação de notificações quando elas não estão autorizadas. */
    val acaoNotificacoes: String?,
    val aoNotificacoes: () -> Unit,
    /** Downloads que acabaram de terminar: ficam alguns segundos no lugar, com a confirmação, antes de sair. */
    val concluidos: Set<String>,
    val aoAbrirConcluido: (Midia) -> Unit,
    /** Chave ([chaveEmDownloads]) do que acabou de ser adicionado: a lista vai até ela e a destaca por um instante. */
    val chegada: String?,
    /** Últimos arquivos prontos: quem sai da lista de cima continua à mão aqui. */
    val recentes: List<Midia> = emptyList(),
    val aoVerBiblioteca: () -> Unit = {},
) {
    private val pendentes = midias.count { it.estado == Estado.Pendente }
    // Acesso perdido ou pasta indisponível já têm o aviso geral no topo do app; aqui, só a falta de autorização.
    val avisarPermissao = bloqueio == Bloqueio.SemPermissao && pendentes > 0
    val avisarNotificacoes = acaoNotificacoes != null && (pendentes > 0 || midias.any { it.estado.ativo })
    val avisos = listOf(avisarPermissao, avisarNotificacoes).count { it }
}

/** Linhas prontas para a lista, com as playlists que a pessoa abriu. */
internal class EntradasDeTransferencia(val linhas: List<EntradaDeTransferencia>, val aoAlternarGrupo: (String) -> Unit) {
    /** Primeiro uso: nem tarefas nem arquivos. */
    val semTarefas = linhas.isEmpty()
    /** Nada na fila nem em andamento: o que resta é histórico e arquivos prontos. */
    val nadaEmCurso = linhas.none { (it is EntradaDeTransferencia.Grupo && it.itens.any(::andando)) || it is EntradaDeTransferencia.Tarefa && !it.noGrupo && !it.midia.estado.repetir }
}

@Composable
internal fun lembrarEntradas(dados: Transferencias?, focada: Boolean): EntradasDeTransferencia {
    var expandidos by rememberSaveable { mutableStateOf(listOf<String>()) }
    val linhas = remember(dados?.midias, dados?.concluidos, dados?.recentes, focada, expandidos) {
        if (dados == null) emptyList() else montarEntradas(dados.midias, dados.concluidos, dados.recentes, expandidos, focada)
    }
    return EntradasDeTransferencia(linhas) { grupo -> expandidos = if (grupo in expandidos) expandidos - grupo else expandidos + grupo }
}

/** Leva a lista até a linha recém-chegada, só se ela não estiver à vista depois que o resultado se recolher. */
@Composable
internal fun AcompanharChegada(chegada: String?, linhas: List<EntradaDeTransferencia>, lista: LazyListState, linhasAntes: Int) {
    val coberto by rememberUpdatedState(with(LocalDensity.current) { LocalFolga.current.roundToPx() })
    val atuais by rememberUpdatedState(linhas)
    val antes by rememberUpdatedState(linhasAntes)
    LaunchedEffect(chegada) {
        if (chegada == null) return@LaunchedEffect
        // A tela pode compor antes de a lista receber a tarefa.
        snapshotFlow { atuais.any { it.chave == chegada } }.first { it }
        lista.animateScrollToItem(0)
        delay(Movimento.Longa.toLong())
        val posicao = atuais.indexOfFirst { it.chave == chegada }.takeIf { it >= 0 }?.plus(antes) ?: return@LaunchedEffect
        val medidas = lista.layoutInfo
        val linha = medidas.visibleItemsInfo.firstOrNull { it.key == chegada }
        if (linha == null || linha.offset + linha.size > medidas.viewportEndOffset - coberto) lista.animateScrollToItem((posicao - 1).coerceAtLeast(0))
    }
}

internal fun LazyListScope.listaDeTransferencias(dados: Transferencias, entradas: EntradasDeTransferencia) {
    val entrada = tween<Float>(Movimento.Media, easing = Movimento.Entrada)
    val saida = tween<Float>(Movimento.Longa, easing = Movimento.Saida)
    if (dados.avisarPermissao) {
        item("bloqueio", contentType = "aviso") {
            AvisoAcao(
                "Os downloads aguardam o acesso ao armazenamento.", lugarNaLista().padding(start = Margem, end = Margem, top = 16.dp),
                acao = "Permitir", aoAgir = dados.aoAutorizar,
            )
        }
    }
    if (dados.avisarNotificacoes) {
        item("notificacoes", contentType = "aviso") {
            AvisoAcao(
                "Notificações desativadas. Acompanhe o progresso nesta tela.", lugarNaLista().padding(start = Margem, end = Margem, top = 16.dp),
                acao = dados.acaoNotificacoes, grave = false, aoAgir = dados.aoNotificacoes,
            )
        }
    }
    // Um bloco só para todas as seções: a tarefa muda de seção sem mudar de linha, e o estado dela vai junto.
    items(entradas.linhas, key = { it.chave }, contentType = { it.tipo }) { item ->
        when (item) {
            is EntradaDeTransferencia.Titulo -> CabecalhoSecao(
                item.texto, lugarNaLista().padding(start = Margem, end = 8.dp, top = if (item === entradas.linhas.first()) 12.dp else 16.dp), contagem = item.contagem,
                acao = if (item.limpavel) ({ TextButton(onClick = dados.aoLimpar) { Text("Limpar") } }) else null,
            )
            is EntradaDeTransferencia.Tarefa -> LinhaDaMidia(
                item.midia, imagemDaTransferencia(item.midia, dados.imagem), item.midia.id in dados.concluidos, item.chave == dados.chegada, dados,
                lugarNaLista(entrada, saida).then(
                    if (item.noGrupo) Modifier.padding(start = Margem, end = Margem, top = 2.dp, bottom = if (item.ultima) 3.dp else 0.dp)
                        .clip(if (item.ultima) FimDeBloco else RectangleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                    else Modifier.padding(horizontal = Margem, vertical = 3.dp).clip(FormaBloco).background(MaterialTheme.colorScheme.surfaceVariant),
                ),
                item.noGrupo, item.erroNoGrupo,
            )
            is EntradaDeTransferencia.Recentes -> Recentes(item.itens, dados, lugarNaLista().padding(top = if (item === entradas.linhas.first()) 12.dp else 16.dp))
            is EntradaDeTransferencia.Grupo -> Box(lugarNaLista().padding(start = Margem, end = Margem, top = 3.dp, bottom = if (item.continua) 0.dp else 3.dp).clip(if (item.continua) InicioDeBloco else FormaBloco).background(MaterialTheme.colorScheme.surfaceVariant).destacar(item.chave == dados.chegada)) {
                CabecalhoGrupo(
                    item.itens, dados.imagem, item.erro, item.aberto, { entradas.aoAlternarGrupo(item.id) },
                    { dados.aoCancelarGrupo(item.id) }, { dados.aoRepetirGrupo(item.id) }, { dados.aoDescartarGrupo(item.id) },
                )
            }
        }
    }
}

/** Linha da lista de transferências. A chave de uma tarefa é sempre o id dela, em qualquer seção. */
internal sealed interface EntradaDeTransferencia {
    val chave: String
    val tipo: String

    data class Titulo(override val chave: String, val texto: String, val contagem: Int? = null, val limpavel: Boolean = false) : EntradaDeTransferencia {
        override val tipo get() = "titulo"
    }

    /** [ultima] fecha o bloco da playlist; [erroNoGrupo] diz que o motivo da falha já está no cabeçalho dela. */
    data class Tarefa(val midia: Midia, val noGrupo: Boolean, val ultima: Boolean = false, val erroNoGrupo: Boolean = false) : EntradaDeTransferencia {
        override val chave get() = midia.id
        override val tipo get() = "tarefa"
    }

    data class Recentes(val itens: List<Midia>) : EntradaDeTransferencia {
        override val chave get() = "recentes"
        override val tipo get() = "recentes"
    }

    /** [continua]: há itens logo abaixo, presos ao mesmo bloco. */
    data class Grupo(val id: String, val itens: List<Midia>, val aberto: Boolean, val erro: String?, val continua: Boolean) : EntradaDeTransferencia {
        override val chave get() = chaveDoGrupo(id)
        override val tipo get() = "grupo"
    }
}

private fun chaveDoGrupo(grupo: String) = "grupo-$grupo"

/** Onde uma tarefa nova aparece em Downloads: na própria linha ou na da playlist dela. */
internal fun chaveEmDownloads(midia: Midia): String = if (midia.grupo.isBlank()) midia.id else chaveDoGrupo(midia.grupo)

/** Ainda vai acontecer algo com esta tarefa. */
private fun andando(midia: Midia) = midia.estado == Estado.Pendente || midia.estado.ativo

/** O motivo que se repete em todas as falhas da playlist: dito uma vez, no cabeçalho dela. */
internal fun erroComum(itens: List<Midia>): String? =
    itens.filter { it.estado == Estado.Falhou }.map { it.erro }.takeIf { it.size > 1 }?.distinct()?.singleOrNull()?.takeIf { it.isNotBlank() }

/** As seções na ordem da tela. Cada tarefa entra uma única vez, então as chaves não se repetem. */
private fun montarEntradas(midias: List<Midia>, concluidos: Set<String>, recentes: List<Midia>, expandidos: List<String>, focada: Boolean): List<EntradaDeTransferencia> = buildList {
    fun emCurso(midia: Midia) = midia.estado.ativo || (midia.estado == Estado.Disponivel && midia.id in concluidos)
    fun tarefas(itens: List<Midia>) = itens.forEach { add(EntradaDeTransferencia.Tarefa(it, noGrupo = false)) }

    val ativas = midias.filter { emCurso(it) }
    if (ativas.isNotEmpty()) {
        add(EntradaDeTransferencia.Titulo("ativas", if (ativas.any { it.estado.ativo }) "Em andamento" else "Concluído"))
        tarefas(ativas)
    }
    val fila = midias.filter { it.estado == Estado.Pendente && it.grupo.isBlank() }
    if (fila.isNotEmpty()) {
        add(EntradaDeTransferencia.Titulo("fila", "Na fila", fila.size))
        tarefas(fila)
    }
    val (gruposAndando, gruposParados) = midias.filter { it.grupo.isNotBlank() }.groupBy { it.grupo }
        .filterValues { itens -> itens.any { it.estado != Estado.Disponivel } }.toList().partition { (_, itens) -> itens.any(::andando) }
    fun grupos(titulo: EntradaDeTransferencia.Titulo, lista: List<Pair<String, List<Midia>>>) {
        if (lista.isEmpty()) return
        add(titulo)
        lista.forEach { (grupo, itens) ->
            val aberto = grupo in expandidos
            val erro = itens.firstOrNull { it.estado == Estado.Pendente && it.erro.isNotBlank() && it.pendente.isBlank() }?.erro ?: erroComum(itens)
            val visiveis = if (aberto) itens.filterNot { emCurso(it) }.sortedBy { it.posicao } else emptyList()
            add(EntradaDeTransferencia.Grupo(grupo, itens, aberto, erro, continua = visiveis.isNotEmpty()))
            visiveis.forEachIndexed { i, midia ->
                add(EntradaDeTransferencia.Tarefa(midia, noGrupo = true, ultima = i == visiveis.lastIndex, erroNoGrupo = erro != null && midia.erro == erro))
            }
        }
    }
    grupos(EntradaDeTransferencia.Titulo("playlists", "Playlists"), gruposAndando)
    if (focada) return@buildList
    // O que deu certo vem antes do que parou.
    recentes.filterNot { it.id in concluidos }.takeIf { it.isNotEmpty() }?.let { add(EntradaDeTransferencia.Recentes(it)) }
    grupos(EntradaDeTransferencia.Titulo("playlists-paradas", "Playlists não concluídas"), gruposParados)
    val historico = midias.filter { it.estado.repetir && it.grupo.isBlank() }.asReversed()
    if (historico.isNotEmpty()) {
        add(EntradaDeTransferencia.Titulo("historico", "Histórico", historico.size, limpavel = true))
        tarefas(historico)
    }
}

/**
 * Os últimos arquivos prontos num mosaico: o mais novo em destaque e os dois
 * anteriores ao lado, sem nada cortado na borda. O resto está na biblioteca.
 */
@Composable
private fun Recentes(itens: List<Midia>, dados: Transferencias, modifier: Modifier) {
    val agora by produceState(System.currentTimeMillis(), itens) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000)
        }
    }
    Column(modifier) {
        CabecalhoSecao("Últimos baixados", Modifier.padding(start = Margem, end = 8.dp, bottom = 4.dp)) {
            TextButton(onClick = dados.aoVerBiblioteca) { Text("Ver todos") }
        }
        @Composable
        fun peca(midia: Midia, grande: Boolean, forma: Modifier) = key(midia.id) {
            PecaRecente(midia, imagemDaLinha(midia, dados.imagem), haQuanto(midia.concluido, agora), grande, forma) { dados.aoAbrirConcluido(midia) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Margem).height(224.dp).clip(FormaBloco), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            peca(itens[0], true, Modifier.weight(if (itens.size > 2) 1.75f else 1f).fillMaxHeight())
            if (itens.size == 2) peca(itens[1], true, Modifier.weight(1f).fillMaxHeight())
            else if (itens.size > 2) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                peca(itens[1], false, Modifier.weight(1f).fillMaxWidth())
                peca(itens[2], false, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** A capa ocupa a peça inteira e se desfaz no próprio tom embaixo, onde fica o texto. */
@Composable
private fun PecaRecente(midia: Midia, imagem: Any?, quando: String, grande: Boolean, modifier: Modifier, aoAbrir: () -> Unit) {
    val alvo = tomDaCapa(imagem)
    val tom by animateColorAsState(alvo, tween(Movimento.Longa), label = "tom-recente")
    val interacao = remember { MutableInteractionSource() }
    TemaDaCapa(alvo) {
        val cores = MaterialTheme.colorScheme
        Box(
            modifier.pressionavel(interacao, .97f).drawBehind { drawRect(tom) }.clickable(
                interacao, ripple(), onClickLabel = if (midia.audio) "Tocar" else "Reproduzir", role = Role.Button, onClick = aoAbrir,
            ),
        ) {
            Miniatura(imagem, 0, midia.audio, Modifier.matchParentSize(), RectangleShape)
            Box(Modifier.matchParentSize().drawBehind {
                val inicio = if (grande) .38f else .3f
                drawRect(Brush.verticalGradient(inicio to tom.copy(alpha = 0f), (if (grande) .74f else .72f) to tom.copy(alpha = .9f), 1f to tom))
            })
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(if (grande) 14.dp else 10.dp),
                verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                    Text(
                        midia.titulo, style = if (grande) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
                        maxLines = if (grande) 2 else 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (grande) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        midia.origemConhecida?.let { IconeOrigem(it, tamanho = 13.dp, cor = cores.onSurfaceVariant) }
                        val formato = if (midia.audio) midia.formato.uppercase() else midia.qualidadeExibida.ifBlank { midia.formato.uppercase() }
                        Text(
                            semQuebra(listOf(formato, quando).filter { it.isNotBlank() }.joinToString(", ")),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = cores.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // A peça inteira é o botão; o símbolo só diz o que acontece.
                if (grande) Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(if (midia.audio) Simbolo.Nota else Simbolo.Reproduzir, null, Modifier.size(22.dp), tint = tom)
                }
            }
        }
    }
}

/**
 * Imagem da tarefa, também no áudio. A primeira encontrada fica até a linha
 * sair: trocar o endereço pelo arquivo no meio do download faria a capa piscar.
 */
@Composable
private fun imagemDaTransferencia(midia: Midia, imagem: (Midia) -> Any?): Any? {
    val inicial = midia.miniatura.takeIf { it.isNotBlank() && midia.estado != Estado.Disponivel }
    val valor by produceState<Any?>(inicial, midia.id, midia.miniatura, midia.estado, imagem) {
        if (value == null) value = withContext(Dispatchers.IO) { imagem(midia) }
    }
    return valor
}

/** Fundo que marca a linha recém-chegada e se desfaz sozinho; não ocupa espaço nem bloqueia o toque. */
@Composable
private fun Modifier.destacar(ativo: Boolean): Modifier {
    val cor = MaterialTheme.colorScheme.primaryContainer
    val forca = animateFloatAsState(if (ativo) 1f else 0f, tween(Movimento.Longa * 2), label = "destaque")
    return drawBehind { if (forca.value > 0f) drawRect(cor, alpha = forca.value) }
}

/**
 * Uma tarefa em qualquer momento: na fila, em andamento, concluída ou
 * encerrada. Capa, título e formato não saem do lugar; só o estado muda e,
 * durante a transferência, os números se abrem embaixo. Ao terminar
 * ([recemConcluida]), a barra enche, o visto aparece sobre a capa e a ação de
 * tocar entra; alguns segundos depois a linha sai.
 */
@Composable
private fun LinhaDaMidia(
    midia: Midia, imagem: Any?, recemConcluida: Boolean, recemChegada: Boolean, dados: Transferencias, modifier: Modifier = Modifier,
    noGrupo: Boolean = false, erroNoGrupo: Boolean = false,
) {
    val cores = MaterialTheme.colorScheme
    val concluida = midia.estado == Estado.Disponivel && recemConcluida
    val comDetalhes = midia.estado.ativo || concluida
    Column(modifier.fillMaxWidth().destacar(recemChegada).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(if (noGrupo) 88.dp else 112.dp).aspectRatio(16f / 9)) {
                if (noGrupo) Miniatura(imagem, midia.duracao, midia.audio, Modifier.matchParentSize())
                else CapaDaMidia(imagem, midia.duracao, midia.audio, Modifier.matchParentSize())
                androidx.compose.animation.AnimatedVisibility(
                    visible = concluida, modifier = Modifier.matchParentSize(),
                    enter = fadeIn(tween(Movimento.Media)), exit = fadeOut(),
                ) {
                    Box(Modifier.fillMaxSize().clip(FormaCapa).background(Color.Black.copy(alpha = .45f)), contentAlignment = Alignment.Center) {
                        MarcaConcluido(cores.sucesso, tamanho = 30.dp, corVisto = cores.sucessoContainer)
                    }
                }
            }
            // Quem usa leitor de tela sabe que o pedido entrou pelo estado da própria linha.
            ResumoDaMidia(midia, Modifier.weight(1f), anunciar = recemChegada, noGrupo, erroNoGrupo)
            if (midia.estado == Estado.Pendente || midia.estado.ativo) {
                IconButton(onClick = { dados.aoCancelar(midia) }, enabled = midia.estado != Estado.Cancelando) {
                    Icon(Simbolo.Fechar, "Cancelar ${midia.titulo}")
                }
            } else if (!concluida) {
                Acoes(
                    "Ações de ${midia.titulo}", listOfNotNull(
                        ("Tentar novamente" to { dados.aoRepetir(midia) }).takeIf { midia.podeRepetir },
                        "Detalhes da tarefa" to { dados.aoDetalhar(midia) },
                        ("Excluir arquivo preservado" to { dados.aoExcluir(midia) }).takeIf { midia.preservada },
                    ),
                )
            }
        }
        // Ao recolher, os números ficam como estavam, em vez de zerar no meio da saída.
        var mostrada by remember { mutableStateOf(midia) }
        if (comDetalhes) mostrada = midia
        AnimatedVisibility(
            comDetalhes,
            enter = expandVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeIn(tween(Movimento.Media)),
            exit = shrinkVertically(tween(Movimento.Media, easing = Movimento.Entrada)) + fadeOut(tween(Movimento.Curta)),
        ) { DetalheDaTransferencia(mostrada, dados.aoAbrirConcluido) }
    }
}

/** Progresso, recebido, velocidade e tempo restante só quando informados; no fim, a confirmação e a ação de abrir. */
@Composable
private fun DetalheDaTransferencia(midia: Midia, aoAbrir: (Midia) -> Unit) {
    val cores = MaterialTheme.colorScheme
    val concluida = midia.estado == Estado.Disponivel
    val dados = midia.transferencia
    val progresso = dados.progresso.takeIf { midia.estado == Estado.Baixando }
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp, end = 12.dp)
            .animateContentSize(tween(Movimento.Media, easing = Movimento.Entrada)),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // O progresso chega a cada 200 ms; a barra desliza entre as leituras em vez de saltar.
        BarraDownload(progresso, concluida = concluida, corConcluida = cores.sucesso)
        if (concluida) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    semQuebra(listOf("Salvo na biblioteca", tamanho(midia.tamanho).takeIf { midia.tamanho > 0 }.orEmpty())
                        .filter { it.isNotBlank() }.joinToString(" · ")),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cores.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = { aoAbrir(midia) }, modifier = Modifier.heightIn(min = AlvoMinimo),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = cores.sucessoContainer, contentColor = cores.sucesso),
                ) {
                    Icon(Simbolo.Reproduzir, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (midia.audio) "Tocar" else "Reproduzir")
                }
            }
        } else {
            // Só números informados pela transferência; o estado já aparece no resumo.
            val esquerda = listOfNotNull(
                progresso?.let { "${(it * 100).roundToInt().coerceAtMost(99)}%" },
                dados.restante?.let { "≈ ${restante(it)} restantes" },
            )
            if (esquerda.isNotEmpty() || dados.velocidade > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Medida(esquerda.joinToString(" · "), Modifier.weight(1f))
                    if (dados.velocidade > 0) Medida("${tamanho(dados.velocidade)}/s")
                }
            }
            if (dados.recebido > 0) {
                Medida(
                    when {
                        dados.total <= 0 -> "${tamanho(dados.recebido)} recebidos"
                        dados.estimado -> "${tamanho(dados.recebido)} de ≈ ${tamanho(dados.total)}"
                        else -> "${tamanho(dados.recebido)} de ${tamanho(dados.total)}"
                    },
                )
            }
        }
    }
}

/** "8 de 24 concluídos · 1 em andamento · 2 com falha · 13 aguardando": itens, não bytes. */
internal fun resumirGrupo(itens: List<Midia>): String {
    val concluidos = itens.count { it.estado == Estado.Disponivel }
    val partes = mutableListOf("$concluidos de ${itens.size} concluídos")
    itens.count { it.estado.ativo }.takeIf { it > 0 }?.let { partes += "$it em andamento" }
    itens.count { it.estado == Estado.Falhou || it.estado == Estado.Interrompido }.takeIf { it > 0 }?.let { partes += "$it com falha" }
    itens.count { it.estado == Estado.Cancelado }.takeIf { it > 0 }?.let { partes += "$it ${if (it == 1) "cancelado" else "cancelados"}" }
    itens.count { it.estado == Estado.Pendente }.takeIf { it > 0 }?.let { partes += "$it aguardando" }
    return partes.joinToString(" · ")
}

@Composable
private fun CabecalhoGrupo(
    itens: List<Midia>, imagem: (Midia) -> Any?, erro: String?, aberto: Boolean, aoAlternar: () -> Unit, aoCancelar: () -> Unit, aoRepetir: () -> Unit, aoDescartar: () -> Unit,
) {
    val titulo = itens.first().grupoTitulo.ifBlank { "Playlist" }
    val restantes = itens.any { it.estado == Estado.Pendente || (it.estado.ativo && it.estado != Estado.Cancelando) }
    val falhas = itens.any { it.podeRepetir }
    val descartar = itens.none { it.estado.ativo || it.estado == Estado.Pendente } && itens.any { it.podeDescartarTarefa }
    var confirmarDescarte by remember { mutableStateOf(false) }
    if (confirmarDescarte) {
        FolhaDeConfirmacao(
            "Remover esta playlist da lista?", "Saem só os downloads que não terminaram. Os arquivos já baixados continuam na biblioteca.",
            "Remover da lista", Simbolo.Excluir, { confirmarDescarte = false }, aoAgir = aoDescartar,
        )
    }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = AlvoMinimo),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PilhaDeCapas(itens, imagem)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val formato = itens.map { it.formatoQualidade }.distinct().singleOrNull().orEmpty()
                val origem = itens.first().origemConhecida
                if (formato.isNotEmpty() || origem != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    origem?.let { IconeOrigem(it, tamanho = 14.dp) }
                    Medida(formato.ifEmpty { origem?.nome.orEmpty() })
                }
                Medida(resumirGrupo(itens))
                val concluidos = itens.count { it.estado == Estado.Disponivel }
                // Sem nada pronto nem por vir, uma barra vazia só faria ruído.
                if (restantes || concluidos > 0) LinearProgressIndicator(progress = { concluidos.toFloat() / itens.size }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
            }
            IconButton(onClick = aoAlternar) {
                SetaDeAbrir(aberto, if (aberto) "Recolher a playlist $titulo" else "Expandir a playlist $titulo")
            }
        }
        // Na largura toda: ao lado da capa, a frase ficaria espremida com a fonte ampliada.
        if (erro != null) Text(erro, Modifier.padding(top = 10.dp, end = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (restantes || falhas || descartar) {
            FlowRow(Modifier.fillMaxWidth().offset(x = (-12).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (restantes) TextButton(onClick = aoCancelar, Modifier.heightIn(min = AlvoMinimo)) { Text("Cancelar restantes") }
                if (falhas) TextButton(onClick = aoRepetir, Modifier.heightIn(min = AlvoMinimo)) { Text("Repetir itens") }
                if (descartar) TextButton(onClick = { confirmarDescarte = true }, Modifier.heightIn(min = AlvoMinimo)) { Text("Remover") }
            }
        }
    }
}

@Composable
private fun ResumoDaMidia(midia: Midia, modifier: Modifier, anunciar: Boolean, noGrupo: Boolean, erroNoGrupo: Boolean) {
    val cores = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(EntreTextos)) {
        Text(midia.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        // Dentro da playlist, origem e formato já valem para o conjunto.
        if (!noGrupo && (midia.formatoQualidade.isNotEmpty() || midia.origemConhecida != null)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                midia.origemConhecida?.let { IconeOrigem(it, tamanho = 14.dp) }
                Medida(midia.formatoQualidade.ifEmpty { midia.origemConhecida?.nome.orEmpty() })
            }
        }
        // Reserva a cor de erro para estados que exigem atenção.
        val estado = when {
            midia.estado == Estado.Pendente && midia.pendente.isNotBlank() -> "Baixado; aguardando a pasta de downloads"
            midia.estado == Estado.Pendente && midia.fonte.isNotBlank() -> "Baixado; aguardando o recorte"
            // Conexão que caiu ou limite da origem: o aviso já diz quando tenta de novo.
            midia.estado == Estado.Pendente && midia.erro.isNotBlank() && !erroNoGrupo -> midia.erro
            midia.estado == Estado.Pendente -> "Na fila"
            midia.estado.ativo && midia.estado != Estado.Cancelando && midia.fonte.isNotBlank() -> "Recortando o trecho"
            else -> midia.estado.rotulo
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (midia.estado == Estado.Falhou) Icon(Simbolo.Aviso, null, Modifier.size(14.dp), tint = cores.error)
            Text(
                estado, if (anunciar) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    midia.estado == Estado.Falhou -> cores.error
                    midia.estado == Estado.Disponivel -> cores.sucesso
                    midia.estado.ativo -> cores.primary
                    else -> cores.onSurfaceVariant
                },
            )
        }
        if (midia.erro.isNotBlank() && midia.estado != Estado.Pendente && !erroNoGrupo) {
            Text(midia.erro, style = MaterialTheme.typography.bodySmall, color = cores.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Medida(texto: String, modifier: Modifier = Modifier) = Text(
    // A linha só quebra entre uma medida e outra: "3 com falha" fica inteiro.
    texto.split(" · ").joinToString(" · ") { it.replace(' ', '\u00A0') }, modifier, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
