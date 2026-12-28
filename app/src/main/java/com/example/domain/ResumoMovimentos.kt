package com.example.domain

import com.example.data.NotificationRecordEntity
import com.example.parser.SituacaoTransacao
import com.example.parser.TipoTransacao
import java.time.YearMonth
import java.time.ZoneId

/** Intervalo [inicioMs, fimMs) de um mês no fuso informado. */
data class PeriodoMes(val inicioMs: Long, val fimMs: Long) {

  operator fun contains(instanteMs: Long): Boolean = instanteMs >= inicioMs && instanteMs < fimMs

  companion object {
    fun de(mes: YearMonth, zoneId: ZoneId): PeriodoMes = PeriodoMes(
      inicioMs = inicioDoMes(mes, zoneId),
      fimMs = inicioDoMes(mes.plusMonths(1), zoneId),
    )

    private fun inicioDoMes(mes: YearMonth, zoneId: ZoneId): Long =
      mes.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
  }
}

enum class MotivoForaDaSoma {
  NAO_EFETIVADA,
  SEM_VALOR,
  SEM_SINAL,
  MOEDA_NAO_BRL,
  MARCADA_PARA_REVISAO,
  AVISO_REPETIDO,
}

/** Captura do mês; [motivosForaDaSoma] vazio significa que entrou nos totais. */
data class Movimento(
  val registro: NotificationRecordEntity,
  val motivosForaDaSoma: List<MotivoForaDaSoma>,
) {
  val somado: Boolean get() = motivosForaDaSoma.isEmpty()
  val aplicacao: Boolean get() = registro.tipo == TipoTransacao.APLICACAO.codigo
}

/**
 * Prévia do mês a partir das notificações, sem conciliação com extrato.
 * Valores em centavos; Kotlin puro, sem APIs do Android.
 */
data class ResumoMovimentos(
  val movimentos: List<Movimento>,
  val entradasCentavos: Long,
  /** Saídas menos estornos; negativo quando os estornos do mês superam as saídas. */
  val saidasCentavos: Long,
  val estornosCentavos: Long,
  /** Reserva interna (ex.: Porquinho): não é despesa, então não compõe as saídas. */
  val aplicacoesCentavos: Long,
) {
  val quantidadeForaDaSoma: Int get() = movimentos.count { !it.somado }

  companion object {
    const val JANELA_REPETICAO_MS = 10L * 60L * 1000L

    /**
     * Quanto buscar antes do início do mês, para que um aviso repetido logo após a virada
     * seja reconhecido e não conte nos dois meses.
     */
    const val CONTEXTO_ANTERIOR_MS = 60L * 60L * 1000L

    /**
     * [registros] pode incluir capturas anteriores ao [periodo]: servem apenas para reconhecer
     * repetições e não aparecem na lista nem nos totais.
     */
    fun calcular(
      registros: List<NotificationRecordEntity>,
      periodo: PeriodoMes,
    ): ResumoMovimentos {
      // Só avisos elegíveis disputam a repetição: uma versão inicial em revisão não pode
      // tirar da soma a atualização efetivada que veio depois.
      val repetidos = idsRepetidos(registros.filter { motivosDoRegistro(it).isEmpty() })

      val movimentos = registros
        .filter { it.quandoMs in periodo }
        .sortedWith(
          compareByDescending<NotificationRecordEntity> { it.quandoMs }
            .thenByDescending { it.criadoEmMs }
        )
        .map { registro ->
          val motivos = if (registro.id in repetidos) {
            listOf(MotivoForaDaSoma.AVISO_REPETIDO)
          } else {
            motivosDoRegistro(registro)
          }
          Movimento(registro = registro, motivosForaDaSoma = motivos)
        }

      var entradas = 0L
      var saidasBrutas = 0L
      var estornos = 0L
      var aplicacoes = 0L
      for (movimento in movimentos) {
        if (!movimento.somado) continue
        val registro = movimento.registro
        val valor = registro.valorCentavos ?: continue
        when {
          movimento.aplicacao -> aplicacoes += valor
          registro.tipo == TipoTransacao.ESTORNO.codigo -> estornos += valor
          registro.sinal == 1 -> entradas += valor
          else -> saidasBrutas += valor
        }
      }

      return ResumoMovimentos(
        movimentos = movimentos,
        entradasCentavos = entradas,
        saidasCentavos = saidasBrutas - estornos,
        estornosCentavos = estornos,
        aplicacoesCentavos = aplicacoes,
      )
    }

    private fun motivosDoRegistro(registro: NotificationRecordEntity): List<MotivoForaDaSoma> =
      buildList {
        if (registro.situacao != SituacaoTransacao.EFETIVADA.codigo) add(MotivoForaDaSoma.NAO_EFETIVADA)
        if (registro.valorCentavos == null) add(MotivoForaDaSoma.SEM_VALOR)
        if (registro.sinal != 1 && registro.sinal != -1) add(MotivoForaDaSoma.SEM_SINAL)
        if (registro.moeda != "BRL") add(MotivoForaDaSoma.MOEDA_NAO_BRL)
        if (registro.revisar) add(MotivoForaDaSoma.MARCADA_PARA_REVISAO)
      }

    /**
     * Mesma chaveNotificacao, valor e sinal em até 10 minutos do aviso contado é repetição.
     * A janela parte do último aviso contado, não do último repetido, para que uma sequência
     * longa não seja engolida inteira. conteudoHash não entra: compras iguais podem ser reais.
     */
    private fun idsRepetidos(elegiveis: List<NotificationRecordEntity>): Set<String> {
      val repetidos = mutableSetOf<String>()
      elegiveis
        .groupBy { Triple(it.chaveNotificacao, it.valorCentavos, it.sinal) }
        .values
        .forEach { grupo ->
          var ultimoContadoMs: Long? = null
          grupo
            .sortedWith(compareBy({ it.quandoMs }, { it.criadoEmMs }))
            .forEach { registro ->
              val anterior = ultimoContadoMs
              if (anterior != null && registro.quandoMs - anterior <= JANELA_REPETICAO_MS) {
                repetidos += registro.id
              } else {
                ultimoContadoMs = registro.quandoMs
              }
            }
        }
      return repetidos
    }
  }
}
