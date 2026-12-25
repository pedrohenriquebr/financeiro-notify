package com.example.parser

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Modelos puros (sem dependência do Android) para filtro de segurança e parser.
 */
@Serializable
enum class TipoTransacao(val codigo: String, val sinalPadrao: Int?) {
  @SerialName("compra")
  COMPRA("compra", -1),

  @SerialName("pix_enviado")
  PIX_ENVIADO("pix_enviado", -1),

  @SerialName("pix_recebido")
  PIX_RECEBIDO("pix_recebido", 1),

  @SerialName("pagamento")
  PAGAMENTO("pagamento", -1),

  // Tipo aditivo no contrato JSON v1 (reserva interna, ex.: Porquinho);
  // consumidores devem tratar tipos novos sem quebrar.
  @SerialName("aplicacao")
  APLICACAO("aplicacao", -1),

  @SerialName("estorno")
  ESTORNO("estorno", 1),

  @SerialName("outro")
  OUTRO("outro", null),
}

@Serializable
enum class SituacaoTransacao(val codigo: String) {
  @SerialName("efetivada")
  EFETIVADA("efetivada"),

  @SerialName("negada")
  NEGADA("negada"),

  @SerialName("agendada")
  AGENDADA("agendada"),

  @SerialName("desconhecida")
  DESCONHECIDA("desconhecida"),
}

@Serializable
enum class MotivoDescarte(val codigo: String) {
  @SerialName("autenticacao")
  AUTENTICACAO("autenticacao"),

  @SerialName("promocional")
  PROMOCIONAL("promocional"),

  @SerialName("codigo_isolado")
  CODIGO_ISOLADO("codigo_isolado"),

  @SerialName("sem_valor_nem_termo")
  SEM_VALOR_NEM_TERMO("sem_valor_nem_termo"),
}

object MotivosRevisao {
  const val VALOR_AMBIGUO = "valor_ambiguo"
  const val VALOR_AUSENTE = "valor_ausente"
  const val MOEDA_ESTRANGEIRA = "moeda_estrangeira"
  const val PARCELAMENTO_SEM_TOTAL = "parcelamento_sem_total"
  const val TIPO_DESCONHECIDO = "tipo_desconhecido"
  const val DIRECAO_AMBIGUA = "direcao_ambigua"
  const val SITUACAO_DESCONHECIDA = "situacao_desconhecida"
  const val RESUMO_GRUPO_SEM_FILHA = "resumo_grupo_sem_filha"
}

data class TransacaoExtraida(
  val valorCentavos: Long?,
  val moeda: String?,
  val sinal: Int?,
  val tipo: TipoTransacao,
  val situacao: SituacaoTransacao,
  val estabelecimento: String?,
  val tituloMascarado: String,
  val textoMascarado: String,
  val revisar: Boolean,
  val motivosRevisao: List<String>,
)

sealed interface ResultadoFiltro {
  data object Aceita : ResultadoFiltro
  data class Descartada(val motivo: MotivoDescarte) : ResultadoFiltro
}

sealed interface ResultadoProcessamento {
  data class Aceita(val transacao: TransacaoExtraida) : ResultadoProcessamento
  data class Descartada(val motivo: MotivoDescarte) : ResultadoProcessamento
}
