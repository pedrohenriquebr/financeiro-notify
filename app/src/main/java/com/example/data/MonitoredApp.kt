package com.example.data

import kotlinx.serialization.Serializable

/**
 * Representa um app bancário monitorado pelo serviço de captura.
 * O pacote da Contabilizei Bank não é presumido: deve ser escolhido pelo usuário.
 */
@Serializable
data class MonitoredApp(
  val pacote: String,
  val banco: String,
  val ativo: Boolean = true,
) {
  companion object {
    const val SLUG_INTER = "inter"
    const val SLUG_ITAU = "itau"
    const val SLUG_CONTABILIZEI = "contabilizei"

    /**
     * Valores iniciais sugeridos, a confirmar no aparelho pelo usuário.
     */
    val PADRAO: List<MonitoredApp> = listOf(
      MonitoredApp(pacote = "br.com.intermedium", banco = SLUG_INTER, ativo = true),
      MonitoredApp(pacote = "com.itau", banco = SLUG_ITAU, ativo = true),
    )
  }
}
