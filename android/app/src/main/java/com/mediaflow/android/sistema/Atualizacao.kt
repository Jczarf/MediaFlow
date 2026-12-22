package com.mediaflow.android.sistema

import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import com.mediaflow.android.BuildConfig
import com.mediaflow.android.biblioteca.gravarAtomicamente
import com.mediaflow.android.motor.clienteHttp

/** Motivo, em português, para mostrar a quem pediu a verificação. */
internal class FalhaVerificacao(mensagem: String) : Exception(mensagem)

/** Resposta do GitHub que não é um sucesso. */
internal class RespostaRecusada(val codigo: Int) : IOException("HTTP $codigo")

internal data class Novidade(
    val versao: String, val publicada: String?, val destaques: List<String>,
    /** Tamanho do APK, ou `null` quando a release não o traz: aí só a página é oferecida. */
    val apk: Long?,
) {
    fun json(): JSONObject = JSONObject().put("versao", versao).put("publicada", publicada)
        .put("destaques", JSONArray(destaques)).put("apk", apk)

    companion object {
        /** O arquivo é local e alterável: cada campo só vale se tiver a forma esperada. */
        fun ler(dados: JSONObject?): Novidade? {
            val versao = (dados?.opt("versao") as? String)?.takeIf { numerosDaVersao(it) != null } ?: return null
            val itens = dados.optJSONArray("destaques")
            return Novidade(
                versao, (dados.opt("publicada") as? String)?.takeIf { lerInstante(it) != null },
                (0 until (itens?.length() ?: 0)).mapNotNull { (itens?.opt(it) as? String)?.take(MaximoTexto) }.take(MaximoDestaques),
                (dados.opt("apk") as? Number)?.toLong()?.takeIf { it > 0 },
            )
        }
    }
}

internal data class EstadoAtualizacao(
    val ativada: Boolean = true, val novidade: Novidade? = null, val verificadoEm: Instant? = null,
    val ignorada: Boolean = false, val baixada: Boolean = false, val mostrar: Boolean = false,
)

internal const val MaximoDestaques = 6
internal const val MaximoTexto = 180
private const val TamanhoMaximo = 4L * 1024 * 1024
private val Lembrete: Duration = Duration.ofDays(7)
/** Link acionado e versão ainda antiga: lembrete, sem confirmação de download. */
private val LembreteBaixada: Duration = Duration.ofDays(1)
private val FormatoVersao = Regex("""\d{1,4}\.\d{1,4}\.\d{1,4}""")
private val FormatoTag = Regex("""android-v(\d{1,4}\.\d{1,4}\.\d{1,4})""")

internal fun numerosDaVersao(versao: String): List<Int>? =
    versao.takeIf(FormatoVersao::matches)?.split(".")?.map(String::toInt)

/** Negativo se [a] é mais antiga que [b]; as duas já validadas por [numerosDaVersao]. */
internal fun compararVersoes(a: List<Int>, b: List<Int>): Int =
    a.zip(b).firstNotNullOfOrNull { (x, y) -> x.compareTo(y).takeIf { it != 0 } } ?: 0

internal fun lerInstante(valor: String?): Instant? = runCatching { OffsetDateTime.parse(valor).toInstant() }.getOrNull()

/** Itens da seção "Destaques" das notas, como texto simples. */
internal fun destaquesDasNotas(notas: String?): List<String> {
    val linhas = notas.orEmpty().replace("\r\n", "\n").split("\n")
    val inicio = linhas.indexOfFirst { it.trimEnd() == "## Destaques" }
    if (inicio < 0) return emptyList()
    val itens = mutableListOf<String>()
    for (linha in linhas.drop(inicio + 1)) {
        when {
            linha.startsWith("## ") || linha.startsWith("<details") -> break
            linha.startsWith("- ") || linha.startsWith("* ") -> itens += linha.drop(2).trim()
            itens.isNotEmpty() && linha.startsWith("  ") && linha.isNotBlank() -> itens[itens.lastIndex] += " " + linha.trim()
        }
    }
    return itens.map { it.replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1").replace(Regex("[*`<>]"), "").trim() }
        .filter(String::isNotEmpty)
        .map { if (it.length <= MaximoTexto) it else it.take(MaximoTexto - 1).trimEnd() + "…" }
        .take(MaximoDestaques)
}

/** A maior versão publicada do Android, se for mais nova do que a instalada. */
internal fun maisNova(resposta: String, atual: String): Novidade? {
    val releases = try { JSONArray(resposta) } catch (_: JSONException) {
        throw FalhaVerificacao("A resposta do GitHub não pôde ser lida. Tente mais tarde.")
    }
    var melhor = numerosDaVersao(atual) ?: return null
    var escolhida: Novidade? = null
    for (i in 0 until releases.length()) {
        val release = releases.optJSONObject(i) ?: continue
        if (release.opt("draft") != false || release.opt("prerelease") != false) continue
        val versao = FormatoTag.matchEntire(release.opt("tag_name") as? String ?: continue)?.groupValues?.get(1) ?: continue
        val numeros = numerosDaVersao(versao) ?: continue
        if (compararVersoes(numeros, melhor) <= 0) continue
        val anexos = release.optJSONArray("assets")
        val apk = (0 until (anexos?.length() ?: 0)).mapNotNull { anexos?.optJSONObject(it) }
            .firstOrNull { it.opt("name") == "MediaFlow-$versao-android.apk" && it.opt("state") == "uploaded" }
        melhor = numeros
        escolhida = Novidade(
            versao, (release.opt("published_at") as? String)?.takeIf { lerInstante(it) != null },
            destaquesDasNotas(release.opt("body") as? String), apk?.optLong("size")?.takeIf { it > 0 },
        )
    }
    return escolhida
}

/** A falha que uma versão mais nova costuma resolver (a origem mudou e o extrator ficou para trás). */
internal fun pedeVersaoNova(erro: String?): Boolean = erro?.contains("extrator pode estar desatualizado") == true

private fun buscarNoGitHub(url: String): String {
    val cliente = clienteHttp.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
    val pedido = Request.Builder().url(url).header("Accept", "application/vnd.github+json").header("User-Agent", "MediaFlow").build()
    cliente.newCall(pedido).execute().use { resposta ->
        if (resposta.request.url.host != "api.github.com") throw FalhaVerificacao("O GitHub respondeu de um endereço inesperado.")
        if (!resposta.isSuccessful) throw RespostaRecusada(resposta.code)
        val fonte = resposta.body?.source() ?: throw IOException("sem corpo")
        if (fonte.request(TamanhoMaximo + 1)) throw FalhaVerificacao("A resposta do GitHub não pôde ser lida. Tente mais tarde.")
        return fonte.readUtf8()
    }
}

/** A Activity conserva este estado na rotação e o descarta ao ser encerrada. */
internal class SessaoAtualizacao : ViewModel() {
    internal var tentada = false
    private val resultado = MutableStateFlow<String?>(null)
    val candidata = resultado.asStateFlow()
    var apresentada = false

    fun iniciar(atualizador: Atualizador) {
        if (tentada) return
        viewModelScope.launch {
            atualizador.verificarAutomaticamente(this@SessaoAtualizacao)?.let { resultado.value = it }
        }
    }
}

/** Consulta as releases públicas e lembra a decisão da pessoa. O download abre no navegador. */
internal class Atualizador(
    raiz: File,
    private val repositorio: String?,
    private val atual: String = BuildConfig.VERSION_NAME,
    private val buscar: (String) -> String = ::buscarNoGitHub,
    private val agora: () -> Instant = Instant::now,
) {
    private val arquivo = File(raiz, "atualizacao.json")
    private var consulta: CompletableDeferred<Result<EstadoAtualizacao>>? = null
    private var dados = runCatching { JSONObject(arquivo.readText()) }.getOrDefault(JSONObject())
    private val fluxo = MutableStateFlow(calcular())
    val estado = fluxo.asStateFlow()

    private fun instante(chave: String) = lerInstante(dados.opt(chave) as? String)

    private fun calcular(): EstadoAtualizacao {
        val ativada = dados.opt("ativada") != false
        val instalada = numerosDaVersao(atual)
        // Depois de atualizar, a comparação é sempre com a versão instalada.
        val novidade = Novidade.ler(dados.optJSONObject("novidade"))
            ?.takeIf { repositorio != null && instalada != null && compararVersoes(numerosDaVersao(it.versao)!!, instalada) > 0 }
        val lembrar = instante("lembrar_em").takeIf { novidade != null && dados.opt("lembrar_versao") == novidade.versao }
        val momento = agora()
        // Um relógio adiantado e depois corrigido não pode calar o aviso para sempre.
        val calado = lembrar != null && momento < lembrar && lembrar <= momento.plus(Lembrete)
        val ignorada = novidade != null && dados.opt("ignorada") == novidade.versao
        return EstadoAtualizacao(
            ativada, novidade, instante("verificado_em"), ignorada,
            baixada = novidade?.apk != null && dados.opt("baixada") == novidade.versao,
            mostrar = novidade != null && ativada && !ignorada && !calado,
        )
    }

    /** Aplica em memória e grava; sem gravação, vale até o app ser encerrado. */
    @Synchronized
    private fun salvar(vararg mudancas: Pair<String, Any?>): Boolean {
        val novos = JSONObject(dados.toString())
        for ((chave, valor) in mudancas) if (valor == null) novos.remove(chave) else novos.put(chave, valor)
        dados = novos
        val gravou = try { gravarAtomicamente(arquivo, novos.toString().toByteArray()); true } catch (_: IOException) { false } catch (_: SecurityException) { false }
        fluxo.value = calcular()
        return gravou
    }

    /** Os prazos dependem da hora: reavalia ao voltar ao app. */
    @Synchronized
    fun reavaliar() { fluxo.value = calcular() }

    /** A falha consome a tentativa nesta sessão e conserva a última versão conhecida. */
    suspend fun verificarAutomaticamente(sessao: SessaoAtualizacao): String? {
        val (pedido, iniciar) = synchronized(this) {
            if (sessao.tentada || dados.opt("ativada") == false) return null
            sessao.tentada = true
            prepararConsulta()
        }
        return executarConsulta(pedido, iniciar).getOrNull()?.takeIf { it.mostrar }?.novidade?.versao
    }

    @Throws(FalhaVerificacao::class)
    suspend fun verificar(): EstadoAtualizacao {
        val (pedido, iniciar) = synchronized(this) { prepararConsulta() }
        return executarConsulta(pedido, iniciar).getOrThrow()
    }

    private fun prepararConsulta(): Pair<CompletableDeferred<Result<EstadoAtualizacao>>, Boolean> {
        consulta?.let { return it to false }
        val pedido = CompletableDeferred<Result<EstadoAtualizacao>>()
        consulta = pedido
        return pedido to true
    }

    private suspend fun executarConsulta(
        pedido: CompletableDeferred<Result<EstadoAtualizacao>>, iniciar: Boolean,
    ): Result<EstadoAtualizacao> {
        if (iniciar) withContext(NonCancellable + Dispatchers.IO) {
            // Uma Activity pode fechar enquanto outra ou a consulta manual aguarda a mesma resposta.
            val resultado = runCatching {
                val novidade = maisNova(consultar(), atual)
                salvar("novidade" to novidade?.json(), "verificado_em" to marca(agora()), "tentado_em" to null)
                fluxo.value
            }
            synchronized(this@Atualizador) {
                consulta = null
                pedido.complete(resultado)
            }
        }
        return pedido.await()
    }

    private fun consultar(): String {
        val caminho = repositorio?.removePrefix("https://github.com")
            ?: throw FalhaVerificacao("Esta cópia do MediaFlow não tem um repositório oficial configurado.")
        return try {
            buscar("https://api.github.com/repos$caminho/releases?per_page=30")
        } catch (erro: RespostaRecusada) {
            throw FalhaVerificacao(
                when (erro.codigo) {
                    403, 429 -> "O GitHub limitou as consultas desta rede. Tente daqui a uma hora."
                    404 -> "A página de versões do MediaFlow não está disponível agora."
                    else -> "O GitHub está com problemas. Tente mais tarde."
                },
            )
        } catch (_: IOException) {
            throw FalhaVerificacao("Não foi possível conectar ao GitHub. Verifique a internet e tente novamente.")
        } catch (_: SecurityException) {
            throw FalhaVerificacao("Não foi possível conectar ao GitHub. Verifique a internet e tente novamente.")
        }
    }

    private fun marca(instante: Instant) = instante.truncatedTo(ChronoUnit.SECONDS).toString()

    private fun lembrar(prazo: Duration) = arrayOf<Pair<String, Any?>>(
        "lembrar_versao" to fluxo.value.novidade?.versao, "lembrar_em" to marca(agora().plus(prazo)),
    )

    fun adiar() { if (fluxo.value.novidade != null) salvar(*lembrar(if (fluxo.value.baixada) LembreteBaixada else Lembrete)) }

    fun ignorar() { fluxo.value.novidade?.let { salvar(*lembrar(Lembrete), "ignorada" to it.versao) } }

    /** O link do pacote foi acionado: a versão deixa de estar ignorada. */
    fun baixar() { fluxo.value.novidade?.takeIf { it.apk != null }?.let { salvar(*lembrar(LembreteBaixada), "baixada" to it.versao, "ignorada" to null) } }

    fun ativar(ativada: Boolean): Boolean = salvar("ativada" to ativada)

    /** Endereços montados a partir do repositório oficial, nunca copiados da resposta. */
    fun pagina(novidade: Novidade) = "$repositorio/releases/tag/android-v${novidade.versao}"

    /** Todas as versões, para quando não há uma nova a mostrar. */
    fun versoes(): String? = repositorio?.let { "$it/releases" }

    fun arquivo(novidade: Novidade): String? = novidade.apk?.let {
        "$repositorio/releases/download/android-v${novidade.versao}/MediaFlow-${novidade.versao}-android.apk"
    }
}
