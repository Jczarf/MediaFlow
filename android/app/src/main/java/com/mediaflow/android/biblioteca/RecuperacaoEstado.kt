package com.mediaflow.android.biblioteca

import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.mediaflow.android.sistema.Sessoes

internal enum class OperacaoRecuperacao { Exportando, Lendo, Buscando, Aplicando }

/** A sessão permanece em memória durante a recriação da Activity, nunca no Bundle. */
internal class RecuperacaoSessao(
    private val biblioteca: Biblioteca,
    private val sessoes: Sessoes,
    val daBiblioteca: Boolean,
) {
    val id = UUID.randomUUID().toString()
    val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val manifesto = mutableStateOf<ManifestoBiblioteca?>(null)
    val fonte = mutableStateOf("")
    val semManifesto = mutableStateOf(true)
    val pastas = mutableStateOf<List<Uri>>(emptyList())
    val projeto = mutableStateOf(false)
    val busca = mutableStateOf<BuscaRecuperacao?>(null)
    val escolhidos = mutableStateOf<Set<String>>(emptySet())
    val operacao = mutableStateOf<OperacaoRecuperacao?>(null)
    val job = mutableStateOf<Job?>(null)
    val mensagem = mutableStateOf<String?>(null)
    val erro = mutableStateOf(false)
    val examinados = mutableIntStateOf(0)
    val bytes = mutableLongStateOf(0)
    val confirmar = mutableStateOf(false)
    val organizacaoImportacao = mutableStateOf(OrganizacaoImportacao())
    val seletorAberto = mutableStateOf(false)
    val totalRecuperado = mutableStateOf<Int?>(null)

    fun fechar() {
        escopo.cancel()
        if (seletorAberto.value) sessoes.fluxoProprioConcluido()
        biblioteca.encerrarBuscaRecuperacao(id)
    }
}

internal class RecuperacaoEstado : ViewModel() {
    val sessao = mutableStateOf<RecuperacaoSessao?>(null)

    fun abrir(biblioteca: Biblioteca, sessoes: Sessoes, daBiblioteca: Boolean = false) {
        if (sessao.value == null) sessao.value = RecuperacaoSessao(biblioteca, sessoes, daBiblioteca)
    }

    fun fechar() {
        val anterior = sessao.value ?: return
        sessao.value = null
        anterior.fechar()
    }

    override fun onCleared() {
        fechar()
        super.onCleared()
    }
}
