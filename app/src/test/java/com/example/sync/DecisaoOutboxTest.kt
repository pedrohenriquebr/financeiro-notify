package com.example.sync

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.AppPreferencesStore
import com.example.data.PainelFixture
import com.example.data.PainelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Cache do painel e fila de decisões (dados FICTICIOS). */
class DecisaoOutboxTest {

  private lateinit var escopo: CoroutineScope
  private lateinit var pasta: File
  private lateinit var prefs: AppPreferencesStore
  private lateinit var painel: PainelRepository
  private var aceitas = setOf("alerta")

  private fun outbox() = DecisaoOutbox(prefs, { aceitas }, nowProvider = { 0L })

  @Before
  fun setUp() {
    pasta = Files.createTempDirectory("painel_test").toFile()
    escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    prefs = AppPreferencesStore(
      PreferenceDataStoreFactory.create(scope = escopo, produceFile = { File(pasta, "p.preferences_pb") })
    )
    painel = PainelRepository(prefs)
  }

  @After
  fun tearDown() {
    escopo.cancel()
    runBlocking { escopo.coroutineContext[Job]?.join() }
    pasta.deleteRecursively()
  }

  @Test
  fun `cache guarda o ultimo valido e o retrato sem bloco apaga`() = runBlocking {
    painel.aoImportar(PainelFixture.painel())
    painel.aoImportar(Json.parseToJsonElement("""{"versao":2}"""))

    assertEquals("2030-01-07T09:00:00-03:00", PainelRepository(prefs).atual()!!.geradoEm)
    assertEquals(setOf("alerta"), painel.decisoesAceitas())

    painel.aoImportar(JsonNull)
    assertNull(painel.atual())
    painel.aoImportar(PainelFixture.painel())
    painel.aoImportar(null)
    assertEquals(emptySet<String>(), painel.decisoesAceitas())
  }

  @Test
  fun `tipo nao aceito nao entra e id repetido nao duplica`() = runBlocking {
    assertNull(outbox().enfileirar("outro", "a1", "x", id = "d0"))
    outbox().enfileirar("alerta", "a1", "x", id = "d1")
    outbox().enfileirar("alerta", "a1", "x", id = "d1")

    assertEquals(listOf("d1"), outbox().pendentes().map { it.id })
  }

  @Test
  fun `sem decisoes aceitas nada e enviado, e a reserva repete o mesmo arquivo`() = runBlocking {
    outbox().enfileirar("alerta", "a1", "x", id = "d1")
    aceitas = emptySet()
    assertNull(outbox().proximoEnvio())

    aceitas = setOf("alerta")
    outbox().reservar(listOf("d1"), "file-1")
    outbox().enfileirar("alerta", "a2", "x", id = "d2")

    val retomada = outbox().proximoEnvio()!!
    assertEquals("file-1" to listOf("d1"), retomada.driveFileId to retomada.itens.map { it.id })

    outbox().confirmar(listOf("d1"))
    assertEquals(listOf("d2"), outbox().proximoEnvio()!!.itens.map { it.id })
  }

  @Test
  fun `arquivo segue o contrato`() = runBlocking {
    val decisao = outbox().enfileirar("alerta", "a1", "x", id = "d1")!!

    val texto = DecisaoOutbox.serializar(DecisaoOutbox.montar(listOf(decisao), "disp"))

    val esperado = """"eventos":[],"decisoesPainel":[{"id":"d1","tipo":"alerta","alvoId":"a1",""" +
      """"acao":"x","criadaEm":"1970-01-01T00:00:00Z"}]}"""
    assertEquals(esperado, texto.substring(texto.indexOf(""""eventos"""")))
  }
}
