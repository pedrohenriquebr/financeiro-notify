package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.NotificationRecordEntity
import com.example.domain.Movimento
import com.example.domain.NaturezaMovimento
import com.example.domain.OpcaoCategoria

/** Tela secundária de um aviso, aberta de Movimentos ou de Revisar. */
@Composable
fun DetalheScreen(
  state: DetalheUiState,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  onConfirmar: (NotificationRecordEntity, NaturezaMovimento, OpcaoCategoria?) -> Unit,
  onIgnorar: (NotificationRecordEntity) -> Unit,
  onDesfazer: (NotificationRecordEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (state.carregando) return

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    val largura = Modifier
      .widthIn(max = 680.dp)
      .fillMaxSize()
    val movimento = state.movimento
    if (movimento == null) {
      Text("Este aviso não está mais no celular.", modifier = largura.padding(16.dp))
    } else {
      val registro = movimento.registro
      SeletorDecisao(
        registro = registro,
        escolha = state.escolha,
        decisaoAtual = movimento.decisao,
        onConfirmar = { natureza, categoria -> onConfirmar(registro, natureza, categoria) },
        onIgnorar = { onIgnorar(registro) },
        modifier = largura,
      ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          SensitiveToggleButton(
            showSensitive = showSensitive,
            onToggleSensitive = onToggleSensitive,
          )
        }
        AvisoCard(registro = registro, showSensitive = showSensitive)
        state.oficial?.let { oficial ->
          Column(
            modifier = Modifier.testTag("detalhe_oficial"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text("Transação no extrato", style = MaterialTheme.typography.titleSmall)
            TransacaoOficialCard(item = oficial, showSensitive = showSensitive)
          }
        }
        DecisaoCard(movimento = movimento, onDesfazer = { onDesfazer(registro) })
      }
    }
  }
}

@Composable
private fun AvisoCard(registro: NotificationRecordEntity, showSensitive: Boolean) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("detalhe_aviso_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      CabecalhoDoAviso(registro = registro, showSensitive = showSensitive)
      InfoRow(label = "Situação", value = UiFormatters.rotuloSituacao(registro.situacao))
      Text(
        text = if (showSensitive) {
          listOf(registro.titulo, registro.texto).filter { it.isNotBlank() }.joinToString("\n")
        } else {
          "Texto oculto — toque em Mostrar para visualizar"
        },
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("detalhe_texto"),
      )
    }
  }
}

@Composable
private fun DecisaoCard(movimento: Movimento, onDesfazer: () -> Unit) {
  val decisao = movimento.decisao
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("detalhe_decisao_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = decisao?.let(UiFormatters::rotuloDecisao) ?: "Sem decisão",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("detalhe_decisao"),
      )
      Text(
        text = notaDoMovimento(movimento) ?: "Entra nos totais do mês",
        style = MaterialTheme.typography.bodyMedium,
      )
      if (decisao != null) {
        Text(
          text = "Salvo no celular. Vale para todos os avisos repetidos deste movimento.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = onDesfazer,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("desfazer_decisao_button"),
        ) {
          Text("Desfazer decisão")
        }
      }
    }
  }
}
