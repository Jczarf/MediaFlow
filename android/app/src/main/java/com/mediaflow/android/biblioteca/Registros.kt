package com.mediaflow.android.biblioteca

import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.IdentityHashMap
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import com.mediaflow.android.armazenamento.PastaDoProjeto
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.transferencias.Trecho

/**
 * Registros da fila e da biblioteca em `registros.json`.
 *
 * O arquivo é substituído por inteiro a cada gravação: o conteúdo novo vai
 * para um arquivo temporário sincronizado com o disco e só então ocupa o
 * lugar do anterior. Um encerramento no meio da gravação deixa a versão
 * anterior intacta.
 *
 * Registros que não puderem ser interpretados são devolvidos como estavam em
 * `preservados` e regravados sem alteração, para que uma leitura parcial não
 * apague informação.
 */
internal class Registros(private val arquivo: File, private val sincronizar: (File) -> Unit = ::sincronizarDiretorio) {

    private val codificador = CodificadorRegistros()

    sealed interface Leitura {
        data class Lida(val midias: List<Midia>, val preservados: List<String>, val organizacao: OrganizacaoBiblioteca = OrganizacaoBiblioteca()) : Leitura
        data object Ausente : Leitura
        /** O arquivo existe, mas não pôde ser lido ou interpretado. */
        data class Ilegivel(val causa: String) : Leitura
    }

    fun ler(): Leitura {
        val texto = try {
            arquivo.readText()
        } catch (_: FileNotFoundException) {
            return if (arquivo.exists()) Leitura.Ilegivel("sem permissão de leitura") else Leitura.Ausente
        } catch (erro: IOException) {
            return Leitura.Ilegivel(erro.javaClass.simpleName)
        }
        return decodificarRegistros(texto)
    }

    fun gravar(midias: List<Midia>, preservados: List<String>, organizacao: OrganizacaoBiblioteca = OrganizacaoBiblioteca()) {
        gravarAtomicamente(arquivo, codificador.codificar(midias, preservados, organizacao).toByteArray(), sincronizar)
    }

    /** Move o arquivo ilegível para o lado, sem apagá-lo. Devolve o novo nome ou `null`. */
    fun isolar(sufixo: String): File? {
        val destino = File(arquivo.parentFile, "${arquivo.name}.ilegivel-$sufixo")
        return destino.takeIf { arquivo.renameTo(it) }
    }
}

internal const val VersaoRegistros = 2

/** Midia é imutável. Uma cópia com o mesmo id exige nova codificação. */
internal class CodificadorRegistros {
    private var anteriores = IdentityHashMap<Midia, String>()

    fun codificar(midias: List<Midia>, preservados: List<String>, organizacao: OrganizacaoBiblioteca): String {
        val atuais = IdentityHashMap<Midia, String>()
        var caracteresLivres = 1_000_000
        val texto = montarRegistros(midias, preservados, organizacao) { midia ->
            val json = anteriores[midia] ?: codificarMidia(midia).toString()
            if (json.length <= caracteresLivres) {
                atuais[midia] = json
                caracteresLivres -= json.length
            }
            json
        }
        anteriores = atuais
        return texto
    }
}

internal fun codificarRegistros(midias: List<Midia>, preservados: List<String> = emptyList(), organizacao: OrganizacaoBiblioteca = OrganizacaoBiblioteca()): String =
    montarRegistros(midias, preservados, organizacao) { codificarMidia(it).toString() }

private fun montarRegistros(
    midias: List<Midia>,
    preservados: List<String>,
    organizacao: OrganizacaoBiblioteca,
    codificar: (Midia) -> String,
): String = buildString {
    append("""{"versao":$VersaoRegistros,"midias":[""")
    midias.joinTo(this, separator = ",", transform = codificar)
    val antigos = JSONArray()
    preservados.forEach { bruto ->
        antigos.put(runCatching<Any> { JSONObject(bruto) }.getOrElse { bruto })
    }
    append("""],"preservados":""").append(antigos)
    append(""","organizacao":""").append(organizacao.codificar()).append('}')
}

internal fun decodificarRegistros(texto: String): Registros.Leitura {
    val raiz = try {
        JSONObject(texto)
    } catch (erro: JSONException) {
        return Registros.Leitura.Ilegivel("JSON inválido")
    }
    val versao = raiz.optInt("versao", 0)
    if (versao > VersaoRegistros) {
        // Uma versão mais nova do app gravou o arquivo. Não reinterprete nem regrave.
        return Registros.Leitura.Ilegivel("versão $versao dos registros")
    }
    val lista = raiz.optJSONArray("midias") ?: return Registros.Leitura.Ilegivel("lista de mídias ausente")
    val (midias, invalidos) = decodificarLista(lista)
    val preservados = raiz.optJSONArray("preservados")?.let { antigos ->
        (0 until antigos.length()).map { antigos.get(it).toString() }
    }.orEmpty()
    val organizacao = try {
        if (versao >= 2) decodificarOrganizacao(raiz.getJSONObject("organizacao")) else OrganizacaoBiblioteca()
    } catch (_: Exception) {
        return Registros.Leitura.Ilegivel("organização da biblioteca inválida")
    }
    return Registros.Leitura.Lida(midias, preservados + invalidos, organizacao)
}

/** Formato da versão 0.3.0, gravado em SharedPreferences como uma lista JSON. */
internal fun decodificarListaLegada(texto: String): Registros.Leitura {
    val lista = try {
        JSONArray(texto)
    } catch (_: JSONException) {
        return Registros.Leitura.Ilegivel("JSON inválido nas preferências")
    }
    val (midias, invalidos) = decodificarLista(lista)
    return Registros.Leitura.Lida(midias, invalidos)
}

private fun decodificarLista(lista: JSONArray): Pair<List<Midia>, List<String>> {
    val midias = mutableListOf<Midia>()
    val invalidos = mutableListOf<String>()
    val vistos = mutableSetOf<String>()
    for (i in 0 until lista.length()) {
        val bruto = lista.opt(i)
        val midia = (bruto as? JSONObject)?.let(::decodificarMidia)
        if (midia == null || !vistos.add(midia.id)) invalidos += bruto.toString() else midias += midia
    }
    return midias to invalidos
}

private fun codificarMidia(it: Midia): JSONObject = JSONObject()
    .put("id", it.id).put("titulo", it.titulo).put("origem", it.origem)
    .put("estado", it.estado.name).put("arquivo", it.arquivo).put("formato", it.formato)
    .put("tamanho", it.tamanho).put("erro", it.erro).put("opcao", it.opcao)
    .put("qualidade", it.qualidade).put("audio", it.audio).put("miniatura", it.miniatura)
    .put("duracao", it.duracao).put("concluido", it.concluido)
    .put("plataforma", it.plataforma).put("grupo", it.grupo).put("grupo_titulo", it.grupoTitulo)
    .put("posicao", it.posicao).put("opcao_efetiva", it.opcaoEfetiva).put("sem_audio", it.semAudio)
    .put("documento", it.documento).put("sha256", it.sha256).put("pendente", it.pendente)
    .put("trecho_inicio", it.trechoInicio).put("trecho_fim", it.trechoFim).put("fonte", it.fonte)
    .put("origem_resolvida", it.origemResolvida).put("vinculo_recuperado", it.vinculoRecuperado)
    .put("autor", it.autor)

/**
 * Só o identificador é obrigatório. Os demais campos têm valores padrão, e um
 * estado desconhecido vira [Estado.Interrompido]; a reconciliação com os
 * arquivos decide depois se a mídia está disponível.
 */
private fun decodificarMidia(item: JSONObject): Midia? {
    val id = runCatching { UUID.fromString(item.getString("id")).toString() }.getOrNull() ?: return null
    val formato = item.optString("formato").lowercase()
    val estado = when (val antigo = item.optString("estado")) {
        "Salvando" -> Estado.Interrompido
        else -> Estado.entries.firstOrNull { it.name == antigo } ?: Estado.Interrompido
    }
    return Midia(
        id = id,
        titulo = item.optString("titulo").trim().ifBlank { "Mídia" },
        origem = item.optString("origem"),
        estado = estado,
        arquivo = item.optString("arquivo").takeIf(::nomeSimples).orEmpty(),
        formato = formato,
        tamanho = item.optLong("tamanho").coerceAtLeast(0),
        erro = item.optString("erro"),
        opcao = item.optString("opcao"),
        qualidade = item.optString("qualidade"),
        audio = item.optBoolean("audio", audio(null, formato)),
        miniatura = item.optString("miniatura"),
        duracao = item.optLong("duracao").coerceAtLeast(0),
        concluido = item.optLong("concluido").coerceAtLeast(0),
        // Registros anteriores à 0.4.0 não têm a origem; ela é a do próprio endereço gravado.
        plataforma = item.optString("plataforma").takeIf { Origem.porId(it) != null }
            ?: origemDoEndereco(item.optString("origem")),
        grupo = item.optString("grupo").takeIf { runCatching { UUID.fromString(it) }.isSuccess }.orEmpty(),
        grupoTitulo = item.optString("grupo_titulo").take(240),
        posicao = item.optInt("posicao").coerceAtLeast(0),
        opcaoEfetiva = item.optString("opcao_efetiva"),
        semAudio = item.optBoolean("sem_audio"),
        // Campos da 0.5.0; registros anteriores ficam com os valores padrão.
        // content:// (pasta escolhida ou MediaStore) ou, no Android 8 e 9, arquivo da pasta do MediaFlow.
        documento = item.optString("documento").takeIf { documentoValido(it) }.orEmpty(),
        sha256 = item.optString("sha256").takeIf { Regex("[0-9a-f]{64}").matches(it) }.orEmpty(),
        pendente = item.optString("pendente").takeIf(::nomeSimples).orEmpty(),
        // 0.5.6: trecho (incoerente vira mídia inteira) e o download inteiro guardado para o recorte.
        trechoInicio = trechoLido(item)?.inicio ?: -1,
        trechoFim = trechoLido(item)?.fim ?: -1,
        fonte = item.optString("fonte").takeIf(::nomeSimples).orEmpty(),
        vinculoRecuperado = item.optBoolean("vinculo_recuperado", false),
        autor = item.optString("autor").take(120),
        origemResolvida = resolverOrigemCurta(item.optString("origem"),
            item.optString("plataforma").ifBlank { origemDoEndereco(item.optString("origem")) }, item.optString("origem_resolvida")),
    )
}

private fun trechoLido(item: JSONObject): Trecho? = Trecho.deRegistro(item.optLong("trecho_inicio", -1), item.optLong("trecho_fim", -1))

private fun origemDoEndereco(endereco: String): String =
    runCatching { java.net.URI(endereco).host?.lowercase() }.getOrNull()?.let { Origem.doHost(it)?.id }.orEmpty()

internal fun nomeSimples(nome: String) =
    nome.isNotBlank() && nome != "." && nome != ".." && '/' !in nome && '\\' !in nome && '\u0000' !in nome

/** Grava em `<nome>.tmp`, sincroniza com o disco e renomeia sobre o destino. */
internal fun gravarAtomicamente(destino: File, conteudo: ByteArray, sincronizar: (File) -> Unit = ::sincronizarDiretorio) {
    val temporario = File(destino.parentFile, "${destino.name}.tmp")
    try {
        FileOutputStream(temporario).use { saida ->
            saida.write(conteudo)
            saida.flush()
            saida.fd.sync()
        }
        if (!temporario.renameTo(destino)) throw IOException("Não foi possível substituir ${destino.name}")
        sincronizar(destino.parentFile ?: throw IOException("Diretório de registros ausente"))
    } catch (erro: IOException) {
        temporario.delete()
        throw erro
    }
}

/** A renomeação só é durável quando a entrada do diretório também é sincronizada. */
internal fun sincronizarDiretorio(pasta: File) {
    java.nio.channels.FileChannel.open(pasta.toPath(), java.nio.file.StandardOpenOption.READ).use { it.force(true) }
}

/**
 * Endereço de arquivo aceito num registro: `content://`, ou (Android 8 e 9)
 * `file://` de um arquivo direto dentro de Download/MediaFlow, sem `..`.
 */
internal fun documentoValido(documento: String): Boolean {
    if (documento.startsWith("content://")) return true
    if (!documento.startsWith("file:///")) return false
    val partes = documento.removePrefix("file://").split('/')
    return partes.none { it == ".." || it == "." } && partes.size >= 3 &&
        partes[partes.size - 3] == "Download" && partes[partes.size - 2] == PastaDoProjeto && partes.last().isNotBlank()
}
