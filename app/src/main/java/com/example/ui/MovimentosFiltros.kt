package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConfigCategoriaEntity
import com.example.domain.EscolhaCategoria
import com.example.domain.FiltroMovimentos
import com.example.domain.Subtotal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** [contas]: valor do filtro e rótulo. */
@Composable
internal fun FiltrosDeMovimentos(
  filtro: FiltroMovimentos,
  contas: List<Pair<String, String>>,
  categorias: List<ConfigCategoriaEntity>,
  onFiltrar: (FiltroMovimentos) -> Unit,
) {
  val opcoes = remember(categorias) {
    listOf(FiltroMovimentos.SEM_CATEGORIA to "Sem categoria") +
      EscolhaCategoria.opcoes(categorias).map { it.id to it.caminho }
  }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedTextField(
      value = filtro.busca,
      onValueChange = { onFiltrar(filtro.copy(busca = it)) },
      label = { Text("Buscar") },
      singleLine = true,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("busca_movimentos"),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = !filtro.tudo,
        onClick = { onFiltrar(filtro.copy(tudo = false)) },
        label = { Text("Mês") },
        leadingIcon = iconeDeMarcado(!filtro.tudo),
        modifier = Modifier.testTag("periodo_mes_chip"),
      )
      FilterChip(
        selected = filtro.tudo,
        onClick = { onFiltrar(filtro.copy(tudo = true)) },
        label = { Text("Tudo") },
        leadingIcon = iconeDeMarcado(filtro.tudo),
        modifier = Modifier.testTag("periodo_tudo_chip"),
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Escolha(
        rotulo = contas.firstOrNull { it.first == filtro.conta }?.second ?: "Conta",
        opcoes = contas,
        tag = "filtro_conta_button",
        onEscolher = { onFiltrar(filtro.copy(conta = it)) },
        modifier = Modifier.weight(1f),
      )
      Escolha(
        rotulo = opcoes.firstOrNull { it.first == filtro.categoriaId }?.second ?: "Categoria",
        opcoes = opcoes,
        tag = "filtro_categoria_button",
        onEscolher = { onFiltrar(filtro.copy(categoriaId = it)) },
        modifier = Modifier.weight(1f),
      )
    }
    if (filtro.ativo) {
      TextButton(
        onClick = { onFiltrar(FiltroMovimentos(tudo = filtro.tudo)) },
        modifier = Modifier.testTag("limpar_filtros_button"),
      ) {
        Text("Limpar filtros")
      }
    }
  }
}

@Composable
private fun Escolha(
  rotulo: String,
  opcoes: List<Pair<String, String>>,
  tag: String,
  onEscolher: (String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  var aberto by remember { mutableStateOf(false) }
  Box(modifier = modifier) {
    OutlinedButton(
      onClick = { aberto = true },
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .testTag(tag),
    ) {
      Text(rotulo, maxLines = 1)
    }
    DropdownMenu(expanded = aberto, onDismissRequest = { aberto = false }) {
      DropdownMenuItem(
        text = { Text("Todas") },
        onClick = {
          aberto = false
          onEscolher(null)
        },
      )
      opcoes.forEach { (valor, texto) ->
        DropdownMenuItem(
          text = { Text(texto) },
          onClick = {
            aberto = false
            onEscolher(valor)
          },
        )
      }
    }
  }
}

/** Separado do total do período: soma só o que os filtros deixaram. */
@Composable
internal fun ResultadoFiltradoCard(quantidade: Int, subtotal: Subtotal, showSensitive: Boolean) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("resultado_filtrado"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text("Resultado filtrado: $quantidade", style = MaterialTheme.typography.titleSmall)
      InfoRow("Entradas", valor(subtotal.entradasCentavos, showSensitive))
      InfoRow("Saídas", valor(subtotal.saidasCentavos, showSensitive))
    }
  }
}

private val FORMATO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
internal fun CabecalhoDoDia(dia: LocalDate, subtotal: Subtotal, showSensitive: Boolean) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("dia_$dia"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = dia.format(FORMATO_DIA),
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.weight(1f),
    )
    TextoSecundario(
      "Entradas ${valor(subtotal.entradasCentavos, showSensitive)} • " +
        "Saídas ${valor(subtotal.saidasCentavos, showSensitive)}"
    )
  }
}
