package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.MotivoForaDaSoma
import com.example.domain.Movimento
import com.example.domain.ResumoMovimentos
import com.example.ui.theme.financeiro
import java.time.YearMonth
import java.time.ZoneId
import com.example.domain.FiltroMovimentos
import com.example.domain.FiltragemMovimentos
import com.example.data.ConfigCategoriaEntity

@Composable
fun MovimentosScreen(
  state: MovimentosUiState,
  fonte: FonteMovimentos,
  oficiais: OficiaisUiState,
  showSensitive: Boolean,
  onEscolherFonte: (FonteMovimentos) -> Unit,
  onMesAnterior: () -> Unit,
  onProximoMes: () -> Unit,
  onToggleSensitive: () -> Unit,
  onAbrirDetalhe: (registroId: String) -> Unit,
  modifier: Modifier = Modifier,
  filtro: FiltroMovimentos = FiltroMovimentos(),
  onFiltrar: (FiltroMovimentos) -> Unit = {},
  categorias: List<ConfigCategoriaEntity> = emptyList(),
) {
  val oficial = fonte == FonteMovimentos.OFICIAIS
  val contas = if (oficial) {
    oficiais.resumo?.transacoes.orEmpty()
      .map { it.transacao.contaId.orEmpty() to (it.conta ?: "Sem conta") }
      .distinctBy { it.first }
  } else {
    state.resumo?.movimentos.orEmpty()
      .map { it.registro.banco to UiFormatters.rotuloBanco(it.registro.banco) }
      .distinctBy { it.first }
  }
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "fonte") {
        SeletorDeFonte(fonte = fonte, onEscolherFonte = onEscolherFonte)
      }

      if (!filtro.tudo) {
        item(key = "mes") {
          SeletorDeMes(
            mes = if (oficial) oficiais.mes else state.mes,
            podeAvancar = if (oficial) oficiais.podeAvancar else state.podeAvancar,
            onMesAnterior = onMesAnterior,
            onProximoMes = onProximoMes,
          )
        }
      }

      item(key = "filtros") {
        FiltrosDeMovimentos(
          filtro = filtro,
          contas = contas,
          categorias = categorias,
          onFiltrar = onFiltrar,
        )
      }

      if (fonte == FonteMovimentos.OFICIAIS) {
        movimentosOficiais(
          state = oficiais,
          showSensitive = showSensitive,
          onToggleSensitive = onToggleSensitive,
          filtro = filtro,
          categorias = categorias,
        )
        return@LazyColumn
      }

      val resumo = state.resumo
      if (resumo != null) {
        item(key = "totais") {
          TotaisCard(resumo = resumo, showSensitive = showSensitive)
        }

        item(key = "lista_header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = (if (state.tudo) "Capturas: " else "Capturas do mês: ") +
                  resumo.movimentos.size,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Fora da soma: ${resumo.quantidadeForaDaSoma}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            SensitiveToggleButton(
              showSensitive = showSensitive,
              onToggleSensitive = onToggleSensitive,
            )
          }
        }

        if (resumo.movimentos.isEmpty()) {
          item(key = "mes_vazio") { MesVazioCard() }
        } else {
          val zona = ZoneId.systemDefault()
          val visiveis =
            FiltragemMovimentos.previas(resumo.movimentos, filtro, categorias, showSensitive)
          if (filtro.ativo) {
            item(key = "resultado_filtrado") {
              ResultadoFiltradoCard(
                quantidade = visiveis.size,
                subtotal = FiltragemMovimentos.subtotalPrevias(visiveis),
                showSensitive = showSensitive,
              )
            }
          }
          visiveis.groupBy { FiltragemMovimentos.dia(it, zona) }.forEach { (dia, doDia) ->
            item(key = "dia_$dia") {
              CabecalhoDoDia(dia, FiltragemMovimentos.subtotalPrevias(doDia), showSensitive)
            }
            items(items = doDia, key = { it.registro.id }) { movimento ->
              CaptureItemCard(
                record = movimento.registro,
                showSensitive = showSensitive,
                nota = notaDoMovimento(movimento),
                classificacao = movimento.decisao?.let(UiFormatters::rotuloDecisao),
                onClick = { onAbrirDetalhe(movimento.registro.id) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SeletorDeFonte(
  fonte: FonteMovimentos,
  onEscolherFonte: (FonteMovimentos) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = fonte == FonteMovimentos.PREVIAS,
        onClick = { onEscolherFonte(FonteMovimentos.PREVIAS) },
        label = { Text("Prévias") },
        leadingIcon = iconeDeMarcado(fonte == FonteMovimentos.PREVIAS),
        modifier = Modifier.testTag("fonte_previas_chip"),
      )
      FilterChip(
        selected = fonte == FonteMovimentos.OFICIAIS,
        onClick = { onEscolherFonte(FonteMovimentos.OFICIAIS) },
        label = { Text("Oficiais") },
        leadingIcon = iconeDeMarcado(fonte == FonteMovimentos.OFICIAIS),
        modifier = Modifier.testTag("fonte_oficiais_chip"),
      )
    }
    Text(
      text = when (fonte) {
        FonteMovimentos.PREVIAS -> "Prévia — capturas"
        FonteMovimentos.OFICIAIS -> "Oficial — retrato do desktop"
      },
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.testTag("fonte_rotulo"),
    )
  }
}

@Composable
internal fun SeletorDeMes(
  mes: YearMonth,
  podeAvancar: Boolean,
  onMesAnterior: () -> Unit,
  onProximoMes: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = onMesAnterior,
      modifier = Modifier.testTag("mes_anterior_button"),
    ) {
      Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mês anterior")
    }
    Text(
      text = UiFormatters.formatarMes(mes),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      textAlign = TextAlign.Center,
      modifier = Modifier
        .weight(1f)
        .testTag("mes_selecionado"),
    )
    IconButton(
      onClick = onProximoMes,
      enabled = podeAvancar,
      modifier = Modifier.testTag("proximo_mes_button"),
    ) {
      Icon(Icons.Rounded.ChevronRight, contentDescription = "Próximo mês")
    }
  }
}

@Composable
private fun TotaisCard(resumo: ResumoMovimentos, showSensitive: Boolean) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("totais_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.financeiro.pendenciaContainer,
      ) {
        Text(
          text = "Prévia, não conciliado",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.financeiro.pendencia,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }

      LinhaTotal("Entradas", resumo.entradasCentavos, showSensitive)
      // Estornos acima das saídas deixam o líquido positivo para o usuário.
      LinhaTotal("Saídas", -resumo.saidasCentavos, showSensitive)
      if (resumo.estornosCentavos != 0L) {
        Text(
          text = if (showSensitive) {
            val estornos = UiFormatters.formatarCentavos(resumo.estornosCentavos, "BRL", null)
            "Saídas já descontam $estornos em estornos"
          } else {
            "Saídas já descontam estornos"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (resumo.aplicacoesCentavos != 0L) {
        LinhaTotal("Aplicações (fora das saídas)", -resumo.aplicacoesCentavos, showSensitive)
      }
    }
  }
}

/** [centavosComSinal]: positivo entra na conta, negativo sai. */
@Composable
internal fun LinhaTotal(rotulo: String, centavosComSinal: Long, showSensitive: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = rotulo,
      style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = if (showSensitive) {
        UiFormatters.formatarComSinal(centavosComSinal)
      } else {
        UiFormatters.VALOR_OCULTO
      },
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = corDoValor(centavosComSinal.compareTo(0L), showSensitive),
    )
  }
}

@Composable
private fun MesVazioCard() {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("mes_vazio_card"),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Nenhuma captura neste mês",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
      )
      Text(
        text = "Isso não prova que não houve transações. Registros já removidos na limpeza de enviados também não aparecem.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

internal fun notaDoMovimento(movimento: Movimento): String? = when {
  movimento.motivosForaDaSoma == listOf(MotivoForaDaSoma.JA_NO_EXTRATO) ->
    "Já no extrato: não soma na prévia"
  !movimento.somado -> movimento.motivosForaDaSoma.joinToString(
    separator = "; ",
    prefix = "Fora da soma: ",
    transform = UiFormatters::rotuloMotivoForaDaSoma,
  )
  movimento.aplicacao -> "Somada à parte, fora das saídas"
  else -> null
}
