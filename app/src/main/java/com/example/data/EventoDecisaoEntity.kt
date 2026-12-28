package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Evento imutável de decisão do usuário sobre um grupo de avisos ([grupoId]).
 * Corrigir, ignorar ou desfazer sempre gera um novo evento; só statusEnvio/enviadoEmMs mudam.
 *
 * Qualquer mudança de coluna ou índice exige nova migração em [AppDatabase].
 */
@Entity(
  tableName = "eventos_decisao",
  indices = [
    Index(value = ["dispositivoId", "sequencia"], unique = true),
    Index(value = ["grupoId", "criadoEmMs"]),
    Index(value = ["statusEnvio", "sequencia"]),
  ],
)
data class EventoDecisaoEntity(
  @PrimaryKey
  val eventoId: String,
  val dispositivoId: String,
  /** Monotônica por dispositivo. */
  val sequencia: Long,
  val criadoEmMs: Long,
  /** Código de TipoEventoDecisao. */
  val tipo: String,
  /** Captura que originou a decisão; pode já ter sido removida pela limpeza de 90 dias. */
  val registroId: String,
  /** Chave da captura de origem; sozinha não identifica o grupo. */
  val chaveNotificacao: String,
  /** Grupo de avisos ao qual a decisão se aplica, calculado por GrupoAvisos.grupoId. */
  val grupoId: String,
  /** Código de NaturezaMovimento; null em ignorado/desfeito. */
  val natureza: String?,
  /** ID estável da configuração importada; null antes da primeira importação. */
  val categoriaId: String?,
  /** Nome exibido na hora da decisão. */
  val categoriaNome: String?,
  val configVersao: Long?,
  val nota: String?,
  val statusEnvio: String = STATUS_PENDENTE,
  val enviadoEmMs: Long? = null,
) {
  companion object {
    const val STATUS_PENDENTE = "pendente"
    const val STATUS_ENVIADO = "enviado"
  }
}
