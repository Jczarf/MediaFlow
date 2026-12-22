package com.mediaflow.android.motor

import java.io.IOException
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.Request

private val EnderecoNoTexto = Regex("""https://[^\s<>"“”]+""")

/** O campo do link aceita até este tamanho; um endereço maior não é de uma publicação. */
private const val MaximoDoLink = 4_096

/**
 * O link dentro de um texto recebido pelo menu Compartilhar, que costuma vir
 * com o título junto. Prefere uma das origens conhecidas; sem nenhuma, vale o
 * primeiro endereço HTTPS. Só separa o texto: quem valida é a consulta.
 */
internal fun linkCompartilhado(texto: String?): String? {
    val links = EnderecoNoTexto.findAll(texto.orEmpty().take(4 * MaximoDoLink))
        .map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '…', '»') }
        .filter { it.length in "https://a".length..MaximoDoLink }.toList()
    return links.firstOrNull { origemDoLink(it) != null } ?: links.firstOrNull()
}

internal data class RespostaCompartilhamento(val codigo: Int, val destino: String?)

/** Sem cookies e sem redirecionamento automático: cada salto é validado antes de conectar. */
private val clienteCompartilhamento by lazy {
    clienteConsulta.newBuilder().followRedirects(false).followSslRedirects(false)
        .proxy(Proxy.NO_PROXY).build()
}

internal fun resolverCompartilhamento(entrada: Endereco, observador: ObservadorTransferencia? = null): Endereco {
    val inicio = System.nanoTime()
    return resolverCompartilhamento(entrada) { url ->
        val restante = 15_000 - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio)
        if (restante <= 0) throw ErroMidia("A origem demorou para resolver o link. Tente novamente.")
        try {
            val chamada = clienteCompartilhamento.newCall(Request.Builder().url(url).get().build())
            chamada.timeout().timeout(restante, TimeUnit.MILLISECONDS)
            observador?.acompanhar(chamada)
            try {
                chamada.execute().use { RespostaCompartilhamento(it.code, it.header("Location")) }
            } finally {
                observador?.liberar(chamada)
            }
        } catch (erro: IOException) {
            if (erro is ErroMidia) throw erro
            throw falhaDeRede(erro, entrada.origem.nome, null)
        }
    }
}

/** Só consulta aliases oficiais; o extrator recebe o endereço estável, nunca HTML ou destinos externos. */
internal fun resolverCompartilhamento(
    entrada: Endereco, consultar: (String) -> RespostaCompartilhamento,
): Endereco {
    val origem = entrada.origem
    val nome = origem.nome
    val mensagem = "Não foi possível resolver o link de compartilhamento de $nome. Abra o vídeo e copie seu endereço direto."
    val login = "O conteúdo de $nome exige login. O MediaFlow não usa contas nem cookies."
    if (origem !in setOf(Origem.Facebook, Origem.Instagram)) throw ErroMidia(mensagem)
    // Não confie em Endereco construído manualmente: valide a entrada antes da primeira conexão.
    val validada = runCatching { identificarOrigem(entrada.url, origem) }.getOrNull()
        ?: throw ErroMidia(mensagem)
    var atual = validada
    val visitados = mutableSetOf<String>()
    repeat(5) {
        if (atual.idExterno != null) return atual
        if (!visitados.add(atual.url)) throw ErroMidia(mensagem)
        val resposta = consultar(atual.url)
        if (resposta.codigo == 401) throw ErroMidia(login)
        if (resposta.codigo == 403) throw ErroMidia("A plataforma recusou o acesso ao link de compartilhamento. Abra o vídeo e copie seu endereço direto.")
        if (resposta.codigo !in listOf(301, 302, 303, 307, 308) || resposta.destino.isNullOrBlank())
            throw ErroMidia(mensagem)
        val destino = runCatching { URI(atual.url).resolve(resposta.destino) }.getOrNull()
            ?: throw ErroMidia(mensagem)
        if (origemDoLink(destino.toString()) != origem)
            throw ErroMidia("O link de compartilhamento levou a um endereço fora de $nome ou inseguro.")
        val caminho = destino.path.orEmpty().trim('/').substringBefore('/')
        if (caminho in setOf("login", "login.php", "checkpoint") || destino.path.orEmpty().startsWith("/accounts/login")) throw ErroMidia(login)
        atual = runCatching { identificarOrigem(destino.toString(), origem) }.getOrNull()
            ?: throw ErroMidia(mensagem)
    }
    if (atual.idExterno != null) return atual
    throw ErroMidia(mensagem)
}
