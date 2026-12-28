package com.example.domain

import com.example.data.EventoDecisaoEntity

/** O que o movimento representa; [codigo] é o valor gravado no banco. */
enum class NaturezaMovimento(val codigo: String) {
  GASTO("gasto"),
  RECEITA("receita"),
  TRANSFERENCIA_PROPRIA("transferencia_propria"),
  PAGAMENTO_FATURA("pagamento_fatura"),
  RESERVA("reserva"),
  CONTAS_A_PAGAR("contas_a_pagar");

  companion object {
    fun deCodigo(codigo: String?): NaturezaMovimento? = entries.firstOrNull { it.codigo == codigo }
  }
}

/** Tipo de um evento de decisão; [codigo] é o valor gravado no banco. */
enum class TipoEventoDecisao(val codigo: String) {
  CLASSIFICACAO_DEFINIDA("classificacao_definida"),
  IGNORADO("ignorado"),
  DESFEITO("desfeito");

  companion object {
    fun deCodigo(codigo: String?): TipoEventoDecisao? = entries.firstOrNull { it.codigo == codigo }
  }
}

object DecisoesVigentes {

  private val ORDEM_CRONOLOGICA =
    compareBy<EventoDecisaoEntity>({ it.criadoEmMs }, { it.sequencia })

  /**
   * Decisão vigente por grupoId ([GrupoAvisos.grupoId]): o evento mais recente do grupo, com
   * desempate pela sequência. Grupo cujo último evento é "desfeito" fica fora do mapa (volta a
   * pendência); "ignorado" continua no mapa, pois também é uma decisão. A ordem de [eventos]
   * não importa.
   */
  fun derivar(eventos: List<EventoDecisaoEntity>): Map<String, EventoDecisaoEntity> =
    eventos
      .groupBy { it.grupoId }
      .mapValues { (_, grupo) -> grupo.maxWithOrNull(ORDEM_CRONOLOGICA)!! }
      .filterValues { it.tipo != TipoEventoDecisao.DESFEITO.codigo }
}
