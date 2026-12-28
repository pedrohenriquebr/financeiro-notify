package com.example.domain

import com.example.data.NotificationRecordEntity

/** Identifica os avisos que compartilham a mesma decisão do usuário. */
object GrupoAvisos {

  /**
   * chaveNotificacao + valor + sinal, o mesmo critério de repetição de [ResumoMovimentos].
   * Sem valor ou sem sinal, usa só a chave.
   *
   * A chave sozinha não basta: o banco pode reutilizar o ID da notificação, e compras diferentes
   * cairiam no mesmo grupo. A janela de 10 minutos do resumo não entra aqui, pois ela serve à
   * soma; a decisão precisa alcançar também uma atualização tardia do mesmo aviso.
   *
   * Risco residual aceito: uma compra futura com a mesma chave, valor e sinal herda a decisão.
   *
   * O formato fica gravado em eventos_decisao.grupoId e é reproduzido em SQL na limpeza do
   * FinanceiroDao (contar e apagar); alterar tudo junto.
   */
  fun grupoId(registro: NotificationRecordEntity): String {
    val valor = registro.valorCentavos
    val sinal = registro.sinal
    return if (valor != null && sinal != null) {
      "${registro.chaveNotificacao}|v$valor|s$sinal"
    } else {
      registro.chaveNotificacao
    }
  }
}
