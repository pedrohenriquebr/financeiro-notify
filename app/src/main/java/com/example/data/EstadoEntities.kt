package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Retrato somente leitura do estado oficial do desktop. As tabelas estado_* são trocadas por
 * inteiro a cada importação (EstadoDao.trocarRetrato); o celular nunca edita linhas isoladas.
 *
 * Qualquer mudança de coluna exige nova migração em AppDatabase.
 */

@Entity(tableName = "estado_contas")
data class EstadoContaEntity(
  @PrimaryKey
  val id: String,
  val apelido: String,
  val banco: String?,
  val saldoCentavos: Long,
  /** Data ISO (aaaa-mm-dd); null = conta sem conciliação registrada. */
  val conciliadoAte: String?,
)

@Entity(
  tableName = "estado_transacoes",
  indices = [Index(value = ["data"]), Index(value = ["contaId"])],
)
data class EstadoTransacaoEntity(
  @PrimaryKey
  val id: String,
  /** Data ISO (aaaa-mm-dd), sem hora nem fuso; a ordem do texto é a ordem cronológica. */
  val data: String,
  /** Com sinal: negativo = saída. */
  val valorCentavos: Long,
  val descricao: String,
  /** Pode não existir em config_categorias: a configuração é importada à parte. */
  val categoriaId: String?,
  val contaId: String?,
  /** true = fora dos totais de entradas e saídas. */
  val transferencia: Boolean,
  /**
   * Código de origem (Origin) no desktop; [ORIGEM_PREVIA_QUARENTENA] = prévia legada em
   * quarentena. null em retrato anterior ao campo.
   */
  val origem: Int? = null,
) {
  companion object {
    const val ORIGEM_PREVIA_QUARENTENA = 4
  }
}

/** Destino, no desktop, de uma decisão do celular; trocada junto do retrato. */
@Entity(tableName = "estado_eventos")
data class EstadoEventoEntity(
  @PrimaryKey
  val eventoId: String,
  /** [APLICADO], [REJEITADO] ou [PENDENTE]. */
  val situacao: String,
  /** null em decisão aplicada. */
  val motivo: String?,
) {
  companion object {
    const val APLICADO = "aplicado"
    const val REJEITADO = "rejeitado"
    const val PENDENTE = "pendente"
  }
}

/** Linha única com a versão importada; ausente antes do primeiro retrato. */
@Entity(tableName = "estado_meta")
data class EstadoMetaEntity(
  @PrimaryKey
  val id: Int = LINHA_UNICA,
  val estadoVersao: Long,
  val geradoEm: String,
  val conciliadoAte: String?,
  val importadoEmMs: Long,
) {
  companion object {
    const val LINHA_UNICA = 1
  }
}
