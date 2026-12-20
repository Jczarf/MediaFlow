package com.mediaflow.android

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/** Decodifica o primeiro quadro no aparelho e devolve "larguraxaltura"; falha se nada sair em 10 s. */
internal fun primeiroQuadro(arquivo: File): String {
    val extrator = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extrator.setDataSource(arquivo.path)
        val indice = (0 until extrator.trackCount).first {
            extrator.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")
        }
        extrator.selectTrack(indice)
        val formato = extrator.getTrackFormat(indice)
        val nome = requireNotNull(MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(formato))
        val decodificador = MediaCodec.createByCodecName(nome).also { codec = it }
        decodificador.configure(formato, null, null, 0)
        decodificador.start()
        val info = MediaCodec.BufferInfo()
        val limite = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < limite) {
            val entrada = decodificador.dequeueInputBuffer(10_000)
            if (entrada >= 0) {
                val lidos = extrator.readSampleData(requireNotNull(decodificador.getInputBuffer(entrada)), 0)
                if (lidos < 0) decodificador.queueInputBuffer(entrada, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                else {
                    decodificador.queueInputBuffer(entrada, 0, lidos, extrator.sampleTime, 0)
                    extrator.advance()
                }
            }
            val saida = decodificador.dequeueOutputBuffer(info, 10_000)
            if (saida >= 0 && info.size > 0) {
                val f = decodificador.outputFormat
                fun lado(maior: String, menor: String, padrao: String) =
                    if (f.containsKey(maior)) f.getInteger(maior) - f.getInteger(menor) + 1 else f.getInteger(padrao)
                return "${lado("crop-right", "crop-left", MediaFormat.KEY_WIDTH)}x${lado("crop-bottom", "crop-top", MediaFormat.KEY_HEIGHT)}"
            }
        }
        error("Nenhum quadro decodificado")
    } finally {
        codec?.release()
        extrator.release()
    }
}
