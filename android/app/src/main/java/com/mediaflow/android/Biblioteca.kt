package com.mediaflow.android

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
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MediaFlowApp : Application(), SingletonImageLoader.Factory {
    internal val biblioteca by lazy { Biblioteca(this) }
    internal val sessoes = Sessoes()

    override fun onCreate() {
        super.onCreate()
        criarCanalDownloads(this)
        registerActivityLifecycleCallbacks(sessoes)
    }

    // Miniaturas pelo mesmo cliente dos links diretos: só IPs públicos.
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { clienteHttp })) }
            .build()
}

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
) {
    private val pastaInterna = File(raiz, "midia").apply { mkdirs() }
    private val miniaturas = File(raiz, "miniaturas").apply { mkdirs() }
    private val trabalhos = File(raiz, "trabalhos").apply { mkdirs() }
    private val pendentes = File(raiz, "pendentes").apply { mkdirs() }
    private val diarioMigracao = DiarioMigracao(File(raiz, "migracao.json"))
    private val armazemInterno = ArmazemInterno(pastaInterna)
    private val registros = Registros(File(raiz, "registros.json"))
    private val legadoIlegivel = File(raiz, "registros-0.3.ilegivel.json")
    val diagnostico = Diagnostico(File(raiz, "diagnostico"))
    private val resolver = app.contentResolver

    private var preservados = emptyList<String>()
    private var migrarPreferencias = false
    /** A cópia do texto legado ilegível foi gravada e conferida; só então a chave antiga pode sair. */
    private var legadoPreservado = true
    private var gravacaoBloqueada = false
    private var gravarAoAbrir = false
    private val falha = MutableStateFlow<String?>(null)
    /** Motivo da última gravação que falhou, ou `null` quando tudo está gravado. */
    val falhaGravacao = falha.asStateFlow()
    private val dados = MutableStateFlow(carregar())
    val midias = dados.asStateFlow()
    private val tema = MutableStateFlow(
        Aparencia.entries.firstOrNull { it.name == preferencias.getString("tema", null) } ?: Aparencia.Sistema
    )
    val aparencia = tema.asStateFlow()
    private val sessao = Mutex()
    private var tarefa: Job? = null
    private var observador: ObservadorTransferencia? = null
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
            } finally {
                conferida.value = true
                pronta.complete(Unit)
            }
        }
    }

    private fun exigirSemMigracao() {
        if (progressoMigracao.value != null) throw ErroMidia("Aguarde a transferência da biblioteca para a nova pasta terminar.")
    }

    /** O que mudar para [novo] implica: arquivos a transferir e o tamanho conhecido. */
    suspend fun planejarMudanca(novo: Destino): PlanoMigracao = withContext(Dispatchers.IO) {
        val destino = armazemDe(novo)
        val itens = dados.value.filter { it.estado == Estado.Disponivel && !destino.contem(it.local) }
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
            return null
        }
        pausarFila = true
        try {
            return sessao.withLock {
                withContext(Dispatchers.IO) {
                    val destino = armazemDe(novo)
                    val itens = dados.value.filter { it.estado == Estado.Disponivel && acessivel(it) && !destino.contem(it.local) }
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
    private fun liberarArvoresSemUso() {
        val emUso = dados.value.filter { it.externa }.mapNotNullTo(mutableSetOf()) { arvoreDoDocumento(Uri.parse(it.documento)) }
        (destinoConfigurado() as? Destino.Pasta)?.let { emUso += it.arvore }
        migracaoAnterior.value?.destino?.takeIf { it.isNotBlank() }?.let { emUso += Uri.parse(it) }
        resolver.persistedUriPermissions.filter { it.isWritePermission && DocumentsContract.isTreeUri(it.uri) && it.uri !in emUso }
            .forEach { liberarArvore(app, it.uri) }
    }

    /** Pasta escolhida em Configurações, ou a pasta do MediaFlow (Download/MediaFlow), que é a padrão. */
    fun destinoConfigurado(): Destino =
        preferencias.getString("pasta_downloads", null)?.let { Destino.Pasta(Uri.parse(it)) } ?: Destino.Projeto

    private fun acessoDe(destino: Destino): Acesso = when (destino) {
        Destino.Projeto -> acessoAoProjeto()
        Destino.Padrao -> Acesso.AguardandoAutorizacao
        is Destino.Pasta -> acessoDaPasta(destino.arvore)
    }

    private val armazemProjeto by lazy { ArmazemProjeto(resolver) }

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
        dados.value.count { it.estado == Estado.Disponivel && acessivel(it) && !destino.contem(it.local) }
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
                else arvoreDoDocumento(Uri.parse(midia.documento))?.let { arvore -> acessos.getOrPut(arvore) { acessoDaPasta(arvore) } } ?: Acesso.Indisponivel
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
        dados.value.filter { it.externa && it.estado != Estado.Disponivel && it.sha256.isNotBlank() }.forEach { midia ->
            val armazem = armazemDe(midia.local)
            val lida = runCatching { armazem?.ler(midia.local)?.use(::hashDe) }.getOrNull()
            val resultado = when {
                lida != null && lida.sha256 == midia.sha256 -> midia.copy(
                    estado = Estado.Disponivel, erro = "", tamanho = lida.bytes,
                    concluido = midia.concluido.takeIf { it > 0 } ?: System.currentTimeMillis(),
                )
                lida != null -> {
                    runCatching { armazem?.apagar(midia.local) }
                    midia.copy(documento = "", arquivo = "", sha256 = "", erro = "A cópia para a pasta de downloads foi interrompida. Tente novamente.")
                }
                else -> midia.copy(erro = "A publicação na pasta de downloads não pôde ser conferida porque a pasta está inacessível.")
            }
            diagnostico.registrar("recuperação", "${midia.id.take(8)}: publicação externa ${if (resultado.estado == Estado.Disponivel) "confirmada" else "não confirmada"}")
            atualizar(midia.id) { resultado }
        }
        migracaoAnterior.value = recuperarMigracao(diarioMigracao, { id -> dados.value.firstOrNull { it.id == id }?.local }, ::armazemDe)
            ?.also { diagnostico.registrar("migração", "transferência de pasta interrompida; ${it.itens.count { i -> i.passo != DiarioMigracao.Passo.Copiando }} de ${it.total} concluídos") }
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
    private val semMiniatura = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Vídeos sem imagem nenhuma (nem a extraída no download, nem o endereço da
     * origem) ganham um quadro do próprio arquivo, uma vez. Falhas não são
     * repetidas nesta sessão do app.
     */
    fun gerarMiniaturasFaltantes() {
        escopo.launch {
            val faltando = dados.value.filter { !it.audio && acessivel(it) && imagem(it) == null && it.id !in semMiniatura }
            faltando.forEach { midia ->
                semMiniatura += midia.id
                val destino = miniatura(midia)
                val leitor = android.media.MediaMetadataRetriever()
                try {
                    leitor.setDataSource(app, uriReproducao(midia))
                    val duracao = leitor.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    val instante = (duracao * 100).coerceAtMost(5_000_000)
                    val quadro = if (android.os.Build.VERSION.SDK_INT >= 27) {
                        leitor.getScaledFrameAtTime(instante, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 448, 252)
                    } else leitor.getFrameAtTime(instante, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (quadro != null) {
                        val temporario = File(destino.path + ".tmp")
                        temporario.outputStream().use { quadro.compress(android.graphics.Bitmap.CompressFormat.JPEG, 84, it) }
                        quadro.recycle()
                        if (temporario.renameTo(destino)) geradas.value++ else temporario.delete()
                    }
                } catch (_: Exception) {
                    // Arquivo ilegível agora: fica o ícone de vídeo.
                } finally {
                    runCatching { leitor.release() }
                }
            }
        }
    }

    fun lembrarOrigem(origem: Origem) {
        preferencias.edit().putString("origem", origem.id).apply()
    }

    fun selecionarTema(valor: Aparencia) {
        tema.value = valor
        preferencias.edit().putString("tema", valor.name).apply()
    }

    suspend fun consultar(valor: String, origem: Origem?, modo: String? = null): Resultado = withContext(Dispatchers.IO) {
        exigirTermos()
        try {
            motor.consultar(valor, origem, modo, diagnostico)
        } catch (erro: Exception) {
            if (erro !is ErroMidia) diagnostico.registrar("consulta", erro)
            throw erro
        }
    }

    /**
     * Enfileira uma mídia, inteira ou só um [trecho]. O trecho é conferido de
     * novo aqui (a interface já valida): só das cinco origens, em MP4 ou MP3,
     * com duração conhecida e dentro dela. Um trecho que cobre tudo é a mídia inteira.
     */
    fun adicionar(consulta: Consulta, opcao: Opcao, trecho: Trecho? = null) {
        exigirLiberacao()
        val pedido = trecho?.let {
            if (!podeRecortar(consulta, opcao)) throw ErroMidia("Esta mídia não pode ser recortada; baixe a mídia inteira.")
            if (it.fim > consulta.duracao) throw ErroMidia("O trecho passa da duração da mídia (${relogio(consulta.duracao)}).")
            it.takeUnless { t -> t.cobreTudo(consulta.duracao) }
        }
        enfileirar(Midia(
            id = UUID.randomUUID().toString(), titulo = consulta.titulo, origem = consulta.origem,
            formato = opcao.formato, opcao = opcao.id, qualidade = opcao.qualidade,
            audio = opcao.audio, miniatura = consulta.miniatura, duracao = pedido?.duracao ?: consulta.duracao,
            plataforma = consulta.idOrigem, semAudio = opcao.semAudio,
            trechoInicio = pedido?.inicio ?: -1, trechoFim = pedido?.fim ?: -1,
        ))
    }

    /** Vídeos da seleção que já estão na biblioteca num formato equivalente à política. */
    fun existentes(itens: List<ItemPlaylist>, politica: String): Set<String> {
        val urls = itens.mapTo(mutableSetOf()) { it.url }
        // O arquivo precisa estar no aparelho: o registro sozinho não basta para pular o download.
        return dados.value.filter {
            it.estado == Estado.Disponivel && it.origem in urls && atendePolitica(it, politica) && acessivel(it)
        }
            .mapTo(mutableSetOf()) { it.origem.substringAfter("v=") }
    }

    /**
     * Uma tarefa por vídeo escolhido, todas gravadas de uma vez: se a gravação
     * falhar, nenhuma é criada. Devolve quantas foram criadas e quantas puladas.
     */
    fun adicionarPlaylist(playlist: ConsultaPlaylist, itens: List<ItemPlaylist>, politica: String, ignorarExistentes: Boolean): Pair<Int, Int> {
        exigirLiberacao()
        val pular = if (ignorarExistentes) existentes(itens, politica) else emptySet()
        val escolhidos = itens.filter { it.id !in pular }
        if (escolhidos.isEmpty()) return 0 to itens.size
        val grupo = UUID.randomUUID().toString()
        val audio = politica == "mp3"
        val novas = escolhidos.sortedBy { it.posicao }.map { item ->
            Midia(
                id = UUID.randomUUID().toString(), titulo = item.titulo, origem = item.url,
                formato = if (audio) "mp3" else "mp4", opcao = politica,
                qualidade = if (audio) "320 kbps" else "", audio = audio, miniatura = item.miniatura,
                duracao = item.duracao, plataforma = Origem.YouTube.id, grupo = grupo,
                grupoTitulo = playlist.titulo.take(240), posicao = item.posicao,
            )
        }
        confirmar { it + novas }
        despertarFila()
        return novas.size to (itens.size - novas.size)
    }

    /** Cancela a tarefa ativa e as pendentes da playlist; concluídas ficam como estão. */
    fun cancelarGrupo(grupo: String) {
        confirmar { lista -> lista.map { if (it.grupo == grupo && it.estado == Estado.Pendente) it.copy(estado = Estado.Cancelado) else it } }
        dados.value.firstOrNull { it.grupo == grupo && it.estado.ativo }?.let { cancelar(it.id) }
    }

    /** Nova tentativa só para os itens da playlist que falharam, foram cancelados ou interrompidos. */
    fun repetirFalhasGrupo(grupo: String): Int {
        val ids = dados.value.filter { it.grupo == grupo && it.podeRepetir }.mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) return 0
        exigirLiberacao()
        confirmar { lista ->
            lista.map { if (it.id in ids) it.copy(estado = Estado.Pendente, erro = "", transferencia = Transferencia()) else it }
        }
        despertarFila()
        return ids.size
    }

    fun cancelar(id: String) {
        val midia = dados.value.firstOrNull { it.id == id } ?: return
        if (midia.estado == Estado.Pendente) {
            confirmar { lista -> lista.map { if (it.id == id && it.estado == Estado.Pendente) it.copy(estado = Estado.Cancelado) else it } }
            if (midia.fonte.isNotBlank()) apagarInteiro(id)
        } else if (midia.estado.ativo && midia.estado != Estado.Cancelando) {
            atualizar(id) { it.copy(estado = Estado.Cancelando, transferencia = Transferencia()) }
            interromper()
        }
    }

    fun repetir(id: String) {
        val midia = dados.value.firstOrNull { it.id == id && it.podeRepetir } ?: return
        exigirLiberacao()
        confirmar { lista ->
            lista.filterNot { it.id == id } + midia.copy(estado = Estado.Pendente, erro = "", transferencia = Transferencia())
        }
        despertarFila()
    }

    /**
     * Exclusão pedida pelo usuário. O registro sai primeiro; se o app for
     * encerrado antes de apagar o arquivo da pasta padrão, ele volta como mídia
     * recuperada. Um documento numa pasta escolhida só é apagado porque o
     * registro prova que o MediaFlow o criou.
     */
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
        miniatura(midia).delete()
        liberarDocumento(midia)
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

    /** Remove do histórico as tarefas sem arquivo. Mídias preservadas ficam até serem excluídas uma a uma. */
    fun limparHistorico() {
        // Downloads já validados que esperam a pasta (pendente) ficam: são o arquivo do usuário.
        val removidas = dados.value.filter { it.estado.repetir && !it.preservada && it.pendente.isBlank() }
        confirmar { lista -> lista.filterNot { it.estado.repetir && !it.preservada && it.pendente.isBlank() } }
        removidas.forEach {
            liberarDocumento(it)
            if (it.fonte.isNotBlank()) apagarInteiro(it.id)
        }
    }

    fun arquivo(midia: Midia): File = File(pastaInterna, midia.arquivo)
    fun miniatura(midia: Midia): File = File(miniaturas, "${midia.id}.jpg")
    fun imagem(midia: Midia): Any? = miniatura(midia).takeIf { it.isFile } ?: midia.miniatura.ifBlank { null }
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

    private fun tamanhoDocumento(uri: Uri): Long? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    }.getOrNull()

    private fun enfileirar(midia: Midia) {
        confirmar { it + midia }
        despertarFila()
    }

    /** Inicia o serviço só se há o que baixar e a política de armazenamento permite. */
    fun despertarFila() {
        if (!apresentacao.aceito.value) return
        if (dados.value.none { it.estado == Estado.Pendente }) return
        if (bloqueioAtual() != null) return
        try {
            ContextCompat.startForegroundService(app, Intent(app, ServicoFila::class.java))
        } catch (_: IllegalStateException) {
            servicoRecusado("Abra o app e tente novamente.")
        } catch (_: SecurityException) {
            servicoRecusado("O Android não autorizou o serviço de transferência.")
        }
    }

    /** O serviço não pôde entrar em primeiro plano. A primeira tarefa da fila recebe o motivo. */
    fun servicoRecusado(mensagem: String) {
        val primeira = dados.value.firstOrNull { it.estado == Estado.Pendente } ?: return
        diagnostico.registrar("serviço", mensagem)
        atualizar(primeira.id) { it.copy(estado = Estado.Interrompido, erro = mensagem) }
    }

    fun interromper() {
        observador?.cancelar()
        tarefa?.cancel()
    }

    /**
     * Executa as tarefas pendentes, uma por vez, na ordem da lista.
     *
     * O [Mutex] impede duas sessões simultâneas: um serviço recriado espera a
     * sessão anterior terminar a limpeza da tarefa cancelada. Cancelar a
     * coroutine não interrompe o Python nem o FFmpeg na hora; por isso a próxima
     * tarefa só começa depois do `join` da anterior.
     */
    suspend fun aguardarRecuperacao() = pronta.await()

    suspend fun executarFila() = sessao.withLock {
        if (!apresentacao.aceito.value) return@withLock
        pronta.await()
        supervisorScope {
            while (true) {
                currentCoroutineContext().ensureActive()
                // Uma transferência de pasta pediu a vez: a fila para entre duas tarefas.
                if (pausarFila) break
                val midia = dados.value.firstOrNull { it.estado == Estado.Pendente } ?: break
                // Nada começa sem destino confirmado, acessível e disponível: as tarefas continuam pendentes.
                bloqueioAtual()?.let { bloqueio ->
                    revalidar()
                    diagnostico.registrar("fila", "downloads bloqueados (${bloqueio.name}); fila pausada")
                    break
                }
                // Sem registro gravado, uma tarefa concluída não sobreviveria a um encerramento.
                if (falha.value != null && !gravar(dados.value)) break
                if (!motor.aguardarProcessos()) {
                    falha.value = "Um processamento anterior não terminou. Feche e abra o MediaFlow para continuar a fila."
                    diagnostico.registrar("fila", "FFmpeg remanescente; fila pausada")
                    break
                }
                // A transferência só começa com o novo estado gravado; sem isso, um
                // encerramento deixaria o registro sem saber da tarefa em andamento.
                if (!atualizar(midia.id) { it.copy(estado = Estado.Preparando, erro = "", transferencia = Transferencia()) }) {
                    dados.update { lista ->
                        lista.map { if (it.id == midia.id && it.estado == Estado.Preparando) it.copy(estado = Estado.Pendente) else it }
                    }
                    break
                }
                val medida = MedidaTransferencia(midia.id)
                val acompanhamento = ObservadorTransferencia(medida::informar)
                observador = acompanhamento
                var publicada: Midia? = null
                val execucao = async(Dispatchers.IO) { transferir(midia, acompanhamento).also { publicada = it } }
                tarefa = execucao
                try {
                    concluir(execucao.await())
                } catch (erro: CancellationException) {
                    withContext(NonCancellable) {
                        acompanhamento.cancelar()
                        execucao.join()
                        val pronta = publicada
                        if (pronta != null) {
                            // O cancelamento chegou depois da publicação: a mídia está pronta.
                            concluir(pronta)
                        } else {
                            val cancelada = dados.value.firstOrNull { it.id == midia.id }?.estado == Estado.Cancelando
                            atualizar(midia.id) {
                                it.copy(
                                    estado = if (cancelada) Estado.Cancelado else Estado.Interrompido,
                                    erro = if (cancelada) "" else "A transferência foi interrompida pelo Android.",
                                    transferencia = Transferencia(),
                                )
                            }
                            // Cancelada pelo usuário: o download inteiro guardado para o recorte sai junto.
                            // Interrompida pelo Android: fica, e o recorte recomeça sem baixar de novo.
                            if (cancelada) apagarInteiro(midia.id)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                } catch (adiada: PublicacaoAdiada) {
                    diagnostico.registrar("tarefa ${midia.id.take(8)}", "destino bloqueado; saída guardada para publicar depois")
                    // Volta para a fila: quando o destino for liberado, publica sem baixar de novo.
                    atualizar(midia.id) {
                        it.copy(
                            estado = Estado.Pendente, erro = adiada.message.orEmpty(), pendente = adiada.nome,
                            documento = "", arquivo = "", transferencia = Transferencia(),
                        )
                    }
                    // O trecho recortado está guardado; o download inteiro não é mais necessário.
                    apagarInteiro(midia.id)
                    revalidar()
                    break
                } catch (erro: Exception) {
                    diagnostico.registrar("tarefa ${midia.id.take(8)}", erro)
                    atualizar(midia.id) {
                        it.copy(estado = Estado.Falhou, erro = mensagemDeFalha(erro), transferencia = Transferencia())
                    }
                } finally {
                    tarefa = null
                    observador = null
                }
            }
        }
    }

    private fun concluir(pronta: Midia) {
        atualizar(pronta.id) { pronta }
        liberarDocumento(pronta)
    }

    /**
     * Produz a saída em `trabalhos/<id>`, valida, e só então publica na pasta de
     * downloads (ver [publicar]). Uma saída guardada em `pendentes/` por falta de
     * acesso à pasta é publicada sem baixar de novo. Depois do início da
     * publicação não há mais pontos de cancelamento. Se o app for encerrado
     * antes de o registro ser gravado, a reconciliação da próxima abertura
     * encontra o arquivo (pasta padrão) ou confere o documento pelo SHA-256.
     */
    private suspend fun transferir(midia: Midia, observador: ObservadorTransferencia): Midia {
        val trabalho = File(trabalhos, midia.id).apply { deleteRecursively(); mkdirs() }
        val saida = File(trabalho, "saida")
        var produzido: Produzido? = null
        try {
            val guardada = midia.pendente.takeIf { it.isNotBlank() }?.let { File(pendentes, it) }?.takeIf { it.isFile }
            // Download inteiro guardado de uma tentativa anterior (app ou aparelho desligado no recorte): não baixa de novo.
            val inteiro = midia.fonte.takeIf { it.isNotBlank() && guardada == null }?.let { File(pendentes, it) }?.takeIf { it.isFile }
            val (fonte, formato, esperado) = when {
                guardada != null -> Triple(guardada, midia.formato, Esperado.Qualquer)
                inteiro != null -> Triple(inteiro, midia.formato, if (midia.formato == "mp3") Esperado.Audio else Esperado.VideoComAudio)
                midia.opcao == "" || midia.opcao == "original" ->
                    Triple(saida, copiar(midia, Uri.parse(midia.origem), saida, observador), Esperado.Qualquer)
                else -> {
                    produzido = motor.transferir(midia, trabalho, saida, observador, diagnostico) {
                        atualizar(midia.id, persistir = false) { item ->
                            if (item.estado == Estado.Cancelando) item
                            else item.copy(estado = Estado.Processando, transferencia = Transferencia())
                        }
                    }
                    Triple(saida, midia.formato, if (midia.formato == "mp3") Esperado.Audio else Esperado.VideoComAudio)
                }
            }
            currentCoroutineContext().ensureActive()
            // MP4 das origens precisa ser H.264 e AAC, inclusive quando a origem não declarou os codecs.
            val semAudio = produzido?.semAudio ?: midia.semAudio
            val somenteAudio = validarMidia(fonte, esperado, exigirMp4H264 = produzido != null && formato == "mp4", semAudio = semAudio)
            val opcaoEfetiva = produzido?.opcao ?: midia.opcaoEfetiva
            // Trecho: o arquivo inteiro já está conferido; só o recorte, também conferido, é publicado.
            val trecho = midia.trecho?.takeIf { guardada == null }
            val final = if (trecho == null) fonte else {
                recortarTrecho(midia.copy(semAudio = semAudio, opcaoEfetiva = opcaoEfetiva), trecho, fonte, formato, trabalho, esperado)
            }
            val imagem = File(trabalho, "miniatura.jpg")
            val duracao = lerMetadados(final, imagem, somenteAudio).takeIf { it > 0 } ?: trecho?.duracao ?: midia.duracao
            currentCoroutineContext().ensureActive()
            val pronta = midia.copy(
                estado = Estado.Disponivel, formato = formato, audio = somenteAudio,
                duracao = duracao, concluido = System.currentTimeMillis(), erro = "", transferencia = Transferencia(),
                opcaoEfetiva = opcaoEfetiva, semAudio = semAudio, pendente = "", fonte = "",
            )
            return withContext(NonCancellable) {
                publicar(pronta, final).also {
                    if (imagem.isFile) imagem.renameTo(miniatura(midia))
                    guardada?.delete()
                    // Publicado: o download inteiro não serve mais (o registro já não aponta para ele).
                    apagarInteiro(midia.id)
                }
            }
        } finally {
            trabalho.deleteRecursively()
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
                validarMidia(recorte, esperado, exigirMp4H264 = video, semAudio = midia.semAudio)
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
                try {
                    val (local, copia) = transferirVerificando(
                        { fonte.inputStream() }, armazemDe(destino),
                        pronta.nomeArquivo, mimeDe(pronta.formato, pronta.audio), previa.sha256,
                        aoCriar = { local ->
                            val registrado = atualizar(pronta.id) {
                                it.copy(arquivo = local.nome, documento = local.documento, sha256 = previa.sha256, tamanho = previa.bytes)
                            }
                            if (!registrado) throw IOException("Não foi possível registrar o documento criado")
                        },
                    )
                    fonte.delete()
                    return pronta.copy(arquivo = local.nome, documento = local.documento, tamanho = copia.bytes, sha256 = copia.sha256)
                } catch (erro: Exception) {
                    // A cópia criada já foi apagada; o registro volta a não apontar para documento nenhum.
                    atualizar(pronta.id) { it.copy(arquivo = "", documento = "", sha256 = "") }
                    if (bloqueioDe(destino, acessoDe(destino), true) != null) throw adiar(pronta, fonte)
                    throw erro
                }
            }
        }
    }

    /** Guarda a saída validada em `pendentes/` para publicar quando a pasta voltar. */
    private fun adiar(midia: Midia, fonte: File): PublicacaoAdiada {
        val nome = "${midia.id}.${midia.formato}"
        val guardada = File(pendentes, nome)
        if (fonte != guardada) {
            guardada.delete()
            if (!fonte.renameTo(guardada)) throw IOException("Não foi possível guardar o arquivo baixado")
        }
        return PublicacaoAdiada(nome)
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
        val resposta = try {
            clienteHttp.newCall(pedidoHttps(endereco)).execute()
        } catch (erro: IOException) {
            throw if (erro is ErroMidia) erro else falhaDeRede(erro, endereco.host, diagnostico)
        }
        resposta.use {
            if (it.code != 200) {
                diagnostico.registrar("transferência", "HTTP ${it.code} em ${it.request.url.host}")
                throw ErroMidia("O endereço não disponibilizou o arquivo.")
            }
            val formato = extensao(it.header("Content-Type"), midia.titulo)
            val corpo = it.body ?: throw ErroMidia("O endereço não disponibilizou o arquivo.")
            corpo.byteStream().use { entrada -> gravar(entrada, saida, corpo.contentLength(), observador) }
            return formato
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
    private fun atualizar(id: String, persistir: Boolean = true, mudar: (Midia) -> Midia): Boolean {
        dados.update { lista -> lista.map { if (it.id == id) mudar(it) else it } }
        return !persistir || gravar(dados.value)
    }

    /**
     * Ação do usuário: grava a lista resultante e só depois a aplica ao estado.
     * Se a gravação falhar, nada muda na tela e o motivo sobe como [ErroMidia].
     */
    private fun confirmar(mudar: (List<Midia>) -> List<Midia>) {
        if (!gravar(mudar(dados.value))) {
            throw ErroMidia("Não foi possível gravar a biblioteca. Confira o espaço disponível e tente novamente.")
        }
        dados.update(mudar)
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
        midia.copy(audio = validarMidia(arquivo(midia), Esperado.Qualquer))
    } catch (erro: ErroMidia) {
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
    private fun gravar(lista: List<Midia>): Boolean {
        if (gravacaoBloqueada) return false
        try {
            registros.gravar(lista, preservados)
        } catch (erro: IOException) {
            diagnostico.registrar("registros", erro)
            falha.value = "As últimas alterações não foram gravadas (${mensagemDeFalha(erro)}). A fila fica pausada até a gravação voltar a funcionar."
            return false
        }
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

/** Só um documento que o provedor informa estar vazio recebe a cópia. */
internal fun podeExportarPara(tamanhoAtual: Long?) = tamanhoAtual == 0L

internal const val ExportacaoIncompleta =
    "Não foi possível salvar a cópia. Um arquivo incompleto pode ter ficado na pasta escolhida; " +
        "confira e exclua-o pelo gerenciador de arquivos. O arquivo da biblioteca não foi alterado."

/** Um download existente equivale ao pedido se tem o mesmo tipo e cabe na política. */
internal fun atendePolitica(midia: Midia, politica: String): Boolean = when {
    politica == "mp3" -> midia.formato == "mp3"
    politica.startsWith("ate-") && midia.formato == "mp4" -> {
        val produzida = (midia.opcaoEfetiva.ifBlank { midia.opcao }).toIntOrNull()
        produzida != null && produzida <= politica.removePrefix("ate-").toInt()
    }
    else -> false
}

internal const val ArquivoNaoConfirmado =
    "Arquivo preservado, mas não foi possível confirmar que é uma mídia válida. Exclua-o se não precisar dele."

/** A saída está validada, mas a pasta de downloads está inacessível; ela foi guardada para publicar depois. */
internal class PublicacaoAdiada(val nome: String) : ErroMidia(
    "Download concluído e verificado. Ele vai para a pasta de downloads assim que ela estiver autorizada e acessível, " +
        "sem baixar de novo.",
)

internal const val FalhaAoGravarAutorizacao =
    "Não foi possível gravar a autorização da pasta de downloads. Confira o espaço disponível e tente novamente."

internal fun mimeDe(formato: String, audio: Boolean) = when (formato) {
    "mp3" -> "audio/mpeg"
    "m4a" -> "audio/mp4"
    "ogg", "wav" -> "audio/$formato"
    else -> "${if (audio) "audio" else "video"}/$formato"
}

internal const val SemEspaco = "Espaço insuficiente no aparelho. Libere espaço e tente novamente."

/** Texto curto para a interface. O detalhe técnico vai para o [Diagnostico]. */
internal fun mensagemDeFalha(erro: Throwable): String {
    val causas = generateSequence(erro) { it.cause }.take(8).toList()
    return when {
        erro is ErroMidia -> erro.message.orEmpty()
        causas.any { it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m } } -> SemEspaco
        causas.any { it is UnknownHostException || it is ConnectException || it is SocketTimeoutException } ->
            "Não foi possível conectar à origem. Confira a conexão e tente novamente."
        causas.any { it is SSLException } -> "A conexão segura com a origem falhou."
        erro is SecurityException -> "O arquivo original está indisponível."
        erro is IOException -> "Falha ao receber ou gravar a mídia."
        else -> "Não foi possível salvar a mídia."
    }
}

internal data class ProgressoMigracao(val feitos: Int, val total: Int)

internal data class PlanoMigracao(
    val destino: Destino,
    val atual: EstadoPasta,
    val nova: EstadoPasta,
    val arquivos: Int,
    val bytes: Long,
    /** Arquivos inacessíveis agora (sem permissão ou removidos): ficam onde estão. */
    val inacessiveis: Int,
)

/** Identificação de um destino no diário de migração. */
internal fun chaveDoDestino(destino: Destino): String = when (destino) {
    Destino.Projeto -> "projeto"
    Destino.Padrao -> ""
    is Destino.Pasta -> destino.arvore.toString()
}

internal fun destinoDaChave(chave: String): Destino = when (chave) {
    "projeto" -> Destino.Projeto
    "" -> Destino.Padrao
    else -> Destino.Pasta(Uri.parse(chave))
}

/** Documento da pasta Download/MediaFlow no provedor de armazenamento do Android (para o gerenciador de arquivos). */
internal fun documentoDaPastaDoProjeto(): Uri =
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/$PastaDoProjeto")
