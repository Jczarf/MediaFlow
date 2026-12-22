package com.mediaflow.android.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.motor.Motor

/** Tela inteira aberta por cima das Configurações, com a mesma abertura das demais. */
@Composable
private fun TelaSobreposta(titulo: String, descricao: String, aoVoltar: () -> Unit, conteudo: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = aoVoltar, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            PaginaComTopo(
                titulo, Simbolo.Voltar, "Voltar às configurações", aoVoltar,
                abertura = { PainelDeAbertura(comMarca = false) { Text(descricao, style = MaterialTheme.typography.bodyMedium) } },
            ) {
                Column(
                    Modifier.widthIn(max = LarguraMaxima)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(bottom = 24.dp),
                    content = conteudo,
                )
            }
        }
    }
}

@Composable
internal fun ComoUsarTela(aoVoltar: () -> Unit) = TelaSobreposta("Como usar", "Do link ao arquivo no seu aparelho.", aoVoltar) {
    val margem = Modifier.padding(horizontal = Margem)
    Secao("Baixar")
    Bloco(margem) {
        LinhaDeBloco("Cole o link", "De um vídeo, Short, Reel, publicação ou playlist do YouTube. O MediaFlow reconhece YouTube, Instagram, TikTok, Facebook e X.", Simbolo.Colar)
        LinhaDeBloco("Ou use Compartilhar", "No app da rede, toque em Compartilhar e escolha MediaFlow. A consulta começa sozinha.", Simbolo.Compartilhar)
        LinhaDeBloco("Escolha o que salvar", "Vídeo em MP4 ou áudio em MP3 ou M4A, quando disponível.", Simbolo.Filme)
        LinhaDeBloco("Acompanhe a fila", "Até três downloads andam juntos, e os outros esperam a vez.", Simbolo.Baixar)
        LinhaDeBloco("Links diretos", "Arquivos de mídia por HTTPS também funcionam.", Simbolo.Link)
    }
    Secao("Ver e ouvir")
    Bloco(margem) {
        LinhaDeBloco("Vídeos", "Abrem no player do MediaFlow, de onde você parou, com legendas e janela flutuante. O menu também oferece outro app.", Simbolo.Reproduzir)
        LinhaDeBloco("Músicas", "Seguem com a tela apagada, com fila, letra e timer para dormir. Os controles ficam na notificação e na tela de bloqueio.", Simbolo.Nota)
        LinhaDeBloco("No carro", "As listas da biblioteca aparecem no Android Auto. Antes, ative “Fontes desconhecidas” nas configurações de desenvolvedor dele.", Simbolo.Carro)
    }
    Secao("Bom saber")
    Bloco(margem) {
        LinhaDeBloco("Pasta de downloads", "Vale a pasta do MediaFlow. Em Configurações, você pode escolher outra pelo seletor do Android.", Simbolo.Pasta)
        LinhaDeBloco("Notificações", "São opcionais: sem elas, o progresso aparece na aba Baixar.", Simbolo.Sino)
        LinhaDeBloco("O que não é baixado", "Mídias privadas, que exigem login ou protegidas por DRM.", Simbolo.Escudo)
    }
}

@Composable
internal fun DiagnosticoTela(biblioteca: Biblioteca, situacao: Motor.Situacao?, aoVoltar: () -> Unit) =
    TelaSobreposta("Diagnóstico", "Se algo falhar, comece por aqui.", aoVoltar) {
        val contexto = LocalContext.current
        val margem = Modifier.padding(horizontal = Margem)
        var semRegistro by remember { mutableStateOf(false) }
        fun resultado(ok: Boolean) = if (situacao == null) "Verificando…" else if (ok) "Executado com sucesso" else "Indisponível"
        fun icone(ok: Boolean) = if (situacao == null || ok) Simbolo.Visto else Simbolo.Aviso
        val extrator = situacao?.extrator?.takeIf { it.isNotBlank() }
        Secao("Componentes")
        Bloco(margem) {
            LinhaDeBloco("yt-dlp", extrator ?: resultado(false), icone(extrator != null))
            LinhaDeBloco("QuickJS-NG", resultado(situacao?.quickJs == true), icone(situacao?.quickJs == true))
            LinhaDeBloco("FFmpeg e LAME", resultado(situacao?.ffmpeg == true), icone(situacao?.ffmpeg == true))
        }
        Secao("Registro")
        Bloco(margem) {
            LinhaDeBloco("Só neste aparelho", "O registro guarda falhas e tempos de processamento. Os tempos não incluem links nem nomes dos arquivos.", Simbolo.Escudo)
            if (semRegistro) Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                LinhaDeBloco("Nada para compartilhar", "Nenhuma falha registrada até agora.", Simbolo.Visto)
            } else LinhaDeAcao("Compartilhar diagnóstico", Simbolo.Compartilhar) {
                val uri = biblioteca.registroDiagnostico()
                if (uri == null) semRegistro = true else {
                    val envio = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("MediaFlow-diagnostico.txt", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    contexto.startActivity(Intent.createChooser(envio, "Compartilhar registro"))
                }
            }
        }
    }
