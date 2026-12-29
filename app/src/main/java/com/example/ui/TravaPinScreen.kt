package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.trava.FaseTrava
import com.example.trava.ResultadoPin
import com.example.trava.TravaPin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val TEXTO_ESQUECI_PIN =
  "Não há recuperação de PIN. Para redefinir é preciso estar com o app desbloqueado. Sem o PIN, " +
    "resta limpar os dados do app nos ajustes do Android, o que apaga os dados locais, " +
    "inclusive decisões ainda não enviadas."

internal fun formatarEspera(ms: Long): String {
  val segundos = (ms + 999) / 1000
  return "%d:%02d".format(segundos / 60, segundos % 60)
}

/** Ocupa a tela no lugar do app: nada do conteúdo é composto enquanto ela aparece. */
@Composable
internal fun TravaPinScreen(fase: FaseTrava, trava: TravaPin) {
  Surface(modifier = Modifier.fillMaxSize()) {
    // Enquanto carrega, a tela fica neutra.
    if (fase == FaseTrava.CARREGANDO) return@Surface
    Column(
      modifier = Modifier
        .fillMaxSize()
        .safeDrawingPadding()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (fase == FaseTrava.ERRO_LEITURA) {
        Text(
          text = "Não foi possível ler a configuração da trava. O app continua bloqueado. Se " +
            "persistir, resta limpar os dados do app nos ajustes do Android, o que apaga os " +
            "dados locais, inclusive decisões ainda não enviadas.",
          textAlign = TextAlign.Center,
        )
        Button(onClick = trava::carregar) { Text("Tentar de novo") }
      } else {
        Teclado(trava)
      }
    }
  }
}

@Composable
private fun Teclado(trava: TravaPin) {
  val escopo = rememberCoroutineScope()
  // Sem rememberSaveable: o PIN digitado não vai para o estado salvo da tela.
  var pin by remember { mutableStateOf("") }
  var ocupado by remember { mutableStateOf(false) }
  var mensagem by remember { mutableStateOf<String?>(null) }
  var restante by remember { mutableLongStateOf(trava.esperaRestanteMs()) }
  var ajuda by remember { mutableStateOf(false) }

  LaunchedEffect(ocupado) {
    do {
      restante = trava.esperaRestanteMs()
      delay(500)
    } while (restante > 0)
  }

  Text("Digite o PIN", style = MaterialTheme.typography.titleLarge)
  Text(
    text = "•".repeat(pin.length).ifEmpty { " " },
    style = MaterialTheme.typography.headlineMedium,
    modifier = Modifier.semantics { contentDescription = "${pin.length} dígitos digitados" },
  )
  val aviso = if (restante > 0 && !ocupado) {
    "Muitas tentativas. Aguarde ${formatarEspera(restante)}."
  } else {
    mensagem
  }
  aviso?.let { Text(it, color = MaterialTheme.colorScheme.error) }

  val livre = !ocupado && restante == 0L
  listOf("123", "456", "789", "<0").forEach { linha ->
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      linha.forEach { tecla ->
        OutlinedButton(
          onClick = {
            mensagem = null
            pin = when {
              tecla == '<' -> pin.dropLast(1)
              pin.length < 8 -> pin + tecla
              else -> pin
            }
          },
          enabled = livre,
          contentPadding = PaddingValues(0.dp),
          modifier = Modifier
            .size(width = 88.dp, height = 56.dp)
            .testTag("pin_tecla_$tecla"),
        ) {
          Text(if (tecla == '<') "Apagar" else tecla.toString(), maxLines = 1, softWrap = false)
        }
      }
    }
  }
  Button(
    onClick = {
      ocupado = true
      val digitado = pin
      pin = ""
      escopo.launch {
        mensagem = when (trava.desbloquear(digitado)) {
          ResultadoPin.Errado -> "PIN incorreto."
          ResultadoPin.Falha -> "Não foi possível conferir o PIN. Tente de novo."
          else -> null
        }
        ocupado = false
      }
    },
    enabled = livre && pin.length >= 4,
    modifier = Modifier.testTag("desbloquear_button"),
  ) {
    Text(if (ocupado) "Conferindo…" else "Desbloquear")
  }
  TextButton(onClick = { ajuda = !ajuda }) { Text("Esqueci o PIN") }
  if (ajuda) {
    Text(
      text = TEXTO_ESQUECI_PIN,
      style = MaterialTheme.typography.bodySmall,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 420.dp),
    )
  }
}
