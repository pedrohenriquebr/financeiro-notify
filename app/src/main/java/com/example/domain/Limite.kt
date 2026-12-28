package com.example.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Período em que o gasto é contado; [codigo] é o valor gravado no banco. */
enum class PeriodoLimite(val codigo: String) {
  DIARIO("diario"),

  /** De segunda a domingo; não zera na virada do mês. */
  SEMANAL("semanal"),

  /** Do dia 1 ao último dia do mês. */
  MENSAL("mensal");

  companion object {
    fun deCodigo(codigo: String?): PeriodoLimite? = entries.firstOrNull { it.codigo == codigo }
  }
}

/** Meta por dia de um limite mensal; [codigo] é o valor gravado no banco. */
enum class ModoMetaDiaria(val codigo: String) {
  NENHUMA("nenhuma"),

  /** O que resta do limite dividido pelos dias que faltam. */
  RECALCULADA("recalculada"),

  /** Sempre o mesmo valor, escolhido pelo usuário. */
  FIXA("fixa");

  companion object {
    fun deCodigo(codigo: String?): ModoMetaDiaria? = entries.firstOrNull { it.codigo == codigo }
  }
}

/** De onde veio o limite; [codigo] é o valor gravado no banco. */
enum class OrigemLimite(val codigo: String) {
  /** Criado no celular; a importação só o altera se o arquivo trouxer o mesmo ID. */
  MANUAL("manual"),

  /** Veio na configuração do desktop. */
  IMPORTADO("importado");

  companion object {
    fun deCodigo(codigo: String?): OrigemLimite? = entries.firstOrNull { it.codigo == codigo }
  }
}

/** Categoria escolhida; [nome] é o do momento da escolha, para quando ela sair da configuração. */
data class CategoriaLimite(val id: String, val nome: String)

/**
 * Limite ou meta de gasto, criado no celular ou importado do desktop. É um conceito só, todo
 * configurável: "Dia a dia" é apenas um modelo de preenchimento ([ModeloLimite]), não um tipo.
 */
data class Limite(
  val id: String,
  val nome: String,
  val periodo: PeriodoLimite,
  val valorCentavos: Long,
  /**
   * Vazia = qualquer gasto confirmado, inclusive sem categoria. Escolher um grupo inclui todas as
   * categorias abaixo dele.
   */
  val categorias: List<CategoriaLimite> = emptyList(),
  /** Avisar quando o gasto confirmado atingir os [limiares]. */
  val alertas: Boolean = true,
  /** Percentuais do limite, em ordem crescente e sem repetição. */
  val limiares: List<Int> = LIMIARES_PADRAO,
  /** Só vale em [PeriodoLimite.MENSAL]. */
  val modoMeta: ModoMetaDiaria = ModoMetaDiaria.NENHUMA,
  /** Preenchido somente em [ModoMetaDiaria.FIXA]. */
  val metaFixaCentavos: Long? = null,
  /** Teto da meta recalculada, em centésimos da base diária (150 = 1,5x); null = sem teto. */
  val tetoMetaCentesimos: Int? = TETO_PADRAO_CENTESIMOS,
  val ativo: Boolean = true,
  /** Meta do desktop que serviu de ponto de partida; ela pode não existir mais. */
  val metaDesktopId: String? = null,
  /** Prazo ISO (aaaa-mm-dd) copiado da meta do desktop. */
  val prazoMeta: String? = null,
  val criadoEmMs: Long = 0L,
  /**
   * Editar no celular um limite importado não muda a origem: a próxima importação que o trouxer
   * sobrescreve a edição.
   */
  val origem: OrigemLimite = OrigemLimite.MANUAL,
) {
  companion object {
    val LIMIARES_PADRAO = listOf(80, 100)
    const val TETO_PADRAO_CENTESIMOS = 150
  }
}

/** Dias do período, com as duas pontas incluídas. */
data class JanelaLimite(val inicio: LocalDate, val fim: LocalDate) {

  val totalDias: Int get() = ChronoUnit.DAYS.between(inicio, fim).toInt() + 1

  operator fun contains(data: LocalDate): Boolean = data >= inicio && data <= fim

  /** Conta o próprio [hoje]: no último dia, resta 1. */
  fun diasRestantes(hoje: LocalDate): Int = ChronoUnit.DAYS.between(hoje, fim).toInt() + 1

  companion object {
    fun de(periodo: PeriodoLimite, hoje: LocalDate): JanelaLimite = when (periodo) {
      PeriodoLimite.DIARIO -> JanelaLimite(hoje, hoje)
      PeriodoLimite.SEMANAL -> {
        val segunda = hoje.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        JanelaLimite(segunda, segunda.plusDays(6))
      }
      PeriodoLimite.MENSAL ->
        JanelaLimite(hoje.withDayOfMonth(1), hoje.with(TemporalAdjusters.lastDayOfMonth()))
    }
  }
}
