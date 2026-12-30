package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
private fun BlocoPainel(titulo: String, tag: String, conteudo: @Composable () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = titulo,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      conteudo()
    }
  }
}

@Composable
internal fun SemSaldosCard() {
  BlocoPainel("Saldo e contas", "painel_sem_saldos") {
    TextoSecundario("Importe o retrato do desktop para ver o saldo e as contas.")
    BotaoImportar()
  }
}

/** Mês oficial. Sem retrato não mostra zero nenhum. */
@Composable
internal fun MesOficialCard(
  painel: PainelUiState?,
  showSensitive: Boolean,
  onAbrirAnalise: () -> Unit = {},
) {
  BlocoPainel("Mês oficial", "painel_mes") {
    val mes = painel?.mesOficial
    if (mes == null) {
      TextoSecundario("Sem retrato")
      return@BlocoPainel
    }
    if (mes.transacoes.isEmpty()) {
      TextoSecundario("Nenhuma transação oficial neste mês")
    } else {
      InfoRow("Entrou", valor(mes.entradasCentavos, showSensitive))
      InfoRow("Saiu", valor(mes.saidasCentavos, showSensitive))
      InfoRow(
        "Resultado",
        if (showSensitive) {
          UiFormatters.formatarComSinal(mes.entradasCentavos - mes.saidasCentavos)
        } else {
          UiFormatters.VALOR_OCULTO
        },
      )
    }
    val orcamento = painel.orcamento
    if (orcamento == null || !orcamento.temPlanejado) {
      TextoSecundario("Sem planejado para este mês")
    } else {
      Text(
        text = "Despesas: ${valor(orcamento.realizadoCentavos, showSensitive)} de " +
          "${valor(orcamento.planejadoCentavos, showSensitive)} planejados",
        style = MaterialTheme.typography.bodyMedium,
      )
      if (orcamento.planejadoCentavos > 0L) {
        LinearProgressIndicator(
          progress = {
            (orcamento.realizadoCentavos.toFloat() / orcamento.planejadoCentavos).coerceIn(0f, 1f)
          },
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
    TextButton(
      onClick = onAbrirAnalise,
      modifier = Modifier
        .heightIn(min = 48.dp)
        .testTag("abrir_analise_button"),
    ) {
      Text("Análise por categoria e mês")
    }
  }
}

/** Linha separada do oficial; as duas nunca são somadas. */
@Composable
internal fun PreviaForaDoExtratoCard(painel: PainelUiState?, showSensitive: Boolean) {
  BlocoPainel("Prévia fora do extrato", "painel_previa") {
    val previa = painel?.previa
    if (previa == null || previa.movimentos.isEmpty()) {
      TextoSecundario("Nenhuma captura neste mês")
    } else {
      InfoRow("Entradas", valor(previa.entradasCentavos, showSensitive))
      InfoRow("Saídas", valor(previa.saidasCentavos, showSensitive))
      TextoSecundario("Prévia das capturas. Não somar ao mês oficial.")
    }
  }
}

@Composable
internal fun PrecisaDeVoceCard(itens: List<ItemPrecisa>, onAbrir: (DestinoPainel) -> Unit) {
  if (itens.isEmpty()) return
  BlocoPainel("Precisa de você", "painel_precisa") {
    itens.forEach { item ->
      TextButton(
        onClick = { onAbrir(item.destino) },
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("precisa_${item.destino.name.lowercase()}"),
      ) {
        Text(item.texto, modifier = Modifier.fillMaxWidth())
      }
    }
  }
}
