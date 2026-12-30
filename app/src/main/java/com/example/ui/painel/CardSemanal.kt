package com.example.ui.painel

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.data.ResumoSemanalV1
import com.example.ui.UiFormatters
import java.time.LocalDate

@Composable
internal fun CardSemanal(
  resumo: ResumoSemanalV1,
  showSensitive: Boolean,
  modifier: Modifier = Modifier,
  desatualizado: Boolean = false,
) {
  CardPainel("painel_semana_${resumo.id}", modifier) {
    Text("Semana", style = MaterialTheme.typography.titleMedium)
    val ultimoDia = LocalDate.parse(resumo.fimExclusivo).minusDays(1).toString()
    Text("${UiFormatters.formatarData(resumo.inicio)} a ${UiFormatters.formatarData(ultimoDia)}")
    resumo.blocos.filter { it.tipo == "total_gasto" }.forEach {
      Text("Total gasto: ${textoValor(it.valorCentavos, showSensitive)}")
    }
    MarcaDesatualizado(desatualizado)
  }
}
