package com.example.data

import androidx.room.Entity

/**
 * Limiar já tratado de um limite, para não avisar de novo no mesmo período. Um salto sobre vários
 * limiares grava uma linha para cada um, com o mesmo [enviadoEmMs].
 *
 * Sem chave estrangeira para limites: excluir um limite não pode zerar a contagem de avisos com
 * som do dia. As linhas antigas saem na limpeza de [AlertasLimiteDao.aplicar].
 *
 * Qualquer mudança de coluna exige nova migração em AppDatabase.
 */
@Entity(
  tableName = "alertas_limite",
  primaryKeys = ["limiteId", "serie", "janelaInicio", "limiar"],
)
data class AlertaLimiteEntity(
  val limiteId: String,
  /** Código de SerieAlerta. */
  val serie: String,
  /** Primeiro dia do período, ou o próprio dia na meta do dia (aaaa-mm-dd). */
  val janelaInicio: String,
  val limiar: Int,
  /** Código de EstadoAlerta. */
  val estado: String,
  /** Hora do aviso; em adiado e descartado, a hora em que o limiar foi atingido. */
  val enviadoEmMs: Long,
  /** Só true em aviso enviado com som. */
  val audivel: Boolean,
)
