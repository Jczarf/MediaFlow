package com.mediaflow.android

import coil3.request.crossfade
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.mediaflow.android.biblioteca.Biblioteca
import com.mediaflow.android.biblioteca.Capa
import com.mediaflow.android.motor.clienteHttp
import com.mediaflow.android.sistema.Sessoes
import com.mediaflow.android.sistema.criarCanalDownloads

class MediaFlowApp : Application(), SingletonImageLoader.Factory {
    internal val biblioteca by lazy { Biblioteca(this) }
    internal val sessoes = Sessoes()
    /** Com a música aberta, quem desenha o widget é o serviço, que sabe se ela está tocando. */
    @Volatile internal var redesenharWidget: (() -> Unit)? = null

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
