package com.mediaflow.android.motor

import android.media.MediaCodecList
import android.media.MediaFormat

/**
 * Vídeo fora do H.264 até 1080p: qualquer codec acima disso ou VP9 em resolução menor.
 * O catálogo usa o lado menor, mas o decodificador recebe as dimensões reais.
 */
internal data class VideoAltaResolucao(val codec: String, val largura: Int, val altura: Int) {
    private val mime get() = when (codec) {
        "vp9" -> "video/x-vnd.on2.vp9"
        "av1" -> "video/av01"
        "h264" -> "video/avc"
        else -> null
    }

    /** [fps] 0 indica taxa desconhecida: só as dimensões são conferidas. */
    fun compativel(
        fps: Double = 0.0,
        decodifica: (String, Int, Int) -> Boolean = { tipo, l, a -> temDecodificador(tipo, l, a, fps) },
    ): Boolean {
        val tipo = mime ?: return false
        val minimo = if (codec == "av1") 1081 else 1
        return minOf(largura, altura) in minimo..2160 && decodifica(tipo, largura, altura)
    }

    fun conferir(tipos: List<String>, larguraReal: Int, alturaReal: Int, semAudio: Boolean) {
        val videos = tipos.filter { it.startsWith("video/") }
        val audios = tipos.filter { it.startsWith("audio/") }
        if (mime == null || videos.singleOrNull() != mime || largura != larguraReal || altura != alturaReal) {
            throw ErroMidia("O vídeo recebido não corresponde ao codec ou à resolução escolhida.")
        }
        if (audios.any { it != "audio/mp4a-latm" } || (!semAudio && audios.isEmpty())) {
            throw ErroMidia("O vídeo recebido não contém áudio AAC compatível.")
        }
    }
}

/** Plano de um VP9 já conferido, para validar o trecho recortado dele; `null` nos demais codecs. */
internal fun planoVp9(trilhas: List<Triple<String, Int, Int>>): VideoAltaResolucao? =
    trilhas.firstOrNull { it.first.startsWith("video/") }
        ?.takeIf { codecDoMime(it.first) == "vp9" }
        ?.let { VideoAltaResolucao("vp9", it.second, it.third) }

private val decodificadores by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS) }

private fun temDecodificador(mime: String, largura: Int, altura: Int, fps: Double): Boolean = try {
    if (fps > 0) {
        decodificadores.codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                runCatching {
                    info.getCapabilitiesForType(mime).videoCapabilities
                        ?.areSizeAndRateSupported(largura, altura, fps) == true
                }.getOrDefault(false)
        }
    } else {
        decodificadores.findDecoderForFormat(MediaFormat.createVideoFormat(mime, largura, altura)) != null
    }
} catch (_: RuntimeException) {
    false
}
