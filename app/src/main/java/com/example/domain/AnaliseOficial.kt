package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.EstadoTransacaoEntity
import java.time.LocalDate
import java.time.YearMonth

/** [categoriaId] null = sem categoria ou fora da configuração. */
data class GastoPorCategoria(
  val categoriaId: String?,
  val nome: String,
  /** Gastos menos estornos; negativo quando os estornos superam os gastos. */
  val centavos: Long,
)

data class MesOficial(val mes: YearMonth, val entradasCentavos: Long, val saidasCentavos: Long) {
  val resultadoCentavos: Long get() = entradasCentavos - saidasCentavos
}

/**
 * Análise do retrato do desktop, em centavos. Só transações oficiais: nada da prévia entra aqui.
 */
object AnaliseOficial {

  const val MAXIMO_MESES = 6
  const val NOME_SEM_CATEGORIA = "Sem categoria"

  internal const val TIPO_RECEITA = "receita"
  internal const val TIPO_TRANSFERENCIA = "transferencia"

  /** Transferência pela marca da transação ou pelo tipo da categoria. */
  internal fun ehTransferencia(
    transacao: EstadoTransacaoEntity,
    categoria: ConfigCategoriaEntity?,
  ): Boolean = transacao.transferencia || categoria?.tipo == TIPO_TRANSFERENCIA

  /**
   * Gasto por categoria raiz. Receita não reduz despesa; estorno em categoria de despesa reduz.
   * Sem categoria, só saídas contam: não dá para saber se uma entrada é estorno.
   */
  fun porCategoria(
    transacoes: List<EstadoTransacaoEntity>,
    categorias: List<ConfigCategoriaEntity>,
  ): List<GastoPorCategoria> {
    val porId = categorias.associateBy { it.id }
    val totais = mutableMapOf<String?, Long>()
    for (transacao in transacoes) {
      val categoria = transacao.categoriaId?.let { porId[it] }
      if (ehTransferencia(transacao, categoria)) continue
      if (categoria?.tipo == TIPO_RECEITA) continue
      if (categoria == null && transacao.valorCentavos >= 0L) continue
      val chave = categoria?.let { raiz(it, porId).id }
      totais[chave] = (totais[chave] ?: 0L) - transacao.valorCentavos
    }
    return totais
      .map { (id, centavos) ->
        GastoPorCategoria(id, id?.let { porId.getValue(it).nome } ?: NOME_SEM_CATEGORIA, centavos)
      }
      .sortedWith(compareByDescending<GastoPorCategoria> { it.centavos }.thenBy { it.nome })
  }

  /** Os últimos [MAXIMO_MESES] meses que têm transação no retrato, do mais antigo ao mais novo. */
  fun porMes(
    transacoes: List<EstadoTransacaoEntity>,
    categorias: List<ConfigCategoriaEntity>,
  ): List<MesOficial> {
    val porId = categorias.associateBy { it.id }
    return transacoes
      .groupBy { YearMonth.from(LocalDate.parse(it.data)) }
      .toSortedMap()
      .entries
      .toList()
      .takeLast(MAXIMO_MESES)
      .map { (mes, doMes) ->
        var entradas = 0L
        var saidas = 0L
        for (transacao in doMes) {
          if (ehTransferencia(transacao, transacao.categoriaId?.let { porId[it] })) continue
          val valor = transacao.valorCentavos
          if (valor > 0L) entradas += valor else saidas -= valor
        }
        MesOficial(mes, entradas, saidas)
      }
  }

  private fun raiz(
    categoria: ConfigCategoriaEntity,
    porId: Map<String, ConfigCategoriaEntity>,
  ): ConfigCategoriaEntity {
    val vistos = mutableSetOf(categoria.id)
    var atual = categoria
    while (true) {
      val pai = atual.paiId?.let { porId[it] } ?: return atual
      if (!vistos.add(pai.id)) return atual
      atual = pai
    }
  }
}
