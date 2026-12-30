package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import com.example.data.EstadoContaEntity

internal const val EXPLICACAO_SALDO_INFORMADO =
  "O desktop informa a data do último saldo registrado em cada conta. Isso não comprova que a " +
    "conta fechou."

/** Lista de contas ([contaId] null) ou as transações de uma conta ("" = sem conta). */
@Composable
fun ContasScreen(
  state: ContasUiState,
  contaId: String?,
  showSensitive: Boolean,
  onAbrirConta: (contaId: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (state.carregando) return@LazyColumn
      val saldos = state.saldos
      if (saldos == null) {
        item(key = "sem_retrato") {
          CartaoDeTexto(
            "Importe o retrato",
            "Sem retrato do desktop não há contas.",
            "contas_sem_retrato",
          ) { BotaoImportar() }
        }
      } else if (contaId == null) {
        listaDeContas(state, saldos.contas, saldos.totalCentavos, showSensitive, onAbrirConta)
      } else {
        transacoesDaConta(state, saldos.contas.firstOrNull { it.id == contaId }, contaId, showSensitive)
      }
    }
  }
}

private fun LazyListScope.listaDeContas(
  state: ContasUiState,
  contas: List<EstadoContaEntity>,
  totalCentavos: Long,
  showSensitive: Boolean,
  onAbrirConta: (String) -> Unit,
) {
  item(key = "total") {
    CartaoDeValor(
      titulo = "Total",
      detalhe = EXPLICACAO_SALDO_INFORMADO,
      valorTexto = valor(totalCentavos, showSensitive),
      tag = "contas_total",
    )
  }
  items(items = contas, key = { "conta_${it.id}" }) { conta ->
    CartaoDeValor(
      titulo = conta.apelido,
      detalhe = UiFormatters.rotuloConciliacao(conta.conciliadoAte),
      valorTexto = valor(conta.saldoCentavos, showSensitive),
      tag = "conta_${conta.id}",
      onClick = { onAbrirConta(conta.id) },
    )
  }
  val semConta = state.daConta("").size
  if (semConta > 0) {
    item(key = "sem_conta") {
      CartaoDeValor(
        titulo = "Sem conta",
        detalhe = "$semConta transação(ões) sem conta no retrato",
        valorTexto = "",
        tag = "conta_sem",
        onClick = { onAbrirConta("") },
      )
    }
  }
}

private fun LazyListScope.transacoesDaConta(
  state: ContasUiState,
  conta: EstadoContaEntity?,
  contaId: String,
  showSensitive: Boolean,
) {
  item(key = "cabecalho") {
    CartaoDeValor(
      titulo = conta?.apelido ?: "Sem conta",
      detalhe = if (conta != null) {
        UiFormatters.rotuloConciliacao(conta.conciliadoAte)
      } else {
        "Transações sem conta no retrato"
      },
      valorTexto = conta?.let { valor(it.saldoCentavos, showSensitive) }.orEmpty(),
      tag = "conta_cabecalho",
    )
  }
  val transacoes = state.daConta(contaId)
  if (transacoes.isEmpty()) {
    item(key = "vazia") {
      CartaoDeTexto("Nenhuma transação nesta conta", "O retrato importado não traz nenhuma.", "conta_vazia")
    }
  }
  items(items = transacoes, key = { "tx_${it.transacao.id}" }) {
    TransacaoOficialCard(item = it, showSensitive = showSensitive)
  }
}

@Composable
private fun CartaoDeValor(
  titulo: String,
  detalhe: String,
  valorTexto: String,
  tag: String,
  onClick: (() -> Unit)? = null,
) {
  val cores = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
  val modificador = Modifier
    .fillMaxWidth()
    .testTag(tag)
  val conteudo: @Composable () -> Unit = {
    Row(
      modifier = Modifier
        .heightIn(min = 48.dp)
        .padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(titulo, style = MaterialTheme.typography.titleMedium)
        TextoSecundario(detalhe)
      }
      Text(valorTexto, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
  }
  if (onClick != null) {
    Card(onClick = onClick, modifier = modificador, colors = cores) { conteudo() }
  } else {
    Card(modifier = modificador, colors = cores) { conteudo() }
  }
}

/** Aviso de vazio ou de explicação, com ação opcional. */
@Composable
internal fun CartaoDeTexto(
  titulo: String,
  texto: String,
  tag: String,
  acao: (@Composable () -> Unit)? = null,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
      TextoSecundario(texto)
      acao?.invoke()
    }
  }
}
