package com.example.itau

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.AppPreferencesStore
import com.example.domain.CifraCanal
import com.example.domain.ConteudoCifrado
import com.example.domain.Extrato
import com.example.itau.export.EnvioItau
import com.example.sync.DriveApiClient
import com.example.sync.DriveApiResult
import com.example.sync.DriveFolderInfo
import com.example.sync.DriveTokenProvider
import com.example.sync.EnvioExtrato
import com.example.sync.ResultadoEnvioExtrato
import com.example.sync.SilentTokenResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** M5: o JSON do Itaú pelo canal de extratos. Dados FICTÍCIOS. */
class EnvioItauMockWebServerTest {

  private val server = MockWebServer()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val pasta: File = Files.createTempDirectory("itau_envio").toFile()
  private lateinit var prefs: AppPreferencesStore
  private val desktop = CifraCanal.gerarParSoftware()
  private var cifraLigada = true

  private val token = object : DriveTokenProvider {
    override suspend fun getAccessTokenSilently() = SilentTokenResult.Token("token-ficticio")
    override fun invalidateCachedToken() = Unit
  }

  private fun envio() = EnvioExtrato(
    prefs = prefs,
    tokenProvider = token,
    driveApi = DriveApiClient(baseUrl = server.url("/").toString().trimEnd('/')),
    garantirPasta = { DriveApiResult.Success(DriveFolderInfo("pasta-ficticia", "Pasta")) },
    nowProvider = { 1_780_000_000_000L },
    cifrador = {
      if (!cifraLigada) {
        null
      } else {
        { bytes: ByteArray ->
          val publica = CifraCanal.base64(desktop.public.encoded)
          CifraCanal.cifrar(bytes, ConteudoCifrado.EXTRATO, publica).toByteArray()
        }
      }
    },
  )

  @Before
  fun setUp() {
    server.start()
    prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { File(pasta, "itau.preferences_pb") },
      )
    )
    runBlocking { prefs.setDriveFolder("pasta-ficticia", "Pasta") }
  }

  @After
  fun tearDown() {
    server.shutdown()
    scope.cancel()
    // Espera o DataStore terminar antes de apagar a pasta (mesma classe de
    // flake corrigida nos demais testes; este arquivo ficou de fora).
    runBlocking { scope.coroutineContext[Job]?.join() }
    pasta.deleteRecursively()
  }

  private fun responder(corpo: String) = server.enqueue(MockResponse().setBody(corpo))

  @Test
  fun `envia so cifrado, com nome do contrato, e nao reenvia`() = runBlocking {
    val lido = EnvioItau.preparar(Fixtures.ler("F04"))
    responder("""{"files":[]}""")
    responder("""{"ids":["id-ficticio"]}""")
    responder("""{"id":"id-ficticio"}""")

    assertEquals(ResultadoEnvioExtrato.Enviado, envio().enviar(lido))

    val busca = server.takeRequest().requestUrl!!.queryParameter("q")!!
    assertTrue(busca.contains("value='extrato-itau-cc-v1'"))
    assertTrue(busca.contains("key='contentHash' and value='${lido.contentHash}'"))
    server.takeRequest()
    val corpo = server.takeRequest().body.readUtf8()
    val nome = "extrato-itau-cc-v1-20260528202640-${lido.contentHash!!.take(12)}.json"
    assertTrue(corpo, corpo.contains(nome))
    assertTrue(corpo.contains("canal-cifrado-v1"))
    assertFalse(corpo.contains("PESSOA"))
    assertFalse(corpo.contains("nomeOriginal"))
    assertEquals(nome, prefs.getExtrato(Extrato.TIPO_ITAU_CC).ultimoNome)
    // O estado do OFX/CSV fica intacto.
    assertNull(prefs.getExtrato().ultimoNome)

    assertEquals(ResultadoEnvioExtrato.JaEnviado, envio().enviar(lido))
    assertEquals(3, server.requestCount)
  }

  @Test
  fun `com a cifra desligada nada sai do aparelho`() = runBlocking {
    cifraLigada = false

    val resultado = envio().enviar(EnvioItau.preparar(Fixtures.ler("F04")))

    assertTrue(resultado is ResultadoEnvioExtrato.Falha)
    assertEquals(0, server.requestCount)
  }
}
