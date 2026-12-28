package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.DiaSemana
import com.example.domain.LembreteAlmoco
import java.time.LocalTime

/** Seção "Lembrete de almoço" em Ajustes. */
data class LembreteUiState(
  val lembrete: LembreteAlmoco = LembreteAlmoco(),
  /** false quando o Android bloqueia os avisos do app ou do canal Almoço. */
  val permitido: Boolean = true,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LembreteAlmocoCard(
  state: LembreteUiState,
  onToggle: (Boolean) -> Unit,
  onHorario: (LocalTime) -> Unit,
  onAlternarDia: (DiaSemana) -> Unit,
  onLiberarImportacao: () -> Unit,
  onPermitir: () -> Unit,
) {
  val lembrete = state.lembrete
  var escolhendoHorario by rememberSaveable { mutableStateOf(false) }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("lembrete_almoco_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      LinhaComChave(
        titulo = "Lembrete de almoço",
        descricao = "Pergunta se você já almoçou ou, se o gasto de hoje já foi confirmado, mostra quanto foi. O horário é aproximado.",
        ligado = lembrete.ligado,
        onMudar = onToggle,
        tag = "switch_lembrete_almoco",
      )
      if (lembrete.ligado) {
        OutlinedButton(
          onClick = { escolhendoHorario = true },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("horario_lembrete_button"),
        ) {
          Text("Horário: ${LembreteAlmoco.formatarHorario(lembrete.horario)}")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DiaSemana.entries.forEach { dia ->
            FilterChip(
              selected = dia in lembrete.dias,
              onClick = { onAlternarDia(dia) },
              label = { Text(dia.codigo) },
              modifier = Modifier.testTag("dia_lembrete_${dia.codigo}"),
            )
          }
        }
        if (!state.permitido) {
          Text(
            text = "O Android está bloqueando este aviso.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
          Button(
            onClick = onPermitir,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("permitir_lembrete_button"),
          ) {
            Text("Permitir avisos")
          }
        }
      }
      if (lembrete.editadoNoCelular) {
        Text(
          text = "Alterado no celular: importar a configuração do desktop não muda este lembrete.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
          onClick = onLiberarImportacao,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("liberar_lembrete_button"),
        ) {
          Text("Usar o do desktop na próxima importação")
        }
      }
    }
  }

  if (escolhendoHorario) {
    HorarioDialog(
      atual = lembrete.horario,
      onSalvar = {
        escolhendoHorario = false
        onHorario(it)
      },
      onCancelar = { escolhendoHorario = false },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HorarioDialog(
  atual: LocalTime,
  onSalvar: (LocalTime) -> Unit,
  onCancelar: () -> Unit,
) {
  val horario = rememberTimePickerState(
    initialHour = atual.hour,
    initialMinute = atual.minute,
    is24Hour = true,
  )
  AlertDialog(
    onDismissRequest = onCancelar,
    title = { Text("Horário do lembrete") },
    text = { TimeInput(state = horario) },
    confirmButton = {
      Button(
        onClick = { onSalvar(LocalTime.of(horario.hour, horario.minute)) },
        modifier = Modifier.testTag("salvar_horario_lembrete_button"),
      ) {
        Text("Salvar")
      }
    },
    dismissButton = {
      TextButton(onClick = onCancelar) { Text("Cancelar") }
    },
  )
}
