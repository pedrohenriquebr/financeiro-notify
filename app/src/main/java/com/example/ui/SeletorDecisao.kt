package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.EscolhaCategoria
import com.example.domain.EscolhaNatureza
import com.example.domain.NaturezaMovimento
import com.example.domain.OpcaoCategoria
import com.example.domain.ResumoMovimentos
import com.example.domain.TipoEventoDecisao
import com.example.ui.theme.financeiro

/**
 * Escolha de natureza e categoria, usada em Revisar e no Detalhe. Só grava ao confirmar.
 * [cabecalho] rola junto; Confirmar, Ignorar e [acaoDepois] ficam fixos embaixo.
 */
@Composable
internal fun SeletorDecisao(
  registro: NotificationRecordEntity,
  escolha: EscolhaUiState,
  decisaoAtual: EventoDecisaoEntity?,
  onConfirmar: (NaturezaMovimento, OpcaoCategoria?) -> Unit,
  onIgnorar: () -> Unit,
  modifier: Modifier = Modifier,
  acaoDepois: (@Composable RowScope.() -> Unit)? = null,
  cabecalho: @Composable () -> Unit = {},
) {
  val naturezaSalva = NaturezaMovimento.deCodigo(decisaoAtual?.natureza)
  var natureza by rememberSaveable(registro.id, decisaoAtual?.eventoId) {
    mutableStateOf(naturezaSalva ?: escolha.naturezaSugerida ?: EscolhaNatureza.inicial(registro))
  }
  var categoriaId by rememberSaveable(registro.id, decisaoAtual?.eventoId) {
    mutableStateOf(decisaoAtual?.categoriaId)
  }
  var escolherOutra by rememberSaveable(registro.id) { mutableStateOf(false) }

  val opcoes = remember(escolha.categorias) { EscolhaCategoria.opcoes(escolha.categorias) }
  val marcada = natureza
  val aceitaCategoria = marcada != null && EscolhaNatureza.aceitaCategoria(marcada)
  val categoria = opcoes.firstOrNull { it.id == categoriaId }.takeIf { aceitaCategoria }
  val faltaCategoria = marcada != null &&
    EscolhaNatureza.exigeCategoria(marcada) &&
    opcoes.isNotEmpty() &&
    categoria == null
  val semMudanca = naturezaSalva != null &&
    marcada == naturezaSalva &&
    categoria?.id == decisaoAtual?.categoriaId
  val sugestao = escolha.sugestao?.takeIf { it.id != decisaoAtual?.categoriaId }
  val naturezaDaSugestao = marcada ?: EscolhaNatureza.peloSinal(registro)
  val temSugestao = sugestao != null &&
    naturezaDaSugestao != null &&
    EscolhaNatureza.aceitaCategoria(naturezaDaSugestao)
  val mostrarOpcoes = !temSugestao || escolherOutra || decisaoAtual != null

  Column(modifier = modifier.imePadding()) {
    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      cabecalho()

      SugestaoCard(
        sugestao = sugestao,
        natureza = naturezaDaSugestao,
        deRegra = escolha.sugestaoDeRegra,
        onConfirmar = onConfirmar,
      )

      if (!mostrarOpcoes) {
        TextButton(
          onClick = { escolherOutra = true },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("escolher_outra_button"),
        ) {
          Text("Escolher outra")
        }
      } else {
        TituloSecao("O que é este movimento?")
        NaturezaMovimento.entries.chunked(2).forEach { linha ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            linha.forEach { opcao ->
              BotaoOpcao(
                texto = UiFormatters.rotuloNatureza(opcao),
                marcado = opcao == marcada,
                onClick = { natureza = opcao },
                modifier = Modifier
                  .weight(1f)
                  .testTag("natureza_${opcao.codigo}"),
              )
            }
          }
        }
      }
      if (marcada != null && !ResumoMovimentos.naturezaCombinaComSinal(registro, marcada)) {
        AvisoAmbar(
          if (marcada == NaturezaMovimento.GASTO) {
            "Este aviso é de entrada. Como gasto, ele fica fora da soma."
          } else {
            "Este aviso é de saída. Como receita, ele fica fora da soma."
          }
        )
      }

      if (!escolha.configImportada) {
        AvisoAmbar(
          texto = "As categorias ainda não foram importadas. Você pode salvar só o tipo do " +
            "movimento. Para escolher categorias, importe a configuração em Ajustes.",
          modifier = Modifier.testTag("sem_config_aviso"),
        )
      } else if (mostrarOpcoes && aceitaCategoria && opcoes.isNotEmpty()) {
        EscolhaDeCategoria(
          registroId = registro.id,
          escolha = escolha,
          selecionada = categoria,
          opcional = !EscolhaNatureza.exigeCategoria(marcada!!),
          onSelecionar = { categoriaId = it?.id },
        )
      }
    }

    Surface(modifier = Modifier.fillMaxWidth(), tonalElevation = 3.dp) {
      Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Button(
          onClick = { if (marcada != null) onConfirmar(marcada, categoria) },
          enabled = marcada != null && !faltaCategoria && !semMudanca,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("confirmar_decisao_button"),
        ) {
          Text(
            when {
              marcada == null -> "Escolha o que é o movimento"
              faltaCategoria -> "Escolha uma categoria"
              semMudanca -> "Já está salvo assim"
              else -> "Confirmar"
            }
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (decisaoAtual?.tipo != TipoEventoDecisao.IGNORADO.codigo) {
            OutlinedButton(
              onClick = onIgnorar,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("ignorar_button"),
            ) {
              Text("Ignorar")
            }
          }
          acaoDepois?.invoke(this)
        }
      }
    }
  }
}

/** Atalho de um toque: confirma a natureza e a categoria escritas no botão. */
@Composable
private fun SugestaoCard(
  sugestao: OpcaoCategoria?,
  natureza: NaturezaMovimento?,
  deRegra: Boolean,
  onConfirmar: (NaturezaMovimento, OpcaoCategoria?) -> Unit,
) {
  if (sugestao == null || natureza == null || !EscolhaNatureza.aceitaCategoria(natureza)) return
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = if (deRegra) {
          "Sugestão de uma regra do desktop"
        } else {
          "Última categoria usada neste estabelecimento"
        },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Button(
        onClick = { onConfirmar(natureza, sugestao) },
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("confirmar_sugestao_button"),
      ) {
        Text(
          text = "Confirmar ${UiFormatters.rotuloNatureza(natureza)}: ${sugestao.caminho}",
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun EscolhaDeCategoria(
  registroId: String,
  escolha: EscolhaUiState,
  selecionada: OpcaoCategoria?,
  opcional: Boolean,
  onSelecionar: (OpcaoCategoria?) -> Unit,
) {
  var termo by rememberSaveable(registroId) { mutableStateOf("") }
  var mostrarTodas by rememberSaveable(registroId) { mutableStateOf(false) }
  val selecionar: (OpcaoCategoria) -> Unit = { opcao ->
    onSelecionar(opcao)
    termo = ""
    mostrarTodas = false
  }

  TituloSecao(if (opcional) "Categoria (opcional)" else "Categoria")
  if (selecionada != null) {
    Row(modifier = Modifier.fillMaxWidth()) {
      Text(
        text = "Escolhida: ${selecionada.caminho}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
          .weight(1f)
          .padding(vertical = 12.dp)
          .testTag("categoria_escolhida"),
      )
      TextButton(onClick = { onSelecionar(null) }) { Text("Limpar") }
    }
  }

  OutlinedTextField(
    value = termo,
    onValueChange = { termo = it },
    label = { Text("Buscar categoria") },
    singleLine = true,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("buscar_categoria_input"),
  )

  if (termo.isNotBlank()) {
    val encontradas = remember(escolha.categorias, termo) {
      EscolhaCategoria.buscar(escolha.categorias, termo)
    }
    if (encontradas.isEmpty()) {
      Text(
        text = "Nenhuma categoria encontrada. Categorias novas são criadas no desktop.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    encontradas.forEach { BotaoCategoria(it, it.caminho, selecionada, selecionar) }
    return
  }

  if (escolha.recentes.isNotEmpty()) {
    Text(
      text = "Recentes",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    escolha.recentes.forEach { BotaoCategoria(it, it.caminho, selecionada, selecionar) }
  }

  TextButton(
    onClick = { mostrarTodas = !mostrarTodas },
    modifier = Modifier.testTag("todas_categorias_button"),
  ) {
    Text(if (mostrarTodas) "Fechar a lista" else "Ver todas as categorias")
  }
  if (mostrarTodas) {
    val grupos = remember(escolha.categorias) { EscolhaCategoria.grupos(escolha.categorias) }
    grupos.forEach { grupo ->
      val raiz = grupo.opcaoRaiz
      if (raiz != null) {
        BotaoCategoria(raiz, raiz.rotulo, selecionada, selecionar)
      } else {
        Text(text = grupo.nome, style = MaterialTheme.typography.titleSmall)
      }
      grupo.filhas.forEach { filha ->
        BotaoCategoria(
          opcao = filha,
          texto = filha.rotulo,
          selecionada = selecionada,
          onSelecionar = selecionar,
          modifier = Modifier.padding(start = 24.dp),
        )
      }
    }
  }
}

@Composable
private fun BotaoCategoria(
  opcao: OpcaoCategoria,
  texto: String,
  selecionada: OpcaoCategoria?,
  onSelecionar: (OpcaoCategoria) -> Unit,
  modifier: Modifier = Modifier,
) {
  BotaoOpcao(
    texto = texto,
    marcado = opcao.id == selecionada?.id,
    onClick = { onSelecionar(opcao) },
    modifier = modifier
      .fillMaxWidth()
      .testTag("categoria_${opcao.id}"),
  )
}

@Composable
private fun BotaoOpcao(
  texto: String,
  marcado: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedButton(
    onClick = onClick,
    colors = if (marcado) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
    modifier = modifier
      .heightIn(min = 48.dp)
      .semantics { selected = marcado },
  ) {
    if (marcado) {
      Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.size(6.dp))
    }
    Text(text = texto, textAlign = TextAlign.Center)
  }
}

@Composable
private fun TituloSecao(texto: String) {
  Text(
    text = texto,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.SemiBold,
  )
}

@Composable
internal fun AvisoAmbar(texto: String, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.financeiro.alertaContainer,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        Icons.Rounded.WarningAmber,
        contentDescription = null,
        tint = MaterialTheme.financeiro.alerta,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = texto,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.financeiro.alerta,
      )
    }
  }
}
