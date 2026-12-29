package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.EstadoContaEntity
import com.example.data.NotificationRecordEntity
import com.example.parser.TextNormalizer

/** Uma regra importada, pronta para a tela de regras (somente leitura). */
data class RegraListada(
  val regra: ConfigRegraEntity,
  /** null = a categoria da regra não está na configuração atual. */
  val categoriaNome: String?,
) {
  val categoria: String get() = categoriaNome ?: CATEGORIA_AUSENTE

  val natureza: String
    get() = when (NaturezaMovimento.deCodigo(regra.natureza)) {
      NaturezaMovimento.GASTO -> "Gasto"
      NaturezaMovimento.RECEITA -> "Receita"
      else -> "Sem natureza"
    }

  val tipoPadrao: String
    get() = when (TipoPadraoRegra.deCodigo(regra.tipoPadrao)) {
      TipoPadraoRegra.WILDCARD -> "Texto"
      TipoPadraoRegra.REGEX -> "Regex"
      null -> "Desconhecido"
    }

  companion object {
    const val CATEGORIA_AUSENTE = "categoria ausente"
  }
}

/** Lista, busca e contagem da tela de regras. */
object RegrasImportadas {

  const val JANELA_DIAS = 30L
  const val JANELA_MS = JANELA_DIAS * 24L * 60L * 60L * 1000L
  const val MAX_CAPTURAS = 300

  /** Ordem de prioridade; no empate, a ordem do arquivo. Inclui as inativas. */
  fun listar(
    regras: List<ConfigRegraEntity>,
    categorias: List<ConfigCategoriaEntity>,
  ): List<RegraListada> {
    val nomes = categorias.associate { it.id to it.nome }
    return regras
      .sortedWith(compareBy({ it.prioridade }, { it.ordem }))
      .map { RegraListada(it, nomes[it.categoriaId]) }
  }

  /**
   * Busca sem acento nem caixa sobre padrão, categoria e natureza. Todas as palavras precisam
   * aparecer; termo em branco devolve tudo. Mantém a ordem recebida.
   */
  fun filtrar(itens: List<RegraListada>, termo: String): List<RegraListada> {
    val palavras = TextNormalizer.paraBuscaSemAcento(termo).split(' ').filter { it.isNotEmpty() }
    if (palavras.isEmpty()) return itens
    return itens.filter { item ->
      val alvo = TextNormalizer.paraBuscaSemAcento(
        "${item.regra.padrao} ${item.categoria} ${item.natureza}"
      )
      palavras.all { it in alvo }
    }
  }

  /**
   * Quantas [capturas] casam com a [regra], avaliada sozinha pelo [MotorRegras]: uma regra de
   * prioridade menor pode vencer na sugestão. Regra inativa não casa.
   */
  fun contarAcertos(
    regra: ConfigRegraEntity,
    capturas: List<NotificationRecordEntity>,
    contas: List<EstadoContaEntity>,
  ): Int {
    val sozinha = listOf(regra)
    return capturas.count { MotorRegras.vencedora(it, sozinha, contas) != null }
  }
}
