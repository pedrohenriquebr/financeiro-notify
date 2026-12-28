package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.domain.DecisoesVigentes
import kotlinx.coroutines.flow.Flow

/** Eventos de decisão: só inserção, exceto [marcarEnviados]. Não adicionar outro UPDATE nem DELETE. */
@Dao
interface DecisoesDao {

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirEvento(evento: EventoDecisaoEntity)

  @Query("SELECT MAX(sequencia) FROM eventos_decisao WHERE dispositivoId = :dispositivoId")
  suspend fun buscarMaiorSequencia(dispositivoId: String): Long?

  @Query("SELECT MAX(criadoEmMs) FROM eventos_decisao WHERE grupoId = :grupoId")
  suspend fun buscarUltimoCriadoEmMs(grupoId: String): Long?

  /**
   * Grava [rascunho] com a próxima sequência do dispositivo e devolve o evento gravado.
   *
   * criadoEmMs nunca fica antes do último evento do mesmo grupo: se o relógio do aparelho for
   * atrasado, a decisão nova ainda precisa prevalecer (o empate é resolvido pela sequência).
   */
  @Transaction
  suspend fun inserirComProximaSequencia(rascunho: EventoDecisaoEntity): EventoDecisaoEntity {
    val sequencia = (buscarMaiorSequencia(rascunho.dispositivoId) ?: 0L) + 1L
    val ultimoDoGrupo = buscarUltimoCriadoEmMs(rascunho.grupoId) ?: rascunho.criadoEmMs
    val evento = rascunho.copy(
      sequencia = sequencia,
      criadoEmMs = maxOf(rascunho.criadoEmMs, ultimoDoGrupo),
    )
    inserirEvento(evento)
    return evento
  }

  @Query("SELECT * FROM eventos_decisao WHERE grupoId = :grupoId")
  suspend fun listarEventosDoGrupo(grupoId: String): List<EventoDecisaoEntity>

  /**
   * Grava [rascunho] só se o grupo não tiver decisão vigente; senão devolve null. Leitura e
   * gravação ficam na mesma transação, para não competir com uma decisão tomada na tela.
   */
  @Transaction
  suspend fun inserirSeGrupoSemDecisao(rascunho: EventoDecisaoEntity): EventoDecisaoEntity? {
    val vigentes = DecisoesVigentes.derivar(listarEventosDoGrupo(rascunho.grupoId))
    return if (vigentes.isEmpty()) inserirComProximaSequencia(rascunho) else null
  }

  @Query("SELECT * FROM eventos_decisao ORDER BY criadoEmMs ASC, sequencia ASC")
  fun observarEventos(): Flow<List<EventoDecisaoEntity>>

  /** Capturas com estabelecimento que originaram decisões; base da sugestão de categoria. */
  @Query(
    """
    SELECT * FROM registros
    WHERE estabelecimento IS NOT NULL
      AND id IN (SELECT registroId FROM eventos_decisao)
    """
  )
  fun observarRegistrosComDecisao(): Flow<List<NotificationRecordEntity>>

  /**
   * Próximos eventos a enviar, em ordem de sequência. Só de um dispositivoId por vez, porque o
   * arquivo de eventos pertence a um único dispositivo.
   */
  @Query(
    """
    SELECT * FROM eventos_decisao
    WHERE statusEnvio = 'pendente'
      AND dispositivoId = (
        SELECT dispositivoId FROM eventos_decisao
        WHERE statusEnvio = 'pendente'
        ORDER BY criadoEmMs ASC, sequencia ASC
        LIMIT 1
      )
    ORDER BY sequencia ASC
    LIMIT :limite
    """
  )
  suspend fun listarPendentesEnvio(limite: Int): List<EventoDecisaoEntity>

  @Query("SELECT * FROM eventos_decisao WHERE eventoId IN (:eventoIds) ORDER BY sequencia ASC")
  suspend fun listarEventosPorIds(eventoIds: List<String>): List<EventoDecisaoEntity>

  @Query("SELECT COUNT(*) FROM eventos_decisao WHERE statusEnvio = :statusEnvio")
  fun observarContagemPorStatus(statusEnvio: String): Flow<Int>

  /**
   * ÚNICA atualização permitida em eventos existentes, reservada para o envio ao Drive:
   * altera apenas statusEnvio/enviadoEmMs, nunca o conteúdo da decisão.
   */
  @Query(
    """
    UPDATE eventos_decisao
    SET statusEnvio = 'enviado', enviadoEmMs = :enviadoEmMs
    WHERE eventoId IN (:eventoIds) AND statusEnvio = 'pendente'
    """
  )
  suspend fun marcarEnviados(eventoIds: List<String>, enviadoEmMs: Long): Int
}
