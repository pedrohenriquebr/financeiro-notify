package com.example.data

import kotlinx.serialization.Serializable

/** Estado do envio de extrato neste aparelho. Nunca guarda conteúdo nem o nome original. */
@Serializable
data class ExtratoPrefs(
  val ultimoSha256: String? = null,
  /** Nome no Drive (contrato extrato-v1). */
  val ultimoNome: String? = null,
  val ultimoEnvioMs: Long? = null,
  val erro: String? = null,
  val reserva: ReservaExtrato? = null,
)

/** ID e nome reservados antes do envio, para que a repetição não crie um segundo arquivo. */
@Serializable
data class ReservaExtrato(
  val sha256: String,
  val driveFileId: String,
  val nome: String,
)
