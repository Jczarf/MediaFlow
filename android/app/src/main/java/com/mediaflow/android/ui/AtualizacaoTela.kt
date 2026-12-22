package com.mediaflow.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mediaflow.android.BuildConfig
import com.mediaflow.android.sistema.EstadoAtualizacao

/** O que a tela de atualização mostra agora. */
internal sealed interface SituacaoAtualizacao {
    data object Nova : SituacaoAtualizacao
    /** O link do pacote foi entregue ao navegador. */
    data object Baixando : SituacaoAtualizacao
    data object Verificando : SituacaoAtualizacao
    data class Erro(val motivo: String) : SituacaoAtualizacao
}

private val Passos = listOf(
    "Se houver um download em andamento no MediaFlow, espere terminar.",
    "Abra o APK pela notificação do navegador ou pela pasta Download.",
    "Se o Android pedir, permita que o navegador instale apps e confirme a atualização.",
    "Confira a assinatura e a compatibilidade do APK. Se a instalação for bloqueada, consulte o guia do Android no repositório oficial.",
)

/** Lista de leitura num bloco: com ícone, são novidades; com número, são passos em ordem. */
@Composable
private fun BlocoDeLista(titulo: String, itens: List<String>, icone: ImageVector?) {
    val cores = MaterialTheme.colorScheme
    Bloco {
        Celula { Text(titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
        itens.forEachIndexed { i, texto ->
            Celula {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (icone != null) IconeDeBloco(icone)
                    else Box(Modifier.size(38.dp).clip(FormaCampo).background(cores.abaEscolhida), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = cores.primary)
                    }
                    Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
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
    val baixada = novidade?.apk != null && (situacao == SituacaoAtualizacao.Baixando || estado.baixada)
    val versao = BuildConfig.VERSION_NAME
    TelaApresentacao(
        voltar = adiar, titulo = "Atualização", iconeVoltar = if (oferecendo) Simbolo.Fechar else Simbolo.Voltar,
        abertura = {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MarcaMediaFlow(60.dp)
            Spacer(Modifier.height(2.dp))
            if (oferecendo) Text(
                if (baixada) "Instalação não confirmada" else "Versão nova disponível",
                style = MaterialTheme.typography.labelLarge,
            )
            val titulo = when {
                oferecendo -> "MediaFlow ${novidade?.versao}"
                situacao == SituacaoAtualizacao.Verificando -> "Verificando…"
                situacao is SituacaoAtualizacao.Erro -> "Não foi possível verificar"
                else -> "Você está em dia"
            }
            TrocaVertical(titulo, Modifier.fillMaxWidth()) { texto ->
                Text(texto, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pilula(if (oferecendo) "Você usa a $versao" else "Versão $versao")
                if (oferecendo) {
                    novidade?.apk?.let { Pilula(tamanho(it)) }
                    novidade?.publicada?.let { Pilula(dataPublicacao(it.take(10).replace("-", ""))) }
                }
            }
            if (situacao == SituacaoAtualizacao.Verificando) LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(vertical = 4.dp), color = Color.White, trackColor = Color.White.copy(alpha = .22f),
            )
            val descricao = when {
                situacao == SituacaoAtualizacao.Verificando -> "Consultando a versão mais recente no GitHub."
                situacao is SituacaoAtualizacao.Erro -> "${situacao.motivo} Você pode continuar usando a versão $versao."
                !oferecendo -> "Esta é a versão mais recente do MediaFlow."
                situacao == SituacaoAtualizacao.Baixando && baixada -> "O link do APK foi acionado. Confirme no navegador se o arquivo foi baixado antes de instalar."
                baixada -> "O link do APK foi acionado anteriormente. Você ainda está usando a $versao. Confira o download ou abra o link novamente."
                else -> "Baixe e instale quando quiser. Até lá, o MediaFlow continua funcionando."
            }
            TrocaVertical(descricao, Modifier.fillMaxWidth()) { texto ->
                Text(texto, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium)
            }
        }
        },
        // Sem nada a decidir, o X do cabeçalho basta para sair.
        rodape = if (!oferecendo && situacao !is SituacaoAtualizacao.Erro && erro == null) null else ({
            if (erro != null) Text(erro, style = MaterialTheme.typography.bodySmall, color = cores.error)
            when {
                oferecendo -> {
                    BotaoPrincipal(
                        when { novidade?.apk == null -> "Abrir a página da versão"; baixada -> "Abrir link novamente"; else -> "Baixar atualização" },
                        Simbolo.Baixar, baixar,
                    )
                    // Só a decisão fica no rodapé; o que serve para conferir está no fim da página.
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = adiar) { Text(if (baixada) "Fechar" else "Agora não", color = cores.onSurfaceVariant) }
                        if (!baixada && !estado.ignorada) TextButton(onClick = ignorar) { Text("Ignorar esta versão", color = cores.onSurfaceVariant) }
                    }
                }
                situacao is SituacaoAtualizacao.Erro -> {
                    BotaoPrincipal("Tentar novamente", Simbolo.Atualizar, tentar)
                    TextButton(onClick = adiar, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fechar", color = cores.onSurfaceVariant) }
                }
            }
        }),
    ) {
        if (!oferecendo && situacao !is SituacaoAtualizacao.Erro && situacao != SituacaoAtualizacao.Verificando) Bloco {
            estado.verificadoEm?.let { LinhaDeBloco("Última verificação", haQuanto(it.toEpochMilli(), System.currentTimeMillis()).replaceFirstChar(Char::uppercase), Simbolo.Visto) }
            LinhaDeBloco("O que mudou em cada versão", "Notas completas no GitHub", Simbolo.Documento, externa = true, aoClicar = abrirPagina)
            LinhaDeAcao("Verificar de novo", Simbolo.Atualizar, aoClicar = tentar)
        }
        if (oferecendo && novidade != null) {
            if (novidade.destaques.isNotEmpty()) BlocoDeLista("O que há de novo", novidade.destaques, Simbolo.Confirmado)
            if (novidade.apk != null) BlocoDeLista("Como instalar", Passos, null)
            Bloco { Celula {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconeDeBloco(Simbolo.Escudo)
                    Text(
                        "Instale por cima, sem desinstalar, com um APK de assinatura compatível. Preserve seus dados e consulte o guia antes de atualizar.",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } }
            Bloco {
                if (novidade.apk != null) LinhaDeBloco("Página da versão", "Notas completas no GitHub", Simbolo.Codigo, externa = true, aoClicar = abrirPagina)
                LinhaDeAcao("Verificar de novo", Simbolo.Atualizar, aoClicar = tentar)
            }
        }
    }
}
