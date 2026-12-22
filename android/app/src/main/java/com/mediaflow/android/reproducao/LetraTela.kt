package com.mediaflow.android.reproducao

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.ui.BotaoPrincipal
import com.mediaflow.android.ui.BotaoSecundario
import com.mediaflow.android.ui.CampoDaFolha
import com.mediaflow.android.ui.Folha
import com.mediaflow.android.ui.FormaBotao
import com.mediaflow.android.ui.Movimento
import com.mediaflow.android.ui.Simbolo
import com.mediaflow.android.ui.TituloDaFolha
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** O que o player precisa para mostrar e mudar letras. */
internal class AcessoALetras(val versao: StateFlow<Int>, val ler: suspend (String) -> Letra?, val texto: (String) -> String, val guardar: (String, String) -> Unit)

internal fun letrasDaBiblioteca(biblioteca: Biblioteca, aoFalhar: () -> Unit) = AcessoALetras(
    biblioteca.letras.versao, { id -> biblioteca.midias.value.firstOrNull { it.id == id }?.let { biblioteca.letra(it) } },
    { id -> biblioteca.letras.texto(id).orEmpty() }, { id, texto -> try { biblioteca.letras.guardar(id, texto) } catch (_: IOException) { aoFalhar() } },
)

private const val AdiantoMs = 180L

/**
 * A letra no lugar da capa. Com tempos, acompanha a música e um toque leva a
 * ela; sem eles, rola como um texto. Rolar com o dedo solta a letra por alguns
 * segundos, e depois ela volta para a linha cantada.
 */
@Composable
internal fun PainelDaLetra(letras: AcessoALetras, reprodutor: Reprodutor, estado: EstadoMusica, tom: Color, aoEditar: (String) -> Unit) {
    val id = estado.atual?.id ?: return
    val versao by letras.versao.collectAsState()
    var pronta by remember(id) { mutableStateOf(false) }
    val letra by produceState<Letra?>(null, id, versao) { value = letras.ler(id); pronta = true }
    // Cobre a capa inteira: a letra não disputa leitura com a imagem.
    Box(Modifier.fillMaxSize().background(tom)) {
        val atual = letra
        when {
            atual != null && pronta -> key(id, atual) { Linhas(atual, reprodutor, estado, tom) }
            pronta -> SemLetra { aoEditar(id) }
        }
    }
}

@Composable
private fun SemLetra(aoEditar: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(top = 56.dp), verticalArrangement = Arrangement.Center,
) {
    val cores = MaterialTheme.colorScheme
    Text("Sem letra para esta faixa", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineSmall)
    Text(
        "Ela vem com o download quando o vídeo tem legenda publicada. Você também pode colar a sua.",
        Modifier.padding(top = 8.dp, bottom = 18.dp), style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant,
    )
    FilledTonalButton(
        aoEditar, Modifier.heightIn(min = 48.dp), shape = FormaBotao, contentPadding = PaddingValues(horizontal = 18.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = cores.primaryContainer, contentColor = cores.onPrimaryContainer),
    ) {
        Icon(Simbolo.Renomear, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Adicionar a letra", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Linhas(letra: Letra, reprodutor: Reprodutor, estado: EstadoMusica, tom: Color) {
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var cantada by remember { mutableIntStateOf(letra.linhaEm(reprodutor.posicao() + AdiantoMs)) }
    if (letra.sincronizada) LaunchedEffect(ciclo, estado.tocando, estado.saltos, estado.ligada) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                cantada = letra.linhaEm(reprodutor.posicao() + AdiantoMs)
                if (!estado.tocando) break
                delay(120)
            }
        }
    }
    // Quem está lendo não toca na tela: ela não apaga no meio da música.
    val vista = LocalView.current
    DisposableEffect(vista, estado.tocando) {
        vista.keepScreenOn = estado.tocando && letra.sincronizada
        onDispose { vista.keepScreenOn = false }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val lista = rememberLazyListState(cantada.coerceAtLeast(0))
        var solta by remember { mutableIntStateOf(0) }
        var seguindo by remember { mutableStateOf(true) }
        LaunchedEffect(lista) { lista.interactionSource.interactions.collect { if (it is DragInteraction.Start) { seguindo = false; solta++ } } }
        LaunchedEffect(solta, lista.isScrollInProgress) { if (!seguindo && !lista.isScrollInProgress) { delay(4_000); seguindo = true } }
        if (letra.sincronizada) LaunchedEffect(cantada, seguindo) { if (seguindo) lista.animateScrollToItem(cantada.coerceAtLeast(0)) }
        LazyColumn(
            Modifier.fillMaxSize().semantics { contentDescription = "Letra da música" }.drawWithContent {
                drawContent()
                // As linhas nascem e somem no tom, longe do cabeçalho e dos controles.
                val cima = size.height * .26f
                drawRect(Brush.verticalGradient(0f to tom, .55f to tom, 1f to tom.copy(alpha = 0f), endY = cima), size = size.copy(height = cima))
            },
            state = lista,
            // A linha cantada para um pouco acima do meio.
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = maxHeight * .34f, bottom = maxHeight * .6f),
            verticalArrangement = Arrangement.spacedBy(if (letra.sincronizada) 4.dp else 0.dp),
        ) {
            itemsIndexed(letra.linhas) { i, linha ->
                if (linha.ms == null) Text(
                    linha.texto, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (linha.texto.isEmpty()) 6.dp else 3.dp), style = MaterialTheme.typography.titleMedium,
                ) else {
                    val forca by animateFloatAsState(if (i == cantada) 1f else .5f, tween(Movimento.Media), label = "linha")
                    Text(
                        linha.texto.ifEmpty { "♪" },
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Tocar daqui") { seguindo = true; reprodutor.buscar(linha.ms) }
                            .heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 8.dp, vertical = 6.dp).graphicsLayer { alpha = forca },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            }
        }
    }
}

/** A letra como texto: colar, escrever, corrigir ou trazer de um arquivo. */
@Composable
internal fun FolhaDaLetra(guardada: String, aoGuardar: (String) -> Unit, aoFechar: () -> Unit) = Folha(aoFechar) { sair ->
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var texto by rememberSaveable { mutableStateOf(guardada) }
    var falhou by remember { mutableStateOf(false) }
    val arquivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) escopo.launch { lerTexto(contexto, uri).let { falhou = it == null; if (it != null) texto = it } }
    }
    TituloDaFolha("Letra", "Se as linhas começarem com o tempo, como [01:23.45], ela acompanha a música.")
    CampoDaFolha(texto, { texto = it.take(MaximoDaLetra) }, "Cole ou escreva aqui", linhas = 9)
    if (falhou) Text(
        "Esse arquivo não traz uma letra que o app consiga ler.", Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
    )
    Spacer(Modifier.height(18.dp))
    val tirar = texto.isBlank() && guardada.isNotBlank()
    BotaoPrincipal(
        if (tirar) "Tirar a letra" else "Salvar a letra", if (tirar) Simbolo.Excluir else Simbolo.Visto, { sair { aoGuardar(texto) } },
        habilitado = tirar || (texto.isNotBlank() && texto != guardada),
    )
    BotaoSecundario("Trazer de um arquivo LRC ou TXT") { arquivo.launch(arrayOf("text/*", "application/octet-stream", "application/x-subrip", "application/lrc")) }
}

/** Nulo quando o arquivo não abre ou não é texto. */
private suspend fun lerTexto(contexto: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        val bytes = contexto.contentResolver.openInputStream(uri)?.use { entrada ->
            val parte = ByteArray(MaximoDaLetra)
            var lidos = 0
            while (lidos < parte.size) { val n = entrada.read(parte, lidos, parte.size - lidos); if (n < 0) break; lidos += n }
            parte.copyOf(lidos)
        } ?: return@withContext null
        if (0.toByte() in bytes) return@withContext null
        // Muitos arquivos antigos não estão em UTF-8.
        val texto = bytes.decodeToString().let { if ('\uFFFD' in it) String(bytes, Charsets.ISO_8859_1) else it }
        lerLetra(texto)?.let { if (it.sincronizada) it.escrever() else texto.trim() }
    } catch (_: IOException) { null } catch (_: SecurityException) { null }
}
