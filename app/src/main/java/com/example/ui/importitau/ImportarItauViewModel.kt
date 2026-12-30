package com.example.ui.importitau

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesStore
import com.example.data.ExtratoPrefs
import com.example.itau.export.EnvioItau
import com.example.itau.export.StatementJsonV1
import com.example.itau.model.ErroImportacao
import com.example.itau.model.ExtratoItau
import com.example.itau.model.ImportacaoException
import com.example.itau.parse.ItauParser
import com.example.itau.pdf.PdfTextExtractor
import com.example.sync.EnvioExtrato
import com.example.sync.ExtratoLido
import com.example.sync.ResultadoEnvioExtrato
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** O que o envio depende e o que já se sabe dos envios anteriores. */
data class AjustesItau(
  val driveConectado: Boolean = false,
  val cifraLigada: Boolean = false,
  val prefs: ExtratoPrefs = ExtratoPrefs(),
)

/** Conferência mostrada antes do envio; nada saiu do aparelho ainda. */
class PreviaItau(
  val inicio: LocalDate,
  val fim: LocalDate,
  val quantidade: Int,
  val entradasCentavos: Long,
  val saidasCentavos: Long,
  val saldoInicialCentavos: Long,
  val saldoFinalCentavos: Long,
  val contaRef: String,
  val avisos: List<String>,
  val arquivo: ExtratoLido,
)

data class ImportarItauUiState(
  val ajustes: AjustesItau = AjustesItau(),
  val contaRef: String = CONTA_PADRAO,
  val lendo: Boolean = false,
  val previa: PreviaItau? = null,
  val enviando: Boolean = false,
  val erro: String? = null,
  val aviso: String? = null,
) {
  val ocupado: Boolean get() = lendo || enviando
  val contaValida: Boolean get() = StatementJsonV1.contaRefValida(contaRef)

  companion object {
    const val CONTA_PADRAO = "itau-cc-principal"
  }
}

class ImportarItauViewModel(
  private val extrator: PdfTextExtractor,
  private val enviar: suspend (ExtratoLido) -> ResultadoEnvioExtrato,
  ajustes: Flow<AjustesItau>,
  private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val dispatcherLeitura: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

  private val local = MutableStateFlow(ImportarItauUiState())
  private var leitura: Job? = null

  val uiState = combine(local, ajustes) { tela, atuais -> tela.copy(ajustes = atuais) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportarItauUiState())

  fun definirConta(texto: String) {
    if (!local.value.ocupado) local.update { it.copy(contaRef = texto.trim()) }
  }

  /** [ler] devolve os bytes do PDF escolhido, ou null se passar do limite de tamanho. */
  fun preparar(ler: suspend () -> ByteArray?) {
    val atual = local.value
    if (atual.ocupado || !atual.contaValida) return
    local.value = ImportarItauUiState(contaRef = atual.contaRef, lendo = true)
    leitura = viewModelScope.launch {
      val resultado = try {
        val bytes = withContext(dispatcherLeitura) { ler() }
          ?: throw ImportacaoException(ErroImportacao.LIMITE_EXCEDIDO)
        withContext(dispatcher) {
          val tokens = extrator.extrair(bytes)
          ensureActive()
          val extrato = ItauParser.interpretar(tokens, atual.contaRef)
          ImportarItauUiState(contaRef = atual.contaRef, previa = previa(extrato))
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: ImportacaoException) {
        val pagina = e.pagina?.let { " (página $it)" }.orEmpty()
        ImportarItauUiState(contaRef = atual.contaRef, erro = e.erro.mensagem + pagina)
      } catch (e: Exception) {
        // A mensagem original pode trazer dados do arquivo; não repassar.
        ImportarItauUiState(contaRef = atual.contaRef, erro = "Não foi possível ler o arquivo.")
      }
      local.value = resultado
    }
  }

  private fun previa(extrato: ExtratoItau): PreviaItau {
    val valores = extrato.dias.flatMap { dia -> dia.lancamentos.map { it.valorCentavos } }
    return PreviaItau(
      inicio = extrato.inicio,
      fim = extrato.fim,
      quantidade = valores.size,
      entradasCentavos = valores.filter { it > 0 }.sum(),
      saidasCentavos = valores.filter { it < 0 }.sum(),
      saldoInicialCentavos = extrato.saldoInicialImplicitoCentavos,
      saldoFinalCentavos = extrato.saldoFinalCentavos,
      contaRef = extrato.contaRef,
      avisos = extrato.avisos,
      arquivo = EnvioItau.preparar(extrato),
    )
  }

  /** Cancela a leitura em andamento ou descarta a prévia. Um envio já iniciado segue. */
  fun cancelar() {
    if (local.value.enviando) return
    leitura?.cancel()
    local.update { ImportarItauUiState(contaRef = it.contaRef) }
  }

  fun confirmar() {
    val atual = local.value
    val previa = atual.previa ?: return
    local.value = ImportarItauUiState(contaRef = atual.contaRef, enviando = true)
    viewModelScope.launch {
      val resultado = enviar(previa.arquivo)
      local.value = ImportarItauUiState(
        contaRef = atual.contaRef,
        aviso = when (resultado) {
          ResultadoEnvioExtrato.Enviado ->
            "Arquivo enviado. A importação só acontece quando o desktop processá-lo."
          ResultadoEnvioExtrato.JaEnviado -> "Esse conteúdo já foi enviado. Nada a fazer."
          // O erro fica salvo e aparece pelo estado persistido.
          is ResultadoEnvioExtrato.Falha -> null
        },
      )
    }
  }

  class Factory(
    private val extrator: PdfTextExtractor,
    private val envio: EnvioExtrato,
    private val prefs: AppPreferencesStore,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      val ajustes = combine(
        prefs.snapshotFlow,
        prefs.cifraFlow,
        prefs.extratoItauFlow,
      ) { app, cifra, extrato ->
        AjustesItau(
          driveConectado = !app.driveFolderId.isNullOrBlank() && !app.driveReconnectRequired,
          cifraLigada = cifra.ligada,
          prefs = extrato,
        )
      }
      return ImportarItauViewModel(extrator, envio::enviar, ajustes) as T
    }
  }
}
