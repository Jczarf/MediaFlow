package com.mediaflow.android.biblioteca

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import com.mediaflow.android.transferencias.Esperas
import com.mediaflow.android.transferencias.avisoDeEspera
import com.mediaflow.android.transferencias.cabeMaisUma
import com.mediaflow.android.transferencias.cabeORestante
import com.mediaflow.android.transferencias.motivoTemporario
import com.mediaflow.android.transferencias.origemNaFila
import com.mediaflow.android.transferencias.reservaDe
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.mediaflow.android.ServicoFila
import com.mediaflow.android.armazenamento.Acesso
import com.mediaflow.android.armazenamento.Armazem
import com.mediaflow.android.armazenamento.ArmazemInterno
import com.mediaflow.android.armazenamento.ArmazemPasta
import com.mediaflow.android.armazenamento.ArmazemProjeto
import com.mediaflow.android.armazenamento.ArmazenamentoRecuperacao
import com.mediaflow.android.armazenamento.Bloqueio
import com.mediaflow.android.armazenamento.Destino
import com.mediaflow.android.armazenamento.DiarioMigracao
import com.mediaflow.android.armazenamento.DownloadBloqueado
import com.mediaflow.android.armazenamento.EstadoPasta
import com.mediaflow.android.armazenamento.ItemMigracao
import com.mediaflow.android.armazenamento.Local
import com.mediaflow.android.armazenamento.PastaInacessivel
import com.mediaflow.android.armazenamento.PlanoMigracao
import com.mediaflow.android.armazenamento.ProgressoMigracao
import com.mediaflow.android.armazenamento.ResultadoMigracao
import com.mediaflow.android.armazenamento.acessoDaArvore
import com.mediaflow.android.armazenamento.acessoDoProjeto
import com.mediaflow.android.armazenamento.arvoreDoDocumento
import com.mediaflow.android.armazenamento.bloqueioDe
import com.mediaflow.android.armazenamento.chaveDoDestino
import com.mediaflow.android.armazenamento.descreverArvore
import com.mediaflow.android.armazenamento.descreverProjeto
import com.mediaflow.android.armazenamento.destinoDaChave
import com.mediaflow.android.armazenamento.documentoDaPastaDoProjeto
import com.mediaflow.android.armazenamento.espacoDaArvore
import com.mediaflow.android.armazenamento.espacoDoProjeto
import com.mediaflow.android.armazenamento.hashDe
import com.mediaflow.android.armazenamento.liberarArvore
import com.mediaflow.android.armazenamento.localDoProjeto
import com.mediaflow.android.armazenamento.migrar
import com.mediaflow.android.armazenamento.recuperarMigracao
import com.mediaflow.android.armazenamento.transferirVerificando
import com.mediaflow.android.motor.Consulta
import com.mediaflow.android.motor.ConsultaPlaylist
import com.mediaflow.android.motor.ErroMidia
import com.mediaflow.android.motor.Esperado
import com.mediaflow.android.motor.ItemPlaylist
import com.mediaflow.android.motor.Motor
import com.mediaflow.android.motor.ObservadorTransferencia
import com.mediaflow.android.motor.Opcao
import com.mediaflow.android.motor.Origem
import com.mediaflow.android.motor.PreferenciaVideo
import com.mediaflow.android.motor.Produzido
import com.mediaflow.android.motor.Resultado
import com.mediaflow.android.motor.SemEspacoLocal
import com.mediaflow.android.motor.clienteHttp
import com.mediaflow.android.motor.duracaoMs
import com.mediaflow.android.motor.enderecoHttps
import com.mediaflow.android.motor.extensao
import com.mediaflow.android.motor.falhaDeRede
import com.mediaflow.android.motor.Etiquetas
import com.mediaflow.android.motor.etiquetarMp3
import com.mediaflow.android.motor.lerDuracao
import com.mediaflow.android.motor.lerTrilhas
import com.mediaflow.android.motor.pedidoHttps
import com.mediaflow.android.motor.planoVp9
import com.mediaflow.android.motor.validarMidia
import com.mediaflow.android.sistema.ApresentacaoLocal
import com.mediaflow.android.sistema.Atualizador
import com.mediaflow.android.sistema.Diagnostico
import com.mediaflow.android.sistema.EtapaMedida
import com.mediaflow.android.sistema.MedicaoDesempenho
import com.mediaflow.android.sistema.MensagemTermos
import com.mediaflow.android.sistema.OperacaoMedida
import com.mediaflow.android.sistema.medirOperacao
import com.mediaflow.android.reproducao.Legendas
import com.mediaflow.android.reproducao.Letra
import com.mediaflow.android.reproducao.Letras
import com.mediaflow.android.reproducao.lerLetra
import com.mediaflow.android.reproducao.letraDoId3
import com.mediaflow.android.reproducao.Posicoes
import com.mediaflow.android.transferencias.ArquivoNaoConfirmado
import com.mediaflow.android.transferencias.ExportacaoIncompleta
import com.mediaflow.android.transferencias.FalhaAoGravarAutorizacao
import com.mediaflow.android.transferencias.PublicacaoAdiada
import com.mediaflow.android.transferencias.SemEspaco
import com.mediaflow.android.transferencias.SufixoInteiro
import com.mediaflow.android.transferencias.Trecho
import com.mediaflow.android.transferencias.atendePolitica
import com.mediaflow.android.transferencias.cobreTudo
import com.mediaflow.android.transferencias.espacoParaRecorte
import com.mediaflow.android.transferencias.mensagemDeFalha
import com.mediaflow.android.transferencias.mimeDe
import com.mediaflow.android.transferencias.planejarRecorte
import com.mediaflow.android.transferencias.podeExportarPara
import com.mediaflow.android.transferencias.podeRecortar
import com.mediaflow.android.transferencias.recorteConfere
import com.mediaflow.android.transferencias.relogio

/**
 * Estado da fila e da biblioteca, com a execução sequencial das transferências.
 *
 * As mídias concluídas ficam na pasta padrão do app (`midia/`) ou numa pasta
 * escolhida pelo usuário pelo seletor do Android; cada registro diz onde está
 * o seu arquivo ([Midia.local]). Arquivos de mídia são removidos só por
 * [remover], a pedido do usuário, ou depois de uma transferência conferida,
 * quando a remoção dos originais foi autorizada. `trabalhos/` guarda os
 * intermediários de uma tarefa ainda não concluída e é a única pasta limpa
 * automaticamente; `pendentes/` guarda saídas já validadas que esperam a pasta
 * de downloads voltar a ficar acessível.
 */
internal class Biblioteca(
    private val app: Application,
    raiz: File = app.filesDir,
    val motor: Motor = Motor(app),
    private val preferencias: SharedPreferences = app.getSharedPreferences("mediaflow", Context.MODE_PRIVATE),
    /** Acesso real do Android a uma pasta escolhida; substituível só nos testes. */
    private val acessoDaPasta: (Uri) -> Acesso = { acessoDaArvore(app, it) },
    /** Acesso real à pasta do MediaFlow (Download/MediaFlow); substituível só nos testes. */
    private val acessoAoProjeto: () -> Acesso = { acessoDoProjeto(app) },
    val apresentacao: ApresentacaoLocal = ApresentacaoLocal(app.assets, raiz),
    val atualizador: Atualizador = Atualizador(raiz, apresentacao.repositorio),
    private val sincronizarRegistros: (File) -> Unit = ::sincronizarDiretorio,
    private val clienteTransferencia: okhttp3.Call.Factory = clienteHttp,
) {
    private val pastaInterna = File(raiz, "midia").apply { mkdirs() }
    private val miniaturas = File(raiz, "miniaturas").apply { mkdirs() }
    private val capas = Capas(app, miniaturas) { uriReproducao(it) }
    /** Onde cada vídeo ou música longa parou. */
    val posicoes = Posicoes(File(raiz, "posicoes.json"))
    val legendas = Legendas(File(raiz, "legendas"))
    val letras = Letras(File(raiz, "letras"))
    val novidades = com.mediaflow.android.sistema.Novidades(app, preferencias)
    /** Favoritas e quantas vezes cada mídia tocou. */
    val gostos = Gostos(File(raiz, "gostos.json"))
    private val trabalhos = File(raiz, "trabalhos").apply { mkdirs() }
    private val pendentes = File(raiz, "pendentes").apply { mkdirs() }
    private val diarioMigracao = DiarioMigracao(File(raiz, "migracao.json"))
    private val armazemInterno = ArmazemInterno(pastaInterna)
    private val registros = Registros(File(raiz, "registros.json"), sincronizarRegistros)
    private val legadoIlegivel = File(raiz, "registros-0.3.ilegivel.json")
    val diagnostico = Diagnostico(File(raiz, "diagnostico"))
    private val resolver = app.contentResolver
    private val pastasBusca = mutableMapOf<String, MutableSet<Uri>>()
    private val armazemProjeto by lazy { ArmazemProjeto(resolver) }

    private var preservados = emptyList<String>()
    private var migrarPreferencias = false
    /** A cópia do texto legado ilegível foi gravada e conferida; só então a chave antiga pode sair. */
    private var legadoPreservado = true
    private var gravacaoBloqueada = false
    private var gravarAoAbrir = false
    private val falha = MutableStateFlow<String?>(null)
    /** Motivo da última gravação que falhou, ou `null` quando tudo está gravado. */
    val falhaGravacao = falha.asStateFlow()
    private val organizacaoInterna = MutableStateFlow(OrganizacaoBiblioteca())
    val organizacao = organizacaoInterna.asStateFlow()
    private val dados = MutableStateFlow(carregar())
    val midias = dados.asStateFlow()
    private val tema = MutableStateFlow(
        Aparencia.entries.firstOrNull { it.name == preferencias.getString("tema", null) } ?: Aparencia.Sistema
    )
    val aparencia = tema.asStateFlow()
    private val video = MutableStateFlow(PreferenciaVideo.de(preferencias.getString("qualidade_video", null)))
    /** Vale para as próximas consultas; não altera a fila nem as mídias salvas. */
    val preferenciaVideo = video.asStateFlow()
    private val sessao = Mutex()
    private val emCurso = linkedMapOf<String, Execucao>()
    /** Conversão, recorte e publicação: uma por vez, na ordem em que as transferências terminam. */
    private val processamento = Mutex()
    /** Acorda a fila que espera: chegou tarefa, a pessoa voltou ao app ou a fila vai pausar. */
    private val sinal = Channel<Unit>(Channel.CONFLATED)
    private val esperas = Esperas(SystemClock::elapsedRealtime)
    /** Uma transferência voltou à fila por falta de espaço: até outra terminar, nada mais começa ao lado. */
    @Volatile private var semFolga = false
    private val entradaNaFila = dados.value.filter { it.estado == Estado.Pendente }
        .associateTo(mutableMapOf()) { it.id to SystemClock.elapsedRealtime() }
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Conferências da abertura (publicações e migração interrompidas) concluídas. */
    private val pronta = CompletableDeferred<Unit>()
    @Volatile private var pausarFila = false

    init {
        migrarPoliticaDeDestino()
    }

    // Antes da primeira conferência, o estado já traz a decisão gravada; o acesso real vem em revalidar().
    private val estadoPasta = MutableStateFlow(
        EstadoPasta(destinoConfigurado(), "Pasta de downloads", "", Acesso.AguardandoAutorizacao, null),
    )
    /** Pasta de downloads configurada, com o acesso real conferido em [revalidarAcessos]. */
    val pasta = estadoPasta.asStateFlow()
    private val conferida = MutableStateFlow(false)
    /** A primeira conferência de acesso terminou: o estado de [pasta] é o real. */
    val inicializada = conferida.asStateFlow()
    private val indisponiveis = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Mídias concluídas cujo arquivo não pode ser aberto agora, com o motivo. */
    val indisponibilidade = indisponiveis.asStateFlow()
    private val progressoMigracao = MutableStateFlow<ProgressoMigracao?>(null)
    val migracao = progressoMigracao.asStateFlow()
    private val migracaoAnterior = MutableStateFlow<DiarioMigracao.Estado?>(null)
    /** Transferência de pasta que foi interrompida (app encerrado, falha): a interface oferece retomar. */
    val migracaoInterrompida = migracaoAnterior.asStateFlow()

    init {
        if (gravacaoBloqueada) {
            falha.value = "O arquivo de registros não pôde ser lido nem preservado. Alterações não serão gravadas até o app ser aberto de novo."
        } else if (gravarAoAbrir) {
            gravar(dados.value)
        }
        escopo.launch {
            if (!apresentacao.aceito.value) {
                try { revalidar() } finally { conferida.value = true }
                apresentacao.aceito.first { it }
            }
            try {
                recuperarPendencias()
                recuperarRecortes()
                revalidar()
                liberarArvoresSemUso(somenteLeitura = true)
            } finally {
                conferida.value = true
                pronta.complete(Unit)
            }
        }
    }

    private fun exigirSemMigracao() {
        if (progressoMigracao.value != null) throw ErroMidia("Aguarde a transferência da biblioteca para a nova pasta terminar.")
    }

    /** Reautorizar a pasta atual restabelece o acesso sem exigir migração. */
    suspend fun aplicarPastaSelecionada(novo: Destino): PlanoMigracao? {
        if (novo != destinoConfigurado()) {
            val plano = planejarMudanca(novo)
            if (plano.arquivos > 0) return plano
        }
        mudarPasta(novo, transferir = false, removerOriginais = false)
        return null
    }

    /** O que mudar para [novo] implica: arquivos a transferir e o tamanho conhecido. */
    suspend fun planejarMudanca(novo: Destino): PlanoMigracao = withContext(Dispatchers.IO) {
        val destino = armazemDe(novo)
        val itens = dados.value.filter { it.estado == Estado.Disponivel && !it.vinculoRecuperado && !destino.contem(it.local) }
        val indisponiveisAgora = itens.count { !acessivel(it) }
        PlanoMigracao(
            novo, descrever(destinoConfigurado()), descrever(novo), itens.size - indisponiveisAgora,
            itens.filter(::acessivel).sumOf { it.tamanho }, indisponiveisAgora,
        )
    }

    /**
     * Passa a gravar os próximos downloads em [novo]. Com [transferir], os
     * arquivos existentes são copiados e conferidos um a um (ver [migrar]) e a
     * pasta configurada só muda se todos chegarem; numa falha, a configuração
     * anterior continua e o que já foi transferido vale no destino. A fila para
     * entre duas tarefas durante a transferência e volta em seguida.
     */
    suspend fun mudarPasta(novo: Destino, transferir: Boolean, removerOriginais: Boolean): ResultadoMigracao? {
        if (novo is Destino.Pasta && acessoDaPasta(novo.arvore) != Acesso.Autorizado) throw ErroMidia(PastaInacessivel)
        if (novo == Destino.Padrao) throw ErroMidia("A área interna do app não recebe downloads.")
        if (novo == Destino.Projeto) bloqueioDe(novo, acessoAoProjeto(), true)?.let { throw DownloadBloqueado(it) }
        if (!transferir) {
            withContext(Dispatchers.IO) { configurar(novo) }
            despertarFila()
            return null
        }
        pausarFila = true
        sinal.trySend(Unit)
        try {
            return sessao.withLock {
                withContext(Dispatchers.IO) {
                    val destino = armazemDe(novo)
                    val itens = dados.value.filter { it.estado == Estado.Disponivel && !it.vinculoRecuperado && acessivel(it) && !destino.contem(it.local) }
                        .map { midia ->
                            val nome = if (novo == Destino.Padrao) "${midia.id}.${midia.formato}" else midia.nomeArquivo
                            ItemMigracao(midia.id, nome, mimeDe(midia.formato, midia.audio), midia.local, midia.sha256)
                        }
                    progressoMigracao.value = ProgressoMigracao(0, itens.size)
                    val resultado = migrar(
                        itens, { local -> armazemDe(local) ?: throw IOException("Pasta de origem inacessível") }, destino,
                        diarioMigracao, chaveDoDestino(novo), removerOriginais,
                        aoMover = { item, local, copia ->
                            confirmar { lista ->
                                lista.map {
                                    if (it.id == item.id) it.copy(arquivo = local.nome, documento = local.documento, sha256 = copia.sha256, tamanho = copia.bytes)
                                    else it
                                }
                            }
                        },
                        aoProgresso = { feitos, total -> progressoMigracao.value = ProgressoMigracao(feitos, total) },
                    )
                    diagnostico.registrar("migração", "${resultado.transferidos} de ${resultado.total} transferidos" + (resultado.falha?.let { "; falha: $it" } ?: ""))
                    if (resultado.completa) {
                        configurar(novo)
                        migracaoAnterior.value = null
                    } else {
                        migracaoAnterior.value = diarioMigracao.ler()
                        revalidar()
                    }
                    resultado
                }
            }
        } finally {
            progressoMigracao.value = null
            pausarFila = false
            despertarFila()
        }
    }

    /** Retoma a transferência interrompida para a mesma pasta e com a mesma escolha sobre os originais. */
    suspend fun retomarMigracao(): ResultadoMigracao? {
        val anterior = migracaoAnterior.value ?: return null
        val destino = destinoDaChave(anterior.destino)
        return mudarPasta(destino, transferir = true, removerOriginais = anterior.removerOriginais)
    }

    fun descartarMigracaoInterrompida() {
        diarioMigracao.encerrar()
        migracaoAnterior.value = null
    }

    /**
     * Grava a pasta escolhida pelo usuário no seletor do Android. A permissão
     * persistida da pasta é a autorização; a preferência só lembra qual é.
     * commit(): a pasta precisa estar gravada antes de a fila voltar a publicar.
     */
    @SuppressLint("ApplySharedPref")
    private fun configurar(novo: Destino) {
        val gravado = preferencias.edit().apply {
            if (novo is Destino.Pasta) putString("pasta_downloads", novo.arvore.toString()) else remove("pasta_downloads")
        }.commit()
        revalidar()
        liberarArvoresSemUso()
        if (!gravado) throw ErroMidia(FalhaAoGravarAutorizacao)
    }

    /**
     * Ajustes de preferências entre versões, uma vez cada:
     * 1 (0.5.1): a marca da 0.5.0 que impedia novos pedidos de notificação
     *   passa a contar como um pedido já feito;
     * 2 (0.5.3): a confirmação interna da pasta padrão deixa de existir. Desde
     *   a 0.5.4, quem não escolheu pasta pelo seletor baixa na pasta do MediaFlow
     *   (Download/MediaFlow); uma pasta já escolhida continua valendo enquanto a
     *   permissão persistida e a pasta existirem.
     */
    @SuppressLint("ApplySharedPref")
    private fun migrarPoliticaDeDestino() {
        val versao = preferencias.getInt("politica_destino", 0)
        if (versao >= 2) return
        preferencias.edit().apply {
            if (versao < 1) {
                if (preferencias.getBoolean("notificacoes_solicitadas", false)) putInt("notificacoes_pedidos", 1)
                remove("notificacoes_solicitadas")
            }
            remove("destino_confirmado")
            remove("destino_decisao")
            putInt("politica_destino", 2)
        }.commit()
    }

    /**
     * Retira a autorização real: devolve ao Android a permissão persistida da
     * pasta. Novos downloads ficam bloqueados até o usuário escolher uma pasta
     * ou voltar para a pasta do MediaFlow (nunca sozinho); os arquivos daquela pasta ficam inacessíveis ao app (não são
     * apagados), e registros e fila são mantidos.
     */
    fun retirarAutorizacao() {
        val destino = destinoConfigurado() as? Destino.Pasta ?: return
        liberarArvore(app, destino.arvore)
        revalidar()
    }

    /**
     * Ponto único da política de downloads: devolve por que um download não
     * pode começar agora, conferindo de novo o acesso real do Android à pasta
     * escolhida (permissão persistida, provedor e criação de documentos).
     */
    fun bloqueioAtual(): Bloqueio? {
        val destino = destinoConfigurado()
        val acesso = acessoDe(destino)
        val bloqueio = bloqueioDe(destino, acesso, true)
        val visto = estadoPasta.value
        if (visto.destino != destino || visto.acesso != acesso) {
            estadoPasta.value = visto.copy(destino = destino, acesso = acesso)
            revalidarAcessos()
        }
        return bloqueio
    }

    /** Recusa a operação antes de criar qualquer tarefa. */
    private fun exigirTermos() {
        if (!apresentacao.aceito.value) throw ErroMidia(MensagemTermos)
    }

    private fun exigirLiberacao() {
        exigirTermos()
        bloqueioAtual()?.let { throw DownloadBloqueado(it) }
    }



    /** Escolha de pasta cancelada: a permissão recém-concedida sai se não for usada. */
    fun esquecerPastasSemUso() {
        escopo.launch { liberarArvoresSemUso() }
    }

    /** Onde o arquivo de uma mídia está, para mostrar ao usuário. */
    fun descreverLocal(midia: Midia): String = when {
        midia.externa && localDoProjeto(midia.documento) -> descreverProjeto(app).second
        midia.externa -> arvoreDoDocumento(Uri.parse(midia.documento))?.let { descreverArvore(app, it).second } ?: "Pasta escolhida"
        midia.arquivo.isNotBlank() -> "Área interna do app (${arquivo(midia).path})"
        else -> ""
    }

    /**
     * Pasta para abrir no gerenciador de arquivos do aparelho: a do arquivo
     * (pasta do MediaFlow ou pasta escolhida) ou, sem [midia], a pasta de
     * downloads atual. `null` para a área interna do app, que nenhum
     * gerenciador de arquivos consegue abrir.
     */
    fun pastaParaGerenciador(midia: Midia? = null): Uri? {
        val documento = midia?.takeIf { it.externa }?.documento
        return when {
            midia != null && !midia.externa -> null
            documento != null && localDoProjeto(documento) -> documentoDaPastaDoProjeto()
            documento != null -> arvoreDoDocumento(Uri.parse(documento))?.let(::documentoRaiz)
            else -> when (val destino = destinoConfigurado()) {
                Destino.Projeto -> documentoDaPastaDoProjeto()
                is Destino.Pasta -> documentoRaiz(destino.arvore)
                Destino.Padrao -> null
            }
        }
    }

    private fun documentoRaiz(arvore: Uri): Uri? = runCatching {
        DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore))
    }.getOrNull()

    /** Permissões de pastas que não são mais a configurada nem guardam nenhum arquivo da biblioteca. */
    @Synchronized
    private fun liberarArvoresSemUso(somenteLeitura: Boolean = false) {
        val emUso = dados.value.filter { it.externa }.mapNotNullTo(mutableSetOf()) { arvoreDoDocumento(Uri.parse(it.documento)) }
        (destinoConfigurado() as? Destino.Pasta)?.let { emUso += it.arvore }
        migracaoAnterior.value?.destino?.takeIf { it.isNotBlank() }?.let { emUso += Uri.parse(it) }
        pastasBusca.values.forEach { emUso.addAll(it) }
        // Registros não interpretados podem ainda depender das concessões.
        if (gravacaoBloqueada || preservados.isNotEmpty()) return
        if (!somenteLeitura) resolver.persistedUriPermissions.filter { it.isWritePermission && DocumentsContract.isTreeUri(it.uri) && it.uri !in emUso }
            .forEach { liberarArvore(app, it.uri) }
        // Não liberar concessões de leitura de outros fluxos.
        val rastreadas = preferencias.getStringSet("pastas_leitura_recuperacao", emptySet()).orEmpty().toMutableSet()
        for (texto in rastreadas.toList()) {
            val uri = Uri.parse(texto)
            if (uri in emUso) continue
            val grant = resolver.persistedUriPermissions.firstOrNull { it.uri == uri }
            if (grant?.isReadPermission == true && !grant.isWritePermission) {
                if (runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isFailure) continue
            }
            rastreadas.remove(texto)
        }
        preferencias.edit().putStringSet("pastas_leitura_recuperacao", rastreadas).apply()
    }

    /** Pasta escolhida em Configurações, ou a pasta do MediaFlow (Download/MediaFlow), que é a padrão. */
    fun destinoConfigurado(): Destino =
        preferencias.getString("pasta_downloads", null)?.let { Destino.Pasta(Uri.parse(it)) } ?: Destino.Projeto

    private fun acessoDe(destino: Destino): Acesso = when (destino) {
        Destino.Projeto -> acessoAoProjeto()
        Destino.Padrao -> Acesso.AguardandoAutorizacao
        is Destino.Pasta -> acessoDaPasta(destino.arvore)
    }

    private fun armazemDe(local: Local): Armazem? = when {
        !local.externo -> armazemInterno
        localDoProjeto(local.documento) -> armazemProjeto
        else -> arvoreDoDocumento(Uri.parse(local.documento))?.let { ArmazemPasta(resolver, it) }
    }

    private fun armazemDe(destino: Destino): Armazem = when (destino) {
        Destino.Projeto -> armazemProjeto
        Destino.Padrao -> armazemInterno
        is Destino.Pasta -> ArmazemPasta(resolver, destino.arvore)
    }

    private fun descrever(destino: Destino): EstadoPasta = when (destino) {
        Destino.Projeto -> {
            val (nome, local) = descreverProjeto(app)
            EstadoPasta(destino, nome, local, acessoAoProjeto(), espacoDoProjeto())
        }
        Destino.Padrao -> EstadoPasta(destino, "Área interna do app", pastaInterna.path, Acesso.AguardandoAutorizacao, null)
        is Destino.Pasta -> {
            val (nome, local) = descreverArvore(app, destino.arvore)
            EstadoPasta(destino, nome, local, acessoDaPasta(destino.arvore), espacoDaArvore(app, destino.arvore))
        }
    }

    /** Quantas mídias acessíveis estão fora da pasta de downloads atual (área interna antiga, outra pasta). */
    suspend fun arquivosForaDaPasta(): Int = withContext(Dispatchers.IO) {
        val destino = armazemDe(destinoConfigurado())
        dados.value.count { it.estado == Estado.Disponivel && !it.vinculoRecuperado && acessivel(it) && !destino.contem(it.local) }
    }

    /** Confere de novo a pasta e os arquivos (ao voltar ao primeiro plano, por exemplo). */
    fun revalidarAcessos() {
        escopo.launch { revalidar() }
    }

    private fun revalidar() {
        estadoPasta.value = descrever(destinoConfigurado())
        val acessos = mutableMapOf<Uri, Acesso>()
        indisponiveis.value = dados.value.filter { it.estado == Estado.Disponivel }.mapNotNull { midia ->
            val motivo = if (midia.externa) {
                val acesso = if (localDoProjeto(midia.documento)) acessoAoProjeto().let { if (it == Acesso.NaoNecessario) Acesso.Autorizado else it }
                else arvoreDoDocumento(Uri.parse(midia.documento))?.let { arvore ->
                    if (midia.vinculoRecuperado) {
                        if (resolver.persistedUriPermissions.any { it.uri == arvore && it.isReadPermission }) Acesso.Autorizado else Acesso.NaoAutorizado
                    } else acessos.getOrPut(arvore) { acessoDaPasta(arvore) }
                } ?: Acesso.Indisponivel
                when {
                    acesso == Acesso.NaoAutorizado -> "O MediaFlow não tem mais acesso à pasta deste arquivo."
                    acesso != Acesso.Autorizado -> "A pasta deste arquivo não foi encontrada: pode ter sido renomeada, movida ou estar num cartão removido."
                    armazemDe(midia.local)?.existe(midia.local) != true -> "O arquivo foi removido ou renomeado fora do MediaFlow."
                    else -> null
                }
            } else if (!arquivo(midia).isFile) "O arquivo não foi encontrado na área interna do app." else null
            motivo?.let { midia.id to it }
        }.toMap()
    }

    /** O arquivo da mídia pode ser aberto, compartilhado ou exportado agora. */
    fun acessivel(midia: Midia) = midia.estado == Estado.Disponivel && midia.id !in indisponiveis.value

    /**
     * Conclui, ao abrir, o que um encerramento deixou pela metade:
     * - publicações numa pasta escolhida: o registro já apontava para o
     *   documento criado pelo MediaFlow; se ele confere com o SHA-256 gravado,
     *   a mídia está pronta; se não confere, a cópia incompleta (comprovadamente
     *   do MediaFlow) é apagada e a tarefa fica para nova tentativa; sem acesso
     *   à pasta, nada é apagado;
     * - migração de pasta: ver [recuperarMigracao].
     */
    private fun recuperarPendencias() {
        dados.value.filter { it.externa && !it.vinculoRecuperado && it.estado != Estado.Disponivel && it.sha256.isNotBlank() }.forEach { midia ->
            val resultado = conferirPublicacao(midia)
            diagnostico.registrar("recuperação", "${midia.id.take(8)}: publicação externa ${if (resultado.estado == Estado.Disponivel) "confirmada" else "não confirmada"}")
            val gravado = atualizar(midia.id) { resultado }
            if (gravado && resultado.estado == Estado.Disponivel && midia.pendente.isNotBlank()) {
                File(pendentes, midia.pendente).delete()
            }
        }
        migracaoAnterior.value = recuperarMigracao(diarioMigracao, { id -> dados.value.firstOrNull { it.id == id }?.local }, ::armazemDe)
            ?.also { diagnostico.registrar("migração", "transferência de pasta interrompida; ${it.itens.count { i -> i.passo != DiarioMigracao.Passo.Copiando }} de ${it.total} concluídos") }
    }

    /** Confere o documento já registrado antes de criar qualquer outra cópia. */
    private fun conferirPublicacao(midia: Midia): Midia {
        if (midia.sha256.isBlank()) return midia.copy(erro = "A publicação anterior não pôde ser confirmada.")
        val armazem = armazemDe(midia.local)
        val lida = runCatching { armazem?.ler(midia.local)?.use(::hashDe) }.getOrNull()
        if (lida != null && lida.sha256 == midia.sha256) {
            val local = runCatching {
                if (armazem is ArmazemProjeto) armazem.confirmarPublicacao(midia.local)
                requireNotNull(armazem).atualizado(midia.local)
            }.getOrNull()
            if (local != null) return midia.copy(
                estado = Estado.Disponivel, erro = "", arquivo = local.nome, tamanho = lida.bytes,
                concluido = midia.concluido.takeIf { it > 0 } ?: System.currentTimeMillis(), pendente = "",
            )
        } else if (lida != null && runCatching { armazem?.apagar(midia.local) == true }.getOrDefault(false)) {
            return midia.copy(documento = "", arquivo = "", sha256 = "",
                erro = "A cópia para a pasta de downloads foi interrompida. Tente novamente.")
        }
        return midia.copy(erro = "A publicação na pasta de downloads não pôde ser conferida porque a pasta está inacessível.")
    }

    /**
     * Downloads inteiros guardados para recorte, ao abrir o app:
     * - tarefa interrompida (app fechado ou aparelho desligado no recorte)
     *   volta para a fila e recorta sem baixar de novo;
     * - tarefa na fila ou que falhou por falta de espaço: o inteiro fica para a
     *   próxima tentativa;
     * - tarefa concluída ou cancelada: o inteiro é apagado;
     * - inteiro sem registro (desligou antes de gravar a referência): apagado.
     * Nada disso exige ação do usuário.
     */
    private fun recuperarRecortes() {
        val mantidos = mutableSetOf<String>()
        dados.value.filter { it.fonte.isNotBlank() }.forEach { midia ->
            when {
                !File(pendentes, midia.fonte).isFile -> atualizar(midia.id) { it.copy(fonte = "") }
                midia.estado == Estado.Interrompido -> {
                    mantidos += midia.fonte
                    atualizar(midia.id) { it.copy(estado = Estado.Pendente, erro = "", transferencia = Transferencia()) }
                    diagnostico.registrar("recuperação", "${midia.id.take(8)}: recorte retomado sem novo download")
                }
                midia.estado == Estado.Pendente || midia.estado == Estado.Falhou -> mantidos += midia.fonte
                else -> apagarInteiro(midia.id)
            }
        }
        pendentes.listFiles { arquivo -> SufixoInteiro in arquivo.name && arquivo.name !in mantidos }?.forEach {
            diagnostico.registrar("recuperação", "download inteiro sem tarefa apagado")
            it.delete()
        }
    }

    /** Última origem escolhida no seletor; YouTube na primeira vez. */
    fun origemPreferida(): Origem = Origem.porId(preferencias.getString("origem", null)) ?: Origem.YouTube

    /**
     * Quando a Biblioteca foi vista por último (ms). Na primeira leitura, vale
     * "agora": uma atualização não marca a biblioteca inteira como nova.
     */
    fun ultimaVisitaBiblioteca(): Long {
        val gravada = preferencias.getLong("biblioteca_vista", 0)
        if (gravada > 0) return gravada
        return System.currentTimeMillis().also { marcarVisitaBiblioteca(it) }
    }

    fun marcarVisitaBiblioteca(instante: Long = System.currentTimeMillis()) {
        preferencias.edit().putLong("biblioteca_vista", instante).apply()
    }

    private val geradas = MutableStateFlow(0)
    /** Muda quando uma miniatura nova é gerada, para a interface buscar a imagem de novo. */
    val miniaturasGeradas = geradas.asStateFlow()

    /** Dá uma capa a quem ainda não tem e melhora as provisórias, em segundo plano. */
    fun prepararCapas() {
        escopo.launch {
            var ultima = 0L
            var falta = false
            capas.revisar(dados.value.filter(::acessivel)) {
                // Numa biblioteca grande, avisar a cada capa refaria a lista sem parar.
                val agora = SystemClock.uptimeMillis()
                falta = agora - ultima < 700
                if (!falta) { ultima = agora; geradas.value++ }
            }
            if (falta) geradas.value++
        }
    }

    fun lembrarOrigem(origem: Origem) {
        preferencias.edit().putString("origem", origem.id).apply()
    }

    fun selecionarTema(valor: Aparencia) {
        tema.value = valor
        preferencias.edit().putString("tema", valor.name).apply()
    }

    fun selecionarPreferenciaVideo(valor: PreferenciaVideo) {
        video.value = valor
        preferencias.edit { putString("qualidade_video", valor.name) }
    }

    private val parelho = MutableStateFlow(preferencias.getBoolean("volume_parelho", true))
    /** As músicas mais altas descem até o volume das outras. */
    val volumeParelho = parelho.asStateFlow()

    fun escolherVolumeParelho(sim: Boolean) {
        parelho.value = sim
        preferencias.edit { putBoolean("volume_parelho", sim) }
    }

    // Inicializa o interpretador uma única vez, sem consultar o endereço na rede.
    private val aquecimento = escopo.launch(start = CoroutineStart.LAZY) {
        try {
            motor.versao()
        } catch (erro: Exception) {
            diagnostico.registrar("extrator", erro)
        }
    }

    fun prepararConsulta() {
        if (apresentacao.aceito.value) aquecimento.start()
    }

    private val consultas = Mutex()

    suspend fun consultar(valor: String, origem: Origem?, modo: String? = null): Resultado = consultas.withLock {
        withContext(Dispatchers.IO) {
            exigirTermos()
            val observador = ObservadorTransferencia { _, _, _ -> }
            // A chamada ao Python é bloqueante. Propague o cancelamento mesmo durante a extração.
            val vigia = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    observador.cancelar()
                }
            }
            try {
                ensureActive()
                motor.consultar(valor, origem, modo, diagnostico, observador)
            } catch (erro: Exception) {
                ensureActive()
                if (erro !is ErroMidia) diagnostico.registrar("consulta", erro)
                throw erro
            } finally {
                vigia.cancel()
            }
        }
    }

    /**
     * Enfileira uma mídia, inteira ou só um [trecho]. O trecho é conferido de
     * novo aqui (a interface já valida): só das cinco origens, em MP4 ou MP3,
     * com duração conhecida e dentro dela. Um trecho que cobre tudo é a mídia inteira.
     */
    fun adicionar(consulta: Consulta, opcao: Opcao, trecho: Trecho? = null, confirmados: Set<String> = emptySet()) {
        exigirLiberacao()
        val pedido = trecho?.let {
            if (!podeRecortar(consulta, opcao)) throw ErroMidia("Esta mídia não pode ser recortada; baixe a mídia inteira.")
            if (it.fim > consulta.duracao) throw ErroMidia("O trecho passa da duração da mídia (${relogio(consulta.duracao)}).")
            it.takeUnless { t -> t.cobreTudo(consulta.duracao) }
        }
        val nova = Midia(
            id = UUID.randomUUID().toString(), titulo = consulta.titulo, origem = consulta.origem,
            formato = opcao.formato, opcao = opcao.id, qualidade = opcao.qualidade,
            audio = opcao.audio, miniatura = consulta.miniatura, duracao = pedido?.duracao ?: consulta.duracao,
            plataforma = consulta.idOrigem, semAudio = opcao.semAudio,
            origemResolvida = resolverOrigemCurta(consulta.origem, consulta.idOrigem, consulta.origemResolvida),
            trechoInicio = pedido?.inicio ?: -1, trechoFim = pedido?.fim ?: -1, autor = consulta.autor,
        )
        confirmar { lista ->
            val conflitos = lista.filter { mesmaOrigem(it, nova) && (mesmaVariante(it, nova) || variantePossivelNaFila(it, nova)) }
                .map { CorrespondenciaDownload(it, vinculoDownload(it, acessivel(it))) }
            if (conflitos.any { it.vinculo == VinculoDownload.NaFila || it.midia.id !in confirmados }) throw ConflitoDownload(conflitos)
            lista + nova
        }
        despertarFila()
    }

    /** Usa a mesma identidade para localizar itens em qualquer coleção ou pasta. */
    fun existentes(itens: List<ItemPlaylist>, politica: String): ResumoDuplicadosPlaylist =
        existentes(dados.value, itens, politica)

    private fun existentes(lista: List<Midia>, itens: List<ItemPlaylist>, politica: String): ResumoDuplicadosPlaylist {
        val porOrigem = lista.groupBy { identidadeOrigem(it) }
        val disponiveis = mutableSetOf<String>()
        val inacessiveis = mutableSetOf<String>()
        val anteriores = mutableSetOf<String>()
        val naFila = mutableSetOf<String>()
        val registrosPorVideo = mutableMapOf<String, Set<String>>()
        for (item in itens) {
            val identidade = identidadeOrigem(item.url, Origem.YouTube.id) ?: continue
            val pedido = Midia("", item.titulo, item.url, formato = if (politica in setOf("mp3", "m4a")) politica else "mp4",
                opcao = politica, audio = politica in setOf("mp3", "m4a"), plataforma = Origem.YouTube.id)
            val candidatos = porOrigem[identidade].orEmpty().filter {
                atendePolitica(it, politica) || variantePossivelNaFila(it, pedido) ||
                    (it.trecho == null && it.formato == pedido.formato && !it.semAudio && it.opcao == politica && it.estado != Estado.Disponivel)
            }
            val vinculos = candidatos.map { vinculoDownload(it, acessivel(it)) }
            registrosPorVideo[item.id] = candidatos.mapTo(mutableSetOf()) { it.id }
            // Um pedido ativo tem precedência, mesmo quando já existe uma cópia concluída.
            when {
                VinculoDownload.NaFila in vinculos -> naFila.add(item.id)
                VinculoDownload.Disponivel in vinculos -> disponiveis.add(item.id)
                VinculoDownload.Inacessivel in vinculos -> inacessiveis.add(item.id)
                VinculoDownload.Anterior in vinculos -> anteriores.add(item.id)
            }
        }
        return ResumoDuplicadosPlaylist(disponiveis, inacessiveis, anteriores, naFila, registrosPorVideo)
    }

    /**
     * Uma tarefa por vídeo escolhido, todas gravadas de uma vez: se a gravação
     * falhar, nenhuma é criada. Devolve quantas foram criadas e quantas puladas.
     */
    fun adicionarPlaylist(playlist: ConsultaPlaylist, itens: List<ItemPlaylist>, politica: String, confirmados: Set<String> = emptySet()): Pair<Int, Int> {
        exigirLiberacao()
        val grupo = UUID.randomUUID().toString()
        val audio = politica in setOf("mp3", "m4a")
        var criadas = 0
        confirmar { lista ->
            val resumo = existentes(lista, itens, politica)
            val pular = resumo.naFila + resumo.registrados.filter { !confirmados.containsAll(resumo.registrosPorVideo.getValue(it)) }
            val escolhidos = itens.filter { it.disponivel && it.id !in pular }.distinctBy { it.id }
            val novas = escolhidos.sortedBy { it.posicao }.map { item ->
                Midia(
                    id = UUID.randomUUID().toString(), titulo = item.titulo, origem = item.url,
                    formato = if (audio) politica else "mp4", opcao = politica,
                    qualidade = if (politica == "mp3") "320 kbps" else "", audio = audio, miniatura = item.miniatura,
                    duracao = item.duracao, plataforma = Origem.YouTube.id, grupo = grupo,
                    grupoTitulo = playlist.titulo.take(240), posicao = item.posicao, autor = item.autor,
                )
            }
            criadas = novas.size
            lista + novas
        }
        if (criadas > 0) despertarFila()
        return criadas to (itens.size - criadas)
    }

    /** Cancela as tarefas ativas e as pendentes da playlist; concluídas ficam como estão. */
    @Synchronized
    fun cancelarGrupo(grupo: String) {
        val pendentesDoGrupo = dados.value.filter { it.grupo == grupo && it.estado == Estado.Pendente }
        confirmar { lista -> lista.map { if (it.grupo == grupo && it.estado == Estado.Pendente) it.copy(estado = Estado.Cancelado) else it } }
        pendentesDoGrupo.filter { it.fonte.isNotBlank() }.forEach { apagarInteiro(it.id) }
        dados.value.filter { it.grupo == grupo && it.estado.ativo }.forEach { cancelar(it.id) }
    }

    @Synchronized
    private fun organizar(mudar: (OrganizacaoBiblioteca, List<Midia>) -> OrganizacaoBiblioteca) {
        exigirSemMigracao()
        val lista = dados.value
        val nova = mudar(organizacaoInterna.value, lista)
        if (!gravar(lista, nova)) throw ErroMidia("Não foi possível gravar a organização da biblioteca.")
    }

    fun criarColecao(ids: Collection<String>, nome: String) = organizar { o, m -> o.criar(m, ids, nome) }
    fun moverColecao(ids: Collection<String>, destino: String) = organizar { o, m -> o.mover(m, ids, destino) }
    fun renomearColecao(id: String, nome: String) = organizar { o, m -> o.renomear(m, id, nome) }
    fun desagruparColecao(id: String) = organizar { o, m -> o.desagrupar(m, id) }

    /**
     * Nome e artista como a pessoa quer vê-los. Muda o registro, e com ele a
     * busca, as listas, o player e o nome das cópias exportadas; o arquivo na
     * pasta continua igual. [titulo] nulo mantém o de cada mídia.
     */
    @Synchronized
    fun editar(ids: Collection<String>, titulo: String?, autor: String) {
        exigirSemMigracao()
        val pedidos = ids.toHashSet()
        val nome = titulo?.let { textoDeEtiqueta(it, MaximoDoTitulo).ifEmpty { throw ErroMidia("Dê um nome à mídia.") } }
        val artista = textoDeEtiqueta(autor, MaximoDoAutor)
        confirmar { lista ->
            lista.map { if (it.id in pedidos && it.estado == Estado.Disponivel) it.copy(titulo = nome ?: it.titulo, autor = artista) else it }
        }
    }

    private val autores = MutableStateFlow<BuscaDeAutores?>(null)
    /** Busca de quem publicou as mídias de versões que não guardavam isso; nula quando não há nenhuma em andamento. */
    val buscaDeAutores = autores.asStateFlow()
    private var trabalhoDosAutores: Job? = null
    private val semResposta = MutableStateFlow(preferencias.getStringSet("sem_autor", emptySet()).orEmpty().toSet())
    /** Vídeos que saíram do ar ou não dizem de quem são: já se perguntou uma vez. */
    val semAutorConhecido = semResposta.asStateFlow()

    /**
     * Completa o artista de mídias antigas, a pedido da pessoa: primeiro o que
     * está no endereço ou no arquivo; depois, uma consulta pública por vídeo do
     * YouTube. O que já tem nome, ou foi editado no meio, não muda.
     */
    fun completarAutores(aoTerminar: (FimDaBusca) -> Unit) {
        if (trabalhoDosAutores?.isActive == true) return
        trabalhoDosAutores = escopo.launch {
            var completadas = 0
            var motivo: String? = null
            val lote = HashMap<String, String>()
            val mudos = HashSet<String>()
            fun guardar(achados: Map<String, String>) {
                if (achados.isEmpty()) return
                confirmar { lista -> lista.map { m -> achados[m.id]?.takeIf { m.autor.isBlank() }?.let { completadas++; m.copy(autor = it) } ?: m } }
            }
            fun guardarRespostas() {
                guardar(lote.toMap())
                lote.clear()
                if (mudos.isEmpty()) return
                semResposta.update { it + mudos }
                preferencias.edit { putStringSet("sem_autor", semResposta.value) }
            }
            try {
                exigirSemMigracao()
                val faltam = dados.value.filter { podeTerAutor(it) && it.id !in semResposta.value }
                autores.value = BuscaDeAutores(0, faltam.size)
                val locais = faltam.mapNotNull { m -> (autorPeloEndereco(m) ?: autorDoArquivo(m))?.let { m.id to it } }.toMap()
                guardar(locais)
                var feitas = faltam.count { it.id in locais || videoDoYouTube(it) == null }
                faltam.filter { it.id !in locais && videoDoYouTube(it) == null }.mapTo(mudos) { it.id }
                // O mesmo vídeo em MP4 e em MP3 é uma pergunta só.
                for ((video, mesmas) in faltam.filter { it.id !in locais }.groupBy(::videoDoYouTube)) {
                    if (video == null) continue
                    ensureActive()
                    val nome = try { consultarAutor(video, clienteTransferencia) } catch (erro: IOException) {
                        motivo = (erro as? ErroMidia)?.message ?: "A conexão caiu. O que já foi completado fica; continue quando quiser."
                        break
                    }
                    mesmas.forEach { if (nome != null) lote[it.id] = nome else mudos += it.id }
                    feitas += mesmas.size
                    autores.value = BuscaDeAutores(feitas, faltam.size)
                    if (lote.size >= 20) guardarRespostas()
                    kotlinx.coroutines.delay(120)
                }
                guardarRespostas()
            } catch (erro: ErroMidia) {
                motivo = erro.message
            } finally {
                // Parar no meio não joga fora os nomes que já chegaram.
                if (!isActive) runCatching { guardarRespostas() }
                autores.value = null
            }
            withContext(Dispatchers.Main) { aoTerminar(FimDaBusca(completadas, motivo)) }
        }
    }

    fun pararAutores() { trabalhoDosAutores?.cancel() }

    private fun autorDoArquivo(midia: Midia): String? {
        if (!midia.audio || !midia.vinculoRecuperado || !acessivel(midia)) return null
        val leitor = android.media.MediaMetadataRetriever()
        return try {
            leitor.setDataSource(app, uriReproducao(midia))
            leitor.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)?.let { textoDeEtiqueta(it, MaximoDoAutor) }?.ifEmpty { null }
        } catch (_: RuntimeException) { null } finally { runCatching { leitor.release() } }
    }

    /** Retira apenas tarefas encerradas sem arquivos; não altera mídias da biblioteca. */
    @Synchronized
    fun descartarGrupo(grupo: String): Int {
        exigirSemMigracao()
        require(grupo.isNotBlank())
        val itens = dados.value.filter { it.grupo == grupo }
        if (itens.any { it.estado.ativo || it.estado == Estado.Pendente }) return 0
        val ids = itens.filter { it.podeDescartarTarefa }.mapTo(HashSet()) { it.id }
        if (ids.isEmpty()) return 0
        confirmar { lista ->
            if (lista.any { it.grupo == grupo && (it.estado.ativo || it.estado == Estado.Pendente) }) lista
            else lista.filterNot { it.id in ids && it.grupo == grupo && it.podeDescartarTarefa }
        }
        val restantes = dados.value.mapTo(HashSet()) { it.id }
        return ids.count { it !in restantes }
    }

    /** Nova tentativa só para os itens da playlist que falharam, foram cancelados ou interrompidos. */
    fun repetirFalhasGrupo(grupo: String): Int {
        if (dados.value.none { it.grupo == grupo && it.podeRepetir }) return 0
        exigirLiberacao()
        val quantidade = synchronized(this) {
            val ativos = dados.value.filter { it.estado == Estado.Pendente || it.estado.ativo }.toMutableList()
            val ids = mutableSetOf<String>()
            for (item in dados.value.filter { it.grupo == grupo && it.podeRepetir }) {
                if (ativos.any { pedidoJaNaFila(it, item) }) continue
                ids += item.id
                ativos += item.copy(estado = Estado.Pendente, opcaoEfetiva = "")
            }
            if (ids.isEmpty()) return 0
            confirmar { lista ->
                lista.map { if (it.id in ids) it.copy(estado = Estado.Pendente, erro = "", transferencia = Transferencia()) else it }
            }
            ids.size
        }
        despertarFila()
        return quantidade
    }

    @Synchronized
    fun cancelar(id: String) {
        val midia = dados.value.firstOrNull { it.id == id } ?: return
        if (midia.estado == Estado.Pendente) {
            confirmar { lista -> lista.map { if (it.id == id && it.estado == Estado.Pendente) it.copy(estado = Estado.Cancelado) else it } }
            if (midia.fonte.isNotBlank()) apagarInteiro(id)
        } else if (midia.estado.ativo && midia.estado != Estado.Cancelando) {
            atualizar(id) { it.copy(estado = Estado.Cancelando, transferencia = Transferencia()) }
            emCurso[id]?.cancelar()
        }
    }

    fun repetir(id: String) {
        if (dados.value.none { it.id == id && it.podeRepetir }) return
        exigirLiberacao()
        synchronized(this) {
            val midia = dados.value.firstOrNull { it.id == id && it.podeRepetir } ?: return
            if (dados.value.any { pedidoJaNaFila(it, midia) }) throw ErroMidia("Já existe um pedido equivalente na fila.")
            confirmar { lista ->
                lista.filterNot { it.id == id } + midia.copy(estado = Estado.Pendente, erro = "", transferencia = Transferencia())
            }
        }
        despertarFila()
    }

    /**
     * Exclusão pedida pelo usuário. O registro sai primeiro; se o app for
     * encerrado antes de apagar o arquivo da pasta padrão, ele volta como mídia
     * recuperada. Um documento numa pasta escolhida só é apagado porque o
     * registro prova que o MediaFlow o criou.
     */
    @Synchronized
    fun remover(id: String) {
        exigirSemMigracao()
        val midia = dados.value.firstOrNull { it.id == id } ?: return
        if (!midia.estado.repetir && midia.estado != Estado.Disponivel) return
        confirmar { lista -> lista.filterNot { it.id == id } }
        val apagado = apagarArquivosDe(midia)
        if (midia.externa) liberarArvoresSemUso()
        if (!apagado) {
            throw ErroMidia(
                if (midia.externa) "O item saiu da biblioteca, mas o arquivo não pôde ser apagado da pasta (sem acesso ou já removido)."
                else "O item saiu da biblioteca, mas o arquivo não pôde ser apagado.",
            )
        }
    }

    /**
     * Exclusão de vários itens de uma vez (seleção na biblioteca), com as
     * mesmas regras de [remover]: os registros saem numa única gravação e só
     * depois os arquivos são apagados. Devolve quantos itens saíram e quantos
     * arquivos não puderam ser apagados.
     */
    @Synchronized
    fun removerVarios(ids: Collection<String>): Pair<Int, Int> {
        exigirSemMigracao()
        val pedidos = ids.toHashSet()
        val midias = dados.value.filter { it.id in pedidos && (it.estado.repetir || it.estado == Estado.Disponivel) }
        if (midias.isEmpty()) return 0 to 0
        val saem = midias.mapTo(HashSet()) { it.id }
        confirmar { lista -> lista.filterNot { it.id in saem } }
        val falhas = midias.count { !apagarArquivosDe(it) }
        if (midias.any { it.externa }) liberarArvoresSemUso()
        return midias.size to falhas
    }

    /** Apaga o arquivo e o que acompanha uma mídia que já saiu dos registros. `false` se o arquivo ficou. */
    private fun apagarArquivosDe(midia: Midia): Boolean {
        if (midia.pendente.isNotBlank()) File(pendentes, midia.pendente).delete()
        apagarInteiro(midia.id)
        capas.esquecer(midia.id)
        posicoes.esquecer(listOf(midia.id))
        gostos.esquecer(listOf(midia.id))
        legendas.apagar(midia.id)
        letras.apagar(midia.id)
        liberarDocumento(midia)
        if (midia.vinculoRecuperado) return true
        if (midia.externa) {
            val apagado = runCatching { armazemDe(midia.local)?.apagar(midia.local) == true }.getOrDefault(false)
            if (!apagado) diagnostico.registrar("exclusão", "documento externo não pôde ser apagado")
            return apagado
        }
        if (midia.arquivo.isNotBlank() && arquivo(midia).exists() && !arquivo(midia).delete()) {
            diagnostico.registrar("exclusão", "arquivo ${midia.arquivo} não pôde ser apagado")
            return false
        }
        return true
    }

    /** Remove do histórico as tarefas sem arquivo publicado ou aguardando publicação. */
    @Synchronized
    fun limparHistorico() {
        exigirSemMigracao()
        fun descartavel(midia: Midia) = midia.estado.repetir && !midia.preservada &&
            !midia.externa && midia.pendente.isBlank()
        val removidas = dados.value.filter(::descartavel)
        confirmar { lista -> lista.filterNot(::descartavel) }
        removidas.forEach {
            liberarDocumento(it)
            if (it.fonte.isNotBlank()) apagarInteiro(it.id)
        }
    }

    /** A letra guardada ou, sem ela, a que estiver dentro do próprio MP3. */
    suspend fun letra(midia: Midia): Letra? = withContext(Dispatchers.IO) {
        val texto = letras.texto(midia.id) ?: if (midia.formato != "mp3" || !acessivel(midia)) null else try {
            armazemDe(midia.local)?.ler(midia.local)?.use(::letraDoId3)
        } catch (_: IOException) { null } catch (_: SecurityException) { null }
        texto?.let(::lerLetra)
    }

    fun arquivo(midia: Midia): File = File(pastaInterna, midia.arquivo)
    fun miniatura(midia: Midia): File = capas.arquivo(midia.id)
    fun imagem(midia: Midia): Any? = capas.imagem(midia.id) ?: midia.miniatura.ifBlank { null }
    /**
     * Endereço para entregar a outro app (abrir, compartilhar), sempre `content://`:
     * pelo FileProvider na pasta padrão, ou o próprio documento da pasta escolhida.
     * Quem chama concede só a leitura temporária deste arquivo.
     */
    fun uriParaOutroApp(midia: Midia): Uri = when {
        // Android 8 e 9: arquivo comum em Download/MediaFlow, entregue pelo FileProvider (nunca file://).
        midia.externa && midia.documento.startsWith("file://") ->
            FileProvider.getUriForFile(app, "${app.packageName}.arquivos", File(requireNotNull(Uri.parse(midia.documento).path)), midia.nomeArquivo)
        midia.externa -> Uri.parse(midia.documento)
        else -> FileProvider.getUriForFile(app, "${app.packageName}.arquivos", arquivo(midia), midia.nomeArquivo)
    }

    /** Endereço para o player do próprio app (mesmo processo). */
    fun uriReproducao(midia: Midia): Uri = if (midia.externa) Uri.parse(midia.documento) else Uri.fromFile(arquivo(midia))

    /** Inclui o cache de outros apps que o Android pode liberar sob demanda. */
    fun espacoDisponivel(): Long = runCatching {
        val armazenamento = app.getSystemService(StorageManager::class.java)
        armazenamento.getAllocatableBytes(armazenamento.getUuidForPath(pastaInterna))
    }.getOrElse { pastaInterna.usableSpace }

    /** Cópia do registro de diagnóstico pronta para compartilhar, ou `null` se estiver vazio. */
    fun registroDiagnostico(): Uri? {
        val copia = diagnostico.exportar(File(diagnostico.arquivo.parentFile, "MediaFlow-diagnostico.txt")) ?: return null
        return FileProvider.getUriForFile(app, "${app.packageName}.arquivos", copia)
    }

    /**
     * Copia a mídia para um documento escolhido no seletor do Android.
     *
     * O seletor pode devolver um documento que já existia, quando o usuário
     * confirma a substituição. O Storage Access Framework não oferece troca
     * atômica, e abrir um documento existente para escrita já o trunca; por
     * isso a exportação só grava em documento que o provedor informa estar
     * vazio e recusa os demais (inclusive os de tamanho desconhecido) antes de
     * abri-los. Um documento vazio pode já existir, e nenhum provedor oferece
     * uma prova confiável de que foi criado agora: por isso o MediaFlow nunca
     * apaga o documento de destino. Numa falha, a mensagem avisa que pode ter
     * ficado uma cópia incompleta; o arquivo da biblioteca não é alterado.
     */
    suspend fun exportar(midia: Midia, destino: Uri) = withContext(Dispatchers.IO) {
        exigirSemMigracao()
        val armazem = armazemDe(midia.local)
        if (armazem == null || !acessivel(midia)) throw ErroMidia("O arquivo não está acessível agora.")
        if (!podeExportarPara(tamanhoDocumento(destino))) {
            throw ErroMidia("O MediaFlow não substitui arquivos existentes. Escolha um nome novo.")
        }
        try {
            val saida = resolver.openOutputStream(destino, "w") ?: throw ErroMidia("O destino escolhido está indisponível.")
            val copiados = saida.use { escrita -> armazem.ler(midia.local).use { it.copyTo(escrita, 256 * 1024) } }
            if (midia.tamanho > 0 && copiados != midia.tamanho) throw IOException("Cópia incompleta")
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: ErroMidia) {
            throw erro
        } catch (erro: Exception) {
            diagnostico.registrar("exportação", erro)
            throw ErroMidia(ExportacaoIncompleta)
        }
    }

    /** Uma fotografia consistente dos registros concluídos, sem exportar tarefas ou credenciais. */
    @Synchronized
    fun manifestoAtual(): ManifestoBiblioteca = prepararManifestoRecuperavel(dados.value, organizacaoInterna.value, Acrescimos(gostos.favoritas(), letras.todas()))

    suspend fun exportarManifesto(destino: Uri): Int = withContext(Dispatchers.IO) {
        require(destino.scheme == "content")
        val manifesto = manifestoAtual()
        val bytes = codificarManifesto(manifesto)
        if (!podeExportarPara(tamanhoDocumento(destino))) throw ErroMidia("Escolha um documento novo para o backup.")
        try {
            resolver.openOutputStream(destino, "w")?.use { it.write(bytes) } ?: throw IOException("Destino indisponível")
            val relido = resolver.openInputStream(destino)?.use(::lerManifesto) ?: throw IOException("Backup indisponível")
            if (relido != manifesto) throw IOException("O backup relido não confere")
            manifesto.midias.size
        } catch (erro: CancellationException) { throw erro }
        catch (erro: Exception) {
            diagnostico.registrar("backup", erro)
            throw ErroMidia("Não foi possível conferir o backup. Pode ter ficado um documento incompleto.")
        }
    }

    internal data class ExportacaoBiblioteca(val pasta: Uri, val total: Int, val nome: String)

    /** Exporta uma fotografia dos registros e suas mídias para uma pasta nova. */
    suspend fun exportarBiblioteca(arvore: Uri, aoAvancar: (Int) -> Unit = {}): ExportacaoBiblioteca = withContext(Dispatchers.IO) {
        require(arvore.scheme == "content" && DocumentsContract.isTreeUri(arvore))
        aguardarRecuperacao()
        exigirSemMigracao()
        if (!sessao.tryLock()) throw ErroMidia("Aguarde os downloads ou a transferência de pasta terminarem.")
        try {
            revalidar()
            val (itens, manifesto) = synchronized(this@Biblioteca) {
                dados.value.filter { it.estado == Estado.Disponivel || (it.estado == Estado.Interrompido && it.erro == ErroArquivoAusente) } to manifestoAtual()
            }
            if (itens.isEmpty()) throw ErroMidia("Não há mídias para exportar.")
            if (itens.size != manifesto.midias.size || itens.any { !acessivel(it) })
                throw ErroMidia("Há mídias indisponíveis ou sem registros conferidos. Recupere os arquivos antes de exportar a biblioteca.")
            val bytesManifesto = codificarManifesto(manifesto)
            val contexto = kotlinx.coroutines.currentCoroutineContext()
            val raiz = DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore))
            val data = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
            val nome = "MediaFlow-biblioteca-$data-${UUID.randomUUID().toString().take(8)}"
            val pasta = DocumentsContract.createDocument(resolver, raiz, DocumentsContract.Document.MIME_TYPE_DIR, nome)
                ?: throw IOException("Não foi possível criar a pasta.")
            if (pasta == raiz || resolver.getType(pasta) != DocumentsContract.Document.MIME_TYPE_DIR)
                throw IOException("O provedor não criou uma pasta nova.")
            val coluna = DocumentsContract.Document.COLUMN_DOCUMENT_ID
            val filhos = DocumentsContract.buildChildDocumentsUriUsingTree(arvore, DocumentsContract.getDocumentId(pasta))
            val vazia = resolver.query(filhos, arrayOf(coluna), null, null, null)?.use { !it.moveToFirst() } == true
            if (!vazia) throw IOException("O provedor não confirmou uma pasta vazia.")
            val criados = mutableSetOf<Uri>()
            fun criar(nome: String, mime: String): Uri {
                val uri = DocumentsContract.createDocument(resolver, pasta, mime, nome)
                    ?: throw IOException("Não foi possível criar o documento.")
                if (uri == pasta || uri == raiz || !criados.add(uri) || !podeExportarPara(tamanhoDocumento(uri)))
                    throw IOException("O provedor não confirmou um documento novo.")
                return uri
            }
            for ((i, midia) in itens.withIndex()) {
                contexto.ensureActive()
                val origem = armazemDe(midia.local) ?: throw IOException("Mídia indisponível.")
                val destino = criar(midia.nomeArquivo, mimeDe(midia.formato, midia.audio))
                val copia = resolver.openOutputStream(destino, "w")?.use { saida ->
                    origem.ler(midia.local).use { entrada ->
                        com.mediaflow.android.armazenamento.copiarComHash(entrada, saida) { contexto.ensureActive() }
                    }
                } ?: throw IOException("Destino indisponível.")
                val relida = resolver.openInputStream(destino)?.use(::hashDe) ?: throw IOException("Cópia indisponível.")
                if (copia.bytes != midia.tamanho || copia.sha256 != midia.sha256 || relida != copia)
                    throw IOException("A cópia da mídia não confere.")
                aoAvancar(i + 1)
            }
            contexto.ensureActive()
            val json = criar("MediaFlow-biblioteca.json", "application/json")
            resolver.openOutputStream(json, "w")?.use { it.write(bytesManifesto) } ?: throw IOException("Destino indisponível.")
            val relido = resolver.openInputStream(json)?.use(::lerManifesto) ?: throw IOException("Registros indisponíveis.")
            if (relido != manifesto) throw IOException("Os registros exportados não conferem.")
            ExportacaoBiblioteca(pasta, itens.size, com.mediaflow.android.armazenamento.nomeDoDocumento(resolver, pasta) ?: nome)
        } catch (erro: CancellationException) { throw erro }
        catch (erro: ErroMidia) { throw erro }
        catch (erro: Exception) {
            diagnostico.registrar("exportação da biblioteca", erro)
            throw ErroMidia("Não foi possível concluir a exportação. Pode ter ficado uma pasta incompleta; os originais permanecem intactos.")
        } finally { sessao.unlock() }
    }

    suspend fun abrirManifesto(documento: Uri): ManifestoBiblioteca = withContext(Dispatchers.IO) {
        require(documento.scheme == "content")
        resolver.openInputStream(documento)?.use(::lerManifesto) ?: throw ErroMidia("O manifesto não está acessível.")
    }

    @Synchronized
    fun autorizarPastaRecuperacao(sessao: String, arvore: Uri) {
        require(arvore.scheme == "content" && DocumentsContract.isTreeUri(arvore))
        val pastas = pastasBusca.getOrPut(sessao) { mutableSetOf() }
        if (arvore !in pastas && pastas.size >= 16) throw ErroMidia("Escolha até 16 pastas por busca.")
        if (resolver.persistedUriPermissions.none { it.uri == arvore && it.isReadPermission }) {
            val anteriores = preferencias.getStringSet("pastas_leitura_recuperacao", emptySet()).orEmpty().toSet()
            val rastreadas = anteriores + arvore.toString()
            if (!preferencias.edit().putStringSet("pastas_leitura_recuperacao", rastreadas).commit()) throw ErroMidia("Não foi possível registrar a autorização.")
            try {
                resolver.takePersistableUriPermission(arvore, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (erro: Exception) {
                // Se o provedor recusou a concessão, não mantenha uma autorização fictícia.
                if (resolver.persistedUriPermissions.none { it.uri == arvore && it.isReadPermission })
                    preferencias.edit().putStringSet("pastas_leitura_recuperacao", anteriores).commit()
                if (pastas.isEmpty()) pastasBusca.remove(sessao)
                throw erro
            }
        }
        pastas += arvore
    }

    @Synchronized
    fun retirarPastaRecuperacao(sessao: String, arvore: Uri) {
        pastasBusca[sessao]?.remove(arvore)
        ultimaBusca = null
        geracaoBusca++
        liberarArvoresSemUso(somenteLeitura = true)
    }

    @Synchronized
    fun encerrarBuscaRecuperacao(sessao: String) {
        pastasBusca.remove(sessao)
        ultimaBusca = null
        geracaoBusca++
        liberarArvoresSemUso(somenteLeitura = true)
    }

    private data class BuscaAutorizada(
        val manifesto: ManifestoBiblioteca,
        val arvores: List<Uri>,
        val projeto: Boolean,
        val busca: BuscaRecuperacao,
        val semManifesto: Boolean = false,
    )
    private data class ConferenciaRecuperacao(val busca: BuscaRecuperacao, val midias: List<Midia>, val organizacao: OrganizacaoBiblioteca)
    private var ultimaBusca: BuscaAutorizada? = null
    private var geracaoBusca = 0L

    /** Busca somente no projeto e nas árvores passadas explicitamente pelo fluxo de recuperação. */
    suspend fun buscarRecuperacao(
        manifesto: ManifestoBiblioteca,
        arvores: List<Uri>,
        incluirProjeto: Boolean,
        aoAvancar: (Int, Long) -> Unit = { _, _ -> },
    ): BuscaRecuperacao = withContext(Dispatchers.IO) {
        val geracao = synchronized(this@Biblioteca) { ultimaBusca = null; ++geracaoBusca }
        val seguro = prepararManifesto(manifesto.midias, manifesto.organizacao, manifesto.acrescimos)
        val pastas = arvores.distinct().toList()
        val resultado = examinarRecuperacao(seguro, pastas, incluirProjeto, aoAvancar = aoAvancar).busca
        synchronized(this@Biblioteca) {
            if (geracao != geracaoBusca) throw ErroMidia("Outra busca foi iniciada. Use o resultado mais recente.")
            ultimaBusca = BuscaAutorizada(seguro, pastas, incluirProjeto, resultado)
        }
        resultado
    }

    suspend fun buscarSemManifesto(
        arvores: List<Uri>, incluirProjeto: Boolean, aoAvancar: (Int, Long) -> Unit = { _, _ -> },
    ): BuscaRecuperacao = withContext(Dispatchers.IO) {
        val geracao = synchronized(this@Biblioteca) { ultimaBusca = null; ++geracaoBusca }
        aguardarRecuperacao()
        val pastas = arvores.distinct()
        require(pastas.size <= 16)
        val contexto = kotlinx.coroutines.currentCoroutineContext()
        val checar = { contexto.ensureActive() }
        val armazenamento = ArmazenamentoRecuperacao(app)
        val entradas = sequence {
            if (incluirProjeto) yieldAll(armazenamento.doProjeto(checar, incluirOutros = true))
            for (arvore in pastas) yieldAll(armazenamento.daArvore(arvore, checar, incluirOutros = true))
        }
        val (descoberta, inventario) = descobrirMidias(entradas, armazenamento::abrir, armazenamento::somenteAudio, checar, aoAvancar,
            metadados = armazenamento::metadados)
        // Se o conteúdo pertencia a um registro único que perdeu acesso, recupere sua identidade original.
        revalidar()
        val atuais = dados.value.groupBy { it.tamanho to it.sha256 }
        val manifesto = prepararManifesto(descoberta.midias.map { nova ->
            val anterior = atuais[nova.tamanho to nova.sha256]?.singleOrNull()
            if (anterior != null && anterior.audio == nova.audio &&
                (anterior.id in indisponiveis.value || anterior.estado == Estado.Interrompido && anterior.erro == ErroArquivoAusente)) {
                anterior.copy(estado = Estado.Disponivel, duracao = anterior.duracao.takeIf { it > 0 } ?: nova.duracao,
                    qualidade = anterior.qualidade.ifBlank { nova.qualidade })
            } else nova
        }, OrganizacaoBiblioteca())
        val resultado = planejarInventario(manifesto, inventario, armazenamento, checar, semManifesto = true).busca
        synchronized(this@Biblioteca) {
            if (geracao != geracaoBusca) throw ErroMidia("Outra busca foi iniciada. Use o resultado mais recente.")
            ultimaBusca = BuscaAutorizada(manifesto, pastas, incluirProjeto, resultado, semManifesto = true)
        }
        resultado
    }

    private suspend fun examinarRecuperacao(
        manifesto: ManifestoBiblioteca, arvores: List<Uri>, incluirProjeto: Boolean,
        semManifesto: Boolean = false, aoAvancar: (Int, Long) -> Unit,
    ): ConferenciaRecuperacao {
        aguardarRecuperacao()
        require(arvores.size <= 16)
        val contexto = kotlinx.coroutines.currentCoroutineContext()
        val checar = { contexto.ensureActive() }
        val armazenamento = ArmazenamentoRecuperacao(app)
        val entradas = sequence {
            if (incluirProjeto) yieldAll(armazenamento.doProjeto(checar))
            for (arvore in arvores) yieldAll(armazenamento.daArvore(arvore, checar))
        }
        val inventario = conferirArquivos(manifesto, entradas, armazenamento::abrir, armazenamento::validar, checar, aoAvancar)
        return planejarInventario(manifesto, inventario, armazenamento, checar, semManifesto)
    }

    private fun planejarInventario(
        manifesto: ManifestoBiblioteca, inventario: InventarioRecuperacao,
        armazenamento: ArmazenamentoRecuperacao, checar: () -> Unit, semManifesto: Boolean,
    ): ConferenciaRecuperacao {
        revalidar()
        val (atuais, org, relincaveis) = synchronized(this) {
            Triple(dados.value, organizacaoInterna.value, indisponiveis.value.keys +
                dados.value.filter { it.estado == Estado.Interrompido && it.erro == ErroArquivoAusente }.map { it.id })
        }
        val chaves = (atuais.map { it.local } + inventario.arquivos.map { it.local }).distinct().associateWith { checar(); armazenamento.chave(it) }
        val candidatos = planejarRecuperacao(manifesto, atuais, inventario.arquivos, relincaveis, semManifesto) { chaves.getValue(it) }
        return ConferenciaRecuperacao(BuscaRecuperacao(inventario, candidatos), atuais, org)
    }

    /** Reexamina a busca autorizada. Uma mudança de dados ou de candidato invalida o aceite. */
    suspend fun aplicarRecuperacao(busca: BuscaRecuperacao, ids: Set<String>, pedido: OrganizacaoImportacao = OrganizacaoImportacao()): Int = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext 0
        exigirTermos()
        aguardarRecuperacao()
        val autorizada = synchronized(this@Biblioteca) {
            ultimaBusca?.takeIf { it.busca === busca } ?: throw ErroMidia("Faça uma nova busca antes de recuperar mídias.")
        }
        val escolhidos = busca.candidatos.filter { it.midia.id in ids && it.situacao == SituacaoRecuperacao.Recuperavel }
        if (escolhidos.size != ids.size) throw ErroMidia("Selecione somente mídias com correspondência confirmada.")
        if (!sessao.tryLock()) throw ErroMidia("Aguarde os downloads ou a transferência de pasta terminarem.")
        try {
            val nova = examinarRecuperacao(
                autorizada.manifesto, autorizada.arvores, autorizada.projeto, autorizada.semManifesto,
            ) { _, _ -> }
            val confirmados = nova.busca.candidatos.filter { it.midia.id in ids }
            if (confirmados != escolhidos || autorizada.semManifesto && escolhidos.any {
                    autorizada.busca.inventario.pastas[it.local] != nova.busca.inventario.pastas[it.local]
                }) throw ErroMidia("Os arquivos ou registros mudaram. Faça uma nova busca.")
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            synchronized(this@Biblioteca) {
                exigirSemMigracao()
                if (migracaoAnterior.value != null || ultimaBusca !== autorizada || dados.value != nova.midias || organizacaoInterna.value != nova.organizacao)
                    throw ErroMidia("A biblioteca mudou. Faça uma nova busca.")
                val (restauradas, orgRestaurada) = restaurarVinculos(nova.midias, nova.organizacao, autorizada.manifesto, confirmados)
                val novas = confirmados.filterNot { it.relincagem }
                val idsNovos = novas.mapTo(hashSetOf()) { it.midia.id }
                val lista = if (autorizada.semManifesto) restauradas.map {
                    if (it.id in idsNovos && it.concluido == 0L) it.copy(concluido = System.currentTimeMillis()) else it
                } else restauradas
                val org = if (autorizada.semManifesto) organizarImportadas(orgRestaurada, lista, novas, nova.busca.inventario.pastas, pedido)
                    else orgRestaurada
                if (!gravar(lista, org)) {
                    // A sincronização do diretório pode falhar depois da substituição do JSON.
                    // Se a releitura confirma a nova lista, não apresente um estado antigo em memória.
                    val esperado = decodificarRegistros(codificarRegistros(lista, preservados, org))
                    if (gravacaoBloqueada || registros.ler() != esperado)
                        throw ErroMidia("Não foi possível gravar a biblioteca. Nenhuma mídia foi movida ou apagada.")
                    organizacaoInterna.value = org
                    falha.value = "A recuperação consta nos registros, mas a sincronização do armazenamento falhou. Confira a biblioteca após reiniciar."
                }
                dados.value = lista
                // Só para o que voltou agora: o que já estava aqui segue como a pessoa deixou.
                val acrescimos = autorizada.manifesto.acrescimos
                idsNovos.filter { it in acrescimos.favoritas }.takeIf { it.isNotEmpty() }?.let { gostos.favoritar(it, true) }
                idsNovos.forEach { id -> acrescimos.letras[id]?.let { try { letras.guardar(id, it) } catch (erro: IOException) { diagnostico.registrar("letra", erro) } } }
                ultimaBusca = null
            }
            revalidar()
            prepararCapas()
            escolhidos.size
        } finally { sessao.unlock() }
    }

    private fun tamanhoDocumento(uri: Uri): Long? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    }.getOrNull()

    /** Inicia o serviço só se há o que baixar e a política de armazenamento permite. */
    fun despertarFila() {
        if (!apresentacao.aceito.value) return
        if (dados.value.none { it.estado == Estado.Pendente }) return
        if (bloqueioAtual() != null) return
        synchronized(this) { esperas.apressar() }
        sinal.trySend(Unit)
        try {
            ContextCompat.startForegroundService(app, Intent(app, ServicoFila::class.java))
        } catch (_: IllegalStateException) {
            servicoRecusado("Abra o app e tente novamente.")
        } catch (_: SecurityException) {
            servicoRecusado("O Android não autorizou o serviço de transferência.")
        }
    }

    /** O serviço não pôde entrar em primeiro plano. A primeira tarefa da fila recebe o motivo. */
    @Synchronized
    fun servicoRecusado(mensagem: String) {
        val primeira = dados.value.firstOrNull { it.estado == Estado.Pendente } ?: return
        diagnostico.registrar("serviço", mensagem)
        atualizar(primeira.id) { it.copy(estado = Estado.Interrompido, erro = mensagem) }
    }

    @Synchronized
    fun interromper() {
        // Só a primeira fica interrompida; as que corriam ao lado voltam para a fila.
        emCurso.values.forEachIndexed { i, execucao ->
            if (i > 0) execucao.devolver = true
            execucao.cancelar()
        }
    }

    private class Execucao(val id: String, val origem: String) {
        lateinit var observador: ObservadorTransferencia
        lateinit var tarefa: Deferred<Midia>
        var publicada: Midia? = null
        @Volatile var recebido = 0L
        @Volatile var total = 0L
        @Volatile var devolver = false
        /** Um erro do motor depois do cancelamento é efeito dele, não falha. */
        @Volatile var cancelada = false
            private set
        val restante get() = (total - recebido).coerceAtLeast(0)

        fun cancelar() {
            if (!tarefa.isCompleted) cancelada = true
            observador.cancelar()
            tarefa.cancel()
        }
    }

    suspend fun aguardarRecuperacao() = pronta.await()

    private suspend fun podeAvancar(): Boolean {
        if (pausarFila || !apresentacao.aceito.value) return false
        bloqueioAtual()?.let {
            revalidar()
            diagnostico.registrar("fila", "downloads bloqueados (${it.name}); fila pausada")
            return false
        }
        if (synchronized(this) { falha.value != null && !gravar(dados.value) }) return false
        if (withContext(Dispatchers.IO) { motor.aguardarProcessos() }) return true
        falha.value = "Um processamento anterior não terminou. Feche e abra o MediaFlow para continuar a fila."
        diagnostico.registrar("fila", "FFmpeg remanescente; fila pausada")
        return false
    }

    /**
     * Só este coordenador admite e encerra tarefas. Enquanto houver espaço, as
     * transferências correm lado a lado ([LimiteSimultaneo], [LimitePorOrigem]).
     */
    suspend fun executarFila() = sessao.withLock {
        if (!apresentacao.aceito.value) return@withLock
        pronta.await()
        // Se foi a fila que parou (pasta sem acesso, pausa), nada se perde: tudo volta para ela.
        var parou = false
        supervisorScope {
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val terminadas = synchronized(this@Biblioteca) { emCurso.values.filter { it.tarefa.isCompleted } }
                    // Todas são encerradas, mesmo que uma delas mande parar.
                    if (terminadas.map { finalizar(it) }.contains(false)) break
                    val vazia = synchronized(this@Biblioteca) { emCurso.isEmpty() }
                    val naFila = dados.value.filter { it.estado == Estado.Pendente }
                    if (vazia && naFila.isEmpty()) break
                    // Sem poder admitir, o que já está em andamento ainda termina.
                    if (naFila.isNotEmpty() || terminadas.isNotEmpty()) {
                        if (podeAvancar()) while (iniciar(this)) Unit
                        else if (vazia || terminadas.isNotEmpty()) break
                    }
                    val (tarefas, falta) = synchronized(this@Biblioteca) {
                        emCurso.values.map { it.tarefa } to esperas.falta(naFila.mapTo(HashSet(), ::origemNaFila))
                    }
                    if (tarefas.isEmpty() && falta == null) break
                    select<Unit> {
                        tarefas.forEach { tarefa -> tarefa.onJoin {} }
                        sinal.onReceive {}
                        if (falta != null) onTimeout(falta) {}
                    }
                }
                parou = true
            } finally {
                withContext(NonCancellable) {
                    synchronized(this@Biblioteca) { if (parou) emCurso.values.forEach { it.devolver = true } }
                    interromper()
                    val restantes = synchronized(this@Biblioteca) { emCurso.values.toList() }
                    restantes.forEach {
                        it.tarefa.join()
                        finalizar(it)
                    }
                }
            }
        }
    }

    /** Começa a próxima tarefa que couber; devolve se alguma começou. */
    @Synchronized
    private fun iniciar(escopoFila: CoroutineScope): Boolean {
        escopoFila.ensureActive()
        if (pausarFila) return false
        val atual = esperas.escolher(dados.value, emCurso.keys, emCurso.values.map { it.origem }) ?: return false
        if (emCurso.isNotEmpty() && (semFolga || !cabeMaisUma(trabalhos.usableSpace, emCurso.values.map { reservaDe(it.total, it.recebido) }))) return false
        val lista = dados.value.map {
            if (it.id == atual.id) it.copy(estado = Estado.Preparando, erro = "", transferencia = Transferencia()) else it
        }
        if (!gravar(lista)) return false
        dados.value = lista
        val execucao = Execucao(atual.id, origemNaFila(atual))
        val medida = MedidaTransferencia(atual.id)
        execucao.observador = ObservadorTransferencia { recebido, total, estimado ->
            execucao.recebido = recebido
            execucao.total = total
            if (sobrou(execucao)) {
                semFolga = true
                execucao.devolver = true
                execucao.cancelar()
            } else medida.informar(recebido, total, estimado)
        }
        val entrada = entradaNaFila.remove(atual.id)
        execucao.tarefa = escopoFila.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
            entrada?.let { diagnostico.registrar("fila", "espera_fila_ms=${SystemClock.elapsedRealtime() - it}") }
            transferir(atual, execucao).also { execucao.publicada = it }
        }
        emCurso[atual.id] = execucao
        execucao.tarefa.start()
        return true
    }

    /** O espaço acabou para todas: quem cede é a que começou depois. */
    @Synchronized
    private fun sobrou(execucao: Execucao): Boolean = emCurso.size > 1 && !execucao.devolver &&
        emCurso.values.lastOrNull { !it.devolver } === execucao &&
        !cabeORestante(trabalhos.usableSpace, emCurso.values.filterNot { it.devolver }.map { it.restante })

    // Chamado somente depois do join, inclusive quando o serviço foi destruído.
    private suspend fun finalizar(execucao: Execucao): Boolean {
        val id = execucao.id
        try {
            concluir(execucao.tarefa.await())
            synchronized(this) { esperas.funcionou(id, execucao.origem) }
        } catch (erro: CancellationException) {
            val publicada = execucao.publicada
            if (publicada != null) concluir(publicada)
            else encerrarCancelada(execucao)
        } catch (adiada: PublicacaoAdiada) {
            diagnostico.registrar("tarefa ${id.take(8)}", "destino bloqueado; saída guardada para publicar depois")
            atualizar(id) {
                it.copy(
                    estado = Estado.Pendente, erro = adiada.message.orEmpty(), pendente = adiada.nome,
                    documento = "", arquivo = "", transferencia = Transferencia(),
                )
            }
            apagarInteiro(id)
            revalidar()
            return false
        } catch (erro: Exception) {
            diagnostico.registrar("tarefa ${id.take(8)}", erro)
            if (execucao.cancelada) encerrarCancelada(execucao) else falhou(execucao, erro)
        } finally {
            synchronized(this) {
                emCurso.remove(id)
                if (!execucao.devolver) semFolga = false
            }
        }
        return true
    }

    /** Queda de rede e limite da plataforma voltam para a fila com hora marcada; o resto é falha. */
    @Synchronized
    private fun falhou(execucao: Execucao, erro: Exception) {
        val mensagem = mensagemDeFalha(erro)
        val motivo = motivoTemporario(erro)
        when (val decisao = motivo?.let { esperas.falhou(execucao.id, execucao.origem, it) }) {
            is Esperas.Decisao.Esperar -> {
                diagnostico.registrar("fila", "${motivo.name}: nova tentativa em ${decisao.ms / 1_000} s")
                val aviso = avisoDeEspera(Origem.porId(execucao.origem)?.nome, motivo, decisao.ms)
                atualizar(execucao.id) { it.copy(estado = Estado.Pendente, erro = aviso, transferencia = Transferencia()) }
            }
            // Repetir com as outras só somaria a mesma falha.
            Esperas.Decisao.DesistirDaOrigem -> confirmarFalha(mensagem) { it.id == execucao.id || (it.estado == Estado.Pendente && origemNaFila(it) == execucao.origem && it.pendente.isBlank() && it.fonte.isBlank()) }
            else -> confirmarFalha(mensagem) { it.id == execucao.id }
        }
    }

    private fun confirmarFalha(mensagem: String, quais: (Midia) -> Boolean) {
        dados.update { lista -> lista.map { if (quais(it)) it.copy(estado = Estado.Falhou, erro = mensagem, transferencia = Transferencia()) else it } }
        entradaNaFila.keys.retainAll(dados.value.filter { it.estado == Estado.Pendente }.mapTo(HashSet()) { it.id })
        gravar(dados.value)
    }

    @Synchronized
    private fun encerrarCancelada(execucao: Execucao) {
        val id = execucao.id
        val cancelada = dados.value.firstOrNull { it.id == id }?.estado == Estado.Cancelando
        val estado = when {
            cancelada -> Estado.Cancelado
            execucao.devolver -> Estado.Pendente
            else -> Estado.Interrompido
        }
        atualizar(id) {
            it.copy(
                estado = estado, transferencia = Transferencia(),
                erro = if (estado == Estado.Interrompido) "A transferência foi interrompida pelo Android." else "",
            )
        }
        if (cancelada) apagarInteiro(id)
    }

    private fun concluir(pronta: Midia) {
        val guardada = dados.value.firstOrNull { it.id == pronta.id }?.pendente.orEmpty()
        if (atualizar(pronta.id) { pronta }) {
            if (guardada.isNotBlank()) File(pendentes, guardada).delete()
            apagarInteiro(pronta.id)
            liberarDocumento(pronta)
        }
    }

    /**
     * Produz a saída em `trabalhos/<id>`, valida, e só então publica na pasta de
     * downloads (ver [publicar]). Uma saída guardada em `pendentes/` por falta de
     * acesso à pasta é publicada sem baixar de novo. Depois do início da
     * publicação não há mais pontos de cancelamento. Se o app for encerrado
     * antes de o registro ser gravado, a reconciliação da próxima abertura
     * encontra o arquivo (pasta padrão) ou confere o documento pelo SHA-256.
     */
    private suspend fun transferir(midia: Midia, execucao: Execucao): Midia =
        diagnostico.medirOperacao(OperacaoMedida.Download, Origem.porId(midia.plataforma)) { medicao ->
            transferirMedido(midia, execucao, medicao)
        }

    private suspend fun transferirMedido(midia: Midia, execucao: Execucao, medicao: MedicaoDesempenho): Midia {
        var naVez = false
        suspend fun esperarVez() { if (!naVez) { processamento.lock(); naVez = true } }
        try {
            // Reconciliar e reaproveitar um arquivo já baixado também é trabalho local.
            if (midia.externa || midia.pendente.isNotBlank() || midia.fonte.isNotBlank()) esperarVez()
            return produzir(midia, execucao, medicao, ::esperarVez)
        } finally {
            if (naVez) processamento.unlock()
        }
    }

    private suspend fun produzir(midia: Midia, execucao: Execucao, medicao: MedicaoDesempenho, esperarVez: suspend () -> Unit): Midia {
        val midia = if (midia.externa) {
            val conferida = conferirPublicacao(midia)
            if (conferida.estado == Estado.Disponivel) return conferida
            if (conferida.externa) throw ErroMidia(conferida.erro)
            if (!atualizar(midia.id) { conferida.copy(estado = it.estado) }) {
                throw IOException("Não foi possível registrar a publicação interrompida")
            }
            currentCoroutineContext().ensureActive()
            conferida
        } else midia
        val trabalho = File(trabalhos, midia.id).apply { deleteRecursively(); mkdirs() }
        val saida = File(trabalho, "saida")
        val observador = execucao.observador
        suspend fun processar() {
            val inicio = SystemClock.elapsedRealtime()
            esperarVez()
            currentCoroutineContext().ensureActive()
            diagnostico.registrar("fila", "espera_processamento_ms=${SystemClock.elapsedRealtime() - inicio}")
            atualizar(midia.id, persistir = false) {
                if (it.estado == Estado.Cancelando) it
                else it.copy(estado = Estado.Processando, transferencia = Transferencia())
            }
        }
        var produzido: Produzido? = null
        try {
            val guardada = midia.pendente.takeIf { it.isNotBlank() }?.let { File(pendentes, it) }?.takeIf { it.isFile }
            // Download inteiro guardado de uma tentativa anterior (app ou aparelho desligado no recorte): não baixa de novo.
            val inteiro = midia.fonte.takeIf { it.isNotBlank() && guardada == null }?.let { File(pendentes, it) }?.takeIf { it.isFile }
            val esperadoDaOrigem = when (midia.formato) {
                "mp3" -> Esperado.Audio
                "m4a" -> Esperado.M4a
                else -> Esperado.VideoComAudio
            }
            val (fonte, formato, esperado) = when {
                guardada != null -> Triple(guardada, midia.formato, Esperado.Qualquer)
                inteiro != null -> Triple(inteiro, midia.formato, esperadoDaOrigem)
                midia.opcao == "" || midia.opcao == "original" ->
                    Triple(saida, medicao.medir(EtapaMedida.TransferenciaDireta) {
                        copiar(midia, Uri.parse(midia.origem), saida, observador)
                    }, Esperado.Qualquer)
                else -> {
                    produzido = motor.transferir(midia, trabalho, saida, observador, diagnostico, medicao) { processar() }
                    Triple(saida, midia.formato, esperadoDaOrigem)
                }
            }
            currentCoroutineContext().ensureActive()
            if (produzido == null) processar()
            // Sem plano de alta resolução ou VP9, o MP4 continua restrito a H.264 e AAC.
            val semAudio = produzido?.semAudio ?: midia.semAudio
            val altaResolucao = produzido?.altaResolucao
            val somenteAudio = medicao.medir(EtapaMedida.Validacao) {
                validarMidia(
                    fonte, esperado, altaResolucao = altaResolucao,
                    exigirMp4H264 = produzido != null && formato == "mp4" && altaResolucao == null,
                    semAudio = semAudio,
                )
            }
            val opcaoEfetiva = produzido?.opcao ?: midia.opcaoEfetiva
            // Trecho: o arquivo inteiro já está conferido; só o recorte, também conferido, é publicado.
            val trecho = midia.trecho?.takeIf { guardada == null }
            val final = if (trecho == null) fonte else {
                medicao.medir(EtapaMedida.Recorte) {
                    recortarTrecho(midia.copy(semAudio = semAudio, opcaoEfetiva = opcaoEfetiva), trecho, fonte, formato, trabalho, esperado)
                }
            }
            val duracao = medicao.medir(EtapaMedida.Metadados) {
                capas.criar(midia.copy(audio = somenteAudio), final)
                // Num trecho, os tempos da letra e da legenda não valem mais.
                val letra = if (somenteAudio && trecho == null) produzido?.legendas?.firstOrNull()?.let { (_, texto) -> lerLetra(texto) } else null
                if (letra != null) try { letras.guardar(midia.id, letra.escrever()) } catch (erro: IOException) { diagnostico.registrar("letra", erro) }
                // O MP3 convertido aqui sai com nome, artista e capa para qualquer player. Um arquivo original não é alterado.
                if (formato == "mp3" && midia.opcao == "mp3" && guardada == null) {
                    try {
                        etiquetarMp3(final, Etiquetas(midia.titulo, midia.autor, midia.grupoTitulo, midia.posicao, capas.paraEtiqueta(midia.id), letra?.texto.orEmpty()))
                    } catch (erro: IOException) {
                        diagnostico.registrar("etiquetas", erro)
                    }
                }
                lerDuracao(final)
            }.takeIf { it > 0 } ?: trecho?.duracao ?: midia.duracao
            // Sem espaço para ela, o vídeo continua valendo.
            if (trecho == null && !somenteAudio) produzido?.legendas?.forEach { (idioma, texto) ->
                try { legendas.guardar(midia.id, idioma, texto) } catch (erro: IOException) { diagnostico.registrar("legenda", erro) }
            }
            currentCoroutineContext().ensureActive()
            val pronta = midia.copy(
                estado = Estado.Disponivel, formato = formato, audio = somenteAudio,
                duracao = duracao, concluido = System.currentTimeMillis(), erro = "", transferencia = Transferencia(),
                opcaoEfetiva = opcaoEfetiva, semAudio = semAudio, pendente = "", fonte = "",
            )
            return withContext(NonCancellable) {
                medicao.medir(EtapaMedida.Publicacao) {
                    publicar(pronta, final)
                }
            }
        } finally {
            // Um processo remanescente pode continuar usando as trilhas até a próxima abertura.
            if (motor.aguardarProcessos(0)) trabalho.deleteRecursively()
        }
    }

    /**
     * Recorta o trecho do download inteiro e devolve o recorte, conferido.
     *
     * Antes de recortar, o inteiro vai para `pendentes/` e o registro passa a
     * apontar para ele: se o app ou o aparelho desligar no meio, a próxima
     * abertura retoma o recorte sem baixar de novo. Falhas que uma nova
     * tentativa resolve (falta de espaço) mantêm o inteiro; as que não
     * resolvem (trecho fora da mídia, recorte inválido) o apagam na hora.
     */
    private suspend fun recortarTrecho(
        midia: Midia, trecho: Trecho, inteiro: File, formato: String, trabalho: File, esperado: Esperado,
    ): File {
        val nome = "${midia.id}$SufixoInteiro$formato"
        val guardado = File(pendentes, nome)
        if (inteiro != guardado) {
            guardado.delete()
            if (!inteiro.renameTo(guardado)) throw IOException("Não foi possível guardar o download para o recorte")
        }
        // Gravado antes do recorte; sem a gravação, o inteiro sobra em pendentes/ e é apagado na próxima abertura.
        atualizar(midia.id) {
            if (it.estado == Estado.Cancelando) it.copy(fonte = nome)
            else it.copy(fonte = nome, semAudio = midia.semAudio, opcaoEfetiva = midia.opcaoEfetiva, estado = Estado.Processando, transferencia = Transferencia())
        }
        currentCoroutineContext().ensureActive()
        try {
            val realMs = duracaoMs(guardado)
            val plano = planejarRecorte(trecho, realMs)
            if (trabalho.usableSpace < espacoParaRecorte(guardado.length(), realMs, plano)) throw SemEspacoLocal()
            val recorte = File(trabalho, "trecho")
            motor.recortar(guardado, recorte, plano, formato, trabalho, diagnostico)
            currentCoroutineContext().ensureActive()
            val video = formato == "mp4"
            try {
                // O codec vem do inteiro já conferido: vale também ao retomar o recorte em outra abertura.
                val vp9 = if (video) planoVp9(lerTrilhas(guardado)) else null
                validarMidia(recorte, esperado, exigirMp4H264 = video && vp9 == null, semAudio = midia.semAudio, altaResolucao = vp9)
            } catch (erro: ErroMidia) {
                throw ErroMidia("O trecho recortado não passou na conferência do arquivo.")
            }
            val obtido = duracaoMs(recorte)
            if (!recorteConfere(plano, obtido, video)) {
                diagnostico.registrar("recorte ${midia.id.take(8)}", "duração ${obtido} ms; esperado ${plano.duracaoMs} ms")
                throw ErroMidia("O trecho recortado não ficou com a duração esperada.")
            }
            return recorte
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: SemEspacoLocal) {
            throw erro
        } catch (erro: Exception) {
            // Tentar de novo não mudaria o resultado: o inteiro sai agora, sem nada para o usuário limpar.
            apagarInteiro(midia.id)
            throw erro
        }
    }

    /** Apaga o download inteiro guardado para o recorte e tira a referência do registro. */
    private fun apagarInteiro(id: String) {
        val registrado = dados.value.firstOrNull { it.id == id }?.fonte.orEmpty()
        if (registrado.isNotBlank()) atualizar(id) { it.copy(fonte = "") }
        pendentes.listFiles { arquivo -> arquivo.name.startsWith("$id$SufixoInteiro") }?.forEach { it.delete() }
    }

    /**
     * Grava o arquivo validado na pasta de downloads configurada.
     * - Pasta padrão: `rename` dentro do armazenamento do app, sem sobrescrever.
     * - Pasta escolhida: o documento é criado e registrado (com o SHA-256 da
     *   origem) antes de qualquer byte ser copiado, e só vale depois de relido e
     *   conferido. Sem acesso à pasta, a saída vai para `pendentes/` e a tarefa
     *   espera ([PublicacaoAdiada]); nada volta sozinho para a pasta padrão.
     */
    private fun publicar(pronta: Midia, fonte: File): Midia {
        val previa = fonte.inputStream().use(::hashDe)
        // A autorização pode ter sido retirada ou revogada durante o download.
        if (bloqueioAtual() != null) throw adiar(pronta, fonte)
        when (val destino = destinoConfigurado()) {
            Destino.Padrao -> {
                val final = destinoLivre(pronta.id, pronta.formato)
                if (!fonte.renameTo(final)) throw IOException("Falha ao publicar o arquivo local")
                return pronta.copy(arquivo = final.name, documento = "", tamanho = final.length(), sha256 = previa.sha256)
            }
            Destino.Projeto, is Destino.Pasta -> {
                if (bloqueioDe(destino, acessoDe(destino), true) != null) throw adiar(pronta, fonte)
                val guardada = guardarSaida(pronta, fonte)
                java.io.FileOutputStream(guardada, true).use { it.fd.sync() }
                sincronizarDiretorio(pendentes)
                if (!atualizar(pronta.id) {
                    it.copy(pendente = guardada.name, formato = pronta.formato, audio = pronta.audio,
                        duracao = pronta.duracao, opcaoEfetiva = pronta.opcaoEfetiva, semAudio = pronta.semAudio)
                }) throw IOException("Não foi possível registrar a saída validada")
                try {
                    val (local, copia) = transferirVerificando(
                        { guardada.inputStream() }, armazemDe(destino),
                        pronta.nomeArquivo, mimeDe(pronta.formato, pronta.audio), previa.sha256,
                        aoDesfazer = { local, apagado ->
                            if (apagado) atualizar(pronta.id) {
                                if (it.documento == local.documento) it.copy(arquivo = "", documento = "", sha256 = "") else it
                            }
                        },
                        aoCriar = { local ->
                            val registrado = atualizar(pronta.id) {
                                it.copy(arquivo = local.nome, documento = local.documento, sha256 = previa.sha256, tamanho = previa.bytes)
                            }
                            if (!registrado) throw IOException("Não foi possível registrar o documento criado")
                        },
                    )
                    return pronta.copy(arquivo = local.nome, documento = local.documento, tamanho = copia.bytes, sha256 = copia.sha256)
                } catch (erro: Exception) {
                    // O documento pode continuar existindo se a exclusão falhou. Não perca seu vínculo.
                    if (bloqueioDe(destino, acessoDe(destino), true) != null &&
                        dados.value.none { it.id == pronta.id && it.externa }) throw adiar(pronta, guardada)
                    throw erro
                }
            }
        }
    }

    /** Guarda a saída validada em `pendentes/` para publicar quando a pasta voltar. */
    private fun adiar(midia: Midia, fonte: File): PublicacaoAdiada = PublicacaoAdiada(guardarSaida(midia, fonte).name)

    private fun guardarSaida(midia: Midia, fonte: File): File {
        val guardada = File(pendentes, "${midia.id}.${midia.formato}")
        if (fonte != guardada && !fonte.renameTo(guardada)) throw IOException("Não foi possível guardar o arquivo baixado")
        return guardada
    }

    /** Nunca sobrescreve um arquivo existente da biblioteca. */
    private fun destinoLivre(id: String, formato: String): File =
        generateSequence(0) { it + 1 }
            .map { File(pastaInterna, if (it == 0) "$id.$formato" else "$id-$it.$formato") }
            .first { !it.exists() }

    private suspend fun copiar(
        midia: Midia, uri: Uri, saida: File, observador: ObservadorTransferencia,
    ): String {
        // Tarefas de importação criadas antes da 0.5.0 (a importação saiu do app).
        if (uri.scheme == "content") {
            val formato = extensao(resolver.getType(uri), midia.titulo)
            val descritor = resolver.openAssetFileDescriptor(uri, "r") ?: throw ErroMidia("O arquivo original está indisponível.")
            descritor.use { it.createInputStream().use { entrada -> gravar(entrada, saida, it.length, observador) } }
            return formato
        }
        val endereco = enderecoHttps(midia.origem)
        val chamada = clienteTransferencia.newCall(pedidoHttps(endereco))
        observador.acompanhar(chamada)
        try {
            currentCoroutineContext().ensureActive()
            chamada.execute().use {
                if (it.code != 200) {
                    diagnostico.registrar("transferência", "HTTP ${it.code} em ${it.request.url.host}")
                    throw ErroMidia("O endereço não disponibilizou o arquivo.")
                }
                val formato = extensao(it.header("Content-Type"), midia.titulo)
                val corpo = it.body ?: throw ErroMidia("O endereço não disponibilizou o arquivo.")
                corpo.byteStream().use { entrada -> gravar(entrada, saida, corpo.contentLength(), observador) }
                return formato
            }
        } catch (erro: IOException) {
            currentCoroutineContext().ensureActive()
            if (observador.cancelado()) throw CancellationException("Transferência cancelada")
            throw if (erro is ErroMidia) erro else falhaDeRede(erro, endereco.host, diagnostico)
        } finally {
            observador.liberar(chamada)
        }
    }

    private suspend fun gravar(
        entrada: InputStream, saida: File, total: Long, observador: ObservadorTransferencia,
    ) {
        if (total > 0 && espacoDisponivel() < total) throw ErroMidia(SemEspaco)
        var recebido = 0L
        var ultimo = 0L
        saida.outputStream().buffered().use {
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val bytes = entrada.read(buffer)
                if (bytes < 0) break
                it.write(buffer, 0, bytes)
                recebido += bytes
                val agora = SystemClock.elapsedRealtime()
                if (agora - ultimo >= 200) {
                    observador.informar(recebido, total, false)
                    ultimo = agora
                }
            }
        }
        if (recebido == 0L) throw ErroMidia("O arquivo recebido está vazio.")
        if (total > 0 && recebido != total) throw ErroMidia("O arquivo recebido está incompleto.")
    }

    private fun liberarDocumento(midia: Midia) {
        val uri = Uri.parse(midia.origem)
        if (uri.scheme != "content") return
        val outraPrecisa = dados.value.any {
            it.id != midia.id && it.origem == midia.origem && it.estado != Estado.Disponivel
        }
        if (!outraPrecisa) runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private inner class MedidaTransferencia(private val id: String) {
        private val inicio = SystemClock.elapsedRealtime()
        private var marca = inicio
        private var anterior = 0L
        private var taxa = 0L

        fun informar(recebido: Long, total: Long, estimado: Boolean) {
            val agora = SystemClock.elapsedRealtime()
            val intervalo = agora - marca
            if (agora - inicio >= 300 && intervalo > 0 && recebido >= anterior) {
                val amostra = (recebido - anterior) * 1_000 / intervalo
                taxa = if (taxa == 0L) amostra else (taxa * 3 + amostra) / 4
            }
            marca = agora
            anterior = recebido
            atualizar(id, persistir = false) {
                if (!it.estado.ativo || it.estado == Estado.Cancelando) it
                else it.copy(estado = Estado.Baixando, transferencia = Transferencia(recebido, total, taxa, estimado))
            }
        }
    }

    /** Aplica a mudança e, se [persistir], grava; devolve se a gravação deu certo. */
    @Synchronized
    private fun atualizar(id: String, persistir: Boolean = true, mudar: (Midia) -> Midia): Boolean {
        dados.update { lista -> lista.map { if (it.id == id) mudar(it) else it } }
        if (persistir) {
            if (dados.value.any { it.id == id && it.estado == Estado.Pendente }) {
                entradaNaFila.getOrPut(id) { SystemClock.elapsedRealtime() }
            } else entradaNaFila.remove(id)
        }
        return !persistir || gravar(dados.value)
    }

    /**
     * Ação do usuário: grava a lista resultante e só depois a aplica ao estado.
     * Se a gravação falhar, nada muda na tela e o motivo sobe como [ErroMidia].
     */
    @Synchronized
    private fun confirmar(mudar: (List<Midia>) -> List<Midia>) {
        val lista = mudar(dados.value)
        if (!gravar(lista)) {
            throw ErroMidia("Não foi possível gravar a biblioteca. Confira o espaço disponível e tente novamente.")
        }
        val pendentes = lista.filter { it.estado == Estado.Pendente }.mapTo(mutableSetOf()) { it.id }
        entradaNaFila.keys.retainAll(pendentes)
        val agora = SystemClock.elapsedRealtime()
        pendentes.forEach { entradaNaFila.getOrPut(it) { agora } }
        dados.value = lista
    }

    /** Lê os registros e reconcilia com os arquivos. Chamado uma vez, antes de qualquer tarefa. */
    private fun carregar(): List<Midia> {
        val lida = when (val leitura = registros.ler()) {
            is Registros.Leitura.Lida -> leitura
            Registros.Leitura.Ausente -> lerPreferencias()
            is Registros.Leitura.Ilegivel -> {
                val isolado = registros.isolar(System.currentTimeMillis().toString())
                if (isolado == null) gravacaoBloqueada = true
                diagnostico.registrar(
                    "registros",
                    "registros ilegíveis (${leitura.causa}); " +
                        (isolado?.let { "preservados em ${it.name}" } ?: "gravação suspensa nesta sessão"),
                )
                gravarAoAbrir = true
                Registros.Leitura.Lida(emptyList(), emptyList())
            }
        }
        preservados = lida.preservados
        organizacaoInterna.value = lida.organizacao
        if (lida.preservados.isNotEmpty()) diagnostico.registrar("registros", "${lida.preservados.size} registro(s) inválido(s) preservado(s)")

        val arquivos = pastaInterna.listFiles()?.filter { it.isFile }?.map { ArquivoLocal(it.name, it.length(), it.lastModified()) }
        val resultado = reconciliar(lida.midias, arquivos, miniaturas.list()?.toList())
        resultado.miniaturasDescartaveis.forEach { File(miniaturas, it).delete() }
        trabalhos.listFiles()?.forEach { it.deleteRecursively() }
        resultado.eventos.forEach { diagnostico.registrar("recuperação", it) }
        if (resultado.ignorados.isNotEmpty()) {
            diagnostico.registrar("recuperação", "arquivos mantidos sem registro: ${resultado.ignorados.joinToString()}")
        }
        gravarAoAbrir = gravarAoAbrir || migrarPreferencias || resultado.alterada
        return resultado.midias.map { if (it.id in resultado.recuperadas) validarRecuperada(it) else it }
    }

    /**
     * Um arquivo recuperado só volta para a biblioteca se o Android o reconhecer
     * como mídia. Caso contrário o arquivo fica onde está, marcado como falha,
     * até o usuário decidir excluí-lo.
     */
    private fun validarRecuperada(midia: Midia): Midia = try {
        val local = arquivo(midia)
        val audio = validarMidia(local, Esperado.Qualquer)
        val copia = local.inputStream().use(::hashDe)
        if (midia.sha256.isNotBlank() && midia.sha256 != copia.sha256)
            throw ErroMidia("O conteúdo do arquivo não confere com o registro anterior.")
        midia.copy(audio = audio, tamanho = copia.bytes, sha256 = copia.sha256)
    } catch (erro: Exception) {
        diagnostico.registrar("recuperação", "${midia.arquivo}: ${erro.message}")
        midia.copy(estado = Estado.Falhou, erro = ArquivoNaoConfirmado)
    }

    /** Até a versão 0.3.0 os registros ficavam em SharedPreferences. */
    private fun lerPreferencias(): Registros.Leitura.Lida {
        val antigo = preferencias.getString("midias", null) ?: return Registros.Leitura.Lida(emptyList(), emptyList())
        migrarPreferencias = true
        return when (val leitura = decodificarListaLegada(antigo)) {
            is Registros.Leitura.Lida -> leitura
            else -> {
                legadoPreservado = runCatching {
                    gravarAtomicamente(legadoIlegivel, antigo.toByteArray())
                    legadoIlegivel.readText() == antigo
                }.getOrDefault(false)
                diagnostico.registrar(
                    "registros",
                    if (legadoPreservado) "lista da versão 0.3.0 ilegível; cópia em ${legadoIlegivel.name}"
                    else "lista da versão 0.3.0 ilegível e sem cópia; mantida nas preferências",
                )
                Registros.Leitura.Lida(emptyList(), emptyList())
            }
        }
    }

    /**
     * Grava os registros de forma síncrona e devolve se deu certo. A falha fica
     * visível em [falhaGravacao] e no diagnóstico. Só as mudanças de estado
     * passam por aqui; o progresso da transferência fica apenas em memória.
     */
    @Synchronized
    private fun gravar(lista: List<Midia>, novaOrganizacao: OrganizacaoBiblioteca? = null): Boolean {
        if (gravacaoBloqueada) return false
        val organizacaoLimpa = (novaOrganizacao ?: organizacaoInterna.value).limpar(lista)
        try {
            registros.gravar(lista, preservados, organizacaoLimpa)
        } catch (erro: IOException) {
            diagnostico.registrar("registros", erro)
            falha.value = "As últimas alterações não foram gravadas (${mensagemDeFalha(erro)}). A fila fica pausada até a gravação voltar a funcionar."
            return false
        }
        organizacaoInterna.value = organizacaoLimpa
        falha.value = null
        if (migrarPreferencias) removerLegado(lista.size)
        return true
    }

    /** A lista da 0.3.0 só sai das preferências depois que o arquivo novo é relido com o mesmo conteúdo. */
    private fun removerLegado(esperados: Int) {
        val relida = registros.ler() as? Registros.Leitura.Lida ?: return
        if (relida.midias.size != esperados || !legadoPreservado) return
        if (preferencias.edit().remove("midias").commit()) migrarPreferencias = false
    }
}
