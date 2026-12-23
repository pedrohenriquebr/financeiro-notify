package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Lote imutável gerado para envio idempotente ao Google Drive.
 * O payloadJson determinístico garante que qualquer reenvio reutilize o exato mesmo conteúdo.
 */
@Entity(
  tableName = "lotes",
  indices = [
    Index(value = ["status", "geradoEmMs"]),
    Index(value = ["enviadoEmMs"]),
  ],
)
data class SyncBatchEntity(
  @PrimaryKey
  val loteId: String,
  val driveFileId: String,
  val nomeArquivo: String,
  val geradoEm: String,
  val geradoEmMs: Long,
  val status: String,
  val tentativas: Int,
  val ultimoErro: String?,
  val enviadoEmMs: Long?,
  val payloadJson: String,
) {
  companion object {
    const val STATUS_PENDENTE = "pendente"
    const val STATUS_ENVIADO = "enviado"
    const val STATUS_ERRO = "erro"
  }
}
