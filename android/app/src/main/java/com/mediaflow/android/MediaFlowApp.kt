package com.mediaflow.android

import coil3.request.crossfade
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Capa
import com.mediaflow.android.biblioteca.Estado
import com.mediaflow.android.motor.clienteHttp
import com.mediaflow.android.reproducao.FilaGuardada
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.sistema.criarCanalDownloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MediaFlowApp : Application(), SingletonImageLoader.Factory {
    internal val biblioteca by lazy { Biblioteca(this).also(::acompanharNoWidget) }
    internal val sessoes = Sessoes()
    /** Com a música aberta, quem desenha o widget é o serviço, que sabe se ela está tocando. */
    @Volatile internal var redesenharWidget: (() -> Unit)? = null
    /** A biblioteca inteira, pedida pelo widget: o serviço a põe para tocar no lugar da fila guardada. */
    @Volatile internal var filaPedida: FilaGuardada? = null
    /** Avisa o serviço que já está aberto de que há uma [filaPedida]. */
    @Volatile internal var receberFila: (() -> Unit)? = null

    /** Sem fila, o widget conta as músicas da biblioteca: ele muda quando entra ou sai uma. */
    @OptIn(FlowPreview::class)
    private fun acompanharNoWidget(biblioteca: Biblioteca) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            biblioteca.midias.map { lista -> lista.filter { it.audio && it.estado == Estado.Disponivel }.map { it.id } }.distinctUntilChanged().drop(1).debounce(500).collect {
                val servico = redesenharWidget
                if (servico != null) servico() else WidgetMusica.atualizarGuardada(this@MediaFlowApp)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        criarCanalDownloads(this)
        registerActivityLifecycleCallbacks(sessoes)
    }

    // Miniaturas pelo mesmo cliente dos links diretos: só IPs públicos.
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { clienteHttp }))
                add(Capa.Chave)
                add(Capa.Leitor.Fabrica)
            }
            // A capa aparece aos poucos no lugar dela; as que já estão na memória, na hora.
            .crossfade(140)
            .build()
}
