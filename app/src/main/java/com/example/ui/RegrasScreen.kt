package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConfigRegraEntity
import com.example.domain.RegraListada
import com.example.domain.RegrasImportadas

/** Entrada da tela de regras em Ajustes. */
@Composable
internal fun RegrasCard(onAbrir: () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("regras_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Regras de categorização",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Regras importadas do desktop, somente para consulta.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = onAbrir,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("abrir_regras_button"),
      ) {
        Text("Ver regras")
      }
    }
  }
}

/** Lista das regras importadas, com busca. Nenhuma ação de edição. */
@Composable
fun RegrasScreen(
  state: RegrasUiState,
  modifier: Modifier = Modifier,
  showSensitive: Boolean = false,
) {
  var busca by rememberSaveable { mutableStateOf("") }
  val visiveis = remember(state.regras, busca) { RegrasImportadas.filtrar(state.regras, busca) }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 680.dp),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      when {
        state.carregando -> item { Aviso("Carregando…") }
        state.regras.isEmpty() -> item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Aviso("Nenhuma regra importada.")
            BotaoImportar()
          }
        }
        else -> {
          item(key = "busca") {
            OutlinedTextField(
              value = busca,
              onValueChange = { busca = it },
              label = { Text("Buscar padrão, categoria ou natureza") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("busca_regras"),
            )
          }
          item(key = "explicacao") {
            Aviso(
              if (state.capturasRecentes == 0) {
                "Sem histórico: nenhuma captura nos últimos ${RegrasImportadas.JANELA_DIAS} dias."
              } else {
                "A contagem considera até ${RegrasImportadas.MAX_CAPTURAS} capturas dos últimos " +
                  "${RegrasImportadas.JANELA_DIAS} dias, uma regra por vez. Não é histórico de " +
                  "aplicação: outra regra de maior prioridade pode vencer."
              }
            )
          }
          if (visiveis.isEmpty()) {
            item(key = "sem_resultado") { Aviso("Nenhuma regra corresponde à busca.") }
          }
          items(visiveis, key = { "regra_${it.regra.id}" }) { item ->
            LinhaRegra(item, state, showSensitive)
          }
        }
      }
    }
  }
}

@Composable
private fun Aviso(texto: String) {
  Text(
    text = texto,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun LinhaRegra(item: RegraListada, state: RegrasUiState, showSensitive: Boolean) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = "${item.regra.padrao} → ${item.categoria}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
      )
      Aviso(
        "${item.natureza} · Prioridade ${item.regra.prioridade} · ${item.tipoPadrao} · " +
          if (item.regra.ativa) "Ativa" else "Inativa"
      )
      Aviso(condicoesDaRegra(item.regra, state.contas, showSensitive))
      if (item.regra.ativa && state.capturasRecentes > 0) {
        val acertos = state.acertos?.get(item.regra.id)
        Aviso(
          when (acertos) {
            null -> "Contando capturas recentes…"
            1 -> "Casa com 1 captura recente"
            else -> "Casa com $acertos capturas recentes"
          }
        )
      }
    }
  }
}

/** Sinal, faixa (sobre o valor absoluto) e conta, na ordem em que o motor confere. */
internal fun condicoesDaRegra(
  regra: ConfigRegraEntity,
  contas: Map<String, String>,
  showSensitive: Boolean,
): String {
  val sinal = when (regra.sinal) {
    -1 -> "Só saídas"
    1 -> "Só entradas"
    else -> "Entradas e saídas"
  }
  fun texto(centavos: Long) = valor(centavos, showSensitive)
  val min = regra.minCentavos
  val max = regra.maxCentavos
  val faixa = when {
    min != null && max != null -> "de ${texto(min)} a ${texto(max)}"
    min != null -> "a partir de ${texto(min)}"
    max != null -> "até ${texto(max)}"
    else -> "qualquer valor"
  }
  val conta = regra.contaId?.let { contas[it] ?: "conta fora do retrato" } ?: "qualquer conta"
  return "$sinal · $faixa · $conta"
}
