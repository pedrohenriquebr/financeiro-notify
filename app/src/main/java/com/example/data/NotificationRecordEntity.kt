package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Registro imutável de uma notificação financeira aceita pelo filtro de segurança.
 * Títulos e textos já chegam com CPFs mascarados.
 */
@Entity(
  tableName = "registros",
  indices = [
    Index(value = ["loteId"]),
    Index(value = ["chaveNotificacao", "criadoEmMs"]),
    Index(value = ["criadoEmMs"]),
  ],
)
data class NotificationRecordEntity(
  @PrimaryKey
  val id: String,
  val conteudoHash: String,
  val chaveNotificacao: String,
  val banco: String,
  val pacote: String,
  val quandoMs: Long,
  val dataHora: String,
  val valorCentavos: Long?,
  val moeda: String?,
  val sinal: Int?,
  val tipo: String,
  val situacao: String,
  val estabelecimento: String?,
  val titulo: String,
  val texto: String,
  val revisar: Boolean,
  val motivosRevisaoJson: String,
  val criadoEmMs: Long,
  val loteId: String? = null,
)
