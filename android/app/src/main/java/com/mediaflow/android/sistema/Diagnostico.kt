package com.mediaflow.android.sistema

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro local de falhas e desempenho para investigação, em `diagnostico/registro.log`.
 *
 * Fica na área privada do app e só sai do aparelho quando o usuário escolhe
 * compartilhá-lo. Dos endereços, só o host é mantido: caminhos e query strings
 * de URLs assinadas carregam tokens temporários e identificam o que foi baixado.
 */
internal class Diagnostico(pasta: File) {
    val arquivo = File(pasta, "registro.log")
    private val anterior = File(pasta, "registro.log.1")
    private val pasta = pasta

    @Synchronized
    fun registrar(origem: String, mensagem: String) {
        runCatching {
            pasta.mkdirs()
            if (arquivo.length() > LimiteBytes) {
                anterior.delete()
                arquivo.renameTo(anterior)
            }
            val instante = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            arquivo.appendText("$instante [$origem] ${sanitizar(mensagem).take(4_000)}\n")
        }
    }

    fun registrar(origem: String, erro: Throwable) =
        registrar(origem, "${erro.javaClass.simpleName}: ${erro.message.orEmpty()}")

    /** Junta as duas partes do registro para compartilhamento, a mais antiga primeiro. */
    @Synchronized
    fun exportar(destino: File): File? = runCatching {
        val partes = listOf(anterior, arquivo).filter { it.isFile }
        if (partes.isEmpty()) return null
        destino.parentFile?.mkdirs()
        destino.writeText(partes.joinToString("") { it.readText() })
        destino
    }.getOrNull()

    private companion object {
        const val LimiteBytes = 256 * 1024L
    }
}

private val UrlCompleta = Regex("""(https?://)(?:[^/\s?#@"'<>]*@)?([^/\s?#"'<>]+)[^\s"'<>]*""", RegexOption.IGNORE_CASE)
private val Cabecalho = Regex(
    """\b(authorization|proxy-authorization|cookie|set-cookie|x-[\w-]*(?:token|key|auth)[\w-]*)\s*[:=]\s*[^\n|]+""",
    RegexOption.IGNORE_CASE,
)
private val Portador = Regex("""\bbearer\s+[\w.~+/-]+=*""", RegexOption.IGNORE_CASE)
private val Segredo = Regex(
    """\b(access_token|token|api_key|key|sig|signature|password|passwd|senha|secret|sessionid|session|csrftoken)=[^&\s"'|]+""",
    RegexOption.IGNORE_CASE,
)

/**
 * Prepara um texto para o registro: cada URL fica só com esquema e host (sem
 * usuário, senha, caminho ou query), e cabeçalhos de autenticação, tokens
 * Bearer e pares `chave=valor` com nomes de segredo têm o valor omitido.
 */
internal fun sanitizar(texto: String): String = texto
    .replace(UrlCompleta) {
        val base = it.groupValues[1] + it.groupValues[2]
        if (it.value.length > base.length) "$base/…" else base
    }
    .replace(Cabecalho) { "${it.groupValues[1]}: [omitido]" }
    .replace(Portador, "Bearer [omitido]")
    .replace(Segredo) { "${it.groupValues[1]}=[omitido]" }
