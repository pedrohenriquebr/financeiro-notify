package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/**
 * Cache do último painel válido, para abrir offline; [PainelV1.geradoEm] é a data dele.
 * Retrato sem o bloco (desktop sem o recurso) apaga o cache; bloco inválido ou de versão maior
 * mantém o anterior.
 */
class PainelRepository(private val prefs: AppPreferencesStore) {

  fun observar(): Flow<PainelV1?> = prefs.painelFlow.map(::ler).distinctUntilChanged()

  suspend fun atual(): PainelV1? = observar().first()

  /** Vazio sem painel: nenhuma decisão é enviada. */
  suspend fun decisoesAceitas(): Set<String> = atual()?.decisoesAceitas.orEmpty().toSet()

  /** Chamado com o campo "painel" de cada retrato gravado. */
  suspend fun aoImportar(bloco: JsonElement?) {
    when {
      bloco == null || bloco is JsonNull -> prefs.setPainel(null)
      PainelContract.interpretar(bloco) != null -> prefs.setPainel(bloco.toString())
    }
  }

  private fun ler(salvo: String?): PainelV1? = salvo?.let {
    PainelContract.interpretar(runCatching { Json.parseToJsonElement(it) }.getOrNull())
  }
}
