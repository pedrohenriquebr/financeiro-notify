package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigOrcamentoEntity
import com.example.data.EstadoTransacaoEntity
import java.time.YearMonth
import java.util.Locale

data class LinhaOrcamento(
  val item: ConfigOrcamentoEntity,
  val categoriaNome: String,
  val pj: Boolean,
  /** null quando a categoria tem mais de um item: o realizado fica em "Sem item definido". */
  val realizadoCentavos: Long?,
)

/** Planejado e realizado oficial de um mês, só de despesas. */
data class OrcamentoOficial(
  val linhas: List<LinhaOrcamento> = emptyList(),
  val semItemPessoalCentavos: Long = 0L,
  val semItemPjCentavos: Long = 0L,
  val semCategoriaCentavos: Long = 0L,
  val foraDaConfiguracaoCentavos: Long = 0L,
) {
  val temPlanejado: Boolean get() = linhas.isNotEmpty()

  val planejadoPessoalCentavos: Long get() = planejado(pj = false)
  val planejadoPjCentavos: Long get() = planejado(pj = true)
  val planejadoCentavos: Long get() = planejadoPessoalCentavos + planejadoPjCentavos

  val realizadoPessoalCentavos: Long get() = realizado(pj = false) + semItemPessoalCentavos
  val realizadoPjCentavos: Long get() = realizado(pj = true) + semItemPjCentavos

  /** Inclui o que não tem categoria conhecida. */
  val realizadoCentavos: Long
    get() = realizadoPessoalCentavos + realizadoPjCentavos + semCategoriaCentavos +
      foraDaConfiguracaoCentavos

  private fun planejado(pj: Boolean): Long =
    linhas.filter { it.pj == pj }.sumOf { it.item.planejadoCentavos }

  private fun realizado(pj: Boolean): Long =
    linhas.filter { it.pj == pj }.sumOf { it.realizadoCentavos ?: 0L }

  companion object {
    /**
     * O gasto vai para o item da própria categoria; categoria folha sem item usa o ancestral mais
     * próximo que tenha. Onde houver mais de um item (ou nenhum), fica em "Sem item definido".
     * Alocações manuais do desktop não chegam ao celular.
     *
     * [transacoes] já vem recortada no [mes].
     */
    fun calcular(
      transacoes: List<EstadoTransacaoEntity>,
      categorias: List<ConfigCategoriaEntity>,
      orcamento: List<ConfigOrcamentoEntity>,
      mes: YearMonth,
    ): OrcamentoOficial {
      val porId = categorias.associateBy { it.id }
      val comFilhas = categorias.mapNotNull { it.paiId }.toSet()
      val itens = orcamento.filter {
        it.ano == mes.year && it.mes == mes.monthValue &&
          porId[it.categoriaId]?.tipo != AnaliseOficial.TIPO_RECEITA
      }
      val itensPorCategoria = itens.groupBy { it.categoriaId }

      val porItem = mutableMapOf<ConfigOrcamentoEntity, Long>()
      var semItemPessoal = 0L
      var semItemPj = 0L
      var semCategoria = 0L
      var fora = 0L

      for (transacao in transacoes) {
        val categoria = transacao.categoriaId?.let { porId[it] }
        if (AnaliseOficial.ehTransferencia(transacao, categoria)) continue
        if (categoria?.tipo == AnaliseOficial.TIPO_RECEITA) continue
        val gasto = -transacao.valorCentavos
        if (categoria == null) {
          // Sem saber o tipo, só saídas contam.
          if (gasto <= 0L) continue
          if (transacao.categoriaId == null) semCategoria += gasto else fora += gasto
          continue
        }

        var alvo = itensPorCategoria[categoria.id]
        if (alvo == null && categoria.id !in comFilhas) {
          val vistos = mutableSetOf(categoria.id)
          var pai = categoria.paiId
          while (alvo == null && pai != null && vistos.add(pai)) {
            alvo = itensPorCategoria[pai]
            pai = porId[pai]?.paiId
          }
        }
        val item = alvo?.singleOrNull()
        when {
          item != null -> porItem[item] = (porItem[item] ?: 0L) + gasto
          ehPj(categoria) -> semItemPj += gasto
          else -> semItemPessoal += gasto
        }
      }

      return OrcamentoOficial(
        linhas = itens.map { item ->
          val categoria = porId[item.categoriaId]
          val compartilhada = itensPorCategoria.getValue(item.categoriaId).size > 1
          LinhaOrcamento(
            item = item,
            categoriaNome = categoria?.nome ?: item.itemNome,
            pj = categoria != null && ehPj(categoria),
            realizadoCentavos = if (compartilhada) null else porItem[item] ?: 0L,
          )
        },
        semItemPessoalCentavos = semItemPessoal,
        semItemPjCentavos = semItemPj,
        semCategoriaCentavos = semCategoria,
        foraDaConfiguracaoCentavos = fora,
      )
    }

    /** O contrato não tem campo próprio de PJ: vale "pj" no tipo ou na natureza da categoria. */
    internal fun ehPj(categoria: ConfigCategoriaEntity): Boolean =
      listOf(categoria.tipo, categoria.natureza).any { "pj" in it.lowercase(Locale.ROOT) }
  }
}
