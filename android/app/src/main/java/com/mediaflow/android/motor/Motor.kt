package com.mediaflow.android.motor

import android.content.Context
import androidx.annotation.Keep
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.io.IOException
import java.io.Serializable
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import okhttp3.Call
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import com.mediaflow.android.biblioteca.FormatosAceitos
import com.mediaflow.android.biblioteca.Midia
import com.mediaflow.android.biblioteca.audio
import com.mediaflow.android.biblioteca.resolverOrigemCurta
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.EtapaMedida
import com.mediaflow.android.sistema.MedicaoDesempenho
import com.mediaflow.android.sistema.OperacaoMedida
import com.mediaflow.android.sistema.medirOperacao
import com.mediaflow.android.transferencias.ErroTemporario
import com.mediaflow.android.transferencias.MotivoTemporario
import com.mediaflow.android.transferencias.PlanoRecorte
import com.mediaflow.android.transferencias.Trecho

/** Aceitação do formato em outros apps, informada pelo catálogo a partir do codec. */
internal enum class Compatibilidade {
    Ampla, Restrita, Desconhecida;

    companion object {
        fun de(valor: String) = entries.firstOrNull { it.name.equals(valor, ignoreCase = true) } ?: Desconhecida
    }
}

/** Orienta só a sugestão inicial; nenhuma opção deixa de ser oferecida. */
internal enum class PreferenciaVideo(val rotulo: String, val descricao: String, val limitePlaylist: Int) {
    Compatibilidade("Maior compatibilidade (padrão)", "Prefere o formato aceito por mais aplicativos, até 1080p", 1080),
    Qualidade("Maior qualidade", "Sugere a maior resolução compatível com este aparelho, até 2160p", 2160);

    companion object {
        fun de(valor: String?) = entries.firstOrNull { it.name == valor } ?: Compatibilidade
    }
}

internal data class Opcao(
    val id: String,
    val formato: String,
    val audio: Boolean = false,
    val altura: Int = 0,
    val larguraPixels: Int = 0,
    val alturaPixels: Int = 0,
    val tamanho: Long = 0,
    /** A origem não tem trilha de áudio (ex.: Reel sem som). */
    val semAudio: Boolean = false,
    /** Falso quando a origem não declarou os codecs; o arquivo é conferido depois do download. */
    val codecsConfirmados: Boolean = true,
    val compatibilidade: Compatibilidade = Compatibilidade.Desconhecida,
) : Serializable {
    val qualidade: String
        get() = when {
            id == "mp3" -> "320 kbps"
            altura > 0 -> "${altura}p"
            else -> ""
        }

    val rotulo: String
        get() = when {
            id == "mp3" -> "MP3 — 320 kbps"
            id == "m4a" -> "M4A — AAC original"
            altura == 2160 -> "2160p — 4K"
            altura == 1440 -> "1440p — QHD"
            altura == 1080 -> "1080p — Full HD"
            altura == 720 -> "720p — HD"
            altura > 0 -> "${altura}p"
            else -> formato.uppercase()
        } + if (semAudio) " · sem áudio" else ""
}

/**
 * A escolha anterior ([preferida]) prevalece. Sem ela, "Maior qualidade" sugere a maior
 * resolução; "Maior compatibilidade", a melhor até 1080p no formato mais aceito ou, se
 * não houver, em qualquer formato. Se só houver acima de 1080p, sugere a menor.
 */
internal fun escolherOpcaoInicial(
    opcoes: List<Opcao>, audio: Boolean? = null, preferida: String? = null,
    preferencia: PreferenciaVideo = PreferenciaVideo.Compatibilidade,
): Opcao? {
    val candidatas = if (audio != null) opcoes.filter { it.audio == audio }
        else opcoes.filterNot { it.audio }.ifEmpty { opcoes }
    candidatas.firstOrNull { it.id == preferida }?.let { return it }
    val videos = candidatas.filter { !it.audio && it.formato == "mp4" && it.altura > 0 }
    val ate1080 = videos.filter { it.altura <= 1080 }
    val sugerida = when (preferencia) {
        PreferenciaVideo.Qualidade -> videos.maxByOrNull { it.altura }
        PreferenciaVideo.Compatibilidade ->
            ate1080.filter { it.compatibilidade == Compatibilidade.Ampla }.maxByOrNull { it.altura } ?: ate1080.maxByOrNull { it.altura }
    }
    return sugerida
        ?: videos.minByOrNull { it.altura }
        ?: candidatas.firstOrNull { it.id == "mp3" }
        ?: candidatas.firstOrNull()
}

internal data class Consulta(
    val origem: String,
    val titulo: String,
    val plataforma: String,
    val miniatura: String = "",
    val duracao: Long = 0,
    val autor: String = "",
    val publicacao: String = "",
    val visualizacoes: Long = -1,
    val opcoes: List<Opcao>,
    /** Uma das cinco origens, ou vazio para link HTTPS direto. */
    val idOrigem: String = "",
    val largura: Int = 0,
    val altura: Int = 0,
    val origemResolvida: String = "",
) : Serializable {
    val vertical get() = altura > largura && largura > 0
}

internal data class ItemPlaylist(
    val posicao: Int,
    val id: String,
    val titulo: String,
    val duracao: Long,
    val miniatura: String,
    val disponivel: Boolean,
    val autor: String = "",
) : Serializable {
    val url get() = "https://www.youtube.com/watch?v=$id"
}

internal data class ConsultaPlaylist(
    val url: String,
    val titulo: String,
    val autor: String,
    /** Quantidade informada pelo YouTube; -1 quando desconhecida. */
    val total: Int,
    val parcial: Boolean,
    val itens: List<ItemPlaylist>,
) : Serializable

/** O que a consulta encontrou: uma mídia, uma playlist ou um link que tem os dois. */
internal sealed interface Resultado : Serializable {
    data class Unica(val consulta: Consulta) : Resultado
    data class Lista(val playlist: ConsultaPlaylist) : Resultado
    data class Escolha(val urlVideo: String, val urlPlaylist: String) : Resultado
}

/** Opção efetivamente produzida pelo motor (a pedida ou a escolhida por "ate-N"). */
internal data class Produzido(
    val opcao: String,
    val semAudio: Boolean,
    val codecsConfirmados: Boolean,
    val altaResolucao: VideoAltaResolucao? = null,
    /** Idioma e texto WebVTT de cada legenda publicada com o vídeo. */
    val legendas: List<Pair<String, String>> = emptyList(),
)

internal open class ErroMidia(mensagem: String) : IOException(mensagem)

/** O armazenamento do aparelho encheu durante o processamento; liberar espaço e tentar de novo resolve. */
internal class SemEspacoLocal : ErroMidia("Espaço insuficiente no aparelho para terminar. Libere espaço e toque em Tentar novamente.")

/** Milissegundos no formato de tempo do FFmpeg ("150.000"), sem depender do idioma do aparelho. */
internal fun segundosFfmpeg(ms: Long): String = "${ms / 1_000}.${(ms % 1_000).toString().padStart(3, '0')}"

@Keep
class ObservadorTransferencia internal constructor(private val progresso: (Long, Long, Boolean) -> Unit) {
    private val interrompido = AtomicBoolean()
    private val chamada = java.util.concurrent.atomic.AtomicReference<Call?>()

    fun cancelado(): Boolean = interrompido.get()
    fun informar(recebido: Long, total: Long, estimado: Boolean) = progresso(recebido, total, estimado)
    internal fun acompanhar(chamada: Call) {
        this.chamada.set(chamada)
        if (cancelado()) chamada.cancel()
    }
    internal fun liberar(chamada: Call) { this.chamada.compareAndSet(chamada, null) }
    internal fun cancelar() {
        interrompido.set(true)
        chamada.get()?.cancel()
    }
}

@Keep
class SondadorFluxos internal constructor(private val inspecionar: (String) -> String) {
    fun sondar(fluxos: String): String = inspecionar(fluxos)
    fun compativel(codec: String, largura: Int, altura: Int): Boolean = compativel(codec, largura, altura, 0.0)
    fun compativel(codec: String, largura: Int, altura: Int, fps: Double): Boolean =
        VideoAltaResolucao(codec, largura, altura).compativel(fps)
}

private const val TempoAmostraMs = 4_000L
private const val MaximoAmostra = 8 * 1024 * 1024

internal class Motor(private val contexto: Context) {
    private val nativos = File(contexto.applicationInfo.nativeLibraryDir)
    private val qjs = File(nativos, "libmf_qjs.so")
    private val ffmpeg = File(nativos, "libmf_ffmpeg.so")
    private val cache = File(contexto.cacheDir, "extrator")
    val temQuickJs get() = qjs.canExecute()
    val temFFmpeg get() = ffmpeg.canExecute()

    private val moduloPython by lazy {
        synchronized(Python::class.java) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(contexto))
            Python.getInstance().getModule("motor_android")
        }
    }

    private fun python() = moduloPython

    fun versao(): String = python().callAttr("versao").toString()

    /**
     * Consulta pela origem escolhida. Hosts fora das cinco origens seguem como
     * link HTTPS direto; um link de outra origem suportada levanta [OrigemDivergente].
     */
    fun consultar(valor: String, esperada: Origem?, modo: String? = null, diagnostico: Diagnostico? = null, observador: ObservadorTransferencia? = null): Resultado {
        val endereco = identificarOrigem(valor, esperada)
        return diagnostico.medirOperacao(OperacaoMedida.Consulta, endereco?.origem) { medicao ->
            if (endereco == null) {
                Resultado.Unica(medicao.medir(EtapaMedida.ConsultaDireta) {
                    consultarArquivo(enderecoHttps(valor), diagnostico, observador = observador)
                })
            } else {
                verificar()
                when {
                    endereco.tipo == TipoEndereco.VideoEmPlaylist && modo == null ->
                        Resultado.Escolha(endereco.url, endereco.urlPlaylist!!)
                    endereco.tipo == TipoEndereco.Playlist || modo == "playlist" ->
                        Resultado.Lista(consultarPlaylist(endereco.urlPlaylist ?: endereco.url, diagnostico, medicao, observador))
                    else -> {
                        val destino = if (endereco.origem in setOf(Origem.Facebook, Origem.Instagram) && endereco.idExterno == null)
                            resolverCompartilhamento(endereco, observador) else endereco
                        Resultado.Unica(consultarMidia(destino, diagnostico, medicao, observador))
                    }
                }
            }
        }
    }

    private fun consultarMidia(endereco: Endereco, diagnostico: Diagnostico?, medicao: MedicaoDesempenho, observador: ObservadorTransferencia?): Consulta {
        val origem = endereco.origem
        val modulo = medicao.medir(EtapaMedida.Python) { python() }
        val dados = medicao.medir(EtapaMedida.ExtracaoConsulta) {
            JSONObject(modulo.callAttr("consultar", endereco.url, origem.id, qjs.path, cache.path, observador).toString())
                .also { verificarErro(it, diagnostico) }
        }
        val sondagens = medicao.medir(EtapaMedida.SondagemConsulta) { inspecionarFluxos(dados.optJSONArray("sondar")) { observador?.cancelado() == true } }
        val catalogo = medicao.medir(EtapaMedida.Catalogo) {
            val sondador = SondadorFluxos { fluxos -> inspecionarFluxos(JSONArray(fluxos)) { observador?.cancelado() == true }.toString() }
            JSONObject(modulo.callAttr("catalogar", endereco.url, origem.id, sondagens.toString(), sondador).toString())
                .also { verificarErro(it, diagnostico) }
        }
        val opcoes = catalogo.getJSONArray("opcoes")
        return Consulta(
            origem = endereco.url,
            titulo = dados.getString("titulo").take(240),
            plataforma = origem.nome,
            miniatura = dados.texto("miniatura").takeIf { it.startsWith("https://") }.orEmpty(),
            duracao = dados.optLong("duracao"),
            autor = dados.texto("autor"),
            publicacao = dados.texto("publicacao"),
            visualizacoes = dados.optLong("visualizacoes", -1),
            idOrigem = origem.id,
            origemResolvida = resolverOrigemCurta(endereco.url, origem.id, dados.texto("origem_resolvida")),
            largura = dados.optInt("largura"),
            altura = dados.optInt("altura"),
            opcoes = List(opcoes.length()) { i ->
                val opcao = opcoes.getJSONObject(i)
                Opcao(
                    id = opcao.getString("id"),
                    formato = opcao.getString("formato"),
                    audio = opcao.optBoolean("audio"),
                    altura = opcao.optInt("altura"),
                    larguraPixels = opcao.optInt("largura"),
                    alturaPixels = opcao.optInt("pixels_altura"),
                    tamanho = opcao.optLong("tamanho"),
                    semAudio = opcao.optBoolean("sem_audio"),
                    codecsConfirmados = opcao.optBoolean("codecs_confirmados", true),
                    compatibilidade = Compatibilidade.de(opcao.optString("compatibilidade")),
                )
            },
        )
    }

    private fun consultarPlaylist(url: String, diagnostico: Diagnostico?, medicao: MedicaoDesempenho, observador: ObservadorTransferencia?): ConsultaPlaylist {
        val modulo = medicao.medir(EtapaMedida.Python) { python() }
        val dados = medicao.medir(EtapaMedida.Playlist) {
            JSONObject(modulo.callAttr("consultar_playlist", url, qjs.path, cache.path, observador).toString())
                .also { verificarErro(it, diagnostico) }
        }
        val itens = dados.getJSONArray("itens")
        return ConsultaPlaylist(
            url = url, titulo = dados.getString("titulo"), autor = dados.texto("autor"),
            total = dados.optInt("total", -1), parcial = dados.optBoolean("parcial"),
            itens = List(itens.length()) { i ->
                val item = itens.getJSONObject(i)
                ItemPlaylist(
                    posicao = item.getInt("posicao"), id = item.getString("id"), titulo = item.getString("titulo"),
                    duracao = item.optLong("duracao"),
                    miniatura = item.texto("miniatura").takeIf { it.startsWith("https://") }.orEmpty(),
                    disponivel = item.optBoolean("disponivel"), autor = item.texto("autor"),
                )
            },
        )
    }

    /** Inspeciona, com o MediaExtractor, os progressivos que a origem entregou sem codec declarado. */
    private fun inspecionarFluxos(lista: JSONArray?, cancelado: () -> Boolean): JSONObject {
        val resultado = JSONObject()
        if (lista == null) return resultado
        for (i in 0 until lista.length()) {
            if (cancelado()) throw kotlinx.coroutines.CancellationException()
            val fluxo = lista.getJSONObject(i)
            val cabecalhos = fluxo.optJSONObject("cabecalhos")?.let { c -> c.keys().asSequence().associateWith { c.getString(it) } }.orEmpty()
            inspecionarRemoto(fluxo.getString("url"), cabecalhos, contexto.cacheDir) { de, para -> remontarAmostra(de, para, cancelado) }?.let { resultado.put(fluxo.getString("id"), it) }
        }
        return resultado
    }

    /**
     * Copia o primeiro segundo de um MP4 local para um contêiner novo, sem
     * recodificar, para a inspeção de um arquivo que o MediaExtractor não lê.
     */
    internal fun remontarAmostra(fonte: File, destino: File, cancelado: () -> Boolean): Boolean {
        if (cancelado() || !temFFmpeg) return false
        val processo = runCatching {
            ProcessBuilder(
                listOf(ffmpeg.path, "-hide_banner", "-nostdin", "-loglevel", "error", "-y") +
                    remontagem(fonte, "-t", "1", "-fs", "$MaximoAmostra") + destino.path
            ).redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
        }.getOrNull() ?: return false
        val prazo = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TempoAmostraMs)
        return try {
            while (!processo.waitFor(50, TimeUnit.MILLISECONDS)) {
                if (cancelado() || System.nanoTime() >= prazo) return false
            }
            processo.exitValue() == 0
        } finally {
            if (processo.isAlive && !encerrar(processo)) remanescentes += processo
        }
    }

    /** Cópia de todas as trilhas de vídeo e áudio de um MP4 local; só o protocolo de arquivo é aceito. */
    private fun remontagem(fonte: File, vararg limites: String) = listOf(
        "-protocol_whitelist", "file", "-f", "mov", "-i", fonte.path, "-map", "0:v?", "-map", "0:a?", "-c", "copy",
        *limites, "-movflags", "+faststart", "-f", "mp4",
    )

    /**
     * Resultado da verificação feita em Configurações: o Python importa o
     * yt-dlp e os dois executáveis nativos rodam neste aparelho.
     */
    data class Situacao(val extrator: String?, val quickJs: Boolean, val ffmpeg: Boolean) {
        val operacional get() = !extrator.isNullOrBlank() && quickJs && ffmpeg
    }

    fun diagnosticar(): Situacao = Situacao(
        extrator = runCatching { versao() }.getOrNull(),
        quickJs = executa(qjs, "-e", "0"),
        ffmpeg = executa(ffmpeg, "-hide_banner", "-loglevel", "error", "-version"),
    )

    private fun executa(programa: File, vararg argumentos: String): Boolean {
        if (!programa.canExecute()) return false
        val processo = runCatching {
            ProcessBuilder(listOf(programa.path) + argumentos).redirectErrorStream(true)
                .redirectOutput(File("/dev/null")).start()
        }.getOrNull() ?: return false
        return try {
            processo.waitFor(5, TimeUnit.SECONDS) && processo.exitValue() == 0
        } finally {
            if (processo.isAlive && !encerrar(processo)) remanescentes += processo
        }
    }

    /** Processos que não confirmaram o encerramento. A fila não avança enquanto houver algum vivo. */
    private val remanescentes = java.util.concurrent.CopyOnWriteArrayList<Process>()

    /** Espera até [limiteMs] pelos remanescentes. Devolve `false` se algum continua em execução. */
    fun aguardarProcessos(limiteMs: Long = 5_000): Boolean {
        val prazo = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(limiteMs)
        for (processo in remanescentes) {
            val restante = prazo - System.nanoTime()
            if (restante > 0) processo.waitFor(restante, TimeUnit.NANOSECONDS)
            if (!processo.isAlive) remanescentes.remove(processo)
        }
        return remanescentes.isEmpty()
    }

    /**
     * Baixa as trilhas pelo adaptador e, se preciso, junta ou converte com o
     * FFmpeg. A inspeção usa os fluxos da mesma extração que fará o download,
     * mantendo os cookies do extrator. Devolve a opção efetivamente produzida.
     */
    suspend fun transferir(
        midia: Midia,
        pasta: File,
        saida: File,
        observador: ObservadorTransferencia,
        diagnostico: Diagnostico,
        medicao: MedicaoDesempenho,
        processando: suspend () -> Unit,
    ): Produzido {
        verificar()
        val origem = Origem.porId(midia.plataforma) ?: throw ErroMidia("Origem da tarefa desconhecida.")
        val modulo = medicao.medir(EtapaMedida.Python) { python() }
        val contextoCorrotina = currentCoroutineContext()
        val sondador = SondadorFluxos { fluxos ->
            contextoCorrotina.ensureActive()
            medicao.medir(EtapaMedida.SondagemDownload) {
                inspecionarFluxos(JSONArray(fluxos)) { observador.cancelado() || !contextoCorrotina.isActive }.toString()
            }.also { contextoCorrotina.ensureActive() }
        }
        contextoCorrotina.ensureActive()
        val trilhas = List(2) { File(pasta, "trilha-$it") }
        val caminhos = JSONArray(trilhas.map { it.path }).toString()
        // Bloqueia até o yt-dlp terminar. O cancelamento chega ao Python pelo
        // observador, verificado a cada atualização de progresso.
        val resolvida = resolverOrigemCurta(midia.origem, midia.plataforma, midia.origemResolvida)
        val idEsperado = resolvida.takeIf { it.isNotBlank() }?.let { identificarOrigem(it)?.idExterno }.orEmpty()
        val dados = medicao.medir(EtapaMedida.ExtracaoETransferencia) {
            JSONObject(
                modulo.callAttr(
                    "baixar", resolvida.ifBlank { midia.origem }, origem.id, qjs.path, cache.path, midia.opcao, sondador,
                    caminhos, observador, idEsperado,
                ).toString()
            ).also {
                currentCoroutineContext().ensureActive()
                verificarErro(it, diagnostico)
            }
        }
        dados.optJSONObject("tempos_ms")?.let {
            medicao.registrar(EtapaMedida.ExtracaoDownload, it.optLong("extracao", -1))
            medicao.registrar(EtapaMedida.TransferenciaRede, it.optLong("transferencia", -1))
        }
        val opcao = dados.optString("opcao", midia.opcao)
        val qualidade = opcao.toIntOrNull() ?: 0
        val altaResolucao = if (qualidade > 1080 || dados.has("codec")) dados.videoAltaResolucao() else null
        if (altaResolucao != null && (qualidade != minOf(altaResolucao.largura, altaResolucao.altura) ||
                !altaResolucao.compativel())) {
            throw ErroMidia("Este aparelho não oferece suporte à resolução recebida.")
        }
        val produzido = Produzido(
            opcao = opcao,
            altaResolucao = altaResolucao,
            semAudio = dados.optBoolean("sem_audio"),
            codecsConfirmados = dados.optBoolean("codecs_confirmados", true),
            legendas = dados.optJSONArray("legendas")?.let { lista -> List(lista.length()) { lista.getJSONObject(it).let { l -> l.getString("idioma") to l.getString("texto") } } }.orEmpty(),
        )
        val total = dados.getInt("trilhas")
        processando()
        if (midia.formato == "m4a" && (total != 1 || produzido.opcao != "m4a" || produzido.semAudio)) {
            throw ErroMidia("A origem não forneceu a faixa M4A solicitada.")
        }
        if (total == 1 && midia.formato == "mp4") {
            val ilegiveis = trilhasIlegiveis(trilhas[0])
            if (ilegiveis == null) {
                if (!trilhas[0].renameTo(saida)) throw IOException("Falha ao mover a trilha")
            } else {
                // O MP4 é válido, mas o Android não o lê: só o contêiner é refeito.
                medicao.medir(EtapaMedida.Ffmpeg) { executarFfmpeg(remontagem(trilhas[0]), pasta, saida, diagnostico) }
                if (!ilegiveis.preservadasEm(lerTrilhas(saida).map { it.first })) {
                    throw ErroMidia("O aparelho não consegue ler o arquivo entregue pela origem.")
                }
            }
            return produzido
        }

        val argumentos = when (midia.formato) {
            "mp3" -> listOf("-i", trilhas[0].path, "-map", "0:a:0", "-c:a", "libmp3lame", "-b:a", "320k", "-f", "mp3")
            // O som é copiado como veio; o contêiner refeito ganha nome e artista e abre mais rápido em qualquer player.
            "m4a" -> listOf("-i", trilhas[0].path, "-map", "0:a:0", "-c", "copy") + etiquetas(midia) + listOf("-movflags", "+faststart", "-f", "mp4")
            "mp4" -> listOf("-i", trilhas[0].path, "-i", trilhas[1].path, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy") + etiquetas(midia) +
                listOf("-movflags", "+faststart", "-f", "mp4")
            else -> throw ErroMidia("Formato de saída indisponível.")
        }
        medicao.medir(EtapaMedida.Ffmpeg) { executarFfmpeg(argumentos, pasta, saida, diagnostico) }
        return produzido
    }

    private fun etiquetas(midia: Midia): List<String> = listOf("title" to midia.titulo, "artist" to midia.autor, "album" to midia.grupoTitulo)
        .filter { it.second.isNotBlank() }.flatMap { (nome, valor) -> listOf("-metadata", "$nome=${valor.filterNot(Char::isISOControl)}") }

    /**
     * Recorta [fonte] (MP4 ou MP3 já baixado e validado) em [saida], sem
     * recodificar: MP3 com precisão de quadro; MP4 a partir do quadro-chave
     * anterior ao início ([Trecho]).
     */
    suspend fun recortar(fonte: File, saida: File, plano: PlanoRecorte, formato: String, pasta: File, diagnostico: Diagnostico) {
        verificar()
        val inicio = segundosFfmpeg(plano.inicioMs)
        val duracao = segundosFfmpeg(plano.duracaoMs)
        val argumentos = when (formato) {
            "mp4" -> listOf(
                "-ss", inicio, "-i", fonte.path, "-t", duracao, "-map", "0:v:0", "-map", "0:a:0?", "-c", "copy",
                "-avoid_negative_ts", "make_zero", "-movflags", "+faststart", "-f", "mp4",
            )
            "mp3" -> listOf("-ss", inicio, "-i", fonte.path, "-t", duracao, "-map", "0:a:0", "-c", "copy", "-f", "mp3")
            else -> throw ErroMidia("Este formato não pode ser recortado.")
        }
        saida.delete()
        executarFfmpeg(argumentos, pasta, saida, diagnostico, "Não foi possível recortar o trecho.")
    }

    private suspend fun executarFfmpeg(
        argumentos: List<String>, pasta: File, saida: File, diagnostico: Diagnostico,
        falha: String = "O processamento local não conseguiu finalizar a mídia.",
    ) {
        currentCoroutineContext().ensureActive()
        check(aguardarProcessos()) { "Processamento anterior ainda ativo" }
        currentCoroutineContext().ensureActive()
        val registro = File(pasta, "processamento.log")
        val processo = ProcessBuilder(
            listOf(ffmpeg.path, "-hide_banner", "-nostdin", "-loglevel", "error", "-y") + argumentos + saida.path
        ).redirectErrorStream(true).redirectOutput(registro).start()
        try {
            while (!processo.waitFor(200, TimeUnit.MILLISECONDS)) currentCoroutineContext().ensureActive()
            val codigo = processo.exitValue()
            if (codigo != 0 || saida.length() == 0L) {
                val detalhe = runCatching { registro.readText().takeLast(1_500).trim() }.getOrDefault("")
                diagnostico.registrar("ffmpeg", "código $codigo: $detalhe")
                if (detalhe.contains("No space left", ignoreCase = true)) throw SemEspacoLocal()
                throw ErroMidia(falha)
            }
        } finally {
            // Na saída por cancelamento, a pasta de trabalho só é apagada depois
            // que o processo terminou de fato. Se ele não terminar, a fila não avança.
            if (processo.isAlive && !encerrar(processo)) {
                remanescentes += processo
                diagnostico.registrar("ffmpeg", "processo não terminou após SIGKILL")
            }
        }
    }

    private fun verificar() {
        if (!temQuickJs || !temFFmpeg) throw ErroMidia("O motor de mídia está incompleto neste APK.")
    }

    private fun verificarErro(dados: JSONObject, diagnostico: Diagnostico? = null) {
        if (!dados.has("erro")) return
        dados.optJSONArray("detalhe")?.let { linhas ->
            if (linhas.length() > 0) diagnostico?.registrar("yt-dlp", (0 until linhas.length()).joinToString(" | ") { linhas.getString(it) })
        }
        val mensagem = dados.getString("erro")
        throw when (dados.optString("motivo")) {
            "limite" -> ErroTemporario(mensagem, MotivoTemporario.Limite)
            "rede" -> ErroTemporario(mensagem, MotivoTemporario.Rede)
            "recusa" -> ErroTemporario(mensagem, MotivoTemporario.Recusa)
            else -> ErroMidia(mensagem)
        }
    }
}

/**
 * Pede o encerramento (SIGTERM) e espera; se o processo não sair, força com
 * SIGKILL e espera de novo. Bloqueia a thread chamadora por até alguns segundos
 * e devolve se o processo de fato terminou.
 */
internal fun encerrar(processo: Process): Boolean {
    processo.destroy()
    if (processo.waitFor(2, TimeUnit.SECONDS)) return true
    processo.destroyForcibly()
    return processo.waitFor(5, TimeUnit.SECONDS)
}

private fun JSONObject.videoAltaResolucao() =
    VideoAltaResolucao(optString("codec", "h264"), optInt("largura"), optInt("pixels_altura"))

private fun JSONObject.texto(chave: String) = if (isNull(chave)) "" else optString(chave)

internal fun enderecoHttps(valor: String): URI {
    val uri = runCatching { URI(valor.trim()) }.getOrNull()
    if (uri?.scheme != "https" || uri.host == null || uri.userInfo != null) {
        throw ErroMidia("Informe um endereço HTTPS válido.")
    }
    if (enderecoLocal(uri.host)) throw EnderecoRecusado()
    return uri
}

/**
 * IP literal de loopback, rede privada ou link-local, e nomes locais. Nomes
 * públicos que resolvem para a rede local não são detectados aqui (sem DNS).
 */
internal fun enderecoLocal(host: String): Boolean {
    val h = host.lowercase().trim('[', ']').trimEnd('.')
    if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local")) return true
    val ipv4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""").matchEntire(h)
    if (ipv4 != null) {
        val (a, b) = ipv4.destructured.toList().map { it.toInt() }
        return a == 10 || a == 127 || a == 0 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
            (a == 169 && b == 254) || (a == 100 && b in 64..127)
    }
    if (':' in h) return h == "::1" || h == "::" || h.startsWith("fe80") || h.startsWith("fc") || h.startsWith("fd")
    return false
}

internal class EnderecoRecusado : ErroMidia("Endereços da rede local não são aceitos.")

internal fun pedidoHttps(uri: URI, metodo: String = "GET", faixa: String? = null): Request =
    Request.Builder().url(uri.toASCIIString()).method(metodo, null)
        .header("Accept-Encoding", "identity")
        .apply { if (faixa != null) header("Range", faixa) }
        .build()

/** Erro de rede de um link direto, com a causa registrada no diagnóstico. */
internal fun falhaDeRede(erro: IOException, host: String, diagnostico: Diagnostico?): ErroMidia {
    if (erro is EnderecoBloqueado) {
        diagnostico?.registrar("rede", "endereço fora da internet pública: $host")
        return EnderecoRecusado()
    }
    diagnostico?.registrar("rede", "${erro.javaClass.simpleName} em $host")
    return ErroTemporario("Não foi possível conectar. Verifique a internet e tente de novo.", MotivoTemporario.Rede)
}

internal fun consultarArquivo(uri: URI, diagnostico: Diagnostico?, cliente: Call.Factory = clienteConsulta, observador: ObservadorTransferencia? = null): Consulta {
    val arquivo = uri.path.orEmpty().substringAfterLast('/').ifBlank { uri.host }
    // GET com Range também funciona com URLs assinadas para GET. Não lemos o corpo.
    val pedido = pedidoHttps(uri, faixa = "bytes=0-0")
    val chamada = cliente.newCall(pedido)
    observador?.acompanhar(chamada)
    val resposta = try {
        chamada.execute()
    } catch (erro: IOException) {
        if (observador?.cancelado() == true) throw kotlinx.coroutines.CancellationException()
        throw falhaDeRede(erro, uri.host, diagnostico)
    } finally {
        observador?.liberar(chamada)
    }
    val opcao = resposta.use {
        if (it.code !in listOf(200, 206)) {
            diagnostico?.registrar("consulta", "GET respondeu HTTP ${it.code} em ${it.request.url.host}")
            throw ErroMidia("O endereço não disponibilizou o arquivo.")
        }
        val tipo = it.header("Content-Type")
        val extensao = extensao(tipo, arquivo)
        val total = if (it.code == 206) {
            it.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
        } else it.header("Content-Length")?.toLongOrNull()
        Opcao("original", extensao, audio(tipo, extensao), tamanho = total ?: -1L)
    }
    return Consulta(uri.toASCIIString(), nomeLegivel(arquivo).take(240), "Link direto", opcoes = listOf(opcao))
}

internal fun extensao(tipo: String?, nome: String): String {
    return when (tipo?.substringBefore(';')?.trim()?.lowercase()) {
        "video/mp4" -> "mp4"
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "video/webm", "audio/webm" -> "webm"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/wav", "audio/x-wav" -> "wav"
        "application/octet-stream", null -> nome.substringAfterLast('.', "").lowercase()
            .takeIf { it in FormatosAceitos }
        else -> null
    } ?: throw ErroMidia("Escolha um arquivo MP4, MP3, M4A, WebM, OGG ou WAV.")
}
