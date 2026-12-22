package com.mediaflow.android.reproducao

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.mediaflow.android.biblioteca.gravarAtomicamente
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import org.json.JSONObject

/** Volume percebido para onde as faixas mais altas descem, em LUFS: o mesmo usado pelos serviços de música. */
internal const val VolumeAlvo = -14.0

/** Quanto baixar o player para a faixa soar como as outras. Só baixa: aumentar distorceria os picos. */
internal fun ganhoPara(lufs: Double?): Float =
    if (lufs == null || lufs <= VolumeAlvo) 1f else 10.0.pow((VolumeAlvo - lufs) / 20).toFloat().coerceIn(.15f, 1f)

/**
 * Volume percebido de um áudio pela norma ITU-R BS.1770-4: filtro que imita o
 * ouvido, blocos de 400 ms e portas que ignoram silêncio e trechos baixos.
 */
internal class MedidorDeVolume(taxa: Int, private val canais: Int) {
    private class Filtro(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun passar(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    private val agudos = List(canais) { prateleira(taxa) }
    private val graves = List(canais) { passaAltas(taxa) }
    // Um quarto de bloco por vez: os blocos se sobrepõem em 75%.
    private val passo = taxa / 10
    private val soma = DoubleArray(canais)
    private var naJanela = 0
    private val quartos = ArrayList<Double>()

    /** Um instante do áudio, com uma amostra por canal, de -1 a 1. */
    fun amostra(valor: (Int) -> Double) {
        for (c in 0 until canais) {
            val y = graves[c].passar(agudos[c].passar(valor(c)))
            soma[c] += y * y
        }
        if (++naJanela == passo) {
            quartos += soma.sum() / passo
            soma.fill(0.0)
            naJanela = 0
        }
    }

    fun lufs(): Double? {
        val blocos = (0..quartos.size - 4).map { (quartos[it] + quartos[it + 1] + quartos[it + 2] + quartos[it + 3]) / 4 }
        val audiveis = blocos.filter { it > 0 && volume(it) > -70 }
        if (audiveis.isEmpty()) return null
        val porta = volume(audiveis.average()) - 10
        return audiveis.filter { volume(it) > porta }.takeIf { it.isNotEmpty() }?.let { volume(it.average()) }
    }

    private fun volume(energia: Double) = -.691 + 10 * log10(energia)

    private companion object {
        // Os dois filtros da norma, recalculados para a taxa do arquivo.
        fun prateleira(taxa: Int): Filtro {
            val k = tan(PI * 1681.974450955533 / taxa); val q = .7071752369554196
            val vh = 10.0.pow(3.999843853973347 / 20); val vb = vh.pow(.4996667741545416)
            val a0 = 1 + k / q + k * k
            return Filtro((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
        }

        fun passaAltas(taxa: Int): Filtro {
            val k = tan(PI * 38.13547087602444 / taxa); val q = .5003270373238773
            val a0 = 1 + k / q + k * k
            return Filtro(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
        }
    }
}

/** Trechos medidos de cada faixa: três bastam para o volume geral e custam uma fração da faixa inteira. */
private const val TrechoUs = 20_000_000L

/** Decodifica trechos do começo, do meio e do fim de [uri] e devolve o volume percebido. Nulo se o áudio não abre. */
internal suspend fun medirVolume(contexto: Context, uri: Uri): Double? {
    val leitor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        leitor.setDataSource(contexto, uri, null)
        val trilha = (0 until leitor.trackCount).firstOrNull { leitor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return null
        val formato = leitor.getTrackFormat(trilha)
        leitor.selectTrack(trilha)
        val duracao = if (formato.containsKey(MediaFormat.KEY_DURATION)) formato.getLong(MediaFormat.KEY_DURATION) else 0L
        val inicios = if (duracao <= TrechoUs * 4) listOf(0L) else listOf(duracao / 8, duracao / 2 - TrechoUs / 2, duracao * 7 / 8 - TrechoUs)
        val limite = if (inicios.size == 1) Long.MAX_VALUE else TrechoUs
        val decodificador = MediaCodec.createDecoderByType(formato.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
        decodificador.configure(formato, null, null, 0)
        decodificador.start()
        val info = MediaCodec.BufferInfo()
        var medidor: MedidorDeVolume? = null
        var saida = decodificador.outputFormat
        for (inicio in inicios) {
            leitor.seekTo(inicio, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            decodificador.flush()
            var acabouEntrada = false
            while (true) {
                coroutineContext.ensureActive()
                if (!acabouEntrada) {
                    val i = decodificador.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val lido = leitor.readSampleData(decodificador.getInputBuffer(i)!!, 0)
                        val agora = leitor.sampleTime
                        acabouEntrada = lido < 0 || agora - inicio > limite
                        if (acabouEntrada) decodificador.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        else { decodificador.queueInputBuffer(i, 0, lido, agora, 0); leitor.advance() }
                    }
                }
                val o = decodificador.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) saida = decodificador.outputFormat
                if (o < 0) continue
                if (info.size > 0) {
                    val m = medidor ?: MedidorDeVolume(saida.getInteger(MediaFormat.KEY_SAMPLE_RATE), saida.getInteger(MediaFormat.KEY_CHANNEL_COUNT)).also { medidor = it }
                    somar(m, decodificador.getOutputBuffer(o)!!, info, saida)
                }
                decodificador.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        return medidor?.lufs()
    } catch (_: IOException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    } catch (_: IllegalStateException) {
        return null
    } finally {
        runCatching { codec?.release() }
        leitor.release()
    }
}

private fun somar(medidor: MedidorDeVolume, dados: ByteBuffer, info: MediaCodec.BufferInfo, formato: MediaFormat) {
    val canais = formato.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    dados.position(info.offset).limit(info.offset + info.size)
    val decimal = formato.containsKey(MediaFormat.KEY_PCM_ENCODING) && formato.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
    dados.order(ByteOrder.nativeOrder())
    if (decimal) {
        val v = dados.asFloatBuffer()
        for (i in 0 until v.remaining() / canais) medidor.amostra { c -> v.get(i * canais + c).toDouble() }
    } else {
        val v = dados.asShortBuffer()
        for (i in 0 until v.remaining() / canais) medidor.amostra { c -> v.get(i * canais + c) / 32_768.0 }
    }
}

/** Volumes já medidos, para cada faixa passar por isso uma vez só. */
internal class Volumes(private val arquivo: File) {
    private val dados = HashMap<String, Double>()

    init {
        runCatching { JSONObject(arquivo.readText()).let { raiz -> raiz.keys().forEach { dados[it] = raiz.getDouble(it) } } }
    }

    @Synchronized fun de(id: String): Double? = dados[id]

    /** [ids]: o que ainda existe na biblioteca; o resto sai junto. */
    @Synchronized fun guardar(id: String, lufs: Double, ids: Set<String>) {
        dados[id] = lufs
        dados.keys.retainAll(ids + id)
        val raiz = JSONObject()
        dados.forEach { (chave, valor) -> raiz.put(chave, Math.round(valor * 10) / 10.0) }
        try { gravarAtomicamente(arquivo, raiz.toString().toByteArray()) } catch (_: IOException) { }
    }
}
