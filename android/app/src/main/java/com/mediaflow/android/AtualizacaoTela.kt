package com.mediaflow.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** O que a tela de atualização mostra agora. */
internal sealed interface SituacaoAtualizacao {
    data object Nova : SituacaoAtualizacao
    /** O download acabou de abrir no navegador. */
    data object Baixando : SituacaoAtualizacao
    data object Verificando : SituacaoAtualizacao
    data class Erro(val motivo: String) : SituacaoAtualizacao
}

private val Passos = listOf(
    "Se houver um download em andamento no MediaFlow, espere terminar.",
    "Abra o APK pela notificação do navegador ou pela pasta Download.",
    "Se o Android pedir, permita que o navegador instale apps e confirme a atualização.",
    "Não instalou? Na Samsung, desligue o bloqueador automático e ligue de novo depois. Em outras marcas, procure \"instalar apps desconhecidos\" nas configurações.",
)

@Composable
private fun LinhaDestaque(texto: String, icone: ImageVector? = null, numero: Int? = null) {
    val cores = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(FormaCapsula).background(cores.primaryContainer), contentAlignment = Alignment.Center) {
            if (icone != null) Icon(icone, null, Modifier.size(20.dp), tint = cores.onPrimaryContainer)
            else Text("$numero", style = MaterialTheme.typography.labelLarge, color = cores.onPrimaryContainer)
        }
        Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CartaoLista(titulo: String, itens: List<String>, icone: ImageVector?) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = FormaCartao, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            itens.forEachIndexed { i, texto ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 50.dp), color = MaterialTheme.colorScheme.outlineVariant)
                LinhaDestaque(texto, icone, if (icone == null) i + 1 else null)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TelaAtualizacao(
    estado: EstadoAtualizacao, situacao: SituacaoAtualizacao, erro: String?,
    baixar: () -> Unit, abrirPagina: () -> Unit, adiar: () -> Unit, ignorar: () -> Unit, tentar: () -> Unit,
) {
    val cores = MaterialTheme.colorScheme
    val novidade = estado.novidade
    val oferecendo = novidade != null && (situacao == SituacaoAtualizacao.Nova || situacao == SituacaoAtualizacao.Baixando)
    val baixada = situacao == SituacaoAtualizacao.Baixando || estado.baixada
    val versao = BuildConfig.VERSION_NAME
    TelaApresentacao(
        voltar = adiar, titulo = "Atualização", iconeVoltar = Icons.Outlined.Close,
        rodape = {
            if (erro != null) Text(erro, style = MaterialTheme.typography.bodySmall, color = cores.error)
            when {
                oferecendo -> {
                    BotaoPrincipal(
                        when { novidade?.apk == null -> "Abrir a página da versão"; baixada -> "Baixar de novo"; else -> "Baixar atualização" },
                        Simbolo.Baixar, baixar,
                    )
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = adiar) { Text(if (baixada) "Fechar" else "Agora não", color = cores.onSurfaceVariant) }
                        if (!baixada && !estado.ignorada) TextButton(onClick = ignorar) { Text("Ignorar esta versão", color = cores.onSurfaceVariant) }
                        else if (novidade?.apk != null) TextButton(onClick = abrirPagina) { Text("Ver no GitHub") }
                    }
                }
                situacao is SituacaoAtualizacao.Erro -> {
                    BotaoPrincipal("Tentar novamente", Simbolo.Repetir, tentar)
                    TextButton(onClick = adiar, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fechar", color = cores.onSurfaceVariant) }
                }
                else -> BotaoPrincipal("Continuar", Simbolo.Avancar, adiar, carregando = situacao == SituacaoAtualizacao.Verificando)
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MarcaMediaFlow(84.dp)
            Text(
                when {
                    !oferecendo -> "Atualizações"
                    situacao == SituacaoAtualizacao.Baixando -> "Download iniciado"
                    baixada -> "Falta instalar"
                    else -> "Versão nova disponível"
                },
                style = MaterialTheme.typography.labelLarge, color = cores.primary,
            )
            Text(
                when {
                    oferecendo -> "MediaFlow ${novidade?.versao}"
                    situacao == SituacaoAtualizacao.Verificando -> "Verificando…"
                    situacao is SituacaoAtualizacao.Erro -> "Não foi possível verificar"
                    else -> "Você está em dia"
                },
                Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center,
            )
            if (situacao != SituacaoAtualizacao.Verificando) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pilula(if (oferecendo) "Você usa a $versao" else "Versão $versao")
                    if (oferecendo) {
                        novidade?.apk?.let { Pilula(tamanho(it)) }
                        novidade?.publicada?.let { Pilula(dataPublicacao(it.take(10).replace("-", ""))) }
                    }
                }
            }
            Text(
                when {
                    situacao == SituacaoAtualizacao.Verificando -> "Consultando a versão mais recente no GitHub."
                    situacao is SituacaoAtualizacao.Erro -> "${situacao.motivo} Você pode continuar usando a versão $versao."
                    !oferecendo -> "Esta é a versão mais recente do MediaFlow."
                    situacao == SituacaoAtualizacao.Baixando -> "O download abriu no navegador. Quando terminar, siga os passos abaixo."
                    baixada -> "Você já baixou esta versão, mas ainda está usando a $versao. Se o arquivo se perdeu, baixe de novo."
                    else -> "Baixe e instale quando quiser. Até lá, o MediaFlow continua funcionando."
                },
                style = MaterialTheme.typography.bodyMedium, color = cores.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (oferecendo && novidade != null) {
            if (baixada) CartaoLista("Como instalar", Passos, null)
            else if (novidade.destaques.isNotEmpty()) CartaoLista("O que há de novo", novidade.destaques, Simbolo.Confirmado)
            Surface(color = cores.primaryContainer, shape = FormaCartao, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Simbolo.Escudo, null, Modifier.size(22.dp), tint = cores.onPrimaryContainer)
                    Text(
                        "Seus arquivos, a fila e as preferências continuam no lugar. Instale por cima, sem desinstalar.",
                        style = MaterialTheme.typography.bodyMedium, color = cores.onPrimaryContainer,
                    )
                }
            }
        }
    }
}
