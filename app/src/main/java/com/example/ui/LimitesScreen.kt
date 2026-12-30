package com.example.ui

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConfigMetaEntity
import com.example.domain.Limite
import com.example.domain.MetaDoDia
import com.example.domain.MetaPlanejada
import com.example.domain.ModeloLimite
import com.example.domain.OrcamentoRegistrado
import com.example.domain.ProgressoLimite

/**
 * Limites do celular por período e, na seção Mês, o planejado do desktop somente leitura.
 * Confirmado soma o oficial e a prévia fora do extrato; os textos dizem o que foi registrado,
 * nunca o que ainda se pode gastar.
 */
@Composable
fun LimitesScreen(
  state: LimitesUiState,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  onCriar: (ModeloLimite) -> Unit,
  onEditar: (Limite) -> Unit,
  onConfigurarMeta: (ConfigMetaEntity) -> Unit,
  onCriarDoOrcamento: (OrcamentoRegistrado) -> Unit,
  modifier: Modifier = Modifier,
  /** Na aba Plano, o orçamento e as metas ficam nas partes próprias. */
  somenteLimites: Boolean = false,
  onAbaterDivida: (limiteId: String, centavos: Long) -> Unit = { _, _ -> },
  onZerarDivida: (limiteId: String) -> Unit = {},
) {
  val painel = state.painel
  var abatendo by rememberSaveable { mutableStateOf<String?>(null) }
  val limiteAbatendo = painel.limites.firstOrNull { it.limite.id == abatendo }?.limite
  val dividaAbatendo = state.dividas[abatendo]
  if (limiteAbatendo != null && dividaAbatendo != null) {
    AbaterDividaDialog(
      nome = limiteAbatendo.nome,
      dividaCentavos = dividaAbatendo,
      showSensitive = showSensitive,
      onAbater = {
        onAbaterDivida(limiteAbatendo.id, it)
        abatendo = null
      },
      onZerar = {
        onZerarDivida(limiteAbatendo.id)
        abatendo = null
      },
      onFechar = { abatendo = null },
    )
  }
  val dividas = state.dividas
  val onAbrirAbatimento: (String) -> Unit = { abatendo = it }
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
      if (state.carregando) return@LazyColumn

      item(key = "cabecalho") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextoSecundario(
            texto = "Confirmado: transações oficiais do extrato importado mais gastos " +
              "confirmados no celular não vinculados a ele, pela data da compra ou do " +
              "lançamento. Sem vínculo (ex.: valores iguais em dias próximos), a mesma compra " +
              "pode contar duas vezes.",
            modifier = Modifier.weight(1f),
          )
          SensitiveToggleButton(
            showSensitive = showSensitive,
            onToggleSensitive = onToggleSensitive,
          )
        }
      }

      if (painel.limites.isEmpty()) {
        item(key = "vazio") { SemLimitesCard(onCriar) }
      } else {
        item(key = "novo") { NovoLimite(onCriar) }
        if (painel.destaques.isNotEmpty()) {
          secaoDeLimites("Dia a dia", painel.destaques, showSensitive, dividas, onAbrirAbatimento, onEditar)
        }
        secaoDeLimites("Hoje", painel.hoje, showSensitive, dividas, onAbrirAbatimento, onEditar, textoVazio = "Nenhum limite diário.")
        secaoDeLimites("Semana", painel.semana, showSensitive, dividas, onAbrirAbatimento, onEditar, textoVazio = "Nenhum limite semanal.")
      }

      secaoDeLimites("Mês", painel.mes, showSensitive, dividas, onAbrirAbatimento, onEditar)
      if (somenteLimites) return@LazyColumn
      if (!state.configImportada) {
        item(key = "sem_config") {
          CartaoSimples(tag = "limites_sem_config_card") {
            Text(
              text = "Sem orçamento do desktop",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            TextoSecundario(
              "Para ver o orçamento e as metas planejadas, importe a configuração do desktop em " +
                "Ajustes (engrenagem no topo).",
            )
            BotaoImportar()
          }
        }
      } else {
        item(key = "orcamento") {
          OrcamentoCard(painel.orcamento, showSensitive, onCriarDoOrcamento)
        }
        if (painel.metas.isNotEmpty()) {
          item(key = "metas") {
            MetasCard(
              metas = painel.metas,
              showSensitive = showSensitive,
              onConfigurar = onConfigurarMeta,
              onEditarCopia = { id ->
                painel.limites.firstOrNull { it.limite.id == id }?.let { onEditar(it.limite) }
              },
            )
          }
        }
      }
    }
  }
}

private fun LazyListScope.secaoDeLimites(
  titulo: String,
  limites: List<ProgressoLimite>,
  showSensitive: Boolean,
  dividas: Map<String, Long>,
  onAbater: (limiteId: String) -> Unit,
  onEditar: (Limite) -> Unit,
  textoVazio: String? = null,
) {
  item(key = "titulo_$titulo") {
    Column {
      Text(
        text = titulo,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      if (limites.isEmpty() && textoVazio != null) TextoSecundario(textoVazio)
    }
  }
  items(items = limites, key = { it.limite.id }) { progresso ->
    LimiteCard(
      progresso = progresso,
      showSensitive = showSensitive,
      dividaCentavos = dividas[progresso.limite.id],
      onAbater = { onAbater(progresso.limite.id) },
      onClick = { onEditar(progresso.limite) },
    )
  }
}

@Composable
private fun LimiteCard(
  progresso: ProgressoLimite,
  showSensitive: Boolean,
  dividaCentavos: Long?,
  onAbater: () -> Unit,
  onClick: () -> Unit,
) {
  val limite = progresso.limite
  Card(
    onClick = onClick,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("limite_card_${limite.id}"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = limite.nome,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        if (progresso.pausado) {
          Text(
            text = "Pausado",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (progresso.destaque) MetaDeHoje(progresso, showSensitive)

      Text(
        text = "${valor(progresso.confirmadoCentavos, showSensitive)} registrados de " +
          valor(limite.valorCentavos, showSensitive),
        style = MaterialTheme.typography.bodyMedium,
      )
      LinearProgressIndicator(
        progress = { progresso.percentual.coerceAtMost(100) / 100f },
        color = when {
          progresso.pausado -> MaterialTheme.colorScheme.outline
          progresso.percentual >= 100 -> MaterialTheme.colorScheme.error
          else -> MaterialTheme.colorScheme.primary
        },
        modifier = Modifier.fillMaxWidth(),
      )
      if (progresso.aRevisarCentavos > 0L) {
        Text(
          text = "+ ${valor(progresso.aRevisarCentavos, showSensitive)} a revisar",
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.testTag("limite_a_revisar_${limite.id}"),
        )
      }
      TextoSecundario(
        "${progresso.percentual}% • ${UiFormatters.rotuloDiasRestantes(progresso)}"
      )
      limite.prazoMeta?.let { TextoSecundario("Prazo da meta: ${UiFormatters.formatarData(it)}") }

      if (dividaCentavos != null) {
        DividaAnterior(
          centavos = dividaCentavos,
          showSensitive = showSensitive,
          modifier = Modifier.testTag("limite_divida_${limite.id}"),
        )
        BotaoAbaterDivida(limite.id, limite.nome, onAbater)
      }

      if (progresso.categoriasAusentes.isNotEmpty()) {
        val nomes = progresso.categoriasAusentes.joinToString { it.nome }
        AvisoAmbar(
          texto = if (progresso.semCategoriaValida) {
            "Categoria não está mais na configuração: $nomes. O limite fica pausado até você " +
              "escolher outra."
          } else {
            "Categoria não está mais na configuração: $nomes. Ela conta 0 neste limite."
          },
          modifier = Modifier.testTag("limite_categoria_ausente_${limite.id}"),
        )
      }
    }
  }
}

@Composable
private fun MetaDeHoje(progresso: ProgressoLimite, showSensitive: Boolean) {
  val texto = when (val meta = progresso.metaDoDia) {
    is MetaDoDia.Valor -> "Meta de hoje: ${valor(meta.centavos, showSensitive)}"
    MetaDoDia.EnvelopeEsgotado -> "Envelope esgotado"
    null -> ""
  }
  Text(
    text = texto,
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.testTag("limite_meta_${progresso.limite.id}"),
  )
  Text(
    text = "${valor(progresso.confirmadoHojeCentavos, showSensitive)} registrados hoje",
    style = MaterialTheme.typography.bodyMedium,
  )
}

@Composable
private fun SemLimitesCard(onCriar: (ModeloLimite) -> Unit) {
  CartaoSimples(tag = "sem_limites_card") {
    Text(
      text = "Nenhum limite ainda",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
    TextoSecundario(
      "Um limite acompanha os gastos confirmados em um dia, uma semana ou um mês. \"Dia a dia\" é " +
        "um valor mensal com meta para hoje. Escolha um ponto de partida; tudo pode ser mudado.",
    )
    BotoesDeModelo(onCriar)
  }
}

@Composable
private fun NovoLimite(onCriar: (ModeloLimite) -> Unit) {
  var aberto by rememberSaveable { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Button(
      onClick = { aberto = !aberto },
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .testTag("novo_limite_button"),
    ) {
      Text(if (aberto) "Fechar" else "Novo limite")
    }
    if (aberto) BotoesDeModelo(onCriar)
  }
}

@Composable
private fun BotoesDeModelo(onCriar: (ModeloLimite) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    ModeloLimite.entries.chunked(2).forEach { linha ->
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        linha.forEach { modelo ->
          OutlinedButton(
            onClick = { onCriar(modelo) },
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("modelo_limite_${modelo.name.lowercase()}"),
          ) {
            Text(modelo.rotulo)
          }
        }
      }
    }
  }
}

@Composable
private fun OrcamentoCard(
  itens: List<OrcamentoRegistrado>,
  showSensitive: Boolean,
  onCriarLimite: (OrcamentoRegistrado) -> Unit,
) {
  CartaoSimples(tag = "orcamento_desktop_card") {
    Text(
      text = "Orçamento do desktop",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
    TextoSecundario(
      if (itens.isEmpty()) {
        "Nenhum item planejado para este mês na configuração importada."
      } else {
        "Somente leitura. \"Registrado\" soma o oficial do mês e o confirmado no celular que " +
          "não foi vinculado ao extrato."
      }
    )
    itens.forEach { orcamento ->
      Column {
        Text(
          text = orcamento.item.itemNome,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        TextoSecundario("Planejado: ${valor(orcamento.item.planejadoCentavos, showSensitive)}")
        if (orcamento.receita) {
          TextoSecundario("Item de receita: o celular só compara gastos.")
        } else {
          val registrado = valor(orcamento.registradoCentavos, showSensitive)
          Text(
            text = "Registrado: $registrado",
            style = MaterialTheme.typography.bodyMedium,
          )
          if (orcamento.categoriaCompartilhada) {
            TextoSecundario(
              "Valor de toda a categoria ${orcamento.categoriaNome}, que tem outros itens."
            )
          }
          TextButton(
            onClick = { onCriarLimite(orcamento) },
            modifier = Modifier.testTag(
              "orcamento_criar_limite_${orcamento.item.categoriaId}_${orcamento.item.itemNome}"
            ),
          ) {
            Text("Criar limite no celular")
          }
        }
      }
    }
  }
}

@Composable
internal fun MetasCard(
  metas: List<MetaPlanejada>,
  showSensitive: Boolean,
  onConfigurar: (ConfigMetaEntity) -> Unit,
  onEditarCopia: (limiteId: String) -> Unit,
) {
  CartaoSimples(tag = "metas_desktop_card") {
    Text(
      text = "Metas do desktop",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
    TextoSecundario(
      "Somente leitura e sem progresso. Configurar no celular cria uma cópia editável, sem mudar " +
        "a meta do desktop.",
    )
    metas.forEach { (meta, limiteLocalId) ->
      Column {
        Text(
          text = meta.nome,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        TextoSecundario(
          "Alvo: ${valor(meta.alvoCentavos, showSensitive)} • " +
            "Prazo: ${UiFormatters.formatarData(meta.prazo)}"
        )
        TextButton(
          onClick = {
            if (limiteLocalId == null) onConfigurar(meta) else onEditarCopia(limiteLocalId)
          },
          modifier = Modifier.testTag("meta_configurar_${meta.id}"),
        ) {
          Text(if (limiteLocalId == null) "Configurar no celular" else "Editar cópia do celular")
        }
      }
    }
  }
}

@Composable
private fun CartaoSimples(tag: String, conteudo: @Composable () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      conteudo()
    }
  }
}

@Composable
internal fun TextoSecundario(texto: String, modifier: Modifier = Modifier) {
  Text(
    text = texto,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier,
  )
}

internal fun valor(centavos: Long, showSensitive: Boolean): String =
  if (showSensitive) UiFormatters.formatarSaldo(centavos) else UiFormatters.VALOR_OCULTO
