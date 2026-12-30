package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ConfigCategoriaEntity
import com.example.domain.CampoLimite
import com.example.domain.CategoriaLimite
import com.example.domain.EscolhaCategoria
import com.example.domain.FormularioLimite
import com.example.domain.ModoMetaDiaria
import com.example.domain.OpcaoCategoria
import com.example.domain.PeriodoLimite

private val CAMPOS_AVANCADOS =
  setOf(CampoLimite.META_FIXA, CampoLimite.TETO, CampoLimite.LIMIARES)

/** Criação e edição de um limite, com todos os campos que são gravados. */
@Composable
fun LimiteFormScreen(
  edicao: EdicaoLimite,
  configImportada: Boolean,
  categorias: List<ConfigCategoriaEntity>,
  showSensitive: Boolean,
  onToggleSensitive: () -> Unit,
  onAlterar: (FormularioLimite) -> Unit,
  onSalvar: () -> Unit,
  onExcluir: () -> Unit,
  onCancelar: () -> Unit,
  modifier: Modifier = Modifier,
  confirmarDescarte: Boolean = false,
  onDescartar: () -> Unit = {},
  onContinuar: () -> Unit = {},
) {
  val form = edicao.formulario
  val erros = if (edicao.mostrarErros) form.erros() else emptyMap()
  var confirmarExclusao by rememberSaveable { mutableStateOf(false) }
  var avancadoAberto by rememberSaveable { mutableStateOf(false) }
  // Um erro nunca fica escondido dentro da seção fechada.
  val erroNoAvancado = erros.keys.any { it in CAMPOS_AVANCADOS }

  Box(
    modifier = modifier
      .fillMaxSize()
      .imePadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 680.dp)
        .fillMaxSize(),
    ) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (form.id == null) "Novo limite" else "Editar limite",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
          SensitiveToggleButton(showSensitive = showSensitive, onToggleSensitive = onToggleSensitive)
        }
        if (form.metaDesktopId != null) OrigemDaMeta(form)

        SecaoBasico(form, erros, showSensitive, onAlterar)
        SecaoCategorias(form, configImportada, categorias, onAlterar)

        val aberto = avancadoAberto || erroNoAvancado
        TextButton(
          onClick = { avancadoAberto = !aberto },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { stateDescription = if (aberto) "Aberto" else "Fechado" }
            .testTag("limite_avancado_button"),
        ) {
          Text("Avançado: meta por dia e alertas", modifier = Modifier.weight(1f))
          Icon(
            imageVector = if (aberto) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
          )
        }
        if (aberto) {
          SecaoMetaPorDia(form, erros, showSensitive, onAlterar)
          SecaoAlertas(form, erros, onAlterar)
        }

        if (form.id != null) {
          OutlinedButton(
            onClick = { confirmarExclusao = true },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("excluir_limite_button"),
          ) {
            Text("Excluir limite", color = MaterialTheme.colorScheme.error)
          }
        }
      }

      Surface(tonalElevation = 3.dp) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
          if (erros.isNotEmpty()) {
            TextoDeErro("Há campos para corrigir acima.", Modifier.testTag("limite_erros"))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
              onClick = onCancelar,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("cancelar_limite_button"),
            ) {
              Text("Cancelar")
            }
            Button(
              onClick = onSalvar,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("salvar_limite_button"),
            ) {
              Text("Salvar")
            }
          }
        }
      }
    }
  }

  if (confirmarDescarte) {
    AlertDialog(
      onDismissRequest = onContinuar,
      title = { Text("Descartar as alterações?") },
      text = { Text("O que você mudou neste limite não foi salvo.") },
      confirmButton = {
        Button(
          onClick = onDescartar,
          modifier = Modifier.testTag("descartar_limite_button"),
        ) {
          Text("Descartar")
        }
      },
      dismissButton = {
        TextButton(
          onClick = onContinuar,
          modifier = Modifier.testTag("continuar_limite_button"),
        ) {
          Text("Continuar editando")
        }
      },
    )
  }

  if (confirmarExclusao) {
    AlertDialog(
      onDismissRequest = { confirmarExclusao = false },
      title = { Text("Excluir este limite?") },
      text = { Text("Só o limite sai do celular. Capturas, decisões e dados do desktop não mudam.") },
      confirmButton = {
        Button(
          onClick = {
            confirmarExclusao = false
            onExcluir()
          },
          modifier = Modifier.testTag("confirmar_exclusao_limite_button"),
        ) {
          Text("Excluir")
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmarExclusao = false }) { Text("Cancelar") }
      },
    )
  }
}

@Composable
private fun OrigemDaMeta(form: FormularioLimite) {
  val prazo = form.prazoMeta?.let { " Prazo da meta: ${UiFormatters.formatarData(it)}." }.orEmpty()
  Text(
    text = "Cópia de uma meta do desktop, que não será alterada.$prazo Confira o valor: aqui ele " +
      "vale por período, e na meta do desktop é o alvo total.",
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.testTag("limite_origem_meta"),
  )
}

@Composable
private fun SecaoBasico(
  form: FormularioLimite,
  erros: Map<CampoLimite, String>,
  showSensitive: Boolean,
  onAlterar: (FormularioLimite) -> Unit,
) {
  SecaoDoFormulario("Básico") {
    CampoDeTexto(
      valor = form.nome,
      onMudar = { onAlterar(form.copy(nome = it)) },
      rotulo = "Nome",
      erro = erros[CampoLimite.NOME],
      tag = "limite_nome_input",
    )
    Text("Período", style = MaterialTheme.typography.labelLarge)
    LinhaDeOpcoes(
      opcoes = PeriodoLimite.entries,
      marcada = form.periodo,
      rotulo = UiFormatters::rotuloPeriodoLimite,
      tag = { "limite_periodo_${it.codigo}" },
      onEscolher = { onAlterar(form.copy(periodo = it)) },
    )
    CampoDeTexto(
      valor = form.valor,
      onMudar = { onAlterar(form.copy(valor = it)) },
      rotulo = "Valor do período (R$)",
      erro = erros[CampoLimite.VALOR],
      tag = "limite_valor_input",
      teclado = KeyboardType.Decimal,
      oculto = !showSensitive,
    )
    LinhaComChave(
      titulo = "Ativo",
      descricao = "Pausado, continua salvo e visível, mas sai do destaque e dos alertas.",
      ligado = form.ativo,
      onMudar = { onAlterar(form.copy(ativo = it)) },
      tag = "limite_ativo_switch",
    )
  }
}

@Composable
private fun SecaoCategorias(
  form: FormularioLimite,
  configImportada: Boolean,
  categorias: List<ConfigCategoriaEntity>,
  onAlterar: (FormularioLimite) -> Unit,
) {
  var termo by rememberSaveable { mutableStateOf("") }
  var mostrarTodas by rememberSaveable { mutableStateOf(false) }
  val opcoes = remember(categorias) { EscolhaCategoria.opcoes(categorias).associateBy { it.id } }
  val escolhidas = form.categorias.map { it.id }.toSet()
  val alternar: (OpcaoCategoria) -> Unit = { opcao ->
    val novas = if (opcao.id in escolhidas) {
      form.categorias.filter { it.id != opcao.id }
    } else {
      form.categorias + CategoriaLimite(opcao.id, opcao.nome)
    }
    onAlterar(form.copy(categorias = novas))
  }

  SecaoDoFormulario("Categorias") {
    Text(
      text = if (form.categorias.isEmpty()) {
        "Nenhuma escolhida: conta qualquer gasto confirmado."
      } else {
        "Só contam os gastos destas categorias. Um grupo inclui tudo o que está abaixo dele."
      },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.testTag("limite_categorias_resumo"),
    )
    form.categorias.forEach { categoria ->
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = opcoes[categoria.id]?.caminho
            ?: "${categoria.nome} (não está mais na configuração)",
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = {
            onAlterar(form.copy(categorias = form.categorias.filter { it.id != categoria.id }))
          },
          modifier = Modifier.testTag("limite_remover_categoria_${categoria.id}"),
        ) {
          Text("Remover")
        }
      }
    }

    if (!configImportada) {
      AvisoAmbar(
        texto = "As categorias ainda não foram importadas. Você pode criar o limite sem escolher " +
          "categorias ou importar a configuração em Ajustes.",
        modifier = Modifier.testTag("limite_sem_config_aviso"),
      )
      BotaoImportar()
      return@SecaoDoFormulario
    }

    CampoDeTexto(
      valor = termo,
      onMudar = { termo = it },
      rotulo = "Buscar categoria",
      tag = "limite_buscar_categoria_input",
    )
    if (termo.isNotBlank()) {
      val encontradas = remember(categorias, termo) { EscolhaCategoria.buscar(categorias, termo) }
      if (encontradas.isEmpty()) {
        Text("Nenhuma categoria encontrada.", style = MaterialTheme.typography.bodySmall)
      }
      encontradas.forEach { LinhaDeCategoria(it, it.caminho, it.id in escolhidas, alternar) }
      return@SecaoDoFormulario
    }
    TextButton(
      onClick = { mostrarTodas = !mostrarTodas },
      modifier = Modifier.testTag("limite_todas_categorias_button"),
    ) {
      Text(if (mostrarTodas) "Fechar a lista" else "Ver todas as categorias")
    }
    if (mostrarTodas) {
      val grupos = remember(categorias) { EscolhaCategoria.grupos(categorias) }
      grupos.forEach { grupo ->
        val raiz = grupo.opcaoRaiz
        if (raiz != null) {
          LinhaDeCategoria(raiz, raiz.rotulo, raiz.id in escolhidas, alternar)
        } else {
          Text(text = grupo.nome, style = MaterialTheme.typography.titleSmall)
        }
        grupo.filhas.forEach { filha ->
          LinhaDeCategoria(
            opcao = filha,
            texto = filha.rotulo,
            marcada = filha.id in escolhidas,
            onAlternar = alternar,
            modifier = Modifier.padding(start = 24.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SecaoMetaPorDia(
  form: FormularioLimite,
  erros: Map<CampoLimite, String>,
  showSensitive: Boolean,
  onAlterar: (FormularioLimite) -> Unit,
) {
  SecaoDoFormulario("Meta por dia") {
    if (form.periodo != PeriodoLimite.MENSAL) {
      Text(
        text = "Disponível só em limites mensais.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("limite_meta_indisponivel"),
      )
      return@SecaoDoFormulario
    }
    LinhaDeOpcoes(
      opcoes = ModoMetaDiaria.entries,
      marcada = form.modoMeta,
      rotulo = UiFormatters::rotuloModoMeta,
      tag = { "limite_meta_${it.codigo}" },
      onEscolher = { onAlterar(form.copy(modoMeta = it)) },
    )
    Text(
      text = when (form.modoMeta) {
        ModoMetaDiaria.NENHUMA -> "O limite mostra só o total do mês."
        ModoMetaDiaria.RECALCULADA ->
          "Todo dia, divide o que resta do limite pelos dias que faltam no mês, contando hoje."
        ModoMetaDiaria.FIXA -> "Usa sempre o mesmo valor por dia."
      },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    when (form.modoMeta) {
      ModoMetaDiaria.NENHUMA -> Unit
      ModoMetaDiaria.FIXA -> CampoDeTexto(
        valor = form.metaFixa,
        onMudar = { onAlterar(form.copy(metaFixa = it)) },
        rotulo = "Valor por dia (R$)",
        erro = erros[CampoLimite.META_FIXA],
        tag = "limite_meta_fixa_input",
        teclado = KeyboardType.Decimal,
        oculto = !showSensitive,
      )
      ModoMetaDiaria.RECALCULADA -> {
        LinhaComChave(
          titulo = "Teto da meta",
          descricao = "Impede que a meta de um dia cresça demais depois de dias sem gasto.",
          ligado = form.tetoLigado,
          onMudar = { onAlterar(form.copy(tetoLigado = it)) },
          tag = "limite_teto_switch",
        )
        if (form.tetoLigado) {
          CampoDeTexto(
            valor = form.teto,
            onMudar = { onAlterar(form.copy(teto = it)) },
            rotulo = "Multiplicador do teto",
            ajuda = "1,5 = até uma vez e meia a média diária (limite ÷ dias do mês).",
            erro = erros[CampoLimite.TETO],
            tag = "limite_teto_input",
            teclado = KeyboardType.Decimal,
          )
        }
      }
    }
  }
}

@Composable
private fun SecaoAlertas(
  form: FormularioLimite,
  erros: Map<CampoLimite, String>,
  onAlterar: (FormularioLimite) -> Unit,
) {
  SecaoDoFormulario("Alertas") {
    LinhaComChave(
      titulo = "Alertas deste limite",
      descricao = "Só gastos confirmados contam. Cada percentual avisa uma vez por período. " +
        "Nada é avisado das 22h às 8h.",
      ligado = form.alertas,
      onMudar = { onAlterar(form.copy(alertas = it)) },
      tag = "limite_alertas_switch",
    )
    CampoDeTexto(
      valor = form.limiares,
      onMudar = { onAlterar(form.copy(limiares = it)) },
      rotulo = "Avisar ao chegar em (%)",
      ajuda = "Separe por vírgula, por exemplo 50, 80, 100. De 1 a 200.",
      erro = erros[CampoLimite.LIMIARES],
      tag = "limite_limiares_input",
    )
  }
}

@Composable
private fun SecaoDoFormulario(titulo: String, conteudo: @Composable () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = titulo,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      conteudo()
    }
  }
}

@Composable
private fun <T> LinhaDeOpcoes(
  opcoes: List<T>,
  marcada: T,
  rotulo: (T) -> String,
  tag: (T) -> String,
  onEscolher: (T) -> Unit,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    opcoes.forEach { opcao ->
      FilterChip(
        selected = opcao == marcada,
        onClick = { onEscolher(opcao) },
        label = { Text(rotulo(opcao)) },
        leadingIcon = iconeDeMarcado(opcao == marcada),
        modifier = Modifier.testTag(tag(opcao)),
      )
    }
  }
}

@Composable
private fun LinhaDeCategoria(
  opcao: OpcaoCategoria,
  texto: String,
  marcada: Boolean,
  onAlternar: (OpcaoCategoria) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .toggleable(value = marcada, role = Role.Checkbox, onValueChange = { onAlternar(opcao) })
      .testTag("limite_categoria_${opcao.id}"),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Checkbox(checked = marcada, onCheckedChange = null)
    Text(text = texto, style = MaterialTheme.typography.bodyMedium)
  }
}

/** [oculto] mascara o que está digitado, seguindo o olho da tela. */
@Composable
private fun CampoDeTexto(
  valor: String,
  onMudar: (String) -> Unit,
  rotulo: String,
  tag: String,
  ajuda: String? = null,
  erro: String? = null,
  teclado: KeyboardType = KeyboardType.Text,
  oculto: Boolean = false,
) {
  OutlinedTextField(
    value = valor,
    onValueChange = onMudar,
    label = { Text(rotulo) },
    singleLine = true,
    isError = erro != null,
    keyboardOptions = KeyboardOptions(keyboardType = teclado),
    visualTransformation = if (oculto) PasswordVisualTransformation() else VisualTransformation.None,
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
  )
  if (erro != null) {
    TextoDeErro(erro)
  } else if (ajuda != null) {
    Text(
      text = ajuda,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun TextoDeErro(texto: String, modifier: Modifier = Modifier) {
  Text(
    text = texto,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.error,
    modifier = modifier,
  )
}
