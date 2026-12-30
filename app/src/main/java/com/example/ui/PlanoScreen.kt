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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMetaEntity
import com.example.domain.LinhaOrcamento
import com.example.domain.Limite

enum class PartePlano(val rotulo: String) { MES("Mês"), LIMITES("Limites"), METAS("Metas") }

internal const val RESSALVA_ORCAMENTO =
  "Calculado por categoria. Alocações manuais do desktop não chegam ao celular."

/** Aba Plano em três partes; o conteúdo de cada uma vem de quem chama. */
@Composable
fun PlanoScreen(
  parte: PartePlano,
  onEscolherParte: (PartePlano) -> Unit,
  mes: @Composable () -> Unit,
  limites: @Composable () -> Unit,
  metas: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
      PartePlano.entries.forEach {
        FilterChip(
          selected = it == parte,
          onClick = { onEscolherParte(it) },
          label = { Text(it.rotulo) },
          leadingIcon = iconeDeMarcado(it == parte),
          modifier = Modifier.testTag("plano_parte_${it.name.lowercase()}"),
        )
      }
    }
    Box(modifier = Modifier.weight(1f)) {
      when (parte) {
        PartePlano.MES -> mes()
        PartePlano.LIMITES -> limites()
        PartePlano.METAS -> metas()
      }
    }
  }
}

@Composable
fun PlanoMes(
  state: PlanoUiState,
  showSensitive: Boolean,
  onMesAnterior: () -> Unit,
  onProximoMes: () -> Unit,
  onCriarLimite: (LinhaOrcamento) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "mes") {
        SeletorDeMes(
          mes = state.mes,
          podeAvancar = true,
          onMesAnterior = onMesAnterior,
          onProximoMes = onProximoMes,
        )
      }
      if (state.carregando) return@LazyColumn
      val orcamento = state.orcamento
      if (orcamento == null) {
        item(key = "sem_dados") {
          if (!state.temRetrato) {
            CartaoDeTexto(
              "Sem retrato",
              "Importe o retrato para ver o realizado.",
              "plano_sem_retrato",
            ) { BotaoImportar() }
          } else {
            CartaoDeTexto(
              "Sem configuração",
              "Importe a configuração para ver o planejado.",
              "plano_sem_config",
            ) { BotaoImportar() }
          }
        }
        return@LazyColumn
      }
      item(key = "resumo") {
        CartaoDeTexto("Orçamento oficial", RESSALVA_ORCAMENTO, "plano_resumo") {
          if (orcamento.temPlanejado) {
            Comparacao(
              "Despesas",
              orcamento.planejadoCentavos,
              orcamento.realizadoCentavos,
              showSensitive,
            )
            if (orcamento.planejadoPjCentavos != 0L || orcamento.realizadoPjCentavos != 0L) {
              Comparacao(
                "Pessoais",
                orcamento.planejadoPessoalCentavos,
                orcamento.realizadoPessoalCentavos,
                showSensitive,
              )
              Comparacao(
                "Custos PJ",
                orcamento.planejadoPjCentavos,
                orcamento.realizadoPjCentavos,
                showSensitive,
              )
            }
          } else {
            Text("Sem planejado para este mês")
            InfoRow("Realizado", valor(orcamento.realizadoCentavos, showSensitive))
          }
        }
      }
      items(
        items = orcamento.linhas,
        key = { "item_${it.item.categoriaId}_${it.item.itemNome}" },
      ) { linha ->
        CartaoDeTexto(
          linha.item.itemNome,
          if (linha.pj) "${linha.categoriaNome} • PJ" else linha.categoriaNome,
          "plano_item_${linha.item.categoriaId}_${linha.item.itemNome}",
        ) {
          val realizado = linha.realizadoCentavos
          if (realizado == null) {
            InfoRow("Planejado", valor(linha.item.planejadoCentavos, showSensitive))
            TextoSecundario("Categoria com mais de um item: o realizado está em \"Sem item definido\".")
          } else {
            Comparacao(null, linha.item.planejadoCentavos, realizado, showSensitive)
          }
          TextButton(
            onClick = { onCriarLimite(linha) },
            modifier = Modifier.testTag(
              "orcamento_criar_limite_${linha.item.categoriaId}_${linha.item.itemNome}"
            ),
          ) {
            Text("Criar limite no celular")
          }
        }
      }
      val grupos = listOf(
        "Sem item definido" to orcamento.semItemPessoalCentavos,
        "Sem item definido (PJ)" to orcamento.semItemPjCentavos,
        "Sem categoria" to orcamento.semCategoriaCentavos,
        "Categoria fora da configuração" to orcamento.foraDaConfiguracaoCentavos,
      ).filter { it.second != 0L }
      items(items = grupos, key = { "grupo_${it.first}" }) { (nome, centavos) ->
        CartaoDeTexto(nome, "Realizado: ${valor(centavos, showSensitive)}", "plano_grupo")
      }
    }
  }
}

/** Planejado, realizado e diferença; nunca "quanto ainda pode gastar". */
@Composable
private fun Comparacao(titulo: String?, planejado: Long, realizado: Long, showSensitive: Boolean) {
  Column {
    if (titulo != null) Text(titulo, style = MaterialTheme.typography.titleSmall)
    InfoRow("Planejado", valor(planejado, showSensitive))
    InfoRow("Realizado", valor(realizado, showSensitive))
    InfoRow("Diferença", valor(planejado - realizado, showSensitive))
    if (planejado > 0L) {
      LinearProgressIndicator(
        progress = { (realizado.toFloat() / planejado).coerceIn(0f, 1f) },
        color = if (realizado > planejado) {
          MaterialTheme.colorScheme.error
        } else {
          MaterialTheme.colorScheme.primary
        },
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

/** Metas do desktop: nome, alvo e prazo, sem progresso (o valor atual não chega ao celular). */
@Composable
fun PlanoMetas(
  state: LimitesUiState,
  showSensitive: Boolean,
  onConfigurar: (ConfigMetaEntity) -> Unit,
  onEditar: (Limite) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (state.carregando) return@LazyColumn
      item(key = "metas") {
        val metas = state.painel.metas
        when {
          !state.configImportada -> CartaoDeTexto(
            "Sem configuração",
            "Importe a configuração do desktop para ver as metas.",
            "plano_metas_sem_config",
          ) { BotaoImportar() }
          metas.isEmpty() -> CartaoDeTexto(
            "Nenhuma meta na configuração",
            "As metas são criadas no desktop.",
            "plano_sem_metas",
          )
          else -> MetasCard(
            metas = metas,
            showSensitive = showSensitive,
            onConfigurar = onConfigurar,
            onEditarCopia = { id ->
              state.painel.limites.firstOrNull { it.limite.id == id }?.let { onEditar(it.limite) }
            },
          )
        }
      }
    }
  }
}
