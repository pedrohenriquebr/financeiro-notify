package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.CifraCanal

/** Pareamento com o desktop e chave da cifra dos envios. */
@Composable
internal fun CifraCanalCard(
  state: CifraUiState,
  onPublicar: () -> Unit,
  onTrocarPar: () -> Unit,
  onToggle: (Boolean) -> Unit,
  onConfirmar: (String) -> Unit,
  onRecusar: (String) -> Unit,
) {
  val prefs = state.prefs
  val par = prefs.par
  var confirmarTroca by rememberSaveable { mutableStateOf(false) }
  val podePublicar = state.driveConectado && !state.ocupado

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("cifra_canal_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Cifra do canal",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Nota(
        "Cifra as decisões e os extratos enviados, para só o desktop pareado ler. Os lotes de notificações continuam sendo enviados em claro. A importação em claro continua aceita.",
      )

      if (par == null) {
        Text("Este celular ainda não tem chave.", style = MaterialTheme.typography.bodyMedium)
      } else {
        Fingerprint("Chave deste celular", par.publicaSpki, "cifra_fingerprint_celular")
        Nota(
          if (par.protegidaPeloAndroid) {
            "Chave privada protegida pelo Android."
          } else {
            "Chave privada guardada cifrada, usada na memória."
          }
        )
        if (prefs.publicadoEmMs == null) {
          Nota("A chave pública ainda não foi publicada no Drive.")
        } else {
          InfoRow("Publicada em", UiFormatters.formatarDataHora(prefs.publicadoEmMs))
          Nota(
            "No Google Drive, compartilhe o arquivo ${com.example.sync.CifraDoCanal.NOME_PAREAMENTO} como Leitor com a conta usada no desktop.",
          )
        }
      }
      OutlinedButton(
        onClick = onPublicar,
        enabled = podePublicar,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("cifra_publicar_button"),
      ) {
        Text(if (par == null) "Gerar e publicar chave" else "Publicar de novo")
      }
      if (par != null) {
        TextButton(
          onClick = { confirmarTroca = true },
          enabled = podePublicar,
          modifier = Modifier.testTag("cifra_trocar_button"),
        ) {
          Text("Trocar o par deste celular")
        }
      }
      if (!state.driveConectado) Nota("Conecte o Google Drive para publicar a chave.")

      val desktop = prefs.publicaDesktop
      if (desktop != null) {
        Fingerprint("Chave do desktop", desktop, "cifra_fingerprint_desktop")
      } else if (prefs.publicaDesktopPendente == null) {
        Nota("A chave do desktop chega junto com a configuração, depois que ele ler a deste celular.")
      }

      prefs.publicaDesktopPendente?.let { pendente ->
        Text(
          text = if (desktop == null) {
            "Chegou uma chave do desktop. Confira se o código é igual ao mostrado lá."
          } else {
            "Chegou uma chave do desktop diferente da confirmada. Só aceite se você a trocou."
          },
          color = MaterialTheme.colorScheme.error,
          fontWeight = FontWeight.SemiBold,
        )
        Fingerprint("Chave nova", pendente, "cifra_fingerprint_pendente")
        Button(
          onClick = { onConfirmar(pendente) },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("cifra_confirmar_button"),
        ) {
          Text("O código confere: confirmar")
        }
        OutlinedButton(
          onClick = { onRecusar(pendente) },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("cifra_recusar_button"),
        ) {
          Text("Recusar")
        }
      }

      LinhaComChave(
        titulo = "Cifrar envios",
        descricao = "Decisões e extratos. Exige a chave publicada e a do desktop confirmada.",
        ligado = prefs.ligada,
        onMudar = onToggle,
        tag = "switch_cifra_canal",
        habilitado = prefs.ligada || prefs.pareamentoCompleto,
      )
      if (prefs.ligada && !prefs.pareamentoCompleto) {
        Text(
          text = "Pareamento incompleto: decisões e extratos não estão sendo enviados.",
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      prefs.erro?.let {
        Text(
          text = it,
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.testTag("cifra_erro"),
        )
      }
    }
  }

  if (confirmarTroca) {
    AlertDialog(
      onDismissRequest = { confirmarTroca = false },
      title = { Text("Trocar o par?") },
      text = {
        Text("A chave atual é apagada. Arquivos cifrados para ela deixam de abrir até o desktop usar a nova.")
      },
      confirmButton = {
        TextButton(onClick = {
          confirmarTroca = false
          onTrocarPar()
        }) { Text("Trocar") }
      },
      dismissButton = {
        TextButton(onClick = { confirmarTroca = false }) { Text("Cancelar") }
      },
    )
  }
}

@Composable
private fun Nota(texto: String) {
  Text(
    text = texto,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun Fingerprint(titulo: String, spki: String, tag: String) {
  val codigo = runCatching { CifraCanal.fingerprint(spki) }.getOrDefault("indisponível")
  Column(modifier = Modifier.testTag(tag)) {
    Text(titulo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    Text(codigo, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
  }
}
