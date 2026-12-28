package com.example.avisos

import com.example.data.ConfigCategoriaEntity
import com.example.domain.CalculoLimites
import com.example.domain.CategoriaLimite
import com.example.domain.DiaSemana
import com.example.domain.LancamentoGasto
import com.example.domain.LembreteAlmoco
import com.example.domain.Limite
import com.example.domain.PeriodoLimite
import com.example.domain.ProgressoLimite
import com.example.parser.TextNormalizer
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

enum class MomentoLembrete {
  /** Hoje é dia, mas o horário ainda não chegou. */
  CEDO,
  AVISAR,

  /** Desligado, dia fora da lista ou tarde demais para perguntar. */
  NAO_AVISAR,
}

/** [texto] null = só o título. */
data class ConteudoLembrete(val titulo: String, val texto: String?)

/** Regras puras do lembrete de almoço, sem APIs do Android e sem relógio próprio. */
object RegrasLembreteAlmoco {

  /** Sem valor nem nome: tela bloqueada. */
  const val TITULO_SEM_DADOS = "Lembrete de almoço"
  const val PERGUNTA = "Já almoçou?"

  private const val CATEGORIA_PADRAO = "Alimentação"

  /** O Android pode atrasar o trabalho; depois disso, a pergunta perdeu o sentido. */
  private val ATRASO_ACEITO: Duration = Duration.ofHours(3)

  fun momento(lembrete: LembreteAlmoco, agora: ZonedDateTime): MomentoLembrete {
    if (!lembrete.ligado || DiaSemana.de(agora.toLocalDate()) !in lembrete.dias) {
      return MomentoLembrete.NAO_AVISAR
    }
    val atraso = Duration.between(lembrete.horario, agora.toLocalTime())
    return when {
      atraso.isNegative -> MomentoLembrete.CEDO
      atraso <= ATRASO_ACEITO -> MomentoLembrete.AVISAR
      else -> MomentoLembrete.NAO_AVISAR
    }
  }

  /** Sempre depois de [agora]; null se o lembrete estiver desligado ou sem dias. */
  fun proximo(lembrete: LembreteAlmoco, agora: ZonedDateTime): ZonedDateTime? {
    if (!lembrete.ligado) return null
    // Até 7 dias à frente: o único dia da semana pode ser hoje, com o horário já passado.
    return (0L..7L)
      .map { agora.toLocalDate().plusDays(it) }
      .filter { DiaSemana.de(it) in lembrete.dias }
      .map { it.atTime(lembrete.horario).atZone(agora.zone) }
      .firstOrNull { it.isAfter(agora) }
  }

  /**
   * Com gasto confirmado hoje na categoria de referência (ou abaixo dela), informa quanto foi, sem
   * perguntar; senão, pergunta. Vale o líquido: gasto todo estornado não conta. [lancamentos] vem
   * de [CalculoLimites.lancamentos], então o que está a revisar não conta como confirmado.
   */
  fun conteudo(
    lembrete: LembreteAlmoco,
    lancamentos: List<LancamentoGasto>,
    categorias: List<ConfigCategoriaEntity>,
    limites: List<Limite>,
    hoje: LocalDate,
    ocultarValores: Boolean,
  ): ConteudoLembrete {
    val categoria = categoriaDeReferencia(lembrete, categorias)
    val gastoHoje = categoria?.let { gastoDeHoje(it, lancamentos, categorias, hoje) } ?: 0L
    val registrado = gastoHoje > 0L

    if (ocultarValores) {
      return if (registrado) {
        ConteudoLembrete(TITULO_SEM_DADOS, "O gasto de hoje já está registrado.")
      } else {
        ConteudoLembrete(PERGUNTA, texto = null)
      }
    }

    val situacao = when {
      // Sem categoria não dá para saber se houve gasto.
      categoria == null -> null
      registrado -> "${categoria.nome} hoje: ${RegrasAlertaLimite.reais(gastoHoje)}."
      else -> "Nenhum gasto confirmado hoje em ${categoria.nome}."
    }
    val progresso = limiteDeReferencia(lembrete, categoria, limites)
      ?.let { CalculoLimites.progresso(it, lancamentos, categorias, hoje) }
      ?.takeIf { !it.pausado }
      ?.let { fraseDoProgresso(it) }
    return ConteudoLembrete(
      titulo = if (registrado) TITULO_SEM_DADOS else PERGUNTA,
      texto = listOfNotNull(situacao, progresso).joinToString(" ").ifEmpty { null },
    )
  }

  /** Arquivada ou removida não serve; por nome, só se não houver outra igual. */
  private fun categoriaDeReferencia(
    lembrete: LembreteAlmoco,
    categorias: List<ConfigCategoriaEntity>,
  ): ConfigCategoriaEntity? {
    val ativas = categorias.filter { !it.arquivada }
    if (lembrete.categoriaId != null) return ativas.firstOrNull { it.id == lembrete.categoriaId }
    val nome = TextNormalizer.paraBuscaSemAcento(CATEGORIA_PADRAO)
    return ativas.singleOrNull { TextNormalizer.paraBuscaSemAcento(it.nome) == nome }
  }

  /** O limite escolhido ou, sem escolha, o semanal ativo mais específico que usa a categoria. */
  private fun limiteDeReferencia(
    lembrete: LembreteAlmoco,
    categoria: ConfigCategoriaEntity?,
    limites: List<Limite>,
  ): Limite? {
    if (lembrete.limiteId != null) return limites.firstOrNull { it.id == lembrete.limiteId }
    return limites
      .filter { it.ativo && it.periodo == PeriodoLimite.SEMANAL }
      .filter { limite -> limite.categorias.any { it.id == categoria?.id } }
      .minByOrNull { it.categorias.size }
  }

  /** As mesmas contas de um limite diário só com a [categoria]. */
  private fun gastoDeHoje(
    categoria: ConfigCategoriaEntity,
    lancamentos: List<LancamentoGasto>,
    categorias: List<ConfigCategoriaEntity>,
    hoje: LocalDate,
  ): Long = CalculoLimites.progresso(
    limite = Limite(
      id = "",
      nome = "",
      periodo = PeriodoLimite.DIARIO,
      valorCentavos = 1L,
      categorias = listOf(CategoriaLimite(categoria.id, categoria.nome)),
    ),
    lancamentos = lancamentos,
    categorias = categorias,
    hoje = hoje,
  ).confirmadoCentavos

  /** Ex.: "Comida fora: R$ 68 de R$ 100 na semana (68%)." */
  private fun fraseDoProgresso(progresso: ProgressoLimite): String {
    val limite = progresso.limite
    // Estornos podem deixar o período negativo.
    val gasto = RegrasAlertaLimite.reais(progresso.confirmadoCentavos.coerceAtLeast(0L))
    val periodo = when (limite.periodo) {
      PeriodoLimite.DIARIO -> "hoje"
      PeriodoLimite.SEMANAL -> "na semana"
      PeriodoLimite.MENSAL -> "no mês"
    }
    return "${limite.nome}: $gasto de ${RegrasAlertaLimite.reais(limite.valorCentavos)} $periodo " +
      "(${progresso.percentual}%)."
  }
}
