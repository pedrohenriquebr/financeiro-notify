package com.example.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Abre Ajustes → Dados, onde ficam as importações. null = sem navegação (testes de uma tela só). */
val LocalAbrirImportacao = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Para estados vazios que só se resolvem importando um arquivo. */
@Composable
internal fun BotaoImportar(modifier: Modifier = Modifier) {
  val abrir = LocalAbrirImportacao.current ?: return
  OutlinedButton(
    onClick = abrir,
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag("importar_vazio_button"),
  ) {
    Text("Abrir importação")
  }
}
