package com.example.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Arquivos fixos do canal automático. O app os cria, para que o escopo drive.file os enxergue, e
 * quem publica troca o conteúdo sem criar outro arquivo: o ID continua o mesmo.
 */
enum class CaixaCanal(private val codigo: String) {
  CONFIG("config-mobile-atual"),
  ESTADO("estado-mobile-atual");

  val nomeArquivo: String get() = "$codigo.json"

  /** O schemaVersion 0 garante que a importação manual recuse este conteúdo, se alguém o escolher. */
  val conteudoInicial: String
    get() = """{"schemaVersion":0,"caixa":"$codigo","aguardandoPublicacao":true}"""

  companion object {
    /** true se nada foi publicado ainda. Qualquer outro conteúdo vai para o contrato, que valida. */
    fun aguardandoPublicacao(texto: String): Boolean = runCatching {
      val objeto = Json.parseToJsonElement(texto.removePrefix("\uFEFF")).jsonObject
      objeto["schemaVersion"]?.jsonPrimitive?.intOrNull == 0 &&
        objeto["aguardandoPublicacao"]?.jsonPrimitive?.booleanOrNull == true
    }.getOrDefault(false)
  }
}
