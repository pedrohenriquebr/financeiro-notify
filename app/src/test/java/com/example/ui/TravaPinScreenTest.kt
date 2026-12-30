package com.example.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.trava.FaseTrava
import com.example.trava.TravaPin
import com.example.trava.TravaPinStore
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** O aviso de erro e de espera é uma região anunciada pelo leitor de tela. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1000dp")
class TravaPinScreenTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val pasta = Files.createTempDirectory("financeiro_trava_tela_test").toFile()

  @After
  fun tearDown() {
    escopo.cancel()
    runBlocking { escopo.coroutineContext[Job]?.join() }
    pasta.deleteRecursively()
  }

  @Test
  fun `aviso e anunciado`() {
    val store = TravaPinStore(
      PreferenceDataStoreFactory.create(
        scope = escopo,
        produceFile = { File(pasta, "trava.preferences_pb") },
      )
    )
    val trava = TravaPin(store, escopo, agoraMs = { 0L }, boot = { 1 })
    composeRule.setContent {
      MyApplicationTheme { TravaPinScreen(fase = FaseTrava.BLOQUEADO, trava = trava) }
    }

    composeRule.onNodeWithTag("pin_aviso")
      .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
  }
}
