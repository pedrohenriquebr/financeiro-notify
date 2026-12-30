package com.example.itau.model

import java.time.LocalDate
import java.time.LocalDateTime

/** Palavra posicionada de uma página. [x0] e [x1] são as bordas; [y] cresce para baixo. */
data class Token(
  val pagina: Int,
  val x0: Float,
  val x1: Float,
  val y: Float,
  val texto: String,
)

data class Lancamento(
  val tipo: String,
  /** Texto do PDF, já sem CPF, CNPJ, agência e conta. */
  val descricao: String,
  val valorCentavos: Long,
  val ocorrencia: Int,
)

data class Dia(
  val data: LocalDate,
  val parcial: Boolean,
  val saldoCentavos: Long?,
  val lancamentos: List<Lancamento>,
)

/** Extrato completo e validado; não existe versão parcial. */
data class ExtratoItau(
  val contaRef: String,
  val inicio: LocalDate,
  val fim: LocalDate,
  val emitidoEm: LocalDateTime,
  val saldoInicialImplicitoCentavos: Long,
  val saldoFinalCentavos: Long,
  val dias: List<Dia>,
  val avisos: List<String>,
)
