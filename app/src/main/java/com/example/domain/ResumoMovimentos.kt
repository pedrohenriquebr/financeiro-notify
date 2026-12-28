package com.example.domain

import com.example.data.EventoDecisaoEntity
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

  /** O usuário mandou ignorar. */
  IGNORADA,

  /** Dinheiro que só mudou de lugar, ou fatura cujas compras já foram contadas. */
  NATUREZA_NAO_SOMA,

  /** Gasto em aviso de entrada, ou receita em aviso de saída: precisa ser corrigido. */
  NATUREZA_INCOMPATIVEL,

  /** Há uma transação oficial para este movimento ([VinculoOficial]); ela conta no retrato. */
  JA_NO_EXTRATO,
}

/** Captura do mês; [motivosForaDaSoma] vazio significa que entrou nos totais. */
data class Movimento(
  val registro: NotificationRecordEntity,
  val motivosForaDaSoma: List<MotivoForaDaSoma>,
  /** Decisão vigente do grupo do aviso; null quando não há. */
  val decisao: EventoDecisaoEntity? = null,
) {
  val somado: Boolean get() = motivosForaDaSoma.isEmpty()
  val natureza: NaturezaMovimento? get() = NaturezaMovimento.deCodigo(decisao?.natureza)

  /** Somada à parte. Deixa de ser aplicação se o usuário disse que é gasto ou receita. */
  val aplicacao: Boolean
    get() = registro.tipo == TipoTransacao.APLICACAO.codigo &&
      natureza != NaturezaMovimento.GASTO &&
      natureza != NaturezaMovimento.RECEITA

  /** Abate as saídas. Deixa de ser estorno se o usuário disse que é receita. */
  val estorno: Boolean
    get() = registro.tipo == TipoTransacao.ESTORNO.codigo && natureza != NaturezaMovimento.RECEITA
}

/**
 * Prévia do mês a partir das notificações. O que já está no extrato oficial aparece na lista, mas
 * não soma; os totais da prévia nunca são somados aos oficiais.
 * Valores em centavos; Kotlin puro, sem APIs do Android.
 *
 * Efeito da decisão vigente nos totais:
 * - gasto e receita somam no sentido do sinal do aviso; se a natureza não combina com o sinal, o
 *   movimento sai da soma com motivo próprio, em vez de inverter o valor;
 * - transferência própria, pagamento de fatura, reserva, contas a pagar e ignorado não somam;
 * - aplicação confirmada como reserva ou contas a pagar continua na linha de aplicações;
 * - a decisão nunca põe na soma o que o próprio aviso já impedia (sem valor, em revisão etc.).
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

    private val ORDEM_CRONOLOGICA =
      compareBy<NotificationRecordEntity>({ it.quandoMs }, { it.criadoEmMs })

    /**
     * [registros] pode incluir capturas anteriores ao [periodo]: servem apenas para reconhecer
     * repetições e não aparecem na lista nem nos totais.
     *
     * [decisoes] é o mapa de [DecisoesVigentes.derivar], por [GrupoAvisos.grupoId].
     * [vinculados] são os grupos que já têm transação oficial ([VinculoOficial]).
     */
    fun calcular(
      registros: List<NotificationRecordEntity>,
      periodo: PeriodoMes,
      decisoes: Map<String, EventoDecisaoEntity> = emptyMap(),
      vinculados: Set<String> = emptySet(),
    ): ResumoMovimentos {
      val repetidos = idsRepetidos(registros)

      val movimentos = registros
        .filter { it.quandoMs in periodo }
        .sortedWith(
          compareByDescending<NotificationRecordEntity> { it.quandoMs }
            .thenByDescending { it.criadoEmMs }
        )
        .map { registro ->
          val grupoId = GrupoAvisos.grupoId(registro)
          val decisao = decisoes[grupoId]
          val motivos = if (registro.id in repetidos) {
            listOf(MotivoForaDaSoma.AVISO_REPETIDO)
          } else {
            motivosDoRegistro(registro) + listOfNotNull(
              motivoDaDecisao(registro, decisao),
              MotivoForaDaSoma.JA_NO_EXTRATO.takeIf { grupoId in vinculados },
            )
          }
          Movimento(registro = registro, motivosForaDaSoma = motivos, decisao = decisao)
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
          movimento.estorno -> estornos += valor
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

    /**
     * Avisos que contam como movimento: elegíveis e não repetidos, em ordem cronológica.
     * Não considera decisões. É a mesma regra dos totais, usada também por [Pendencias].
     */
    internal fun avisosContados(
      registros: List<NotificationRecordEntity>,
    ): List<NotificationRecordEntity> {
      val repetidos = idsRepetidos(registros)
      return registros
        .filter { motivosDoRegistro(it).isEmpty() && it.id !in repetidos }
        .sortedWith(ORDEM_CRONOLOGICA)
    }

    /**
     * Gasto pede aviso de saída e receita pede aviso de entrada. O estorno é a exceção: entra na
     * conta, mas pode ser gasto, porque devolve um gasto anterior. Sem sinal, nada a comparar.
     */
    fun naturezaCombinaComSinal(
      registro: NotificationRecordEntity,
      natureza: NaturezaMovimento,
    ): Boolean = when (natureza) {
      NaturezaMovimento.GASTO ->
        registro.sinal != 1 || registro.tipo == TipoTransacao.ESTORNO.codigo
      NaturezaMovimento.RECEITA -> registro.sinal != -1
      else -> true
    }

    private fun motivoDaDecisao(
      registro: NotificationRecordEntity,
      decisao: EventoDecisaoEntity?,
    ): MotivoForaDaSoma? {
      if (decisao?.tipo == TipoEventoDecisao.IGNORADO.codigo) return MotivoForaDaSoma.IGNORADA
      val natureza = NaturezaMovimento.deCodigo(decisao?.natureza) ?: return null
      return when (natureza) {
        NaturezaMovimento.GASTO, NaturezaMovimento.RECEITA ->
          MotivoForaDaSoma.NATUREZA_INCOMPATIVEL.takeIf { !naturezaCombinaComSinal(registro, natureza) }
        NaturezaMovimento.RESERVA, NaturezaMovimento.CONTAS_A_PAGAR ->
          MotivoForaDaSoma.NATUREZA_NAO_SOMA.takeIf { registro.tipo != TipoTransacao.APLICACAO.codigo }
        NaturezaMovimento.TRANSFERENCIA_PROPRIA, NaturezaMovimento.PAGAMENTO_FATURA ->
          MotivoForaDaSoma.NATUREZA_NAO_SOMA
      }
    }

    /** Motivos que vêm do próprio aviso, sem olhar repetição nem decisão. */
    internal fun motivosDoRegistro(registro: NotificationRecordEntity): List<MotivoForaDaSoma> =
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
     *
     * Só avisos elegíveis disputam a repetição: uma versão inicial em revisão não pode tirar da
     * soma a atualização efetivada que veio depois.
     */
    private fun idsRepetidos(registros: List<NotificationRecordEntity>): Set<String> {
      val repetidos = mutableSetOf<String>()
      registros
        .filter { motivosDoRegistro(it).isEmpty() }
        .groupBy { Triple(it.chaveNotificacao, it.valorCentavos, it.sinal) }
        .values
        .forEach { grupo ->
          var ultimoContadoMs: Long? = null
          grupo
            .sortedWith(ORDEM_CRONOLOGICA)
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
