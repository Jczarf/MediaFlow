package com.mediaflow.android.reproducao

import com.mediaflow.android.biblioteca.gravarAtomicamente
import com.mediaflow.android.motor.tamanhoDoId3
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Uma linha da letra. [ms] é quando ela começa; nulo quando não se sabe. Vazia, separa as estrofes. */
internal data class LinhaDaLetra(val ms: Long?, val texto: String)

internal data class Letra(val linhas: List<LinhaDaLetra>) {
    /** Acompanha a música. */
    val sincronizada = linhas.any { it.ms != null }

    /** A linha que está sendo cantada em [ms]; -1 antes da primeira. */
    fun linhaEm(ms: Long): Int = linhas.indexOfLast { it.ms != null && it.ms <= ms }

    /** Só o texto, para a etiqueta do arquivo. */
    val texto get() = linhas.joinToString("\n") { it.texto }

    /** No formato LRC, que a pessoa consegue ler e corrigir. */
    fun escrever(): String = linhas.joinToString("\n") { l ->
        if (l.ms == null) l.texto else "[%02d:%02d.%02d] %s".format(java.util.Locale.ROOT, l.ms / 60_000, l.ms / 1_000 % 60, l.ms / 10 % 100, l.texto).trimEnd()
    }
}

internal const val MaximoDaLetra = 64 * 1024

private val TempoDeLegenda = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->.*""")
private val TempoLrc = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val EtiquetaLrc = Regex("""\[(ar|al|ti|au|by|re|ve|length|offset|la|#)\s*:(.*)]""", RegexOption.IGNORE_CASE)
private val Marcacao = Regex("<[^>]*>")

private fun fracao(texto: String) = if (texto.isEmpty()) 0L else texto.padEnd(3, '0').take(3).toLong()

/** Sem marcações, códigos de HTML nem as notinhas que cercam uma letra em legendas. */
private fun limparFala(texto: String): String = texto.replace(Marcacao, "")
    .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
    .replace(Regex("[\u200B-\u200F\u202A-\u202E\u2060\uFEFF]"), "").replace("🎵", "").replace("🎶", "").replace(Regex("\\s+"), " ").trim(' ', '♪', '♫', '♬')

/** Entende LRC, legendas (WebVTT e SRT) e texto puro. Nulo quando não sobra nada para ler. */
internal fun lerLetra(texto: String): Letra? {
    val linhas = texto.removePrefix("\uFEFF").take(LimiteDaEntrada).lines()
    val letra = when {
        linhas.any { TempoDeLegenda.matches(it.trim()) } -> deLegenda(linhas)
        linhas.any { TempoLrc.matchesAt(it.trimStart(), 0) } -> deLrc(linhas)
        else -> dePuro(linhas)
    }
    return Letra(letra).takeIf { l -> l.linhas.any { it.texto.isNotEmpty() } }
}

/** Uma legenda publicada pode ser bem maior que a letra que sai dela. */
private const val LimiteDaEntrada = 1024 * 1024

private fun deLegenda(linhas: List<String>): List<LinhaDaLetra> {
    val saida = mutableListOf<LinhaDaLetra>()
    var i = 0
    while (i < linhas.size) {
        val tempo = TempoDeLegenda.matchEntire(linhas[i++].trim()) ?: continue
        val (h, m, s, f) = tempo.destructured
        val fala = StringBuilder()
        while (i < linhas.size && linhas[i].isNotBlank()) fala.append(' ').append(linhas[i++])
        val dita = limparFala(fala.toString())
        val ms = (h.toLongOrNull() ?: 0) * 3_600_000 + m.toLong() * 60_000 + s.toLong() * 1_000 + fracao(f)
        // A mesma fala em dois blocos seguidos é uma linha só.
        if (dita.isNotEmpty() && saida.lastOrNull()?.texto != dita) saida += LinhaDaLetra(ms, dita)
    }
    return saida.sortedBy { it.ms }
}

private fun deLrc(linhas: List<String>): List<LinhaDaLetra> {
    var ajuste = 0L
    val saida = mutableListOf<LinhaDaLetra>()
    for (linha in linhas) {
        val crua = linha.trim()
        val etiqueta = EtiquetaLrc.matchEntire(crua)
        if (etiqueta != null) {
            if (etiqueta.groupValues[1].equals("offset", true)) ajuste = etiqueta.groupValues[2].trim().toLongOrNull()?.coerceIn(-60_000, 60_000) ?: 0
            continue
        }
        // Um refrão pode vir uma vez só, com todos os tempos dele na frente.
        val tempos = mutableListOf<Long>()
        var inicio = 0
        while (true) {
            val t = TempoLrc.matchAt(crua, inicio) ?: break
            tempos += t.groupValues[1].toLong() * 60_000 + t.groupValues[2].toLong() * 1_000 + fracao(t.groupValues[3])
            inicio = t.range.last + 1
            while (inicio < crua.length && crua[inicio] == ' ') inicio++
        }
        val dita = limparFala(crua.substring(inicio))
        if (tempos.isNotEmpty()) tempos.mapTo(saida) { LinhaDaLetra(it, dita) }
        // Sem tempo no meio das outras: continua a linha de antes.
        else if (dita.isNotEmpty() && saida.isNotEmpty()) saida += LinhaDaLetra(saida.last().ms, dita)
    }
    return saida.map { it.copy(ms = (it.ms!! - ajuste).coerceAtLeast(0)) }.sortedBy { it.ms }
}

private fun dePuro(linhas: List<String>): List<LinhaDaLetra> {
    val saida = mutableListOf<LinhaDaLetra>()
    linhas.map { limparFala(it) }.forEach { if (it.isNotEmpty() || saida.lastOrNull()?.texto?.isNotEmpty() == true) saida += LinhaDaLetra(null, it) }
    while (saida.lastOrNull()?.texto?.isEmpty() == true) saida.removeAt(saida.lastIndex)
    return saida
}

private const val MaximoDaEtiquetaId3 = 8 * 1024 * 1024L

/** A letra que já veio dentro de um MP3 (quadro USLT do ID3), como os players de computador a gravam. */
internal fun letraDoId3(entrada: InputStream): String? {
    val cabecalho = entrada.lerAte(10)
    val tamanho = tamanhoDoId3(cabecalho)
    if (tamanho !in 11..MaximoDaEtiquetaId3) return null
    val versao = cabecalho[3].toInt()
    // Bytes embaralhados para rádios antigos (unsynchronisation) e a versão 2.2 são raros demais para valer o risco.
    if (versao !in 3..4 || cabecalho[5].toInt() and 0xC0 != 0) return null
    val corpo = entrada.lerAte((tamanho - 10).toInt())
    var i = 0
    while (i + 10 <= corpo.size && corpo[i] != 0.toByte()) {
        val nome = String(corpo, i, 4, Charsets.ISO_8859_1)
        val bits = if (versao == 4) 7 else 8
        val quadro = (4..7).fold(0L) { soma, k -> (soma shl bits) or (corpo[i + k].toLong() and if (versao == 4) 0x7f else 0xff) }
        val inicio = i + 10
        if (quadro <= 0 || inicio + quadro > corpo.size) return null
        if (nome == "USLT" && quadro > 4) return textoDoQuadro(corpo.copyOfRange(inicio, (inicio + quadro).toInt()))?.trim()?.ifEmpty { null }
        i = (inicio + quadro).toInt()
    }
    return null
}

private fun InputStream.lerAte(quantos: Int): ByteArray {
    val saida = ByteArray(quantos)
    var lidos = 0
    while (lidos < quantos) { val n = read(saida, lidos, quantos - lidos); if (n < 0) break; lidos += n }
    return if (lidos == quantos) saida else saida.copyOf(lidos)
}

/** Codificação, idioma e uma descrição que termina em zero; o resto é a letra. */
private fun textoDoQuadro(q: ByteArray): String? {
    val largo = q[0].toInt() in 1..2
    val codigo = when (q[0].toInt()) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> return null }
    var i = 4
    if (largo) { while (i + 1 < q.size && (q[i].toInt() != 0 || q[i + 1].toInt() != 0)) i += 2; i += 2 } else { while (i < q.size && q[i].toInt() != 0) i++; i++ }
    return if (i >= q.size) null else String(q, i, q.size - i, codigo).trimEnd('\u0000').replace("\r\n", "\n").replace('\r', '\n')
}

/** As letras guardadas pelo app: a que veio com o vídeo e a que a pessoa escreveu, que toma o lugar dela. */
internal class Letras(private val pasta: File) {
    private val mudancas = MutableStateFlow(0)
    /** Muda quando alguma letra é gravada ou tirada. */
    val versao = mudancas.asStateFlow()

    private fun arquivo(id: String) = File(pasta, "$id.txt")

    fun texto(id: String): String? = try { arquivo(id).takeIf { it.isFile }?.readText()?.ifBlank { null } } catch (_: IOException) { null }

    fun todas(): Map<String, String> = pasta.listFiles { f -> f.name.endsWith(".txt") }.orEmpty().map { it.name.removeSuffix(".txt") }.mapNotNull { id -> texto(id)?.let { id to it } }.toMap()

    /** Em branco, tira a que houver. */
    @Throws(IOException::class)
    fun guardar(id: String, texto: String) {
        val pronto = texto.replace("\r\n", "\n").trim().take(MaximoDaLetra)
        if (pronto.isEmpty()) arquivo(id).delete() else { pasta.mkdirs(); gravarAtomicamente(arquivo(id), pronto.toByteArray()) }
        mudancas.update { it + 1 }
    }

    fun apagar(id: String) { arquivo(id).delete() }
}
