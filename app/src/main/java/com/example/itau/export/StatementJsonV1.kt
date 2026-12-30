package com.example.itau.export

import com.example.itau.model.ExtratoItau
import com.example.itau.parse.ItauParser
import com.example.itau.parse.LayoutDetector
import com.example.itau.parse.Normalizer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.format.DateTimeFormatter

/** Documento "extrato-itau-cc" v1. Nenhum campo tem padrão: todos são sempre escritos. */
@Serializable
data class DocumentoJson(
  val schema: String,
  @SerialName("schema_version") val schemaVersion: Int,
  @SerialName("parser_version") val parserVersion: String,
  @SerialName("layout_id") val layoutId: String,
  @SerialName("norm_version") val normVersion: Int,
  @SerialName("conta_ref") val contaRef: String,
  val periodo: PeriodoJson,
  @SerialName("emitido_em") val emitidoEm: String,
  @SerialName("saldo_inicial_implicito_centavos") val saldoInicialImplicitoCentavos: Long,
  @SerialName("saldo_final_centavos") val saldoFinalCentavos: Long,
  val dias: List<DiaJson>,
  @SerialName("content_hash") val contentHash: String,
)

@Serializable
data class PeriodoJson(val inicio: String, val fim: String)

@Serializable
data class DiaJson(
  val data: String,
  val parcial: Boolean,
  @SerialName("saldo_centavos") val saldoCentavos: Long?,
  val lancamentos: List<LancamentoJson>,
)

@Serializable
data class LancamentoJson(
  val tipo: String,
  val descricao: String,
  @SerialName("valor_centavos") val valorCentavos: Long,
  val ocorrencia: Int,
)

object StatementJsonV1 {

  const val SCHEMA = "extrato-itau-cc"
  const val SCHEMA_VERSION = 1

  /** Apelido da conta: sem sequência de 3 dígitos, para não virar número de conta. */
  private val contaRefValida = Regex("(?!.*[0-9]{3})[a-z][a-z0-9-]{0,39}")

  fun contaRefValida(texto: String): Boolean = contaRefValida.matches(texto)

  private val instante = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")

  fun documento(extrato: ExtratoItau): DocumentoJson {
    require(contaRefValida(extrato.contaRef))
    val semHash = DocumentoJson(
      schema = SCHEMA,
      schemaVersion = SCHEMA_VERSION,
      parserVersion = ItauParser.VERSAO,
      layoutId = LayoutDetector.LAYOUT_ID,
      normVersion = Normalizer.VERSAO,
      contaRef = extrato.contaRef,
      periodo = PeriodoJson(extrato.inicio.toString(), extrato.fim.toString()),
      emitidoEm = instante.format(extrato.emitidoEm),
      saldoInicialImplicitoCentavos = extrato.saldoInicialImplicitoCentavos,
      saldoFinalCentavos = extrato.saldoFinalCentavos,
      dias = extrato.dias.map { dia ->
        DiaJson(
          data = dia.data.toString(),
          parcial = dia.parcial,
          saldoCentavos = dia.saldoCentavos,
          lancamentos = dia.lancamentos.map {
            LancamentoJson(it.tipo, it.descricao, it.valorCentavos, it.ocorrencia)
          },
        )
      },
      contentHash = "",
    )
    return semHash.copy(contentHash = CanonicalHasher.contentHash(semHash))
  }

  fun serializar(documento: DocumentoJson): String =
    Json.encodeToString(DocumentoJson.serializer(), documento)
}
