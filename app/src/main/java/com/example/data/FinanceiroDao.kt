package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceiroDao {

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun inserirRegistro(registro: NotificationRecordEntity): Long

  @Query(
    """
    SELECT * FROM registros
    WHERE chaveNotificacao = :chaveNotificacao
    ORDER BY criadoEmMs DESC, quandoMs DESC
    LIMIT 1
    """
  )
  suspend fun buscarUltimoRegistroPorChave(chaveNotificacao: String): NotificationRecordEntity?

  @Query("SELECT * FROM registros WHERE id = :id")
  suspend fun buscarRegistroPorId(id: String): NotificationRecordEntity?

  @Query(
    """
    SELECT * FROM registros
    ORDER BY quandoMs DESC, criadoEmMs DESC
    LIMIT 50
    """
  )
  fun observarUltimos50(): Flow<List<NotificationRecordEntity>>

  /** Registros com quandoMs em [inicioMs, fimMs), sem limite de quantidade. */
  @Query(
    """
    SELECT * FROM registros
    WHERE quandoMs >= :inicioMs AND quandoMs < :fimMs
    ORDER BY quandoMs DESC, criadoEmMs DESC
    """
  )
  fun observarPorPeriodo(inicioMs: Long, fimMs: Long): Flow<List<NotificationRecordEntity>>

  /** As [limite] capturas mais recentes com quandoMs a partir de [inicioMs]. */
  @Query(
    """
    SELECT * FROM registros
    WHERE quandoMs >= :inicioMs
    ORDER BY quandoMs DESC, criadoEmMs DESC
    LIMIT :limite
    """
  )
  fun observarRecentes(inicioMs: Long, limite: Int): Flow<List<NotificationRecordEntity>>

  @Query(
    """
    SELECT COUNT(*) FROM registros r
    LEFT JOIN lotes l ON r.loteId = l.loteId
    WHERE r.loteId IS NULL OR l.status = 'pendente'
    """
  )
  fun observarContagemPendentes(): Flow<Int>

  @Query(
    """
    SELECT COUNT(*) FROM registros r
    INNER JOIN lotes l ON r.loteId = l.loteId
    WHERE l.status = 'enviado'
    """
  )
  fun observarContagemEnviados(): Flow<Int>

  @Query(
    """
    SELECT COUNT(*) FROM registros r
    INNER JOIN lotes l ON r.loteId = l.loteId
    WHERE l.status = 'erro'
    """
  )
  fun observarContagemErros(): Flow<Int>

  @Query(
    """
    SELECT * FROM lotes
    WHERE status = 'pendente'
    ORDER BY geradoEmMs ASC
    """
  )
  suspend fun listarLotesPendentes(): List<SyncBatchEntity>

  @Query(
    """
    SELECT * FROM lotes
    WHERE status = 'erro'
    ORDER BY geradoEmMs ASC
    """
  )
  suspend fun listarLotesComErro(): List<SyncBatchEntity>

  @Query(
    """
    SELECT * FROM registros
    WHERE loteId IS NULL
    ORDER BY quandoMs ASC, criadoEmMs ASC
    LIMIT :limite
    """
  )
  suspend fun buscarRegistrosSemLote(limite: Int): List<NotificationRecordEntity>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirLote(lote: SyncBatchEntity)

  @Query("UPDATE registros SET loteId = :loteId WHERE id IN (:ids) AND loteId IS NULL")
  suspend fun associarRegistrosAoLote(ids: List<String>, loteId: String): Int

  @Query(
    """
    UPDATE lotes
    SET status = :status,
        tentativas = :tentativas,
        ultimoErro = :ultimoErro,
        enviadoEmMs = :enviadoEmMs
    WHERE loteId = :loteId
    """
  )
  suspend fun atualizarStatusLote(
    loteId: String,
    status: String,
    tentativas: Int,
    ultimoErro: String?,
    enviadoEmMs: Long?,
  )

  @Query("SELECT * FROM lotes WHERE loteId = :loteId LIMIT 1")
  suspend fun buscarLotePorId(loteId: String): SyncBatchEntity?

  @Query("SELECT * FROM registros WHERE loteId = :loteId")
  suspend fun buscarRegistrosPorLote(loteId: String): List<NotificationRecordEntity>

  @Transaction
  suspend fun criarLoteEAssociarRegistros(
    lote: SyncBatchEntity,
    registroIds: List<String>,
  ) {
    inserirLote(lote)
    associarRegistrosAoLote(registroIds, lote.loteId)
  }

  /** Mesmo critério de [apagarRegistrosEnviadosAnterioresA]; alterar os dois juntos. */
  @Query(
    """
    SELECT COUNT(*) FROM registros r
    INNER JOIN lotes l ON r.loteId = l.loteId
    WHERE l.status = 'enviado'
      AND l.enviadoEmMs IS NOT NULL
      AND l.enviadoEmMs < :limiteMs
      AND NOT EXISTS (
        SELECT 1 FROM eventos_decisao e
        WHERE e.grupoId = CASE
            WHEN r.valorCentavos IS NOT NULL AND r.sinal IS NOT NULL
            THEN r.chaveNotificacao || '|v' || r.valorCentavos || '|s' || r.sinal
            ELSE r.chaveNotificacao
          END
          AND e.statusEnvio = 'pendente'
      )
    """
  )
  suspend fun contarEnviadosAnterioresA(limiteMs: Long): Int

  /**
   * Preserva o grupo inteiro enquanto houver decisão dele ainda não enviada.
   * O CASE reproduz GrupoAvisos.grupoId; alterar os dois juntos.
   */
  @Query(
    """
    DELETE FROM registros
    WHERE loteId IN (
      SELECT loteId FROM lotes
      WHERE status = 'enviado'
        AND enviadoEmMs IS NOT NULL
        AND enviadoEmMs < :limiteMs
    )
    AND NOT EXISTS (
      SELECT 1 FROM eventos_decisao e
      WHERE e.grupoId = CASE
          WHEN registros.valorCentavos IS NOT NULL AND registros.sinal IS NOT NULL
          THEN registros.chaveNotificacao || '|v' || registros.valorCentavos || '|s' || registros.sinal
          ELSE registros.chaveNotificacao
        END
        AND e.statusEnvio = 'pendente'
    )
    """
  )
  suspend fun apagarRegistrosEnviadosAnterioresA(limiteMs: Long): Int

  @Query(
    """
    DELETE FROM lotes
    WHERE status = 'enviado'
      AND enviadoEmMs IS NOT NULL
      AND enviadoEmMs < :limiteMs
      AND NOT EXISTS (SELECT 1 FROM registros r WHERE r.loteId = lotes.loteId)
    """
  )
  suspend fun apagarLotesEnviadosVaziosAnterioresA(limiteMs: Long): Int

  @Transaction
  suspend fun limparEnviadosAntigos(limiteMs: Long): Int {
    val removidos = apagarRegistrosEnviadosAnterioresA(limiteMs)
    apagarLotesEnviadosVaziosAnterioresA(limiteMs)
    return removidos
  }
}
