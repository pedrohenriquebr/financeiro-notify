package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.Movimento
import com.example.domain.ResumoMovimentos
import com.example.ui.theme.AmberReview
import com.example.ui.theme.AmberReviewContainer
import kotlin.math.abs

@Composable
fun MovimentosScreen(
  state: MovimentosUiState,
  showSensitive: Boolean,
  onMesAnterior: () -> Unit,
  onProximoMes: () -> Unit,
  onToggleSensitive: () -> Unit,
  onAbrirDetalhe: (registroId: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "mes") {
        SeletorDeMes(
          state = state,
          onMesAnterior = onMesAnterior,
          onProximoMes = onProximoMes,
        )
      }

      val resumo = state.resumo
      if (resumo != null) {
        item(key = "totais") {
          TotaisCard(resumo = resumo, showSensitive = showSensitive)
        }

        item(key = "lista_header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Capturas do mês: ${resumo.movimentos.size}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Fora da soma: ${resumo.quantidadeForaDaSoma}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            SensitiveToggleButton(
              showSensitive = showSensitive,
              onToggleSensitive = onToggleSensitive,
            )
          }
        }

        if (resumo.movimentos.isEmpty()) {
          item(key = "mes_vazio") { MesVazioCard() }
        } else {
          items(items = resumo.movimentos, key = { it.registro.id }) { movimento ->
            CaptureItemCard(
              record = movimento.registro,
              showSensitive = showSensitive,
              nota = notaDoMovimento(movimento),
              classificacao = movimento.decisao?.let(UiFormatters::rotuloDecisao),
              onClick = { onAbrirDetalhe(movimento.registro.id) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SeletorDeMes(
  state: MovimentosUiState,
  onMesAnterior: () -> Unit,
  onProximoMes: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = onMesAnterior,
      modifier = Modifier.testTag("mes_anterior_button"),
    ) {
      Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mês anterior")
    }
    Text(
      text = UiFormatters.formatarMes(state.mes),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      textAlign = TextAlign.Center,
      modifier = Modifier
        .weight(1f)
        .testTag("mes_selecionado"),
    )
    IconButton(
      onClick = onProximoMes,
      enabled = state.podeAvancar,
      modifier = Modifier.testTag("proximo_mes_button"),
    ) {
      Icon(Icons.Rounded.ChevronRight, contentDescription = "Próximo mês")
    }
  }
}

@Composable
private fun TotaisCard(resumo: ResumoMovimentos, showSensitive: Boolean) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("totais_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = AmberReviewContainer,
      ) {
        Text(
          text = "Prévia, não conciliado",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = AmberReview,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }

      LinhaTotal("Entradas", resumo.entradasCentavos, showSensitive)
      // Estornos acima das saídas deixam o líquido positivo para o usuário.
      LinhaTotal("Saídas", -resumo.saidasCentavos, showSensitive)
      if (resumo.estornosCentavos != 0L) {
        Text(
          text = if (showSensitive) {
            val estornos = UiFormatters.formatarCentavos(resumo.estornosCentavos, "BRL", null)
            "Saídas já descontam $estornos em estornos"
          } else {
            "Saídas já descontam estornos"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (resumo.aplicacoesCentavos != 0L) {
        LinhaTotal("Aplicações (fora das saídas)", -resumo.aplicacoesCentavos, showSensitive)
      }
    }
  }
}

/** [centavosComSinal]: positivo entra na conta, negativo sai. */
@Composable
private fun LinhaTotal(rotulo: String, centavosComSinal: Long, showSensitive: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = rotulo,
      style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = if (showSensitive) {
        UiFormatters.formatarCentavos(
          centavos = abs(centavosComSinal),
          moeda = "BRL",
          sinal = centavosComSinal.compareTo(0L),
        )
      } else {
        UiFormatters.VALOR_OCULTO
      },
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun MesVazioCard() {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("mes_vazio_card"),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Nenhuma captura neste mês",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
      )
      Text(
        text = "Isso não prova que não houve transações. Registros já removidos na limpeza de enviados também não aparecem.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

internal fun notaDoMovimento(movimento: Movimento): String? = when {
  !movimento.somado -> movimento.motivosForaDaSoma.joinToString(
    separator = "; ",
    prefix = "Fora da soma: ",
    transform = UiFormatters::rotuloMotivoForaDaSoma,
  )
  movimento.aplicacao -> "Somada à parte, fora das saídas"
  else -> null
}
