package com.mediaflow.android.biblioteca

import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.armazenamento.nomeDocumento
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.transferencias.Trecho

internal enum class Estado(val rotulo: String) {
    Pendente("Aguardando"), Preparando("Preparando"), Baixando("Baixando"),
    Processando("Processando"), Cancelando("Cancelando"), Disponivel("Concluído"),
    Cancelado("Cancelado"), Interrompido("Interrompido"), Falhou("Falhou");

    val ativo get() = this in Ativos
    val repetir get() = this in Recuperaveis

    companion object {
        private val Ativos = setOf(Preparando, Baixando, Processando, Cancelando)
        private val Recuperaveis = setOf(Cancelado, Interrompido, Falhou)
    }
}

/** [total] zero significa tamanho desconhecido; [estimado] indica que a origem só deu uma estimativa. */
internal data class Transferencia(
    val recebido: Long = 0,
    val total: Long = 0,
    val velocidade: Long = 0,
    val estimado: Boolean = false,
) {
    val progresso get() = if (total > 0) (recebido.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
    val restante get() = if (velocidade > 0 && total > recebido) (total - recebido + velocidade - 1) / velocidade else null
}

internal data class Midia(
    val id: String,
    val titulo: String,
    val origem: String,
    val estado: Estado = Estado.Pendente,
    val arquivo: String = "",
    val formato: String = "",
    val tamanho: Long = 0,
    val erro: String = "",
    val opcao: String = "",
    val qualidade: String = "",
    val audio: Boolean = false,
    val miniatura: String = "",
    val duracao: Long = 0,
    val concluido: Long = 0,
    val transferencia: Transferencia = Transferencia(),
    /** Uma das cinco origens ([Origem.id]); vazio para link direto e importações anteriores à 0.5.0. */
    val plataforma: String = "",
    /** Playlist da tarefa, com o nome e a posição do vídeo nela. */
    val grupo: String = "",
    val grupoTitulo: String = "",
    val posicao: Int = 0,
    /** Opção produzida: a pedida ou a qualidade escolhida por "ate-N". */
    val opcaoEfetiva: String = "",
    val semAudio: Boolean = false,
    /**
     * Documento (URI `content://`) numa pasta escolhida pelo usuário; vazio
     * quando o arquivo está na pasta padrão do app, com o nome [arquivo].
     */
    val documento: String = "",
    /** SHA-256 do arquivo publicado, conferido em cada cópia. Vazio em registros antigos. */
    val sha256: String = "",
    /**
     * Saída já baixada e validada, guardada em `pendentes/` porque a pasta de
     * downloads estava inacessível na hora de publicar.
     */
    val pendente: String = "",
    /** Trecho pedido, em segundos ([Trecho]); -1 nos dois é a mídia inteira. */
    val trechoInicio: Long = -1,
    val trechoFim: Long = -1,
    /**
     * Download inteiro, já validado, guardado em `pendentes/` enquanto o trecho
     * não é publicado: se o app ou o aparelho desligar no meio do recorte, ele
     * recomeça sem baixar de novo. Apagado assim que o trecho é publicado.
     */
    val fonte: String = "",
    /** Destino confirmado na consulta de um link curto; o endereço original é preservado. */
    val origemResolvida: String = "",
    /** Vínculo a arquivo encontrado fora do app; não autoriza apagar nem mover o original. */
    val vinculoRecuperado: Boolean = false,
    /** Canal, perfil ou artista, quando a origem ou o arquivo informam. */
    val autor: String = "",
) {
    val trecho: Trecho? get() = Trecho.deRegistro(trechoInicio, trechoFim)
    val local get() = Local(arquivo, documento)
    val externa get() = documento.isNotBlank()
    val origemConhecida: Origem? get() = Origem.porId(plataforma)

    /** Qualidade para exibição: a produzida, se já se sabe, ou a pedida ("até 720p"). */
    val qualidadeExibida: String
        get() = when {
            formato == "mp3" -> qualidade
            opcaoEfetiva.toIntOrNull() != null -> "${opcaoEfetiva}p"
            opcao.startsWith("ate-") -> "até ${opcao.removePrefix("ate-")}p"
            else -> qualidade
        }

    /** Mídia preservada que não passou na validação: o arquivo existe, mas não entra na biblioteca. */
    val preservada get() = estado != Estado.Disponivel && arquivo.isNotBlank() && !externa
    val podeRepetir get() = !vinculoRecuperado && estado.repetir && !preservada && origem.isNotBlank()
    val podeDescartarTarefa get() = estado.repetir && arquivo.isBlank() &&
        documento.isBlank() && pendente.isBlank() && fonte.isBlank()
    val formatoQualidade get() = listOf(formato.uppercase(), qualidadeExibida, trecho?.let { "trecho ${it.rotulo}" }.orEmpty())
        .filter { it.isNotBlank() }.joinToString(" · ")
    val nomeArquivo: String get() = nomeDocumento(titulo, formato, trecho?.sufixo.orEmpty())
    val mime get() = when (formato) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg", "wav" -> "audio/$formato"
        else -> "${if (audio) "audio" else "video"}/$formato"
    }
}

internal const val MaximoDoTitulo = 240
internal const val MaximoDoAutor = 120

/** Um nome escrito pela pessoa: numa linha só, sem espaços sobrando e no tamanho que o registro aceita. */
internal fun textoDeEtiqueta(texto: String, maximo: Int): String =
    texto.filterNot { it.isISOControl() && !it.isWhitespace() }.replace(Regex("\\s+"), " ").trim().take(maximo).trim()

internal enum class Aparencia(val rotulo: String) {
    Sistema("Tema do sistema"), Clara("Tema claro"), Escura("Tema escuro")
}

internal val FormatosAceitos = setOf("mp4", "mp3", "m4a", "webm", "ogg", "wav")

internal fun audio(tipo: String?, formato: String) =
    tipo?.startsWith("audio/") == true || formato in setOf("mp3", "m4a", "ogg", "wav")
