package com.example.domain

/** Decisão que o desktop rejeitou ou ainda não aplicou. */
data class DecisaoNaoAplicada(val eventoId: String, val motivo: String)

/** Destino das decisões enviadas pelo celular, segundo o último retrato importado. */
data class DecisoesDesktop(
  /** IDs dos eventos aplicados. */
  val aplicadas: List<String> = emptyList(),
  val pendentes: List<DecisaoNaoAplicada> = emptyList(),
  val rejeitadas: List<DecisaoNaoAplicada> = emptyList(),
) {
  /** Ex.: "Decisões: 3 aplicadas · 1 pendente · 0 rejeitadas". null se o retrato não traz nada. */
  val textoContagem: String?
    get() {
      if (aplicadas.isEmpty() && pendentes.isEmpty() && rejeitadas.isEmpty()) return null
      fun parte(total: Int, nome: String) = "$total $nome${if (total == 1) "" else "s"}"
      return "Decisões: ${parte(aplicadas.size, "aplicada")} · " +
        "${parte(pendentes.size, "pendente")} · ${parte(rejeitadas.size, "rejeitada")}"
    }

  /** Uma linha por motivo distinto, pendentes primeiro, com no máximo [MAX_MOTIVOS] por situação. */
  val textosMotivos: List<String>
    get() = motivos("Pendente", pendentes) + motivos("Rejeitada", rejeitadas)

  private fun motivos(rotulo: String, decisoes: List<DecisaoNaoAplicada>): List<String> {
    val grupos = decisoes.groupingBy { it.motivo.trim() }.eachCount().toList()
    val linhas = grupos.take(MAX_MOTIVOS).map { (motivo, total) ->
      val vezes = if (total > 1) " ($total)" else ""
      "$rotulo$vezes: $motivo"
    }
    val restantes = grupos.size - MAX_MOTIVOS
    return if (restantes > 0) linhas + "$rotulo: outros motivos ($restantes)" else linhas
  }

  private companion object {
    const val MAX_MOTIVOS = 3
  }
}
