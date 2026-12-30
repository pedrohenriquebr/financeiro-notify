package com.example.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate
import java.time.OffsetDateTime

/*
 * Contrato "painel" v1 do desktop (bloco opcional do retrato e painelConfig da configuração).
 * Lista null = não calculada; vazia = calculada, sem itens. Valores em centavos; null =
 * desconhecido, nunca zero. O celular não recalcula nada.
 */

data class PainelV1(
  val geradoEm: String,
  val decisoesAceitas: List<String> = emptyList(),
  val cobertura: List<CoberturaPainelV1>? = null,
  val alertas: List<AlertaPainelV1>? = null,
  val futuros: List<FuturoPainelV1>? = null,
  val resumoSemanal: ResumoSemanalV1? = null,
  val objetivos: List<ObjetivoPainelV1>? = null,
)

@Serializable
data class CoberturaPainelV1(val contaId: String, val dadosAte: String? = null)

@Serializable
data class AlertaPainelV1(
  val id: String,
  val tipo: String,
  val transacaoIds: List<String> = emptyList(),
  val valorCentavos: Long? = null,
  val referenciaCentavos: Long? = null,
  val situacao: String? = null,
  val criadoEm: String? = null,
)

@Serializable
data class FuturoPainelV1(
  val id: String,
  val origem: String,
  val descricao: String,
  val direcao: String,
  val data: String,
  val valorCentavos: Long? = null,
  val precisao: String,
  val contaId: String? = null,
  val recorrenciaId: String? = null,
  val parcela: ParcelaPainelV1? = null,
)

@Serializable
data class ParcelaPainelV1(val numero: Int, val total: Int)

@Serializable
data class ResumoSemanalV1(
  val id: String,
  val inicio: String,
  val fimExclusivo: String,
  val blocos: List<BlocoResumoV1> = emptyList(),
)

@Serializable
data class BlocoResumoV1(val tipo: String, val valorCentavos: Long? = null)

@Serializable
data class ObjetivoPainelV1(
  val id: String,
  val nome: String,
  val alvoCentavos: Long,
  val atualCentavos: Long? = null,
  val saldoEm: String? = null,
  val contaIds: List<String> = emptyList(),
)

@Serializable
data class PainelConfigV1(val versao: Int, val recursosAtivos: List<String> = emptyList())

/**
 * Leitura tolerante, que nunca lança: bloco inválido ou de outra versão vira null, e item
 * inválido ou de tipo desconhecido é descartado sem afetar os demais.
 */
object PainelContract {
  const val VERSAO = 1

  /** Declarada ao desktop para que ele envie o bloco. */
  const val CAPACIDADE = "painel.v1"

  const val DECISAO_ALERTA = "alerta"

  private val json = Json { ignoreUnknownKeys = true }

  private val TIPOS_ALERTA = setOf("duplicada", "aumento", "fora_padrao")
  private val ORIGENS = setOf("parcela", "recorrencia", "pix", "imposto", "aluguel")
  private val DIRECOES = setOf("saida", "entrada")
  private val PRECISOES = setOf("confirmado", "estimado")
  private val BLOCOS = setOf("total_gasto")

  fun interpretar(bloco: JsonElement?): PainelV1? {
    val objeto = bloco as? JsonObject ?: return null
    if (versao(objeto) != VERSAO) return null
    val geradoEm = texto(objeto["geradoEm"])
      ?.takeIf { runCatching { OffsetDateTime.parse(it) }.isSuccess }
      ?: return null

    return PainelV1(
      geradoEm = geradoEm,
      decisoesAceitas = (objeto["decisoesAceitas"] as? JsonArray)?.mapNotNull(::texto).orEmpty(),
      cobertura = itens<CoberturaPainelV1>(objeto["cobertura"]) {
        it.dadosAte == null || dataValida(it.dadosAte)
      },
      alertas = itens<AlertaPainelV1>(objeto["alertas"]) {
        it.tipo in TIPOS_ALERTA && positivo(it.valorCentavos) && positivo(it.referenciaCentavos)
      },
      futuros = itens<FuturoPainelV1>(objeto["futuros"]) {
        it.origem in ORIGENS && it.direcao in DIRECOES && it.precisao in PRECISOES &&
          dataValida(it.data) && positivo(it.valorCentavos)
      },
      resumoSemanal = resumo(objeto["resumoSemanal"]),
      objetivos = itens<ObjetivoPainelV1>(objeto["objetivos"]) {
        it.alvoCentavos > 0 && (it.saldoEm == null || dataValida(it.saldoEm))
      },
    )
  }

  fun interpretarConfig(bloco: JsonElement?): PainelConfigV1? {
    val objeto = bloco as? JsonObject ?: return null
    if (versao(objeto) != VERSAO) return null
    return runCatching { json.decodeFromJsonElement<PainelConfigV1>(objeto) }.getOrNull()
  }

  private fun versao(objeto: JsonObject): Int? =
    (objeto["versao"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

  private fun texto(elemento: JsonElement?): String? =
    (elemento as? JsonPrimitive)?.takeIf { it.isString }?.content

  /** null se a lista não veio ou não é lista: "não calculado". */
  private inline fun <reified T> itens(elemento: JsonElement?, valido: (T) -> Boolean): List<T>? =
    (elemento as? JsonArray)?.mapNotNull { item ->
      runCatching { json.decodeFromJsonElement<T>(item) }.getOrNull()?.takeIf(valido)
    }

  private fun resumo(elemento: JsonElement?): ResumoSemanalV1? {
    val objeto = elemento as? JsonObject ?: return null
    val blocos = itens<BlocoResumoV1>(objeto["blocos"]) {
      it.tipo in BLOCOS && (it.valorCentavos == null || it.valorCentavos >= 0)
    }.orEmpty()
    return runCatching {
      json.decodeFromJsonElement<ResumoSemanalV1>(JsonObject(objeto - "blocos"))
    }.getOrNull()
      ?.takeIf { dataValida(it.inicio) && dataValida(it.fimExclusivo) }
      ?.copy(blocos = blocos)
  }

  private fun positivo(valor: Long?) = valor == null || valor > 0

  private fun dataValida(texto: String): Boolean =
    texto.length == 10 && runCatching { LocalDate.parse(texto) }.isSuccess
}
