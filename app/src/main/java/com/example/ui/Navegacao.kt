package com.example.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.avisos.DestinoAviso

/**
 * Abas da navegação; Ajustes fica na engrenagem do topo.
 * [tag] completa os testTags nav_* (barra inferior) e rail_* (trilho lateral).
 */
internal enum class AppTab(val label: String, val icone: ImageVector, val tag: String) {
  HOME("Principal", Icons.Rounded.Home, "home"),
  MOVIMENTOS("Movimentos", Icons.Rounded.SwapVert, "movimentos"),
  REVISAR("Revisar", Icons.Rounded.TaskAlt, "revisar"),
  LIMITES("Plano", Icons.Rounded.Speed, "limites"),
}

/** Tela secundária, aberta por cima de uma aba. [codigo] é o que vai para o estado salvo. */
internal sealed interface Rota {
  val codigo: String

  data class Detalhe(val registroId: String) : Rota {
    override val codigo: String get() = "$PREFIXO_DETALHE$registroId"
  }

  data object Ajustes : Rota {
    override val codigo = "ajustes"
  }

  data class Secao(val secao: SecaoAjustes) : Rota {
    override val codigo: String get() = "$PREFIXO_SECAO${secao.name}"
  }

  data object Contas : Rota {
    override val codigo = "contas"
  }

  /** [contaId] vazio = transações sem conta. */
  data class Conta(val contaId: String) : Rota {
    override val codigo: String get() = "$PREFIXO_CONTA$contaId"
  }

  data object Analise : Rota {
    override val codigo = "analise"
  }

  data object Decisoes : Rota {
    override val codigo = "decisoes"
  }

  data object Regras : Rota {
    override val codigo = "regras"
  }

  companion object {
    private const val PREFIXO_DETALHE = "detalhe:"
    private const val PREFIXO_SECAO = "secao:"
    private const val PREFIXO_CONTA = "conta:"

    /** null para um código desconhecido (estado salvo por outra versão). */
    fun de(codigo: String): Rota? = when {
      codigo.startsWith(PREFIXO_DETALHE) -> Detalhe(codigo.removePrefix(PREFIXO_DETALHE))
      codigo == Ajustes.codigo -> Ajustes
      codigo.startsWith(PREFIXO_SECAO) -> SecaoAjustes.entries
        .firstOrNull { it.name == codigo.removePrefix(PREFIXO_SECAO) }
        ?.let(::Secao)
      codigo == Analise.codigo -> Analise
      codigo == Decisoes.codigo -> Decisoes
      codigo == Regras.codigo -> Regras
      codigo == Contas.codigo -> Contas
      codigo.startsWith(PREFIXO_CONTA) -> Conta(codigo.removePrefix(PREFIXO_CONTA))
      else -> null
    }
  }
}

/** Aba atual e pilha de telas secundárias. Voltar: pilha, depois a aba, depois Principal. */
@Stable
internal class Navegacao(
  abaInicial: AppTab = AppTab.HOME,
  pilhaInicial: List<Rota> = emptyList(),
  parteInicial: PartePlano = PartePlano.MES,
) {
  /** Parte aberta na aba Plano. */
  var partePlano by mutableStateOf(parteInicial)

  var aba by mutableStateOf(abaInicial)
    private set
  var pilha by mutableStateOf(pilhaInicial)
    private set

  val topo: Rota? get() = pilha.lastOrNull()

  /** Identifica a tela visível, para guardar a rolagem de cada uma. */
  val chaveDaTela: String get() = topo?.codigo ?: "aba:${aba.name}"

  fun empilhar(rota: Rota) {
    pilha = pilha.filter { it != rota } + rota
  }

  /** false quando não havia tela para fechar nem aba para trocar. */
  fun voltar(): Boolean = when {
    pilha.isNotEmpty() -> {
      pilha = pilha.dropLast(1)
      true
    }
    aba != AppTab.HOME -> {
      aba = AppTab.HOME
      true
    }
    else -> false
  }

  /** Trocar de aba limpa a pilha. */
  fun abrirAba(nova: AppTab) {
    pilha = emptyList()
    aba = nova
  }

  fun abrirLimites() {
    abrirAba(AppTab.LIMITES)
    partePlano = PartePlano.LIMITES
  }

  /** Toque em um aviso: limite abre Limites; registro abre o Detalhe, e Voltar leva a Revisar. */
  fun abrirAviso(destino: DestinoAviso) {
    if (destino.limites) abrirLimites() else abrirAba(AppTab.REVISAR)
    destino.registroId?.let { empilhar(Rota.Detalhe(it)) }
  }

  fun salvar(): List<String> = listOf(aba.name, partePlano.name) + pilha.map { it.codigo }

  companion object {
    fun restaurar(salvo: List<String>): Navegacao = Navegacao(
      abaInicial = AppTab.entries.firstOrNull { it.name == salvo.firstOrNull() } ?: AppTab.HOME,
      pilhaInicial = salvo.drop(2).mapNotNull(Rota::de),
      parteInicial = PartePlano.entries.firstOrNull { it.name == salvo.getOrNull(1) }
        ?: PartePlano.MES,
    )

    val Saver: Saver<Navegacao, Any> = listSaver(
      save = { it.salvar() },
      restore = { restaurar(it) },
    )
  }
}
