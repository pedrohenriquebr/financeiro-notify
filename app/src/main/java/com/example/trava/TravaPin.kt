package com.example.trava

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class FaseTrava { CARREGANDO, LIVRE, BLOQUEADO, ERRO_LEITURA }

data class EstadoTrava(
  val fase: FaseTrava = FaseTrava.CARREGANDO,
  /** null = sem PIN (ou ainda não lido). */
  val prefs: TravaPinPrefs? = null,
) {
  val pinDefinido: Boolean get() = prefs != null
}

sealed interface ResultadoPin {
  data object Ok : ResultadoPin
  data object Errado : ResultadoPin
  data class Aguarde(val restanteMs: Long) : ResultadoPin
  /** Não deu para ler ou gravar; nada mudou no PIN. */
  data object Falha : ResultadoPin
}

/**
 * Estado da trava, único por processo: processo novo com PIN começa bloqueado. As operações
 * rodam em [escopo], para que girar a tela não as interrompa no meio.
 */
class TravaPin(
  private val store: TravaPinStore,
  private val escopo: CoroutineScope,
  private val agoraMs: () -> Long,
  private val boot: () -> Int,
  private val calculo: CoroutineDispatcher = Dispatchers.Default,
  private val iteracoes: Int = RegrasPin.ITERACOES,
) {
  private val mutex = Mutex()
  private val _estado = MutableStateFlow(EstadoTrava())
  val estado: StateFlow<EstadoTrava> = _estado.asStateFlow()

  // Só a thread principal mexe nestes dois.
  private var telasVisiveis = 0
  private var saiuEmMs: Long? = null

  init {
    carregar()
  }

  fun carregar() {
    escopo.launch {
      mutex.withLock {
        if (_estado.value.fase == FaseTrava.LIVRE || _estado.value.fase == FaseTrava.BLOQUEADO) {
          return@withLock
        }
        _estado.value = EstadoTrava()
        _estado.value = try {
          val prefs = store.ler()?.let { ancorar(it) }
          EstadoTrava(if (prefs == null) FaseTrava.LIVRE else FaseTrava.BLOQUEADO, prefs)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          EstadoTrava(FaseTrava.ERRO_LEITURA)
        }
      }
    }
  }

  fun aoIniciarTela() {
    telasVisiveis++
    val saiu = saiuEmMs ?: return
    saiuEmMs = null
    bloquearSe(agoraMs() - saiu)
  }

  fun aoPararTela(mudancaDeConfiguracao: Boolean) {
    telasVisiveis = (telasVisiveis - 1).coerceAtLeast(0)
    if (telasVisiveis > 0 || mudancaDeConfiguracao) return
    saiuEmMs = agoraMs()
    // Com "imediato" já sai bloqueado, sem esperar a volta.
    bloquearSe(0)
  }

  private fun bloquearSe(decorridoMs: Long) {
    _estado.update {
      val prefs = it.prefs
      if (prefs != null && RegrasPin.deveBloquear(decorridoMs, prefs.tempoMin)) {
        it.copy(fase = FaseTrava.BLOQUEADO)
      } else {
        it
      }
    }
  }

  fun esperaRestanteMs(): Long =
    _estado.value.prefs?.let { RegrasPin.esperaRestanteMs(it, agoraMs(), boot()) } ?: 0

  suspend fun desbloquear(pin: String): ResultadoPin = operar {
    val resultado = conferir(pin)
    if (resultado == ResultadoPin.Ok) _estado.update { it.copy(fase = FaseTrava.LIVRE) }
    resultado
  }

  /** Só sem PIN definido. */
  suspend fun definir(pin: String): ResultadoPin = operar {
    if (_estado.value.fase != FaseTrava.LIVRE || _estado.value.pinDefinido) {
      return@operar ResultadoPin.Falha
    }
    salvar(withContext(calculo) { RegrasPin.criar(pin, iteracoes = iteracoes) })
    ResultadoPin.Ok
  }

  suspend fun alterar(atual: String, novo: String): ResultadoPin = operar {
    require(RegrasPin.formatoValido(novo))
    val resultado = conferirLivre(atual)
    if (resultado == ResultadoPin.Ok) {
      val tempo = checkNotNull(_estado.value.prefs).tempoMin
      salvar(withContext(calculo) { RegrasPin.criar(novo, tempo, iteracoes) })
    }
    resultado
  }

  suspend fun remover(atual: String): ResultadoPin = operar {
    val resultado = conferirLivre(atual)
    if (resultado == ResultadoPin.Ok) salvar(null)
    resultado
  }

  suspend fun mudarTempo(tempoMin: Int): ResultadoPin = operar {
    val prefs = _estado.value.prefs
    if (_estado.value.fase != FaseTrava.LIVRE || prefs == null || tempoMin !in RegrasPin.TEMPOS_MIN) {
      return@operar ResultadoPin.Falha
    }
    salvar(prefs.copy(tempoMin = tempoMin))
    ResultadoPin.Ok
  }

  private suspend fun conferirLivre(pin: String): ResultadoPin =
    if (_estado.value.fase == FaseTrava.LIVRE) conferir(pin) else ResultadoPin.Falha

  /**
   * A tentativa é gravada como falha antes da conta: fechar o app no meio não dá tentativa
   * de graça. O acerto zera o contador.
   */
  private suspend fun conferir(pin: String): ResultadoPin {
    val prefs = _estado.value.prefs?.let { ancorar(it) } ?: return ResultadoPin.Falha
    val restante = RegrasPin.esperaRestanteMs(prefs, agoraMs(), boot())
    if (restante > 0) return ResultadoPin.Aguarde(restante)
    val falhas = prefs.falhas + 1
    val contada = prefs.copy(
      falhas = falhas,
      esperaMs = RegrasPin.esperaAposFalhas(falhas),
      esperaInicioMs = agoraMs(),
      esperaBoot = boot(),
    )
    salvar(contada)
    if (!withContext(calculo) { RegrasPin.confere(pin, contada) }) return ResultadoPin.Errado
    salvar(contada.copy(falhas = 0, esperaMs = 0))
    return ResultadoPin.Ok
  }

  private suspend fun ancorar(prefs: TravaPinPrefs): TravaPinPrefs {
    val atual = RegrasPin.reancorar(prefs, agoraMs(), boot())
    if (atual != prefs) store.gravar(atual)
    return atual
  }

  private suspend fun salvar(prefs: TravaPinPrefs?) {
    store.gravar(prefs)
    _estado.update { it.copy(prefs = prefs) }
  }

  private suspend fun operar(acao: suspend () -> ResultadoPin): ResultadoPin = escopo.async {
    mutex.withLock {
      try {
        acao()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        ResultadoPin.Falha
      }
    }
  }.await()
}
