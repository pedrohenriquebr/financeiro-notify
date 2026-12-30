package com.example.itau

import com.example.itau.model.ErroImportacao
import com.example.itau.model.ImportacaoException
import com.example.itau.model.Token
import com.example.itau.pdf.PdfTextExtractor
import com.example.sync.ExtratoLido
import com.example.sync.ResultadoEnvioExtrato
import com.example.ui.importitau.AjustesItau
import com.example.ui.importitau.ImportarItauViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M6. Dados FICTÍCIOS. */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportarItauViewModelTest {

  private val principal = UnconfinedTestDispatcher()
  private val enviados = mutableListOf<ExtratoLido>()
  private val viewModels = mutableListOf<ImportarItauViewModel>()
  private val resposta = CompletableDeferred<ResultadoEnvioExtrato>()
  private var tokens: CompletableDeferred<List<Token>> =
    CompletableDeferred(Fixtures.tokens(Fixtures.texto("F04")))
  private var falha: ImportacaoException? = null
  private var leituras = 0

  private fun viewModel() = ImportarItauViewModel(
    extrator = PdfTextExtractor {
      leituras++
      falha?.let { throw it }
      tokens.await()
    },
    enviar = {
      enviados += it
      resposta.await()
    },
    ajustes = flowOf(AjustesItau(driveConectado = true, cifraLigada = true)),
    dispatcher = principal,
    dispatcherLeitura = principal,
  ).also { viewModels += it }

  private suspend fun ImportarItauViewModel.estado() = uiState.first { it.ajustes.cifraLigada }

  @Before
  fun setUp() = Dispatchers.setMain(principal)

  @After
  fun tearDown() {
    // Cancela e espera os ViewModels antes do resetMain: corrotina viva
    // retomando no Main durante o reset e a classe de flake do CI #99.
    viewModels.forEach { it.viewModelScope.cancel() }
    runBlocking {
      viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
    }
    Dispatchers.resetMain()
  }

  @Test
  fun `sucesso mostra a previa e so envia depois de confirmar`() = runTest {
    val vm = viewModel()
    vm.preparar { ByteArray(1) }

    val previa = vm.estado().previa!!
    assertEquals(2, previa.quantidade)
    assertEquals(20001L, previa.entradasCentavos)
    assertEquals(-10000L, previa.saidasCentavos)
    assertEquals(100000L, previa.saldoInicialCentavos)
    assertEquals(110001L, previa.saldoFinalCentavos)
    assertTrue(enviados.isEmpty())

    vm.confirmar()
    resposta.complete(ResultadoEnvioExtrato.Enviado)

    val fim = vm.estado()
    assertNull(fim.previa)
    assertTrue(fim.aviso!!.startsWith("Arquivo enviado"))
    assertEquals(1, enviados.size)
  }

  @Test
  fun `recusa mostra o motivo e nao ha o que confirmar`() = runTest {
    falha = ImportacaoException(ErroImportacao.PDF_PROTEGIDO)
    val vm = viewModel()
    vm.preparar { ByteArray(1) }
    vm.confirmar()

    assertEquals(ErroImportacao.PDF_PROTEGIDO.mensagem, vm.estado().erro)
    assertNull(vm.estado().previa)
    assertTrue(enviados.isEmpty())
  }

  @Test
  fun `arquivo grande demais nao chega ao extrator`() = runTest {
    val vm = viewModel()
    vm.preparar { null }

    assertEquals(ErroImportacao.LIMITE_EXCEDIDO.mensagem, vm.estado().erro)
    assertEquals(0, leituras)
  }

  @Test
  fun `cancelar a leitura descarta o resultado`() = runTest {
    tokens = CompletableDeferred()
    val vm = viewModel()
    vm.preparar { ByteArray(1) }
    assertTrue(vm.estado().lendo)

    vm.cancelar()
    tokens.complete(Fixtures.tokens(Fixtures.texto("F04")))

    assertNull(vm.estado().previa)
    assertNull(vm.estado().erro)
  }

  @Test
  fun `a previa sobrevive a uma nova coleta, como na rotacao`() = runTest {
    val vm = viewModel()
    vm.definirConta("conta-ficticia")
    vm.preparar { ByteArray(1) }

    val antes = vm.estado()
    val depois = vm.estado()
    assertNotNull(depois.previa)
    assertSame(antes.previa, depois.previa)
    assertEquals("conta-ficticia", depois.contaRef)
  }

  @Test
  fun `toque duplo le e envia uma vez so`() = runTest {
    tokens = CompletableDeferred()
    val vm = viewModel()
    vm.preparar { ByteArray(1) }
    vm.preparar { ByteArray(1) }
    tokens.complete(Fixtures.tokens(Fixtures.texto("F04")))

    vm.confirmar()
    vm.confirmar()
    resposta.complete(ResultadoEnvioExtrato.Enviado)

    assertEquals(1, leituras)
    assertEquals(1, enviados.size)
  }

  @Test
  fun `apelido com numero de conta bloqueia a leitura`() = runTest {
    val vm = viewModel()
    vm.definirConta("12345-6")
    vm.preparar { ByteArray(1) }

    assertEquals(0, leituras)
  }
}
