package com.mediaflow.android.motor

import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File
import org.json.JSONObject

/** O que uma saída precisa conter para ser aceita na biblioteca. */
internal enum class Esperado {
    /** MP4 montado pelo motor: vídeo e áudio. */
    VideoComAudio,
    /** MP3 convertido pelo motor. */
    Audio,
    /** Faixa AAC original sem conversão. */
    M4a,
    /** Arquivo baixado por link direto: qualquer mídia com trilhas. */
    Qualquer,
}

/**
 * Avalia os tipos MIME das trilhas encontradas no contêiner. Devolve se a mídia
 * é só áudio ou lança [ErroMidia] com o motivo da recusa.
 */
internal fun avaliarTrilhas(tipos: List<String>, esperado: Esperado): Boolean {
    val video = tipos.any { it.startsWith("video/") }
    val som = tipos.any { it.startsWith("audio/") }
    when {
        !video && !som -> throw ErroMidia("O arquivo recebido não contém áudio nem vídeo reconhecíveis.")
        esperado == Esperado.VideoComAudio && !(video && som) ->
            throw ErroMidia("O arquivo final ficou sem a trilha de ${if (video) "áudio" else "vídeo"}.")
        esperado == Esperado.M4a && tipos.singleOrNull() != "audio/mp4a-latm" ->
            throw ErroMidia("O M4A precisa conter somente uma faixa de áudio AAC.")
        esperado == Esperado.Audio && !som -> throw ErroMidia("O arquivo final não contém áudio.")
    }
    return !video
}

/**
 * Confere se o arquivo é uma mídia que o Android consegue abrir: existe, não está
 * vazio e o contêiner tem trilhas de áudio ou vídeo. Não decodifica o conteúdo;
 * um arquivo truncado depois do cabeçalho passa por aqui e é tratado no player.
 * Os bytes recebidos já foram conferidos com o tamanho anunciado pela origem.
 */
internal fun validarMidia(
    arquivo: File,
    esperado: Esperado,
    exigirMp4H264: Boolean = false,
    semAudio: Boolean = false,
    altaResolucao: VideoAltaResolucao? = null,
): Boolean {
    if (!arquivo.isFile) throw ErroMidia("O arquivo final não foi produzido.")
    if (arquivo.length() == 0L) throw ErroMidia("O arquivo recebido está vazio.")
    if (esperado == Esperado.M4a) {
        // O MediaExtractor também identifica AAC bruto. M4A exige o contêiner MP4.
        val cabecalho = ByteArray(8)
        val lidos = arquivo.inputStream().use { it.read(cabecalho) }
        if (lidos != 8 || String(cabecalho, 4, 4, Charsets.US_ASCII) != "ftyp") {
            throw ErroMidia("A faixa recebida não está em M4A.")
        }
    }
    val extrator = MediaExtractor()
    val trilhas = try {
        extrator.setDataSource(arquivo.path)
        List(extrator.trackCount) { extrator.getTrackFormat(it) }
    } catch (_: Exception) {
        throw ErroMidia("O arquivo recebido não é uma mídia compatível.")
    } finally {
        extrator.release()
    }
    val tipos = trilhas.map { it.getString(MediaFormat.KEY_MIME).orEmpty() }
    if (altaResolucao != null) {
        val video = trilhas.getOrNull(tipos.indexOfFirst { it.startsWith("video/") })
        altaResolucao.conferir(tipos, video?.getInteger(MediaFormat.KEY_WIDTH) ?: 0,
            video?.getInteger(MediaFormat.KEY_HEIGHT) ?: 0, semAudio)
    }
    if (exigirMp4H264) exigirH264(tipos, semAudio)
    return avaliarTrilhas(tipos, if (semAudio) Esperado.Qualquer else esperado)
}

/**
 * Lê a duração em segundos e grava uma miniatura de vídeo em [imagem].
 * Falhas aqui não invalidam a mídia: sem miniatura, a interface usa o ícone.
 */
internal fun lerMetadados(arquivo: File, imagem: File, audio: Boolean): Long {
    val leitor = MediaMetadataRetriever()
    try {
        leitor.setDataSource(arquivo.path)
        val duracao = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        if (!audio) {
            runCatching {
                val quadro = quadroRepresentativo(leitor, duracao)
                quadro?.let {
                    imagem.outputStream().use { saida -> it.compress(Bitmap.CompressFormat.JPEG, 84, saida) }
                    it.recycle()
                }
            }.onFailure { imagem.delete() }
        }
        return (duracao + 500) / 1_000
    } catch (_: RuntimeException) {
        return 0
    } finally {
        runCatching { leitor.release() }
    }
}

private const val LarguraAmostra = 32
private const val AlturaAmostra = 18

/**
 * Quadro para servir de capa. Muitos vídeos abrem em preto ou só com um
 * letreiro: quando o do começo não tem conteúdo, tenta mais adiante e, se
 * nenhum servir, fica com o que tem mais.
 */
internal fun quadroRepresentativo(leitor: MediaMetadataRetriever, duracaoMs: Long): Bitmap? {
    var melhor: Bitmap? = null
    var maior = -1f
    for (instante in listOf((duracaoMs * 100).coerceAtMost(5_000_000), duracaoMs * 250, duracaoMs * 450, duracaoMs * 650).distinct()) {
        val quadro = (if (Build.VERSION.SDK_INT >= 27) {
            leitor.getScaledFrameAtTime(instante, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 448, 252)
        } else {
            leitor.getFrameAtTime(instante, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }) ?: continue
        val amostra = Bitmap.createScaledBitmap(quadro, LarguraAmostra, AlturaAmostra, true)
        val pontos = IntArray(LarguraAmostra * AlturaAmostra)
        amostra.getPixels(pontos, 0, LarguraAmostra, 0, 0, LarguraAmostra, AlturaAmostra)
        if (amostra !== quadro) amostra.recycle()
        val conteudo = conteudoDoQuadro(pontos)
        if (conteudo > maior) {
            melhor?.recycle()
            melhor = quadro
            maior = conteudo
        } else quadro.recycle()
        if (conteudo >= ConteudoSuficiente) break
    }
    return melhor
}

/** Acima disto o quadro já conta alguma coisa; preto, branco e letreiros pequenos ficam abaixo. */
internal const val ConteudoSuficiente = .5f

/** De 0 a 1: a parte do quadro que não é quase preta nem quase branca. */
internal fun conteudoDoQuadro(pontos: IntArray): Float = if (pontos.isEmpty()) 0f else pontos.count {
    val luz = (.299f * (it shr 16 and 0xff) + .587f * (it shr 8 and 0xff) + .114f * (it and 0xff))
    luz in 24f..238f
}.toFloat() / pontos.size

/** Duração real em milissegundos, lida do arquivo; 0 se não for possível ler. */
internal fun duracaoMs(arquivo: File): Long {
    val leitor = MediaMetadataRetriever()
    return try {
        leitor.setDataSource(arquivo.path)
        leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
    } catch (_: RuntimeException) {
        0
    } finally {
        runCatching { leitor.release() }
    }
}

/** MIME do Android para o nome de codec usado pelo adaptador (o mesmo do FFprobe). */
internal fun codecDoMime(mime: String): String = when (mime) {
    "video/avc" -> "h264"
    "audio/mp4a-latm" -> "aac"
    "video/x-vnd.on2.vp9" -> "vp9"
    "video/av01" -> "av1"
    "video/hevc" -> "hevc"
    "audio/opus" -> "opus"
    "audio/mpeg" -> "mp3"
    else -> mime
}

/**
 * Codecs e dimensões em JSON para o adaptador, a partir das trilhas lidas.
 * Uma trilha que o MP4 declara, mas que não foi lida, fica sem codec: só a
 * ausência confirmada em [declaradas] (ou a leitura, sem essa contagem) vira "none".
 */
internal fun descreverTrilhas(trilhas: List<Triple<String, Int, Int>>, declaradas: TrilhasMp4? = null): JSONObject? {
    val video = trilhas.firstOrNull { it.first.startsWith("video/") }
    val audio = trilhas.firstOrNull { it.first.startsWith("audio/") }
    if (video == null && audio == null) {
        return if (declaradas != null && declaradas.video > 0 && declaradas.audio == 0) JSONObject().put("acodec", "none") else null
    }
    return JSONObject()
        .apply {
            if (video != null || (declaradas?.video ?: 0) == 0) put("vcodec", video?.let { codecDoMime(it.first) } ?: "none")
            if (audio != null || (declaradas?.audio ?: 0) == 0) put("acodec", audio?.let { codecDoMime(it.first) } ?: "none")
        }
        .apply { if (video != null && video.second > 0 && video.third > 0) put("width", video.second).put("height", video.third) }
}

/** Trilhas de vídeo e de áudio, com amostras, declaradas na `moov` de um MP4. */
internal data class TrilhasMp4(val video: Int, val audio: Int) {
    /** O leitor encontrou os tipos de trilha que o arquivo declara. */
    fun reconhecidasEm(tipos: List<String>) =
        (video == 0 || tipos.any { it.startsWith("video/") }) && (audio == 0 || tipos.any { it.startsWith("audio/") })

    /** Uma cópia remontada manteve todas as trilhas. */
    fun preservadasEm(tipos: List<String>) = video + audio > 0 &&
        tipos.count { it.startsWith("video/") } == video && tipos.count { it.startsWith("audio/") } == audio
}

/** Conta as trilhas da caixa [moov] completa; `null` se a estrutura for inválida. */
internal fun contarTrilhas(moov: ByteArray): TrilhasMp4? {
    val dados = java.nio.ByteBuffer.wrap(moov)
    class Caixa(val tipo: String, val inicio: Int, val fim: Int)
    fun filhas(inicio: Int, fim: Int): List<Caixa> = buildList {
        var posicao = inicio
        while (posicao < fim) {
            require(fim - posicao >= 8)
            val tamanho = dados.getInt(posicao)
            require(tamanho in 8..fim - posicao)
            add(Caixa(String(moov, posicao + 4, 4, Charsets.ISO_8859_1), posicao + 8, posicao + tamanho))
            posicao += tamanho
        }
    }
    fun Caixa.filha(tipo: String) = filhas(inicio, fim).firstOrNull { it.tipo == tipo }
    return try {
        val partes = filhas(0, moov.size).single { it.tipo == "moov" }.let { filhas(it.inicio, it.fim) }
        val fragmentado = partes.any { it.tipo == "mvex" }
        val tipos = partes.filter { it.tipo == "trak" }.mapNotNull { trilha ->
            val midia = requireNotNull(trilha.filha("mdia"))
            val tipo = requireNotNull(midia.filha("hdlr")).let { require(it.fim - it.inicio >= 12); String(moov, it.inicio + 8, 4, Charsets.ISO_8859_1) }
            val tabela = requireNotNull(midia.filha("minf")?.filha("stbl"))
            val tamanhos = filhas(tabela.inicio, tabela.fim).firstOrNull { it.tipo == "stsz" || it.tipo == "stz2" }
            val amostras = tamanhos?.let { require(it.fim - it.inicio >= 12); dados.getInt(it.inicio + 8) } ?: 0
            tipo.takeIf { fragmentado || amostras != 0 }
        }
        TrilhasMp4(tipos.count { it == "vide" }, tipos.count { it == "soun" })
    } catch (_: RuntimeException) {
        null
    }
}

/** Trilhas declaradas por um MP4 local; `null` se não for MP4 ou passar dos limites de leitura. */
internal fun trilhasDeclaradas(arquivo: File): TrilhasMp4? = try {
    java.io.RandomAccessFile(arquivo, "r").use { leitor ->
        val total = leitor.length()
        fun ler(posicao: Long, tamanho: Int) = ByteArray(tamanho).also { leitor.seek(posicao); leitor.readFully(it) }
        localizarMoov(ByteArray(0), total) { ler(it, minOf(16L, total - it).toInt()) }
            ?.takeIf { it.last < total }
            ?.let { contarTrilhas(ler(it.first, (it.last - it.first + 1).toInt())) }
    }
} catch (_: java.io.IOException) {
    null
}

/** MIME, largura e altura das trilhas que o MediaExtractor reconhece; vazia se ele recusa o arquivo. */
internal fun lerTrilhas(arquivo: File): List<Triple<String, Int, Int>> {
    val extrator = MediaExtractor()
    return try {
        extrator.setDataSource(arquivo.path)
        List(extrator.trackCount) { i ->
            val formato = extrator.getTrackFormat(i)
            Triple(
                formato.getString(MediaFormat.KEY_MIME).orEmpty(),
                if (formato.containsKey(MediaFormat.KEY_WIDTH)) formato.getInteger(MediaFormat.KEY_WIDTH) else 0,
                if (formato.containsKey(MediaFormat.KEY_HEIGHT)) formato.getInteger(MediaFormat.KEY_HEIGHT) else 0,
            )
        }
    } catch (_: Exception) {
        emptyList()
    } finally {
        extrator.release()
    }
}

/**
 * Trilhas de um MP4 que o MediaExtractor não reconhece por completo, como os
 * GIFs do X, cuja caixa `ctts` traz flags fora do padrão. `null` se a leitura
 * do Android basta ou se o arquivo não é um MP4 válido.
 */
internal fun trilhasIlegiveis(arquivo: File): TrilhasMp4? =
    trilhasDeclaradas(arquivo)?.takeIf { !it.reconhecidasEm(lerTrilhas(arquivo).map { trilha -> trilha.first }) }

/**
 * Codecs e dimensões de um MP4 local. Só quando o MediaExtractor não reconhece
 * as trilhas declaradas, [remontar] grava uma amostra no segundo arquivo, sem
 * recodificar, e ela é lida no lugar, desde que mantenha todas as trilhas.
 */
internal fun inspecionarLocal(arquivo: File, remontar: (File, File) -> Boolean): JSONObject? {
    val lidas = lerTrilhas(arquivo)
    val declaradas = trilhasDeclaradas(arquivo)
    if (declaradas == null || declaradas.reconhecidasEm(lidas.map { it.first })) return descreverTrilhas(lidas, declaradas)
    val amostra = File(arquivo.path + ".remontado")
    try {
        val novas = if (remontar(arquivo, amostra)) lerTrilhas(amostra) else emptyList()
        return descreverTrilhas(if (declaradas.preservadasEm(novas.map { it.first })) novas else lidas, declaradas)
    } finally {
        amostra.delete()
    }
}

private const val TempoInspecaoMs = 12_000L
internal const val InicioCabecalho = 256 * 1024
internal const val MaximoMoov = 16L * 1024 * 1024
private const val MaximoCaixas = 16

/** Cabeçalhos do extrator que podem acompanhar a busca (alguns servidores exigem). */
private val CabecalhosPermitidos = setOf("user-agent", "referer", "origin", "accept", "accept-language")

/**
 * Onde está a caixa `moov` (a descrição das trilhas) de um MP4, a partir do
 * começo do arquivo [inicio] e do tamanho total informado pelo servidor.
 * [cabecaEm] lê os 16 bytes de uma posição além do começo. Devolve a faixa a
 * buscar, uma faixa vazia se a `moov` já está em [inicio], ou `null` se não foi
 * possível localizá-la dentro dos limites.
 */
internal fun localizarMoov(inicio: ByteArray, total: Long?, cabecaEm: (Long) -> ByteArray?): LongRange? {
    var posicao = 0L
    repeat(MaximoCaixas) {
        val cabeca = when {
            posicao + 8 <= inicio.size -> inicio.copyOfRange(posicao.toInt(), minOf(inicio.size, posicao.toInt() + 16))
            total != null && posicao + 8 <= total -> cabecaEm(posicao) ?: return null
            else -> return null
        }
        if (cabeca.size < 8) return null
        var tamanho = java.nio.ByteBuffer.wrap(cabeca, 0, 4).int.toLong() and 0xFFFFFFFFL
        val tipo = String(cabeca, 4, 4, Charsets.ISO_8859_1)
        if (tamanho == 1L) {
            if (cabeca.size < 16) return null
            tamanho = java.nio.ByteBuffer.wrap(cabeca, 8, 8).long
        } else if (tamanho == 0L) {
            tamanho = (total ?: inicio.size.toLong()) - posicao
        }
        if (tamanho < 8) return null
        if (tipo == "moov") {
            if (posicao + tamanho <= inicio.size) return LongRange.EMPTY
            if (tamanho > MaximoMoov || total == null) return null
            return posicao until posicao + tamanho
        }
        posicao += tamanho
    }
    return null
}

/**
 * Lê só o cabeçalho de um MP4 remoto e devolve codecs e dimensões, ou `null`
 * se não for possível em [TempoInspecaoMs].
 *
 * Os bytes vêm pelo [clienteHttp], que só conecta a IPs públicos (inclusive em
 * redirecionamentos): o começo do arquivo e a caixa `moov`, por requisições
 * com Range. Eles vão para um arquivo esparso local do mesmo tamanho, e o
 * MediaExtractor lê esse arquivo, sem acesso à rede. Antes, ele recebia a URL
 * e resolvia o nome sozinho, fora do filtro de DNS. [remontar] trabalha só
 * sobre esse arquivo local, sem novas requisições ([inspecionarLocal]).
 */
internal fun inspecionarRemoto(url: String, cabecalhos: Map<String, String>, pasta: File, remontar: (File, File) -> Boolean): JSONObject? {
    if (!url.startsWith("https://")) return null
    val permitidos = cabecalhos.filter { (nome, valor) ->
        nome.lowercase() in CabecalhosPermitidos && '\n' !in valor && '\r' !in valor
    }
    val tarefa = java.util.concurrent.FutureTask {
        val local = File.createTempFile("inspecao-", ".mp4", pasta)
        try {
            if (!copiarCabecalhoMp4(url, permitidos, local)) return@FutureTask null
            inspecionarLocal(local, remontar)
        } catch (_: Exception) {
            null
        } finally {
            local.delete()
        }
    }
    Thread(tarefa, "inspecao-midia").apply { isDaemon = true }.start()
    return runCatching { tarefa.get(TempoInspecaoMs, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull()
}

/** Bytes [inicio, inicio + tamanho) e o tamanho total informado pelo servidor. */
private fun trecho(url: String, cabecalhos: Map<String, String>, inicio: Long, tamanho: Long): Pair<ByteArray, Long?>? {
    val pedido = okhttp3.Request.Builder().url(url)
        .apply { cabecalhos.forEach { (nome, valor) -> header(nome, valor) } }
        .header("Range", "bytes=$inicio-${inicio + tamanho - 1}")
        .header("Accept-Encoding", "identity")
        .build()
    clienteHttp.newCall(pedido).execute().use { resposta ->
        val corpo = resposta.body ?: return null
        return when {
            resposta.code == 206 -> {
                val total = resposta.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                corpo.source().readByteArray(minOf(tamanho, corpo.contentLength().takeIf { it >= 0 } ?: tamanho)) to total
            }
            // Sem suporte a Range: só o começo é lido; a resposta é fechada em seguida.
            resposta.code == 200 && inicio == 0L -> {
                val fonte = corpo.source()
                fonte.request(tamanho)
                fonte.buffer.readByteArray(minOf(tamanho, fonte.buffer.size)) to null
            }
            else -> null
        }
    }
}

private fun copiarCabecalhoMp4(url: String, cabecalhos: Map<String, String>, destino: File): Boolean {
    val (inicio, total) = trecho(url, cabecalhos, 0, InicioCabecalho.toLong()) ?: return false
    val faixa = localizarMoov(inicio, total) { posicao -> trecho(url, cabecalhos, posicao, 16)?.first } ?: return false
    java.io.RandomAccessFile(destino, "rw").use { saida ->
        saida.write(inicio)
        if (!faixa.isEmpty()) {
            val caixa = trecho(url, cabecalhos, faixa.first, faixa.last - faixa.first + 1)?.first ?: return false
            saida.seek(faixa.first)
            saida.write(caixa)
        }
        if (total != null) saida.setLength(total)
    }
    return true
}

/**
 * MP4 vindo de uma das cinco origens: precisa ser H.264 e, se a origem tem
 * áudio, AAC. Arquivos de link direto passam por [avaliarTrilhas].
 */
internal fun exigirH264(tipos: List<String>, semAudio: Boolean) {
    val video = tipos.firstOrNull { it.startsWith("video/") }
    val audio = tipos.firstOrNull { it.startsWith("audio/") }
    if (video != "video/avc" || (!semAudio && audio != "audio/mp4a-latm")) {
        val recebidos = listOfNotNull(video, audio).joinToString { codecDoMime(it) }
        throw ErroMidia("A origem entregou o vídeo em um codec incompatível com o MP4 do MediaFlow ($recebidos). Tente o áudio em MP3.")
    }
}
