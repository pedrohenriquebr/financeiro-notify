package com.example.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.example.domain.FiltroMovimentos
import com.example.domain.GastoPorCategoria
import com.example.domain.MesOficial
import java.time.YearMonth
import kotlin.math.roundToInt

/**
 * Cada barra repete em texto o que mostra. Com os valores ocultos, barras e percentuais continuam.
 * [onAbrirCategoria] recebe o ID da categoria, ou [FiltroMovimentos.SEM_CATEGORIA].
 */
@Composable
fun AnaliseScreen(
  state: AnaliseUiState,
  showSensitive: Boolean,
  onMesAnterior: () -> Unit,
  onProximoMes: () -> Unit,
  onAbrirCategoria: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var parte by rememberSaveable { mutableStateOf(ParteAnalise.CATEGORIAS) }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize()
        .testTag("analise_lista"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "partes") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ParteAnalise.entries.forEach {
            FilterChip(
              selected = it == parte,
              onClick = { parte = it },
              label = { Text(it.rotulo) },
              leadingIcon = iconeDeMarcado(it == parte),
              modifier = Modifier.testTag("analise_parte_${it.name.lowercase()}"),
            )
          }
        }
      }
      if (state.carregando) return@LazyColumn
      if (!state.temRetrato) {
        item(key = "sem_retrato") {
          CartaoDeTexto(
            "Sem retrato",
            "Importe o retrato para ver a análise.",
            "analise_sem_retrato",
          ) { BotaoImportar() }
        }
        return@LazyColumn
      }
      if (!state.configImportada) {
        item(key = "sem_config") {
          CartaoDeTexto(
            "Sem configuração",
            "Importe a configuração para ver os nomes das categorias.",
            "analise_sem_config",
          ) { BotaoImportar() }
        }
      }
      when (parte) {
        ParteAnalise.CATEGORIAS -> {
          item(key = "mes") {
            SeletorDeMes(
              mes = state.mes,
              podeAvancar = state.mes < YearMonth.now(),
              onMesAnterior = onMesAnterior,
              onProximoMes = onProximoMes,
            )
          }
          if (state.categorias.isEmpty()) {
            item(key = "vazio") { TextoSecundario("Nenhum gasto neste mês") }
          }
          val total = state.categorias.sumOf { it.centavos.coerceAtLeast(0L) }
          val maior = state.categorias.maxOfOrNull { it.centavos } ?: 0L
          items(state.categorias, key = { "cat_${it.categoriaId.orEmpty()}" }) { gasto ->
            LinhaDeGasto(gasto, total, maior, showSensitive, onAbrirCategoria)
          }
        }
        ParteAnalise.MESES -> {
          if (state.meses.isEmpty()) {
            item(key = "sem_meses") { TextoSecundario("O retrato não tem transações") }
          }
          val maior = state.meses
            .maxOfOrNull { maxOf(it.entradasCentavos, it.saidasCentavos) } ?: 0L
          items(state.meses.asReversed(), key = { "mes_${it.mes}" }) { mes ->
            LinhaDeMes(mes, maior, showSensitive)
          }
        }
      }
    }
  }
}

@Composable
private fun LinhaDeGasto(
  gasto: GastoPorCategoria,
  total: Long,
  maior: Long,
  showSensitive: Boolean,
  onAbrir: (String) -> Unit,
) {
  val parcela = if (gasto.centavos > 0L && total > 0L) {
    "${percentual(gasto.centavos, total)}% dos gastos"
  } else {
    "estornos cobrem os gastos"
  }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clickable(role = Role.Button, onClickLabel = "Ver transações") {
        onAbrir(gasto.categoriaId ?: FiltroMovimentos.SEM_CATEGORIA)
      }
      .testTag("analise_categoria_${gasto.categoriaId.orEmpty()}")
      .padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(gasto.nome, style = MaterialTheme.typography.titleSmall)
    Text(
      text = "${valor(gasto.centavos, showSensitive)} · $parcela",
      style = MaterialTheme.typography.bodyMedium,
    )
    Barra(gasto.centavos, maior)
  }
}

@Composable
private fun LinhaDeMes(mes: MesOficial, maior: Long, showSensitive: Boolean) {
  CartaoDeTexto(
    UiFormatters.formatarMes(mes.mes),
    "Resultado: " + if (showSensitive) {
      UiFormatters.formatarComSinal(mes.resultadoCentavos)
    } else {
      UiFormatters.VALOR_OCULTO
    },
    "analise_mes_${mes.mes}",
  ) {
    listOf("Entrou" to mes.entradasCentavos, "Saiu" to mes.saidasCentavos).forEach { (nome, v) ->
      Text(
        text = "$nome: ${valor(v, showSensitive)} · ${percentual(v, maior)}% do maior valor",
        style = MaterialTheme.typography.bodyMedium,
      )
      Barra(v, maior)
    }
  }
}

/** Só visual: o texto ao lado já diz o mesmo. */
@Composable
private fun Barra(parte: Long, maior: Long) {
  LinearProgressIndicator(
    progress = { if (maior > 0L) (parte.toFloat() / maior).coerceIn(0f, 1f) else 0f },
    modifier = Modifier
      .fillMaxWidth()
      .clearAndSetSemantics {},
  )
}

private fun percentual(parte: Long, todo: Long): Int =
  if (todo > 0L) (parte * 100.0 / todo).roundToInt() else 0
