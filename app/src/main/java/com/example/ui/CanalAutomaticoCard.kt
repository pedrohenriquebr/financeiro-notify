package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CanalAutomaticoPrefs
import com.example.data.QuedaBruscaPendente
import com.example.sync.CaixaCanal

/** Caixas do canal no Drive, chave do automático e resultado da última conferência. */
@Composable
internal fun CanalAutomaticoCard(
  canal: CanalAutomaticoPrefs,
  driveConectado: Boolean,
  ocupado: Boolean,
  /** Versão do retrato em uso; null antes da primeira importação. */
  estadoVersaoAtual: Long?,
  onCriarCaixas: () -> Unit,
  onToggle: (Boolean) -> Unit,
  onConfirmarQuedaBrusca: (QuedaBruscaPendente) -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("canal_automatico_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Canal automático",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Traz sozinho a configuração e o retrato do desktop, por dois arquivos fixos na pasta do app no Google Drive (as caixas). A importação manual continua disponível.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Text(
        text = if (canal.caixasCriadas) "Caixas criadas" else "Caixas não criadas",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testTag("canal_caixas_estado"),
      )
      if (canal.caixasCriadas) {
        CaixaCanal.entries.forEach {
          Text(text = it.nomeArquivo, style = MaterialTheme.typography.bodySmall)
        }
        InfoRow("Conferidas em", UiFormatters.formatarDataHora(canal.caixasVerificadasEmMs))
      }
      TextoDeErro(canal.erroCaixas, tag = "canal_caixas_erro")
      OutlinedButton(
        onClick = onCriarCaixas,
        enabled = driveConectado && !ocupado,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("criar_caixas_button"),
      ) {
        Text(if (canal.caixasCriadas) "Conferir caixas" else "Criar caixas")
      }
      if (!driveConectado) {
        Text(
          text = "Conecte o Google Drive para criar as caixas.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (canal.caixasCriadas) {
        Text(
          text = "No Google Drive, compartilhe cada um dos dois arquivos como Editor com a conta de serviço do canal. Se uma caixa for recriada, o automático desliga: compartilhe de novo antes de religar.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      LinhaComChave(
        titulo = "Importar automaticamente",
        descricao = "Ligue só depois de compartilhar as duas caixas e de concluir o teste real do canal. Confere ao abrir o app e a cada 6 horas, com internet.",
        ligado = canal.ligado,
        onMudar = onToggle,
        tag = "switch_canal_automatico",
        habilitado = canal.ligado || canal.caixasCriadas,
      )

      if (canal.ultimaVerificacaoMs != null || canal.resultadoConfig != null || canal.resultadoEstado != null) {
        InfoRow("Última conferência", UiFormatters.formatarDataHora(canal.ultimaVerificacaoMs))
        InfoRow("Última importação", UiFormatters.formatarDataHora(canal.ultimaImportacaoMs))
        Column(
          modifier = Modifier.testTag("canal_resultado"),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          canal.resultadoConfig?.let {
            Text("Configuração: $it", style = MaterialTheme.typography.bodySmall)
          }
          canal.resultadoEstado?.let {
            Text("Retrato: $it", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
      TextoDeErro(canal.ultimoErro, tag = "canal_erro")

      // Uma importação manual pode já ter resolvido a pendência.
      canal.quedaBrusca
        ?.takeIf { estadoVersaoAtual == null || it.estadoVersao > estadoVersaoAtual }
        ?.let { queda ->
          Text(
            text = "O retrato versão ${queda.estadoVersao} tem bem menos transações: " +
              "${queda.transacoesAntes} → ${queda.transacoesDepois}. Ele não foi importado.",
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("canal_queda_brusca"),
          )
          Button(
            onClick = { onConfirmarQuedaBrusca(queda) },
            enabled = !ocupado,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("confirmar_queda_brusca_button"),
          ) {
            Text("Importar mesmo assim")
          }
        }
    }
  }
}

@Composable
private fun TextoDeErro(erro: String?, tag: String) {
  if (erro.isNullOrBlank()) return
  Text(
    text = erro,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.error,
    modifier = Modifier.testTag(tag),
  )
}
