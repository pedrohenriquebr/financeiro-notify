package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ResumoOficial
import java.time.LocalDate
import com.example.domain.FiltroMovimentos
import com.example.domain.FiltragemMovimentos
import com.example.data.ConfigCategoriaEntity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import com.example.domain.TransacaoOficial

/** Itens da lista de Movimentos quando a fonte é o retrato do desktop. */
internal fun LazyListScope.movimentosOficiais(
  state: OficiaisUiState,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  filtro: FiltroMovimentos = FiltroMovimentos(),
  categorias: List<ConfigCategoriaEntity> = emptyList(),
) {
  if (state.carregando) return
  val resumo = state.resumo
  if (resumo == null) {
    item(key = "oficial_sem_retrato") {
      AvisoOficialCard(
        titulo = "Nenhum retrato importado",
        texto = "Importe o arquivo do desktop em Ajustes → Dados para ver as transações oficiais.",
        tag = "oficial_sem_retrato_card",
      )
    }
    item(key = "oficial_importar") { BotaoImportar() }
    return
  }

  item(key = "oficial_totais") {
    TotaisOficiaisCard(resumo = resumo, showSensitive = showSensitive)
  }

  item(key = "oficial_lista_header") {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = (if (state.tudo) "Transações: " else "Transações do mês: ") + resumo.transacoes.size,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.weight(1f),
      )
      SensitiveToggleButton(
        showSensitive = showSensitive,
        onToggleSensitive = onToggleSensitive,
      )
    }
  }

  if (resumo.transacoes.isEmpty()) {
    item(key = "oficial_mes_vazio") {
      AvisoOficialCard(
        titulo = "Nenhuma transação oficial neste mês",
        texto = "O retrato importado não tem transações neste mês. Um retrato mais novo pode ter.",
        tag = "oficial_mes_vazio_card",
      )
    }
  } else {
    val visiveis =
      FiltragemMovimentos.oficiais(resumo.transacoes, filtro, categorias, showSensitive)
    if (filtro.ativo) {
      item(key = "oficial_resultado_filtrado") {
        ResultadoFiltradoCard(
          quantidade = visiveis.size,
          subtotal = FiltragemMovimentos.subtotalOficiais(visiveis),
          showSensitive = showSensitive,
        )
      }
    }
    visiveis.groupBy { it.transacao.data }.forEach { (data, doDia) ->
      item(key = "oficial_dia_$data") {
        CabecalhoDoDia(
          LocalDate.parse(data),
          FiltragemMovimentos.subtotalOficiais(doDia),
          showSensitive,
        )
      }
      items(items = doDia, key = { "oficial:${it.transacao.id}" }) { item ->
        TransacaoOficialCard(item = item, showSensitive = showSensitive)
      }
    }
  }
}

@Composable
private fun TotaisOficiaisCard(resumo: ResumoOficial, showSensitive: Boolean) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("totais_oficiais_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      LinhaTotal("Entradas", resumo.entradasCentavos, showSensitive)
      LinhaTotal("Saídas", -resumo.saidasCentavos, showSensitive)
      if (resumo.quantidadeTransferencias > 0) {
        Text(
          text = "Transferências fora dos totais: ${resumo.quantidadeTransferencias}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
internal fun TransacaoOficialCard(item: TransacaoOficial, showSensitive: Boolean) {
  val transacao = item.transacao
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("transacao_oficial_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      RotuloDeFonte(
        texto = item.rotuloFonte,
        icone = if (item.emQuarentena) {
          Icons.Rounded.WarningAmber
        } else {
          Icons.Rounded.AccountBalance
        },
        cor = if (item.emQuarentena) {
          MaterialTheme.colorScheme.error
        } else {
          MaterialTheme.colorScheme.primary
        },
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (showSensitive) {
            transacao.descricao.ifBlank { "Sem descrição" }
          } else {
            "Descrição oculta"
          },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = if (showSensitive) {
            UiFormatters.formatarComSinal(transacao.valorCentavos)
          } else {
            UiFormatters.VALOR_OCULTO
          },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = corDoValor(transacao.valorCentavos.compareTo(0L), showSensitive),
        )
      }
      Text(
        text = "${UiFormatters.formatarData(transacao.data)} • ${item.conta ?: "Sem conta"}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = item.categoria ?: "Sem categoria",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )
      if (transacao.transferencia) {
        Text(
          text = "Transferência, fora dos totais",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

@Composable
private fun AvisoOficialCard(titulo: String, texto: String, tag: String) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = titulo,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
      )
      Text(
        text = texto,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Ícone e texto: a diferença entre prévia e oficial não depende só da cor. */
@Composable
internal fun RotuloDeFonte(texto: String, icone: ImageVector, cor: Color) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icone, contentDescription = null, tint = cor, modifier = Modifier.size(14.dp))
    Text(texto, style = MaterialTheme.typography.labelSmall, color = cor)
  }
}
