package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.domain.ResumoImportacaoEstado
import kotlinx.coroutines.flow.Flow

/** Tabelas estado_* lidas de uma vez; [transacoes] pode vir recortada, conforme a leitura. */
data class EstadoLocal(
  val meta: EstadoMetaEntity?,
  val contas: List<EstadoContaEntity>,
  val transacoes: List<EstadoTransacaoEntity>,
)

/** Escrita somente por [trocarRetrato]; os métodos de apagar e inserir existem só para ela. */
@Dao
interface EstadoDao {

  /** Muda a cada importação; serve de gatilho para reler o restante numa única transação. */
  @Query("SELECT * FROM estado_meta LIMIT 1")
  fun observarMeta(): Flow<EstadoMetaEntity?>

  @Query("SELECT * FROM estado_meta LIMIT 1")
  suspend fun buscarMeta(): EstadoMetaEntity?

  @Query("SELECT * FROM estado_eventos ORDER BY eventoId")
  fun observarEventos(): Flow<List<EstadoEventoEntity>>

  @Query("SELECT COUNT(*) FROM estado_transacoes")
  suspend fun contarTransacoes(): Int

  @Query("SELECT * FROM estado_contas ORDER BY apelido, id")
  suspend fun listarContas(): List<EstadoContaEntity>

  @Query("SELECT * FROM estado_transacoes ORDER BY data DESC, id")
  suspend fun listarTransacoes(): List<EstadoTransacaoEntity>

  /** Datas ISO: inclui [inicio] e exclui [fim]. */
  @Query(
    "SELECT * FROM estado_transacoes WHERE data >= :inicio AND data < :fim ORDER BY data DESC, id"
  )
  suspend fun listarTransacoesDoPeriodo(inicio: String, fim: String): List<EstadoTransacaoEntity>

  @Transaction
  suspend fun lerRetrato(): EstadoLocal {
    return EstadoLocal(
      meta = buscarMeta(),
      contas = listarContas(),
      transacoes = listarTransacoes(),
    )
  }

  /** Para os saldos: a lista de transações vem vazia. */
  @Transaction
  suspend fun lerRetratoSemTransacoes(): EstadoLocal {
    return EstadoLocal(meta = buscarMeta(), contas = listarContas(), transacoes = emptyList())
  }

  @Transaction
  suspend fun lerPeriodo(inicio: String, fim: String): EstadoLocal {
    return EstadoLocal(
      meta = buscarMeta(),
      contas = listarContas(),
      transacoes = listarTransacoesDoPeriodo(inicio, fim),
    )
  }

  /**
   * Troca tudo numa única transação: qualquer exceção mantém o retrato anterior.
   * A versão é conferida de novo aqui porque pode ter mudado desde a prévia.
   */
  @Transaction
  suspend fun trocarRetrato(
    meta: EstadoMetaEntity,
    contas: List<EstadoContaEntity>,
    transacoes: List<EstadoTransacaoEntity>,
    eventos: List<EstadoEventoEntity> = emptyList(),
  ) {
    EstadoContract.exigirVersaoMaisNova(
      nova = meta.estadoVersao,
      atual = buscarMeta()?.estadoVersao,
    )
    apagarTransacoes()
    apagarContas()
    apagarMeta()
    apagarEventos()
    inserirContas(contas)
    inserirTransacoes(transacoes)
    inserirEventos(eventos)
    inserirMeta(meta)
  }

  /**
   * [trocarRetrato] sem confirmação do usuário: versão igual ou mais antiga e queda brusca de
   * transações não gravam nada. A conferência e a troca são uma única transação.
   */
  @Transaction
  suspend fun trocarRetratoSemConfirmacao(
    meta: EstadoMetaEntity,
    contas: List<EstadoContaEntity>,
    transacoes: List<EstadoTransacaoEntity>,
    eventos: List<EstadoEventoEntity>,
  ): ResultadoImportacaoEstado {
    val atual = buscarMeta()?.estadoVersao
    if (atual != null && meta.estadoVersao <= atual) {
      return if (meta.estadoVersao == atual) {
        ResultadoImportacaoEstado.IgnoradoVersaoIgual
      } else {
        ResultadoImportacaoEstado.IgnoradoVersaoAntiga
      }
    }
    val antes = contarTransacoes()
    if (ResumoImportacaoEstado.ehQuedaBrusca(antes, transacoes.size)) {
      return ResultadoImportacaoEstado.PrecisaConfirmacaoQuedaBrusca(antes, transacoes.size)
    }
    trocarRetrato(meta, contas, transacoes, eventos)
    return ResultadoImportacaoEstado.Importado
  }

  @Query("DELETE FROM estado_eventos")
  suspend fun apagarEventos()

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirEventos(eventos: List<EstadoEventoEntity>)

  @Query("DELETE FROM estado_transacoes")
  suspend fun apagarTransacoes()

  @Query("DELETE FROM estado_contas")
  suspend fun apagarContas()

  @Query("DELETE FROM estado_meta")
  suspend fun apagarMeta()

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirContas(contas: List<EstadoContaEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirTransacoes(transacoes: List<EstadoTransacaoEntity>)

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun inserirMeta(meta: EstadoMetaEntity)
}
