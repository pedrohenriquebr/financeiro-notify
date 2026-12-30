package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.domain.TipoEventoDecisao

@Composable
fun DecisoesDesktopScreen(
  state: DecisoesDesktopUiState,
  showSensitive: Boolean,
  onAbrirDetalhe: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize()
        .testTag("decisoes_desktop_lista"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (state.carregando) return@LazyColumn
      if (state.vazio) {
        item(key = "vazio") {
          CartaoDeTexto(
            "Sem situação",
            "O retrato não traz situação de decisões",
            "decisoes_desktop_vazio",
          )
        }
        return@LazyColumn
      }
      // "Enviado" não é "aplicado": só o retrato diz o que o desktop fez.
      listOf(
        "Rejeitadas" to state.rejeitadas,
        "Pendentes" to state.pendentes,
        "Aplicadas" to state.aplicadas,
      ).forEach { (titulo, itens) ->
        item(key = "titulo_$titulo") {
          Text(
            text = "$titulo (${itens.size})",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
              .semantics { heading() }
              .testTag("decisoes_secao_${titulo.lowercase()}"),
          )
        }
        items(itens, key = { "${titulo}_${it.eventoId}" }) {
          ItemDaDecisao(it, showSensitive, onAbrirDetalhe)
        }
      }
    }
  }
}

@Composable
private fun ItemDaDecisao(
  item: ItemDecisaoDesktop,
  showSensitive: Boolean,
  onAbrirDetalhe: (String) -> Unit,
) {
  val evento = item.evento
  val registro = item.registro
  val titulo = when {
    evento == null -> "Decisão que não está neste celular"
    evento.tipo == TipoEventoDecisao.DESFEITO.codigo -> "Decisão desfeita"
    else -> UiFormatters.rotuloDecisao(evento)
  }
  val descricao = if (registro == null) {
    "O registro não está neste celular."
  } else {
    val valor = if (showSensitive) {
      UiFormatters.formatarCentavos(registro.valorCentavos, registro.moeda, registro.sinal)
    } else {
      UiFormatters.VALOR_OCULTO
    }
    val nome = registro.estabelecimento?.takeIf { showSensitive }
    listOfNotNull(
      nome,
      valor,
      UiFormatters.rotuloBanco(registro.banco),
      UiFormatters.formatarDataHora(registro.quandoMs),
    ).joinToString(" · ")
  }
  CartaoDeTexto(titulo, descricao, "decisao_desktop_${item.eventoId}") {
    item.motivo?.takeIf { it.isNotBlank() }?.let {
      Text("Motivo: $it", style = MaterialTheme.typography.bodyMedium)
    }
    if (registro != null) {
      TextButton(
        onClick = { onAbrirDetalhe(registro.id) },
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("abrir_decisao_${item.eventoId}"),
      ) {
        Text("Abrir detalhe")
      }
    }
  }
}
