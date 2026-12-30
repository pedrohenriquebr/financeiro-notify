package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.parser.TextNormalizer
import com.example.ui.UiFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Filtros da aba Movimentos. [conta] é o banco nas prévias e o ID da conta nas oficiais. */
data class FiltroMovimentos(
  val busca: String = "",
  val conta: String? = null,
  /** Inclui as categorias filhas; [SEM_CATEGORIA] = sem categoria ou fora da configuração. */
  val categoriaId: String? = null,
  /** false = só o mês escolhido. */
  val tudo: Boolean = false,
) {
  val ativo: Boolean get() = busca.isNotBlank() || conta != null || categoriaId != null

  companion object {
    const val SEM_CATEGORIA = ""
  }
}

data class Subtotal(val entradasCentavos: Long = 0L, val saidasCentavos: Long = 0L)

object FiltragemMovimentos {

  /** Com valores ocultos, a busca só olha o que a tela mostra. */
  fun previas(
    movimentos: List<Movimento>,
    filtro: FiltroMovimentos,
    categorias: List<ConfigCategoriaEntity>,
    mostrarSensiveis: Boolean,
  ): List<Movimento> {
    val aceita = aceitaCategoria(filtro.categoriaId, categorias)
    return movimentos.filter { movimento ->
      val registro = movimento.registro
      (filtro.conta == null || registro.banco == filtro.conta) &&
        aceita(movimento.decisao?.categoriaId) &&
        casa(
          filtro.busca,
          listOfNotNull(
            UiFormatters.rotuloBanco(registro.banco),
            UiFormatters.rotuloTipo(registro.tipo),
            UiFormatters.rotuloSituacao(registro.situacao),
            movimento.decisao?.let(UiFormatters::rotuloDecisao),
          ) + if (mostrarSensiveis) {
            listOfNotNull(
              registro.titulo,
              registro.texto,
              registro.estabelecimento,
              UiFormatters.formatarCentavos(registro.valorCentavos, registro.moeda, null),
            )
          } else {
            emptyList()
          },
        )
    }
  }

  fun oficiais(
    itens: List<TransacaoOficial>,
    filtro: FiltroMovimentos,
    categorias: List<ConfigCategoriaEntity>,
    mostrarSensiveis: Boolean,
  ): List<TransacaoOficial> {
    val aceita = aceitaCategoria(filtro.categoriaId, categorias)
    return itens.filter { item ->
      val transacao = item.transacao
      (filtro.conta == null || transacao.contaId.orEmpty() == filtro.conta) &&
        aceita(transacao.categoriaId) &&
        casa(
          filtro.busca,
          listOfNotNull(
            item.conta,
            item.categoria,
            UiFormatters.formatarData(transacao.data),
          ) + if (mostrarSensiveis) {
            listOf(transacao.descricao, UiFormatters.formatarSaldo(abs(transacao.valorCentavos)))
          } else {
            emptyList()
          },
        )
    }
  }

  /** Mesma regra dos totais da prévia: só o somado, estorno abate, aplicação à parte. */
  fun subtotalPrevias(movimentos: List<Movimento>): Subtotal {
    var entradas = 0L
    var saidas = 0L
    for (movimento in movimentos) {
      if (!movimento.somado || movimento.aplicacao) continue
      val valor = movimento.registro.valorCentavos ?: continue
      when {
        movimento.estorno -> saidas -= valor
        movimento.registro.sinal == 1 -> entradas += valor
        else -> saidas += valor
      }
    }
    return Subtotal(entradas, saidas)
  }

  /** Mesma regra dos totais oficiais: transferências fora. */
  fun subtotalOficiais(itens: List<TransacaoOficial>): Subtotal {
    var entradas = 0L
    var saidas = 0L
    for (item in itens) {
      if (item.transacao.transferencia) continue
      val valor = item.transacao.valorCentavos
      if (valor > 0L) entradas += valor else saidas -= valor
    }
    return Subtotal(entradas, saidas)
  }

  fun dia(movimento: Movimento, zoneId: ZoneId): LocalDate =
    Instant.ofEpochMilli(movimento.registro.quandoMs).atZone(zoneId).toLocalDate()

  private fun casa(busca: String, campos: List<String>): Boolean {
    val palavras = TextNormalizer.paraBuscaSemAcento(busca).split(' ').filter { it.isNotEmpty() }
    if (palavras.isEmpty()) return true
    val alvo = TextNormalizer.paraBuscaSemAcento(campos.joinToString(" "))
    return palavras.all { it in alvo }
  }

  private fun aceitaCategoria(
    escolhida: String?,
    categorias: List<ConfigCategoriaEntity>,
  ): (String?) -> Boolean {
    if (escolhida == null) return { true }
    val conhecidas = categorias.map { it.id }.toSet()
    if (escolhida == FiltroMovimentos.SEM_CATEGORIA) return { it == null || it !in conhecidas }
    val filhas = categorias.groupBy { it.paiId }
    val cobertas = mutableSetOf(escolhida)
    val fila = ArrayDeque(listOf(escolhida))
    while (fila.isNotEmpty()) {
      filhas[fila.removeFirst()].orEmpty().forEach { if (cobertas.add(it.id)) fila.add(it.id) }
    }
    return { it != null && it in cobertas }
  }
}
