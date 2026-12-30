package com.example.ui.painel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.UiFormatters
import com.example.ui.theme.financeiro

/*
 * Componentes do painel, ainda sem uso em nenhuma tela. Estimado, desconhecido e desatualizado
 * têm sempre texto e ícone, não só cor. O que é "desatualizado" quem decide é o chamador.
 */

/** Situação da lista ou do card que os componentes mostram. */
sealed interface EstadoPainel<out T> {
  data object Carregando : EstadoPainel<Nothing>
  data object Vazio : EstadoPainel<Nothing>
  data class Erro(val mensagem: String) : EstadoPainel<Nothing>
  data class Pronto<T>(val dados: T) : EstadoPainel<T>
}

@Composable
internal fun <T> ConteudoPainel(
  estado: EstadoPainel<T>,
  modifier: Modifier = Modifier,
  conteudo: @Composable (T) -> Unit,
) {
  when (estado) {
    EstadoPainel.Carregando -> CircularProgressIndicator(
      modifier = modifier
        .testTag("painel_carregando")
        .semantics { contentDescription = "Carregando" },
    )
    EstadoPainel.Vazio -> Text(
      text = "Nada para mostrar.",
      style = MaterialTheme.typography.bodyMedium,
      modifier = modifier.testTag("painel_vazio"),
    )
    is EstadoPainel.Erro -> Text(
      text = "Erro: ${estado.mensagem}",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.error,
      modifier = modifier.testTag("painel_erro"),
    )
    is EstadoPainel.Pronto -> conteudo(estado.dados)
  }
}

/** O card é um só nó para o TalkBack: lê título, valor e marcas de uma vez. */
@Composable
internal fun CardPainel(tag: String, modifier: Modifier = Modifier, conteudo: @Composable () -> Unit) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag(tag)
      .semantics(mergeDescendants = true) {},
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { conteudo() }
  }
}

@Composable
internal fun Marca(icone: ImageVector, texto: String, cor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icone, contentDescription = null, tint = cor, modifier = Modifier.size(16.dp))
    Text(texto, style = MaterialTheme.typography.labelSmall, color = cor)
  }
}

@Composable
internal fun MarcaDesatualizado(desatualizado: Boolean) {
  if (desatualizado) Marca(Icons.Rounded.History, "Desatualizado", MaterialTheme.financeiro.alerta)
}

/** Oculto não revela valor; null é desconhecido, nunca zero. */
internal fun textoValor(centavos: Long?, showSensitive: Boolean): String = when {
  centavos == null -> "Valor desconhecido"
  !showSensitive -> UiFormatters.VALOR_OCULTO
  else -> UiFormatters.formatarSaldo(centavos)
}
