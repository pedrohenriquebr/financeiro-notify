package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.NotificationRecordEntity
import com.example.domain.NaturezaMovimento
import com.example.domain.OpcaoCategoria
import com.example.domain.Pendencia
import com.example.domain.TipoPendencia

/** Uma pendência por vez. */
@Composable
fun RevisarScreen(
  state: RevisarUiState,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  onConfirmar: (NotificationRecordEntity, NaturezaMovimento, OpcaoCategoria?) -> Unit,
  onIgnorar: (NotificationRecordEntity) -> Unit,
  onDecidirDepois: (Pendencia) -> Unit,
  onAbrirDetalhe: (registroId: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (state.carregando) return
  val pendencia = state.atual

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    val largura = Modifier
      .widthIn(max = 680.dp)
      .fillMaxSize()
    if (pendencia == null) {
      Column(
        modifier = largura
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        NadaParaRevisarCard(configImportada = state.escolha.configImportada)
      }
    } else {
      // Outra pendência começa do topo e sem as escolhas da anterior.
      key(pendencia.grupoId) {
        SeletorDecisao(
          registro = pendencia.registro,
          escolha = state.escolha,
          decisaoAtual = null,
          onConfirmar = { natureza, categoria ->
            onConfirmar(pendencia.registro, natureza, categoria)
          },
          onIgnorar = { onIgnorar(pendencia.registro) },
          modifier = largura,
          acaoDepois = {
            TextButton(
              onClick = { onDecidirDepois(pendencia) },
              enabled = state.total > 1,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("decidir_depois_button"),
            ) {
              Text("Decidir depois")
            }
          },
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${state.total} para revisar",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier
                .weight(1f)
                .testTag("contador_pendencias"),
            )
            SensitiveToggleButton(
              showSensitive = showSensitive,
              onToggleSensitive = onToggleSensitive,
            )
          }

          if (state.decididas > 0) {
            val sessao = state.decididas + state.total
            Column(modifier = Modifier.testTag("progresso_sessao")) {
              TextoSecundario("${state.decididas} de $sessao decididas nesta sessão")
              LinearProgressIndicator(
                progress = { state.decididas.toFloat() / sessao },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }

          PendenciaCard(
            pendencia = pendencia,
            showSensitive = showSensitive,
            onAbrirDetalhe = { onAbrirDetalhe(pendencia.registro.id) },
          )

          if (state.total <= 1) {
            TextoSecundario("É a última pendência. Ela continua aqui até você decidir.")
          }
        }
      }
    }
  }
}

@Composable
private fun PendenciaCard(
  pendencia: Pendencia,
  showSensitive: Boolean,
  onAbrirDetalhe: () -> Unit,
) {
  val registro = pendencia.registro
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("pendencia_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      CabecalhoDoAviso(registro = registro, showSensitive = showSensitive)
      if (pendencia.tipo == TipoPendencia.CONFERIR) {
        val motivos = pendencia.motivos.joinToString(
          separator = "; ",
          transform = UiFormatters::rotuloMotivoForaDaSoma,
        )
        AvisoAmbar(
          texto = "Conferir: $motivos. Você pode ignorar ou classificar, mas o valor continua " +
            "fora da soma.",
          modifier = Modifier.testTag("conferir_aviso"),
        )
      }
      TextButton(
        onClick = onAbrirDetalhe,
        modifier = Modifier.testTag("ver_aviso_button"),
      ) {
        Text("Ver aviso completo")
      }
    }
  }
}

/**
 * Valor, estabelecimento, banco e data. O estabelecimento aparece mesmo com os valores ocultos,
 * porque sem ele não há como classificar; o título fica oculto, pois pode trazer o valor.
 */
@Composable
internal fun CabecalhoDoAviso(registro: NotificationRecordEntity, showSensitive: Boolean) {
  Text(
    text = if (showSensitive) {
      UiFormatters.formatarCentavos(registro.valorCentavos, registro.moeda, registro.sinal)
    } else {
      UiFormatters.VALOR_OCULTO
    },
    style = MaterialTheme.typography.headlineSmall,
    fontWeight = FontWeight.Bold,
    color = corDoValor(registro.sinal, showSensitive),
  )
  val tipo = UiFormatters.rotuloTipo(registro.tipo)
  Text(
    text = registro.estabelecimento
      ?: registro.titulo.takeIf { showSensitive && it.isNotBlank() }
      ?: tipo,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.SemiBold,
  )
  Text(
    text = "${UiFormatters.rotuloBanco(registro.banco)} • $tipo",
    style = MaterialTheme.typography.bodyMedium,
  )
  Text(
    text = UiFormatters.formatarDataHora(registro.quandoMs),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun NadaParaRevisarCard(configImportada: Boolean) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("nada_para_revisar_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Nada para revisar",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Os próximos avisos capturados aparecem aqui. Para corrigir uma decisão, " +
          "abra o item em Movimentos.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (!configImportada) {
        Text(
          text = "Para escolher categorias, importe a configuração em Ajustes.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BotaoImportar()
      }
    }
  }
}
