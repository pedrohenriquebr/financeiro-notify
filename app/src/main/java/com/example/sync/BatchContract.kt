package com.example.sync

import com.example.data.PainelContract
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Contrato JSON v1 enviado para o Google Drive (seção 8).
 * Campos nulos são sempre serializados explicitamente.
 */
@Serializable
data class LoteNotificacoesV1(
  val schemaVersion: Int = SCHEMA_VERSION,
  val loteId: String,
  val geradoEm: String,
  val registros: List<RegistroLoteV1>,
  /** O que este app sabe ler; o desktop só envia o bloco painel a quem declara. */
  val capacidades: List<String> = listOf(PainelContract.CAPACIDADE),
) {
  companion object {
    const val SCHEMA_VERSION = 1
  }
}

@Serializable
data class RegistroLoteV1(
  val id: String,
  val conteudoHash: String,
  val chaveNotificacao: String,
  val banco: String,
  val pacote: String,
  val dataHora: String,
  val valorCentavos: Long?,
  val moeda: String?,
  val sinal: Int?,
  val tipo: String,
  val situacao: String,
  val estabelecimento: String?,
  val titulo: String,
  val texto: String,
  val revisar: Boolean,
  val motivosRevisao: List<String>,
)

object BatchJsonSerializer {
  @OptIn(ExperimentalSerializationApi::class)
  val json: Json = Json {
    explicitNulls = true
    encodeDefaults = true
    prettyPrint = false
    ignoreUnknownKeys = true
  }

  fun serialize(lote: LoteNotificacoesV1): String = json.encodeToString(lote)
}
