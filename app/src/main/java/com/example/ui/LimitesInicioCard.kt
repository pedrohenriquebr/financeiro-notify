package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.MetaDoDia
import com.example.domain.PainelLimites
import com.example.domain.ProgressoLimite

/**
 * Meta de hoje e limites mais apertados no Início, a partir do painel da aba Limites. Tocar no card
 * abre a aba. Como lá, os textos dizem o que foi registrado, nunca o que ainda se pode gastar.
 */
@Composable
internal fun LimitesInicioCard(
  state: LimitesUiState,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  onAbrirLimites: () -> Unit,
) {
  val painel = state.painel
  val maisApertados = painel.maisApertados
  Card(
    onClick = onAbrirLimites,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("limites_inicio_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      when {
        state.carregando -> TextoSecundario("Carregando limites…")
        painel.limites.isEmpty() -> Convite()
        maisApertados.isEmpty() ->
          TextoSecundario("Todos os limites estão pausados. Toque para ver em Limites.")
        else -> {
          Cabecalho(showSensitive, onToggleSensitive)
          painel.destaqueDoDia?.let { destaque ->
            MetaDoDiaInicio(destaque, showSensitive)
            // Se também está entre os mais apertados, a dívida aparece lá.
            val divida = state.dividas[destaque.limite.id]
            if (divida != null && maisApertados.none { it.limite.id == destaque.limite.id }) {
              DividaAnterior(divida, showSensitive)
            }
            HorizontalDivider()
          }
          MaisApertados(maisApertados, painel, showSensitive, state.dividas)
        }
      }
    }
  }
}

@Composable
private fun Convite() {
  Text(
    text = "Crie seu primeiro limite ou meta",
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.SemiBold,
  )
  TextoSecundario("Acompanhe aqui os gastos confirmados do dia, da semana ou do mês.")
}

@Composable
private fun Cabecalho(showSensitive: Boolean, onToggleSensitive: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = "Limites",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      TextoSecundario("Oficial + confirmado no celular")
    }
    SensitiveToggleButton(
      showSensitive = showSensitive,
      onToggleSensitive = onToggleSensitive,
      tag = "toggle_sensitive_limites_inicio_button",
    )
  }
}

@Composable
private fun MetaDoDiaInicio(destaque: ProgressoLimite, showSensitive: Boolean) {
  val registrado = valor(destaque.confirmadoHojeCentavos, showSensitive)
  val meta = destaque.metaDoDia
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    TextoSecundario(destaque.limite.nome)
    if (meta == MetaDoDia.EnvelopeEsgotado) {
      Text(
        text = "Envelope esgotado",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("inicio_envelope_esgotado"),
      )
    }
    Text(
      text = if (meta is MetaDoDia.Valor) {
        "Hoje: $registrado registrados de ${valor(meta.centavos, showSensitive)}"
      } else {
        "Hoje: $registrado registrados"
      },
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.testTag("inicio_meta_do_dia"),
    )
    if (destaque.aRevisarHojeCentavos > 0L) {
      Text(
        text = "+ ${valor(destaque.aRevisarHojeCentavos, showSensitive)} a revisar",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("inicio_a_revisar"),
      )
    }
  }
}

@Composable
private fun MaisApertados(
  limites: List<ProgressoLimite>,
  painel: PainelLimites,
  showSensitive: Boolean,
  dividas: Map<String, Long>,
) {
  // Com um limite só não há comparação a anunciar.
  if (painel.limites.count { !it.pausado } > 1) {
    Text(
      text = "Mais apertados",
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
    )
  }
  limites.forEach { progresso ->
    val limite = progresso.limite
    Column(modifier = Modifier.testTag("inicio_limite_${limite.id}")) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = limite.nome,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = "${progresso.percentual}%",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Bold,
          color = if (progresso.percentual >= 100) {
            MaterialTheme.colorScheme.error
          } else {
            MaterialTheme.colorScheme.onSurface
          },
        )
      }
      TextoSecundario(
        "${UiFormatters.rotuloPeriodoLimite(limite.periodo)} • " +
          "${valor(progresso.confirmadoCentavos, showSensitive)} registrados de " +
          valor(limite.valorCentavos, showSensitive)
      )
      LinearProgressIndicator(
        progress = { progresso.percentual.coerceAtMost(100) / 100f },
        modifier = Modifier.fillMaxWidth(),
      )
      dividas[limite.id]?.let {
        DividaAnterior(
          centavos = it,
          showSensitive = showSensitive,
          modifier = Modifier.testTag("inicio_divida_${limite.id}"),
        )
      }
    }
  }
}
