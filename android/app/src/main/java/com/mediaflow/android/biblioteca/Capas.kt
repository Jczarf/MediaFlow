package com.mediaflow.android.biblioteca

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import androidx.core.graphics.PathParser
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.clienteHttp
import com.mediaflow.android.motor.identificarOrigem
import com.mediaflow.android.motor.quadroRepresentativo

/** De onde veio a capa guardada. A ordem é a preferência: uma melhor pode tomar o lugar de outra depois. */
internal enum class FonteDaCapa { Publicacao, Arquivo, Quadro, Propria }

/** Uma capa guardada. A data faz a interface carregar de novo quando a imagem é trocada no mesmo lugar. */
internal data class Capa(val caminho: String, val alterada: Long) {
    internal object Chave : Keyer<Capa> {
        override fun key(data: Capa, options: Options) = "${data.caminho}#${data.alterada}"
    }

    internal class Leitor(private val capa: Capa) : Fetcher {
        override suspend fun fetch(): FetchResult =
            SourceFetchResult(ImageSource(File(capa.caminho).toOkioPath(), FileSystem.SYSTEM), "image/jpeg", DataSource.DISK)

        object Fabrica : Fetcher.Factory<Capa> {
            override fun create(data: Capa, options: Options, imageLoader: ImageLoader) = Leitor(data)
        }
    }
}

/** Maior lado de uma capa guardada: nítida no player em tela cheia, sem pesar na lista. */
private const val MaiorLado = 1_280
private const val MaximoDaResposta = 8L * 1024 * 1024
private const val BuscasPorAbertura = 60

/**
 * As capas das mídias, sempre junto delas e sem depender de internet para
 * aparecer. Cada uma vem do melhor lugar possível: a publicação, o próprio
 * arquivo, um quadro do vídeo ou, sem nada disso, um desenho feito aqui.
 */
internal class Capas(private val app: Application, private val pasta: File, private val endereco: (Midia) -> Uri) {
    private val anotadas = app.getSharedPreferences("capas", Context.MODE_PRIVATE)
    private val revisao = Mutex()
    /** Já procuradas na rede desde que o app abriu: uma falha não se repete a cada visita. */
    private val procuradas = ConcurrentHashMap.newKeySet<String>()
    private val buscas = AtomicInteger()
    private val cliente: OkHttpClient by lazy { clienteHttp.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }

    fun arquivo(id: String) = File(pasta, "$id.jpg")
    fun imagem(id: String): Capa? = arquivo(id).takeIf { it.isFile }?.let { Capa(it.path, it.lastModified()) }

    /** A capa para ir dentro de um arquivo de música: menor, para não pesar em cada faixa. */
    fun paraEtiqueta(id: String): ByteArray? = arquivo(id).takeIf { it.isFile }?.let { lerImagem(it.readBytes()) }?.let { imagem ->
        java.io.ByteArrayOutputStream().also { reduzir(imagem, 640).compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray()
    }

    private fun fonte(id: String): FonteDaCapa? = anotadas.getString(id, null)?.let { nome -> FonteDaCapa.entries.firstOrNull { it.name == nome } }

    fun esquecer(id: String) {
        arquivo(id).delete()
        anotadas.edit { remove(id) }
    }

    /** A capa de um download que acabou de chegar, lida do [arquivo] ainda na área de trabalho. */
    fun criar(midia: Midia, arquivo: File) {
        procuradas += midia.id
        guardar(midia.id, daPublicacao(midia, comRede = true) ?: doArquivo(midia) { it.setDataSource(arquivo.path) } ?: desenhada(midia))
    }

    /**
     * Passa pela biblioteca uma vez: dá capa a quem não tem, tira as faixas
     * pretas das antigas e troca as provisórias quando a da publicação pode ser
     * buscada. [aoMudar] é chamado a cada capa nova.
     */
    suspend fun revisar(midias: List<Midia>, aoMudar: () -> Unit) {
        // Uma revisão por vez; quem chega durante ela já será atendido na próxima.
        if (!revisao.tryLock()) return
        try {
            for (midia in midias) {
                currentCoroutineContext().ensureActive()
                if (runCatching { revisar(midia) }.getOrDefault(false)) aoMudar()
            }
        } finally {
            revisao.unlock()
        }
    }

    private fun revisar(midia: Midia): Boolean {
        val guardada = arquivo(midia.id)
        val fonte = fonte(midia.id)
        // Vazia: o aparelho desligou enquanto ela era gravada.
        if (guardada.length() == 0L) {
            val comRede = enderecosDaCapa(midia).isNotEmpty() && podeBuscar(midia)
            return guardar(midia.id, daPublicacao(midia, comRede) ?: doArquivo(midia) { it.setDataSource(app, endereco(midia)) } ?: desenhada(midia))
        }
        val temPublicacao = enderecosDaCapa(midia).isNotEmpty()
        return when (fonte) {
            FonteDaCapa.Publicacao -> false
            // Provisória: a da publicação é a que a pessoa reconhece.
            FonteDaCapa.Arquivo, FonteDaCapa.Quadro, FonteDaCapa.Propria ->
                temPublicacao && podeBuscar(midia) && daPublicacao(midia, comRede = true)?.let { guardar(midia.id, it) } ?: false
            // De uma versão anterior do app: pode ser pequena ou ter as faixas pretas do vídeo.
            null -> revisarAntiga(midia, guardada, temPublicacao)
        }
    }

    private fun revisarAntiga(midia: Midia, guardada: File, temPublicacao: Boolean): Boolean {
        val antiga = lerImagem(guardada.readBytes()) ?: return guardar(midia.id, desenhada(midia))
        if (maxOf(antiga.width, antiga.height) < 640) {
            // Sem vez nesta abertura do app, ela fica como está e é vista de novo na próxima.
            if (temPublicacao && !podeBuscar(midia)) return false
            val melhor = daPublicacao(midia, comRede = temPublicacao) ?: doArquivo(midia) { it.setDataSource(app, endereco(midia)) }
            if (melhor != null) return guardar(midia.id, melhor)
        }
        val fonte = if (temPublicacao) FonteDaCapa.Publicacao else FonteDaCapa.Quadro
        val util = semTarjas(antiga)
        if (util === antiga) {
            anotadas.edit { putString(midia.id, fonte.name) }
            return false
        }
        return guardar(midia.id, fonte to util)
    }

    /** O app não sabe se a rede é cobrada: uma biblioteca grande se completa em algumas aberturas, e não de uma vez. */
    private fun podeBuscar(midia: Midia) = procuradas.add(midia.id) && buscas.incrementAndGet() <= BuscasPorAbertura

    private fun guardar(id: String, capa: Pair<FonteDaCapa, Bitmap>): Boolean {
        val (fonte, imagem) = capa
        val destino = arquivo(id)
        val temporario = File(destino.path + ".tmp")
        return try {
            val pronta = reduzir(semTarjas(imagem), MaiorLado)
            temporario.outputStream().use { pronta.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            temporario.renameTo(destino).also { if (it) anotadas.edit { putString(id, fonte.name) } }
        } catch (_: IOException) {
            false
        } finally {
            temporario.delete()
        }
    }

    // ---- De onde vem ----

    /** A imagem da publicação: a que já está no cache da consulta ou, com rede, a maior que a origem tiver. */
    private fun daPublicacao(midia: Midia, comRede: Boolean): Pair<FonteDaCapa, Bitmap>? {
        for (url in enderecosDaCapa(midia)) {
            val bytes = doCache(url) ?: if (comRede) daRede(url) else null
            val imagem = bytes?.let(::lerImagem) ?: continue
            // O YouTube responde com um quadradinho cinza no lugar da que não existe.
            if (imagem.width >= 200) return FonteDaCapa.Publicacao to imagem
        }
        return null
    }

    private fun doCache(url: String): ByteArray? = try {
        SingletonImageLoader.get(app).diskCache?.openSnapshot(url)?.use { it.data.toFile().readBytes() }
    } catch (_: IOException) {
        null
    }

    private fun daRede(url: String): ByteArray? = try {
        cliente.newCall(Request.Builder().url(url).build()).execute().use { resposta ->
            resposta.body?.takeIf { resposta.isSuccessful && it.contentLength() <= MaximoDaResposta }?.byteStream()?.use { entrada ->
                entrada.readNBytesAte(MaximoDaResposta)
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** O que o arquivo traz: a arte embutida (comum em músicas) ou um bom quadro do vídeo. */
    private fun doArquivo(midia: Midia, abrir: (MediaMetadataRetriever) -> Unit): Pair<FonteDaCapa, Bitmap>? {
        val leitor = MediaMetadataRetriever()
        return try {
            abrir(leitor)
            leitor.embeddedPicture?.let(::lerImagem)?.let { return FonteDaCapa.Arquivo to it }
            if (midia.audio) return null
            val duracao = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            quadroRepresentativo(leitor, duracao, MaiorLado)?.let { FonteDaCapa.Quadro to it }
        } catch (_: Exception) {
            // Arquivo ilegível agora ou codec que o aparelho não tem.
            null
        } finally {
            runCatching { leitor.release() }
        }
    }

    private fun desenhada(midia: Midia) = FonteDaCapa.Propria to desenharCapa(midia)
}

private fun java.io.InputStream.readNBytesAte(maximo: Long): ByteArray? {
    val saida = java.io.ByteArrayOutputStream()
    val parte = ByteArray(32 * 1024)
    while (true) {
        val n = read(parte)
        if (n < 0) return saida.toByteArray()
        saida.write(parte, 0, n)
        if (saida.size() > maximo) return null
    }
}

/** Onde a capa da publicação pode estar, da melhor para a pior. Vazio quando a origem não é conhecida. */
internal fun enderecosDaCapa(midia: Midia): List<String> {
    val gravado = midia.miniatura.takeIf { it.startsWith("https://") }
    val video = if (midia.plataforma == Origem.YouTube.id) {
        runCatching { identificarOrigem(midia.origem)?.idExterno }.getOrNull()?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
    } else null
    if (video == null) return listOfNotNull(gravado)
    // A lista de uma playlist traz só a pequena, com faixas pretas; pelo vídeo se chega às grandes.
    val grandes = listOf("maxresdefault", "hq720").map { "https://i.ytimg.com/vi/$video/$it.jpg" }
    val jaGrande = gravado?.takeIf { "maxres" in it || "hq720" in it }
    return (listOfNotNull(jaGrande) + grandes + listOfNotNull(gravado) + "https://i.ytimg.com/vi/$video/hqdefault.jpg").distinct()
}

/** Lê uma imagem já perto do tamanho em que ela será guardada, sem abrir inteira uma foto enorme. */
private fun lerImagem(bytes: ByteArray): Bitmap? {
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
    val maior = maxOf(medidas.outWidth, medidas.outHeight)
    if (maior <= 0) return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
        while (maior / (inSampleSize.coerceAtLeast(1) * 2) >= MaiorLado) inSampleSize = inSampleSize.coerceAtLeast(1) * 2
    })
}

private fun reduzir(imagem: Bitmap, lado: Int): Bitmap {
    val maior = maxOf(imagem.width, imagem.height)
    if (maior <= lado) return imagem
    return Bitmap.createScaledBitmap(imagem, (imagem.width * lado / maior).coerceAtLeast(1), (imagem.height * lado / maior).coerceAtLeast(1), true)
}

// ---- Faixas pretas ----

/** Parte útil de uma imagem; [direita] e [base] ficam de fora. */
internal data class AreaUtil(val esquerda: Int, val topo: Int, val direita: Int, val base: Int)

/**
 * Acha as faixas pretas de um filme em tela larga, ou as laterais de um vídeo
 * em pé. Só vale quando elas vêm em par e de tamanho parecido: uma cena
 * escura num lado só é parte da imagem.
 */
internal fun areaUtil(largura: Int, altura: Int, luz: (x: Int, y: Int) -> Int): AreaUtil {
    val inteira = AreaUtil(0, 0, largura, altura)
    if (largura < 32 || altura < 32) return inteira
    fun escura(tamanho: Int, ponto: (Int) -> Int): Boolean {
        val passo = (tamanho / 160).coerceAtLeast(1)
        var claros = 0
        var total = 0
        for (i in 0 until tamanho step passo) { total++; if (ponto(i) > 24) claros++ }
        return claros <= total * .015f
    }
    fun faixas(tamanho: Int, linhaEscura: (Int) -> Boolean): Pair<Int, Int> {
        var antes = 0
        while (antes < tamanho / 2 && linhaEscura(antes)) antes++
        var depois = 0
        while (depois < tamanho / 2 && linhaEscura(tamanho - 1 - depois)) depois++
        val emPar = antes >= tamanho * .02f && depois >= tamanho * .02f && abs(antes - depois) <= maxOf(tamanho * .03f, maxOf(antes, depois) * .5f)
        // A borda entre a faixa e a imagem é borrada pela compressão: ela sai junto.
        val folga = (tamanho / 240).coerceAtLeast(1)
        return if (emPar && tamanho - antes - depois >= tamanho * .3f) antes + folga to depois + folga else 0 to 0
    }
    val (topo, base) = faixas(altura) { y -> escura(largura) { x -> luz(x, y) } }
    val util = altura - topo - base
    val (esquerda, direita) = faixas(largura) { x -> escura(util) { y -> luz(x, topo + y) } }
    return AreaUtil(esquerda, topo, largura - direita, altura - base)
}

internal fun semTarjas(imagem: Bitmap): Bitmap {
    val pontos = IntArray(imagem.width * imagem.height)
    imagem.getPixels(pontos, 0, imagem.width, 0, 0, imagem.width, imagem.height)
    val area = areaUtil(imagem.width, imagem.height) { x, y ->
        val ponto = pontos[y * imagem.width + x]
        maxOf(ponto shr 16 and 0xff, ponto shr 8 and 0xff, ponto and 0xff)
    }
    if (area == AreaUtil(0, 0, imagem.width, imagem.height)) return imagem
    return Bitmap.createBitmap(imagem, area.esquerda, area.topo, area.direita - area.esquerda, area.base - area.topo)
}

// ---- Capa desenhada ----

/** Tons profundos da família da marca e os frios que combinam com ela. */
private val Paletas = listOf(
    0xffb8232f to 0xff4a0f19, 0xff8c1b3a to 0xff300a1c, 0xff6d2259 to 0xff260c26, 0xff43307c to 0xff170f33,
    0xff1f4f8f to 0xff0a1c38, 0xff11626b to 0xff062a30, 0xff1d6a4c to 0xff08291d,
).map { (claro, escuro) -> claro.toInt() to escuro.toInt() }

private const val TracoDaMarca = "M4.5,17.074 V9.721 A3.088,3.088 0 0 1 10.676,9.721 V15.309 M10.676,9.721 A3.088,3.088 0 0 1 16.853,9.721 V17.368 M14.206,14.721 L16.853,17.368 L19.5,14.721"

/** Alturas das barras, de 0 a 1: sempre as mesmas para a mesma mídia, e diferentes entre uma e outra. */
internal fun ondaDaCapa(semente: String, barras: Int): List<Float> {
    val acaso = kotlin.random.Random(semente.hashCode())
    return List(barras) { i ->
        // Cresce para o meio, como o desenho de um som.
        val curva = sin((i + 1f) / (barras + 1) * PI).toFloat()
        (.24f + .76f * curva) * (.45f + .55f * acaso.nextFloat())
    }
}

/** Para o que não traz imagem nenhuma: a cor e a onda vêm da própria mídia, e o traço ao fundo é o da logo. */
internal fun desenharCapa(midia: Midia): Bitmap {
    val largura = if (midia.audio) 800 else 1_280
    val altura = if (midia.audio) 800 else 720
    val menor = minOf(largura, altura).toFloat()
    // A mesma cor para tudo de um artista, como uma coleção de discos.
    val (claro, escuro) = Paletas[Math.floorMod(midia.autor.ifBlank { midia.titulo.ifBlank { midia.id } }.hashCode(), Paletas.size)]
    val imagem = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
    val tela = Canvas(imagem)
    val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
    tinta.shader = LinearGradient(0f, 0f, largura * .75f, altura.toFloat(), claro, escuro, Shader.TileMode.CLAMP)
    tela.drawRect(0f, 0f, largura.toFloat(), altura.toFloat(), tinta)
    tinta.shader = null
    PathParser.createPathFromPathData(TracoDaMarca)?.let { traco ->
        val escala = menor * 1.5f / 24
        traco.transform(Matrix().apply { setScale(escala, escala); postTranslate(largura - menor * 1.12f, -menor * .3f) })
        tinta.style = Paint.Style.STROKE
        tinta.strokeCap = Paint.Cap.ROUND
        tinta.strokeJoin = Paint.Join.ROUND
        tinta.strokeWidth = 2.35f * escala
        tinta.color = 0x17ffffff
        tela.drawPath(traco, tinta)
        tinta.style = Paint.Style.FILL
    }
    tinta.color = 0xf2ffffff.toInt()
    if (midia.audio) {
        val onda = ondaDaCapa(midia.id + midia.titulo, 7)
        // Estreita o bastante para caber inteira também no player, que corta os lados de um quadrado.
        val barra = menor * .048f
        val passo = barra * 1.75f
        var x = largura / 2f - (passo * (onda.size - 1) + barra) / 2
        onda.forEach { altura01 ->
            val meia = maxOf(barra / 2, menor * .24f * altura01)
            tela.drawRoundRect(RectF(x, altura / 2f - meia, x + barra, altura / 2f + meia), barra / 2, barra / 2, tinta)
            x += passo
        }
    } else {
        val lado = menor * .15f
        val seta = android.graphics.Path().apply {
            moveTo(largura / 2f - lado * .72f, altura / 2f - lado)
            lineTo(largura / 2f + lado, altura / 2f)
            lineTo(largura / 2f - lado * .72f, altura / 2f + lado)
            close()
        }
        // O contorno arredonda os cantos da seta.
        tinta.style = Paint.Style.FILL_AND_STROKE
        tinta.strokeJoin = Paint.Join.ROUND
        tinta.strokeWidth = lado * .32f
        tela.drawPath(seta, tinta)
    }
    return imagem
}
